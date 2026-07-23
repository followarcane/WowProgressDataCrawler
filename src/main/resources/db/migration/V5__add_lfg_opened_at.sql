-- When the character opened / was first seen looking for a guild
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS lfg_opened_at TIMESTAMPTZ;
