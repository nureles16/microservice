package com.examplatform.exam;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** The request is valid, but the exam is in the wrong state for it (HTTP 409). */
public class ExamStateException extends ResponseStatusException {

    public ExamStateException(String reason) {
        super(HttpStatus.CONFLICT, reason);
    }
}
