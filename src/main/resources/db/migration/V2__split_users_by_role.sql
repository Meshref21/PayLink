-- Split users into role-specific tables (docs/user-model-design.md §1).
CREATE TABLE customers (
    user_id              UUID PRIMARY KEY REFERENCES users (id),
    daily_limit_override NUMERIC(12,2)
);

CREATE TABLE agents (
    user_id         UUID PRIMARY KEY REFERENCES users (id),
    agent_code      VARCHAR(64)   NOT NULL UNIQUE,
    commission_rate NUMERIC(5,4)  NOT NULL DEFAULT 0.40
);

CREATE TABLE admins (
    user_id     UUID PRIMARY KEY REFERENCES users (id),
    admin_level VARCHAR(16)
);

CREATE TABLE support_employees (
    user_id    UUID PRIMARY KEY REFERENCES users (id),
    department VARCHAR(64)
);

-- Move existing money-holding users into their role tables (staff stay in users only).
INSERT INTO customers (user_id)
SELECT id FROM users WHERE role = 'CUSTOMER';
INSERT INTO agents (user_id, agent_code)
SELECT id, 'AG-' || LEFT(REPLACE(CAST(id AS VARCHAR(36)), '-', ''), 8)
FROM users WHERE role = 'AGENT';
INSERT INTO admins (user_id)
SELECT id FROM users WHERE role = 'ADMIN';
INSERT INTO support_employees (user_id)
SELECT id FROM users WHERE role = 'SUPPORT';
