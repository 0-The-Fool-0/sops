CREATE TABLE IF NOT EXISTS roster (
    playerid text PRIMARY KEY,
    jersey integer NOT NULL DEFAULT 0,
    fname text NOT NULL DEFAULT '',
    sname text NOT NULL DEFAULT '',
    position text NOT NULL DEFAULT '',
    birthday date NOT NULL,
    weight integer NOT NULL DEFAULT 0,
    height integer NOT NULL DEFAULT 0,
    birthcity text NOT NULL DEFAULT '',
    birthstate text NOT NULL DEFAULT ''
);

CREATE INDEX IF NOT EXISTS roster_position_idx ON roster(position);
CREATE INDEX IF NOT EXISTS roster_birthday_idx ON roster(birthday);
