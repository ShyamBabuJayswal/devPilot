package devPilot.backend.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import devPilot.backend.config.AppProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Online, lets in only requests that come through the website, and takes the visitor's address from it. Otherwise
 * anyone could call this server directly with a made-up address and get around the login limits.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ProxyFilter extends OncePerRequestFilter {
    static final String KEY = "X-DevPilot-Key";
    static final String VISITOR = "X-DevPilot-Visitor";
    /** The host and the website call this to see if the server is awake. It says nothing else. */
    static final String HEALTH = "/api/health";

    private final byte[] key;

    public ProxyFilter(AppProperties properties) {
        this.key = bytes(properties.proxyKey());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (HEALTH.equals(request.getRequestURI())) {
            response.setHeader("X-DevPilot", "awake");
            response.setStatus(HttpStatus.OK.value());
            return;
        }
        if (key.length == 0) {
            chain.doFilter(request, response);
            return;
        }
        if (!MessageDigest.isEqual(key, bytes(request.getHeader(KEY)))) {
            response.setStatus(HttpStatus.FORBIDDEN.value());
            return;
        }
        String visitor = request.getHeader(VISITOR);
        chain.doFilter(visitor == null || visitor.isBlank() ? request : new HttpServletRequestWrapper(request) {
            @Override
            public String getRemoteAddr() {
                return visitor;
            }
        }, response);
    }

    private static byte[] bytes(String text) {
        return text == null ? new byte[0] : text.strip().getBytes(StandardCharsets.UTF_8);
    }
}
