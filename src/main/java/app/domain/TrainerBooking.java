package app.domain;

import java.time.Instant;

public record TrainerBooking(
        String bookingId,
        String clientId,
        String clientName,
        ClientType clientType,
        String notes,
        Instant createdAt) {
}