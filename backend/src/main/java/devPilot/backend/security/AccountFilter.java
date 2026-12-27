package devPilot.backend.security;

import java.io.IOException;

import devPilot.backend.entity.User;
import devPilot.backend.exceptions.DeactivatedException;
import devPilot.backend.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Ends the session of a user who was deactivated or deleted, or whose password was reset, while logged in. */
@RequiredArgsConstructor
public class AccountFilter extends OncePerRequestFilter {
    private final UserRepository users;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication login = SecurityContextHolder.getContext().getAuthentication();
        if (login != null && login.getPrincipal() instanceof AppUserPrinciple principal) {
            User user = users.findById(principal.getId()).orElse(null);
            boolean oldPassword = user != null && user.getPasswordChangedAt() != null
                    && principal.getLoggedInAt().isBefore(user.getPasswordChangedAt());
            if (user == null || !user.isActive() || oldPassword) {
                SecurityContextHolder.clearContext();
                if (request.getSession(false) != null) {
                    request.getSession(false).invalidate();
                }
                response.setStatus(HttpStatus.UNAUTHORIZED.value());
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getWriter().write("{\"message\":\"%s\"}"
                        .formatted(user == null || user.isActive() ? "Please log in again." : DeactivatedException.CODE));
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
