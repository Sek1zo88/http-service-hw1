package app.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import app.authorization.ClientAccessPolicy;
import app.authorization.CurrentActor;
import app.domain.Actor;
import app.domain.Client;
import app.domain.ClientDetails;
import app.domain.ClientType;
import app.persistence.ClientJpaRepository;
import app.repository.ClubQueries;
import app.repository.JpaGymRepository;

@Service
@Transactional
public class ClientService {
    private final ClientOperations clients;
    private final ClientJpaRepository queries;
    private final ClubQueries club;
    private final CurrentActor actors;
    private final AuditService audit;

    ClientService(ClientOperations clients, ClientJpaRepository queries, ClubQueries club,
            CurrentActor actors, AuditService audit) {
        this.clients = clients;
        this.queries = queries;
        this.club = club;
        this.actors = actors;
        this.audit = audit;
    }

    public ClientDetails createClient(Client request) {
        Actor actor = actors.current();
        ClientAccessPolicy.checkMembership(actor, ClientType.BASIC, request.type());
        ClientDetails created = clients.createClient(request);
        club.assign(created.id(), actor.id(), false);
        return created;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<ClientDetails> getClients(String type) {
        Actor actor = actors.current();
        if (actor.admin()) {
            return clients.getClients(type);
        }
        return queries.findOwned(actor.id(), ClientOperations.parseType(type)).stream()
                .map(JpaGymRepository::toClientDetails).toList();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ClientDetails getClient(String id) {
        Actor actor = actors.current();
        ClientAccessPolicy.requireOwner(actor, club.client(id, false).owner());
        return clients.getClient(id);
    }

    public ClientDetails updateClient(String id, Client request, Long version) {
        Actor actor = actors.current();
        var current = club.client(id, true);
        ClientAccessPolicy.requireOwner(actor, current.owner());
        ClientAccessPolicy.checkMembership(actor, current.type(), request.type());
        ClientDetails updated = clients.updateClient(id, request, version);
        if (current.type() != request.type()) {
            audit.record(actor, "MEMBERSHIP_CHANGED", "client", id, current.type() + " -> " + request.type());
        }
        return updated;
    }

    public void deleteClient(String id) {
        Actor actor = actors.current();
        ClientAccessPolicy.requireOwner(actor, club.client(id, true).owner());
        clients.deleteClient(id);
        if (actor.admin()) {
            audit.record(actor, "CLIENT_DELETED", "client", id, "");
        }
    }
}
