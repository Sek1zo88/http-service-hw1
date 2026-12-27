package app.repository;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import app.domain.BookingDetails;
import app.domain.BookingParticipants;
import app.domain.Client;
import app.domain.ClientBooking;
import app.domain.ClientDetails;
import app.domain.ClientType;
import app.domain.Trainer;
import app.domain.TrainerBooking;
import app.domain.TrainerDetails;
import app.exception.NotFoundException;

public class InMemoryGymRepository implements GymRepository {
    private record StoredBooking(
            String id,
            String clientId,
            String trainerId,
            String notes,
            Instant createdAt,
            long version) {
    }

    private static final Comparator<StoredBooking> BOOKING_ORDER = Comparator
            .comparing(StoredBooking::createdAt)
            .thenComparing(StoredBooking::id);

    private final Map<String, Trainer> trainers = new HashMap<>();
    private final Map<String, Client> clients = new HashMap<>();
    private final Map<String, StoredBooking> bookings = new HashMap<>();

    @Override
    public Trainer createTrainer(Trainer trainer) {
        Trainer created = new Trainer(
                trainer.id(),
                trainer.name(),
                trainer.specialty(),
                trainer.maxCapacity(),
                trainer.active(),
                0L);
        trainers.put(created.id(), created);
        return created;
    }

    @Override
    public Trainer updateTrainer(Trainer trainer) {
        Trainer existing = trainers.get(trainer.id());
        if (existing == null) {
            throw new NotFoundException("Тренер не найден");
        }
        Trainer updated = new Trainer(
                trainer.id(),
                trainer.name(),
                trainer.specialty(),
                trainer.maxCapacity(),
                trainer.active(),
                existing.version() + 1);
        trainers.put(updated.id(), updated);
        return updated;
    }

    @Override
    public Optional<Trainer> findTrainer(String id) {
        return Optional.ofNullable(trainers.get(id));
    }

    @Override
    public Optional<Trainer> findTrainerForUpdate(String id) {
        return findTrainer(id);
    }

    @Override
    public Optional<TrainerDetails> findTrainerDetails(String id) {
        return findTrainer(id).map(this::toTrainerDetails);
    }

    @Override
    public List<TrainerDetails> findAllTrainerDetails(String specialty) {
        return trainers.values().stream()
                .filter(trainer -> specialty == null
                        || specialty.equalsIgnoreCase(trainer.specialty()))
                .sorted(Comparator.comparing(Trainer::name).thenComparing(Trainer::id))
                .map(this::toTrainerDetails)
                .toList();
    }

    @Override
    public boolean deleteTrainer(String id) {
        if (trainers.remove(id) == null) {
            return false;
        }
        bookings.values().removeIf(booking -> booking.trainerId().equals(id));
        return true;
    }

    @Override
    public Client createClient(Client client) {
        Client created = new Client(client.id(), client.name(), client.type(), 0L);
        clients.put(created.id(), created);
        return created;
    }

    @Override
    public Client updateClient(Client client) {
        Client existing = clients.get(client.id());
        if (existing == null) {
            throw new NotFoundException("Клиент не найден");
        }
        Client updated = new Client(
                client.id(),
                client.name(),
                client.type(),
                existing.version() + 1);
        clients.put(updated.id(), updated);
        return updated;
    }

    @Override
    public Optional<Client> findClient(String id) {
        return Optional.ofNullable(clients.get(id));
    }

    @Override
    public Optional<Client> findClientForUpdate(String id) {
        return findClient(id);
    }

    @Override
    public Optional<ClientDetails> findClientDetails(String id) {
        return findClient(id).map(this::toClientDetails);
    }

    @Override
    public List<ClientDetails> findAllClientDetails(ClientType type) {
        return clients.values().stream()
                .filter(client -> type == null || client.type() == type)
                .sorted(Comparator.comparing(Client::name).thenComparing(Client::id))
                .map(this::toClientDetails)
                .toList();
    }

    @Override
    public boolean deleteClient(String id) {
        if (clients.remove(id) == null) {
            return false;
        }
        bookings.values().removeIf(booking -> booking.clientId().equals(id));
        return true;
    }

    @Override
    public BookingDetails createBooking(
            String id,
            String clientId,
            String trainerId,
            String notes,
            Instant createdAt) {
        if (!clients.containsKey(clientId)) {
            throw new NotFoundException("Клиент не найден");
        }
        if (!trainers.containsKey(trainerId)) {
            throw new NotFoundException("Тренер не найден");
        }
        StoredBooking stored = new StoredBooking(id, clientId, trainerId, notes, createdAt, 0L);
        bookings.put(id, stored);
        return toBookingDetails(stored);
    }

    @Override
    public Optional<BookingDetails> findBookingDetails(String bookingId) {
        return Optional.ofNullable(bookings.get(bookingId)).map(this::toBookingDetails);
    }

    @Override
    public Optional<BookingParticipants> findBookingParticipants(String bookingId) {
        return Optional.ofNullable(bookings.get(bookingId))
                .map(b -> new BookingParticipants(b.clientId(), b.trainerId()));
    }

    @Override
    public List<String> findTrainerIdsForClient(String clientId) {
        return bookings.values().stream()
                .filter(b -> b.clientId().equals(clientId))
                .map(StoredBooking::trainerId)
                .toList();
    }

    @Override
    public List<String> findClientIdsForTrainer(String trainerId) {
        return bookings.values().stream()
                .filter(b -> b.trainerId().equals(trainerId))
                .map(StoredBooking::clientId)
                .toList();
    }

    @Override
    public List<String> lockClientsForTrainer(String trainerId) {
        return findClientIdsForTrainer(trainerId);
    }

    @Override
    public Optional<BookingDetails> findBookingForUpdate(String bookingId) {
        return findBookingDetails(bookingId);
    }

    @Override
    public List<String> findConflictingClientNamesForTransfer(
            String fromTrainerId,
            String toTrainerId) {
        Set<String> targetClientIds = bookings.values().stream()
                .filter(booking -> booking.trainerId().equals(toTrainerId))
                .map(StoredBooking::clientId)
                .collect(Collectors.toSet());

        return bookings.values().stream()
                .filter(booking -> booking.trainerId().equals(fromTrainerId))
                .filter(booking -> targetClientIds.contains(booking.clientId()))
                .map(booking -> clients.get(booking.clientId()).name())
                .sorted()
                .toList();
    }

    @Override
    public BookingDetails updateBooking(String bookingId, String trainerId, String notes) {
        StoredBooking existing = bookings.get(bookingId);
        if (existing == null) {
            throw new NotFoundException("Запись не найдена");
        }
        if (!trainers.containsKey(trainerId)) {
            throw new NotFoundException("Тренер не найден");
        }
        StoredBooking updated = new StoredBooking(
                existing.id(),
                existing.clientId(),
                trainerId,
                notes,
                existing.createdAt(),
                existing.version() + 1);
        bookings.put(bookingId, updated);
        return toBookingDetails(updated);
    }

    @Override
    public int reassignBookings(String fromTrainerId, String toTrainerId) {
        if (!trainers.containsKey(toTrainerId)) {
            throw new NotFoundException("Тренер не найден");
        }
        List<StoredBooking> toMove = bookings.values().stream()
                .filter(booking -> booking.trainerId().equals(fromTrainerId))
                .toList();
        for (StoredBooking booking : toMove) {
            bookings.put(booking.id(), new StoredBooking(
                    booking.id(),
                    booking.clientId(),
                    toTrainerId,
                    booking.notes(),
                    booking.createdAt(),
                    booking.version() + 1));
        }
        return toMove.size();
    }

    @Override
    public boolean deleteBooking(String bookingId) {
        return bookings.remove(bookingId) != null;
    }

    @Override
    public boolean hasBooking(String clientId, String trainerId) {
        return bookings.values().stream()
                .anyMatch(booking -> booking.clientId().equals(clientId)
                        && booking.trainerId().equals(trainerId));
    }

    @Override
    public int countBookingsForClient(String clientId) {
        return (int) bookings.values().stream()
                .filter(booking -> booking.clientId().equals(clientId))
                .count();
    }

    @Override
    public int countBookingsForTrainer(String trainerId) {
        return (int) bookings.values().stream()
                .filter(booking -> booking.trainerId().equals(trainerId))
                .count();
    }

    private TrainerDetails toTrainerDetails(Trainer trainer) {
        List<TrainerBooking> items = bookings.values().stream()
                .filter(booking -> booking.trainerId().equals(trainer.id()))
                .sorted(BOOKING_ORDER)
                .map(booking -> {
                    Client client = clients.get(booking.clientId());
                    return new TrainerBooking(
                            booking.id(),
                            client.id(),
                            client.name(),
                            client.type(),
                            booking.notes(),
                            booking.createdAt());
                })
                .toList();
        return TrainerDetails.from(trainer, items);
    }

    private ClientDetails toClientDetails(Client client) {
        List<ClientBooking> items = bookings.values().stream()
                .filter(booking -> booking.clientId().equals(client.id()))
                .sorted(BOOKING_ORDER)
                .map(booking -> {
                    Trainer trainer = trainers.get(booking.trainerId());
                    return new ClientBooking(
                            booking.id(),
                            trainer.id(),
                            trainer.name(),
                            trainer.specialty(),
                            booking.notes(),
                            booking.createdAt());
                })
                .toList();
        return ClientDetails.from(client, items);
    }

    private BookingDetails toBookingDetails(StoredBooking booking) {
        Client client = clients.get(booking.clientId());
        Trainer trainer = trainers.get(booking.trainerId());
        return new BookingDetails(
                booking.id(),
                client.id(),
                client.name(),
                client.type(),
                trainer.id(),
                trainer.name(),
                trainer.specialty(),
                booking.notes(),
                booking.createdAt(),
                booking.version());
    }
}
