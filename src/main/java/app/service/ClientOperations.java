package app.service;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.domain.Client;
import app.domain.ClientDetails;
import app.domain.ClientType;
import app.exception.BusinessRuleException;
import app.exception.NotFoundException;
import app.repository.GymRepository;
import app.validation.GymValidator;

@Service
class ClientOperations extends ResourceLocks {
    ClientOperations(GymRepository repository) {
        super(repository);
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
        return repository.findAllClientDetails(parseType(type));
    }

    static ClientType parseType(String type) {
        ClientType parsedType = null;
        String normalizedType = normalizeOptional(type);
        if (normalizedType != null) {
            parsedType = Arrays.stream(ClientType.values())
                    .filter(t -> t.name().equalsIgnoreCase(normalizedType))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Тип абонемента должен быть BASIC или PREMIUM"));
        }

        return parsedType;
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
}
