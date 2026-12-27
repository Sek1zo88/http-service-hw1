package app.api;

import java.util.List;

import app.domain.ClientDetails;
import app.domain.ClientType;

public record ClientResponse(
        String id,
        String name,
        ClientType type,
        int activeBookings,
        long version,
        List<ClientBookingResponse> bookings) {

    public static ClientResponse from(ClientDetails client) {
        return new ClientResponse(
                client.id(),
                client.name(),
                client.type(),
                client.activeBookings(),
                client.version(),
                client.bookings().stream()
                        .map(ClientBookingResponse::from)
                        .toList());
    }
}