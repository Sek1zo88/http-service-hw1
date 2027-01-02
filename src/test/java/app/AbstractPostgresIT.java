package app;

import app.service.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

@ActiveProfiles("test")
public abstract class AbstractPostgresIT {
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18");
    protected static final String ADMIN_NAME = "test-admin";
    protected static final String ADMIN_PASSWORD = "test-only-admin-password";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        POSTGRES.start();
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
        properties.add("gym.admin.username", () -> ADMIN_NAME);
        properties.add("gym.admin.password", () -> ADMIN_PASSWORD);
    }

    @BeforeEach
    protected void resetDatabase(@Autowired JdbcTemplate db, @Autowired RegistrationService registrations) {
        db.execute("""
                TRUNCATE TABLE spring_session_attributes, spring_session, trainer_comments, audit_log,
                               bookings, clients, trainers, user_roles, users RESTART IDENTITY
                """);
        registrations.bootstrap(ADMIN_NAME, ADMIN_PASSWORD);
    }
}
