ALTER TABLE "user"
    ADD COLUMN google_subject varchar(255) UNIQUE,
    ADD COLUMN google_email varchar(254);
