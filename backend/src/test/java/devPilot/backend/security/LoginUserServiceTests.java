package devPilot.backend.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.atomic.AtomicInteger;

import devPilot.backend.entity.User;
import devPilot.backend.exceptions.BadRequestException;
import devPilot.backend.exceptions.DeactivatedException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

class LoginUserServiceTests {
    private final LoginUserService service = new LoginUserService(null);

    @Test
    void usesTheAccountThatAnotherLoginCreatedAtTheSameMoment() {
        User existing = new User();
        AtomicInteger tries = new AtomicInteger();
        assertThat(service.findOrCreate(() -> {
            if (tries.incrementAndGet() == 1) {
                throw new DataIntegrityViolationException("duplicate key");
            }
            return existing;
        })).isSameAs(existing);
        assertThat(tries).hasValue(2);
    }

    @Test
    void turnsEveryProblemIntoALoginError() {
        assertThatThrownBy(() -> service.findOrCreate(() -> {
            throw new DeactivatedException();
        })).isInstanceOf(OAuth2AuthenticationException.class).extracting("error.errorCode")
                .isEqualTo("account_deactivated");
        assertThatThrownBy(() -> service.findOrCreate(() -> {
            throw new BadRequestException("no email");
        })).isInstanceOf(OAuth2AuthenticationException.class);
        assertThatThrownBy(() -> service.findOrCreate(() -> {
            throw new DataIntegrityViolationException("again");
        })).isInstanceOf(OAuth2AuthenticationException.class);
    }
}
