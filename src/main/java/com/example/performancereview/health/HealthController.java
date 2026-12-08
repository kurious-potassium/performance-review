package com.example.performancereview.health;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/**
 * A basic HTTP responsiveness endpoint. It does not check database or Temporal health.
 * WebFlux subscribes to the returned Mono and serializes its value as JSON.
 */
@RestController
public class HealthController {

    // Mono.just wraps an already-created value; it does not create a background thread.
    @GetMapping("/api/health")
    public Mono<HealthResponse> health() {
        return Mono.just(new HealthResponse("UP"));
    }
}
