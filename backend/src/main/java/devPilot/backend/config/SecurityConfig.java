package devPilot.backend.config;

import java.time.Duration;
import java.util.List;

import devPilot.backend.exceptions.DeactivatedException;
import devPilot.backend.exceptions.EmailTakenException;
import devPilot.backend.repository.UserRepository;
import devPilot.backend.security.AccountFilter;
import devPilot.backend.security.AppUserPrinciple;
import devPilot.backend.security.LoginUserService;
import devPilot.backend.services.UserService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
public class SecurityConfig {
    private static final String COOKIE = "DEVPILOT_SESSION";
    private static final Duration LOGIN_LASTS = Duration.ofDays(7);

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            LoginUserService loginUserService,
            UserRepository users,
            UserService userService,
            AuthenticationSuccessHandler oauth2SuccessHandler,
            AuthenticationFailureHandler oauth2FailureHandler) throws Exception {
        http.cors(Customizer.withDefaults())
                // The session cookie is SameSite=Lax, so other sites cannot send it with a POST or DELETE.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/auth/login-url", "/api/auth/password/**", "/oauth2/**", "/login/oauth2/**", "/error",
                                "/api/demo/**", "/api/shared/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // Checked against the database each time, and never taken from the browser.
                        .requestMatchers("/api/admin/**").access((login, request) ->
                                new AuthorizationDecision(login.get().getPrincipal() instanceof AppUserPrinciple user
                                        && users.findById(user.getId()).filter(userService::isAdmin).isPresent()))
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .addFilterBefore(new AccountFilter(users), AuthorizationFilter.class)
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                // Otherwise a failed API call is remembered and login redirects back to raw JSON.
                .requestCache(cache -> cache.disable())
                .oauth2Login(oauth2 -> oauth2
                        .userInfoEndpoint(userInfo -> userInfo.userService(loginUserService))
                        .successHandler(oauth2SuccessHandler)
                        .failureHandler(oauth2FailureHandler))
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler((request, response, authentication) ->
                                response.setStatus(HttpStatus.NO_CONTENT.value()))
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies(COOKIE));

        return http.build();
    }

    /** Scripts cannot read the login cookie, and other sites cannot send it with a POST or DELETE. */
    @Bean
    CookieSerializer loginCookie(AppProperties properties) {
        DefaultCookieSerializer cookie = new DefaultCookieSerializer();
        cookie.setCookieName(COOKIE);
        cookie.setCookiePath("/");
        cookie.setUseHttpOnlyCookie(true);
        cookie.setSameSite("Lax");
        cookie.setUseSecureCookie(properties.cookieSecure());
        cookie.setCookieMaxAge((int) LOGIN_LASTS.toSeconds());
        return cookie;
    }

    @Bean
    AuthenticationSuccessHandler oauth2SuccessHandler(AppProperties properties) {
        return (request, response, login) -> {
            boolean created = login.getPrincipal() instanceof AppUserPrinciple user && user.isNewAccount();
            response.sendRedirect(properties.frontendUrl() + "/auth/callback?account=" + (created ? "new" : "existing"));
        };
    }

    @Bean
    AuthenticationFailureHandler oauth2FailureHandler(AppProperties properties) {
        return (request, response, error) -> {
            String code = error instanceof OAuth2AuthenticationException login ? login.getError().getErrorCode() : "";
            boolean known = DeactivatedException.CODE.equals(code) || EmailTakenException.CODE.equals(code);
            response.sendRedirect(properties.frontendUrl() + "/login?error=" + (known ? code : "oauth_failed"));
        };
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(AppProperties properties) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(List.of(properties.frontendUrl()));
        cors.setAllowedMethods(List.of("GET", "POST", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Content-Type", "Accept"));
        cors.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", cors);
        return source;
    }
}
