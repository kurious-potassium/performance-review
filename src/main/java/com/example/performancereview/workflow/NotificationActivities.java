package com.example.performancereview.workflow;
import java.util.*;
import java.time.Duration;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.slf4j.*;

/**
 * Spring-managed Activity implementation, registered with Temporal by TemporalBridge.
 * Synchronous SMTP and bounded reactive waits are allowed on this dedicated worker thread.
 * At-least-once delivery: a crash after SMTP accepts mail but before delivered_at commits
 * can send a duplicate on retry. The database and SMTP are not one atomic transaction.
 */
@Component
public class NotificationActivities implements ReviewActivities {
    private final DatabaseClient db;private final JavaMailSender mail;private final String from;
    private static final Logger log=LoggerFactory.getLogger(NotificationActivities.class);
    public NotificationActivities(DatabaseClient db,JavaMailSender mail,@Value("${app.mail-from}") String from){this.db=db;this.mail=mail;this.from=from;}
    @Override public void notifyStage(String id,long version,String status,int reminder){
        UUID assessment=UUID.fromString(id);
        // This method runs on a Temporal Activity worker, never a WebFlux event-loop thread.
        var data=db.sql("""
            SELECT a.status, e.email employee_email,m.email manager_email,s.email senior_email
            FROM assessments a JOIN employees e ON e.id=a.employee_id
            JOIN employees m ON m.id=a.manager_id JOIN employees s ON s.id=a.senior_id WHERE a.id=:id
            """).bind("id",assessment).fetch().one().block(Duration.ofSeconds(10));
        if(data==null) throw new IllegalStateException("Assessment not found");
        // Skip obsolete requests if humans have already advanced the authoritative DB state.
        // This is why very fast demo transitions may produce only completion mail.
        if(!status.equals(data.get("status"))) return; // Do not send obsolete approval requests.
        // Manager reminders escalate to the senior starting at reminder 3. Reminder 0 means
        // the initial stage notification; completion always targets all three participants.
        List<String> recipients=switch(status){
            case "MANAGER_REVIEW" -> reminder>=3?List.of((String)data.get("manager_email"),(String)data.get("senior_email")):List.of((String)data.get("manager_email"));
            case "SENIOR_REVIEW" -> List.of((String)data.get("senior_email"));
            case "RETURNED" -> List.of((String)data.get("employee_email"));
            case "COMPLETED" -> List.of((String)data.get("employee_email"),(String)data.get("manager_email"),(String)data.get("senior_email"));
            default -> List.of();
        };
        for(String recipient:recipients){
            // Idempotency for a delivery is scoped to assessment + event version + reminder + recipient.
            String key=id+":"+version+":"+reminder+":"+recipient;
            String subject=(reminder>0?"Reminder "+reminder+": ":"")+"Performance review "+status;
            db.sql("INSERT INTO notifications(notification_key,assessment_id,recipient,subject) VALUES(:key,:id,:to,:subject) ON CONFLICT DO NOTHING")
                .bind("key",key).bind("id",assessment).bind("to",recipient).bind("subject",subject).fetch().rowsUpdated().block(Duration.ofSeconds(10));
            Boolean sent=db.sql("SELECT delivered_at IS NOT NULL AS sent FROM notifications WHERE notification_key=:key").bind("key",key)
                .map((r,m)->r.get("sent",Boolean.class)).one().block(Duration.ofSeconds(10));
            if(Boolean.TRUE.equals(sent)) continue;
            SimpleMailMessage message=new SimpleMailMessage();message.setFrom(from);message.setTo(recipient);message.setSubject(subject);
            message.setText("Assessment "+id+" is "+status+". Sign in to the Performance Review API to view your assigned review. This message contains no assessment content.");
            // Only record success after SMTP accepts the message. Do not hold a database transaction
            // open around network mail delivery; retries consult the notification record.
            mail.send(message);
            db.sql("UPDATE notifications SET delivered_at=now() WHERE notification_key=:key").bind("key",key).fetch().rowsUpdated().block(Duration.ofSeconds(10));
            log.info("Delivered review notification assessment={} stage={} reminder={}",id,status,reminder);
        }
    }
}
