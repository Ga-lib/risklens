package dev.galib.risklens.audit;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@ApplicationScoped
public class AuditService {

    /** Joins the caller's transaction, so the audit line is saved only if the change itself is saved. */
    @Transactional(Transactional.TxType.MANDATORY)
    public void record(String type, String entityId, String actor, String details) {
        AuditEvent e = new AuditEvent();
        e.eventType = type;
        e.entityId = entityId;
        e.actor = actor;
        e.details = details == null || details.length() <= 2000 ? details : details.substring(0, 2000);
        e.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        e.persist();
    }

    public List<AuditEvent> forEntity(String entityId) {
        return AuditEvent.list("entityId = ?1 order by id", entityId);
    }
}
