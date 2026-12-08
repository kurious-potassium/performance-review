package com.example.performancereview.security;
import static com.example.performancereview.domain.Models.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
/**
 * Local credential login: fetch account -> verify BCrypt -> issue one-hour signed JWT.
 * This is not a complete OAuth2 authorization server or SSO implementation.
 * JWT payloads are readable; signatures provide integrity, not payload encryption.
 */
@Service
public class AuthService {
    private final DatabaseClient db; private final PasswordEncoder passwords; private final JwtEncoder encoder; private final String issuer;
    public AuthService(DatabaseClient db,PasswordEncoder passwords,JwtEncoder encoder,@Value("${app.jwt-issuer}") String issuer){this.db=db;this.passwords=passwords;this.encoder=encoder;this.issuer=issuer;}
    // Use the same generic failure message for unknown users and incorrect passwords.
    // The current implementation does not normalize timing or implement login rate limiting.
    public Mono<Token> login(Login input){
        if(input.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72) return Mono.error(new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid credentials"));
        return db.sql("SELECT id,password_hash FROM employees WHERE email=:email AND active").bind("email",input.email().toLowerCase(Locale.ROOT))
            .map((r,m)->Map.of("id",r.get("id",UUID.class).toString(),"hash",r.get("password_hash",String.class))).one()
            .switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid credentials")))
            // Only the synchronous password check/token issuance is offloaded. The database read
            // is already reactive. Subject is the employee UUID; roles are checked from the DB later.
            .flatMap(user->Mono.fromCallable(()->{
                if(!passwords.matches(input.password(),user.get("hash"))) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid credentials");
                Instant now=Instant.now();var claims=JwtClaimsSet.builder().issuer(issuer).subject(user.get("id")).issuedAt(now).expiresAt(now.plusSeconds(3600)).build();
                return new Token(encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),claims)).getTokenValue(),"Bearer",3600);
            }).subscribeOn(Schedulers.boundedElastic()));
    }
}
