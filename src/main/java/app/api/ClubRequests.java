package app.api;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class ClubRequests {
    private ClubRequests() {
    }

    public record Assignment(@NotNull UUID userId) {
    }

    public record Status(@NotNull Boolean enabled) {
    }

    public record Specialty(@NotBlank @Size(max = 255) String specialty, Long version) {
    }

    public record Comment(@NotBlank @Size(max = 500) String body) {
    }
}
