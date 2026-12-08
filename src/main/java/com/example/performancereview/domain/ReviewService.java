package com.example.performancereview.domain;

import static com.example.performancereview.domain.Models.*;
import java.time.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import io.r2dbc.spi.Row;
import org.springframework.stereotype.Service;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import reactor.core.publisher.*;
import tools.jackson.databind.ObjectMapper;

/**
 * Application service and explicit reactive SQL persistence for assessments.
 * There is no separate Repository interface in this submission: DatabaseClient lives here.
 * Public methods return publishers; Spring WebFlux subscribes at the HTTP boundary.
 * Node comparison: a Nest service orchestrating parameterized SQL inside a transaction.
 */
@Service
public class ReviewService {
    private final DatabaseClient db;
    private final TransactionalOperator tx;
    private final ObjectMapper json;
    // Constructor injection: Spring supplies the client, transaction manager and JSON mapper.
    // final fields keep collaborator references stable; they do not make those objects immutable.
    public ReviewService(DatabaseClient db, org.springframework.transaction.ReactiveTransactionManager manager, ObjectMapper json) {
        this.db=db; this.tx=TransactionalOperator.create(manager); this.json=json;
    }
    // PostgreSQL TIMESTAMPTZ is read as OffsetDateTime and normalized to an Instant.
    static Instant instant(Row r,String key) { return r.get(key,OffsetDateTime.class).toInstant(); }
    // Map the main row first with an empty goal list; withGoals enriches the DTO afterward.
    private Assessment map(Row r) {
        return new Assessment(r.get("id",UUID.class),r.get("employee_id",UUID.class),r.get("cycle_id",UUID.class),
            r.get("manager_id",UUID.class),r.get("senior_id",UUID.class),Status.valueOf(r.get("status",String.class)),
            r.get("summary",String.class),List.of(),r.get("manager_feedback",String.class),r.get("manager_rating",Integer.class),
            r.get("senior_feedback",String.class),r.get("senior_rating",Integer.class),r.get("version",Long.class),instant(r,"created_at"),instant(r,"updated_at"));
    }
    // all() returns Flux<Goal>; collectList() produces Mono<List<Goal>>.
    // map transforms the list into a new record; it does not mutate the original record.
    private Mono<Assessment> withGoals(Assessment a) {
        return db.sql("SELECT * FROM goals WHERE assessment_id=:id ORDER BY id").bind("id",a.id())
            .map((r,m)->new Goal(r.get("id",UUID.class),r.get("title",String.class),r.get("description",String.class),r.get("progress",Integer.class)))
            .all().collectList().map(g->new Assessment(a.id(),a.employeeId(),a.cycleId(),a.managerId(),a.seniorId(),a.status(),a.summary(),g,
                a.managerFeedback(),a.managerRating(),a.seniorFeedback(),a.seniorRating(),a.version(),a.createdAt(),a.updatedAt()));
    }
    // Only a fixed SQL fragment is concatenated; user values use bound parameters.
    // FOR UPDATE holds a row lock until the surrounding transaction commits/rolls back.
    // switchIfEmpty converts a missing row into an HTTP-aware error signal.
    private Mono<Assessment> load(UUID id,boolean lock) {
        return db.sql("SELECT * FROM assessments WHERE id=:id"+(lock?" FOR UPDATE":"")).bind("id",id)
            .map((r,m)->map(r)).one().switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND,"Assessment not found")))
            .flatMap(this::withGoals);
    }
    // The read transaction holds the assessment lock while loading goals, so a concurrent
    // command cannot replace that assessment's goals halfway through this response assembly.
    public Mono<Assessment> get(UUID id, UUID actor, Role role) {
        return load(id,true).flatMap(a->ReviewPolicy.canView(a,actor,role)?Mono.just(a):Mono.error(new ResponseStatusException(HttpStatus.FORBIDDEN,"Assessment access denied"))).as(tx::transactional);
    }
    // Filter at the database; do not fetch everyone's assessments and rely on the client.
    // concatMap loads each result's goals sequentially. This is a bounded N+1 query pattern,
    // not a batch-optimized read model; list pagination/batching are future improvements.
    public Flux<Assessment> list(UUID actor,Role role) {
        String sql=role==Role.ADMIN?"SELECT * FROM assessments ORDER BY created_at DESC LIMIT 200":
            "SELECT * FROM assessments WHERE employee_id=:actor OR manager_id=:actor OR senior_id=:actor ORDER BY created_at DESC LIMIT 200";
        var spec=db.sql(sql); if(role!=Role.ADMIN) spec=spec.bind("actor",actor);
        return spec.map((r,m)->map(r)).all().concatMap(this::withGoals);
    }
    // Validate the active cycle and hierarchy, then snapshot assigned reviewer IDs.
    // ON CONFLICT handles racing create requests; audit CREATE only when a new row is inserted.
    // The whole reactive chain is wrapped by TransactionalOperator at the end.
    public Mono<Assessment> create(UUID actor,UUID cycle) {
        // The employee/cycle uniqueness constraint makes duplicate creation safe, including concurrent requests.
        return db.sql("""
            SELECT e.manager_id, m.manager_id senior_id FROM employees e
            JOIN employees m ON m.id=e.manager_id AND m.role='MANAGER' AND m.active
            JOIN employees s ON s.id=m.manager_id AND s.role='SENIOR_MANAGER' AND s.active
            JOIN review_cycles c ON c.id=:cycle AND CURRENT_DATE BETWEEN c.starts_on AND c.ends_on
            WHERE e.id=:actor AND e.active AND e.role='EMPLOYEE'
            """).bind("actor",actor).bind("cycle",cycle).map((r,m)->Map.of("manager",r.get("manager_id",UUID.class),"senior",r.get("senior_id",UUID.class)))
            .one().switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST,"Active cycle and employee-manager-senior hierarchy required")))
            .flatMap(h->{ UUID id=UUID.randomUUID(); return db.sql("""
                INSERT INTO assessments(id,employee_id,cycle_id,manager_id,senior_id,status)
                VALUES(:id,:actor,:cycle,:manager,:senior,'DRAFT') ON CONFLICT(employee_id,cycle_id) DO NOTHING RETURNING id
                """).bind("id",id).bind("actor",actor).bind("cycle",cycle).bind("manager",h.get("manager")).bind("senior",h.get("senior"))
                .map((r,m)->r.get("id",UUID.class)).one()
                .flatMap(created->audit(created,actor,"CREATE",null,Status.DRAFT,0).thenReturn(created))
                .switchIfEmpty(db.sql("SELECT id FROM assessments WHERE employee_id=:actor AND cycle_id=:cycle")
                    .bind("actor",actor).bind("cycle",cycle).map((r,m)->r.get("id",UUID.class)).one())
                .flatMap(created->load(created,false)); }).as(tx::transactional);
    }
    // Idempotency-Key deduplicates retries; version rejects stale decisions. They solve
    // different problems. Receipts are scoped to assessment + actor + key.
    // The fingerprint is a SHA-256 digest of the normalized command DTO JSON, not a password hash.
    public Mono<Assessment> command(UUID id,UUID actor,Role role,String key,Command command) {
        if(key==null || !key.matches("[A-Za-z0-9._:-]{1,100}")) return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST,"Valid Idempotency-Key header required (1-100 characters)"));
        String fingerprint=hash(json.writeValueAsString(command));
        // Lock first, then inspect the receipt in the same transaction. A concurrent retry
        // waits and then sees the committed receipt instead of applying the command again.
        return load(id,true).flatMap(a->{
            if(!ReviewPolicy.canView(a,actor,role)) return Mono.error(new ResponseStatusException(HttpStatus.FORBIDDEN,"Assessment access denied"));
            return db.sql("SELECT fingerprint,response_json FROM command_receipts WHERE assessment_id=:id AND actor_id=:actor AND command_key=:key")
                .bind("id",id).bind("actor",actor).bind("key",key).map((r,m)->Map.of("hash",r.get("fingerprint",String.class),"body",r.get("response_json",String.class)))
                .one().flatMap(receipt->receipt.get("hash").equals(fingerprint)?Mono.just(json.readValue(receipt.get("body"),Assessment.class)):
                    Mono.error(new ResponseStatusException(HttpStatus.CONFLICT,"Idempotency key already used for different input")))
                // defer delays apply() until subscription AND only if no existing receipt was found.
                // Without it, eager policy evaluation could reject a valid retry after the state advanced.
                .switchIfEmpty(Mono.defer(()->apply(a,actor,role,command).flatMap(result->
                    db.sql("INSERT INTO command_receipts(assessment_id,actor_id,command_key,fingerprint,response_json) VALUES(:id,:actor,:key,:hash,:body)")
                        .bind("id",id).bind("actor",actor).bind("key",key).bind("hash",fingerprint).bind("body",json.writeValueAsString(result))
                        .fetch().rowsUpdated().thenReturn(result))));
        }).as(tx::transactional);
    }
    // Select only the fields editable by this action. The policy returns the next status.
    // This is invoked inside command()'s transaction, not directly by the controller.
    private Mono<Assessment> apply(Assessment a,UUID actor,Role role,Command c) {
        Status next=ReviewPolicy.transition(a,actor,role,c);
        String summary=c.action()==Action.SAVE_DRAFT?c.summary():a.summary();
        boolean manager=c.action()==Action.SAVE_MANAGER || c.action()==Action.SUBMIT_MANAGER || c.action()==Action.RETURN;
        boolean senior=c.action()==Action.SAVE_SENIOR || c.action()==Action.COMPLETE;
        String mf=manager?(c.feedback()==null?"":c.feedback()):a.managerFeedback();
        String sf=senior?(c.feedback()==null?"":c.feedback()):a.seniorFeedback();
        Integer mr=manager?c.rating():a.managerRating(), sr=senior?c.rating():a.seniorRating();
        var update=db.sql("""
            UPDATE assessments SET status=:status,summary=:summary,manager_feedback=:mf,manager_rating=:mr,
            senior_feedback=:sf,senior_rating=:sr,version=version+1,updated_at=now() WHERE id=:id AND version=:version
            """).bind("status",next.name()).bind("summary",summary).bind("mf",mf).bind("sf",sf).bind("id",a.id()).bind("version",a.version());
        // R2DBC bind() cannot represent null; bindNull supplies the intended SQL type explicitly.
        update=mr==null?update.bindNull("mr",Integer.class):update.bind("mr",mr);
        update=sr==null?update.bindNull("sr",Integer.class):update.bind("sr",sr);
        // Mono<Void> communicates completion/error with no value. Goal replacement is atomic
        // with the main update; a failure rolls back the delete and all inserts. IDs are regenerated.
        Mono<Void> goals=Mono.empty();
        if(c.action()==Action.SAVE_DRAFT) goals=db.sql("DELETE FROM goals WHERE assessment_id=:id").bind("id",a.id()).fetch().rowsUpdated()
            .thenMany(Flux.fromIterable(c.goals()).concatMap(g->db.sql("INSERT INTO goals(id,assessment_id,title,description,progress) VALUES(:id,:assessment,:title,:description,:progress)")
                .bind("id",UUID.randomUUID()).bind("assessment",a.id()).bind("title",g.title()).bind("description",g.description()).bind("progress",g.progress()).fetch().rowsUpdated())).then();
        // Only a status transition emits an outbox event. Draft saves still increment the
        // version and create audit/receipt rows, so workflow event versions can have gaps.
        Mono<Void> event=next==a.status()?Mono.empty():db.sql("INSERT INTO workflow_outbox(assessment_id,version,status) VALUES(:id,:version,:status)")
            .bind("id",a.id()).bind("version",a.version()+1).bind("status",next.name()).fetch().rowsUpdated().then();
        // then sequences completion without retaining the preceding result. Any error stops
        // this chain and causes transaction rollback. No SMTP/Temporal call occurs here.
        return update.fetch().rowsUpdated().flatMap(n->n==1?Mono.empty():Mono.error(new ResponseStatusException(HttpStatus.CONFLICT,"Concurrent update")))
            .then(goals).then(audit(a.id(),actor,c.action().name(),a.status(),next,a.version()+1)).then(event).then(load(a.id(),false));
    }
    // Write-side audit helper: records actor, action, states and the new version.
    // It records change metadata, not a full before/after diff of every field.
    private Mono<Void> audit(UUID id,UUID actor,String action,Status from,Status to,long version) {
        var s=db.sql("INSERT INTO audit_events(assessment_id,actor_id,action,from_status,to_status,version) VALUES(:id,:actor,:action,:from,:to,:version)")
            .bind("id",id).bind("actor",actor).bind("action",action).bind("to",to.name()).bind("version",version);
        s=from==null?s.bindNull("from",String.class):s.bind("from",from.name());return s.fetch().rowsUpdated().then();
    }
    // Overloaded method: same name, different parameter list. First check read permission,
    // then stream the ordered audit records. flatMapMany changes Mono into a Flux.
    public Flux<Audit> audit(UUID id,UUID actor,Role role) {
        return get(id,actor,role).flatMapMany(a->db.sql("SELECT * FROM audit_events WHERE assessment_id=:id ORDER BY id").bind("id",id)
            .map((r,m)->new Audit(r.get("id",Long.class),r.get("actor_id",UUID.class),r.get("action",String.class),r.get("from_status",String.class),r.get("to_status",String.class),r.get("version",Long.class),instant(r,"created_at"))).all());
    }
    // HexFormat turns digest bytes into a printable fingerprint. SHA-256 is built into Java;
    // wrap the checked algorithm-lookup exception as an unexpected runtime failure.
    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch(java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
