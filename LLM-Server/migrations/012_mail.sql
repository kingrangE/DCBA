CREATE TABLE IF NOT EXISTS mail_subscription (
    user_id BIGINT PRIMARY KEY,
    enabled BOOLEAN NOT NULL,
    weekday_counts VARCHAR(32) NOT NULL,
    subjects VARCHAR(160) NOT NULL,
    unsubscribe_token VARCHAR(36) NOT NULL UNIQUE,
    next_date DATE,
    last_prepared DATE,
    pending_key VARCHAR(36),
    pending_provider VARCHAR(8),
    claimed BOOLEAN NOT NULL DEFAULT FALSE,
    pending_payload LONGTEXT,
    subscribed_email VARCHAR(254),
    FOREIGN KEY (user_id) REFERENCES user(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS mail_subscription_next ON mail_subscription (next_date, user_id);
CREATE TABLE IF NOT EXISTS mail_guide_history (
    user_id BIGINT NOT NULL,
    exercise_id BIGINT NOT NULL,
    scenario_key VARCHAR(128) NOT NULL,
    issue_date DATE NOT NULL,
    PRIMARY KEY (user_id, exercise_id),
    UNIQUE (user_id, scenario_key),
    FOREIGN KEY (user_id) REFERENCES user(id) ON DELETE CASCADE
);
