package devPilot.backend.controller;

import java.util.List;
import java.util.UUID;

import devPilot.backend.dto.Dtos.ResetLink;
import devPilot.backend.services.AdminService;
import devPilot.backend.services.BudgetService;
import devPilot.backend.services.HelpService;
import devPilot.backend.services.PasswordService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** SecurityConfig lets only the admin reach these. */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@ResponseStatus(HttpStatus.NO_CONTENT)
public class AdminController {
    private final AdminService admin;
    private final HelpService help;
    private final BudgetService budget;
    private final PasswordService passwords;

    @GetMapping("/users")
    @ResponseStatus(HttpStatus.OK)
    List<AdminService.UserRow> users() {
        return admin.list();
    }

    @PostMapping("/users/{id}/deactivate")
    void deactivate(@PathVariable UUID id) {
        admin.setActive(id, false);
    }

    @PostMapping("/users/{id}/activate")
    void activate(@PathVariable UUID id) {
        admin.setActive(id, true);
    }

    @DeleteMapping("/users/{id}")
    void delete(@PathVariable UUID id) {
        admin.delete(id);
    }

    /** A link for somebody who forgot their password. It is shown only this once. */
    @PostMapping("/users/{id}/reset-link")
    @ResponseStatus(HttpStatus.OK)
    ResetLink resetLink(@PathVariable UUID id) {
        return new ResetLink(passwords.linkFor(id));
    }

    /** What all users together have spent on OpenAI this month. */
    @GetMapping("/usage")
    @ResponseStatus(HttpStatus.OK)
    BudgetService.Usage usage() {
        return budget.usage();
    }

    @GetMapping("/help")
    @ResponseStatus(HttpStatus.OK)
    List<HelpService.HelpMessage> help() {
        return help.list();
    }

    @PostMapping("/help/{id}/resolve")
    void resolve(@PathVariable UUID id) {
        help.setResolved(id, true);
    }

    @PostMapping("/help/{id}/reopen")
    void reopen(@PathVariable UUID id) {
        help.setResolved(id, false);
    }
}
