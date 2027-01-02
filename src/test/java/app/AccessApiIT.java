package app;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class AccessApiIT extends AbstractPostgresIT {
    private static final AtomicLong LOGIN_TIME = new AtomicLong();

    @MockitoBean(enforceOverride = true) Clock loginClock;
    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired org.springframework.transaction.support.TransactionTemplate transactions;
    @Autowired app.repository.ClubQueries club;

    private static final String PASSWORD = "local-test-password";
    private static final String CLIENT = "{\"name\":\"Private Name\",\"type\":\"BASIC\"}";
    private static final String TRAINER = "{\"name\":\"Ivan\",\"specialty\":\"Yoga\",\"maxCapacity\":3}";

    @BeforeEach
    void startLoginWindow() {
        when(loginClock.millis()).thenReturn(LOGIN_TIME.addAndGet(TimeUnit.MINUTES.toMillis(1)));
    }

    private class Session implements AutoCloseable {
        final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();
        String token;
        String username;
        String id;

        HttpResponse<String> request(String method, String path, String body) throws Exception {
            var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                    .timeout(java.time.Duration.ofSeconds(10))
                    .header("Content-Type", path.equals("/auth/login")
                            ? "application/x-www-form-urlencoded" : "application/json");
            if (token != null) {
                builder.header("X-CSRF-TOKEN", token);
            }
            return http.send(builder.method(method, HttpRequest.BodyPublishers.ofString(body)).build(),
                    HttpResponse.BodyHandlers.ofString());
        }

        JsonNode call(int status, String method, String path, String body) throws Exception {
            var response = request(method, path, body);
            assertEquals(status, response.statusCode(), method + " " + path + " " + response.body());
            return response.body().isEmpty() ? null : json.readTree(response.body());
        }

        void csrf() throws Exception {
            token = call(200, "GET", "/auth/csrf", "").get("token").asString();
        }

        void login(String name, String password) throws Exception {
            csrf();
            call(204, "POST", "/auth/login", "username=" + name + "&password=" + password);
            csrf();
            username = name;
            id = call(200, "GET", "/auth/me", "").get("id").asString();
        }

        void register() throws Exception {
            csrf();
            String name = "user-" + UUID.randomUUID();
            JsonNode created = call(201, "POST", "/auth/register", registration(name));
            assertFalse(created.toString().contains("password"));
            assertEquals("[\"USER\"]", created.get("roles").toString());
            login(name, PASSWORD);
            assertEquals(created.get("id").asString(), id);
        }

        String assignment() {
            return "{\"userId\":\"" + id + "\"}";
        }

        @Override
        public void close() {
            http.close();
        }
    }

    private static String registration(String name) {
        return "{\"username\":\"" + name + "\",\"password\":\"" + PASSWORD + "\"}";
    }

    @Test
    void anonymousAccessAndCsrfAreCheckedBeforeControllers() throws Exception {
        mvc.perform(get("/clients")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").exists());
        mvc.perform(post("/auth/register").contentType("application/json").content(registration("no-token")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error").exists());
        assertEquals(0, db.queryForObject("select count(*) from users where username='no-token'", Integer.class));
    }

    @Test
    void loginLimitExpiresAfterOneMinute(@Value("${gym.login.max-attempts}") int limit) throws Exception {
        try (Session user = new Session()) {
            user.csrf();
            String body = "username=" + ADMIN_NAME + "&password=incorrect";
            for (int i = 0; i < limit; i++) {
                user.call(401, "POST", "/auth/login", body);
            }
            user.call(429, "POST", "/auth/login", body);
            startLoginWindow();
            user.login(ADMIN_NAME, ADMIN_PASSWORD);
        }
    }

    @Test
    void loginLogoutDuplicateAndRegistrationFields() throws Exception {
        try (Session user = new Session()) {
            user.csrf();
            user.call(400, "POST", "/auth/register", registration("forbidden-role").replace("}", ",\"role\":\"ADMIN\"}"));
            user.call(401, "POST", "/auth/login", "username=" + ADMIN_NAME + "&password=incorrect");
            user.register();
            user.call(409, "POST", "/auth/register", registration(user.username.toUpperCase(java.util.Locale.ROOT)));
            assertTrue(db.queryForObject("select password_hash from users where username=?", String.class,
                    user.username).startsWith("{argon2id}"));
            user.call(204, "POST", "/auth/logout", "");
            user.call(401, "GET", "/auth/me", "");
        }
    }

    @Test
    void oldProfilesAreAdminOnlyUntilAssignmentAndDeletionUnlinksCoach() throws Exception {
        try (Session admin = new Session(); Session user = new Session()) {
            admin.login(ADMIN_NAME, ADMIN_PASSWORD);
            user.register();
            String client = UUID.randomUUID().toString();
            db.update("insert into clients(id, name, type) values (?, 'legacy', 'BASIC')", client);
            user.call(404, "GET", "/clients/" + client, "");
            user.call(403, "GET", "/admin/clients/unassigned", "");
            assertTrue(admin.call(200, "GET", "/admin/clients/unassigned", "").toString().contains(client));
            admin.call(204, "PUT", "/admin/clients/" + client + "/owner", user.assignment());
            assertFalse(admin.call(200, "GET", "/admin/clients/unassigned", "").toString().contains(client));
            String profile = admin.call(201, "POST", "/trainers", TRAINER).get("id").asString();
            admin.call(204, "PUT", "/admin/trainers/" + profile + "/user", user.assignment());
            user.login(user.username, PASSWORD);
            user.call(200, "GET", "/clients/" + client, "");
            user.call(200, "GET", "/trainers/me", "");
            admin.call(204, "DELETE", "/trainers/" + profile, "");
            user.call(401, "GET", "/auth/me", "");
            user.login(user.username, PASSWORD);
            user.call(403, "GET", "/trainers/me", "");
            user.call(200, "GET", "/clients/" + client, "");
        }
    }

    @Test
    void concurrentRegistrationHasOneWinner() throws Exception {
        String name = "user-" + UUID.randomUUID();
        try (Session a = new Session(); Session b = new Session();
                var pool = Executors.newFixedThreadPool(2)) {
            a.csrf();
            b.csrf();
            var one = pool.submit(() -> a.request("POST", "/auth/register", registration(name)).statusCode());
            var two = pool.submit(() -> b.request("POST", "/auth/register", registration(name.toUpperCase())).statusCode());
            assertEquals(List.of(201, 409), List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS))
                    .stream().sorted().toList());
        }
    }

    @Test
    void ownersAndTrainersSeeOnlyTheirDataAndLoseAccessOnReassignment() throws Exception {
        try (Session admin = new Session(); Session alice = new Session(); Session bob = new Session();
                Session coach = new Session(); Session other = new Session()) {
            admin.login(ADMIN_NAME, ADMIN_PASSWORD);
            alice.register();
            bob.register();
            coach.register();
            other.register();
            var xml = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/trainers"))
                    .header("Accept", "application/xml").GET().build();
            assertEquals(406, alice.http.send(xml, HttpResponse.BodyHandlers.ofString()).statusCode());
            alice.call(404, "GET", "/clientsx", "");
            alice.call(403, "POST", "/trainers", TRAINER);
            alice.call(403, "GET", "/admin/users", "");
            alice.call(403, "POST", "/clients", CLIENT.replace("BASIC", "PREMIUM"));
            String client = alice.call(201, "POST", "/clients", CLIENT).get("id").asString();
            String trainer = admin.call(201, "POST", "/trainers", TRAINER).get("id").asString();
            String target = admin.call(201, "POST", "/trainers", TRAINER).get("id").asString();
            String url = "/clients/" + client;
            String bookingId = alice.call(201, "POST", url + "/book?trainerId=" + trainer,
                    "{\"notes\":\"personal\"}").get("id").asString();
            String booking = "/bookings/" + bookingId;
            String binding = "/admin/trainers/" + trainer + "/user";
            String assignment = "/admin/clients/" + client + "/owner";
            var before = snapshot();
            bob.call(404, "GET", url, "");
            bob.call(404, "DELETE", url, "");
            bob.call(404, "PUT", url, CLIENT);
            bob.call(404, "GET", booking, "");
            bob.call(404, "DELETE", booking, "");
            bob.call(404, "PUT", booking, json.writeValueAsString(Map.of("trainerId", target)));
            bob.call(404, "POST", url + "/book?trainerId=" + target, "");
            alice.call(403, "PUT", url, CLIENT.replace("BASIC", "PREMIUM"));
            alice.call(403, "PUT", assignment, bob.assignment());
            alice.call(403, "POST", "/trainers/" + trainer + "/transfer-bookings?toTrainerId=" + target, "");
            assertEquals(before, snapshot());
            assertEquals(0, bob.call(200, "GET", "/clients", "").size());
            assertEquals(1, alice.call(200, "GET", "/clients?type=basic", "").size());
            var view = bob.call(200, "GET", "/trainers/" + trainer, "");
            assertEquals(1, view.get("activeBookings").asInt());
            assertEquals(2, view.get("availableSlots").asInt());
            assertEquals(0, view.get("bookings").size());
            assertFalse(bob.call(200, "GET", "/trainers?specialty=yoga", "").toString().contains(client));
            assertEquals(1, alice.call(200, "GET", "/trainers/" + trainer, "").get("bookings").size());

            admin.call(204, "PUT", binding, coach.assignment());
            coach.call(401, "GET", "/auth/me", "");
            coach.login(coach.username, PASSWORD);
            admin.call(204, "PUT", "/admin/trainers/" + target + "/user", other.assignment());
            other.login(other.username, PASSWORD);
            assertEquals(1, coach.call(200, "GET", "/trainers/me/clients", "").size());
            coach.call(200, "PATCH", "/trainers/me", "{\"specialty\":\"Pilates\"}");
            coach.call(404, "GET", url, "");
            coach.call(403, "PUT", booking, json.writeValueAsString(Map.of("trainerId", target)));
            other.call(404, "GET", booking, "");
            coach.call(201, "POST", booking + "/comments", "{\"body\":\"Coach note\"}");
            assertEquals(1, coach.call(200, "GET", booking + "/comments", "").size());
            alice.call(403, "GET", booking + "/comments", "");
            admin.call(204, "PUT", assignment, bob.assignment());
            alice.call(404, "GET", booking, "");
            bob.call(200, "PUT", booking, json.writeValueAsString(Map.of("trainerId", target)));
            assertEquals(0, other.call(200, "GET", booking + "/comments", "").size());
            coach.call(404, "DELETE", booking, "");
            other.call(204, "DELETE", booking, "");
            admin.call(204, "DELETE", binding, "");
            coach.call(401, "GET", "/trainers/me", "");
            coach.login(coach.username, PASSWORD);
            coach.call(403, "GET", "/trainers/me", "");
            assertTrue(admin.call(200, "GET", "/admin/audit", "").toString().contains("CLIENT_OWNER_CHANGED"));
        }
    }

    @Test
    void ownerIsRecheckedAfterWaitingForTransferLock() throws Exception {
        try (Session previous = new Session(); Session recipient = new Session();
                var worker = Executors.newSingleThreadExecutor()) {
            previous.register();
            recipient.register();
            String id = previous.call(201, "POST", "/clients", CLIENT).get("id").asString();
            String url = "/clients/" + id;
            var waiting = transactions.execute(status -> {
                club.client(id, true);
                club.assign(id, UUID.fromString(recipient.id), true);
                var request = worker.submit(() -> previous.request("PUT", url,
                        CLIENT.replace("Private Name", "Stale edit")).statusCode());
                awaitBlockedWriter();
                return request;
            });
            assertEquals(404, waiting.get(5, TimeUnit.SECONDS));
            assertEquals("Private Name", recipient.call(200, "GET", url, "").get("name").asString());
        }
    }

    @Test
    void changedPermissionsAreRecheckedInsideWriteTransaction() throws Exception {
        try (Session member = new Session(); var worker = Executors.newSingleThreadExecutor()) {
            member.register();
            UUID user = UUID.fromString(member.id);
            var waiting = transactions.execute(status -> {
                db.update("update users set security_version = security_version + 1 where id = ?", user);
                var request = worker.submit(() -> member.request("POST", "/clients", CLIENT).statusCode());
                awaitBlockedWriter();
                return request;
            });
            assertEquals(401, waiting.get(5, TimeUnit.SECONDS));
            assertEquals(0, db.queryForObject("select count(*) from clients where owner_id = ?", Integer.class, user));
        }
    }

    private void awaitBlockedWriter() {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (System.nanoTime() < deadline) {
            if (Boolean.TRUE.equals(db.queryForObject("""
                    select exists (select 1 from pg_stat_activity
                        where pg_backend_pid() = any(pg_blocking_pids(pid)))
                    """, Boolean.class))) {
                return;
            }
            java.util.concurrent.locks.LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
        fail("Expected the API transaction to wait for a row lock");
    }

    private List<Map<String, Object>> snapshot() {
        return db.queryForList("""
                select to_jsonb(c)::text as client, to_jsonb(b)::text as booking,
                  to_jsonb(t)::text as trainer, (select count(*) from audit_log) as events
                from clients c join bookings b on c.id=b.client_id join trainers t on t.id=b.trainer_id
                order by b.id
                """);
    }

    @Test
    void disablingAccountRevokesAllSessionsAndLastAdminIsProtected() throws Exception {
        try (Session admin = new Session(); Session a = new Session(); Session b = new Session()) {
            admin.login(ADMIN_NAME, ADMIN_PASSWORD);
            a.register();
            b.login(a.username, PASSWORD);
            String path = "/admin/users/" + a.id + "/status";
            admin.call(409, "PATCH", "/admin/users/" + admin.id + "/status", "{\"enabled\":false}");
            admin.call(200, "PATCH", path, "{\"enabled\":false}");
            a.call(401, "GET", "/clients", "");
            b.call(401, "GET", "/clients", "");
            admin.call(200, "PATCH", path, "{\"enabled\":true}");
            a.call(401, "GET", "/clients", "");
            a.login(a.username, PASSWORD);
        }
    }
}
