package app.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import app.domain.BookingDetails;
import app.domain.Client;
import app.domain.ClientDetails;
import app.domain.ClientType;
import app.domain.Trainer;
import app.domain.TrainerDetails;
import app.domain.TransferBookingsResult;
import app.exception.BusinessRuleException;
import app.exception.NotFoundException;
import app.repository.InMemoryGymRepository;

class GymServiceTest {
    private InMemoryGymRepository repository;
    private ClientOperations clientOps;
    private TrainerOperations trainerOps;
    private TransferOperations transferOps;
    private BookingOperations bookingOps;

    @BeforeEach
    void setUp() {
        repository = new InMemoryGymRepository();
        clientOps = new ClientOperations(repository);
        trainerOps = new TrainerOperations(repository);
        transferOps = new TransferOperations(repository, trainerOps);
        bookingOps = new BookingOperations(repository);
    }

    @Test
    void createsReadsAndUpdatesTrainer() {
        TrainerDetails created = trainerOps.createTrainer(
                new Trainer(null, "Анна", "Yoga", 3));

        TrainerDetails updated = trainerOps.updateTrainer(created.id(),
                new Trainer(null, "Анна Петрова", "Crossfit", 4, true));

        assertEquals(created.id(), updated.id());
        assertEquals(1L, updated.version());
        assertEquals("Анна Петрова", trainerOps.getTrainer(created.id()).name());
        assertEquals("Crossfit", trainerOps.getTrainer(created.id()).specialty());
        assertEquals(4, trainerOps.getTrainer(created.id()).maxCapacity());
        assertTrue(trainerOps.getTrainer(created.id()).active());
        assertEquals(0, trainerOps.getTrainer(created.id()).activeBookings());
    }

    @Test
    void createsReadsAndUpdatesClient() {
        ClientDetails created = clientOps.createClient(
                new Client(null, "Иван", ClientType.BASIC));

        ClientDetails updated = clientOps.updateClient(created.id(),
                new Client(null, "Иван Петров", ClientType.PREMIUM));

        assertEquals(created.id(), updated.id());
        assertEquals(1L, updated.version());
        assertEquals("Иван Петров", clientOps.getClient(created.id()).name());
        assertEquals(ClientType.PREMIUM, clientOps.getClient(created.id()).type());
        assertEquals(0, clientOps.getClient(created.id()).activeBookings());
    }

    @Test
    void updateTrainerPreservesInactiveStatusWhenActiveIsNull() {
        TrainerDetails inactive = trainerOps.createTrainer(
                new Trainer(null, "Анна", "Yoga", 2, false));

        TrainerDetails updated = trainerOps.updateTrainer(
                inactive.id(),
                new Trainer(null, "Анна Иванова", "Yoga", 3, true),
                null,
                null);

        assertFalse(updated.active());
        assertEquals("Анна Иванова", updated.name());
        assertEquals(3, updated.maxCapacity());
    }

    @Test
    void rejectsManualDeactivationOfTrainerWithActiveBookingsAndAllowsWhenEmpty() {
        TrainerDetails trainer = createTrainer("Иван", "Crossfit", 2);
        ClientDetails client = createClient("Олег", ClientType.BASIC);
        BookingDetails booking = bookingOps.bookSession(client.id(), trainer.id());

        assertThrows(BusinessRuleException.class, () -> trainerOps.updateTrainer(
                trainer.id(),
                new Trainer(null, "Иван", "Crossfit", 2, false),
                false,
                null));
        assertTrue(trainerOps.getTrainer(trainer.id()).active());

        bookingOps.deleteBooking(booking.id());
        TrainerDetails deactivated = trainerOps.updateTrainer(
                trainer.id(),
                new Trainer(null, "Иван", "Crossfit", 2, false),
                false,
                null);
        assertFalse(deactivated.active());
    }

    @Test
    void checksOptimisticVersionOnUpdates() {
        TrainerDetails trainer = createTrainer("Иван", "Crossfit", 2);
        ClientDetails client = createClient("Олег", ClientType.BASIC);
        BookingDetails booking = bookingOps.bookSession(client.id(), trainer.id(), "Старт");

        TrainerDetails updatedTrainer = trainerOps.updateTrainer(
                trainer.id(), new Trainer(null, "Иван 2", "Crossfit", 2), null, trainer.version());
        assertEquals(1L, updatedTrainer.version());
        assertThrows(BusinessRuleException.class, () -> trainerOps.updateTrainer(
                trainer.id(), new Trainer(null, "Иван 3", "Crossfit", 2), null, 0L));

        ClientDetails updatedClient = clientOps.updateClient(
                client.id(), new Client(null, "Олег 2", ClientType.BASIC), client.version());
        assertEquals(1L, updatedClient.version());
        assertThrows(BusinessRuleException.class, () -> clientOps.updateClient(
                client.id(), new Client(null, "Олег 3", ClientType.BASIC), 0L));

        BookingDetails updatedBooking = bookingOps.updateBooking(
                booking.id(), trainer.id(), "Обновлено", booking.version());
        assertEquals(1L, updatedBooking.version());
        assertThrows(BusinessRuleException.class, () -> bookingOps.updateBooking(
                booking.id(), trainer.id(), "Устарело", 0L));
    }

    @Test
    void bookingChangesClientAndTrainerStateAndTruncatesTimestampToMicros() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);

        BookingDetails booking = bookingOps.bookSession(client.id(), trainer.id(), "  Утренняя сессия  ");

        assertEquals(0, booking.createdAt().getNano() % 1_000);
        assertEquals("Утренняя сессия", booking.notes());
        ClientDetails loadedClient = clientOps.getClient(client.id());
        TrainerDetails loadedTrainer = trainerOps.getTrainer(trainer.id());
        assertEquals(1, loadedClient.activeBookings());
        assertEquals(1, loadedClient.bookings().size());
        assertEquals(trainer.id(), loadedClient.bookings().getFirst().trainerId());
        assertEquals("Утренняя сессия", loadedClient.bookings().getFirst().notes());
        assertEquals(1, loadedTrainer.activeBookings());
        assertEquals(client.id(), loadedTrainer.bookings().getFirst().clientId());
    }

    @Test
    void rejectsBookingForInactiveTrainer() {
        TrainerDetails trainer = trainerOps.createTrainer(
                new Trainer(null, "Тренер", "Yoga", 2, false));
        ClientDetails client = createClient("Клиент", ClientType.BASIC);

        assertThrows(BusinessRuleException.class,
                () -> bookingOps.bookSession(client.id(), trainer.id()));
        assertEquals(0, clientOps.getClient(client.id()).activeBookings());
    }

    @Test
    void rejectsDuplicateBooking() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 2);
        ClientDetails client = createClient("Клиент", ClientType.PREMIUM);
        bookingOps.bookSession(client.id(), trainer.id());

        assertThrows(BusinessRuleException.class,
                () -> bookingOps.bookSession(client.id(), trainer.id()));
        assertEquals(1, clientOps.getClient(client.id()).activeBookings());
        assertEquals(1, trainerOps.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void rejectsBookingWhenTrainerCapacityReached() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 1);
        ClientDetails first = createClient("Первый", ClientType.BASIC);
        ClientDetails second = createClient("Второй", ClientType.BASIC);
        bookingOps.bookSession(first.id(), trainer.id());

        assertThrows(BusinessRuleException.class,
                () -> bookingOps.bookSession(second.id(), trainer.id()));
        assertEquals(0, clientOps.getClient(second.id()).activeBookings());
        assertEquals(1, trainerOps.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void rejectsBookingWhenClientLimitReached() {
        TrainerDetails first = createTrainer("Первый", "Yoga", 1);
        TrainerDetails second = createTrainer("Второй", "Boxing", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        bookingOps.bookSession(client.id(), first.id());

        assertThrows(BusinessRuleException.class,
                () -> bookingOps.bookSession(client.id(), second.id()));
        assertEquals(1, clientOps.getClient(client.id()).activeBookings());
        assertEquals(0, trainerOps.getTrainer(second.id()).activeBookings());
    }

    @Test
    void allowsPremiumClientUpToFiveBookingsAndRejectsSixth() {
        ClientDetails premium = createClient("Премиум", ClientType.PREMIUM);
        for (int i = 1; i <= 5; i++) {
            TrainerDetails trainer = createTrainer("Тренер " + i, "Yoga", 1);
            bookingOps.bookSession(premium.id(), trainer.id());
        }
        assertEquals(5, clientOps.getClient(premium.id()).activeBookings());

        TrainerDetails sixthTrainer = createTrainer("Тренер 6", "Boxing", 1);
        assertThrows(BusinessRuleException.class,
                () -> bookingOps.bookSession(premium.id(), sixthTrainer.id()));
        assertEquals(5, clientOps.getClient(premium.id()).activeBookings());
        assertEquals(0, trainerOps.getTrainer(sixthTrainer.id()).activeBookings());
    }

    @Test
    void updatesAndDeletesBooking() {
        TrainerDetails first = createTrainer("Первый", "Yoga", 1);
        TrainerDetails second = createTrainer("Второй", "Boxing", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);

        BookingDetails created = bookingOps.bookSession(client.id(), first.id(), "Начальная заметка");
        BookingDetails updated = bookingOps.updateBooking(created.id(), second.id(), "  Перенесено  ");

        assertEquals(second.id(), updated.trainerId());
        assertEquals("Перенесено", updated.notes());
        assertEquals(0, trainerOps.getTrainer(first.id()).activeBookings());
        assertEquals(1, trainerOps.getTrainer(second.id()).activeBookings());

        bookingOps.deleteBooking(created.id());
        assertThrows(NotFoundException.class, () -> bookingOps.getBooking(created.id()));
        assertEquals(0, trainerOps.getTrainer(second.id()).activeBookings());
        assertEquals(0, clientOps.getClient(client.id()).activeBookings());
    }

    @Test
    void updateBookingAllowsChangingOnlyNotesOnSameFullTrainer() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        BookingDetails created = bookingOps.bookSession(client.id(), trainer.id(), "Старая заметка");

        BookingDetails updated = bookingOps.updateBooking(created.id(), trainer.id(), "  Новая заметка  ");

        assertEquals(trainer.id(), updated.trainerId());
        assertEquals("Новая заметка", updated.notes());
        assertEquals(1, trainerOps.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void updateBookingValidatesTargetTrainerRules() {
        TrainerDetails first = createTrainer("Первый", "Yoga", 2);
        TrainerDetails second = createTrainer("Второй", "Crossfit", 2);
        TrainerDetails full = createTrainer("Полный", "Boxing", 1);
        TrainerDetails inactive = trainerOps.createTrainer(new Trainer(null, "Отпуск", "Yoga", 2, false));
        ClientDetails client = createClient("Клиент", ClientType.PREMIUM);
        ClientDetails other = createClient("Другой", ClientType.BASIC);

        BookingDetails booking = bookingOps.bookSession(client.id(), first.id(), "Заметка");
        bookingOps.bookSession(client.id(), second.id(), "Вторая запись");
        bookingOps.bookSession(other.id(), full.id());

        assertThrows(BusinessRuleException.class,
                () -> bookingOps.updateBooking(booking.id(), second.id(), "Дубль"));
        assertThrows(BusinessRuleException.class,
                () -> bookingOps.updateBooking(booking.id(), full.id(), "Нет мест"));
        assertThrows(BusinessRuleException.class,
                () -> bookingOps.updateBooking(booking.id(), inactive.id(), "Неактивен"));
        assertThrows(NotFoundException.class,
                () -> bookingOps.updateBooking(booking.id(), "missing", "Несуществующий"));

        assertEquals(first.id(), bookingOps.getBooking(booking.id()).trainerId());
        assertEquals("Заметка", bookingOps.getBooking(booking.id()).notes());
    }

    @Test
    void transfersAllBookingsAndDeactivatesSourceTrainer() {
        TrainerDetails source = createTrainer("Исходный", "Crossfit", 2);
        TrainerDetails target = createTrainer("Целевой", "Crossfit", 3);
        ClientDetails first = createClient("Первый", ClientType.BASIC);
        ClientDetails second = createClient("Второй", ClientType.PREMIUM);

        bookingOps.bookSession(first.id(), source.id(), "Заметка 1");
        bookingOps.bookSession(second.id(), source.id(), "Заметка 2");

        TransferBookingsResult result = transferOps.transferBookings(source.id(), target.id());

        assertEquals(2, result.transferredCount());
        assertFalse(result.fromTrainer().active());
        assertEquals(0, result.fromTrainer().activeBookings());
        assertTrue(result.toTrainer().active());
        assertEquals(2, result.toTrainer().activeBookings());
        assertEquals(target.id(), clientOps.getClient(first.id()).bookings().getFirst().trainerId());
        assertEquals(target.id(), clientOps.getClient(second.id()).bookings().getFirst().trainerId());
    }

    @Test
    void transferBookingsRejectsInvalidOrConflictingTransfersWithoutChanges() {
        TrainerDetails source = createTrainer("Исходный", "Crossfit", 2);
        TrainerDetails smallTarget = createTrainer("Маленький", "Crossfit", 1);
        TrainerDetails duplicateTarget = createTrainer("Дубликат", "Crossfit", 3);
        TrainerDetails inactiveTarget = trainerOps.createTrainer(
                new Trainer(null, "Неактивный", "Crossfit", 5, false));
        TrainerDetails emptySource = createTrainer("Пустой", "Yoga", 2);

        ClientDetails first = createClient("Первый", ClientType.PREMIUM);
        ClientDetails second = createClient("Второй", ClientType.PREMIUM);
        bookingOps.bookSession(first.id(), source.id());
        bookingOps.bookSession(second.id(), source.id());
        bookingOps.bookSession(second.id(), duplicateTarget.id());

        assertThrows(BusinessRuleException.class,
                () -> transferOps.transferBookings(source.id(), source.id()));
        assertThrows(BusinessRuleException.class,
                () -> transferOps.transferBookings(emptySource.id(), duplicateTarget.id()));
        assertThrows(BusinessRuleException.class,
                () -> transferOps.transferBookings(source.id(), inactiveTarget.id()));
        assertThrows(BusinessRuleException.class,
                () -> transferOps.transferBookings(source.id(), smallTarget.id()));
        assertThrows(BusinessRuleException.class,
                () -> transferOps.transferBookings(source.id(), duplicateTarget.id()));

        assertTrue(trainerOps.getTrainer(source.id()).active());
        assertEquals(2, trainerOps.getTrainer(source.id()).activeBookings());
        assertEquals(0, trainerOps.getTrainer(smallTarget.id()).activeBookings());
        assertEquals(1, trainerOps.getTrainer(duplicateTarget.id()).activeBookings());
    }

    @Test
    void rejectsTrainerCapacityBelowExistingBookings() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 2);
        ClientDetails first = createClient("Первый", ClientType.BASIC);
        ClientDetails second = createClient("Второй", ClientType.BASIC);
        bookingOps.bookSession(first.id(), trainer.id());
        bookingOps.bookSession(second.id(), trainer.id());

        assertThrows(BusinessRuleException.class, () -> trainerOps.updateTrainer(
                trainer.id(), new Trainer(null, "Тренер", "Yoga", 1)));
        assertEquals(2, trainerOps.getTrainer(trainer.id()).maxCapacity());
        assertEquals(2, trainerOps.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void rejectsClientDowngradeBelowExistingBookings() {
        TrainerDetails first = createTrainer("Первый", "Yoga", 1);
        TrainerDetails second = createTrainer("Второй", "Boxing", 1);
        ClientDetails client = createClient("Клиент", ClientType.PREMIUM);
        bookingOps.bookSession(client.id(), first.id());
        bookingOps.bookSession(client.id(), second.id());

        assertThrows(BusinessRuleException.class, () -> clientOps.updateClient(
                client.id(), new Client(null, "Клиент", ClientType.BASIC)));
        assertEquals(ClientType.PREMIUM, clientOps.getClient(client.id()).type());
        assertEquals(2, clientOps.getClient(client.id()).activeBookings());
    }

    @Test
    void allowsUpdatingLimitsEqualToCurrentActiveBookings() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 3);
        ClientDetails client = createClient("Клиент", ClientType.PREMIUM);
        ClientDetails other = createClient("Второй", ClientType.BASIC);

        bookingOps.bookSession(client.id(), trainer.id());
        bookingOps.bookSession(other.id(), trainer.id());

        TrainerDetails updatedTrainer = trainerOps.updateTrainer(
                trainer.id(), new Trainer(null, "Тренер", "Yoga", 2));
        assertEquals(2, updatedTrainer.maxCapacity());

        ClientDetails downgradedClient = clientOps.updateClient(
                client.id(), new Client(null, "Клиент", ClientType.BASIC));
        assertEquals(ClientType.BASIC, downgradedClient.type());

        TrainerDetails anotherTrainer = createTrainer("Другой", "Boxing", 1);
        assertThrows(BusinessRuleException.class,
                () -> bookingOps.bookSession(client.id(), anotherTrainer.id()));
    }

    @Test
    void deletingTrainerRemovesBookingAndReleasesClientLimit() {
        TrainerDetails first = createTrainer("Первый", "Crossfit", 1);
        TrainerDetails second = createTrainer("Второй", "Yoga", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        bookingOps.bookSession(client.id(), first.id());

        trainerOps.deleteTrainer(first.id());

        assertThrows(NotFoundException.class, () -> trainerOps.getTrainer(first.id()));
        assertEquals(0, clientOps.getClient(client.id()).activeBookings());
        bookingOps.bookSession(client.id(), second.id());
        assertEquals(1, clientOps.getClient(client.id()).activeBookings());
        assertEquals(1, trainerOps.getTrainer(second.id()).activeBookings());
    }

    @Test
    void deletingClientReleasesTrainerCapacity() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        bookingOps.bookSession(client.id(), trainer.id());

        clientOps.deleteClient(client.id());

        assertEquals(0, trainerOps.getTrainer(trainer.id()).activeBookings());
        assertThrows(NotFoundException.class, () -> clientOps.getClient(client.id()));

        ClientDetails replacement = createClient("Новый клиент", ClientType.BASIC);
        bookingOps.bookSession(replacement.id(), trainer.id());
        assertEquals(1, trainerOps.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void reportsMissingResources() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);

        assertThrows(NotFoundException.class, () -> trainerOps.getTrainer("missing"));
        assertThrows(NotFoundException.class, () -> clientOps.getClient("missing"));
        assertThrows(NotFoundException.class, () -> bookingOps.getBooking("missing"));
        assertThrows(NotFoundException.class, () -> trainerOps.updateTrainer(
                "missing", new Trainer(null, "Анна", "Yoga", 2)));
        assertThrows(NotFoundException.class, () -> trainerOps.deleteTrainer("missing"));
        assertThrows(NotFoundException.class, () -> clientOps.updateClient(
                "missing", new Client(null, "Иван", ClientType.BASIC)));
        assertThrows(NotFoundException.class, () -> clientOps.deleteClient("missing"));
        assertThrows(NotFoundException.class, () -> bookingOps.updateBooking(
                "missing", trainer.id(), "Заметка"));
        assertThrows(NotFoundException.class, () -> bookingOps.deleteBooking("missing"));
        assertThrows(NotFoundException.class,
                () -> bookingOps.bookSession("missing", trainer.id()));
        assertThrows(NotFoundException.class,
                () -> bookingOps.bookSession(client.id(), "missing"));
        assertThrows(NotFoundException.class,
                () -> transferOps.transferBookings("missing", trainer.id()));
        assertThrows(NotFoundException.class,
                () -> transferOps.transferBookings(trainer.id(), "missing"));
    }

    @Test
    void validatesNullEmptyAndBoundaryInput() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 2);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        String tooLongText = "a".repeat(256);
        String tooLongNotes = "n".repeat(501);

        assertThrows(IllegalArgumentException.class, () -> trainerOps.createTrainer(null));
        assertThrows(IllegalArgumentException.class,
                () -> trainerOps.createTrainer(new Trainer(null, " ", "Yoga", 1)));
        assertThrows(IllegalArgumentException.class,
                () -> trainerOps.createTrainer(new Trainer(null, tooLongText, "Yoga", 1)));
        assertThrows(IllegalArgumentException.class,
                () -> trainerOps.createTrainer(new Trainer(null, "Тренер", " ", 1)));
        assertThrows(IllegalArgumentException.class,
                () -> trainerOps.createTrainer(new Trainer(null, "Тренер", tooLongText, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> trainerOps.createTrainer(new Trainer(null, "Тренер", "Yoga", 0)));
        assertThrows(IllegalArgumentException.class,
                () -> trainerOps.createTrainer(new Trainer(null, "Тренер", "Yoga", -1)));

        assertThrows(IllegalArgumentException.class, () -> clientOps.createClient(null));
        assertThrows(IllegalArgumentException.class,
                () -> clientOps.createClient(new Client(null, " ", ClientType.BASIC)));
        assertThrows(IllegalArgumentException.class,
                () -> clientOps.createClient(new Client(null, tooLongText, ClientType.BASIC)));
        assertThrows(IllegalArgumentException.class,
                () -> clientOps.createClient(new Client(null, "Клиент", null)));
        assertThrows(IllegalArgumentException.class,
                () -> clientOps.getClients("UNKNOWN"));

        assertThrows(IllegalArgumentException.class,
                () -> bookingOps.bookSession(client.id(), "   ", "Заметка"));
        assertThrows(IllegalArgumentException.class,
                () -> bookingOps.bookSession(client.id(), trainer.id(), tooLongNotes));
        assertThrows(IllegalArgumentException.class,
                () -> transferOps.transferBookings(trainer.id(), "   "));
    }

    @Test
    void validatesInputOnUpdate() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 2);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        BookingDetails booking = bookingOps.bookSession(client.id(), trainer.id(), "Ок");
        String tooLongText = "a".repeat(256);
        String tooLongNotes = "n".repeat(501);

        assertThrows(IllegalArgumentException.class,
                () -> trainerOps.updateTrainer(trainer.id(), null));
        assertThrows(IllegalArgumentException.class,
                () -> trainerOps.updateTrainer(trainer.id(), new Trainer(null, " ", "Yoga", 2)));
        assertThrows(IllegalArgumentException.class,
                () -> trainerOps.updateTrainer(trainer.id(), new Trainer(null, tooLongText, "Yoga", 2)));
        assertThrows(IllegalArgumentException.class,
                () -> trainerOps.updateTrainer(trainer.id(), new Trainer(null, "Тренер", " ", 2)));
        assertThrows(IllegalArgumentException.class,
                () -> trainerOps.updateTrainer(trainer.id(), new Trainer(null, "Тренер", tooLongText, 2)));
        assertThrows(IllegalArgumentException.class,
                () -> trainerOps.updateTrainer(trainer.id(), new Trainer(null, "Тренер", "Yoga", -1)));

        assertThrows(IllegalArgumentException.class,
                () -> clientOps.updateClient(client.id(), null));
        assertThrows(IllegalArgumentException.class,
                () -> clientOps.updateClient(client.id(), new Client(null, "", ClientType.BASIC)));
        assertThrows(IllegalArgumentException.class,
                () -> clientOps.updateClient(client.id(), new Client(null, tooLongText, ClientType.BASIC)));
        assertThrows(IllegalArgumentException.class,
                () -> clientOps.updateClient(client.id(), new Client(null, "Клиент", null)));

        assertThrows(IllegalArgumentException.class,
                () -> bookingOps.updateBooking(booking.id(), "   ", "Заметка"));
        assertThrows(IllegalArgumentException.class,
                () -> bookingOps.updateBooking(booking.id(), trainer.id(), tooLongNotes));
    }

    @Test
    void filtersAndUpdatesAreOptionalCaseInsensitiveAndTrimmed() {
        TrainerDetails trainer = createTrainer("  Анна  ", "  Crossfit  ", 2);
        ClientDetails client = createClient("  Иван  ", ClientType.BASIC);
        createTrainer("Второй", "Yoga", 1);
        createClient("Второй", ClientType.PREMIUM);

        assertEquals("Анна", trainer.name());
        assertEquals("Crossfit", trainer.specialty());
        assertEquals("Иван", client.name());
        assertEquals(2, trainerOps.getTrainers(null).size());
        assertEquals(2, trainerOps.getTrainers("   ").size());
        assertEquals(1, trainerOps.getTrainers("  crossfit  ").size());
        assertEquals(2, clientOps.getClients(null).size());
        assertEquals(2, clientOps.getClients("   ").size());
        assertEquals(1, clientOps.getClients("  basic  ").size());

        TrainerDetails updatedTrainer = trainerOps.updateTrainer(
                trainer.id(), new Trainer(null, "  Анна Иванова  ", "  Boxing  ", 2));
        ClientDetails updatedClient = clientOps.updateClient(
                client.id(), new Client(null, "  Иван Петров  ", ClientType.PREMIUM));

        assertEquals("Анна Иванова", updatedTrainer.name());
        assertEquals("Boxing", updatedTrainer.specialty());
        assertEquals("Иван Петров", updatedClient.name());
    }

    @Test
    void returnedDetailsExposeUnmodifiableBookingsLists() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 2);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        bookingOps.bookSession(client.id(), trainer.id(), "Заметка");

        TrainerDetails loadedTrainer = trainerOps.getTrainer(trainer.id());
        ClientDetails loadedClient = clientOps.getClient(client.id());

        assertThrows(UnsupportedOperationException.class, () -> loadedTrainer.bookings().clear());
        assertThrows(UnsupportedOperationException.class, () -> loadedClient.bookings().clear());
    }

    private TrainerDetails createTrainer(String name, String specialty, int maxCapacity) {
        return trainerOps.createTrainer(new Trainer(null, name, specialty, maxCapacity));
    }

    private ClientDetails createClient(String name, ClientType type) {
        return clientOps.createClient(new Client(null, name, type));
    }
}
