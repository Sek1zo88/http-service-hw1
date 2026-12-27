package app.api;

import java.time.Instant;

import app.domain.BookingDetails;
import app.domain.ClientType;

public record BookingResponse(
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

    public static BookingResponse from(BookingDetails booking) {
        return new BookingResponse(
                booking.id(),
                booking.clientId(),
                booking.clientName(),
                booking.clientType(),
                booking.trainerId(),
                booking.trainerName(),
                booking.trainerSpecialty(),
                booking.notes(),
                booking.createdAt(),
                booking.version());
    }
}