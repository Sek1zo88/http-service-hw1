package app.api;

import java.time.Instant;

import app.domain.ClientType;
import app.domain.TrainerBooking;

public record TrainerBookingResponse(
        String bookingId,
        String clientId,
        String clientName,
        ClientType clientType,
        String notes,
        Instant createdAt) {

    public static TrainerBookingResponse from(TrainerBooking booking) {
        return new TrainerBookingResponse(
                booking.bookingId(),
                booking.clientId(),
                booking.clientName(),
                booking.clientType(),
                booking.notes(),
                booking.createdAt());
    }
}