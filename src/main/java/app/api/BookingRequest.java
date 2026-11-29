package app.api;

import jakarta.validation.constraints.Size;

public record BookingRequest(
        @Size(max = 500, message = "Заметка к тренировке не может превышать 500 символов")
        String notes) {
}