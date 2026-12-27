package app.security;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

// Bounded per-instance window. Count attempts before password hashing, including overlapping requests.
final class LoginLimiter {
    private record Window(long until, int attempts) {
    }

    private final Map<String, Window> windows = new LinkedHashMap<>();
    private final int limit;
    private final Clock clock;

    LoginLimiter(int limit, Clock clock) {
        this.limit = limit;
        this.clock = clock;
    }

    synchronized boolean allow(String address) {
        long now = clock.millis();
        Window previous = windows.get(address);
        if (previous == null || previous.until() <= now) {
            if (windows.size() >= 10000) {
                windows.remove(windows.keySet().iterator().next());
            }
            windows.put(address, new Window(now + 60000, 1));
            return true;
        }
        if (previous.attempts() >= limit) {
            return false;
        }
        windows.put(address, new Window(previous.until(), previous.attempts() + 1));
        return true;
    }
}
