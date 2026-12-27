package devPilot.backend.controller;

import devPilot.backend.dto.Dtos.HelpRequest;
import devPilot.backend.dto.Dtos.LoginInfo;
import devPilot.backend.dto.Dtos.LoginOption;
import devPilot.backend.dto.Dtos.UserCount;
import devPilot.backend.dto.Dtos.UserView;
import devPilot.backend.entity.User;
import devPilot.backend.security.AppUserPrinciple;
import devPilot.backend.services.HelpService;
import devPilot.backend.services.MailService;
import devPilot.backend.services.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AuthController {
    private final UserService users;
    private final HelpService help;
    private final MailService mail;

    @Value("${spring.security.oauth2.client.registration.github.client-id}")
    private String githubClientId;

    @Value("${spring.security.oauth2.client.registration.google.client-id}")
    private String googleClientId;

    @GetMapping("/auth/login-url")
    LoginInfo loginUrl() {
        return new LoginInfo(option("github", githubClientId), option("google", googleClientId),
                mail.canReachUsers());
    }

    private static LoginOption option(String provider, String clientId) {
        return new LoginOption("/oauth2/authorization/" + provider, !"not-configured".equals(clientId));
    }

    @GetMapping("/auth/me")
    UserView me(@AuthenticationPrincipal AppUserPrinciple principal) {
        User user = users.requiredById(principal.getId());
        return UserView.of(user, users.isAdmin(user));
    }

    @GetMapping("/user-count")
    UserCount userCount() {
        return new UserCount(users.count());
    }

    @PostMapping("/help")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void help(@AuthenticationPrincipal AppUserPrinciple principal, @Valid @RequestBody HelpRequest request) {
        help.send(users.requiredById(principal.getId()), request.email().strip(), request.message().strip());
    }
}
