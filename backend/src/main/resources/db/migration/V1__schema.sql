-- Content tables only. Quiz attempts arrive in a later migration, next to the
-- code that uses them. Never edit this file once it has been applied anywhere
-- shared: add a new V<n>__ file instead.

CREATE TABLE fandom (
    id           bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- Public URL segment and the stable identity the content loader matches on.
    slug         varchar(50)  NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9-]+$'),
    name         varchar(120) NOT NULL,
    -- Ends up in CSS, so only a plain hex colour is accepted.
    accent_hex   varchar(7)   NOT NULL CHECK (accent_hex ~ '^#[0-9a-fA-F]{6}$'),
    description  text,
    -- One label per level, 1 to 5.
    level_labels jsonb        NOT NULL CHECK (jsonb_array_length(level_labels) = 5),
    active       boolean      NOT NULL DEFAULT true,
    created_at   timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE question (
    id            bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- RESTRICT: deleting a fandom must never silently take its questions.
    fandom_id     bigint      NOT NULL REFERENCES fandom (id) ON DELETE RESTRICT,
    -- Assigned by hand in the content files, so reloading updates a row instead
    -- of adding a second one.
    external_key  varchar(40) NOT NULL,
    difficulty    smallint    NOT NULL CHECK (difficulty BETWEEN 1 AND 5),
    time_limit_s  smallint    NOT NULL CHECK (time_limit_s BETWEEN 5 AND 120),
    text          text        NOT NULL,
    -- Stored order is not the order shown: the quiz shuffles per attempt.
    options       jsonb       NOT NULL CHECK (jsonb_array_length(options) = 4),
    correct_index smallint    NOT NULL CHECK (correct_index BETWEEN 0 AND 3),
    -- Retired questions are switched off, never deleted: old answers point here.
    active        boolean     NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL DEFAULT now(),
    UNIQUE (fandom_id, external_key)
);

-- Drawing a quiz asks for active questions of one fandom and difficulty.
CREATE INDEX question_draw_idx ON question (fandom_id, difficulty) WHERE active;
