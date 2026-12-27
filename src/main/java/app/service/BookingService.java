package app.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import app.api.CommentResponse;
import app.authorization.BookingAccessPolicy;
import app.authorization.BookingAccessPolicy.Action;
import app.authorization.ClientAccessPolicy;
import app.authorization.CurrentActor;
import app.domain.Actor;
import app.domain.BookingDetails;
import app.exception.BusinessRuleException;
import app.repository.ClubQueries;

@Service
@Transactional
public class BookingService {
    private final BookingOperations bookings;
    private final ClubQueries club;
    private final CurrentActor actors;
    private final AuditService audit;

    BookingService(BookingOperations bookings, ClubQueries club, CurrentActor actors, AuditService audit) {
        this.bookings = bookings;
        this.club = club;
        this.actors = actors;
        this.audit = audit;
    }

    public BookingDetails bookSession(String clientId, String trainerId, String notes) {
        Actor actor = actors.current();
        ClientAccessPolicy.requireOwner(actor, club.client(clientId, true).owner());
        return bookings.bookSession(clientId, trainerId, notes);
    }

    private ClubQueries.BookingAccess check(Actor actor, String id, Action action, boolean write) {
        var access = club.booking(id, write);
        BookingAccessPolicy.check(actor, access.owner(), access.trainerUser(), action);
        return access;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BookingDetails getBooking(String id) {
        check(actors.current(), id, Action.VIEW, false);
        return bookings.getBooking(id);
    }

    public BookingDetails updateBooking(String id, String trainerId, String notes, Long version) {
        check(actors.current(), id, Action.UPDATE, true);
        return bookings.updateBooking(id, trainerId, notes, version);
    }

    public void deleteBooking(String id) {
        Actor actor = actors.current();
        var access = check(actor, id, Action.CANCEL, true);
        bookings.deleteBooking(id, access.trainerId());
        if (actor.admin() || !actor.id().equals(access.owner())) {
            audit.record(actor, "BOOKING_CANCELLED", "booking", id, "");
        }
    }

    public CommentResponse addComment(String id, String body) {
        Actor actor = actors.current();
        var access = check(actor, id, Action.COMMENT, true);
        // Bulk moves lock trainers without locking clients. Verify assignment after waiting.
        bookings.findTrainerForUpdate(access.trainerId());
        if (!club.booking(id, false).trainerId().equals(access.trainerId())) {
            throw new BusinessRuleException("Запись была перенесена");
        }
        return club.addComment(id, actor.id(), body.strip());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<CommentResponse> comments(String id) {
        Actor actor = actors.current();
        check(actor, id, Action.COMMENT, false);
        return club.comments(id, actor.id(), actor.admin());
    }
}
