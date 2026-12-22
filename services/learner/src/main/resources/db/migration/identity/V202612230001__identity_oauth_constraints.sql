ALTER TABLE identity.oauth_accounts
    ALTER COLUMN issuer SET NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uk_oauth_issuer_subject
    ON identity.oauth_accounts (issuer, provider_subject);

DROP INDEX IF EXISTS identity.uk_oauth_provider_subject;