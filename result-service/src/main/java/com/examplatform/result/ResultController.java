package com.examplatform.result;

import java.util.List;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Roles are checked in SecurityConfig, ownership in ResultService. */
@RestController
@RequestMapping("/api/results")
public class ResultController {

    private final ResultService resultService;

    public ResultController(ResultService resultService) {
        this.resultService = resultService;
    }

    @GetMapping("/mine")
    public List<ResultResponse> mine(@AuthenticationPrincipal Jwt jwt) {
        return resultService.findMine(userId(jwt));
    }

    @GetMapping("/attempts/{attemptId}")
    public ResultResponse byAttempt(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID attemptId) {
        return resultService.getByAttempt(userId(jwt), attemptId);
    }

    @GetMapping("/exams/{examId}")
    public List<ResultResponse> byExam(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID examId) {
        return resultService.findByExam(userId(jwt), examId);
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
