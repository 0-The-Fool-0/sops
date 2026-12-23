CREATE TABLE IF NOT EXISTS lots (
    id bigserial PRIMARY KEY,
    title text NOT NULL,
    description text NOT NULL,
    art text NOT NULL,
    starting bigint NOT NULL CHECK (starting > 0),
    step bigint NOT NULL CHECK (step > 0),
    price bigint NOT NULL CHECK (price >= starting),
    leader text NOT NULL DEFAULT '',
    bids integer NOT NULL DEFAULT 0,
    ends_at timestamptz NOT NULL,
    closed boolean NOT NULL DEFAULT false
);
CREATE INDEX IF NOT EXISTS deadlines ON lots(ends_at) WHERE NOT closed;

CREATE TABLE IF NOT EXISTS bids (
    id bigserial PRIMARY KEY,
    lot_id bigint NOT NULL REFERENCES lots(id),
    bidder text NOT NULL,
    amount bigint NOT NULL,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE(lot_id, amount)
);

CREATE TABLE IF NOT EXISTS outbox (
    id bigserial PRIMARY KEY,
    lot_id bigint NOT NULL REFERENCES lots(id),
    kind text NOT NULL,
    title text NOT NULL,
    actor text NOT NULL,
    price bigint NOT NULL,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
