package app.api;

import app.domain.Trainer;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record TrainerRequest(
        @NotBlank(message = "Имя тренера не может быть пустым")
        @Size(max = 255, message = "Имя тренера не может превышать 255 символов")
        String name,

        @NotBlank(message = "Специализация тренера не может быть пустой")
        @Size(max = 255, message = "Специализация тренера не может превышать 255 символов")
        String specialty,

        @Positive(message = "Вместимость тренера должна быть больше 0")
        int maxCapacity,

        Boolean active,

        Long version) {

    public Trainer toDomain() {
        return new Trainer(null, name, specialty, maxCapacity, active == null || active);
    }
}