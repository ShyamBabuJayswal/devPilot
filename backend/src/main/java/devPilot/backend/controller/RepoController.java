package devPilot.backend.controller;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import devPilot.backend.dto.Dtos.AddRepoRequest;
import devPilot.backend.dto.Dtos.FileView;
import devPilot.backend.dto.Dtos.Overview;
import devPilot.backend.dto.Dtos.RepoView;
import devPilot.backend.security.AppUserPrinciple;
import devPilot.backend.services.OverviewService;
import devPilot.backend.services.RepoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Repos", description = "The repos that the logged-in person has added")
@RestController
@RequestMapping("/api/repos")
@RequiredArgsConstructor
public class RepoController {
    private final RepoService repos;
    private final OverviewService overviews;

    @Operation(summary = "List your repos")
    @GetMapping
    List<RepoView> list(@AuthenticationPrincipal AppUserPrinciple user) {
        return repos.list(user.getId()).stream().map(RepoView::of).toList();
    }

    @Operation(summary = "Get one repo and how far reading it is")
    @GetMapping("/{repoId}")
    RepoView get(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID repoId) {
        return RepoView.of(repos.get(user.getId(), repoId));
    }

    @Operation(summary = "List the files that were read")
    @GetMapping("/{repoId}/files")
    List<FileView> files(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID repoId) {
        return repos.files(user.getId(), repoId);
    }

    /** Writes the overview if there is none for this version of the repo yet. */
    @Operation(summary = "Get the overview, and write it if there is none yet")
    @PostMapping("/{repoId}/overview")
    Overview overview(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID repoId) {
        return overviews.get(repos.get(user.getId(), repoId));
    }

    @Operation(summary = "Add a public GitHub repo")
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    RepoView add(@AuthenticationPrincipal AppUserPrinciple user, @Valid @RequestBody AddRepoRequest request) {
        return RepoView.of(repos.add(user.getId(), request.url()));
    }

    @Operation(summary = "Read the newest version of a repo")
    @PostMapping("/{repoId}/reindex")
    @ResponseStatus(HttpStatus.ACCEPTED)
    RepoView reindex(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID repoId) {
        return RepoView.of(repos.reindex(user.getId(), repoId));
    }

    @Operation(summary = "Remove a repo and its chats")
    @DeleteMapping("/{repoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AppUserPrinciple user, @PathVariable UUID repoId) {
        repos.delete(user.getId(), repoId);
    }
}
