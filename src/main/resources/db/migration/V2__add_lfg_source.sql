-- Additive column for LFG discovery source (bot embed "Source: …")
-- Safe on existing rows: default WOWPROGRESS
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS source VARCHAR(32) DEFAULT 'WOWPROGRESS';

UPDATE character_info SET source = 'WOWPROGRESS' WHERE source IS NULL;
