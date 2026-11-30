ALTER TABLE user
    ADD COLUMN IF NOT EXISTS google_subject VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin,
    ADD COLUMN IF NOT EXISTS google_email VARCHAR(254),
    ADD UNIQUE INDEX IF NOT EXISTS uq_user_google_subject (google_subject);
