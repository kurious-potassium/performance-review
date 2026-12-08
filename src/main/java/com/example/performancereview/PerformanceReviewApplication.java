package com.example.performancereview;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Application entry point: Spring creates its context, scans this package and its
 * subpackages, and auto-configures the reactive HTTP server from our dependencies.
 * Node/Nest comparison: main.ts calling NestFactory.create(...) and app.listen(...).
 */
@SpringBootApplication
public class PerformanceReviewApplication {

    // static allows the Java launcher to call this without constructing an object.
    // The .class expression below passes type metadata, not a new instance.
    public static void main(String[] args) {
        SpringApplication.run(PerformanceReviewApplication.class, args);
    }
}
