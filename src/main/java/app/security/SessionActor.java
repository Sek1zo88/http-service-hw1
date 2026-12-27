package app.security;

import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import app.authorization.CurrentActor;
import app.domain.Actor;
import app.repository.AccountRepository;

@Component
public class SessionActor implements CurrentActor {
    private final AccountRepository accounts;

    public SessionActor(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public Actor current() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof SecurityPrincipal principal)) {
            throw new CredentialsExpiredException("Необходим вход");
        }
        Actor actor = principal.actor();
        boolean writing = TransactionSynchronizationManager.isActualTransactionActive()
                && !TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        if (!accounts.valid(actor, writing)) {
            throw new CredentialsExpiredException("Полномочия изменились");
        }
        return actor;
    }
}
