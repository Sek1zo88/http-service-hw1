package app.authorization;

import java.util.UUID;

import org.springframework.security.access.AccessDeniedException;

import app.domain.Actor;
import app.domain.ClientType;
import app.exception.NotFoundException;

public final class ClientAccessPolicy {
    private ClientAccessPolicy() {
    }

    public static void requireOwner(Actor actor, UUID owner) {
        if (!actor.admin() && !actor.id().equals(owner)) {
            throw new NotFoundException("Клиент не найден");
        }
    }

    public static void checkMembership(Actor actor, ClientType current, ClientType requested) {
        if (!actor.admin() && requested != current) {
            throw new AccessDeniedException("Изменять абонемент может только администратор");
        }
    }
}
