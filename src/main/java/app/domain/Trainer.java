package app.domain;

public record Trainer(
        String id,
        String name,
        String specialty,
        int maxCapacity,
        boolean active,
        long version) {

    public Trainer(String id, String name, String specialty, int maxCapacity) {
        this(id, name, specialty, maxCapacity, true, 0L);
    }

    public Trainer(String id, String name, String specialty, int maxCapacity, boolean active) {
        this(id, name, specialty, maxCapacity, active, 0L);
    }
}