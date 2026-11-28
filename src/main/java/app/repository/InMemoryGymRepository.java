package app.repository;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import app.domain.Client;
import app.domain.Trainer;

public final class InMemoryGymRepository {
    private final Map<String, Trainer> trainers = new HashMap<>();
    private final Map<String, Client> clients = new HashMap<>();
    private final Map<String, Set<String>> bookings = new HashMap<>();

    public void saveTrainer(Trainer trainer) {
        trainers.put(trainer.getId(), trainer);
    }

    public Trainer findTrainer(String id) {
        return trainers.get(id);
    }

    public Collection<Trainer> findAllTrainers() {
        return trainers.values();
    }

    public Trainer removeTrainer(String id) {
        return trainers.remove(id);
    }

    public void saveClient(Client client) {
        clients.put(client.getId(), client);
        bookings.putIfAbsent(client.getId(), new HashSet<>());
    }

    public Client findClient(String id) {
        return clients.get(id);
    }

    public Collection<Client> findAllClients() {
        return clients.values();
    }

    public Client removeClient(String id) {
        return clients.remove(id);
    }

    public boolean hasBooking(String clientId, String trainerId) {
        return bookings.getOrDefault(clientId, Set.of()).contains(trainerId);
    }

    public void addBooking(String clientId, String trainerId) {
        bookings.computeIfAbsent(clientId, ignored -> new HashSet<>()).add(trainerId);
    }

    public int countBookingsForClient(String clientId) {
        return bookings.getOrDefault(clientId, Set.of()).size();
    }

    public int countBookingsForTrainer(String trainerId) {
        int count = 0;
        for (Set<String> trainerIds : bookings.values()) {
            if (trainerIds.contains(trainerId)) {
                count++;
            }
        }
        return count;
    }

    public void removeBookingsForClient(String clientId) {
        bookings.remove(clientId);
    }

    public void removeTrainerFromBookings(String trainerId) {
        for (Set<String> trainerIds : bookings.values()) {
            trainerIds.remove(trainerId);
        }
    }
}