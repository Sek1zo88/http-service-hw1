package app.service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import app.domain.Client;
import app.domain.ClientDetails;
import app.domain.ClientType;
import app.domain.Trainer;
import app.domain.TrainerDetails;
import app.exception.BusinessRuleException;
import app.exception.NotFoundException;
import app.repository.InMemoryGymRepository;

class GymServiceTest {
    private InMemoryGymRepository repository;
    private GymService service;

    @BeforeEach
    void setUp() {
        repository = new InMemoryGymRepository();
        service = new GymService(repository);
    }

    @Test
    void createsReadsAndUpdatesTrainer() {
        TrainerDetails created = service.createTrainer(
                new Trainer(null, "Анна", "Yoga", 3));

        TrainerDetails updated = service.updateTrainer(created.id(),
                new Trainer(null, "Анна Петрова", "Crossfit", 4));

        assertEquals(created.id(), updated.id());
        assertEquals("Анна Петрова", service.getTrainer(created.id()).name());
        assertEquals("Crossfit", service.getTrainer(created.id()).specialty());
        assertEquals(4, service.getTrainer(created.id()).maxCapacity());
        assertEquals(0, service.getTrainer(created.id()).activeBookings());
    }

    @Test
    void createsReadsAndUpdatesClient() {
        ClientDetails created = service.createClient(
                new Client(null, "Иван", ClientType.BASIC));

        ClientDetails updated = service.updateClient(created.id(),
                new Client(null, "Иван Петров", ClientType.PREMIUM));

        assertEquals(created.id(), updated.id());
        assertEquals("Иван Петров", service.getClient(created.id()).name());
        assertEquals(ClientType.PREMIUM, service.getClient(created.id()).type());
        assertEquals(0, service.getClient(created.id()).activeBookings());
    }

    @Test
    void bookingChangesClientAndTrainerState() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);

        service.bookSession(client.id(), trainer.id());

        assertEquals(1, service.getClient(client.id()).activeBookings());
        assertEquals(1, service.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void rejectsDuplicateBooking() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 2);
        ClientDetails client = createClient("Клиент", ClientType.PREMIUM);
        service.bookSession(client.id(), trainer.id());

        assertThrows(BusinessRuleException.class,
                () -> service.bookSession(client.id(), trainer.id()));
        assertEquals(1, service.getClient(client.id()).activeBookings());
        assertEquals(1, service.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void rejectsBookingWhenTrainerCapacityReached() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 1);
        ClientDetails first = createClient("Первый", ClientType.BASIC);
        ClientDetails second = createClient("Второй", ClientType.BASIC);
        service.bookSession(first.id(), trainer.id());

        assertThrows(BusinessRuleException.class,
                () -> service.bookSession(second.id(), trainer.id()));
        assertEquals(0, service.getClient(second.id()).activeBookings());
        assertEquals(1, service.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void rejectsBookingWhenClientLimitReached() {
        TrainerDetails first = createTrainer("Первый", "Yoga", 1);
        TrainerDetails second = createTrainer("Второй", "Boxing", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        service.bookSession(client.id(), first.id());

        assertThrows(BusinessRuleException.class,
                () -> service.bookSession(client.id(), second.id()));
        assertEquals(1, service.getClient(client.id()).activeBookings());
        assertEquals(0, service.getTrainer(second.id()).activeBookings());
    }

    @Test
    void allowsPremiumClientUpToFiveBookingsAndRejectsSixth() {
        ClientDetails premium = createClient("Премиум", ClientType.PREMIUM);
        for (int i = 1; i <= 5; i++) {
            TrainerDetails trainer = createTrainer("Тренер " + i, "Yoga", 1);
            service.bookSession(premium.id(), trainer.id());
        }
        assertEquals(5, service.getClient(premium.id()).activeBookings());

        TrainerDetails sixthTrainer = createTrainer("Тренер 6", "Boxing", 1);
        assertThrows(BusinessRuleException.class,
                () -> service.bookSession(premium.id(), sixthTrainer.id()));
        assertEquals(5, service.getClient(premium.id()).activeBookings());
        assertEquals(0, service.getTrainer(sixthTrainer.id()).activeBookings());
    }

    @Test
    void rejectsTrainerCapacityBelowExistingBookings() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 2);
        ClientDetails first = createClient("Первый", ClientType.BASIC);
        ClientDetails second = createClient("Второй", ClientType.BASIC);
        service.bookSession(first.id(), trainer.id());
        service.bookSession(second.id(), trainer.id());

        assertThrows(BusinessRuleException.class, () -> service.updateTrainer(
                trainer.id(), new Trainer(null, "Тренер", "Yoga", 1)));
        assertEquals(2, service.getTrainer(trainer.id()).maxCapacity());
        assertEquals(2, service.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void rejectsClientDowngradeBelowExistingBookings() {
        TrainerDetails first = createTrainer("Первый", "Yoga", 1);
        TrainerDetails second = createTrainer("Второй", "Boxing", 1);
        ClientDetails client = createClient("Клиент", ClientType.PREMIUM);
        service.bookSession(client.id(), first.id());
        service.bookSession(client.id(), second.id());

        assertThrows(BusinessRuleException.class, () -> service.updateClient(
                client.id(), new Client(null, "Клиент", ClientType.BASIC)));
        assertEquals(ClientType.PREMIUM, service.getClient(client.id()).type());
        assertEquals(2, service.getClient(client.id()).activeBookings());
    }

    @Test
    void allowsUpdatingLimitsEqualToCurrentActiveBookings() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 3);
        ClientDetails client = createClient("Клиент", ClientType.PREMIUM);
        ClientDetails other = createClient("Второй", ClientType.BASIC);

        service.bookSession(client.id(), trainer.id());
        service.bookSession(other.id(), trainer.id());

        TrainerDetails updatedTrainer = service.updateTrainer(
                trainer.id(), new Trainer(null, "Тренер", "Yoga", 2));
        assertEquals(2, updatedTrainer.maxCapacity());
        assertEquals(2, service.getTrainer(trainer.id()).maxCapacity());

        ClientDetails downgradedClient = service.updateClient(
                client.id(), new Client(null, "Клиент", ClientType.BASIC));
        assertEquals(ClientType.BASIC, downgradedClient.type());
        assertEquals(ClientType.BASIC, service.getClient(client.id()).type());

        TrainerDetails anotherTrainer = createTrainer("Другой", "Boxing", 1);
        assertThrows(BusinessRuleException.class,
                () -> service.bookSession(client.id(), anotherTrainer.id()));
    }

    @Test
    void deletingTrainerRemovesBookingAndReleasesClientLimit() {
        TrainerDetails first = createTrainer("Первый", "Crossfit", 1);
        TrainerDetails second = createTrainer("Второй", "Yoga", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        service.bookSession(client.id(), first.id());

        service.deleteTrainer(first.id());

        assertThrows(NotFoundException.class, () -> service.getTrainer(first.id()));
        assertEquals(0, service.getClient(client.id()).activeBookings());
        service.bookSession(client.id(), second.id());
        assertEquals(1, service.getClient(client.id()).activeBookings());
        assertEquals(1, service.getTrainer(second.id()).activeBookings());
    }

    @Test
    void deletingClientReleasesTrainerCapacity() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        service.bookSession(client.id(), trainer.id());

        service.deleteClient(client.id());

        assertEquals(0, service.getTrainer(trainer.id()).activeBookings());
        assertThrows(NotFoundException.class, () -> service.getClient(client.id()));

        ClientDetails replacement = createClient("Новый клиент", ClientType.BASIC);
        service.bookSession(replacement.id(), trainer.id());
        assertEquals(1, service.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void reportsMissingResources() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);

        assertThrows(NotFoundException.class, () -> service.getTrainer("missing"));
        assertThrows(NotFoundException.class, () -> service.getClient("missing"));
        assertThrows(NotFoundException.class, () -> service.updateTrainer(
                "missing", new Trainer(null, "Анна", "Yoga", 2)));
        assertThrows(NotFoundException.class, () -> service.deleteTrainer("missing"));
        assertThrows(NotFoundException.class, () -> service.updateClient(
                "missing", new Client(null, "Иван", ClientType.BASIC)));
        assertThrows(NotFoundException.class, () -> service.deleteClient("missing"));
        assertThrows(NotFoundException.class,
                () -> service.bookSession("missing", trainer.id()));
        assertThrows(NotFoundException.class,
                () -> service.bookSession(client.id(), "missing"));
    }

    @Test
    void validatesNullEmptyAndBoundaryInput() {
        assertThrows(IllegalArgumentException.class, () -> service.createTrainer(null));
        assertThrows(IllegalArgumentException.class,
                () -> service.createTrainer(new Trainer(null, " ", "Yoga", 1)));
        assertThrows(IllegalArgumentException.class,
                () -> service.createTrainer(new Trainer(null, "Тренер", " ", 1)));
        assertThrows(IllegalArgumentException.class,
                () -> service.createTrainer(new Trainer(null, "Тренер", "Yoga", 0)));
        assertThrows(IllegalArgumentException.class, () -> service.createClient(null));
        assertThrows(IllegalArgumentException.class,
                () -> service.createClient(new Client(null, " ", ClientType.BASIC)));
        assertThrows(IllegalArgumentException.class,
                () -> service.createClient(new Client(null, "Клиент", null)));
        assertThrows(IllegalArgumentException.class,
                () -> service.getClients("UNKNOWN"));
    }

    @Test
    void validatesInputOnUpdate() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 2);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);

        assertThrows(IllegalArgumentException.class,
                () -> service.updateTrainer(trainer.id(), null));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateTrainer(trainer.id(), new Trainer(null, " ", "Yoga", 2)));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateTrainer(trainer.id(), new Trainer(null, "Тренер", " ", 2)));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateTrainer(trainer.id(), new Trainer(null, "Тренер", "Yoga", -1)));

        assertThrows(IllegalArgumentException.class,
                () -> service.updateClient(client.id(), null));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateClient(client.id(), new Client(null, "", ClientType.BASIC)));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateClient(client.id(), new Client(null, "Клиент", null)));
    }

    @Test
    void filtersAreOptionalAndCaseInsensitive() {
        createTrainer("Первый", "Crossfit", 1);
        createTrainer("Второй", "Yoga", 1);
        createClient("Первый", ClientType.BASIC);
        createClient("Второй", ClientType.PREMIUM);

        assertEquals(2, service.getTrainers(null).size());
        assertEquals(2, service.getTrainers("   ").size());
        assertEquals(1, service.getTrainers("crossfit").size());
        assertEquals(2, service.getClients(null).size());
        assertEquals(2, service.getClients("   ").size());
        assertEquals(1, service.getClients("basic").size());
    }

    @Test
    void repositoryReturnsUnmodifiableCollections() {
        createTrainer("Тренер", "Yoga", 1);
        createClient("Клиент", ClientType.BASIC);

        assertThrows(UnsupportedOperationException.class, () -> repository.findAllTrainers().clear());
        assertThrows(UnsupportedOperationException.class, () -> repository.findAllClients().clear());
    }

    @Test
    void concurrentReadsSeeCompleteTrainerSnapshots() throws Exception {
        TrainerDetails created = createTrainer("A", "Yoga", 2);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Future<?> writer = executor.submit(() -> {
                await(start);
                for (int i = 0; i < 2_000; i++) {
                    Trainer state = (i & 1) == 0
                            ? new Trainer(null, "A", "Yoga", 2)
                            : new Trainer(null, "B", "Boxing", 3);
                    service.updateTrainer(created.id(), state);
                }
            });
            Future<?> reader = executor.submit(() -> {
                await(start);
                for (int i = 0; i < 2_000; i++) {
                    TrainerDetails snapshot = service.getTrainer(created.id());
                    boolean stateA = snapshot.name().equals("A")
                            && snapshot.specialty().equals("Yoga")
                            && snapshot.maxCapacity() == 2;
                    boolean stateB = snapshot.name().equals("B")
                            && snapshot.specialty().equals("Boxing")
                            && snapshot.maxCapacity() == 3;
                    assertTrue(stateA || stateB, "Получено частично обновлённое состояние");
                }
            });

            start.countDown();
            writer.get();
            reader.get();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentBookingsRespectTrainerCapacity() throws Exception {
        TrainerDetails trainer = createTrainer("Тренер", "Crossfit", 1);
        int threads = 8;
        List<ClientDetails> clients = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            clients.add(createClient("Клиент " + i, ClientType.BASIC));
        }

        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();

        try {
            List<Future<?>> futures = new ArrayList<>();
            for (ClientDetails client : clients) {
                futures.add(executor.submit(() -> {
                    await(start);
                    try {
                        service.bookSession(client.id(), trainer.id());
                        successes.incrementAndGet();
                    } catch (BusinessRuleException expected) {
                        conflicts.incrementAndGet();
                    }
                }));
            }

            start.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        } finally {
            executor.shutdownNow();
        }

        assertEquals(1, successes.get());
        assertEquals(threads - 1, conflicts.get());
        assertEquals(1, service.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void trimsInputAndFilterValues() {
        TrainerDetails trainer = createTrainer("  Анна  ", "  Yoga  ", 2);
        ClientDetails client = createClient("  Иван  ", ClientType.BASIC);

        assertEquals("Анна", trainer.name());
        assertEquals("Yoga", trainer.specialty());
        assertEquals("Иван", client.name());
        assertEquals(1, service.getTrainers("  yoga  ").size());
        assertEquals(1, service.getClients("  basic  ").size());

        TrainerDetails updatedTrainer = service.updateTrainer(
                trainer.id(), new Trainer(null, "  Анна Иванова  ", "  Boxing  ", 2));
        ClientDetails updatedClient = service.updateClient(
                client.id(), new Client(null, "  Иван Петров  ", ClientType.PREMIUM));

        assertEquals("Анна Иванова", updatedTrainer.name());
        assertEquals("Boxing", updatedTrainer.specialty());
        assertEquals("Иван Петров", updatedClient.name());
    }

    private TrainerDetails createTrainer(String name, String specialty, int maxCapacity) {
        return service.createTrainer(new Trainer(null, name, specialty, maxCapacity));
    }

    private ClientDetails createClient(String name, ClientType type) {
        return service.createClient(new Client(null, name, type));
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(exception);
        }
    }
}