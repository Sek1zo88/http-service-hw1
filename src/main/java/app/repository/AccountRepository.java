package app.repository;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.api.UserResponse;
import app.domain.Actor;
import app.domain.Role;
import app.exception.BusinessRuleException;
import app.exception.NotFoundException;

@Repository
public class AccountRepository {
    private static final String ACCOUNTS = """
            select u.id, u.username, u.enabled, u.version, u.security_version,
                   array(select role from user_roles where user_id = u.id order by role) as roles
            from users u
            """;
    private final JdbcTemplate db;

    public AccountRepository(JdbcTemplate db) {
        this.db = db;
    }

    public static final class Login {
        public final Actor actor;
        public final String hash;
        public final boolean enabled;

        Login(Actor actor, String hash, boolean enabled) {
            this.actor = actor;
            this.hash = hash;
            this.enabled = enabled;
        }
    }

    public Optional<Login> login(String username) {
        return db.query("""
                select u.id, u.username, u.enabled, u.security_version, u.password_hash,
                       array(select role from user_roles where user_id = u.id) as roles
                from users u where lower(u.username) = ?
                """, (rs, row) -> new Login(
                        new Actor(rs.getObject("id", UUID.class), rs.getString("username"),
                                roles((String[]) rs.getArray("roles").getArray()), rs.getLong("security_version")),
                        rs.getString("password_hash"), rs.getBoolean("enabled")), username)
                .stream().findFirst();
    }

    private static Set<Role> roles(String[] values) {
        return Arrays.stream(values).map(Role::valueOf).collect(Collectors.toUnmodifiableSet());
    }

    public boolean valid(Actor actor, boolean lock) {
        // Shared until transaction completion. Disabling an account or revoking roles needs an exclusive lock.
        String sql = "select id from users where id = ? and enabled and security_version = ?"
                + (lock ? " for share" : "");
        return !db.queryForList(sql, UUID.class, actor.id(), actor.securityVersion()).isEmpty();
    }

    public UUID insert(String username, String hash) {
        UUID id = UUID.randomUUID();
        if (db.update("insert into users(id, username, password_hash) values (?, ?, ?) on conflict do nothing",
                id, username, hash) == 0) {
            throw new BusinessRuleException("Логин уже занят");
        }
        grant(id, Role.USER);
        return id;
    }

    public void grant(UUID id, Role role) {
        db.update("insert into user_roles(user_id, role) values (?, ?)", id, role.name());
    }

    public void revokeTrainer(UUID id) {
        db.update("delete from user_roles where user_id = ? and role = 'TRAINER'", id);
    }

    public UserResponse get(UUID id) {
        return query(" where u.id = ?", id).stream().findFirst()
                .orElseThrow(() -> new NotFoundException("Пользователь не найден"));
    }

    public List<UserResponse> list() {
        return query(" order by u.username");
    }

    private List<UserResponse> query(String clause, Object... args) {
        return db.query(ACCOUNTS + clause, (rs, row) -> new UserResponse(
                rs.getObject("id", UUID.class), rs.getString("username"),
                roles((String[]) rs.getArray("roles").getArray()),
                rs.getBoolean("enabled"), rs.getLong("version")), args);
    }

    public void lockAdminChanges() {
        // Serialize rare changes to roles/status, including bootstrap and the last-admin check.
        db.queryForList("select pg_advisory_xact_lock(4210, 4)");
    }

    public int activeAdmins() {
        return db.queryForObject("""
                select count(*) from users u join user_roles r on u.id = r.user_id
                where u.enabled and r.role = 'ADMIN'
                """, Integer.class);
    }

    public UserResponse lock(UUID id) {
        if (db.queryForList("select id from users where id = ? for update", UUID.class, id).isEmpty()) {
            throw new NotFoundException("Пользователь не найден");
        }
        return get(id);
    }

    public void invalidate(UserResponse user, boolean enabled) {
        db.update("""
                update users set enabled = ?, security_version = security_version + 1,
                    version = version + 1, updated_at = current_timestamp where id = ?
                """, enabled, user.id());
        db.update("delete from spring_session where principal_name = ?", user.username());
    }
}
