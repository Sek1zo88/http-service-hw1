package app.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.domain.Trainer;
import app.domain.TrainerDetails;
import app.exception.BusinessRuleException;
import app.exception.NotFoundException;
import app.repository.GymRepository;
import app.validation.GymValidator;

@Service
class TrainerOperations extends ResourceLocks {
    TrainerOperations(GymRepository repository) {
        super(repository);
    }

    @Transactional
    public TrainerDetails createTrainer(Trainer trainer) {
        GymValidator.validateTrainer(trainer);

        String id = UUID.randomUUID().toString();
        Trainer created = repository.createTrainer(new Trainer(
                id,
                trainer.name().trim(),
                trainer.specialty().trim(),
                trainer.maxCapacity(),
                trainer.active()));
        return TrainerDetails.from(created, List.of());
    }

    @Transactional(readOnly = true)
    public TrainerDetails getTrainer(String id) {
        return repository.findTrainerDetails(id)
                .orElseThrow(() -> new NotFoundException("Тренер не найден"));
    }

    @Transactional(readOnly = true)
    public List<TrainerDetails> getTrainers(String specialty) {
        return repository.findAllTrainerDetails(normalizeOptional(specialty));
    }

    @Transactional
    public TrainerDetails updateTrainer(String id, Trainer updated) {
        GymValidator.validateTrainer(updated);
        return updateTrainer(id, updated, updated.active(), null);
    }

    @Transactional
    public TrainerDetails updateTrainer(
            String id,
            Trainer updated,
            Boolean activeOverride,
            Long expectedVersion) {
        GymValidator.validateTrainer(updated);

        Trainer existing = repository.findTrainer(id)
                .orElseThrow(() -> new NotFoundException("Тренер не найден"));
        boolean changesAvailability = updated.maxCapacity() != existing.maxCapacity()
                || (activeOverride != null && activeOverride != existing.active());
        if (changesAvailability) {
            existing = findTrainerForUpdate(id);
        }
        if (expectedVersion != null && existing.version() != expectedVersion) {
            throw new BusinessRuleException(
                    "Конфликт версий: данные тренера были изменены другим запросом");
        }

        boolean newActive = activeOverride != null ? activeOverride : existing.active();
        if (changesAvailability) {
            int activeBookings = repository.countBookingsForTrainer(id);
            if (updated.maxCapacity() < activeBookings) {
                throw new BusinessRuleException("Новая вместимость (" + updated.maxCapacity()
                        + ") не может быть меньше текущего числа записей (" + activeBookings + ")");
            }
            if (!newActive && activeBookings > 0) {
                throw new BusinessRuleException(
                        "Нельзя деактивировать тренера с активными записями (" + activeBookings
                                + "). Сначала перенесите или отмените записи");
            }
        }

        repository.updateTrainer(new Trainer(
                id,
                updated.name().trim(),
                updated.specialty().trim(),
                updated.maxCapacity(),
                newActive,
                existing.version()));
        return getTrainer(id);
    }

    @Transactional
    public void deleteTrainer(String id) {
        List<String> lockedClients = repository.lockClientsForTrainer(id);
        findTrainerForUpdate(id);
        requireUnchangedParticipants(lockedClients, repository.findClientIdsForTrainer(id));
        repository.deleteTrainer(id);
    }
}
