-- Answer keys, built from exam.published events
CREATE TABLE answer_keys (
    exam_id    UUID PRIMARY KEY,
    teacher_id UUID         NOT NULL,
    title      VARCHAR(200) NOT NULL
);

CREATE TABLE answer_key_questions (
    exam_id           UUID    NOT NULL REFERENCES answer_keys (exam_id),
    question_id       UUID    NOT NULL,
    correct_option_id UUID    NOT NULL,
    points            INTEGER NOT NULL,
    PRIMARY KEY (exam_id, question_id)
);

-- No foreign key to answer_keys: a submission can arrive before its exam
CREATE TABLE results (
    attempt_id   UUID PRIMARY KEY,
    exam_id      UUID        NOT NULL,
    student_id   UUID        NOT NULL,
    status       VARCHAR(20) NOT NULL CHECK (status IN ('PENDING', 'GRADED')),
    score        INTEGER,
    max_score    INTEGER,
    submitted_at TIMESTAMPTZ NOT NULL,
    graded_at    TIMESTAMPTZ
);
CREATE INDEX idx_results_exam ON results (exam_id);
CREATE INDEX idx_results_student ON results (student_id);

CREATE TABLE result_answers (
    attempt_id  UUID NOT NULL REFERENCES results (attempt_id),
    question_id UUID NOT NULL,
    option_id   UUID NOT NULL,
    PRIMARY KEY (attempt_id, question_id)
);

-- Ids of events that were already handled, so a repeated event is ignored
CREATE TABLE processed_events (
    event_id     UUID PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
