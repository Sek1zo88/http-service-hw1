package app.domain;

import java.util.List;

public record TrainerDetails(
        String id,
        String name,
        String specialty,
        int activeBookings,
        int maxCapacity,
        boolean active,
        long version,
        List<TrainerBooking> bookings) {

    public static TrainerDetails from(Trainer trainer, List<TrainerBooking> bookings) {
        List<TrainerBooking> copy = List.copyOf(bookings);
        return new TrainerDetails(
                trainer.id(),
                trainer.name(),
                trainer.specialty(),
                copy.size(),
                trainer.maxCapacity(),
                trainer.active(),
                trainer.version(),
                copy);
    }
}