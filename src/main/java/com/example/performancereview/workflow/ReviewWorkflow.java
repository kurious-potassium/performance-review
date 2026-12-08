package com.example.performancereview.workflow;
import io.temporal.workflow.*;
/**
 * Temporal workflow contract, not a Spring HTTP controller. A workflow stub is a proxy
 * whose calls are recorded/sent through Temporal rather than ordinary local method calls.
 */
@WorkflowInterface
public interface ReviewWorkflow {
    // Entry point for one assessment lifecycle; the method may remain unfinished for days.
    @WorkflowMethod void run(String assessmentId,long reminderSeconds);
    // Signals durably deliver state-change events. They do not return a business result.
    @SignalMethod void changed(long version,String status);
    // Query reads workflow-local progress without changing it; PostgreSQL remains authoritative.
    @QueryMethod String stage();
}
