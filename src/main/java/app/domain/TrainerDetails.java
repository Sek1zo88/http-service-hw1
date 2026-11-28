package app.domain;

public record TrainerDetails(
        String id,
        String name,
        String specialty,
        int activeBookings,
        int maxCapacity) {

    public static TrainerDetails from(Trainer trainer, int activeBookings) {
        return new TrainerDetails(
                trainer.id(),
                trainer.name(),
                trainer.specialty(),
                activeBookings,
                trainer.maxCapacity());
    }
}