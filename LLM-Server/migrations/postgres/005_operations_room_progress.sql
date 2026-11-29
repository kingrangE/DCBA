ALTER TABLE practice_attempt
    ADD COLUMN room_progress integer NOT NULL DEFAULT 0
        CHECK (room_progress IN (0, 1, 2, 3, 7, 15));
