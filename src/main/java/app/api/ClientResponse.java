package app.api;

import app.domain.ClientDetails;
import app.domain.ClientType;

public record ClientResponse(
        String id,
        String name,
        ClientType type,
        int activeBookings) {

    public static ClientResponse from(ClientDetails client) {
        return new ClientResponse(
                client.id(),
                client.name(),
                client.type(),
                client.activeBookings());
    }
}