package app.authorization;

import app.domain.Actor;

@FunctionalInterface
public interface CurrentActor {
    Actor current();
}
