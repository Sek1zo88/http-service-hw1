package app.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Size(max = 64) String username,
        @NotBlank @Size(min = 12, max = 128) String password) {
    @Override
    public String toString() {
        return "RegisterRequest[credentials redacted]";
    }
}
