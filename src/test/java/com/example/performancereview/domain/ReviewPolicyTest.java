package com.example.performancereview.domain;
import static com.example.performancereview.domain.Models.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;
/**
 * Plain JUnit unit tests of pure rules. No Spring context, SQL or network.
 * Fixtures supply known versions/actors; assertThrows verifies negative cases.
 */
class ReviewPolicyTest {
    final UUID employee=UUID.randomUUID(), manager=UUID.randomUUID(), senior=UUID.randomUUID();
    Assessment assessment(Status status){return new Assessment(UUID.randomUUID(),employee,UUID.randomUUID(),manager,senior,status,"Delivered project",
        List.of(new Goal(UUID.randomUUID(),"Quality","Improve reliability",80)),"",null,"",null,3,Instant.now(),Instant.now());}
    Command command(Action a){return new Command(a,3L,"Draft",List.of(new GoalInput("Goal","Detail",50)),"Feedback",4);}
    @Test void employeeCanSubmitDraftAndReturned(){
        for(Status s:List.of(Status.DRAFT,Status.RETURNED)) assertEquals(Status.MANAGER_REVIEW,ReviewPolicy.transition(assessment(s),employee,Role.EMPLOYEE,command(Action.SUBMIT)));
    }
    @Test void fullApprovalAndReturnTransitions(){
        assertEquals(Status.RETURNED,ReviewPolicy.transition(assessment(Status.MANAGER_REVIEW),manager,Role.MANAGER,command(Action.RETURN)));
        assertEquals(Status.SENIOR_REVIEW,ReviewPolicy.transition(assessment(Status.MANAGER_REVIEW),manager,Role.MANAGER,command(Action.SUBMIT_MANAGER)));
        assertEquals(Status.COMPLETED,ReviewPolicy.transition(assessment(Status.SENIOR_REVIEW),senior,Role.SENIOR_MANAGER,command(Action.COMPLETE)));
    }
    @Test void submittedAndCompletedStagesAreLocked(){
        for(Status s:List.of(Status.MANAGER_REVIEW,Status.SENIOR_REVIEW,Status.COMPLETED))
            assertEquals(409,assertThrows(ResponseStatusException.class,()->ReviewPolicy.transition(assessment(s),employee,Role.EMPLOYEE,command(Action.SAVE_DRAFT))).getStatusCode().value());
        assertThrows(ResponseStatusException.class,()->ReviewPolicy.transition(assessment(Status.SENIOR_REVIEW),manager,Role.MANAGER,command(Action.SAVE_MANAGER)));
        assertThrows(ResponseStatusException.class,()->ReviewPolicy.transition(assessment(Status.COMPLETED),senior,Role.SENIOR_MANAGER,command(Action.COMPLETE)));
    }
    @Test void unassignedManagerAndAdminCannotApprove(){
        assertEquals(403,assertThrows(ResponseStatusException.class,()->ReviewPolicy.transition(assessment(Status.MANAGER_REVIEW),UUID.randomUUID(),Role.MANAGER,command(Action.SUBMIT_MANAGER))).getStatusCode().value());
        assertThrows(ResponseStatusException.class,()->ReviewPolicy.transition(assessment(Status.MANAGER_REVIEW),manager,Role.ADMIN,command(Action.SUBMIT_MANAGER)));
    }
    @Test void staleVersionRejected(){assertEquals(409,assertThrows(ResponseStatusException.class,()->ReviewPolicy.transition(assessment(Status.DRAFT),employee,Role.EMPLOYEE,new Command(Action.SUBMIT,2L,null,null,null,null))).getStatusCode().value());}
    @Test void finalReviewRequiresRatingAndFeedback(){assertEquals(400,assertThrows(ResponseStatusException.class,()->ReviewPolicy.transition(assessment(Status.SENIOR_REVIEW),senior,Role.SENIOR_MANAGER,new Command(Action.COMPLETE,3L,null,null,"",null))).getStatusCode().value());}
    @Test void otherEmployeeCannotRead(){assertFalse(ReviewPolicy.canView(assessment(Status.DRAFT),UUID.randomUUID(),Role.EMPLOYEE));}
}
