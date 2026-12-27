package app.authorization;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.access.AccessDeniedException;

import app.api.UserResponse;
import app.authorization.BookingAccessPolicy.Action;
import app.domain.Actor;
import app.domain.ClientType;
import app.domain.Role;
import app.exception.BusinessRuleException;
import app.exception.NotFoundException;

import static org.junit.jupiter.api.Assertions.*;

class AccessPolicyTest {
    private final Actor member = actor(Role.USER);
    private final Actor trainer = actor(Role.USER, Role.TRAINER);
    private final Actor admin = actor(Role.USER, Role.ADMIN);

    private Actor actor(Role... roles) {
        return new Actor(UUID.randomUUID(), "test", Set.of(roles), 0);
    }

    @ParameterizedTest
    @EnumSource(Action.class)
    void unassignedAndUnrelatedResourcesAreHidden(Action action) {
        assertThrows(NotFoundException.class, () -> BookingAccessPolicy.check(member, null, null, action));
        assertThrows(NotFoundException.class,
                () -> BookingAccessPolicy.check(trainer, member.id(), admin.id(), action));
        assertDoesNotThrow(() -> BookingAccessPolicy.check(admin, null, null, action));
    }

    @Test
    void trainerStillHasPersonalBookingsButCannotChangeClientsNotes() {
        BookingAccessPolicy.check(trainer, trainer.id(), null, Action.UPDATE);
        BookingAccessPolicy.check(trainer, member.id(), trainer.id(), Action.CANCEL);
        BookingAccessPolicy.check(trainer, member.id(), trainer.id(), Action.COMMENT);
        assertThrows(AccessDeniedException.class,
                () -> BookingAccessPolicy.check(trainer, member.id(), trainer.id(), Action.UPDATE));
        assertThrows(AccessDeniedException.class,
                () -> BookingAccessPolicy.check(member, member.id(), trainer.id(), Action.COMMENT));
    }

    @Test
    void clientOwnershipAndSubscriptionAreIndependent() {
        ClientAccessPolicy.requireOwner(member, member.id());
        ClientAccessPolicy.requireOwner(admin, null);
        assertThrows(NotFoundException.class, () -> ClientAccessPolicy.requireOwner(member, null));
        assertThrows(NotFoundException.class, () -> ClientAccessPolicy.requireOwner(trainer, member.id()));
        assertThrows(AccessDeniedException.class,
                () -> ClientAccessPolicy.checkMembership(member, ClientType.BASIC, ClientType.PREMIUM));
        ClientAccessPolicy.checkMembership(member, ClientType.PREMIUM, ClientType.PREMIUM);
        ClientAccessPolicy.checkMembership(admin, ClientType.BASIC, ClientType.PREMIUM);
    }

    @Test
    void requiresActiveTrainerAssignmentAndProtectsLastAdmin() {
        assertThrows(AccessDeniedException.class, () -> TrainerAccessPolicy.requireProfile(member, "id"));
        assertThrows(NotFoundException.class, () -> TrainerAccessPolicy.requireProfile(trainer, null));
        assertThrows(AccessDeniedException.class, () -> UserAccessPolicy.requireAdmin(trainer));
        var target = new UserResponse(admin.id(), admin.username(), admin.roles(), true, 0);
        assertThrows(BusinessRuleException.class, () -> UserAccessPolicy.checkStatusChange(target, false, 1));
        UserAccessPolicy.checkStatusChange(target, false, 2);
    }
}
