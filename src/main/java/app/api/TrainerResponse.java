package app.api;

import app.domain.TrainerDetails;

public record TrainerResponse(
        String id,
        String name,
        String specialty,
        int activeBookings,
        int maxCapacity) {

    public static TrainerResponse from(TrainerDetails trainer) {
        return new TrainerResponse(
                trainer.id(),
                trainer.name(),
                trainer.specialty(),
                trainer.activeBookings(),
                trainer.maxCapacity());
    }
}