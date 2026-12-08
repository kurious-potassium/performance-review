package com.example.performancereview.workflow;
import io.temporal.testing.TestWorkflowEnvironment;
import io.temporal.client.*;
import java.time.Duration;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
/**
 * Official in-process Temporal test service with simulated Activity implementations.
 * Virtual time advances durable timers quickly; this is not real SMTP integration.
 * Thread-safe test collections observe Activity calls outside workflow execution.
 */
class ReviewWorkflowTest {
    @Test void approvalsReturnsRetriesAndDuplicateSignals(){
        try(var env=TestWorkflowEnvironment.newInstance()){
            var worker=env.newWorker("test-reviews");worker.registerWorkflowImplementationTypes(ReviewWorkflowImpl.class);
            var delivered=new CopyOnWriteArrayList<String>();var attempts=new AtomicInteger();
            worker.registerActivitiesImplementations(new ReviewActivities(){public void notifyStage(String id,long version,String status,int reminder){
                if(attempts.getAndIncrement()==0) throw new IllegalStateException("Temporary SMTP outage");
                delivered.add(version+":"+status+":"+reminder);
            }});
            env.start();var workflow=env.getWorkflowClient().newWorkflowStub(ReviewWorkflow.class,WorkflowOptions.newBuilder().setWorkflowId("review-test").setTaskQueue("test-reviews").build());
            WorkflowClient.start(workflow::run,"assessment",86400L);
            workflow.changed(1,"MANAGER_REVIEW");workflow.changed(1,"MANAGER_REVIEW");workflow.changed(2,"RETURNED");
            workflow.changed(3,"MANAGER_REVIEW");workflow.changed(4,"SENIOR_REVIEW");workflow.changed(5,"COMPLETED");
            WorkflowStub.fromTyped(workflow).getResult(Void.class);
            assertEquals(java.util.List.of("1:MANAGER_REVIEW:0","2:RETURNED:0","3:MANAGER_REVIEW:0","4:SENIOR_REVIEW:0","5:COMPLETED:0"),delivered);
            assertEquals(6,attempts.get());
        }
    }
    @Test void durableTimerCreatesReminder(){
        try(var env=TestWorkflowEnvironment.newInstance()){
            var worker=env.newWorker("reminders");worker.registerWorkflowImplementationTypes(ReviewWorkflowImpl.class);
            var delivered=new CopyOnWriteArrayList<Integer>();
            worker.registerActivitiesImplementations(new ReviewActivities(){public void notifyStage(String id,long version,String status,int reminder){delivered.add(reminder);}});
            env.start();var workflow=env.getWorkflowClient().newWorkflowStub(ReviewWorkflow.class,WorkflowOptions.newBuilder().setWorkflowId("reminder-test").setTaskQueue("reminders").build());
            WorkflowClient.start(workflow::run,"assessment",60L);workflow.changed(1,"MANAGER_REVIEW");
            env.sleep(Duration.ofSeconds(125));workflow.changed(2,"COMPLETED");WorkflowStub.fromTyped(workflow).getResult(Void.class);
            assertTrue(delivered.contains(1));assertTrue(delivered.contains(2));
        }
    }
}
