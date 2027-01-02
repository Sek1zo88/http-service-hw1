package app.security;

import java.io.IOException;
import java.time.Clock;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfFilter;

import app.repository.AccountRepository;
import app.service.RegistrationService;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new DelegatingPasswordEncoder("argon2id",
                Map.of("argon2id", new Argon2PasswordEncoder(16, 32, 1, 19456, 2)));
    }

    @Bean
    UserDetailsService users(AccountRepository accounts) {
        return name -> accounts.login(RegistrationService.normalize(name))
                .map(SecurityPrincipal::new)
                .orElseThrow(() -> new UsernameNotFoundException("Неверные учётные данные"));
    }

    @Bean
    ApplicationRunner bootstrapAdmin(RegistrationService registrations,
            @Value("${gym.admin.username}") String username,
            @Value("${gym.admin.password}") String password) {
        return args -> registrations.bootstrap(username, password);
    }

    @Bean
    Clock loginClock() {
        return Clock.systemUTC();
    }

    @Bean
    LoginLimiter loginLimiter(@Value("${gym.login.max-attempts}") int limit, Clock loginClock) {
        return new LoginLimiter(limit, loginClock);
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, AccountRepository accounts, LoginLimiter limiter) throws Exception {
        http.requestCache(cache -> cache.disable())
                .authorizeHttpRequests(routes -> routes
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/auth/csrf").permitAll()
                        .requestMatchers(HttpMethod.POST, "/auth/register", "/auth/login").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .requestMatchers("/trainers/me", "/trainers/me/**").hasRole("TRAINER")
                        .requestMatchers(HttpMethod.POST, "/trainers", "/trainers/*/transfer-bookings")
                            .hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/trainers/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/trainers/*").hasRole("ADMIN")
                        .requestMatchers("/auth/me", "/clients/**", "/trainers/**", "/bookings/**")
                            .authenticated()
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((req, res, ex) -> error(res, 401, "Необходим вход"))
                        .accessDeniedHandler((req, res, ex) -> {
                            String path = req.getRequestURI().substring(req.getContextPath().length());
                            if (!path.matches("/(admin|auth|clients|trainers|bookings)(/.*)?")) {
                                error(res, 404, "Ресурс не найден");
                            } else {
                                error(res, 403, "Доступ запрещён");
                            }
                        }))
                .formLogin(login -> login.loginPage("/auth/login").loginProcessingUrl("/auth/login")
                        .successHandler((req, res, auth) -> res.setStatus(204))
                        .failureHandler((req, res, ex) -> error(res, 401, "Неверные учётные данные")))
                .logout(logout -> logout.logoutUrl("/auth/logout")
                        .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
                .addFilterBefore(new SessionGuard(accounts, limiter), CsrfFilter.class);
        return http.build();
    }

    static void error(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
