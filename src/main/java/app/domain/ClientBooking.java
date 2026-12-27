package app.domain;

import java.time.Instant;

public record ClientBooking(
        String bookingId,
        String trainerId,
        String trainerName,
        String trainerSpecialty,
        String notes,
        Instant createdAt) {
}