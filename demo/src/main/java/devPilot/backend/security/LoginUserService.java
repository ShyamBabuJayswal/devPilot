package devPilot.backend.security;

import java.util.function.Supplier;

import devPilot.backend.entity.User;
import devPilot.backend.exceptions.DeactivatedException;
import devPilot.backend.exceptions.EmailTakenException;
import devPilot.backend.services.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

/** Turns a finished GitHub or Google login into a DevPilot user. */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoginUserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {
    private final UserService users;
    private final DefaultOAuth2UserService delegate = new DefaultOAuth2UserService();

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        OAuth2User profile = delegate.loadUser(request);
        boolean google = "google".equals(request.getClientRegistration().getRegistrationId());
        User user = findOrCreate(() -> google
                ? users.upsertFromGoogle(profile.getAttributes())
                : users.upsertFromGithub(profile.getAttributes(), request.getAccessToken().getTokenValue(),
                        String.join(",", request.getAccessToken().getScopes())));
        return new AppUserPrinciple(user, profile.getAttributes());
    }

    /** Any problem becomes a login error, so that the person returns to the login page with a message. */
    User findOrCreate(Supplier<User> upsert) {
        try {
            try {
                return upsert.get();
            } catch (DataIntegrityViolationException ex) {
                // Two first logins at the same moment: the other one has just created the account, so use it.
                return upsert.get();
            }
        } catch (DeactivatedException ex) {
            throw new OAuth2AuthenticationException(new OAuth2Error(DeactivatedException.CODE), ex);
        } catch (EmailTakenException ex) {
            throw new OAuth2AuthenticationException(new OAuth2Error(EmailTakenException.CODE), ex);
        } catch (RuntimeException ex) {
            log.error("Could not save the user after a login", ex);
            throw new OAuth2AuthenticationException(new OAuth2Error("login_failed"), ex);
        }
    }
}
