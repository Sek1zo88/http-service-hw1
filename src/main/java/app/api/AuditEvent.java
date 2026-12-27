package app.api;

import java.time.Instant;
import java.util.UUID;

public record AuditEvent(long id, UUID actorId, String action, String resourceType,
        String resourceId, String details, Instant createdAt) {
}
