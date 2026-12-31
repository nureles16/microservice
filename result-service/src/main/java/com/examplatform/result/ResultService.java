package com.examplatform.result;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class ResultService {

    private final ResultRepository results;
    private final AnswerKeyRepository answerKeys;

    public ResultService(ResultRepository results, AnswerKeyRepository answerKeys) {
        this.results = results;
        this.answerKeys = answerKeys;
    }

    public List<ResultResponse> findMine(UUID studentId) {
        List<Result> mine = results.findByStudentIdOrderBySubmittedAtDesc(studentId);
        Map<UUID, AnswerKey> keys = answerKeys.findAllById(mine.stream().map(Result::getExamId).toList()).stream()
                .collect(Collectors.toMap(AnswerKey::getExamId, Function.identity()));
        return mine.stream().map(result -> ResultResponse.from(result, keys.get(result.getExamId()))).toList();
    }

    /** For the student who made the attempt and for the teacher who owns the exam. */
    public ResultResponse getByAttempt(UUID userId, UUID attemptId) {
        Result result = results.findById(attemptId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Result not found"));
        AnswerKey key = answerKeys.findById(result.getExamId()).orElse(null);
        boolean isStudent = result.getStudentId().equals(userId);
        boolean isTeacher = key != null && key.getTeacherId().equals(userId);
        if (!isStudent && !isTeacher) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot see this result");
        }
        return ResultResponse.from(result, key);
    }

    public List<ResultResponse> findByExam(UUID teacherId, UUID examId) {
        AnswerKey key = answerKeys.findById(examId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Exam not found"));
        if (!key.getTeacherId().equals(teacherId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This exam belongs to another teacher");
        }
        return results.findByExamIdOrderBySubmittedAt(examId).stream()
                .map(result -> ResultResponse.from(result, key)).toList();
    }
}
