CREATE TABLE wallet (
  address varchar(40) PRIMARY KEY CHECK (address ~ '^[0-9a-f]{40}$'),
  sat bigint NOT NULL DEFAULT 0,
  held_sat bigint NOT NULL DEFAULT 0,
  cash bigint NOT NULL DEFAULT 0,
  held_cash bigint NOT NULL DEFAULT 0,
  CHECK (
    sat >= held_sat
    AND held_sat >= 0
  ),
  CHECK (
    cash >= held_cash
    AND held_cash >= 0
  )
);

CREATE TABLE bw_user (
  name varchar(40) PRIMARY KEY,
  address varchar(40) NOT NULL UNIQUE REFERENCES wallet,
  salt bytea NOT NULL,
  password_hash bytea NOT NULL,
  failed integer NOT NULL DEFAULT 0,
  locked_until timestamptz,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE bw_session (
  digest char(64) PRIMARY KEY,
  owner varchar(40) NOT NULL REFERENCES bw_user (name),
  expires_at timestamptz NOT NULL
);

CREATE INDEX session_expiry ON bw_session (expires_at);

CREATE TABLE ledger_block (
  height integer PRIMARY KEY CHECK (height >= 0),
  hash char(64) NOT NULL UNIQUE,
  previous_hash varchar(64) NOT NULL,
  merkle char(64) NOT NULL,
  nonce bigint NOT NULL,
  stamp bigint NOT NULL,
  tx_count smallint NOT NULL,
  payload text NOT NULL
);

CREATE TABLE ledger_tx (
  id char(64) PRIMARY KEY,
  owner varchar(40) NOT NULL REFERENCES wallet,
  client_id uuid NOT NULL,
  kind varchar(12) NOT NULL CHECK (kind IN ('TRANSFER', 'BUY', 'SELL')),
  sender varchar(40) NOT NULL,
  recipient varchar(40) NOT NULL,
  sats bigint NOT NULL CHECK (sats > 0),
  cents bigint NOT NULL CHECK (cents >= 0),
  price_cents bigint NOT NULL,
  risk smallint NOT NULL CHECK (risk BETWEEN 0 AND 100),
  wire text NOT NULL,
  status varchar(12) NOT NULL CHECK (
    status IN ('QUEUED', 'MINED', 'CONFIRMED', 'REJECTED')
  ),
  height integer REFERENCES ledger_block (height),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (owner, client_id)
);

CREATE INDEX tx_sender_time ON ledger_tx (sender, created_at DESC);

CREATE INDEX tx_recipient_time ON ledger_tx (recipient, created_at DESC);

CREATE INDEX tx_status_height ON ledger_tx (status, height);

CREATE TABLE price_tick (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  price_cents bigint NOT NULL CHECK (price_cents > 0),
  source varchar(16) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO
  price_tick (price_cents, source)
VALUES
  (6480000, 'SIMULATION');

CREATE TABLE limit_order (
  id uuid PRIMARY KEY,
  owner varchar(40) NOT NULL REFERENCES wallet,
  client_id uuid NOT NULL,
  sats bigint NOT NULL CHECK (sats > 0),
  limit_cents bigint NOT NULL CHECK (limit_cents > 0),
  hold_cents bigint NOT NULL CHECK (hold_cents > 0),
  status varchar(12) NOT NULL CHECK (status IN ('OPEN', 'EXECUTED', 'CANCELLED')),
  tx_id char(64) REFERENCES ledger_tx (id),
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (owner, client_id)
);

CREATE INDEX order_book ON limit_order (status, limit_cents);

CREATE TABLE peer_cursor (
  name varchar(128) PRIMARY KEY,
  height integer NOT NULL DEFAULT -1,
  seen_at timestamptz
);

CREATE TABLE member_notice (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  owner varchar(40) NOT NULL REFERENCES wallet,
  tx_id char(64) NOT NULL REFERENCES ledger_tx,
  message text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (owner, tx_id)
);

CREATE INDEX notice_owner_time ON member_notice (owner, id DESC);

CREATE TABLE outbox (
  id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  destination varchar(16) NOT NULL,
  audience varchar(40),
  body text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CHECK (
    destination IN ('txPending', 'notifications', 'prixBtc')
  )
);

GRANT
SELECT
  ON wallet,
  ledger_tx,
  ledger_block,
  price_tick,
  limit_order,
  peer_cursor,
  member_notice TO bw_reader;