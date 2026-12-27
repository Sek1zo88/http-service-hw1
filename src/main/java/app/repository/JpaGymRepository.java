package app.repository;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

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
import app.persistence.BookingJpaRepository;
import app.persistence.ClientJpaRepository;
import app.persistence.TrainerJpaRepository;
import app.persistence.entity.BookingEntity;
import app.persistence.entity.ClientEntity;
import app.persistence.entity.TrainerEntity;
import jakarta.persistence.EntityManager;

@Repository
public class JpaGymRepository implements GymRepository {
    private static final Comparator<BookingEntity> BOOKING_ORDER = Comparator
            .comparing(BookingEntity::getCreatedAt)
            .thenComparing(BookingEntity::getId);

    private final TrainerJpaRepository trainerJpaRepository;
    private final ClientJpaRepository clientJpaRepository;
    private final BookingJpaRepository bookingJpaRepository;
    private final EntityManager entityManager;

    public JpaGymRepository(
            TrainerJpaRepository trainerJpaRepository,
            ClientJpaRepository clientJpaRepository,
            BookingJpaRepository bookingJpaRepository,
            EntityManager entityManager) {
        this.trainerJpaRepository = trainerJpaRepository;
        this.clientJpaRepository = clientJpaRepository;
        this.bookingJpaRepository = bookingJpaRepository;
        this.entityManager = entityManager;
    }

    @Override
    public Trainer createTrainer(Trainer trainer) {
        TrainerEntity entity = new TrainerEntity(
                trainer.id(),
                trainer.name(),
                trainer.specialty(),
                trainer.maxCapacity(),
                trainer.active());
        entityManager.persist(entity);
        entityManager.flush();
        return toTrainer(entity);
    }

    @Override
    public Trainer updateTrainer(Trainer trainer) {
        TrainerEntity entity = trainerJpaRepository.findById(trainer.id())
                .orElseThrow(() -> new NotFoundException("Тренер не найден"));
        entity.setName(trainer.name());
        entity.setSpecialty(trainer.specialty());
        entity.setMaxCapacity(trainer.maxCapacity());
        entity.setActive(trainer.active());
        entityManager.flush();
        return toTrainer(entity);
    }

    @Override
    public Optional<Trainer> findTrainer(String id) {
        return trainerJpaRepository.findById(id).map(JpaGymRepository::toTrainer);
    }

    @Override
    public Optional<Trainer> findTrainerForUpdate(String id) {
        return trainerJpaRepository.findByIdForUpdate(id).map(JpaGymRepository::toTrainer);
    }

    @Override
    public Optional<TrainerDetails> findTrainerDetails(String id) {
        return trainerJpaRepository.findByIdWithBookings(id).map(JpaGymRepository::toTrainerDetails);
    }

    @Override
    public List<TrainerDetails> findAllTrainerDetails(String specialty) {
        List<TrainerEntity> trainers = specialty == null
                ? trainerJpaRepository.findAllWithBookings()
                : trainerJpaRepository.findAllBySpecialtyIgnoreCaseWithBookings(specialty);
        return trainers.stream()
                .map(JpaGymRepository::toTrainerDetails)
                .toList();
    }

    @Override
    public boolean deleteTrainer(String id) {
        return trainerJpaRepository.deleteByIdDirect(id) > 0;
    }

    @Override
    public Client createClient(Client client) {
        ClientEntity entity = new ClientEntity(client.id(), client.name(), client.type());
        entityManager.persist(entity);
        entityManager.flush();
        return toClient(entity);
    }

    @Override
    public Client updateClient(Client client) {
        ClientEntity entity = clientJpaRepository.findById(client.id())
                .orElseThrow(() -> new NotFoundException("Клиент не найден"));
        entity.setName(client.name());
        entity.setType(client.type());
        entityManager.flush();
        return toClient(entity);
    }

    @Override
    public Optional<Client> findClient(String id) {
        return clientJpaRepository.findById(id).map(JpaGymRepository::toClient);
    }

    @Override
    public Optional<Client> findClientForUpdate(String id) {
        return clientJpaRepository.findByIdForUpdate(id).map(JpaGymRepository::toClient);
    }

    @Override
    public Optional<ClientDetails> findClientDetails(String id) {
        return clientJpaRepository.findByIdWithBookings(id).map(JpaGymRepository::toClientDetails);
    }

    @Override
    public List<ClientDetails> findAllClientDetails(ClientType type) {
        List<ClientEntity> clients = type == null
                ? clientJpaRepository.findAllWithBookings()
                : clientJpaRepository.findAllByTypeWithBookings(type);
        return clients.stream()
                .map(JpaGymRepository::toClientDetails)
                .toList();
    }

    @Override
    public boolean deleteClient(String id) {
        return clientJpaRepository.deleteByIdDirect(id) > 0;
    }

    @Override
    public BookingDetails createBooking(
            String id,
            String clientId,
            String trainerId,
            String notes,
            Instant createdAt) {
        ClientEntity client = clientJpaRepository.findById(clientId)
                .orElseThrow(() -> new NotFoundException("Клиент не найден"));
        TrainerEntity trainer = trainerJpaRepository.findById(trainerId)
                .orElseThrow(() -> new NotFoundException("Тренер не найден"));

        BookingEntity entity = new BookingEntity(id, client, trainer, notes, createdAt);
        entityManager.persist(entity);
        entityManager.flush();
        BookingDetails details = toBookingDetails(entity);
        entityManager.clear();
        return details;
    }

    @Override
    public Optional<BookingDetails> findBookingDetails(String bookingId) {
        return bookingJpaRepository.findByIdWithDetails(bookingId)
                .map(JpaGymRepository::toBookingDetails);
    }

    @Override
    public Optional<BookingParticipants> findBookingParticipants(String bookingId) {
        return bookingJpaRepository.findParticipants(bookingId);
    }

    @Override
    public List<String> findTrainerIdsForClient(String clientId) {
        return bookingJpaRepository.findTrainerIdsByClientId(clientId);
    }

    @Override
    public List<String> findClientIdsForTrainer(String trainerId) {
        return bookingJpaRepository.findClientIdsByTrainerId(trainerId);
    }

    @Override
    public List<String> lockClientsForTrainer(String trainerId) {
        return clientJpaRepository.findByTrainerForUpdate(trainerId).stream()
                .map(ClientEntity::getId)
                .toList();
    }

    @Override
    public Optional<BookingDetails> findBookingForUpdate(String bookingId) {
        return bookingJpaRepository.findByIdForUpdate(bookingId)
                .map(JpaGymRepository::toBookingDetails);
    }

    @Override
    public List<String> findConflictingClientNamesForTransfer(
            String fromTrainerId,
            String toTrainerId) {
        return bookingJpaRepository.findConflictingClientNamesForTransfer(
                fromTrainerId, toTrainerId);
    }

    @Override
    public BookingDetails updateBooking(String bookingId, String trainerId, String notes) {
        BookingEntity booking = bookingJpaRepository.findById(bookingId)
                .orElseThrow(() -> new NotFoundException("Запись не найдена"));
        if (!booking.getTrainer().getId().equals(trainerId)) {
            TrainerEntity newTrainer = trainerJpaRepository.findById(trainerId)
                    .orElseThrow(() -> new NotFoundException("Тренер не найден"));
            booking.setTrainer(newTrainer);
        }
        booking.setNotes(notes);
        entityManager.flush();
        BookingDetails details = toBookingDetails(booking);
        entityManager.clear();
        return details;
    }

    @Override
    public int reassignBookings(String fromTrainerId, String toTrainerId) {
        TrainerEntity targetTrainer = entityManager.getReference(TrainerEntity.class, toTrainerId);
        return bookingJpaRepository.reassignTrainer(fromTrainerId, targetTrainer);
    }

    @Override
    public boolean deleteBooking(String bookingId) {
        return bookingJpaRepository.deleteByIdDirect(bookingId) > 0;
    }

    @Override
    public boolean hasBooking(String clientId, String trainerId) {
        return bookingJpaRepository.existsByClientIdAndTrainerId(clientId, trainerId);
    }

    @Override
    public int countBookingsForClient(String clientId) {
        return Math.toIntExact(bookingJpaRepository.countByClientId(clientId));
    }

    @Override
    public int countBookingsForTrainer(String trainerId) {
        return Math.toIntExact(bookingJpaRepository.countByTrainerId(trainerId));
    }

    private static Trainer toTrainer(TrainerEntity entity) {
        return new Trainer(
                entity.getId(),
                entity.getName(),
                entity.getSpecialty(),
                entity.getMaxCapacity(),
                entity.isActive(),
                entity.getVersion());
    }

    private static Client toClient(ClientEntity entity) {
        return new Client(
                entity.getId(),
                entity.getName(),
                entity.getType(),
                entity.getVersion());
    }

    private static TrainerDetails toTrainerDetails(TrainerEntity entity) {
        List<TrainerBooking> bookings = entity.getBookings().stream()
                .sorted(BOOKING_ORDER)
                .map(booking -> new TrainerBooking(
                        booking.getId(),
                        booking.getClient().getId(),
                        booking.getClient().getName(),
                        booking.getClient().getType(),
                        booking.getNotes(),
                        booking.getCreatedAt()))
                .toList();
        return TrainerDetails.from(toTrainer(entity), bookings);
    }

    private static ClientDetails toClientDetails(ClientEntity entity) {
        List<ClientBooking> bookings = entity.getBookings().stream()
                .sorted(BOOKING_ORDER)
                .map(booking -> new ClientBooking(
                        booking.getId(),
                        booking.getTrainer().getId(),
                        booking.getTrainer().getName(),
                        booking.getTrainer().getSpecialty(),
                        booking.getNotes(),
                        booking.getCreatedAt()))
                .toList();
        return ClientDetails.from(toClient(entity), bookings);
    }

    private static BookingDetails toBookingDetails(BookingEntity entity) {
        return new BookingDetails(
                entity.getId(),
                entity.getClient().getId(),
                entity.getClient().getName(),
                entity.getClient().getType(),
                entity.getTrainer().getId(),
                entity.getTrainer().getName(),
                entity.getTrainer().getSpecialty(),
                entity.getNotes(),
                entity.getCreatedAt(),
                entity.getVersion());
    }
}
