-- Current-season Raider.IO Mythic+ overall score (from mythic_plus_scores_by_season)
ALTER TABLE raider_io_data
    ADD COLUMN IF NOT EXISTS mythic_plus_score DOUBLE PRECISION;
