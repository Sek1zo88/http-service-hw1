package app.authorization;

import app.domain.Actor;
import app.domain.Role;
import app.api.UserResponse;
import app.exception.BusinessRuleException;
import org.springframework.security.access.AccessDeniedException;

public final class UserAccessPolicy {
    private UserAccessPolicy() {
    }

    public static void requireAdmin(Actor actor) {
        if (!actor.admin()) {
            throw new AccessDeniedException("Требуется роль администратора");
        }
    }

    public static void checkStatusChange(UserResponse target, boolean enabled, int activeAdmins) {
        if (!enabled && target.enabled() && target.roles().contains(Role.ADMIN) && activeAdmins <= 1) {
            throw new BusinessRuleException("Нельзя отключить последнего администратора");
        }
    }
}
