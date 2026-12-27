package app.domain;

public record Client(String id, String name, ClientType type, long version) {
    public Client(String id, String name, ClientType type) {
        this(id, name, type, 0L);
    }
}