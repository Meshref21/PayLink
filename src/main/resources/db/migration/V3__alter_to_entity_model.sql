-- =============================================================================
-- V3__alter_to_entity_model.sql : Member 1 — align the V1 schema with the
-- entity model (feature/wallet&users) using ALTERs, not drop/recreate.
--
-- What changes:
--   * BIGINT ids  -> UUID (deterministic mapping: old id n becomes
--     00000000-0000-0000-0000-<n zero-padded to 12 digits>, so every existing
--     row and every parent/child reference keeps pointing at the same entity)
--   * TIMESTAMP   -> TIMESTAMPTZ (entities use Instant)
--   * users: phone -> phone_number, +status, +national_id, +updated_at,
--     agent fields moved into the agents child table
--   * ledger_entries: type -> entry_type (+balance_bucket, currency,
--     payment_id, commission_id), reference -> reference_code (UNIQUE)
--   * payments: reference -> reference_code, user_id -> customer_id,
--     fee -> fee_amount, total -> total_amount, +idempotency_key
--   * payment_status_history -> payment_status_transitions
--   * auth_tokens: dropped (auth is JWT-based; JwtService stores nothing)
--   * NEW: customers/agents/admins/support_employees (JOINED children),
--     bill_inquiries, settlement_reports, settlement_discrepancies
--
-- KEPT AS-IS: audit_log (matches AuditLog entity: Long id, LocalDateTime),
--             configuration_settings (V2, matches ConfigurationSetting entity)
-- =============================================================================

-- ---------- 1. Drop every FK that touches the tables being altered ----------
-- ALTER COLUMN TYPE cannot run while FK constraints reference the column;
-- they are re-created with fresh names in step 9.
DO $$
DECLARE r record;
BEGIN
FOR r IN
SELECT rel.relname AS table_name, con.conname AS constraint_name
FROM pg_constraint con
         JOIN pg_class rel ON rel.oid = con.conrelid
WHERE con.contype = 'f'
  AND rel.relname IN ('users', 'wallets', 'ledger_entries', 'holds',
                      'payments', 'payment_status_history',
                      'idempotency_keys', 'fee_rules', 'input_fields',
                      'biller_services', 'notifications', 'auth_tokens')
    LOOP
    EXECUTE format('ALTER TABLE %I DROP CONSTRAINT %I',
                   r.table_name, r.constraint_name);
END LOOP;
END $$;

-- ---------- 2. Remove IDENTITY (auto-increment) from the BIGINT ids ----------
-- ALTER COLUMN TYPE is not allowed on identity columns.
ALTER TABLE users               ALTER COLUMN id DROP IDENTITY IF EXISTS;
ALTER TABLE wallets             ALTER COLUMN id DROP IDENTITY IF EXISTS;
ALTER TABLE ledger_entries      ALTER COLUMN id DROP IDENTITY IF EXISTS;
ALTER TABLE holds               ALTER COLUMN id DROP IDENTITY IF EXISTS;
ALTER TABLE payments            ALTER COLUMN id DROP IDENTITY IF EXISTS;
ALTER TABLE payment_status_history ALTER COLUMN id DROP IDENTITY IF EXISTS;
-- idempotency_keys has NO id column (its PK is idempotency_key itself) — nothing to drop
ALTER TABLE fee_rules           ALTER COLUMN id DROP IDENTITY IF EXISTS;
ALTER TABLE billers             ALTER COLUMN id DROP IDENTITY IF EXISTS;
ALTER TABLE biller_services     ALTER COLUMN id DROP IDENTITY IF EXISTS;
ALTER TABLE input_fields        ALTER COLUMN id DROP IDENTITY IF EXISTS;
ALTER TABLE notifications       ALTER COLUMN id DROP IDENTITY IF EXISTS;

-- ---------- 3. users: renames, new columns, column widths --------------------
ALTER TABLE users RENAME COLUMN phone TO phone_number;
ALTER TABLE users DROP COLUMN active;
ALTER TABLE users ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('ACTIVE', 'BLOCKED'));
ALTER TABLE users ADD COLUMN national_id VARCHAR(255) UNIQUE;
ALTER TABLE users ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE users ALTER COLUMN full_name     TYPE VARCHAR(255);
ALTER TABLE users ALTER COLUMN phone_number  TYPE VARCHAR(255);
ALTER TABLE users ALTER COLUMN email         TYPE VARCHAR(255);
ALTER TABLE users ALTER COLUMN password_hash TYPE VARCHAR(255);
ALTER TABLE users ALTER COLUMN role               TYPE VARCHAR(16);
ALTER TABLE users ALTER COLUMN verification_level TYPE VARCHAR(16);
ALTER TABLE users ALTER COLUMN created_at TYPE TIMESTAMPTZ
                   USING created_at AT TIME ZONE 'UTC';

-- ---------- 4. BIGINT -> UUID everywhere (same mapping as users.id) ----------
ALTER TABLE users ALTER COLUMN id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(id::text, 12, '0'))::uuid;

ALTER TABLE wallets ALTER COLUMN id      TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(id::text, 12, '0'))::uuid;
ALTER TABLE wallets ALTER COLUMN user_id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(user_id::text, 12, '0'))::uuid;

ALTER TABLE holds ALTER COLUMN id        TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(id::text, 12, '0'))::uuid;
ALTER TABLE holds ALTER COLUMN wallet_id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(wallet_id::text, 12, '0'))::uuid;
ALTER TABLE holds ALTER COLUMN payment_id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(payment_id::text, 12, '0'))::uuid;

ALTER TABLE ledger_entries ALTER COLUMN id       TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(id::text, 12, '0'))::uuid;
ALTER TABLE ledger_entries ALTER COLUMN wallet_id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(wallet_id::text, 12, '0'))::uuid;
ALTER TABLE ledger_entries ADD COLUMN hold_id UUID;   -- V1 had no hold link; entity needs it

ALTER TABLE payments ALTER COLUMN id        TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(id::text, 12, '0'))::uuid;
ALTER TABLE payments ALTER COLUMN user_id   TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(user_id::text, 12, '0'))::uuid;
ALTER TABLE payments ALTER COLUMN agent_id  TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(agent_id::text, 12, '0'))::uuid;
ALTER TABLE payments ALTER COLUMN wallet_id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(wallet_id::text, 12, '0'))::uuid;
ALTER TABLE payments ALTER COLUMN service_id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(service_id::text, 12, '0'))::uuid;

ALTER TABLE payment_status_history ALTER COLUMN id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(id::text, 12, '0'))::uuid;
ALTER TABLE payment_status_history ALTER COLUMN payment_id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(payment_id::text, 12, '0'))::uuid;

ALTER TABLE idempotency_keys ALTER COLUMN user_id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(user_id::text, 12, '0'))::uuid;

ALTER TABLE fee_rules ALTER COLUMN id        TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(id::text, 12, '0'))::uuid;
ALTER TABLE fee_rules ALTER COLUMN service_id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(service_id::text, 12, '0'))::uuid;

ALTER TABLE billers ALTER COLUMN id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(id::text, 12, '0'))::uuid;
ALTER TABLE biller_services ALTER COLUMN id       TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(id::text, 12, '0'))::uuid;
ALTER TABLE biller_services ALTER COLUMN biller_id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(biller_id::text, 12, '0'))::uuid;
ALTER TABLE input_fields ALTER COLUMN id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(id::text, 12, '0'))::uuid;
ALTER TABLE input_fields ALTER COLUMN service_id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(service_id::text, 12, '0'))::uuid;

ALTER TABLE notifications ALTER COLUMN id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(id::text, 12, '0'))::uuid;
ALTER TABLE notifications ALTER COLUMN user_id    TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(user_id::text, 12, '0'))::uuid;
ALTER TABLE notifications ALTER COLUMN payment_id TYPE UUID
  USING ('00000000-0000-0000-0000-' || lpad(payment_id::text, 12, '0'))::uuid;

-- ids are no longer IDENTITY; give them a UUID default for non-JPA inserts
ALTER TABLE users               ALTER COLUMN id SET DEFAULT gen_random_uuid();
ALTER TABLE wallets             ALTER COLUMN id SET DEFAULT gen_random_uuid();
ALTER TABLE holds               ALTER COLUMN id SET DEFAULT gen_random_uuid();
ALTER TABLE ledger_entries      ALTER COLUMN id SET DEFAULT gen_random_uuid();
ALTER TABLE payments            ALTER COLUMN id SET DEFAULT gen_random_uuid();
ALTER TABLE billers             ALTER COLUMN id SET DEFAULT gen_random_uuid();
ALTER TABLE biller_services     ALTER COLUMN id SET DEFAULT gen_random_uuid();
ALTER TABLE input_fields        ALTER COLUMN id SET DEFAULT gen_random_uuid();
ALTER TABLE fee_rules           ALTER COLUMN id SET DEFAULT gen_random_uuid();
ALTER TABLE notifications       ALTER COLUMN id SET DEFAULT gen_random_uuid();
ALTER TABLE payment_status_history ALTER COLUMN id SET DEFAULT gen_random_uuid();

-- ---------- 5. JOINED child tables: create, backfill, clean up users ---------
CREATE TABLE customers (
                           user_id              UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
                           daily_limit_override NUMERIC(12,2)
);

CREATE TABLE agents (
                        user_id         UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
                        agent_code      VARCHAR(255) NOT NULL UNIQUE,
                        commission_rate NUMERIC(5,4) NOT NULL
);

CREATE TABLE admins (
                        user_id     UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
                        admin_level VARCHAR(16)
);

CREATE TABLE support_employees (
                                   user_id    UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
                                   department VARCHAR(64)
);

-- carry any existing agent data over before the columns disappear from users
INSERT INTO agents (user_id, agent_code, commission_rate)
SELECT id,
       COALESCE(agent_code, 'AG-' || left(id::text, 8)),
       COALESCE(commission_rate, 0.40)
FROM users
WHERE role = 'AGENT';

-- every existing role row also gets its child row
INSERT INTO customers (user_id)
SELECT id FROM users WHERE role = 'CUSTOMER'
    ON CONFLICT DO NOTHING;
INSERT INTO admins (user_id)
SELECT id FROM users WHERE role = 'ADMIN'
    ON CONFLICT DO NOTHING;
INSERT INTO support_employees (user_id)
SELECT id FROM users WHERE role = 'SUPPORT'
    ON CONFLICT DO NOTHING;

ALTER TABLE users DROP COLUMN agent_code;
ALTER TABLE users DROP COLUMN commission_rate;

-- ---------- 6. wallets: currency + updated_at ---------------------------------
ALTER TABLE wallets ADD COLUMN currency   VARCHAR(3)  NOT NULL DEFAULT 'EGP';
ALTER TABLE wallets ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now();
ALTER TABLE wallets ALTER COLUMN created_at TYPE TIMESTAMPTZ
                   USING created_at AT TIME ZONE 'UTC';

-- ---------- 7. ledger_entries: renames, buckets, money type -------------------
ALTER TABLE ledger_entries RENAME COLUMN type TO entry_type;
ALTER TABLE ledger_entries ALTER COLUMN entry_type TYPE VARCHAR(32);
ALTER TABLE ledger_entries ADD COLUMN balance_bucket VARCHAR(16) NOT NULL
    DEFAULT 'AVAILABLE'
    CHECK (balance_bucket IN ('AVAILABLE', 'HELD'));
ALTER TABLE ledger_entries ADD COLUMN payment_id    UUID;
ALTER TABLE ledger_entries ADD COLUMN commission_id UUID;
ALTER TABLE ledger_entries ADD COLUMN currency      VARCHAR(3) NOT NULL DEFAULT 'EGP';
ALTER TABLE ledger_entries ADD COLUMN description   TEXT;
ALTER TABLE ledger_entries RENAME COLUMN reference TO reference_code;
ALTER TABLE ledger_entries ALTER COLUMN reference_code TYPE VARCHAR(64);
ALTER TABLE ledger_entries ADD CONSTRAINT uq_ledger_reference_code
    UNIQUE (reference_code);
ALTER TABLE ledger_entries ALTER COLUMN amount TYPE NUMERIC(12,2);
ALTER TABLE ledger_entries ALTER COLUMN created_at TYPE TIMESTAMPTZ
                   USING created_at AT TIME ZONE 'UTC';

-- ---------- 8. holds: currency + expiry ---------------------------------------
ALTER TABLE holds ADD COLUMN currency VARCHAR(3) NOT NULL DEFAULT 'EGP';
ALTER TABLE holds ADD COLUMN expires_at TIMESTAMPTZ NOT NULL
    DEFAULT (now() + interval '15 minutes');  -- duration: team to confirm
ALTER TABLE holds ALTER COLUMN created_at TYPE TIMESTAMPTZ
                   USING created_at AT TIME ZONE 'UTC';
ALTER TABLE holds ALTER COLUMN resolved_at TYPE TIMESTAMPTZ
                   USING resolved_at AT TIME ZONE 'UTC';
ALTER TABLE holds ALTER COLUMN amount TYPE NUMERIC(12,2);

-- ---------- 8b. payments: renames + idempotency key ---------------------------
ALTER TABLE payments RENAME COLUMN reference TO reference_code;
ALTER TABLE payments ALTER COLUMN reference_code TYPE VARCHAR(64);
ALTER TABLE payments RENAME COLUMN user_id TO customer_id;
ALTER TABLE payments RENAME COLUMN fee     TO fee_amount;
ALTER TABLE payments RENAME COLUMN total   TO total_amount;
ALTER TABLE payments ADD COLUMN biller_id UUID;   -- NULL = top-up payment
ALTER TABLE payments ADD COLUMN idempotency_key VARCHAR(128);
UPDATE payments SET idempotency_key = 'legacy-' || id::text
WHERE idempotency_key IS NULL;
ALTER TABLE payments ALTER COLUMN idempotency_key SET NOT NULL;
ALTER TABLE payments ADD CONSTRAINT uq_payments_idempotency_key
    UNIQUE (idempotency_key);
ALTER TABLE payments ALTER COLUMN amount      TYPE NUMERIC(12,2);
ALTER TABLE payments ALTER COLUMN fee_amount  TYPE NUMERIC(12,2);
ALTER TABLE payments ALTER COLUMN total_amount TYPE NUMERIC(12,2);
ALTER TABLE payments ALTER COLUMN created_at TYPE TIMESTAMPTZ
                   USING created_at AT TIME ZONE 'UTC';
ALTER TABLE payments ALTER COLUMN updated_at TYPE TIMESTAMPTZ
                   USING updated_at AT TIME ZONE 'UTC';

-- ---------- 8c. history + idempotency housekeeping ----------------------------
ALTER TABLE payment_status_history RENAME TO payment_status_transitions;
ALTER TABLE payment_status_transitions ALTER COLUMN changed_at TYPE TIMESTAMPTZ
                   USING changed_at AT TIME ZONE 'UTC';

ALTER TABLE idempotency_keys ADD COLUMN payment_id UUID;
ALTER TABLE idempotency_keys ALTER COLUMN created_at TYPE TIMESTAMPTZ
                   USING created_at AT TIME ZONE 'UTC';

-- ---------- 8d. auth_tokens is dead: JWTs are stateless -----------------------
DROP TABLE IF EXISTS auth_tokens;

-- ---------- 8e. billers / notifications timestamp fixes -----------------------
ALTER TABLE fee_rules ALTER COLUMN created_at TYPE TIMESTAMPTZ
                   USING created_at AT TIME ZONE 'UTC';
ALTER TABLE notifications ALTER COLUMN created_at TYPE TIMESTAMPTZ
                   USING created_at AT TIME ZONE 'UTC';
ALTER TABLE notifications ALTER COLUMN sent_at TYPE TIMESTAMPTZ
                   USING sent_at AT TIME ZONE 'UTC';

-- ---------- 9. NEW tables: inquiries & settlement (FR-08, FR-26) --------------
CREATE TABLE bill_inquiries (
                                id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                user_id          UUID          NOT NULL REFERENCES users (id),
                                biller_id        UUID          NOT NULL REFERENCES billers (id),
                                service_id       UUID          NOT NULL REFERENCES biller_services (id),
                                input_values     TEXT          NOT NULL,
                                principal_amount NUMERIC(12,2) NOT NULL,
                                fee_amount       NUMERIC(12,2) NOT NULL,
                                total_amount     NUMERIC(12,2) NOT NULL,
                                created_at       TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE TABLE settlement_reports (
                                    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                    biller_id       UUID  NOT NULL REFERENCES billers (id),
                                    settlement_date DATE  NOT NULL,
                                    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
                                    UNIQUE (biller_id, settlement_date)
);

CREATE TABLE settlement_discrepancies (
                                          id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                                          report_id      UUID        NOT NULL REFERENCES settlement_reports (id) ON DELETE CASCADE,
                                          reference_code VARCHAR(64) NOT NULL,
                                          kind           VARCHAR(30) NOT NULL
                                              CHECK (kind IN ('MISSING_ON_BILLER', 'MISSING_ON_PAYLINK',
                                                              'STATUS_MISMATCH', 'AMOUNT_MISMATCH')),
                                          details        TEXT,
                                          resolved       BOOLEAN     NOT NULL DEFAULT FALSE
);

-- ---------- 10. Re-create the FK constraints (fresh names) ---------------------
ALTER TABLE wallets ADD CONSTRAINT fk_wallets_user
    FOREIGN KEY (user_id) REFERENCES users (id);

ALTER TABLE holds ADD CONSTRAINT fk_holds_wallet
    FOREIGN KEY (wallet_id) REFERENCES wallets (id);

ALTER TABLE ledger_entries ADD CONSTRAINT fk_ledger_wallet
    FOREIGN KEY (wallet_id) REFERENCES wallets (id);
ALTER TABLE ledger_entries ADD CONSTRAINT fk_ledger_hold
    FOREIGN KEY (hold_id) REFERENCES holds (id);

ALTER TABLE payments ADD CONSTRAINT fk_payments_customer
    FOREIGN KEY (customer_id) REFERENCES users (id);
ALTER TABLE payments ADD CONSTRAINT fk_payments_agent
    FOREIGN KEY (agent_id) REFERENCES users (id);
ALTER TABLE payments ADD CONSTRAINT fk_payments_wallet
    FOREIGN KEY (wallet_id) REFERENCES wallets (id);
ALTER TABLE payments ADD CONSTRAINT fk_payments_biller
    FOREIGN KEY (biller_id) REFERENCES billers (id);
ALTER TABLE payments ADD CONSTRAINT fk_payments_service
    FOREIGN KEY (service_id) REFERENCES biller_services (id);

ALTER TABLE payment_status_transitions ADD CONSTRAINT fk_transitions_payment
    FOREIGN KEY (payment_id) REFERENCES payments (id);

ALTER TABLE idempotency_keys ADD CONSTRAINT fk_idem_user
    FOREIGN KEY (user_id) REFERENCES users (id);
ALTER TABLE idempotency_keys ADD CONSTRAINT fk_idem_payment
    FOREIGN KEY (payment_id) REFERENCES payments (id);

ALTER TABLE biller_services ADD CONSTRAINT fk_services_biller
    FOREIGN KEY (biller_id) REFERENCES billers (id);
ALTER TABLE input_fields ADD CONSTRAINT fk_input_service
    FOREIGN KEY (service_id) REFERENCES biller_services (id);
ALTER TABLE fee_rules ADD CONSTRAINT fk_fee_service
    FOREIGN KEY (service_id) REFERENCES biller_services (id);

ALTER TABLE notifications ADD CONSTRAINT fk_notifications_user
    FOREIGN KEY (user_id) REFERENCES users (id);
ALTER TABLE notifications ADD CONSTRAINT fk_notifications_payment
    FOREIGN KEY (payment_id) REFERENCES payments (id);