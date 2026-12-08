package com.example.performancereview.health;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webflux.test.autoconfigure.WebFluxTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Web slice: routing + security configuration + JSON, without real database/server sockets.
 * The test-only signing secret is a fixture, never an application credential.
 */
@WebFluxTest(controllers=HealthController.class, properties={"app.jwt-secret=test-only-secret-at-least-32-bytes-long", "app.jwt-issuer=performance-review"})
@org.springframework.context.annotation.Import(com.example.performancereview.security.SecurityConfig.class)
class HealthControllerTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void healthReturnsUpAsJson() {
        webTestClient.get()
                .uri("/api/health")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP");
    }

    @Test
    void healthRejectsPost() {
        webTestClient.post()
                .uri("/api/health")
                .exchange()
                .expectStatus().isEqualTo(405);
    }
}
