package app.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.domain.BookingDetails;
import app.domain.BookingParticipants;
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

        Client existing = repository.findClient(id)
                .orElseThrow(() -> new NotFoundException("Клиент не найден"));
        boolean changesType = updated.type() != existing.type();
        if (changesType) {
            existing = findClientForUpdate(id);
        }
        if (expectedVersion != null && existing.version() != expectedVersion) {
            throw new BusinessRuleException(
                    "Конфликт версий: данные клиента были изменены другим запросом");
        }

        if (changesType) {
            int activeBookings = repository.countBookingsForClient(id);
            int newLimit = updated.type().getLimit();
            if (activeBookings > newLimit) {
                throw new BusinessRuleException("Смена абонемента на " + updated.type()
                        + " невозможна: у клиента уже " + activeBookings
                        + " записей (лимит " + newLimit + ")");
            }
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
        List<String> trainerIds = repository.findTrainerIdsForClient(id);
        trainerIds.stream().sorted().forEach(this::findTrainerForUpdate);
        // Массовый перенос может сменить тренера, пока мы ждём его блокировку.
        requireUnchangedParticipants(trainerIds, repository.findTrainerIdsForClient(id));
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

        BookingParticipants snapshot = getBookingParticipants(bookingId);
        if (snapshot.trainerId().equals(normalizedTrainerId)) {
            // При изменении одной заметки конфликт записи обнаружит @Version.
            checkBookingSnapshot(snapshot, getBooking(bookingId), expectedVersion);
            return repository.updateBooking(bookingId, normalizedTrainerId, normalizedNotes);
        }

        findClientForUpdate(snapshot.clientId());
        Trainer targetTrainer = lockTrainerPair(snapshot.trainerId(), normalizedTrainerId).target();
        checkBookingSnapshot(snapshot, findBookingForUpdate(bookingId), expectedVersion);

        if (!targetTrainer.active()) {
            throw new BusinessRuleException(
                    "Целевой тренер неактивен и не принимает новые записи");
        }
        if (repository.hasBooking(snapshot.clientId(), normalizedTrainerId)) {
            throw new BusinessRuleException("Клиент уже записан к этому тренеру");
        }
        if (repository.countBookingsForTrainer(normalizedTrainerId) >= targetTrainer.maxCapacity()) {
            throw new BusinessRuleException("У тренера нет свободных мест");
        }

        return repository.updateBooking(bookingId, normalizedTrainerId, normalizedNotes);
    }

    @Transactional
    public void deleteBooking(String bookingId) {
        BookingParticipants snapshot = getBookingParticipants(bookingId);
        findClientForUpdate(snapshot.clientId());
        findTrainerForUpdate(snapshot.trainerId());
        checkBookingSnapshot(snapshot, findBookingForUpdate(bookingId), null);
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

        TrainerPair trainers = lockTrainerPair(fromTrainerId, normalizedToId);
        Trainer fromTrainer = trainers.source();
        Trainer toTrainer = trainers.target();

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

    private record TrainerPair(Trainer source, Trainer target) {
    }

    private TrainerPair lockTrainerPair(String sourceId, String targetId) {
        if (sourceId.compareTo(targetId) < 0) {
            return new TrainerPair(findTrainerForUpdate(sourceId), findTrainerForUpdate(targetId));
        }
        Trainer target = findTrainerForUpdate(targetId);
        return new TrainerPair(findTrainerForUpdate(sourceId), target);
    }

    private BookingParticipants getBookingParticipants(String bookingId) {
        return repository.findBookingParticipants(bookingId)
                .orElseThrow(() -> new NotFoundException("Запись не найдена"));
    }

    private BookingDetails findBookingForUpdate(String bookingId) {
        return repository.findBookingForUpdate(bookingId)
                .orElseThrow(() -> new NotFoundException("Запись не найдена"));
    }

    private static void checkBookingSnapshot(
            BookingParticipants snapshot, BookingDetails current, Long expectedVersion) {
        if (!current.clientId().equals(snapshot.clientId())
                || !current.trainerId().equals(snapshot.trainerId())) {
            throw new BusinessRuleException(
                    "Конфликт параллельного изменения: запись была перенесена другим запросом");
        }
        if (expectedVersion != null && current.version() != expectedVersion) {
            throw new BusinessRuleException(
                    "Конфликт версий: запись была изменена другим запросом");
        }
    }

    private static void requireUnchangedParticipants(List<String> locked, List<String> current) {
        if (!Set.copyOf(locked).equals(Set.copyOf(current))) {
            throw new BusinessRuleException("Состав записей изменился, повторите удаление");
        }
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
