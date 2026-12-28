package devPilot.backend.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import devPilot.backend.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ProxyFilterTests {
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/me");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain chain = new MockFilterChain();

    @Test
    void letsEverythingInWithoutAKey() throws Exception {
        filter("").doFilter(request, response, chain);
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    void refusesRequestsThatDoNotComeThroughTheWebsite() throws Exception {
        filter("secret").doFilter(request, response, chain);
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(chain.getRequest()).isNull();

        MockHttpServletResponse second = new MockHttpServletResponse();
        request.addHeader(ProxyFilter.KEY, "wrong");
        filter("secret").doFilter(request, second, chain);
        assertThat(second.getStatus()).isEqualTo(403);
    }

    @Test
    void takesTheVisitorFromTheWebsite() throws Exception {
        request.addHeader(ProxyFilter.KEY, "secret");
        request.addHeader(ProxyFilter.VISITOR, "203.0.113.7");
        filter("secret").doFilter(request, response, chain);
        assertThat(chain.getRequest().getRemoteAddr()).isEqualTo("203.0.113.7");
    }

    @Test
    void answersTheHealthCheckWithoutAKey() throws Exception {
        filter("secret").doFilter(new MockHttpServletRequest("GET", "/api/health"), response, chain);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("X-DevPilot")).isEqualTo("awake");
        assertThat(chain.getRequest()).isNull();
    }

    private static ProxyFilter filter(String key) {
        AppProperties properties = mock(AppProperties.class);
        when(properties.proxyKey()).thenReturn(key);
        return new ProxyFilter(properties);
    }
}
