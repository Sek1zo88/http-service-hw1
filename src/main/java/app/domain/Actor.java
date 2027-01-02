package app.domain;

import java.io.Serializable;
import java.util.Set;
import java.util.UUID;

public record Actor(UUID id, String username, Set<Role> roles, long securityVersion)
        implements Serializable {
    public Actor {
        roles = Set.copyOf(roles);
    }

    public boolean admin() {
        return roles.contains(Role.ADMIN);
    }

    public boolean trainer() {
        return roles.contains(Role.TRAINER);
    }
}
