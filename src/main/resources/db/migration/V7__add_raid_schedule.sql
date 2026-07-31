-- Raider.IO LFG raid schedule / commitment fields
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS schedule_timezone VARCHAR(64);
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS schedule_type VARCHAR(32);
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS schedule_days TEXT;
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS commitment_days_min INTEGER;
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS commitment_days_max INTEGER;
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS commitment_hours_min INTEGER;
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS commitment_hours_max INTEGER;
