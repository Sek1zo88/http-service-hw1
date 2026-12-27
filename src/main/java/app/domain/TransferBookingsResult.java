package app.domain;

public record TransferBookingsResult(
        TrainerDetails fromTrainer,
        TrainerDetails toTrainer,
        int transferredCount) {
}