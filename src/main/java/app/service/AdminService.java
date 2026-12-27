package app.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.api.AuditEvent;
import app.api.UserResponse;
import app.authorization.CurrentActor;
import app.authorization.UserAccessPolicy;
import app.domain.Actor;
import app.domain.ClientDetails;
import app.domain.Role;
import app.exception.BusinessRuleException;
import app.persistence.ClientJpaRepository;
import app.repository.AccountRepository;
import app.repository.ClubQueries;
import app.repository.JpaGymRepository;

@Service
@Transactional(readOnly = true)
public class AdminService {
    private final AccountRepository users;
    private final CurrentActor actors;
    private final ClubQueries club;
    private final ClientJpaRepository clients;
    private final AuditService audit;
    private final TrainerOperations trainers;

    AdminService(AccountRepository users, CurrentActor actors, ClubQueries club,
            ClientJpaRepository clients, AuditService audit, TrainerOperations trainers) {
        this.users = users;
        this.actors = actors;
        this.club = club;
        this.clients = clients;
        this.audit = audit;
        this.trainers = trainers;
    }

    private Actor admin() {
        Actor actor = actors.current();
        UserAccessPolicy.requireAdmin(actor);
        return actor;
    }

    public List<UserResponse> users() {
        admin();
        return users.list();
    }

    public UserResponse user(UUID id) {
        admin();
        return users.get(id);
    }

    public List<ClientDetails> unassigned() {
        admin();
        return clients.findUnassigned().stream().map(JpaGymRepository::toClientDetails).toList();
    }

    public List<AuditEvent> audit() {
        admin();
        return audit.recent();
    }

    @Transactional
    public UserResponse status(UUID id, boolean enabled) {
        users.lockAdminChanges();
        Actor actor = admin();
        UserResponse user = users.lock(id);
        if (enabled != user.enabled()) {
            UserAccessPolicy.checkStatusChange(user, enabled, users.activeAdmins());
            users.invalidate(user, enabled);
            audit.record(actor, enabled ? "USER_ENABLED" : "USER_DISABLED", "user", id.toString(), "");
        }
        return users.get(id);
    }

    private UserResponse activeUser(UUID id) {
        UserResponse user = users.lock(id);
        if (!user.enabled()) {
            throw new BusinessRuleException("Учётная запись отключена");
        }
        return user;
    }

    @Transactional
    public void assignOwner(String clientId, UUID userId) {
        users.lockAdminChanges();
        Actor actor = admin();
        activeUser(userId);
        UUID previous = club.client(clientId, true).owner();
        if (!userId.equals(previous)) {
            club.assign(clientId, userId, true);
            audit.record(actor, "CLIENT_OWNER_CHANGED", "client", clientId, previous + " -> " + userId);
        }
    }

    @Transactional
    public void appoint(String trainerId, UUID userId) {
        users.lockAdminChanges();
        Actor actor = admin();
        UserResponse user = activeUser(userId);
        UUID current = club.trainerUser(trainerId);
        if (userId.equals(current)) {
            return;
        }
        if (current != null || user.roles().contains(Role.TRAINER) || !club.bind(trainerId, userId, null)) {
            throw new BusinessRuleException("Сначала отмените действующую привязку тренера");
        }
        users.grant(userId, Role.TRAINER);
        users.invalidate(user, true);
        audit.record(actor, "TRAINER_ASSIGNED", "trainer", trainerId, userId.toString());
    }

    @Transactional
    public void detach(String trainerId) {
        users.lockAdminChanges();
        Actor actor = admin();
        UUID account = club.trainerUser(trainerId);
        if (account != null) {
            UserResponse user = users.lock(account);
            if (!club.bind(trainerId, null, account)) {
                throw new BusinessRuleException("Привязка тренера изменилась");
            }
            removeRole(actor, trainerId, user);
        }
    }

    @Transactional
    public void deleteTrainer(String id) {
        users.lockAdminChanges();
        Actor actor = admin();
        UUID account = club.trainerUser(id);
        UserResponse user = account == null ? null : users.lock(account);
        trainers.deleteTrainer(id);
        if (user != null) {
            removeRole(actor, id, user);
        }
        audit.record(actor, "TRAINER_DELETED", "trainer", id, "");
    }

    private void removeRole(Actor actor, String trainerId, UserResponse user) {
        users.revokeTrainer(user.id());
        users.invalidate(user, user.enabled());
        audit.record(actor, "TRAINER_UNASSIGNED", "trainer", trainerId, user.id().toString());
    }
}
