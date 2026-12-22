ALTER TABLE identity.oauth_accounts
    ADD COLUMN issuer VARCHAR(512);

ALTER TABLE identity.oauth_accounts
    ADD CONSTRAINT chk_oauth_issuer_not_blank
        CHECK (
            issuer IS NULL
                OR length(trim(issuer)) > 0
            );

CREATE UNIQUE INDEX uk_oauth_issuer_subject
    ON identity.oauth_accounts(issuer, provider_subject)
    WHERE issuer IS NOT NULL;
