package app.api;

import java.util.Set;
import java.util.UUID;

import app.domain.Role;

public record UserResponse(UUID id, String username, Set<Role> roles, boolean enabled, long version) {
}
