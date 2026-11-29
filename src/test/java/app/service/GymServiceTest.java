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
                new Trainer(null, "Анна Петрова", "Crossfit", 4, true));

        assertEquals(created.id(), updated.id());
        assertEquals(1L, updated.version());
        assertEquals("Анна Петрова", service.getTrainer(created.id()).name());
        assertEquals("Crossfit", service.getTrainer(created.id()).specialty());
        assertEquals(4, service.getTrainer(created.id()).maxCapacity());
        assertTrue(service.getTrainer(created.id()).active());
        assertEquals(0, service.getTrainer(created.id()).activeBookings());
    }

    @Test
    void createsReadsAndUpdatesClient() {
        ClientDetails created = service.createClient(
                new Client(null, "Иван", ClientType.BASIC));

        ClientDetails updated = service.updateClient(created.id(),
                new Client(null, "Иван Петров", ClientType.PREMIUM));

        assertEquals(created.id(), updated.id());
        assertEquals(1L, updated.version());
        assertEquals("Иван Петров", service.getClient(created.id()).name());
        assertEquals(ClientType.PREMIUM, service.getClient(created.id()).type());
        assertEquals(0, service.getClient(created.id()).activeBookings());
    }

    @Test
    void updateTrainerPreservesInactiveStatusWhenActiveIsNull() {
        TrainerDetails inactive = service.createTrainer(
                new Trainer(null, "Анна", "Yoga", 2, false));

        TrainerDetails updated = service.updateTrainer(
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
        BookingDetails booking = service.bookSession(client.id(), trainer.id());

        assertThrows(BusinessRuleException.class, () -> service.updateTrainer(
                trainer.id(),
                new Trainer(null, "Иван", "Crossfit", 2, false),
                false,
                null));
        assertTrue(service.getTrainer(trainer.id()).active());

        service.deleteBooking(booking.id());
        TrainerDetails deactivated = service.updateTrainer(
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
        BookingDetails booking = service.bookSession(client.id(), trainer.id(), "Старт");

        TrainerDetails updatedTrainer = service.updateTrainer(
                trainer.id(), new Trainer(null, "Иван 2", "Crossfit", 2), null, trainer.version());
        assertEquals(1L, updatedTrainer.version());
        assertThrows(BusinessRuleException.class, () -> service.updateTrainer(
                trainer.id(), new Trainer(null, "Иван 3", "Crossfit", 2), null, 0L));

        ClientDetails updatedClient = service.updateClient(
                client.id(), new Client(null, "Олег 2", ClientType.BASIC), client.version());
        assertEquals(1L, updatedClient.version());
        assertThrows(BusinessRuleException.class, () -> service.updateClient(
                client.id(), new Client(null, "Олег 3", ClientType.BASIC), 0L));

        BookingDetails updatedBooking = service.updateBooking(
                booking.id(), trainer.id(), "Обновлено", booking.version());
        assertEquals(1L, updatedBooking.version());
        assertThrows(BusinessRuleException.class, () -> service.updateBooking(
                booking.id(), trainer.id(), "Устарело", 0L));
    }

    @Test
    void bookingChangesClientAndTrainerStateAndTruncatesTimestampToMicros() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);

        BookingDetails booking = service.bookSession(client.id(), trainer.id(), "  Утренняя сессия  ");

        assertEquals(0, booking.createdAt().getNano() % 1_000);
        assertEquals("Утренняя сессия", booking.notes());
        ClientDetails loadedClient = service.getClient(client.id());
        TrainerDetails loadedTrainer = service.getTrainer(trainer.id());
        assertEquals(1, loadedClient.activeBookings());
        assertEquals(1, loadedClient.bookings().size());
        assertEquals(trainer.id(), loadedClient.bookings().getFirst().trainerId());
        assertEquals("Утренняя сессия", loadedClient.bookings().getFirst().notes());
        assertEquals(1, loadedTrainer.activeBookings());
        assertEquals(client.id(), loadedTrainer.bookings().getFirst().clientId());
    }

    @Test
    void rejectsBookingForInactiveTrainer() {
        TrainerDetails trainer = service.createTrainer(
                new Trainer(null, "Тренер", "Yoga", 2, false));
        ClientDetails client = createClient("Клиент", ClientType.BASIC);

        assertThrows(BusinessRuleException.class,
                () -> service.bookSession(client.id(), trainer.id()));
        assertEquals(0, service.getClient(client.id()).activeBookings());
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
    void updatesAndDeletesBooking() {
        TrainerDetails first = createTrainer("Первый", "Yoga", 1);
        TrainerDetails second = createTrainer("Второй", "Boxing", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);

        BookingDetails created = service.bookSession(client.id(), first.id(), "Начальная заметка");
        BookingDetails updated = service.updateBooking(created.id(), second.id(), "  Перенесено  ");

        assertEquals(second.id(), updated.trainerId());
        assertEquals("Перенесено", updated.notes());
        assertEquals(0, service.getTrainer(first.id()).activeBookings());
        assertEquals(1, service.getTrainer(second.id()).activeBookings());

        service.deleteBooking(created.id());
        assertThrows(NotFoundException.class, () -> service.getBooking(created.id()));
        assertEquals(0, service.getTrainer(second.id()).activeBookings());
        assertEquals(0, service.getClient(client.id()).activeBookings());
    }

    @Test
    void updateBookingAllowsChangingOnlyNotesOnSameFullTrainer() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 1);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        BookingDetails created = service.bookSession(client.id(), trainer.id(), "Старая заметка");

        BookingDetails updated = service.updateBooking(created.id(), trainer.id(), "  Новая заметка  ");

        assertEquals(trainer.id(), updated.trainerId());
        assertEquals("Новая заметка", updated.notes());
        assertEquals(1, service.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void updateBookingValidatesTargetTrainerRules() {
        TrainerDetails first = createTrainer("Первый", "Yoga", 2);
        TrainerDetails second = createTrainer("Второй", "Crossfit", 2);
        TrainerDetails full = createTrainer("Полный", "Boxing", 1);
        TrainerDetails inactive = service.createTrainer(new Trainer(null, "Отпуск", "Yoga", 2, false));
        ClientDetails client = createClient("Клиент", ClientType.PREMIUM);
        ClientDetails other = createClient("Другой", ClientType.BASIC);

        BookingDetails booking = service.bookSession(client.id(), first.id(), "Заметка");
        service.bookSession(client.id(), second.id(), "Вторая запись");
        service.bookSession(other.id(), full.id());

        assertThrows(BusinessRuleException.class,
                () -> service.updateBooking(booking.id(), second.id(), "Дубль"));
        assertThrows(BusinessRuleException.class,
                () -> service.updateBooking(booking.id(), full.id(), "Нет мест"));
        assertThrows(BusinessRuleException.class,
                () -> service.updateBooking(booking.id(), inactive.id(), "Неактивен"));
        assertThrows(NotFoundException.class,
                () -> service.updateBooking(booking.id(), "missing", "Несуществующий"));

        assertEquals(first.id(), service.getBooking(booking.id()).trainerId());
        assertEquals("Заметка", service.getBooking(booking.id()).notes());
    }

    @Test
    void transfersAllBookingsAndDeactivatesSourceTrainer() {
        TrainerDetails source = createTrainer("Исходный", "Crossfit", 2);
        TrainerDetails target = createTrainer("Целевой", "Crossfit", 3);
        ClientDetails first = createClient("Первый", ClientType.BASIC);
        ClientDetails second = createClient("Второй", ClientType.PREMIUM);

        service.bookSession(first.id(), source.id(), "Заметка 1");
        service.bookSession(second.id(), source.id(), "Заметка 2");

        TransferBookingsResult result = service.transferBookings(source.id(), target.id());

        assertEquals(2, result.transferredCount());
        assertFalse(result.fromTrainer().active());
        assertEquals(0, result.fromTrainer().activeBookings());
        assertTrue(result.toTrainer().active());
        assertEquals(2, result.toTrainer().activeBookings());
        assertEquals(target.id(), service.getClient(first.id()).bookings().getFirst().trainerId());
        assertEquals(target.id(), service.getClient(second.id()).bookings().getFirst().trainerId());
    }

    @Test
    void transferBookingsRejectsInvalidOrConflictingTransfersWithoutChanges() {
        TrainerDetails source = createTrainer("Исходный", "Crossfit", 2);
        TrainerDetails smallTarget = createTrainer("Маленький", "Crossfit", 1);
        TrainerDetails duplicateTarget = createTrainer("Дубликат", "Crossfit", 3);
        TrainerDetails inactiveTarget = service.createTrainer(
                new Trainer(null, "Неактивный", "Crossfit", 5, false));
        TrainerDetails emptySource = createTrainer("Пустой", "Yoga", 2);

        ClientDetails first = createClient("Первый", ClientType.PREMIUM);
        ClientDetails second = createClient("Второй", ClientType.PREMIUM);
        service.bookSession(first.id(), source.id());
        service.bookSession(second.id(), source.id());
        service.bookSession(second.id(), duplicateTarget.id());

        assertThrows(BusinessRuleException.class,
                () -> service.transferBookings(source.id(), source.id()));
        assertThrows(BusinessRuleException.class,
                () -> service.transferBookings(emptySource.id(), duplicateTarget.id()));
        assertThrows(BusinessRuleException.class,
                () -> service.transferBookings(source.id(), inactiveTarget.id()));
        assertThrows(BusinessRuleException.class,
                () -> service.transferBookings(source.id(), smallTarget.id()));
        assertThrows(BusinessRuleException.class,
                () -> service.transferBookings(source.id(), duplicateTarget.id()));

        assertTrue(service.getTrainer(source.id()).active());
        assertEquals(2, service.getTrainer(source.id()).activeBookings());
        assertEquals(0, service.getTrainer(smallTarget.id()).activeBookings());
        assertEquals(1, service.getTrainer(duplicateTarget.id()).activeBookings());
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

        ClientDetails downgradedClient = service.updateClient(
                client.id(), new Client(null, "Клиент", ClientType.BASIC));
        assertEquals(ClientType.BASIC, downgradedClient.type());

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
        assertThrows(NotFoundException.class, () -> service.getBooking("missing"));
        assertThrows(NotFoundException.class, () -> service.updateTrainer(
                "missing", new Trainer(null, "Анна", "Yoga", 2)));
        assertThrows(NotFoundException.class, () -> service.deleteTrainer("missing"));
        assertThrows(NotFoundException.class, () -> service.updateClient(
                "missing", new Client(null, "Иван", ClientType.BASIC)));
        assertThrows(NotFoundException.class, () -> service.deleteClient("missing"));
        assertThrows(NotFoundException.class, () -> service.updateBooking(
                "missing", trainer.id(), "Заметка"));
        assertThrows(NotFoundException.class, () -> service.deleteBooking("missing"));
        assertThrows(NotFoundException.class,
                () -> service.bookSession("missing", trainer.id()));
        assertThrows(NotFoundException.class,
                () -> service.bookSession(client.id(), "missing"));
        assertThrows(NotFoundException.class,
                () -> service.transferBookings("missing", trainer.id()));
        assertThrows(NotFoundException.class,
                () -> service.transferBookings(trainer.id(), "missing"));
    }

    @Test
    void validatesNullEmptyAndBoundaryInput() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 2);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        String tooLongText = "a".repeat(256);
        String tooLongNotes = "n".repeat(501);

        assertThrows(IllegalArgumentException.class, () -> service.createTrainer(null));
        assertThrows(IllegalArgumentException.class,
                () -> service.createTrainer(new Trainer(null, " ", "Yoga", 1)));
        assertThrows(IllegalArgumentException.class,
                () -> service.createTrainer(new Trainer(null, tooLongText, "Yoga", 1)));
        assertThrows(IllegalArgumentException.class,
                () -> service.createTrainer(new Trainer(null, "Тренер", " ", 1)));
        assertThrows(IllegalArgumentException.class,
                () -> service.createTrainer(new Trainer(null, "Тренер", tooLongText, 1)));
        assertThrows(IllegalArgumentException.class,
                () -> service.createTrainer(new Trainer(null, "Тренер", "Yoga", 0)));
        assertThrows(IllegalArgumentException.class,
                () -> service.createTrainer(new Trainer(null, "Тренер", "Yoga", -1)));

        assertThrows(IllegalArgumentException.class, () -> service.createClient(null));
        assertThrows(IllegalArgumentException.class,
                () -> service.createClient(new Client(null, " ", ClientType.BASIC)));
        assertThrows(IllegalArgumentException.class,
                () -> service.createClient(new Client(null, tooLongText, ClientType.BASIC)));
        assertThrows(IllegalArgumentException.class,
                () -> service.createClient(new Client(null, "Клиент", null)));
        assertThrows(IllegalArgumentException.class,
                () -> service.getClients("UNKNOWN"));

        assertThrows(IllegalArgumentException.class,
                () -> service.bookSession(client.id(), "   ", "Заметка"));
        assertThrows(IllegalArgumentException.class,
                () -> service.bookSession(client.id(), trainer.id(), tooLongNotes));
        assertThrows(IllegalArgumentException.class,
                () -> service.transferBookings(trainer.id(), "   "));
    }

    @Test
    void validatesInputOnUpdate() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 2);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        BookingDetails booking = service.bookSession(client.id(), trainer.id(), "Ок");
        String tooLongText = "a".repeat(256);
        String tooLongNotes = "n".repeat(501);

        assertThrows(IllegalArgumentException.class,
                () -> service.updateTrainer(trainer.id(), null));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateTrainer(trainer.id(), new Trainer(null, " ", "Yoga", 2)));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateTrainer(trainer.id(), new Trainer(null, tooLongText, "Yoga", 2)));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateTrainer(trainer.id(), new Trainer(null, "Тренер", " ", 2)));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateTrainer(trainer.id(), new Trainer(null, "Тренер", tooLongText, 2)));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateTrainer(trainer.id(), new Trainer(null, "Тренер", "Yoga", -1)));

        assertThrows(IllegalArgumentException.class,
                () -> service.updateClient(client.id(), null));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateClient(client.id(), new Client(null, "", ClientType.BASIC)));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateClient(client.id(), new Client(null, tooLongText, ClientType.BASIC)));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateClient(client.id(), new Client(null, "Клиент", null)));

        assertThrows(IllegalArgumentException.class,
                () -> service.updateBooking(booking.id(), "   ", "Заметка"));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateBooking(booking.id(), trainer.id(), tooLongNotes));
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
        assertEquals(2, service.getTrainers(null).size());
        assertEquals(2, service.getTrainers("   ").size());
        assertEquals(1, service.getTrainers("  crossfit  ").size());
        assertEquals(2, service.getClients(null).size());
        assertEquals(2, service.getClients("   ").size());
        assertEquals(1, service.getClients("  basic  ").size());

        TrainerDetails updatedTrainer = service.updateTrainer(
                trainer.id(), new Trainer(null, "  Анна Иванова  ", "  Boxing  ", 2));
        ClientDetails updatedClient = service.updateClient(
                client.id(), new Client(null, "  Иван Петров  ", ClientType.PREMIUM));

        assertEquals("Анна Иванова", updatedTrainer.name());
        assertEquals("Boxing", updatedTrainer.specialty());
        assertEquals("Иван Петров", updatedClient.name());
    }

    @Test
    void returnedDetailsExposeUnmodifiableBookingsLists() {
        TrainerDetails trainer = createTrainer("Тренер", "Yoga", 2);
        ClientDetails client = createClient("Клиент", ClientType.BASIC);
        service.bookSession(client.id(), trainer.id(), "Заметка");

        TrainerDetails loadedTrainer = service.getTrainer(trainer.id());
        ClientDetails loadedClient = service.getClient(client.id());

        assertThrows(UnsupportedOperationException.class, () -> loadedTrainer.bookings().clear());
        assertThrows(UnsupportedOperationException.class, () -> loadedClient.bookings().clear());
    }

    private TrainerDetails createTrainer(String name, String specialty, int maxCapacity) {
        return service.createTrainer(new Trainer(null, name, specialty, maxCapacity));
    }

    private ClientDetails createClient(String name, ClientType type) {
        return service.createClient(new Client(null, name, type));
    }
}