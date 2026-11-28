package app.service;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.domain.Client;
import app.domain.ClientDetails;
import app.domain.ClientType;
import app.domain.Trainer;
import app.domain.TrainerDetails;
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

    public TrainerDetails createTrainer(Trainer trainer) {
        GymValidator.validateTrainer(trainer);

        String name = trainer.name().trim();
        String specialty = trainer.specialty().trim();

        return repository.inWriteLock(() -> {
            String id = UUID.randomUUID().toString();
            Trainer stored = new Trainer(id, name, specialty, trainer.maxCapacity());
            repository.saveTrainer(stored);
            return TrainerDetails.from(stored, 0);
        });
    }

    public TrainerDetails getTrainer(String id) {
        return repository.inReadLock(() -> toTrainerDetails(findTrainer(id)));
    }

    public List<TrainerDetails> getTrainers(String specialty) {
        String normalizedSpecialty = normalizeOptional(specialty);
        return repository.inReadLock(() -> repository.findAllTrainers().stream()
                .filter(trainer -> normalizedSpecialty == null
                        || normalizedSpecialty.equalsIgnoreCase(trainer.specialty()))
                .map(this::toTrainerDetails)
                .toList());
    }

    public TrainerDetails updateTrainer(String id, Trainer updated) {
        GymValidator.validateTrainer(updated);

        String name = updated.name().trim();
        String specialty = updated.specialty().trim();

        return repository.inWriteLock(() -> {
            findTrainer(id);

            int activeBookings = repository.countBookingsForTrainer(id);
            if (updated.maxCapacity() < activeBookings) {
                throw new BusinessRuleException("Новая вместимость (" + updated.maxCapacity()
                        + ") не может быть меньше текущего числа записей (" + activeBookings + ")");
            }

            Trainer saved = new Trainer(id, name, specialty, updated.maxCapacity());
            repository.saveTrainer(saved);
            return TrainerDetails.from(saved, activeBookings);
        });
    }

    public void deleteTrainer(String id) {
        repository.inWriteLock(() -> {
            if (repository.removeTrainer(id) == null) {
                throw new NotFoundException("Тренер не найден");
            }
            repository.removeTrainerFromBookings(id);
        });
    }

    public ClientDetails createClient(Client client) {
        GymValidator.validateClient(client);

        String name = client.name().trim();

        return repository.inWriteLock(() -> {
            String id = UUID.randomUUID().toString();
            Client stored = new Client(id, name, client.type());
            repository.saveClient(stored);
            return ClientDetails.from(stored, 0);
        });
    }

    public ClientDetails getClient(String id) {
        return repository.inReadLock(() -> toClientDetails(findClient(id)));
    }

    public List<ClientDetails> getClients(String type) {
        String normalizedType = normalizeOptional(type);
        if (normalizedType != null) {
            boolean validType = Arrays.stream(ClientType.values())
                    .anyMatch(t -> t.name().equalsIgnoreCase(normalizedType));
            if (!validType) {
                throw new IllegalArgumentException(
                        "Тип абонемента должен быть BASIC или PREMIUM");
            }
        }

        return repository.inReadLock(() -> repository.findAllClients().stream()
                .filter(client -> normalizedType == null
                        || normalizedType.equalsIgnoreCase(client.type().name()))
                .map(this::toClientDetails)
                .toList());
    }

    public ClientDetails updateClient(String id, Client updated) {
        GymValidator.validateClient(updated);

        String name = updated.name().trim();

        return repository.inWriteLock(() -> {
            findClient(id);

            int activeBookings = repository.countBookingsForClient(id);
            int newLimit = updated.type().getLimit();
            if (activeBookings > newLimit) {
                throw new BusinessRuleException("Смена абонемента на " + updated.type()
                        + " невозможна: у клиента уже " + activeBookings
                        + " записей (лимит " + newLimit + ")");
            }

            Client saved = new Client(id, name, updated.type());
            repository.saveClient(saved);
            return ClientDetails.from(saved, activeBookings);
        });
    }

    public void deleteClient(String id) {
        repository.inWriteLock(() -> {
            if (repository.removeClient(id) == null) {
                throw new NotFoundException("Клиент не найден");
            }
            repository.removeBookingsForClient(id);
        });
    }

    public void bookSession(String clientId, String trainerId) {
        repository.inWriteLock(() -> {
            Client client = findClient(clientId);
            Trainer trainer = findTrainer(trainerId);

            if (repository.hasBooking(clientId, trainerId)) {
                throw new BusinessRuleException("Клиент уже записан к этому тренеру");
            }

            int trainerBookings = repository.countBookingsForTrainer(trainerId);
            if (trainerBookings >= trainer.maxCapacity()) {
                throw new BusinessRuleException("У тренера нет свободных мест");
            }

            int clientBookings = repository.countBookingsForClient(clientId);
            if (clientBookings >= client.type().getLimit()) {
                throw new BusinessRuleException(
                        "Исчерпан лимит записей по абонементу " + client.type());
            }

            repository.addBooking(clientId, trainerId);
        });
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

    private TrainerDetails toTrainerDetails(Trainer trainer) {
        return TrainerDetails.from(trainer, repository.countBookingsForTrainer(trainer.id()));
    }

    private ClientDetails toClientDetails(Client client) {
        return ClientDetails.from(client, repository.countBookingsForClient(client.id()));
    }

    private static String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}