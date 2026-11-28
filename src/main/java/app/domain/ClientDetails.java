package app.domain;

public record ClientDetails(
        String id,
        String name,
        ClientType type,
        int activeBookings) {

    public static ClientDetails from(Client client, int activeBookings) {
        return new ClientDetails(client.id(), client.name(), client.type(), activeBookings);
    }
}