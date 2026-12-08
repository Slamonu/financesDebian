-- #105: each user's own theme (INV-ID-6). Existing users follow the phone or PC setting until they choose one.
ALTER TABLE users
    ADD COLUMN theme_preference VARCHAR(10) DEFAULT 'SYSTEM' NOT NULL;
ALTER TABLE users
    ADD CONSTRAINT ck_users_theme_preference CHECK (theme_preference IN ('SYSTEM', 'LIGHT', 'DARK'));
