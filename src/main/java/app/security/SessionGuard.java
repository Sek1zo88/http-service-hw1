package app.security;

import java.io.IOException;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import app.repository.AccountRepository;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

final class SessionGuard extends OncePerRequestFilter {
    private final AccountRepository accounts;
    private final LoginLimiter limiter;

    SessionGuard(AccountRepository accounts, LoginLimiter limiter) {
        this.accounts = accounts;
        this.limiter = limiter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res,
            FilterChain chain) throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof SecurityPrincipal p
                && !accounts.valid(p.actor(), false)) {
            SecurityContextHolder.clearContext();
            var session = req.getSession(false);
            if (session != null) {
                session.invalidate();
            }
            SecurityConfig.error(res, 401, "Сессия недействительна");
            return;
        }
        if ("POST".equals(req.getMethod()) && req.getRequestURI().equals(req.getContextPath() + "/auth/login")) {
            if (req.getQueryString() != null) {
                SecurityConfig.error(res, 400, "Передайте логин и пароль в теле запроса");
                return;
            }
            if (!limiter.allow(req.getRemoteAddr())) {
                res.setHeader("Retry-After", "60");
                SecurityConfig.error(res, 429, "Слишком много попыток входа");
                return;
            }
        }
        chain.doFilter(req, res);
    }
}
