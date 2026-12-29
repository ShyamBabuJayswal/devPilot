package devPilot.backend.controller;

import java.util.Map;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import devPilot.backend.dto.Dtos.ForgotRequest;
import devPilot.backend.dto.Dtos.LoginRequest;
import devPilot.backend.dto.Dtos.PendingSignUp;
import devPilot.backend.dto.Dtos.ResetRequest;
import devPilot.backend.dto.Dtos.SignUpRequest;
import devPilot.backend.dto.Dtos.UserView;
import devPilot.backend.dto.Dtos.VerifyRequest;
import devPilot.backend.entity.User;
import devPilot.backend.security.AppUserPrinciple;
import devPilot.backend.services.PasswordService;
import devPilot.backend.services.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;

/** Sign up, log in and reset with an email address and a password. Open to people who are not logged in. */
@Tag(name = "Email and password", description = "Sign up, log in and reset a password. No login needed")
@RestController
@RequestMapping("/api/auth/password")
@RequiredArgsConstructor
public class PasswordController {
    private final PasswordService passwords;
    private final UserService users;
    private final HttpSessionSecurityContextRepository sessions = new HttpSessionSecurityContextRepository();

    @Operation(summary = "Sign up. Answers 202 when a code was sent by email first")
    @PostMapping("/signup")
    ResponseEntity<Object> signUp(@Valid @RequestBody SignUpRequest body, HttpServletRequest request,
                                  HttpServletResponse response) {
        PasswordService.SignUp result = passwords.signUp(body.name(), body.email(), body.password(),
                request.getRemoteAddr());
        return result.user() == null
                ? ResponseEntity.accepted().body(new PendingSignUp(result.pendingId()))
                : ResponseEntity.status(HttpStatus.CREATED).body(start(result.user(), request, response));
    }

    @Operation(summary = "Finish signing up with the code from the email")
    @PostMapping("/verify")
    @ResponseStatus(HttpStatus.CREATED)
    UserView verify(@Valid @RequestBody VerifyRequest body, HttpServletRequest request, HttpServletResponse response) {
        return start(passwords.verify(body.id(), body.code(), request.getRemoteAddr()), request, response);
    }

    @Operation(summary = "Log in")
    @PostMapping("/login")
    UserView logIn(@Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        return start(passwords.logIn(body.email(), body.password(), request.getRemoteAddr()), request, response);
    }

    @Operation(summary = "Ask for a reset link by email")
    @PostMapping("/forgot")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void forgot(@Valid @RequestBody ForgotRequest body, HttpServletRequest request) {
        passwords.forgot(body.email(), request.getRemoteAddr());
    }

    @Operation(summary = "Choose a new password with the reset link")
    @PostMapping("/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@Valid @RequestBody ResetRequest body, HttpServletRequest request) {
        passwords.reset(body.token(), body.password(), request.getRemoteAddr());
    }

    private UserView start(User user, HttpServletRequest request, HttpServletResponse response) {
        if (request.getSession(false) != null) {
            // A session from before the login must not become a logged-in one.
            request.getSession(false).invalidate();
        }
        AppUserPrinciple principal = new AppUserPrinciple(user, Map.of());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        SecurityContextHolder.setContext(context);
        sessions.saveContext(context, request, response);
        return UserView.of(user, users.isAdmin(user));
    }
}
