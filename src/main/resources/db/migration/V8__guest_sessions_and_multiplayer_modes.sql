-- Guests need a distinct identity for game ownership and WebSocket delivery, but no
-- login credentials. PostgreSQL's unique username constraint permits multiple NULLs.
ALTER TABLE users
    ALTER COLUMN username DROP NOT NULL,
    ALTER COLUMN password_hash DROP NOT NULL,
    ADD CONSTRAINT users_credentials_together
        CHECK ((username IS NULL) = (password_hash IS NULL));

-- All existing human matches were rated, including any still in progress.
ALTER TABLE games ADD COLUMN pvp_mode VARCHAR(16);
UPDATE games SET pvp_mode = 'RANKED' WHERE opponent_type = 'HUMAN_VS_HUMAN';
ALTER TABLE games ADD CONSTRAINT games_pvp_mode CHECK (
    (opponent_type = 'HUMAN_VS_HUMAN') = (pvp_mode IS NOT NULL)
    AND pvp_mode IN ('QUICK_PLAY', 'RANKED')
);
