package app.api;

import app.domain.Client;
import app.domain.ClientType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ClientRequest(
        @NotBlank(message = "Имя клиента не может быть пустым")
        @Size(max = 255, message = "Имя клиента не может превышать 255 символов")
        String name,

        @NotNull(message = "Тип абонемента должен быть BASIC или PREMIUM")
        ClientType type,

        Long version) {

    public Client toDomain() {
        return new Client(null, name, type);
    }
}