ALTER TABLE reviewed_guide ADD COLUMN IF NOT EXISTS automatic_slot BIGINT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_reviewed_guide_automatic_slot ON reviewed_guide (automatic_slot);
