package app.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import app.api.RegisterRequest;
import app.api.UserResponse;
import app.authorization.CurrentActor;
import app.repository.AccountRepository;
import app.service.RegistrationService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/auth")
public class AuthController {
    private final RegistrationService registrations;
    private final CurrentActor actors;
    private final AccountRepository accounts;

    public AuthController(RegistrationService registrations, CurrentActor actors, AccountRepository accounts) {
        this.registrations = registrations;
        this.actors = actors;
        this.accounts = accounts;
    }

    @GetMapping("/csrf")
    public CsrfToken csrf(CsrfToken token) {
        return token;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return registrations.register(request);
    }

    @GetMapping("/me")
    public UserResponse me() {
        return accounts.get(actors.current().id());
    }
}
