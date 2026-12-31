CREATE TABLE exams (
    id               UUID PRIMARY KEY,
    teacher_id       UUID         NOT NULL,
    title            VARCHAR(200) NOT NULL,
    description      VARCHAR(2000),
    duration_minutes INTEGER      NOT NULL CHECK (duration_minutes > 0),
    status           VARCHAR(20)  NOT NULL CHECK (status IN ('DRAFT', 'PUBLISHED')),
    created_at       TIMESTAMPTZ  NOT NULL,
    published_at     TIMESTAMPTZ
);
CREATE INDEX idx_exams_teacher ON exams (teacher_id);

CREATE TABLE questions (
    id       UUID PRIMARY KEY,
    exam_id  UUID          NOT NULL REFERENCES exams (id),
    position INTEGER       NOT NULL,
    text     VARCHAR(2000) NOT NULL,
    points   INTEGER       NOT NULL CHECK (points > 0)
);
CREATE INDEX idx_questions_exam ON questions (exam_id);

CREATE TABLE question_options (
    question_id UUID          NOT NULL REFERENCES questions (id),
    position    INTEGER       NOT NULL,
    option_id   UUID          NOT NULL,
    text        VARCHAR(1000) NOT NULL,
    correct     BOOLEAN       NOT NULL,
    PRIMARY KEY (question_id, position)
);

-- Events waiting to be sent to Kafka. Rows are deleted after Kafka confirms them.
CREATE TABLE outbox_events (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    topic       VARCHAR(100) NOT NULL,
    message_key VARCHAR(100) NOT NULL,
    payload     TEXT         NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
