CREATE TABLE practice_landing (
    session_key uuid NOT NULL,
    case_version varchar(64) NOT NULL,
    campaign varchar(32) NOT NULL CHECK (campaign = '' OR campaign ~ '^[a-z0-9][a-z0-9_-]{0,31}$'),
    viewed_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (session_key, case_version, campaign)
);

CREATE TABLE practice_attempt (
    id uuid PRIMARY KEY,
    session_key uuid NOT NULL,
    case_version varchar(64) NOT NULL,
    campaign varchar(32) NOT NULL,
    started_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    clues integer NOT NULL DEFAULT 0 CHECK (clues IN (0, 1, 2, 3, 4, 5, 6)),
    hypothesis varchar(800),
    next_action varchar(800),
    recovery varchar(800),
    submitted_at timestamptz,
    debrief_at timestamptz,
    interested_at timestamptz,
    UNIQUE (session_key, case_version),
    FOREIGN KEY (session_key, case_version, campaign) REFERENCES practice_landing,
    CHECK ((hypothesis IS NULL AND next_action IS NULL AND recovery IS NULL AND submitted_at IS NULL)
        OR (hypothesis IS NOT NULL AND next_action IS NOT NULL AND recovery IS NOT NULL AND submitted_at IS NOT NULL)),
    CHECK (debrief_at IS NULL OR submitted_at IS NOT NULL),
    CHECK (interested_at IS NULL OR debrief_at IS NOT NULL)
);

CREATE TABLE practice_opinion (
    attempt_id uuid PRIMARY KEY REFERENCES practice_attempt,
    opinion varchar(280) NOT NULL
);

CREATE VIEW practice_events AS
    SELECT session_key AS participant_id, case_version, campaign, viewed_at AS occurred_at, 'landing_view' AS event
    FROM practice_landing
    UNION ALL
    SELECT a.id, a.case_version, a.campaign, step.occurred_at, step.event
    FROM practice_attempt AS a
    CROSS JOIN LATERAL (VALUES
        (a.started_at, 'practice_start'),
        (a.submitted_at, 'answer_submitted'),
        (a.debrief_at, 'debrief_viewed'),
        (a.interested_at, 'next_case_interest')
    ) AS step(occurred_at, event)
    WHERE step.occurred_at IS NOT NULL;
