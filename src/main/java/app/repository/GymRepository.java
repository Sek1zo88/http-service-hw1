package app.repository;

import java.util.List;
import java.util.function.Supplier;

import app.domain.Client;
import app.domain.Trainer;

public interface GymRepository {
    void saveTrainer(Trainer trainer);

    Trainer findTrainer(String id);

    List<Trainer> findAllTrainers();

    Trainer removeTrainer(String id);

    void saveClient(Client client);

    Client findClient(String id);

    List<Client> findAllClients();

    Client removeClient(String id);

    boolean hasBooking(String clientId, String trainerId);

    void addBooking(String clientId, String trainerId);

    int countBookingsForClient(String clientId);

    int countBookingsForTrainer(String trainerId);

    void removeBookingsForClient(String clientId);

    void removeTrainerFromBookings(String trainerId);

    default <T> T inReadLock(Supplier<T> action) {
        return action.get();
    }

    default <T> T inWriteLock(Supplier<T> action) {
        return action.get();
    }

    default void inWriteLock(Runnable action) {
        action.run();
    }
}