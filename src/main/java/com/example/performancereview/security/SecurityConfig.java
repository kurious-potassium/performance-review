package com.example.performancereview.security;
import java.nio.charset.StandardCharsets;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

/**
 * Defines security infrastructure beans. The filter chain runs before controllers.
 * JWT signature/issuer/expiry verification authenticates a caller; domain checks authorize actions.
 * Node comparison: JWT middleware plus password and token provider registrations.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {
    // @Bean registers the returned object in Spring. BCrypt cost 12 controls hashing work;
    // BCrypt hashes passwords one-way, while HMAC signs JWTs using a shared secret.
    @Bean PasswordEncoder passwordEncoder(){return new BCryptPasswordEncoder(12);}
    private SecretKeySpec key(String secret){
        if(secret.getBytes(StandardCharsets.UTF_8).length<32) throw new IllegalArgumentException("JWT_SECRET must contain at least 32 bytes");
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256");
    }
    @Bean JwtEncoder encoder(@Value("${app.jwt-secret}") String secret){return new NimbusJwtEncoder(new ImmutableSecret<>(key(secret)));}
    // The configured issuer is checked in addition to the signature and token timestamps.
    @Bean ReactiveJwtDecoder decoder(@Value("${app.jwt-secret}") String secret,@Value("${app.jwt-issuer}") String issuer){
        var decoder=NimbusReactiveJwtDecoder.withSecretKey(key(secret)).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));return decoder;
    }
    // This API uses explicit Authorization headers, no cookie session/form/basic login.
    // CSRF is disabled for that design, not as a general rule for browser applications.
    // NoOpServerSecurityContextRepository prevents session storage of authentication.
    // Public routes are matched first; everything else must be authenticated.
    @Bean SecurityWebFilterChain security(ServerHttpSecurity http){
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
            .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable).formLogin(ServerHttpSecurity.FormLoginSpec::disable)
            .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
            .authorizeExchange(a->a.pathMatchers("/api/health","/api/auth/login","/actuator/health","/actuator/health/**","/swagger-ui.html","/swagger-ui/**","/v3/api-docs/**").permitAll().anyExchange().authenticated())
            .oauth2ResourceServer(o->o.jwt(j->{})).build();
    }
}
