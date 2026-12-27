package app.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.domain.Trainer;
import app.domain.TransferBookingsResult;
import app.exception.BusinessRuleException;
import app.repository.GymRepository;

@Service
class TransferOperations extends ResourceLocks {
    private final TrainerOperations trainers;

    TransferOperations(GymRepository repository, TrainerOperations trainers) {
        super(repository);
        this.trainers = trainers;
    }

    @Transactional
    public TransferBookingsResult transferBookings(String fromTrainerId, String toTrainerId) {
        if (toTrainerId == null || toTrainerId.isBlank()) {
            throw new IllegalArgumentException("Параметр toTrainerId обязателен");
        }
        String normalizedToId = toTrainerId.trim();
        if (fromTrainerId.equals(normalizedToId)) {
            throw new BusinessRuleException("Нельзя перенести записи к тому же самому тренеру");
        }

        TrainerPair pair = lockTrainerPair(fromTrainerId, normalizedToId);
        Trainer fromTrainer = pair.source();
        Trainer toTrainer = pair.target();

        if (!toTrainer.active()) {
            throw new BusinessRuleException("Целевой тренер неактивен и не может принять записи");
        }

        int sourceBookingsCount = repository.countBookingsForTrainer(fromTrainerId);
        if (sourceBookingsCount == 0) {
            throw new BusinessRuleException("У исходного тренера нет активных записей для переноса");
        }

        int targetBookingsCount = repository.countBookingsForTrainer(normalizedToId);
        if (targetBookingsCount + sourceBookingsCount > toTrainer.maxCapacity()) {
            throw new BusinessRuleException("У целевого тренера недостаточно свободных мест ("
                    + (toTrainer.maxCapacity() - targetBookingsCount)
                    + ") для переноса " + sourceBookingsCount + " записей");
        }

        List<String> conflictingClients = repository.findConflictingClientNamesForTransfer(
                fromTrainerId, normalizedToId);
        if (!conflictingClients.isEmpty()) {
            throw new BusinessRuleException(
                    "Перенос невозможен: клиент " + conflictingClients.getFirst()
                            + " уже записан к целевому тренеру");
        }

        repository.updateTrainer(new Trainer(
                fromTrainer.id(),
                fromTrainer.name(),
                fromTrainer.specialty(),
                fromTrainer.maxCapacity(),
                false,
                fromTrainer.version()));

        int transferredCount = repository.reassignBookings(fromTrainerId, normalizedToId);

        return new TransferBookingsResult(
                trainers.getTrainer(fromTrainerId),
                trainers.getTrainer(normalizedToId),
                transferredCount);
    }
}
