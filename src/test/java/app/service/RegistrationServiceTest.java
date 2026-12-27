package app.service;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.api.RegisterRequest;
import app.api.UserResponse;
import app.domain.Role;
import app.exception.BusinessRuleException;
import app.repository.AccountRepository;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RegistrationServiceTest {
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final RegistrationService registration = new RegistrationService(accounts, encoder);

    @Test
    void normalizesOnlyUsernameAndNeverAssignsExtraRoles() {
        String password = "  example-password  ";
        UUID id = UUID.randomUUID();
        when(encoder.encode(password)).thenReturn("encoded");
        when(accounts.insert("alice", "encoded")).thenReturn(id);
        when(accounts.get(id)).thenReturn(new UserResponse(id, "alice", Set.of(Role.USER), true, 0));
        var result = registration.register(new RegisterRequest(" Alice ", password));
        assertEquals(Set.of(Role.USER), result.roles());
        verify(accounts, never()).grant(any(), any());
    }

    @Test
    void invalidInputDoesNotCreateAccount() {
        assertThrows(IllegalArgumentException.class,
                () -> registration.register(new RegisterRequest("a", "long-password")));
        assertThrows(IllegalArgumentException.class,
                () -> registration.register(new RegisterRequest("alice", "short")));
        verifyNoInteractions(accounts, encoder);
    }

    @Test
    void bootstrapNeverPromotesExistingUser() {
        when(accounts.insert(eq("alice"), any())).thenThrow(new BusinessRuleException("duplicate"));
        assertThrows(BusinessRuleException.class, () -> registration.bootstrap("alice", "valid-password"));
        verify(accounts, never()).grant(any(), any());
    }
}
