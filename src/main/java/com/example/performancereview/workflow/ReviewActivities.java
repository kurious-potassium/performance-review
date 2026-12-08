package com.example.performancereview.workflow;
import io.temporal.activity.ActivityInterface;
/**
 * Side-effect contract: Workflow code calls this proxy; an Activity worker executes
 * the real SMTP/database implementation. Activities may retry, so side effects need deduplication.
 */
@ActivityInterface
public interface ReviewActivities {
    void notifyStage(String assessmentId,long version,String status,int reminder);
}
