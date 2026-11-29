package app.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BookingUpdateRequest(
        @NotBlank(message = "Идентификатор тренера обязателен")
        String trainerId,

        @Size(max = 500, message = "Заметка к тренировке не может превышать 500 символов")
        String notes,

        Long version) {
}