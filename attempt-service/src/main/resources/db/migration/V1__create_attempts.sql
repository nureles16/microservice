-- Local copy of published exams, built from Kafka events. It never contains correct answers.
CREATE TABLE exam_snapshots (
    exam_id          UUID PRIMARY KEY,
    title            VARCHAR(200) NOT NULL,
    duration_minutes INTEGER      NOT NULL,
    questions        TEXT         NOT NULL -- JSON
);

CREATE TABLE attempts (
    id           UUID PRIMARY KEY,
    exam_id      UUID        NOT NULL REFERENCES exam_snapshots (exam_id),
    student_id   UUID        NOT NULL,
    status       VARCHAR(20) NOT NULL CHECK (status IN ('IN_PROGRESS', 'SUBMITTED')),
    started_at   TIMESTAMPTZ NOT NULL,
    deadline     TIMESTAMPTZ NOT NULL,
    submitted_at TIMESTAMPTZ,
    CONSTRAINT one_attempt_per_student UNIQUE (exam_id, student_id)
);
CREATE INDEX idx_attempts_student ON attempts (student_id);
-- Small index for the job that looks for expired attempts
CREATE INDEX idx_attempts_open ON attempts (deadline) WHERE status = 'IN_PROGRESS';

CREATE TABLE attempt_answers (
    attempt_id  UUID NOT NULL REFERENCES attempts (id),
    question_id UUID NOT NULL,
    option_id   UUID NOT NULL,
    PRIMARY KEY (attempt_id, question_id)
);

-- Events waiting to be sent to Kafka. Rows are deleted after Kafka confirms them.
CREATE TABLE outbox_events (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    topic       VARCHAR(100) NOT NULL,
    message_key VARCHAR(100) NOT NULL,
    payload     TEXT         NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Ids of events that were already handled, so a repeated event is ignored
CREATE TABLE processed_events (
    event_id     UUID PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
