package app.security;

import java.time.Clock;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LoginLimiterTest {
    @Test
    void addressesHaveIndependentWindowsAndLimitExpires() {
        Clock clock = mock(Clock.class);
        when(clock.millis()).thenReturn(0L, 100L, 200L, 300L, 60000L);
        LoginLimiter limiter = new LoginLimiter(2, clock);
        assertTrue(limiter.allow("first"));
        assertTrue(limiter.allow("first"));
        assertFalse(limiter.allow("first"));
        assertTrue(limiter.allow("second"));
        assertTrue(limiter.allow("first"));
    }
}
