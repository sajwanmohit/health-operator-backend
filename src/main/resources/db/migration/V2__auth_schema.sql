ALTER TABLE users ADD COLUMN IF NOT EXISTS first_name VARCHAR(100);
ALTER TABLE users ADD COLUMN IF NOT EXISTS last_name VARCHAR(100);
UPDATE users SET first_name = SPLIT_PART(full_name, ' ', 1), last_name = SUBSTRING(full_name FROM POSITION(' ' IN full_name) + 1) WHERE full_name IS NOT NULL AND first_name IS NULL;

CREATE TABLE IF NOT EXISTS refresh_tokens (
    id              UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id         UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token           VARCHAR(512) NOT NULL,
    expires_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    revoked         BOOLEAN DEFAULT FALSE,
    created_at      TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    CONSTRAINT uq_refresh_token UNIQUE (token)
);

CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user ON refresh_tokens(user_id);
CREATE INDEX IF NOT EXISTS idx_refresh_tokens_token ON refresh_tokens(token);

INSERT INTO roles (name, description, permissions) VALUES
    ('USER', 'Standard user with basic access', '["cluster:read","pod:read"]')
ON CONFLICT (name) DO NOTHING;

INSERT INTO users (username, email, password_hash, full_name, first_name, last_name, enabled)
SELECT 'admin', 'admin@example.com', '$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy', 'Admin User', 'Admin', 'User', TRUE
WHERE NOT EXISTS (SELECT 1 FROM users WHERE email = 'admin@example.com');

INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id FROM users u, roles r
WHERE u.email = 'admin@example.com' AND r.name = 'ADMIN'
AND NOT EXISTS (SELECT 1 FROM user_roles ur WHERE ur.user_id = (SELECT id FROM users WHERE email = 'admin@example.com') AND ur.role_id = (SELECT id FROM roles WHERE name = 'ADMIN'));
