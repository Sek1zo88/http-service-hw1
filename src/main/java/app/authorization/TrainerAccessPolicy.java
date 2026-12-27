package app.authorization;

import app.domain.Actor;
import app.exception.NotFoundException;
import org.springframework.security.access.AccessDeniedException;

public final class TrainerAccessPolicy {
    private TrainerAccessPolicy() {
    }

    public static String requireProfile(Actor actor, String trainerId) {
        if (!actor.trainer()) {
            throw new AccessDeniedException("Требуется роль тренера");
        }
        if (trainerId == null) {
            throw new NotFoundException("Профиль тренера не найден");
        }
        return trainerId;
    }
}
