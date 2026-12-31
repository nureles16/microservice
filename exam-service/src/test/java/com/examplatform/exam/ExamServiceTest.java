package com.examplatform.exam;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExamServiceTest {

    private final UUID owner = UUID.randomUUID();
    private final UUID examId = UUID.randomUUID();
    private final ExamRepository exams = mock(ExamRepository.class);
    private final Outbox outbox = mock(Outbox.class);
    private final ExamService service = new ExamService(exams, outbox);

    @Test
    void anotherTeacherCannotReadEditOrPublish() {
        givenExam(new Exam(owner, request("Java", true)));
        UUID other = UUID.randomUUID();

        assertStatus(HttpStatus.FORBIDDEN, () -> service.get(other, examId));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.edit(other, examId, request("Hacked", true)));
        assertStatus(HttpStatus.FORBIDDEN, () -> service.publish(other, examId));
        verify(outbox, never()).add(any(), any(), any());
    }

    @Test
    void ownerCanEditADraft() {
        givenExam(new Exam(owner, request("Java", true)));
        assertThat(service.edit(owner, examId, request("Java 21", true)).title()).isEqualTo("Java 21");
    }

    @Test
    void publishedExamCannotBeEditedOrPublishedAgain() {
        Exam exam = new Exam(owner, request("Java", true));
        givenExam(exam);
        service.publish(owner, examId);

        assertStatus(HttpStatus.CONFLICT, () -> service.edit(owner, examId, request("Changed", true)));
        assertStatus(HttpStatus.CONFLICT, () -> service.publish(owner, examId));
        assertThat(exam.getTitle()).isEqualTo("Java");
        verify(outbox).add(any(), any(), any()); // exactly one event
    }

    @Test
    void examWithoutQuestionsCannotBePublished() {
        givenExam(new Exam(owner, request("Empty", false)));
        assertStatus(HttpStatus.CONFLICT, () -> service.publish(owner, examId));
    }

    @Test
    void unknownExamIsNotFound() {
        assertStatus(HttpStatus.NOT_FOUND, () -> service.get(owner, UUID.randomUUID()));
    }

    private void givenExam(Exam exam) {
        when(exams.findById(examId)).thenReturn(Optional.of(exam));
        when(exams.findByIdForUpdate(examId)).thenReturn(Optional.of(exam));
    }

    private static void assertStatus(HttpStatus status, Runnable action) {
        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(action::run)
                .satisfies(e -> assertThat(e.getStatusCode()).isEqualTo(status));
    }

    private static ExamRequest request(String title, boolean withQuestion) {
        var question = new ExamRequest.QuestionRequest("2 + 2?", 5, List.of(
                new ExamRequest.OptionRequest("4", true), new ExamRequest.OptionRequest("5", false)));
        return new ExamRequest(title, null, 30, withQuestion ? List.of(question) : List.of());
    }
}
