package com.example.performancereview.api;
import static com.example.performancereview.domain.Models.*;
import com.example.performancereview.domain.*;
import com.example.performancereview.security.AuthService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

/**
 * HTTP adapter: binds inputs, resolves the authenticated actor and delegates to services.
 * @RequestMapping prefixes paths with /api. Returning a publisher lets WebFlux write JSON.
 * @SecurityRequirement documents Swagger authentication; it does not enforce security.
 * Node comparison: Nest controller + request DTO validation + guard/service calls.
 */
@RestController
@RequestMapping("/api")
@SecurityRequirement(name="bearerAuth")
public class ReviewController {
    private final DirectoryService directory;private final ReviewService reviews;private final AuthService auth;
    public ReviewController(DirectoryService directory,ReviewService reviews,AuthService auth){this.directory=directory;this.reviews=reviews;this.auth=auth;}
    // JWT subject identifies the user; current role and active flag are read from PostgreSQL.
    // Never accept employeeId/role from request JSON as the identity of the caller.
    private Mono<Employee> actor(Jwt jwt){return directory.get(UUID.fromString(jwt.getSubject())).flatMap(e->e.active()?Mono.just(e):Mono.error(new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Account inactive")));}
    // This is resource-independent role authorization; review assignment checks live in policy.
    private Mono<Employee> admin(Jwt jwt){return actor(jwt).flatMap(e->e.role()==Role.ADMIN?Mono.just(e):Mono.error(new ResponseStatusException(HttpStatus.FORBIDDEN,"Admin access required")));}
    // @RequestBody deserializes JSON; @Valid applies the DTO constraints before delegation.
    @PostMapping("/auth/login") public Mono<Token> login(@Valid @RequestBody Login input){return auth.login(input);}
    @GetMapping("/me") public Mono<Employee> me(@AuthenticationPrincipal Jwt jwt){return actor(jwt);}
    @GetMapping("/employees") public Flux<Employee> employees(@AuthenticationPrincipal Jwt jwt){return admin(jwt).flatMapMany(e->directory.list());}
    @PostMapping("/employees") @ResponseStatus(HttpStatus.CREATED)
    public Mono<Employee> createEmployee(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody EmployeeInput input){return admin(jwt).flatMap(e->directory.create(input));}
    @GetMapping("/cycles") public Flux<Cycle> cycles(@AuthenticationPrincipal Jwt jwt){return actor(jwt).flatMapMany(e->directory.cycles());}
    @PostMapping("/cycles") @ResponseStatus(HttpStatus.CREATED)
    public Mono<Cycle> createCycle(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody CycleInput input){return admin(jwt).flatMap(e->directory.createCycle(input));}
    @PostMapping("/assessments") @ResponseStatus(HttpStatus.CREATED)
    public Mono<Assessment> create(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody CreateAssessment input){return actor(jwt).flatMap(e->reviews.create(e.id(),input.cycleId()));}
    @GetMapping("/assessments") public Flux<Assessment> list(@AuthenticationPrincipal Jwt jwt){return actor(jwt).flatMapMany(e->reviews.list(e.id(),e.role()));}
    @GetMapping("/assessments/{id}") public Mono<Assessment> get(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id){return actor(jwt).flatMap(e->reviews.get(id,e.id(),e.role()));}
    // @PathVariable binds the UUID in the URL; @RequestHeader reads the retry key.
    // @AuthenticationPrincipal supplies the Jwt already validated by Spring Security.
    // The service, not this HTTP method, owns the complete database transaction.
    @PostMapping("/assessments/{id}/commands")
    public Mono<Assessment> command(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Command input){return actor(jwt).flatMap(e->reviews.command(id,e.id(),e.role(),key,input));}
    @GetMapping("/assessments/{id}/audit") public Flux<Audit> audit(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id){return actor(jwt).flatMapMany(e->reviews.audit(id,e.id(),e.role()));}
}
