package com.example.performancereview.config;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.UUID;
import java.time.LocalDate;

/**
 * Opt-in local demo seeding. This configuration is absent unless bootstrap is enabled.
 * Existing accounts are preserved; changing BOOTSTRAP_PASSWORD does not reset their hashes.
 */
@Configuration
@ConditionalOnProperty(name="app.bootstrap.enabled",havingValue="true")
public class DemoBootstrap {
    // ApplicationRunner runs during startup after context creation. DependsOn ensures
    // the schema exists before seeding. Blocking here is on the startup thread, not Netty.
    // args -> {...} is a lambda implementing ApplicationRunner's single abstract method.
    @Bean @DependsOn("flyway")
    ApplicationRunner seed(DatabaseClient db,PasswordEncoder encoder,@Value("${app.bootstrap.password}") String password){
        return args->{
            if(password.length()<12 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72) throw new IllegalArgumentException("BOOTSTRAP_PASSWORD must be 12+ characters and <=72 UTF-8 bytes");
            String hash=encoder.encode(password);
            String[] roles={"ADMIN","SENIOR_MANAGER","MANAGER","EMPLOYEE","EMPLOYEE"};
            String[] emails={"admin@example.test","senior@example.test","manager@example.test","employee@example.test","other@example.test"};
            // Create parents before children to satisfy foreign keys. Fixed demo UUIDs and
            // ON CONFLICT DO NOTHING make seeding repeatable; production creates random UUIDs.
            for(int i=0;i<roles.length;i++){
                UUID id=new UUID(0,i+1);UUID manager=i==2?new UUID(0,2):i>=3?new UUID(0,3):null;
                var s=db.sql("INSERT INTO employees(id,name,email,password_hash,role,manager_id) VALUES(:id,:name,:email,:hash,:role,:manager) ON CONFLICT DO NOTHING")
                    .bind("id",id).bind("name",roles[i]+" Demo "+i).bind("email",emails[i]).bind("hash",hash).bind("role",roles[i]);
                s=manager==null?s.bindNull("manager",UUID.class):s.bind("manager",manager);
                s.fetch().rowsUpdated().block(java.time.Duration.ofSeconds(15));
            }
            db.sql("INSERT INTO review_cycles(id,name,starts_on,ends_on) VALUES(:id,'Demo Review Cycle',:start,:end) ON CONFLICT DO NOTHING")
                .bind("id",new UUID(0,100)).bind("start",LocalDate.now().minusDays(1)).bind("end",LocalDate.now().plusMonths(3))
                .fetch().rowsUpdated().block(java.time.Duration.ofSeconds(15));
        };
    }
}
