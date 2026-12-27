package app.service;

import java.util.List;
import java.util.Set;

import app.domain.Client;
import app.domain.Trainer;
import app.exception.BusinessRuleException;
import app.exception.NotFoundException;
import app.repository.GymRepository;

abstract class ResourceLocks {
    final GymRepository repository;

    ResourceLocks(GymRepository repository) {
        this.repository = repository;
    }

    record TrainerPair(Trainer source, Trainer target) {
    }

    TrainerPair lockTrainerPair(String sourceId, String targetId) {
        if (sourceId.compareTo(targetId) < 0) {
            return new TrainerPair(findTrainerForUpdate(sourceId), findTrainerForUpdate(targetId));
        }
        Trainer target = findTrainerForUpdate(targetId);
        return new TrainerPair(findTrainerForUpdate(sourceId), target);
    }

    static void requireUnchangedParticipants(List<String> locked, List<String> current) {
        if (!Set.copyOf(locked).equals(Set.copyOf(current))) {
            throw new BusinessRuleException("Состав записей изменился, повторите удаление");
        }
    }

    Trainer findTrainerForUpdate(String id) {
        return repository.findTrainerForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Тренер не найден"));
    }

    Client findClientForUpdate(String id) {
        return repository.findClientForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Клиент не найден"));
    }

    static String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
