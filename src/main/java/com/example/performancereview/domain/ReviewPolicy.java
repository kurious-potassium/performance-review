package com.example.performancereview.domain;

import static com.example.performancereview.domain.Models.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.UUID;

/**
 * Pure business decisions: no SQL, no Spring bean, and no external side effects.
 * Keeping these rules separate lets JUnit exercise transitions without a server.
 * The caller supplies persisted assessment state plus the authenticated actor.
 */
public final class ReviewPolicy {
    private ReviewPolicy() {}
    // Read access includes participants and admin. Approval rights are deliberately narrower.
    public static boolean canView(Assessment a, UUID actor, Role role) {
        return role == Role.ADMIN || actor.equals(a.employeeId()) || actor.equals(a.managerId()) || actor.equals(a.seniorId());
    }
    // Order matters: assigned actor -> current version -> editable stage -> required content.
    // A valid JWT or manager role alone does not authorize reviewing any assessment.
    public static Status transition(Assessment a, UUID actor, Role role, Command c) {
        boolean employeeAction = c.action()==Action.SAVE_DRAFT || c.action()==Action.SUBMIT;
        boolean managerAction = c.action()==Action.SAVE_MANAGER || c.action()==Action.RETURN || c.action()==Action.SUBMIT_MANAGER;
        // The nested conditional operator chooses the actor rule for this action category.
        // Use equals for UUID values; == is appropriate for enum constants.
        boolean allowed = employeeAction ? actor.equals(a.employeeId()) : managerAction
            ? actor.equals(a.managerId()) && role==Role.MANAGER : actor.equals(a.seniorId()) && role==Role.SENIOR_MANAGER;
        if (!allowed) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"You are not assigned to this review stage");
        // The client must acknowledge the latest persisted version before changing state.
        if (a.version()!=c.version()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Stale version; reload the assessment");
        boolean editable = employeeAction ? a.status()==Status.DRAFT || a.status()==Status.RETURNED
            : managerAction ? a.status()==Status.MANAGER_REVIEW : a.status()==Status.SENIOR_REVIEW;
        if (!editable) throw new ResponseStatusException(HttpStatus.CONFLICT,"Assessment is locked for this action");
        if (c.action()==Action.SUBMIT && (a.summary().isBlank() || a.goals().isEmpty()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Save a summary and at least one goal before submitting");
        if (c.action()==Action.RETURN && (c.feedback()==null || c.feedback().isBlank()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Return feedback is required");
        if ((c.action()==Action.SUBMIT_MANAGER || c.action()==Action.COMPLETE) &&
            (c.feedback()==null || c.feedback().isBlank() || c.rating()==null))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Feedback and rating are required");
        if (c.action()==Action.SAVE_DRAFT && (c.summary()==null || c.goals()==null))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Draft requires summary and goals");
        // Java 17 switch expression produces a value. Draft saves keep their existing status.
        // This method only decides the next status; ReviewService persists it.
        return switch(c.action()) {
            case SAVE_DRAFT, SAVE_MANAGER, SAVE_SENIOR -> a.status();
            case SUBMIT -> Status.MANAGER_REVIEW;
            case RETURN -> Status.RETURNED;
            case SUBMIT_MANAGER -> Status.SENIOR_REVIEW;
            case COMPLETE -> Status.COMPLETED;
        };
    }
}
