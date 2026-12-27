package app.api;

import java.time.Instant;
import java.util.UUID;

public record CommentResponse(UUID id, UUID authorId, String body, Instant createdAt) {
}
