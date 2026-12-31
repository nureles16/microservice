package com.examplatform.attempt;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Only for students: the role is checked in SecurityConfig, ownership in AttemptService. */
@RestController
@RequestMapping("/api/attempts")
public class AttemptController {

    private final AttemptService attemptService;

    public AttemptController(AttemptService attemptService) {
        this.attemptService = attemptService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AttemptResponse start(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody StartAttemptRequest request) {
        return attemptService.start(userId(jwt), request.examId());
    }

    @GetMapping("/mine")
    public List<AttemptSummary> mine(@AuthenticationPrincipal Jwt jwt) {
        return attemptService.findMine(userId(jwt));
    }

    @GetMapping("/{attemptId}")
    public AttemptResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID attemptId) {
        return attemptService.get(userId(jwt), attemptId);
    }

    /** Sending another option for the same question replaces the first answer. */
    @PutMapping("/{attemptId}/answers")
    public AttemptSummary saveAnswer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID attemptId,
            @Valid @RequestBody SaveAnswerRequest request) {
        return attemptService.saveAnswer(userId(jwt), attemptId, request);
    }

    @PostMapping("/{attemptId}/submit")
    public AttemptSummary submit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID attemptId) {
        return attemptService.submit(userId(jwt), attemptId);
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
