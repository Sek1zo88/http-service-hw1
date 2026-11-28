package app.repository;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;

import org.springframework.stereotype.Repository;

import app.domain.Client;
import app.domain.Trainer;

@Repository
public class InMemoryGymRepository implements GymRepository {
    private final ReadWriteLock lock = new ReentrantReadWriteLock();
    private final Map<String, Trainer> trainers = new HashMap<>();
    private final Map<String, Client> clients = new HashMap<>();
    private final Map<String, Set<String>> bookings = new HashMap<>();

    @Override
    public void saveTrainer(Trainer trainer) {
        inWriteLock(() -> trainers.put(trainer.id(), trainer));
    }

    @Override
    public Trainer findTrainer(String id) {
        return inReadLock(() -> trainers.get(id));
    }

    @Override
    public List<Trainer> findAllTrainers() {
        return inReadLock(() -> List.copyOf(trainers.values()));
    }

    @Override
    public Trainer removeTrainer(String id) {
        return inWriteLock(() -> trainers.remove(id));
    }

    @Override
    public void saveClient(Client client) {
        inWriteLock(() -> {
            clients.put(client.id(), client);
            bookings.putIfAbsent(client.id(), new HashSet<>());
        });
    }

    @Override
    public Client findClient(String id) {
        return inReadLock(() -> clients.get(id));
    }

    @Override
    public List<Client> findAllClients() {
        return inReadLock(() -> List.copyOf(clients.values()));
    }

    @Override
    public Client removeClient(String id) {
        return inWriteLock(() -> clients.remove(id));
    }

    @Override
    public boolean hasBooking(String clientId, String trainerId) {
        return inReadLock(() -> bookings.getOrDefault(clientId, Set.of()).contains(trainerId));
    }

    @Override
    public void addBooking(String clientId, String trainerId) {
        inWriteLock(() -> bookings
                .computeIfAbsent(clientId, ignored -> new HashSet<>())
                .add(trainerId));
    }

    @Override
    public int countBookingsForClient(String clientId) {
        return inReadLock(() -> bookings.getOrDefault(clientId, Set.of()).size());
    }

    @Override
    public int countBookingsForTrainer(String trainerId) {
        return inReadLock(() -> {
            int count = 0;
            for (Set<String> trainerIds : bookings.values()) {
                if (trainerIds.contains(trainerId)) {
                    count++;
                }
            }
            return count;
        });
    }

    @Override
    public void removeBookingsForClient(String clientId) {
        inWriteLock(() -> bookings.remove(clientId));
    }

    @Override
    public void removeTrainerFromBookings(String trainerId) {
        inWriteLock(() -> {
            for (Set<String> trainerIds : bookings.values()) {
                trainerIds.remove(trainerId);
            }
        });
    }

    @Override
    public <T> T inReadLock(Supplier<T> action) {
        lock.readLock().lock();
        try {
            return action.get();
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public <T> T inWriteLock(Supplier<T> action) {
        lock.writeLock().lock();
        try {
            return action.get();
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public void inWriteLock(Runnable action) {
        lock.writeLock().lock();
        try {
            action.run();
        } finally {
            lock.writeLock().unlock();
        }
    }
}