package com.example.performancereview.workflow;
import io.temporal.client.*;
import io.temporal.serviceclient.*;
import io.temporal.worker.*;
import io.temporal.api.enums.v1.WorkflowIdReusePolicy;
import io.temporal.api.enums.v1.WorkflowExecutionStatus;
import io.temporal.api.workflowservice.v1.DescribeWorkflowExecutionRequest;
import io.temporal.api.common.v1.WorkflowExecution;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.*;
import org.springframework.r2dbc.core.DatabaseClient;
import org.slf4j.*;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.UUID;

/**
 * Boundary between committed PostgreSQL outbox events and Temporal.
 * Runs on a Spring scheduler thread, not the HTTP event loop. This deployment assumes
 * one dispatcher instance; synchronized does not coordinate multiple JVMs/replicas.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(name="app.temporal.enabled",havingValue="true",matchIfMissing=true)
public class TemporalBridge {
    private final DatabaseClient db;private final WorkflowServiceStubs service;private final WorkflowClient client;
    private WorkerFactory factory;private final NotificationActivities activities;
    private final String queue;private final String namespace;private final long reminder;
    private boolean started;
    private static final Logger log=LoggerFactory.getLogger(TemporalBridge.class);
    // Service stubs own the gRPC connection; WorkflowClient addresses the namespace.
    // The worker factory/pollers are created later, once the server is reachable.
    public TemporalBridge(DatabaseClient db,NotificationActivities activities,
        @Value("${app.temporal.address}") String address,@Value("${app.temporal.namespace}") String namespace,
        @Value("${app.temporal.task-queue}") String queue,@Value("${app.temporal.reminder-seconds}") long reminder){
        this.db=db;this.queue=queue;this.namespace=namespace;this.reminder=reminder;this.activities=activities;
        service=WorkflowServiceStubs.newServiceStubs(WorkflowServiceStubsOptions.newBuilder().setTarget(address).setRpcTimeout(Duration.ofSeconds(5)).build());
        client=WorkflowClient.newInstance(service,WorkflowClientOptions.newBuilder().setNamespace(namespace).build());
    }
    // Scheduled on Spring's scheduler, not Reactor Netty. Rows are delivered in order by this single instance.
    // fixedDelay waits two seconds AFTER the preceding invocation finishes.
    // initialDelay waits three seconds before the first attempt; these are not durable timers.
    @Scheduled(fixedDelay=2000,initialDelay=3000)
    public synchronized void dispatch(){
        try {
            // Probe before factory initialization. If startup partly fails, discard that factory
            // and construct a fresh one on the next scheduled attempt.
            if(!started){
                service.blockingStub().getSystemInfo(io.temporal.api.workflowservice.v1.GetSystemInfoRequest.getDefaultInstance());
                factory=WorkerFactory.newInstance(client);
                Worker worker=factory.newWorker(queue);
                worker.registerWorkflowImplementationTypes(ReviewWorkflowImpl.class);
                worker.registerActivitiesImplementations(activities);
                try { factory.start();started=true; }
                catch(RuntimeException failure){
                    // A partially started factory cannot safely be reused on the next attempt.
                    factory.shutdownNow();factory=null;throw failure;
                }
            }
            // Read an ordered batch of undelivered rows. There are no cross-replica row leases here.
            var events=db.sql("SELECT * FROM workflow_outbox WHERE delivered=false ORDER BY id LIMIT 50").fetch().all().collectList().block(Duration.ofSeconds(10));
            if(events==null) return;
            for(var event:events){
                long outbox=((Number)event.get("id")).longValue();
                try {
                    String id=event.get("assessment_id").toString();long version=((Number)event.get("version")).longValue();String status=(String)event.get("status");
                    String workflowId="review-"+id;
                    // Stable workflow ID identifies this assessment across retries; Run ID identifies
                    // a particular Temporal execution. signalWithStart starts if needed and sends the signal.
                    WorkflowStub stub=client.newUntypedWorkflowStub("ReviewWorkflow",WorkflowOptions.newBuilder().setWorkflowId(workflowId).setTaskQueue(queue)
                        .setWorkflowIdReusePolicy(WorkflowIdReusePolicy.WORKFLOW_ID_REUSE_POLICY_REJECT_DUPLICATE).build());
                    try {stub.signalWithStart("changed",new Object[]{version,status},new Object[]{id,reminder});}
                    // A crash could happen after final delivery but before marking the outbox row.
                    // Only acknowledge a repeated COMPLETED event if Temporal confirms successful completion.
                    catch(WorkflowExecutionAlreadyStarted e){
                        var description=service.blockingStub().describeWorkflowExecution(DescribeWorkflowExecutionRequest.newBuilder().setNamespace(namespace)
                            .setExecution(WorkflowExecution.newBuilder().setWorkflowId(workflowId)).build());
                        if(!status.equals("COMPLETED") || description.getWorkflowExecutionInfo().getStatus()!=WorkflowExecutionStatus.WORKFLOW_EXECUTION_STATUS_COMPLETED) throw e;
                    }
                    // delivered means Temporal accepted the event, not that SMTP delivered its email.
                    // A crash before this update causes redelivery, which workflow versions deduplicate.
                    db.sql("UPDATE workflow_outbox SET delivered=true,attempts=attempts+1,last_error=NULL WHERE id=:id").bind("id",outbox).fetch().rowsUpdated().block(Duration.ofSeconds(10));
                } catch(Exception e){
                    db.sql("UPDATE workflow_outbox SET attempts=attempts+1,last_error=:error WHERE id=:id").bind("id",outbox)
                        .bind("error",e.getClass().getSimpleName()).fetch().rowsUpdated().block(Duration.ofSeconds(10));
                    throw e; // Preserve event order and retry this batch on the next scheduler tick.
                }
            }
        } catch(Exception e){log.warn("Temporal/outbox unavailable; durable events remain pending: {}",e.toString());}
    }
    // Lifecycle cleanup. synchronized prevents this instance from closing while dispatch
    // is using its client; it is a local Java monitor, not a distributed lock.
    @PreDestroy public synchronized void close(){if(factory!=null) factory.shutdown();service.shutdown();}
}
