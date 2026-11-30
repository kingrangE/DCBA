CREATE TABLE IF NOT EXISTS reviewed_guide (
    exercise_id BIGINT PRIMARY KEY,
    scenario_key VARCHAR(128) NOT NULL UNIQUE,
    mechanism VARCHAR(360) NOT NULL,
    title VARCHAR(220) NOT NULL,
    summary TEXT NOT NULL,
    body TEXT NOT NULL,
    FOREIGN KEY (exercise_id) REFERENCES exercise(id) ON DELETE CASCADE
);
CREATE TABLE IF NOT EXISTS guide_seed_receipt (scenario_key VARCHAR(128) PRIMARY KEY);
