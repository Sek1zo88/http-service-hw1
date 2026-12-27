package app.repository;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import app.api.CommentResponse;
import app.api.TrainerClientResponse;
import app.domain.ClientType;
import app.domain.TrainerBooking;
import app.domain.TrainerDetails;
import app.exception.NotFoundException;

@Repository
public class ClubQueries {
    public record ClientAccess(UUID owner, ClientType type) {
    }

    public record BookingAccess(UUID owner, String trainerId, UUID trainerUser) {
    }

    private final JdbcTemplate db;

    public ClubQueries(JdbcTemplate db) {
        this.db = db;
    }

    public ClientAccess client(String id, boolean lock) {
        return db.query("select owner_id, type from clients where id = ?" + (lock ? " for update" : ""),
                (rs, row) -> new ClientAccess(rs.getObject(1, UUID.class), ClientType.valueOf(rs.getString(2))),
                id).stream().findFirst().orElseThrow(() -> new NotFoundException("Клиент не найден"));
    }

    public void assign(String id, UUID owner, boolean transfer) {
        db.update("""
                update clients set owner_id = ?, ownership_status = 'ASSIGNED', version = version + ?
                where id = ?
                """, owner, transfer ? 1 : 0, id);
    }

    public BookingAccess booking(String id, boolean write) {
        // Lock the client first. A concurrent owner transfer cannot commit before this write.
        return db.query("""
                select c.owner_id, b.trainer_id, t.user_id from bookings b
                join clients c on c.id = b.client_id join trainers t on t.id = b.trainer_id
                where b.id = ?
                """ + (write ? " for update of c" : ""),
                (rs, row) -> new BookingAccess(rs.getObject(1, UUID.class),
                        rs.getString(2), rs.getObject(3, UUID.class)), id)
                .stream().findFirst().orElseThrow(() -> new NotFoundException("Запись не найдена"));
    }

    public String trainerId(UUID actorId) {
        return db.queryForList("select id from trainers where user_id = ?", String.class, actorId)
                .stream().findFirst().orElse(null);
    }

    public UUID trainerUser(String id) {
        List<UUID> users = db.queryForList("select user_id from trainers where id = ?", UUID.class, id);
        if (users.isEmpty()) {
            throw new NotFoundException("Тренер не найден");
        }
        return users.getFirst();
    }

    public boolean bind(String trainer, UUID userId, UUID expected) {
        return db.update("""
                update trainers set user_id = ?, version = version + 1
                where id = ? and user_id is not distinct from ?
                """, userId, trainer, expected) == 1;
    }

    public List<TrainerClientResponse> clientsOf(String trainer) {
        return db.query("""
                select c.id, c.name, c.type from clients c join bookings b on b.client_id = c.id
                where b.trainer_id = ? order by c.name, c.id
                """, (rs, row) -> new TrainerClientResponse(rs.getString(1), rs.getString(2),
                        ClientType.valueOf(rs.getString(3))), trainer);
    }

    public List<TrainerDetails> catalog(UUID viewer, String id, String specialty) {
        // Aggregate over all bookings, but fetch personal information only for visible rows.
        String filter = id != null ? " where t.id = ?"
                : specialty != null ? " where lower(t.specialty) = lower(?)" : "";
        Object[] args = filter.isEmpty() ? new Object[0] : new Object[] {id != null ? id : specialty};
        Map<String, List<TrainerBooking>> visible = new HashMap<>();
        List<Object> params = new ArrayList<>(List.of(viewer, viewer));
        params.addAll(List.of(args));
        db.query("""
                select t.id, b.id, c.id, c.name, c.type, b.notes, b.created_at
                from trainers t join bookings b on b.trainer_id = t.id
                join clients c on c.id = b.client_id and (c.owner_id = ? or t.user_id = ?)
                """ + filter + " order by b.created_at, b.id", rs -> {
            visible.computeIfAbsent(rs.getString(1), key -> new ArrayList<>()).add(
                    new TrainerBooking(rs.getString(2), rs.getString(3), rs.getString(4),
                            ClientType.valueOf(rs.getString(5)), rs.getString(6), rs.getTimestamp(7).toInstant()));
        }, params.toArray());
        return db.query("""
                select t.id, t.name, t.specialty, count(b.id), t.max_capacity, t.active, t.version
                from trainers t left join bookings b on b.trainer_id = t.id
                """ + filter + " group by t.id order by t.name, t.id",
                (rs, row) -> new TrainerDetails(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getInt(4), rs.getInt(5), rs.getBoolean(6), rs.getLong(7),
                        List.copyOf(visible.getOrDefault(rs.getString(1), List.of()))), args);
    }

    public CommentResponse addComment(String bookingId, UUID actor, String body) {
        return db.queryForObject("""
                insert into trainer_comments(id, booking_id, author_id, body)
                values (?, ?, ?, ?) returning id, author_id, body, created_at
                """, ClubQueries::comment, UUID.randomUUID(), bookingId, actor, body);
    }

    public List<CommentResponse> comments(String id, UUID actor, boolean admin) {
        return db.query("""
                select id, author_id, body, created_at from trainer_comments
                where booking_id = ? and (author_id = ? or ?) order by created_at, id
                """, ClubQueries::comment, id, actor, admin);
    }

    private static CommentResponse comment(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new CommentResponse(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getObject(4, OffsetDateTime.class).toInstant());
    }
}
