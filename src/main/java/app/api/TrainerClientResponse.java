package app.api;

import app.domain.ClientType;

public record TrainerClientResponse(String id, String name, ClientType type) {
}
