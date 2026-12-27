package app.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import app.domain.BookingDetails;
import app.domain.BookingParticipants;
import app.domain.Client;
import app.domain.ClientDetails;
import app.domain.ClientType;
import app.domain.Trainer;
import app.domain.TrainerDetails;

public interface GymRepository {
    Trainer createTrainer(Trainer trainer);

    Trainer updateTrainer(Trainer trainer);

    Optional<Trainer> findTrainer(String id);

    Optional<Trainer> findTrainerForUpdate(String id);

    Optional<TrainerDetails> findTrainerDetails(String id);

    List<TrainerDetails> findAllTrainerDetails(String specialty);

    boolean deleteTrainer(String id);

    Client createClient(Client client);

    Client updateClient(Client client);

    Optional<Client> findClient(String id);

    Optional<Client> findClientForUpdate(String id);

    Optional<ClientDetails> findClientDetails(String id);

    List<ClientDetails> findAllClientDetails(ClientType type);

    boolean deleteClient(String id);

    BookingDetails createBooking(
            String id,
            String clientId,
            String trainerId,
            String notes,
            Instant createdAt);

    Optional<BookingDetails> findBookingDetails(String bookingId);

    Optional<BookingParticipants> findBookingParticipants(String bookingId);

    List<String> findTrainerIdsForClient(String clientId);

    List<String> findClientIdsForTrainer(String trainerId);

    List<String> lockClientsForTrainer(String trainerId);

    Optional<BookingDetails> findBookingForUpdate(String bookingId);

    List<String> findConflictingClientNamesForTransfer(String fromTrainerId, String toTrainerId);

    BookingDetails updateBooking(String bookingId, String trainerId, String notes);

    int reassignBookings(String fromTrainerId, String toTrainerId);

    boolean deleteBooking(String bookingId);

    boolean hasBooking(String clientId, String trainerId);

    int countBookingsForClient(String clientId);

    int countBookingsForTrainer(String trainerId);
}
