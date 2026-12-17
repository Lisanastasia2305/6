CREATE TABLE IF NOT EXISTS achievements (
    id BIGSERIAL PRIMARY KEY,
    achievement_code VARCHAR(255) NOT NULL,
    achievement_title VARCHAR(255) NOT NULL,
    action_type VARCHAR(255) NOT NULL,
    course_id BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    enrollment_id BIGINT,
    source_event_id VARCHAR(255),
    status VARCHAR(255) NOT NULL,
    user_id BIGINT NOT NULL,
    source VARCHAR(64)
);

CREATE TABLE IF NOT EXISTS inbox_messages (
    id BIGSERIAL PRIMARY KEY,
    message_id VARCHAR(255) NOT NULL UNIQUE,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- идемпотентность: одно событие — одно достижение
CREATE UNIQUE INDEX IF NOT EXISTS ux_achievements_source_event_id
    ON achievements (source_event_id)
    WHERE source_event_id IS NOT NULL;