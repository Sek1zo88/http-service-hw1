package app;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;

class MigrationTest {
    @Test
    void upgradingPopulatedV3PreservesLinksAndVersionsAndAllowsAssignment() {
        try (var postgres = new PostgreSQLContainer("postgres:18")) {
            postgres.start();
            var source = new DriverManagerDataSource(
                    postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
            var db = new JdbcTemplate(source);
            Flyway.configure().dataSource(source).target("3").load().migrate();
            db.update("insert into clients(id, name, type, version) values ('c','Alice','PREMIUM',3)");
            db.update("""
                    insert into trainers(id, name, specialty, max_capacity, version)
                    values ('t','Ivan','Yoga',5,4)
                    """);
            db.update("""
                    insert into bookings(id, client_id, trainer_id, notes, version)
                    values ('b','c','t','legacy note',7)
                    """);
            var before = db.queryForMap("select * from bookings where id='b'");
            Flyway upgraded = Flyway.configure().dataSource(source).load();
            upgraded.migrate();
            upgraded.validate();
            assertEquals(0, upgraded.migrate().migrationsExecuted);
            assertEquals(before, db.queryForMap("select * from bookings where id='b'"));
            assertEquals("UNASSIGNED", db.queryForObject(
                    "select ownership_status from clients where id='c' and owner_id is null and version=3",
                    String.class));
            assertEquals(4L, db.queryForObject(
                    "select version from trainers where id='t' and user_id is null", Long.class));
            var accounts = new app.repository.AccountRepository(db);
            var owner = accounts.insert("new-owner", "test-only");
            new app.repository.ClubQueries(db).assign("c", owner, true);
            assertEquals(owner, new app.repository.ClubQueries(db).booking("b", false).owner());
            assertEquals(before, db.queryForMap("select * from bookings where id='b'"));
        }
    }
}
