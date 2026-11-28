package app.service;

import java.util.List;
import java.util.UUID;

import app.domain.Client;
import app.domain.Trainer;
import app.exception.BusinessRuleException;
import app.exception.NotFoundException;
import app.repository.InMemoryGymRepository;
import app.validation.GymValidator;

public class GymService {
    private final InMemoryGymRepository repository = new InMemoryGymRepository();

    public Trainer createTrainer(Trainer trainer) {
        GymValidator.validateTrainer(trainer);

        String id = UUID.randomUUID().toString();
        Trainer stored = new Trainer(id, trainer.getName(), trainer.getSpecialty(), trainer.getMaxCapacity());
        repository.saveTrainer(stored);
        return toTrainerSnapshot(stored);
    }

    public Trainer getTrainer(String id) {
        return toTrainerSnapshot(findTrainer(id));
    }

    public List<Trainer> getTrainers(String specialty) {
        return repository.findAllTrainers().stream()
                .filter(trainer -> specialty == null || specialty.isBlank()
                        || specialty.equalsIgnoreCase(trainer.getSpecialty()))
                .map(this::toTrainerSnapshot)
                .toList();
    }

    public Trainer updateTrainer(String id, Trainer updated) {
        GymValidator.validateTrainer(updated);
        Trainer existing = findTrainer(id);

        int activeBookings = repository.countBookingsForTrainer(id);
        if (updated.getMaxCapacity() < activeBookings) {
            throw new BusinessRuleException("Новая вместимость (" + updated.getMaxCapacity()
                    + ") не может быть меньше текущего числа записей (" + activeBookings + ")");
        }

        existing.setName(updated.getName());
        existing.setSpecialty(updated.getSpecialty());
        existing.setMaxCapacity(updated.getMaxCapacity());
        return toTrainerSnapshot(existing);
    }

    public void deleteTrainer(String id) {
        if (repository.removeTrainer(id) == null) {
            throw new NotFoundException("Тренер не найден");
        }
        repository.removeTrainerFromBookings(id);
    }

    public Client createClient(Client client) {
        GymValidator.validateClient(client);

        String id = UUID.randomUUID().toString();
        Client stored = new Client(id, client.getName(), client.getType());
        repository.saveClient(stored);
        return toClientSnapshot(stored);
    }

    public Client getClient(String id) {
        return toClientSnapshot(findClient(id));
    }

    public List<Client> getClients(String type) {
        return repository.findAllClients().stream()
                .filter(client -> type == null || type.isBlank()
                        || type.equalsIgnoreCase(client.getType().name()))
                .map(this::toClientSnapshot)
                .toList();
    }

    public Client updateClient(String id, Client updated) {
        GymValidator.validateClient(updated);
        Client existing = findClient(id);

        int activeBookings = repository.countBookingsForClient(id);
        int newLimit = updated.getType().getLimit();
        if (activeBookings > newLimit) {
            throw new BusinessRuleException("Смена абонемента на " + updated.getType()
                    + " невозможна: у клиента уже " + activeBookings
                    + " записей (лимит " + newLimit + ")");
        }

        existing.setName(updated.getName());
        existing.setType(updated.getType());
        return toClientSnapshot(existing);
    }

    public void deleteClient(String id) {
        if (repository.removeClient(id) == null) {
            throw new NotFoundException("Клиент не найден");
        }
        repository.removeBookingsForClient(id);
    }

    public void bookSession(String clientId, String trainerId) {
        Client client = findClient(clientId);
        Trainer trainer = findTrainer(trainerId);

        if (repository.hasBooking(clientId, trainerId)) {
            throw new BusinessRuleException("Клиент уже записан к этому тренеру");
        }

        int trainerBookings = repository.countBookingsForTrainer(trainerId);
        if (trainerBookings >= trainer.getMaxCapacity()) {
            throw new BusinessRuleException("У тренера нет свободных мест");
        }

        int clientBookings = repository.countBookingsForClient(clientId);
        if (clientBookings >= client.getType().getLimit()) {
            throw new BusinessRuleException(
                    "Исчерпан лимит записей по абонементу " + client.getType());
        }

        repository.addBooking(clientId, trainerId);
    }

    private Trainer findTrainer(String id) {
        Trainer trainer = repository.findTrainer(id);
        if (trainer == null) {
            throw new NotFoundException("Тренер не найден");
        }
        return trainer;
    }

    private Client findClient(String id) {
        Client client = repository.findClient(id);
        if (client == null) {
            throw new NotFoundException("Клиент не найден");
        }
        return client;
    }

    private Trainer toTrainerSnapshot(Trainer trainer) {
        Trainer snapshot = new Trainer(
                trainer.getId(),
                trainer.getName(),
                trainer.getSpecialty(),
                trainer.getMaxCapacity());
        snapshot.setActiveBookings(repository.countBookingsForTrainer(trainer.getId()));
        return snapshot;
    }

    private Client toClientSnapshot(Client client) {
        Client snapshot = new Client(client.getId(), client.getName(), client.getType());
        snapshot.setActiveBookings(repository.countBookingsForClient(client.getId()));
        return snapshot;
    }
}