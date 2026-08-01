-- Soft-archive LFG profiles: keep rows when they leave the feed
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS lfg_active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS last_seen_at TIMESTAMPTZ;
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS lfg_closed_at TIMESTAMPTZ;

-- Existing rows were the live snapshot
UPDATE character_info SET lfg_active = TRUE WHERE lfg_active IS DISTINCT FROM TRUE;
UPDATE character_info SET last_seen_at = COALESCE(last_seen_at, lfg_opened_at, NOW()) WHERE last_seen_at IS NULL;
