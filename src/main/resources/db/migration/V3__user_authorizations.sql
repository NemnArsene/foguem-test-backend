ALTER TABLE authorizations
    ADD COLUMN IF NOT EXISTS id UUID DEFAULT gen_random_uuid(),
    ADD COLUMN IF NOT EXISTS auth_key VARCHAR(100),
    ADD COLUMN IF NOT EXISTS label VARCHAR(150),
    ADD COLUMN IF NOT EXISTS enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT now();

UPDATE authorizations
SET id = COALESCE(id, gen_random_uuid()),
    auth_key = COALESCE(auth_key, LOWER(action) || '_' || LOWER(resource)),
    label = COALESCE(label, INITCAP(LOWER(resource)) || ' ' || INITCAP(LOWER(action)) || ' ' || INITCAP(LOWER(resource))),
    updated_at = COALESCE(updated_at, created_at);

ALTER TABLE authorizations
    ALTER COLUMN id SET NOT NULL,
    ALTER COLUMN auth_key SET NOT NULL,
    ALTER COLUMN label SET NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uk_authorizations_id ON authorizations (id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_authorizations_key ON authorizations (auth_key);

CREATE TABLE IF NOT EXISTS user_authorizations (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    authorization_code VARCHAR(100) NOT NULL REFERENCES authorizations(code) ON DELETE CASCADE,
    granted BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, authorization_code)
);
