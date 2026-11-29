ALTER TABLE practice_attempt
    ADD COLUMN initial_hypothesis varchar(16)
        CHECK (initial_hypothesis IN ('locks', 'payment', 'pool', 'unsure'));
