package app.persistence.entity;

import java.util.ArrayList;
import java.util.List;

import app.domain.ClientType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "clients")
public class ClientEntity {
    @Id
    @Column(length = 36)
    private String id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ClientType type;

    @Column(name = "owner_id", insertable = false, updatable = false)
    private java.util.UUID ownerId;

    @Version
    @Column(nullable = false)
    private long version;

    @OneToMany(mappedBy = "client", fetch = FetchType.LAZY)
    private List<BookingEntity> bookings = new ArrayList<>();

    protected ClientEntity() {
    }

    public ClientEntity(String id, String name, ClientType type) {
        this.id = id;
        this.name = name;
        this.type = type;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public ClientType getType() {
        return type;
    }

    public void setType(ClientType type) {
        this.type = type;
    }

    public long getVersion() {
        return version;
    }

    public List<BookingEntity> getBookings() {
        return bookings;
    }
}
