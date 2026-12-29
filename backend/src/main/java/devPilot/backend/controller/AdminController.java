package devPilot.backend.controller;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import devPilot.backend.dto.Dtos.ResetLink;
import devPilot.backend.services.AdminService;
import devPilot.backend.services.BudgetService;
import devPilot.backend.services.HelpService;
import devPilot.backend.services.PasswordService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** SecurityConfig lets only the admin reach these. */
@Tag(name = "Admin", description = "Only the admin can use these")
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@ResponseStatus(HttpStatus.NO_CONTENT)
public class AdminController {
    private final AdminService admin;
    private final HelpService help;
    private final BudgetService budget;
    private final PasswordService passwords;

    @Operation(summary = "List all accounts")
    @GetMapping("/users")
    @ResponseStatus(HttpStatus.OK)
    List<AdminService.UserRow> users() {
        return admin.list();
    }

    @Operation(summary = "Deactivate an account")
    @PostMapping("/users/{id}/deactivate")
    void deactivate(@PathVariable UUID id) {
        admin.setActive(id, false);
    }

    @Operation(summary = "Activate an account again")
    @PostMapping("/users/{id}/activate")
    void activate(@PathVariable UUID id) {
        admin.setActive(id, true);
    }

    @Operation(summary = "Delete an account")
    @DeleteMapping("/users/{id}")
    void delete(@PathVariable UUID id) {
        admin.delete(id);
    }

    /** A link for somebody who forgot their password. It is shown only this once. */
    @Operation(summary = "Create a password reset link, shown once")
    @PostMapping("/users/{id}/reset-link")
    @ResponseStatus(HttpStatus.OK)
    ResetLink resetLink(@PathVariable UUID id) {
        return new ResetLink(passwords.linkFor(id));
    }

    /** What all users together have spent on OpenAI this month. */
    @Operation(summary = "See what OpenAI has cost this month")
    @GetMapping("/usage")
    @ResponseStatus(HttpStatus.OK)
    BudgetService.Usage usage() {
        return budget.usage();
    }

    @Operation(summary = "List the help messages")
    @GetMapping("/help")
    @ResponseStatus(HttpStatus.OK)
    List<HelpService.HelpMessage> help() {
        return help.list();
    }

    @Operation(summary = "Mark a help message as done")
    @PostMapping("/help/{id}/resolve")
    void resolve(@PathVariable UUID id) {
        help.setResolved(id, true);
    }

    @Operation(summary = "Open a help message again")
    @PostMapping("/help/{id}/reopen")
    void reopen(@PathVariable UUID id) {
        help.setResolved(id, false);
    }
}
