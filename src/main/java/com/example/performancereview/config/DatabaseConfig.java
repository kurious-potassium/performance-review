package com.example.performancereview.config;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
/**
 * Flyway migrates the schema through JDBC during startup, outside reactive requests.
 * The application uses R2DBC for runtime data access; having a JDBC driver does not mean JPA.
 */
@Configuration
public class DatabaseConfig {
    // After creating this bean, Spring invokes migrate(). Existing versioned SQL files
    // are checksum-validated: introduce a new migration for schema changes, do not edit V1.
    @Bean(initMethod="migrate")
    Flyway flyway(@Value("${app.jdbc-url}") String url, @Value("${spring.r2dbc.username}") String user,
                  @Value("${spring.r2dbc.password}") String password) {
        return Flyway.configure().dataSource(url,user,password).locations("classpath:db/migration").load();
    }
}
