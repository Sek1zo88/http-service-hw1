package app.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import app.api.TrainerClientResponse;
import app.authorization.CurrentActor;
import app.authorization.TrainerAccessPolicy;
import app.authorization.UserAccessPolicy;
import app.domain.Actor;
import app.domain.Trainer;
import app.domain.TrainerDetails;
import app.exception.NotFoundException;
import app.repository.ClubQueries;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class TrainerService {
    private final TrainerOperations trainers;
    private final ClubQueries club;
    private final CurrentActor actors;
    private final AuditService audit;

    TrainerService(TrainerOperations trainers, ClubQueries club, CurrentActor actors, AuditService audit) {
        this.trainers = trainers;
        this.club = club;
        this.actors = actors;
        this.audit = audit;
    }

    public List<TrainerDetails> getTrainers(String specialty) {
        Actor actor = actors.current();
        return actor.admin() ? trainers.getTrainers(specialty)
                : club.catalog(actor.id(), null, ResourceLocks.normalizeOptional(specialty));
    }

    public TrainerDetails getTrainer(String id) {
        Actor actor = actors.current();
        return actor.admin() ? trainers.getTrainer(id)
                : club.catalog(actor.id(), id, null).stream().findFirst()
                        .orElseThrow(() -> new NotFoundException("Тренер не найден"));
    }

    private String myId(Actor actor) {
        return TrainerAccessPolicy.requireProfile(actor, club.trainerId(actor.id()));
    }

    public TrainerDetails me() {
        return trainers.getTrainer(myId(actors.current()));
    }

    public List<TrainerClientResponse> myClients() {
        return club.clientsOf(myId(actors.current()));
    }

    @Transactional
    public TrainerDetails specialty(String specialty, Long version) {
        String id = myId(actors.current());
        Trainer existing = trainers.findTrainerForUpdate(id);
        return trainers.updateTrainer(id, new Trainer(id, existing.name(), specialty,
                existing.maxCapacity(), existing.active()), null, version);
    }

    @Transactional
    public TrainerDetails createTrainer(Trainer request) {
        Actor actor = actors.current();
        UserAccessPolicy.requireAdmin(actor);
        TrainerDetails created = trainers.createTrainer(request);
        audit.record(actor, "TRAINER_CREATED", "trainer", created.id(), "");
        return created;
    }

    @Transactional
    public TrainerDetails updateTrainer(String id, Trainer request, Boolean active, Long version) {
        Actor actor = actors.current();
        UserAccessPolicy.requireAdmin(actor);
        TrainerDetails updated = trainers.updateTrainer(id, request, active, version);
        audit.record(actor, "TRAINER_UPDATED", "trainer", id, "");
        return updated;
    }
}
