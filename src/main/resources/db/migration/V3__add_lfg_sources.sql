-- Multi-source LFG: CSV of discovery sources (e.g. WOWPROGRESS,RAIDERIO)
ALTER TABLE character_info
    ADD COLUMN IF NOT EXISTS sources VARCHAR(64);

UPDATE character_info
SET sources = COALESCE(source, 'WOWPROGRESS')
WHERE sources IS NULL;
