-- Difficulties (N/H/M) that have Warcraft Logs parses for deep-link buttons
ALTER TABLE warcraft_logs_data
    ADD COLUMN IF NOT EXISTS available_difficulties VARCHAR(64);
