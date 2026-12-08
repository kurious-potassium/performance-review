package com.example.performancereview.health;

/**
 * Response DTO: Java generates the constructor, status(), equals/hashCode/toString.
 * Record component references are final; records are not automatically deeply immutable.
 */
public record HealthResponse(String status) {
}
