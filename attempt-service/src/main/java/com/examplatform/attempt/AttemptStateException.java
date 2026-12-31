package com.examplatform.attempt;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** The request is valid, but the attempt is in the wrong state for it (HTTP 409). */
public class AttemptStateException extends ResponseStatusException {

    public AttemptStateException(String reason) {
        super(HttpStatus.CONFLICT, reason);
    }
}
