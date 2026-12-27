package app.service;

import java.util.Locale;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.api.RegisterRequest;
import app.api.UserResponse;
import app.domain.Role;
import app.repository.AccountRepository;

@Service
public class RegistrationService {
    private final AccountRepository accounts;
    private final PasswordEncoder passwords;

    public RegistrationService(AccountRepository accounts, PasswordEncoder passwords) {
        this.accounts = accounts;
        this.passwords = passwords;
    }

    public static String normalize(String username) {
        return username.strip().toLowerCase(Locale.ROOT);
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String name = normalize(request.username());
        if (!name.matches("[a-z0-9_.-]{3,64}")) {
            throw new IllegalArgumentException("Логин должен содержать 3–64 символа (a-z, 0-9, _, ., -)");
        }
        if (request.password().isBlank() || request.password().length() < 12 || request.password().length() > 128) {
            throw new IllegalArgumentException("Длина пароля должна быть от 12 до 128 символов");
        }
        UUID id = accounts.insert(name, passwords.encode(request.password()));
        return accounts.get(id);
    }

    @Transactional
    public void bootstrap(String name, String password) {
        accounts.lockAdminChanges();
        if (accounts.activeAdmins() > 0) {
            return;
        }
        if (name.isBlank() || password.isBlank()) {
            throw new IllegalStateException("Для первого запуска задайте ADMIN_USERNAME и ADMIN_PASSWORD");
        }
        // A duplicate login must abort bootstrap, never elevate a pre-existing account.
        UserResponse created = register(new RegisterRequest(name, password));
        accounts.grant(created.id(), Role.ADMIN);
    }
}
