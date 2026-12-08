package com.example.performancereview.domain;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;

/**
 * Shared API data shapes and enums, grouped in one namespace for this small application.
 * These are DTOs, not JPA entities. SQL-to-DTO mapping is explicit in the services.
 * Nested records/enums are implicitly static: no Models instance is required.
 * Node comparison: DTO classes and string-union types, with actual Java runtime types.
 */
public final class Models {
    // A private constructor prevents instantiating this container of types.
    private Models() {}
    // Enums restrict values; role answers who someone is, status says where a review is,
    // and action says what a request wants to do. They are different concepts.
    public enum Role { EMPLOYEE, MANAGER, SENIOR_MANAGER, ADMIN }
    public enum Status { DRAFT, MANAGER_REVIEW, RETURNED, SENIOR_REVIEW, COMPLETED }
    public enum Action { SAVE_DRAFT, SUBMIT, SAVE_MANAGER, RETURN, SUBMIT_MANAGER, SAVE_SENIOR, COMPLETE }
    // Public output omits password_hash. Never return EmployeeInput as a response.
    public record Employee(UUID id, String name, String email, Role role, UUID managerId, boolean active) {}
    // Jakarta constraints run when the controller applies @Valid to the request body.
    // Password character length is checked here; the service also checks UTF-8 byte length.
    public record EmployeeInput(@NotBlank @Size(max=120) String name, @NotBlank @Email @Size(max=254) String email,
        @NotBlank @Size(min=12,max=72) String password, @NotNull Role role, UUID managerId) {}
    public record Login(@NotBlank @Email String email, @NotBlank @Size(max=72) String password) {}
    // accessToken is a signed bearer credential; expiresIn is a duration in seconds.
    public record Token(String accessToken, String tokenType, long expiresIn) {}
    // LocalDate represents a calendar date with no clock/time zone. Instant below is a point in time.
    public record Cycle(UUID id, String name, LocalDate startsOn, LocalDate endsOn) {}
    public record CycleInput(@NotBlank @Size(max=120) String name, @NotNull LocalDate startsOn, @NotNull LocalDate endsOn) {}
    public record Goal(UUID id, String title, String description, int progress) {}
    public record GoalInput(@NotBlank @Size(max=200) String title, @NotNull @Size(max=4000) String description,
        @Min(0) @Max(100) int progress) {}
    public record CreateAssessment(@NotNull UUID cycleId) {}
    // A single command envelope supports all workflow actions. Action-specific requirements
    // are checked in ReviewPolicy. Boxed Long can be null, allowing @NotNull to reject
    // a missing version; primitive long would silently default to zero during binding.
    // List<...> is a generic list. Element @NotNull rejects null entries; @Valid checks each goal.
    public record Command(@NotNull Action action, @NotNull @Min(0) Long version, @Size(max=10000) String summary,
        @Size(max=30) List<@NotNull @Valid GoalInput> goals, @Size(max=10000) String feedback, @Min(1) @Max(5) Integer rating) {}
    // Full read DTO: the service combines one assessment row and its separately stored goals.
    // Nullable Integer ratings distinguish not-yet-rated from a valid numeric rating.
    public record Assessment(UUID id, UUID employeeId, UUID cycleId, UUID managerId, UUID seniorId, Status status,
        String summary, List<Goal> goals, String managerFeedback, Integer managerRating,
        String seniorFeedback, Integer seniorRating, long version, Instant createdAt, Instant updatedAt) {}
    public record Audit(long id, UUID actorId, String action, String fromStatus, String toStatus, long version, Instant createdAt) {}
}
