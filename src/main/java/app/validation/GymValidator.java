package app.validation;

import app.domain.Client;
import app.domain.Trainer;

public final class GymValidator {
    public static final int MAX_TEXT_LENGTH = 255;
    public static final int MAX_NOTES_LENGTH = 500;

    private GymValidator() {
    }

    public static void validateClient(Client client) {
        if (client == null) {
            throw new IllegalArgumentException("Тело запроса не может быть пустым");
        }
        if (client.name() == null || client.name().trim().isEmpty()) {
            throw new IllegalArgumentException("Имя клиента не может быть пустым");
        }
        if (client.name().trim().length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException(
                    "Имя клиента не может превышать " + MAX_TEXT_LENGTH + " символов");
        }
        if (client.type() == null) {
            throw new IllegalArgumentException("Тип абонемента должен быть BASIC или PREMIUM");
        }
    }

    public static void validateTrainer(Trainer trainer) {
        if (trainer == null) {
            throw new IllegalArgumentException("Тело запроса не может быть пустым");
        }
        if (trainer.name() == null || trainer.name().trim().isEmpty()) {
            throw new IllegalArgumentException("Имя тренера не может быть пустым");
        }
        if (trainer.name().trim().length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException(
                    "Имя тренера не может превышать " + MAX_TEXT_LENGTH + " символов");
        }
        if (trainer.specialty() == null || trainer.specialty().trim().isEmpty()) {
            throw new IllegalArgumentException("Специализация тренера не может быть пустой");
        }
        if (trainer.specialty().trim().length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException(
                    "Специализация тренера не может превышать " + MAX_TEXT_LENGTH + " символов");
        }
        if (trainer.maxCapacity() <= 0) {
            throw new IllegalArgumentException("Вместимость тренера должна быть больше 0");
        }
    }

    public static String normalizeAndValidateNotes(String notes) {
        if (notes == null) {
            return "";
        }
        String trimmed = notes.trim();
        if (trimmed.length() > MAX_NOTES_LENGTH) {
            throw new IllegalArgumentException(
                    "Заметка к тренировке не может превышать " + MAX_NOTES_LENGTH + " символов");
        }
        return trimmed;
    }
}