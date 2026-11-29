package app.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.domain.BookingDetails;
import app.domain.Client;
import app.domain.ClientDetails;
import app.domain.ClientType;
import app.domain.Trainer;
import app.domain.TrainerDetails;
import app.domain.TransferBookingsResult;
import app.exception.BusinessRuleException;
import app.exception.NotFoundException;
import app.repository.GymRepository;
import app.validation.GymValidator;

@Service
public class GymService {
    private final GymRepository repository;

    public GymService(GymRepository repository) {
        this.repository = repository;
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

        Trainer existing = findTrainerForUpdate(id);
        if (expectedVersion != null && existing.version() != expectedVersion) {
            throw new BusinessRuleException(
                    "Конфликт версий: данные тренера были изменены другим запросом");
        }

        int activeBookings = repository.countBookingsForTrainer(id);
        if (updated.maxCapacity() < activeBookings) {
            throw new BusinessRuleException("Новая вместимость (" + updated.maxCapacity()
                    + ") не может быть меньше текущего числа записей (" + activeBookings + ")");
        }

        boolean newActive = activeOverride != null ? activeOverride : existing.active();
        if (!newActive && activeBookings > 0) {
            throw new BusinessRuleException(
                    "Нельзя деактивировать тренера с активными записями (" + activeBookings
                            + "). Сначала перенесите или отмените записи");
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
        findTrainerForUpdate(id);
        repository.deleteTrainer(id);
    }

    @Transactional
    public ClientDetails createClient(Client client) {
        GymValidator.validateClient(client);

        String id = UUID.randomUUID().toString();
        Client created = repository.createClient(new Client(
                id,
                client.name().trim(),
                client.type()));
        return ClientDetails.from(created, List.of());
    }

    @Transactional(readOnly = true)
    public ClientDetails getClient(String id) {
        return repository.findClientDetails(id)
                .orElseThrow(() -> new NotFoundException("Клиент не найден"));
    }

    @Transactional(readOnly = true)
    public List<ClientDetails> getClients(String type) {
        ClientType parsedType = null;
        String normalizedType = normalizeOptional(type);
        if (normalizedType != null) {
            parsedType = Arrays.stream(ClientType.values())
                    .filter(t -> t.name().equalsIgnoreCase(normalizedType))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Тип абонемента должен быть BASIC или PREMIUM"));
        }

        return repository.findAllClientDetails(parsedType);
    }

    @Transactional
    public ClientDetails updateClient(String id, Client updated) {
        return updateClient(id, updated, null);
    }

    @Transactional
    public ClientDetails updateClient(String id, Client updated, Long expectedVersion) {
        GymValidator.validateClient(updated);

        Client existing = findClientForUpdate(id);
        if (expectedVersion != null && existing.version() != expectedVersion) {
            throw new BusinessRuleException(
                    "Конфликт версий: данные клиента были изменены другим запросом");
        }

        int activeBookings = repository.countBookingsForClient(id);
        int newLimit = updated.type().getLimit();
        if (activeBookings > newLimit) {
            throw new BusinessRuleException("Смена абонемента на " + updated.type()
                    + " невозможна: у клиента уже " + activeBookings
                    + " записей (лимит " + newLimit + ")");
        }

        repository.updateClient(new Client(
                id,
                updated.name().trim(),
                updated.type(),
                existing.version()));
        return getClient(id);
    }

    @Transactional
    public void deleteClient(String id) {
        findClientForUpdate(id);
        repository.deleteClient(id);
    }

    @Transactional
    public BookingDetails bookSession(String clientId, String trainerId) {
        return bookSession(clientId, trainerId, "");
    }

    @Transactional
    public BookingDetails bookSession(String clientId, String trainerId, String notes) {
        if (trainerId == null || trainerId.isBlank()) {
            throw new IllegalArgumentException("Параметр trainerId обязателен");
        }
        String normalizedTrainerId = trainerId.trim();
        String normalizedNotes = GymValidator.normalizeAndValidateNotes(notes);

        Client client = findClientForUpdate(clientId);
        Trainer trainer = findTrainerForUpdate(normalizedTrainerId);

        if (!trainer.active()) {
            throw new BusinessRuleException("Тренер неактивен и не принимает новые записи");
        }

        if (repository.hasBooking(clientId, normalizedTrainerId)) {
            throw new BusinessRuleException("Клиент уже записан к этому тренеру");
        }

        int trainerBookings = repository.countBookingsForTrainer(normalizedTrainerId);
        if (trainerBookings >= trainer.maxCapacity()) {
            throw new BusinessRuleException("У тренера нет свободных мест");
        }

        int clientBookings = repository.countBookingsForClient(clientId);
        if (clientBookings >= client.type().getLimit()) {
            throw new BusinessRuleException(
                    "Исчерпан лимит записей по абонементу " + client.type());
        }

        return repository.createBooking(
                UUID.randomUUID().toString(),
                clientId,
                normalizedTrainerId,
                normalizedNotes,
                Instant.now().truncatedTo(ChronoUnit.MICROS));
    }

    @Transactional(readOnly = true)
    public BookingDetails getBooking(String bookingId) {
        return repository.findBookingDetails(bookingId)
                .orElseThrow(() -> new NotFoundException("Запись не найдена"));
    }

    @Transactional
    public BookingDetails updateBooking(String bookingId, String trainerId, String notes) {
        return updateBooking(bookingId, trainerId, notes, null);
    }

    @Transactional
    public BookingDetails updateBooking(
            String bookingId,
            String trainerId,
            String notes,
            Long expectedVersion) {
        if (trainerId == null || trainerId.isBlank()) {
            throw new IllegalArgumentException("Идентификатор тренера обязателен");
        }
        String normalizedTrainerId = trainerId.trim();
        String normalizedNotes = GymValidator.normalizeAndValidateNotes(notes);

        BookingDetails snapshot = getBooking(bookingId);
        findClientForUpdate(snapshot.clientId());

        Trainer targetTrainer;
        if (snapshot.trainerId().equals(normalizedTrainerId)) {
            targetTrainer = findTrainerForUpdate(normalizedTrainerId);
        } else if (snapshot.trainerId().compareTo(normalizedTrainerId) < 0) {
            findTrainerForUpdate(snapshot.trainerId());
            targetTrainer = findTrainerForUpdate(normalizedTrainerId);
        } else {
            targetTrainer = findTrainerForUpdate(normalizedTrainerId);
            findTrainerForUpdate(snapshot.trainerId());
        }

        BookingDetails current = repository.findBookingForUpdate(bookingId)
                .orElseThrow(() -> new NotFoundException("Запись не найдена"));
        if (!current.trainerId().equals(snapshot.trainerId())) {
            throw new BusinessRuleException(
                    "Конфликт параллельного изменения: запись была перенесена другим запросом");
        }
        if (expectedVersion != null && current.version() != expectedVersion) {
            throw new BusinessRuleException(
                    "Конфликт версий: запись была изменена другим запросом");
        }

        if (!current.trainerId().equals(normalizedTrainerId)) {
            if (!targetTrainer.active()) {
                throw new BusinessRuleException(
                        "Целевой тренер неактивен и не принимает новые записи");
            }
            if (repository.hasBooking(current.clientId(), normalizedTrainerId)) {
                throw new BusinessRuleException("Клиент уже записан к этому тренеру");
            }
            int trainerBookings = repository.countBookingsForTrainer(normalizedTrainerId);
            if (trainerBookings >= targetTrainer.maxCapacity()) {
                throw new BusinessRuleException("У тренера нет свободных мест");
            }
        }

        return repository.updateBooking(bookingId, normalizedTrainerId, normalizedNotes);
    }

    @Transactional
    public void deleteBooking(String bookingId) {
        if (!repository.deleteBooking(bookingId)) {
            throw new NotFoundException("Запись не найдена");
        }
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

        Trainer fromTrainer;
        Trainer toTrainer;
        if (fromTrainerId.compareTo(normalizedToId) < 0) {
            fromTrainer = findTrainerForUpdate(fromTrainerId);
            toTrainer = findTrainerForUpdate(normalizedToId);
        } else {
            toTrainer = findTrainerForUpdate(normalizedToId);
            fromTrainer = findTrainerForUpdate(fromTrainerId);
        }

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
                getTrainer(fromTrainerId),
                getTrainer(normalizedToId),
                transferredCount);
    }

    private Trainer findTrainerForUpdate(String id) {
        return repository.findTrainerForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Тренер не найден"));
    }

    private Client findClientForUpdate(String id) {
        return repository.findClientForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Клиент не найден"));
    }

    private static String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}