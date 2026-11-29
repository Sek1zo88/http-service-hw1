package app.api;

import java.time.Instant;

import app.domain.ClientBooking;

public record ClientBookingResponse(
        String bookingId,
        String trainerId,
        String trainerName,
        String trainerSpecialty,
        String notes,
        Instant createdAt) {

    public static ClientBookingResponse from(ClientBooking booking) {
        return new ClientBookingResponse(
                booking.bookingId(),
                booking.trainerId(),
                booking.trainerName(),
                booking.trainerSpecialty(),
                booking.notes(),
                booking.createdAt());
    }
}