package app.domain;

import java.util.List;

public record ClientDetails(
        String id,
        String name,
        ClientType type,
        int activeBookings,
        long version,
        List<ClientBooking> bookings) {

    public static ClientDetails from(Client client, List<ClientBooking> bookings) {
        List<ClientBooking> copy = List.copyOf(bookings);
        return new ClientDetails(
                client.id(),
                client.name(),
                client.type(),
                copy.size(),
                client.version(),
                copy);
    }
}