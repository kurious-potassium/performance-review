package com.example.performancereview.config;
import org.springframework.context.annotation.*;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
/**
 * Creates the OpenAPI description and Swagger bearer-token input.
 * The actual access rules are in SecurityConfig and ReviewPolicy, not this documentation.
 */
@Configuration
public class OpenApiConfig {
    @Bean OpenAPI api(){return new OpenAPI().info(new Info().title("Performance Review API").version("1.0").description("Draft, submit, return, review and complete performance assessments. Commands require Idempotency-Key and current version."))
        .components(new Components().addSecuritySchemes("bearerAuth",new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")));}
}
