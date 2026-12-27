package app.api;

import app.domain.TransferBookingsResult;

public record TransferBookingsResponse(
        TrainerResponse fromTrainer,
        TrainerResponse toTrainer,
        int transferredCount) {

    public static TransferBookingsResponse from(TransferBookingsResult result) {
        return new TransferBookingsResponse(
                TrainerResponse.from(result.fromTrainer()),
                TrainerResponse.from(result.toTrainer()),
                result.transferredCount());
    }
}