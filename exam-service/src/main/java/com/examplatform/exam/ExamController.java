package com.examplatform.exam;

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

/** Roles are checked in SecurityConfig, ownership in ExamService. */
@RestController
@RequestMapping("/api/exams")
public class ExamController {

    private final ExamService examService;

    public ExamController(ExamService examService) {
        this.examService = examService;
    }

    /** For every logged-in user. */
    @GetMapping("/published")
    public List<ExamSummary> published() {
        return examService.findPublished();
    }

    @GetMapping("/mine")
    public List<ExamSummary> mine(@AuthenticationPrincipal Jwt jwt) {
        return examService.findMine(userId(jwt));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExamResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ExamRequest request) {
        return examService.create(userId(jwt), request);
    }

    @GetMapping("/{examId}")
    public ExamResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID examId) {
        return examService.get(userId(jwt), examId);
    }

    @PutMapping("/{examId}")
    public ExamResponse edit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID examId,
            @Valid @RequestBody ExamRequest request) {
        return examService.edit(userId(jwt), examId, request);
    }

    @PostMapping("/{examId}/publish")
    public ExamResponse publish(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID examId) {
        return examService.publish(userId(jwt), examId);
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
