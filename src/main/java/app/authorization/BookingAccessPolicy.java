package app.authorization;

import java.util.UUID;

import org.springframework.security.access.AccessDeniedException;

import app.domain.Actor;
import app.exception.NotFoundException;

public final class BookingAccessPolicy {
    public enum Action { VIEW, UPDATE, CANCEL, COMMENT }

    private BookingAccessPolicy() {
    }

    public static void check(Actor actor, UUID owner, UUID trainerAccount, Action action) {
        if (actor.admin()) {
            return;
        }
        boolean own = actor.id().equals(owner);
        boolean assigned = actor.trainer() && actor.id().equals(trainerAccount);
        if (!own && !assigned) {
            throw new NotFoundException("Запись не найдена");
        }
        if ((action == Action.UPDATE && !own) || (action == Action.COMMENT && !assigned)) {
            throw new AccessDeniedException("Операция с записью запрещена");
        }
    }
}
