-- 設計資料 4章「データモデル」の DDL

CREATE TABLE wallets (
  user_id    text PRIMARY KEY,
  created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE lots (
  id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id     text        NOT NULL REFERENCES wallets,
  granted     bigint      NOT NULL CHECK (granted > 0),
  available   bigint      NOT NULL DEFAULT 0 CHECK (available >= 0),
  reserved    bigint      NOT NULL DEFAULT 0 CHECK (reserved >= 0),
  expires_at  timestamptz NOT NULL,
  source_type text        NOT NULL,
  source_id   text        NOT NULL,
  created_at  timestamptz NOT NULL DEFAULT now(),
  CHECK (available + reserved <= granted),
  UNIQUE (source_type, source_id)
);
CREATE INDEX lots_remaining ON lots (user_id, expires_at, id) WHERE available > 0 OR reserved > 0;
CREATE INDEX lots_expiry ON lots (expires_at) WHERE available > 0;

CREATE TABLE transactions (
  id                     bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id                text NOT NULL REFERENCES wallets,
  type                   text NOT NULL CHECK (type IN
    ('GRANT','GRANT_CANCEL','RESERVE','CAPTURE','RELEASE','REFUND','EXPIRE')),
  related_transaction_id bigint REFERENCES transactions,
  created_at             timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX transactions_history ON transactions (user_id, id DESC);
CREATE INDEX transactions_related ON transactions (related_transaction_id);

CREATE TABLE entries (
  id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  transaction_id bigint NOT NULL REFERENCES transactions,
  lot_id         bigint NOT NULL REFERENCES lots,
  account        text   NOT NULL CHECK (account IN
    ('ISSUED','AVAILABLE','RESERVED','REDEEMED','EXPIRED')),
  amount         bigint NOT NULL CHECK (amount <> 0)
);
CREATE INDEX entries_tx  ON entries (transaction_id);
CREATE INDEX entries_lot ON entries (lot_id, account);

CREATE TABLE reservations (
  id                     uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id                text   NOT NULL REFERENCES wallets,
  reserve_transaction_id bigint NOT NULL UNIQUE REFERENCES transactions,
  amount                 bigint NOT NULL CHECK (amount > 0),
  status                 text   NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE','CAPTURED','RELEASED')),
  expires_at             timestamptz NOT NULL
);
CREATE INDEX reservations_timeout ON reservations (expires_at) WHERE status = 'ACTIVE';

CREATE TABLE idempotency_keys (
  client_id       text NOT NULL,
  key             text NOT NULL,
  request_hash    text NOT NULL,
  response_status int,
  response_body   jsonb,
  created_at      timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (client_id, key)
);

-- 取引×ロットごとの合計が 0 であることを、コミット時に検査する
CREATE FUNCTION assert_balanced() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  IF (SELECT sum(amount) FROM entries
       WHERE transaction_id = NEW.transaction_id AND lot_id = NEW.lot_id) <> 0 THEN
    RAISE EXCEPTION 'unbalanced transaction %', NEW.transaction_id;
  END IF;
  RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER entries_balanced AFTER INSERT ON entries
  DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION assert_balanced();

-- 台帳は追記のみ
CREATE FUNCTION reject_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION '% is append-only', TG_TABLE_NAME; END $$;
CREATE TRIGGER entries_append_only BEFORE UPDATE OR DELETE ON entries
  FOR EACH ROW EXECUTE FUNCTION reject_change();
CREATE TRIGGER transactions_append_only BEFORE UPDATE OR DELETE ON transactions
  FOR EACH ROW EXECUTE FUNCTION reject_change();
