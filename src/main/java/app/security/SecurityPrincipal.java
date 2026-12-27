package app.security;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import app.domain.Actor;
import app.repository.AccountRepository;

public final class SecurityPrincipal extends User {
    private static final long serialVersionUID = 1L;
    private final Actor actor;

    public SecurityPrincipal(AccountRepository.Login login) {
        super(login.actor.username(), login.hash, login.enabled, true, true, true,
                login.actor.roles().stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList());
        this.actor = login.actor;
    }

    public Actor actor() {
        return actor;
    }
}
