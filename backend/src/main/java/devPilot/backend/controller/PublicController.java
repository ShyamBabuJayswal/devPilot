package devPilot.backend.controller;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import devPilot.backend.dto.Dtos.DemoRequest;
import devPilot.backend.dto.Dtos.DemoView;
import devPilot.backend.dto.Dtos.FileView;
import devPilot.backend.dto.Dtos.Overview;
import devPilot.backend.dto.Dtos.SharedChat;
import devPilot.backend.exceptions.NotFoundException;
import devPilot.backend.services.DemoService;
import devPilot.backend.services.OverviewService;
import devPilot.backend.services.RepoService;
import devPilot.backend.services.ShareService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** What people can see without an account: the demo repo, and chats that somebody has shared. */
@Tag(name = "Without an account", description = "The demo and shared chats. No login needed")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PublicController {
    private final DemoService demo;
    private final RepoService repos;
    private final OverviewService overviews;
    private final ShareService shares;
    private final AnswerStream stream;

    @Operation(summary = "Get the demo repo, its ready-made questions and how many are left")
    @GetMapping("/demo")
    DemoView demo(HttpServletRequest request) {
        return demo.view(request.getRemoteAddr());
    }

    @Operation(summary = "List the files of the demo repo")
    @GetMapping("/demo/files")
    List<FileView> files() {
        return repos.files(demo.repo());
    }

    /** Only shows an overview that exists, so that visitors cannot use up the free AI with it. */
    @Operation(summary = "Get the overview of the demo repo")
    @GetMapping("/demo/overview")
    Overview overview() {
        return overviews.find(demo.repo()).orElseThrow(() -> new NotFoundException("There is no overview yet"));
    }

    @Operation(summary = "Ask about the demo repo. The answer arrives as a stream of events")
    @ApiResponse(responseCode = "200", content = @Content(mediaType = "text/event-stream",
            schema = @Schema(type = "string")))
    @PostMapping("/demo/ask")
    SseEmitter ask(HttpServletRequest request, @Valid @RequestBody DemoRequest body) {
        DemoService.Question question = demo.prepare(request.getRemoteAddr(), body.question());
        return stream.start(null, listener -> demo.answer(question, listener));
    }

    @Operation(summary = "Read a shared chat")
    @GetMapping("/shared/{token}")
    SharedChat shared(@PathVariable String token) {
        return shares.open(token);
    }
}
