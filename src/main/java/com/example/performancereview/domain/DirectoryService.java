package com.example.performancereview.domain;
import static com.example.performancereview.domain.Models.*;
import java.util.*;
import java.time.LocalDate;
import io.r2dbc.spi.Row;
import org.springframework.stereotype.Service;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.*;
import reactor.core.scheduler.Schedulers;
/**
 * Employee account/hierarchy and review-cycle operations using reactive SQL.
 * The controller restricts administration; this service validates the domain inputs.
 * No password hash is included in the Employee DTO returned to callers.
 */
@Service
public class DirectoryService {
    private final DatabaseClient db; private final PasswordEncoder encoder;
    public DirectoryService(DatabaseClient db,PasswordEncoder encoder){this.db=db;this.encoder=encoder;}
    // Explicit row mapping is the equivalent of shaping a raw SQL result into a DTO in Node.
    public static Employee employee(Row r) { return new Employee(r.get("id",UUID.class),r.get("name",String.class),r.get("email",String.class),Role.valueOf(r.get("role",String.class)),r.get("manager_id",UUID.class),r.get("active",Boolean.class)); }
    public Mono<Employee> get(UUID id){return db.sql("SELECT * FROM employees WHERE id=:id").bind("id",id).map((r,m)->employee(r)).one().switchIfEmpty(Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND,"Employee not found")));}
    public Flux<Employee> list(){return db.sql("SELECT * FROM employees ORDER BY name LIMIT 500").map((r,m)->employee(r)).all();}
    // Byte length matters to BCrypt: a Unicode string can use more bytes than characters.
    // Validate the required parent role before paying the cost of password hashing.
    public Mono<Employee> create(EmployeeInput in){
        if(in.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72) return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST,"Password exceeds BCrypt byte limit"));
        Mono<Void> hierarchy;
        if(in.role()==Role.EMPLOYEE || in.role()==Role.MANAGER) {
            if(in.managerId()==null) return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST,"Manager assignment required"));
            Role expected=in.role()==Role.EMPLOYEE?Role.MANAGER:Role.SENIOR_MANAGER;
            hierarchy=get(in.managerId()).flatMap(m->m.role()==expected && m.active()?Mono.empty():Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid manager role")));
        } else {
            if(in.managerId()!=null) return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST,"This role cannot have a manager assignment"));
            hierarchy=Mono.empty();
        }
        // fromCallable delays hashing; subscribeOn runs that task on boundedElastic.
        // BCrypt is synchronous and expensive. Wrapping an already-executed hash in Mono.just
        // would still perform that work on the request thread.
        return hierarchy.then(Mono.fromCallable(()->encoder.encode(in.password())).subscribeOn(Schedulers.boundedElastic())).flatMap(hash->{
            UUID id=UUID.randomUUID();var s=db.sql("INSERT INTO employees(id,name,email,password_hash,role,manager_id) VALUES(:id,:name,:email,:hash,:role,:manager) RETURNING *")
                .bind("id",id).bind("name",in.name()).bind("email",in.email().toLowerCase(Locale.ROOT)).bind("hash",hash).bind("role",in.role().name());
            s=in.managerId()==null?s.bindNull("manager",UUID.class):s.bind("manager",in.managerId());return s.map((r,m)->employee(r)).one();
        });
    }
    public Flux<Cycle> cycles(){return db.sql("SELECT * FROM review_cycles ORDER BY starts_on DESC LIMIT 100").map((r,m)->new Cycle(r.get("id",UUID.class),r.get("name",String.class),r.get("starts_on",LocalDate.class),r.get("ends_on",LocalDate.class))).all();}
    // Cross-field validation belongs here: individual field annotations cannot establish
    // that endsOn is on/after startsOn. The database repeats this as a CHECK constraint.
    public Mono<Cycle> createCycle(CycleInput c){
        if(c.endsOn().isBefore(c.startsOn())) return Mono.error(new ResponseStatusException(HttpStatus.BAD_REQUEST,"Cycle end must follow start"));
        UUID id=UUID.randomUUID(); return db.sql("INSERT INTO review_cycles(id,name,starts_on,ends_on) VALUES(:id,:name,:start,:end)").bind("id",id).bind("name",c.name()).bind("start",c.startsOn()).bind("end",c.endsOn()).fetch().rowsUpdated().thenReturn(new Cycle(id,c.name(),c.startsOn(),c.endsOn()));
    }
}
