package app.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import app.domain.BookingDetails;
import app.domain.Client;
import app.domain.ClientDetails;
import app.domain.ClientType;
import app.domain.Trainer;
import app.domain.TrainerDetails;
import app.domain.TransferBookingsResult;
import app.exception.BusinessRuleException;
import app.exception.NotFoundException;
import app.persistence.entity.BookingEntity;
import app.repository.GymRepository;
import app.service.GymService;
import jakarta.persistence.EntityManagerFactory;

@SpringBootTest
@ActiveProfiles("test")
class GymDatabaseIntegrationTest {
    @Autowired
    private GymService gymService;

    @MockitoSpyBean
    private GymRepository gymRepository;

    @Autowired
    private BookingJpaRepository bookingJpaRepository;

    @Autowired
    private ClientJpaRepository clientJpaRepository;

    @Autowired
    private TrainerJpaRepository trainerJpaRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void cleanDatabase() {
        bookingJpaRepository.deleteAllInBatch();
        clientJpaRepository.deleteAllInBatch();
        trainerJpaRepository.deleteAllInBatch();
    }

    @Test
    void appliesAllThreeFlywayMigrations() {
        Integer appliedMigrations = jdbcTemplate.queryForObject(
                "select count(*) from flyway_schema_history where success = true",
                Integer.class);
        assertEquals(3, appliedMigrations);
    }

    @Test
    void persistsUpdatesAndDeletesRelatedObjectsWithReferentialIntegrity() {
        TrainerDetails first = gymService.createTrainer(new Trainer(null, "Иван", "Crossfit", 2));
        TrainerDetails second = gymService.createTrainer(new Trainer(null, "Анна", "Yoga", 2));
        ClientDetails firstClient = gymService.createClient(new Client(null, "Олег", ClientType.BASIC));
        ClientDetails secondClient = gymService.createClient(new Client(null, "Мария", ClientType.PREMIUM));

        BookingDetails booking = gymService.bookSession(firstClient.id(), first.id(), "Персональная");
        BookingDetails reloaded = gymService.getBooking(booking.id());
        assertNotNull(booking.createdAt());
        assertEquals(booking.createdAt(), reloaded.createdAt());
        assertEquals("Персональная", reloaded.notes());
        assertEquals(0L, reloaded.version());
        assertEquals(1, gymService.getTrainer(first.id()).activeBookings());
        assertEquals(1, gymService.getClient(firstClient.id()).activeBookings());

        BookingDetails updated = gymService.updateBooking(
                booking.id(), second.id(), "Перевод на йогу", reloaded.version());
        assertEquals(second.id(), updated.trainerId());
        assertEquals("Перевод на йогу", updated.notes());
        assertEquals(1L, updated.version());
        assertEquals(0, gymService.getTrainer(first.id()).activeBookings());
        assertEquals(1, gymService.getTrainer(second.id()).activeBookings());

        gymService.deleteBooking(booking.id());
        assertThrows(NotFoundException.class, () -> gymService.getBooking(booking.id()));
        assertEquals(0, gymService.getTrainer(second.id()).activeBookings());
        assertEquals(0, gymService.getClient(firstClient.id()).activeBookings());

        gymService.bookSession(firstClient.id(), first.id(), "Снова к Ивану");
        gymService.bookSession(secondClient.id(), first.id(), "Мария к Ивану");
        gymService.deleteClient(firstClient.id());
        assertEquals(1, gymService.getTrainer(first.id()).activeBookings());

        gymService.deleteTrainer(first.id());
        assertEquals(0, gymService.getClient(secondClient.id()).activeBookings());
        assertEquals(0, bookingJpaRepository.count());
    }

    @Test
    void incrementsVersionsAndRejectsStaleExpectedVersions() {
        TrainerDetails trainer = gymService.createTrainer(new Trainer(null, "Иван", "Crossfit", 2));
        ClientDetails client = gymService.createClient(new Client(null, "Олег", ClientType.BASIC));
        BookingDetails booking = gymService.bookSession(client.id(), trainer.id(), "Первая");

        TrainerDetails updatedTrainer = gymService.updateTrainer(
                trainer.id(), new Trainer(null, "Иван Петров", "Crossfit", 3), null, 0L);
        assertEquals(1L, updatedTrainer.version());
        assertThrows(BusinessRuleException.class, () -> gymService.updateTrainer(
                trainer.id(), new Trainer(null, "Устаревшее имя", "Crossfit", 3), null, 0L));

        ClientDetails updatedClient = gymService.updateClient(
                client.id(), new Client(null, "Олег Сидоров", ClientType.PREMIUM), 0L);
        assertEquals(1L, updatedClient.version());
        assertThrows(BusinessRuleException.class, () -> gymService.updateClient(
                client.id(), new Client(null, "Устаревший клиент", ClientType.PREMIUM), 0L));

        BookingDetails updatedBooking = gymService.updateBooking(
                booking.id(), trainer.id(), "Новая заметка", 0L);
        assertEquals(1L, updatedBooking.version());
        assertThrows(BusinessRuleException.class, () -> gymService.updateBooking(
                booking.id(), trainer.id(), "Устаревшая заметка", 0L));
    }

    @Test
    void optimisticLockRejectsStaleBookingFlushInAnotherPersistenceContext() {
        TrainerDetails trainer = gymService.createTrainer(new Trainer(null, "Иван", "Yoga", 1));
        ClientDetails client = gymService.createClient(new Client(null, "Олег", ClientType.BASIC));
        String id = gymService.bookSession(client.id(), trainer.id()).id();

        assertThrows(OptimisticLockingFailureException.class, () ->
                transactionTemplate.executeWithoutResult(status -> {
                    BookingEntity stale = bookingJpaRepository.findById(id).orElseThrow();
                    inNewTransaction(() -> gymService.updateBooking(id, trainer.id(), "Сохранено"));
                    stale.setNotes("Устаревшая заметка");
                    bookingJpaRepository.flush();
                }));

        BookingDetails reloaded = gymService.getBooking(id);
        assertEquals("Сохранено", reloaded.notes());
        assertEquals(1L, reloaded.version());
    }

    @Test
    void editingProfilesAndNotesDoesNotRequestPessimisticLocks() {
        TrainerDetails trainer = gymService.createTrainer(new Trainer(null, "Иван", "Yoga", 1));
        ClientDetails client = gymService.createClient(new Client(null, "Олег", ClientType.BASIC));
        String id = gymService.bookSession(client.id(), trainer.id()).id();
        clearInvocations(gymRepository);

        gymService.updateTrainer(trainer.id(), new Trainer(null, "Иван", "Pilates", 1));
        gymService.updateClient(client.id(), new Client(null, "Олег Петров", ClientType.BASIC));
        gymService.updateBooking(id, trainer.id(), "Новая заметка");

        verify(gymRepository, never()).findTrainerForUpdate(trainer.id());
        verify(gymRepository, never()).findClientForUpdate(client.id());
        verify(gymRepository, never()).findBookingForUpdate(id);
    }

    @Test
    void deletingBookingHoldsBothParentLocksUntilCommit() {
        TrainerDetails trainer = gymService.createTrainer(new Trainer(null, "Иван", "Yoga", 1));
        ClientDetails client = gymService.createClient(new Client(null, "Олег", ClientType.BASIC));
        String id = gymService.bookSession(client.id(), trainer.id()).id();

        transactionTemplate.executeWithoutResult(status -> {
            gymService.deleteBooking(id);
            inNewTransaction(() -> {
                assertClientLocked(client.id());
                assertTrainerLocked(trainer.id());
            });
        });
        assertEquals(0, gymService.getTrainer(trainer.id()).activeBookings());
        assertEquals(0, gymService.getClient(client.id()).activeBookings());
    }

    @Test
    void deletingClientLocksAllRelatedTrainersUntilCommit() {
        TrainerDetails first = gymService.createTrainer(new Trainer(null, "Иван", "Yoga", 1));
        TrainerDetails second = gymService.createTrainer(new Trainer(null, "Анна", "Yoga", 1));
        ClientDetails client = gymService.createClient(new Client(null, "Олег", ClientType.PREMIUM));
        gymService.bookSession(client.id(), first.id());
        gymService.bookSession(client.id(), second.id());

        transactionTemplate.executeWithoutResult(status -> {
            gymService.deleteClient(client.id());
            inNewTransaction(() -> {
                assertTrainerLocked(first.id());
                assertTrainerLocked(second.id());
            });
        });
        assertEquals(0, bookingJpaRepository.count());
    }

    @Test
    void cannotBookForClientWhileDeletionIsUncommitted() {
        TrainerDetails trainer = gymService.createTrainer(new Trainer(null, "Иван", "Yoga", 1));
        ClientDetails client = gymService.createClient(new Client(null, "Олег", ClientType.BASIC));

        transactionTemplate.executeWithoutResult(status -> {
            gymService.deleteClient(client.id());
            TransientDataAccessException failure = assertThrows(TransientDataAccessException.class,
                    () -> inNewTransaction(() -> {
                        jdbcTemplate.execute("set local lock_timeout = '200ms'");
                        gymService.bookSession(client.id(), trainer.id());
                    }));
            assertTrue(failure instanceof PessimisticLockingFailureException
                    || failure instanceof QueryTimeoutException);
        });
        assertThrows(NotFoundException.class, () -> gymService.getClient(client.id()));
        assertEquals(0, gymService.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void deletingTrainerLocksAffectedClientsUntilCommit() {
        TrainerDetails trainer = gymService.createTrainer(new Trainer(null, "Иван", "Yoga", 2));
        ClientDetails first = gymService.createClient(new Client(null, "Олег", ClientType.BASIC));
        ClientDetails second = gymService.createClient(new Client(null, "Мария", ClientType.BASIC));
        gymService.bookSession(first.id(), trainer.id());
        gymService.bookSession(second.id(), trainer.id());

        transactionTemplate.executeWithoutResult(status -> {
            gymService.deleteTrainer(trainer.id());
            inNewTransaction(() -> {
                assertClientLocked(first.id());
                assertClientLocked(second.id());
            });
        });
        assertEquals(0, bookingJpaRepository.count());
    }

    @Test
    void deletingBookingRejectsConcurrentMoveAfterReadingParticipants() {
        TrainerDetails source = gymService.createTrainer(new Trainer(null, "Иван", "Yoga", 1));
        TrainerDetails target = gymService.createTrainer(new Trainer(null, "Анна", "Yoga", 1));
        ClientDetails client = gymService.createClient(new Client(null, "Олег", ClientType.BASIC));
        String id = gymService.bookSession(client.id(), source.id()).id();

        doAnswer(invocation -> {
            Object snapshot = invocation.callRealMethod();
            inNewTransaction(() -> gymService.updateBooking(id, target.id(), "Перенос"));
            return snapshot;
        }).doCallRealMethod().when(gymRepository).findBookingParticipants(id);

        assertThrows(BusinessRuleException.class, () -> gymService.deleteBooking(id));
        assertEquals(target.id(), gymService.getBooking(id).trainerId());
        assertEquals(1, gymService.getClient(client.id()).activeBookings());
    }

    @Test
    void deletingClientRejectsConcurrentBulkTransferWithoutDeletingBookings() {
        TrainerDetails source = gymService.createTrainer(new Trainer(null, "Иван", "Yoga", 1));
        TrainerDetails target = gymService.createTrainer(new Trainer(null, "Анна", "Yoga", 1));
        ClientDetails client = gymService.createClient(new Client(null, "Олег", ClientType.BASIC));
        String id = gymService.bookSession(client.id(), source.id()).id();

        doAnswer(invocation -> {
            Object snapshot = invocation.callRealMethod();
            inNewTransaction(() -> gymService.transferBookings(source.id(), target.id()));
            return snapshot;
        }).doCallRealMethod().when(gymRepository).findTrainerIdsForClient(client.id());

        assertThrows(BusinessRuleException.class, () -> gymService.deleteClient(client.id()));
        assertEquals(target.id(), gymService.getBooking(id).trainerId());
        assertEquals(1, gymService.getClient(client.id()).activeBookings());
    }

    @Test
    void deletingTrainerRejectsNewBookingAfterLockingOriginalClients() {
        TrainerDetails trainer = gymService.createTrainer(new Trainer(null, "Иван", "Yoga", 1));
        ClientDetails client = gymService.createClient(new Client(null, "Олег", ClientType.BASIC));
        doAnswer(invocation -> {
            Object snapshot = invocation.callRealMethod();
            inNewTransaction(() -> gymService.bookSession(client.id(), trainer.id()));
            return snapshot;
        }).when(gymRepository).lockClientsForTrainer(trainer.id());

        assertThrows(BusinessRuleException.class, () -> gymService.deleteTrainer(trainer.id()));
        assertEquals(1, gymService.getTrainer(trainer.id()).activeBookings());
        assertEquals(1, gymService.getClient(client.id()).activeBookings());
    }

    @Test
    void enforcesDatabaseConstraintsForForeignKeysUniquenessAndChecks() {
        TrainerDetails trainer = gymService.createTrainer(new Trainer(null, "Иван", "Crossfit", 2));
        ClientDetails client = gymService.createClient(new Client(null, "Олег", ClientType.BASIC));
        gymService.bookSession(client.id(), trainer.id(), "Первая");

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "insert into bookings (id, client_id, trainer_id) values (?, ?, ?)",
                "bad-fk-client", "missing-client", trainer.id()));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "insert into bookings (id, client_id, trainer_id) values (?, ?, ?)",
                "bad-fk-trainer", client.id(), "missing-trainer"));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "insert into bookings (id, client_id, trainer_id) values (?, ?, ?)",
                "duplicate-pair", client.id(), trainer.id()));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "insert into trainers (id, name, specialty, max_capacity) values (?, ?, ?, ?)",
                "bad-capacity", "Bad", "Yoga", 0));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "insert into clients (id, name, type) values (?, ?, ?)",
                "bad-type", "Bad", "VIP"));
    }

    @Test
    void transferBookingsCommitsAllRelatedChangesWithBulkUpdate() {
        int bookingsCount = 10;
        TrainerDetails source = gymService.createTrainer(
                new Trainer(null, "Иван", "Crossfit", bookingsCount));
        TrainerDetails target = gymService.createTrainer(
                new Trainer(null, "Анна", "Crossfit", bookingsCount + 2));

        for (int i = 0; i < bookingsCount; i++) {
            ClientDetails client = gymService.createClient(
                    new Client(null, "Клиент " + i, ClientType.BASIC));
            gymService.bookSession(client.id(), source.id(), "Запись " + i);
        }

        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        TransferBookingsResult result = gymService.transferBookings(source.id(), target.id());
        long statementsCount = stats.getPrepareStatementCount();

        assertEquals(bookingsCount, result.transferredCount());
        assertTrue(statementsCount <= 10,
                "Массовый перенос 10 записей должен выполняться за константное число SQL-запросов, а было: "
                        + statementsCount);

        TrainerDetails reloadedSource = gymService.getTrainer(source.id());
        TrainerDetails reloadedTarget = gymService.getTrainer(target.id());
        assertFalse(reloadedSource.active());
        assertEquals(0, reloadedSource.activeBookings());
        assertTrue(reloadedTarget.active());
        assertEquals(bookingsCount, reloadedTarget.activeBookings());
    }

    @Test
    void transferBookingsLeavesNoPartialChangesOnBusinessRuleConflict() {
        TrainerDetails source = gymService.createTrainer(new Trainer(null, "Иван", "Crossfit", 2));
        TrainerDetails target = gymService.createTrainer(new Trainer(null, "Анна", "Crossfit", 3));
        ClientDetails first = gymService.createClient(new Client(null, "Олег", ClientType.PREMIUM));
        ClientDetails second = gymService.createClient(new Client(null, "Мария", ClientType.PREMIUM));

        gymService.bookSession(first.id(), source.id());
        gymService.bookSession(second.id(), source.id());
        gymService.bookSession(second.id(), target.id());

        assertThrows(BusinessRuleException.class,
                () -> gymService.transferBookings(source.id(), target.id()));

        TrainerDetails reloadedSource = gymService.getTrainer(source.id());
        TrainerDetails reloadedTarget = gymService.getTrainer(target.id());
        assertTrue(reloadedSource.active());
        assertEquals(2, reloadedSource.activeBookings());
        assertEquals(1, reloadedTarget.activeBookings());
    }

    @Test
    void transferBookingsRollsBackFlushedTrainerChangeWhenBulkReassignFails() {
        TrainerDetails source = gymService.createTrainer(new Trainer(null, "Иван", "Crossfit", 2));
        TrainerDetails target = gymService.createTrainer(new Trainer(null, "Анна", "Crossfit", 3));
        ClientDetails first = gymService.createClient(new Client(null, "Олег", ClientType.BASIC));
        ClientDetails second = gymService.createClient(new Client(null, "Мария", ClientType.BASIC));

        gymService.bookSession(first.id(), source.id(), "Запись 1");
        gymService.bookSession(second.id(), source.id(), "Запись 2");

        doThrow(new RuntimeException("Simulated failure during bulk reassign"))
                .when(gymRepository)
                .reassignBookings(source.id(), target.id());

        assertThrows(RuntimeException.class,
                () -> gymService.transferBookings(source.id(), target.id()));

        TrainerDetails reloadedSource = gymService.getTrainer(source.id());
        TrainerDetails reloadedTarget = gymService.getTrainer(target.id());
        assertTrue(reloadedSource.active(), "Откат должен вернуть active=true исходному тренеру");
        assertEquals(0L, reloadedSource.version(), "Откат должен вернуть исходную версию тренера");
        assertEquals(2, reloadedSource.activeBookings());
        assertEquals(0, reloadedTarget.activeBookings());
    }

    @Test
    void concurrentBookingsRespectTrainerCapacityInDatabase() throws Exception {
        TrainerDetails trainer = gymService.createTrainer(new Trainer(null, "Тренер", "Crossfit", 1));
        int threads = 8;
        List<ClientDetails> clients = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            clients.add(gymService.createClient(new Client(null, "Клиент " + i, ClientType.BASIC)));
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
                        gymService.bookSession(client.id(), trainer.id());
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
        assertEquals(1, gymService.getTrainer(trainer.id()).activeBookings());
    }

    @Test
    void pessimisticLockTimesOutWhenRowRemainsLocked() throws Exception {
        TrainerDetails trainer = gymService.createTrainer(new Trainer(null, "Иван", "Crossfit", 2));
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<?> holder = null;
        try {
            holder = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                trainerJpaRepository.findByIdForUpdate(trainer.id()).orElseThrow();
                locked.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }));

            assertTrue(locked.await(5, TimeUnit.SECONDS));

            TransientDataAccessException exception = assertThrows(
                    TransientDataAccessException.class,
                    () -> gymService.updateTrainer(
                            trainer.id(), new Trainer(null, "Иван 2", "Crossfit", 3)));
            assertTrue(exception instanceof PessimisticLockingFailureException
                            || exception instanceof QueryTimeoutException,
                    "Ожидалась ошибка блокировки или таймаута, получено: " + exception.getClass());
        } finally {
            release.countDown();
            if (holder != null) {
                holder.get(5, TimeUnit.SECONDS);
            }
            executor.shutdownNow();
        }
    }

    @Test
    void listsWithRelatedBookingsExecuteSingleSqlQueryWithoutNPlusOne() {
        int count = 35;
        List<TrainerDetails> trainers = new ArrayList<>();
        List<ClientDetails> clients = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            trainers.add(gymService.createTrainer(
                    new Trainer(null, String.format("Тренер %02d", i), "Crossfit", 5)));
            clients.add(gymService.createClient(
                    new Client(null, String.format("Клиент %02d", i), ClientType.PREMIUM)));
        }

        for (int i = 0; i < count; i++) {
            gymService.bookSession(clients.get(i).id(), trainers.get(i).id(), "Основная");
            gymService.bookSession(clients.get(i).id(), trainers.get((i + 1) % count).id(), "Дополнительная");
        }

        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        stats.clear();
        List<TrainerDetails> loadedTrainers = gymService.getTrainers(null);
        assertEquals(count, loadedTrainers.size());
        assertTrue(loadedTrainers.stream().allMatch(t -> t.bookings().size() == 2));
        assertEquals(1, stats.getPrepareStatementCount(),
                "Загрузка списка тренеров со связями должна выполнять 1 SQL-запрос");

        stats.clear();
        List<TrainerDetails> filteredTrainers = gymService.getTrainers("crossfit");
        assertEquals(count, filteredTrainers.size());
        assertEquals(1, stats.getPrepareStatementCount(),
                "Фильтрация списка тренеров со связями должна выполнять 1 SQL-запрос");

        stats.clear();
        List<ClientDetails> loadedClients = gymService.getClients(null);
        assertEquals(count, loadedClients.size());
        assertTrue(loadedClients.stream().allMatch(c -> c.bookings().size() == 2));
        assertEquals(1, stats.getPrepareStatementCount(),
                "Загрузка списка клиентов со связями должна выполнять 1 SQL-запрос");

        stats.clear();
        List<ClientDetails> filteredClients = gymService.getClients("premium");
        assertEquals(count, filteredClients.size());
        assertEquals(1, stats.getPrepareStatementCount(),
                "Фильтрация списка клиентов со связями должна выполнять 1 SQL-запрос");
    }

    private void inNewTransaction(Runnable action) {
        TransactionTemplate independent = new TransactionTemplate(transactionTemplate.getTransactionManager());
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        independent.executeWithoutResult(status -> action.run());
    }

    private void assertClientLocked(String id) {
        assertTrue(jdbcTemplate.queryForList(
                "select id from clients where id = ? for update skip locked", String.class, id).isEmpty());
    }

    private void assertTrainerLocked(String id) {
        assertTrue(jdbcTemplate.queryForList(
                "select id from trainers where id = ? for update skip locked", String.class, id).isEmpty());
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
