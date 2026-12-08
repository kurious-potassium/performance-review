package com.example.performancereview.workflow;
import io.temporal.workflow.Workflow;
import io.temporal.activity.ActivityOptions;
import io.temporal.common.RetryOptions;
import java.time.Duration;
import java.util.ArrayDeque;

/**
 * Deterministic orchestration state. Temporal reconstructs it by replaying history.
 * No Spring injection, direct SQL, network calls or wall-clock calls belong in this class.
 * Human approval happens through the API/database; this workflow follows committed stage signals.
 */
public class ReviewWorkflowImpl implements ReviewWorkflow {
    private record Event(long version,String status) {}
    // This queue is workflow-local state reconstructed from recorded signals on replay;
    // it is not an independent broker. lastVersion prevents repeated event processing.
    private final ArrayDeque<Event> events=new ArrayDeque<>();
    private long lastVersion=-1;
    private String status="WAITING";
    // An Activity stub schedules external work. Replay consumes recorded Activity outcomes
    // instead of blindly re-sending email. A retry/new execution can still repeat a side effect.
    // Timeouts: one attempt 60 seconds; all retries together at most seven days.
    private final ReviewActivities activities=Workflow.newActivityStub(ReviewActivities.class,
        ActivityOptions.newBuilder().setStartToCloseTimeout(Duration.ofSeconds(60))
            .setScheduleToCloseTimeout(Duration.ofDays(7))
            .setRetryOptions(RetryOptions.newBuilder().setInitialInterval(Duration.ofSeconds(2)).setMaximumInterval(Duration.ofMinutes(5)).build()).build());
    // @Override asks the compiler to check the interface method signature.
    // A duplicate can enter before processing; run() checks lastVersion again when dequeuing.
    @Override public void changed(long version,String status){if(version>lastVersion) events.add(new Event(version,status));}
    @Override public String stage(){return status;}
    // Wait for either a new stage or a durable timer. Workflow.await is not Thread.sleep;
    // Temporal persists timer/history state, so a process restart does not erase the wait.
    @Override public void run(String assessmentId,long reminderSeconds){
        int reminder=0;
        while(true){
            boolean received=Workflow.await(Duration.ofSeconds(Math.max(1,reminderSeconds)),()->!events.isEmpty());
            if(received){
                Event event=events.remove();
                if(event.version()<=lastVersion) continue;
                // Reset the reminder sequence when a newer transition is processed. Draft-only saves
                // do not produce signals. COMPLETED ends after its notification Activity succeeds.
                lastVersion=event.version();status=event.status();reminder=0;
                activities.notifyStage(assessmentId,lastVersion,status,0);
                if(status.equals("COMPLETED")) return;
            } else if(!status.equals("WAITING")) {
                activities.notifyStage(assessmentId,lastVersion,status,++reminder);
            }
        }
    }
}
