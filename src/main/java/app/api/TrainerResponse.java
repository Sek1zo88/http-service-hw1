package app.api;

import java.util.List;

import app.domain.TrainerDetails;

public record TrainerResponse(
        String id,
        String name,
        String specialty,
        int activeBookings,
        int maxCapacity,
        int availableSlots,
        boolean active,
        long version,
        List<TrainerBookingResponse> bookings) {

    public static TrainerResponse from(TrainerDetails trainer) {
        return new TrainerResponse(
                trainer.id(),
                trainer.name(),
                trainer.specialty(),
                trainer.activeBookings(),
                trainer.maxCapacity(),
                trainer.active() ? trainer.maxCapacity() - trainer.activeBookings() : 0,
                trainer.active(),
                trainer.version(),
                trainer.bookings().stream()
                        .map(TrainerBookingResponse::from)
                        .toList());
    }
}
