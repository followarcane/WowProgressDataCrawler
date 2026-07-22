-- Equipped item level separate from WP ranking/score (browse iLevel)
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS item_level VARCHAR(32);
