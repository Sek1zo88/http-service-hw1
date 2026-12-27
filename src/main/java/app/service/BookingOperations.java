package app.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.domain.BookingDetails;
import app.domain.BookingParticipants;
import app.domain.Client;
import app.domain.Trainer;
import app.exception.BusinessRuleException;
import app.exception.NotFoundException;
import app.repository.GymRepository;
import app.validation.GymValidator;

@Service
class BookingOperations extends ResourceLocks {
    BookingOperations(GymRepository repository) {
        super(repository);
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
        deleteBooking(bookingId, null);
    }

    @Transactional
    public void deleteBooking(String bookingId, String requiredTrainerId) {
        BookingParticipants snapshot = getBookingParticipants(bookingId);
        findClientForUpdate(snapshot.clientId());
        if (requiredTrainerId != null && !requiredTrainerId.equals(snapshot.trainerId())) {
            throw new NotFoundException("Запись не найдена");
        }
        findTrainerForUpdate(snapshot.trainerId());
        checkBookingSnapshot(snapshot, findBookingForUpdate(bookingId), null);
        if (!repository.deleteBooking(bookingId)) {
            throw new NotFoundException("Запись не найдена");
        }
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
}
