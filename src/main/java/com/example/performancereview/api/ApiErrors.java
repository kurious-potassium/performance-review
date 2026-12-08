package com.example.performancereview.api;
import java.time.Instant;
import java.util.Map;
import org.slf4j.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.*;
/**
 * Shared controller exception translation, similar to a Nest exception filter.
 * Expected failures get useful messages; unexpected failures log details server-side only.
 * Security filters execute earlier, so their 401 responses need not use this JSON shape.
 */
@RestControllerAdvice
public class ApiErrors {
    private static final Logger log=LoggerFactory.getLogger(ApiErrors.class);
    // ResponseEntity controls status + body. Map values have different types, hence Object.
    private ResponseEntity<Map<String,Object>> error(HttpStatusCode code,String message,ServerWebExchange exchange){
        return ResponseEntity.status(code).body(Map.of("status",code.value(),"message",message,"path",exchange.getRequest().getPath().value(),"timestamp",Instant.now().toString(),"requestId",exchange.getRequest().getId()));
    }
    // Java Streams here transform an in-memory error list; they are not Reactor streams.
    @ExceptionHandler(WebExchangeBindException.class)
    ResponseEntity<?> validation(WebExchangeBindException e,ServerWebExchange exchange){
        String detail=e.getFieldErrors().stream().map(f->f.getField()+": "+f.getDefaultMessage()).distinct().collect(java.util.stream.Collectors.joining("; "));
        return error(HttpStatus.BAD_REQUEST,detail,exchange);
    }
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> status(ResponseStatusException e,ServerWebExchange exchange){return error(e.getStatusCode(),e.getReason()==null?"Request rejected":e.getReason(),exchange);}
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<?> conflict(DataIntegrityViolationException e,ServerWebExchange exchange){return error(HttpStatus.CONFLICT,"Duplicate record or invalid database reference",exchange);}
    // ResponseEntity<?> means the response body type is unspecified to this caller.
    // Keep database internals and exception traces out of the public error message.
    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected(Exception e,ServerWebExchange exchange){log.error("Request {} failed",exchange.getRequest().getId(),e);return error(HttpStatus.INTERNAL_SERVER_ERROR,"Unexpected server error",exchange);}
}
