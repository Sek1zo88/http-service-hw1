package app.service;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import app.domain.Actor;

@Service
class AuditService {
    private final JdbcTemplate db;

    AuditService(JdbcTemplate db) {
        this.db = db;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Actor actor, String action, String type, String id, String details) {
        db.update("""
                insert into audit_log(actor_id, action, resource_type, resource_id, details)
                values (?, ?, ?, ?, ?)
                """, actor.id(), action, type, id, details);
    }

    List<app.api.AuditEvent> recent() {
        return db.query("""
                select id, actor_id, action, resource_type, resource_id, details, created_at
                from audit_log order by id desc limit 100
                """, (rs, row) -> new app.api.AuditEvent(rs.getLong(1), rs.getObject(2, UUID.class),
                        rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getTimestamp(7).toInstant()));
    }
}
