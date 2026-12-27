package app.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.authorization.CurrentActor;
import app.authorization.UserAccessPolicy;
import app.domain.Actor;
import app.domain.TransferBookingsResult;

@Service
public class BookingTransferService {
    private final TransferOperations transfers;
    private final CurrentActor actors;
    private final AuditService audit;

    BookingTransferService(TransferOperations transfers, CurrentActor actors, AuditService audit) {
        this.transfers = transfers;
        this.actors = actors;
        this.audit = audit;
    }

    @Transactional
    public TransferBookingsResult transferBookings(String source, String target) {
        Actor actor = actors.current();
        UserAccessPolicy.requireAdmin(actor);
        TransferBookingsResult result = transfers.transferBookings(source, target);
        audit.record(actor, "BOOKINGS_TRANSFERRED", "trainer", source,
                result.toTrainer().id() + " (" + result.transferredCount() + ")");
        return result;
    }
}
