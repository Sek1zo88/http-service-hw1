package app.domain;

import java.time.Instant;

public record BookingDetails(
        String id,
        String clientId,
        String clientName,
        ClientType clientType,
        String trainerId,
        String trainerName,
        String trainerSpecialty,
        String notes,
        Instant createdAt,
        long version) {
}