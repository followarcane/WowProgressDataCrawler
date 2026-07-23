-- Baseline schema (PostgreSQL). Idempotent for empty DBs.
-- Existing nonempty DBs: Flyway baseline-on-migrate skips this and applies V2+.

CREATE TABLE IF NOT EXISTS raider_io_data (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(255),
    race            VARCHAR(255),
    character_class VARCHAR(255),
    active_spec_name VARCHAR(255),
    active_spec_role VARCHAR(255),
    gender          VARCHAR(255),
    faction         VARCHAR(255),
    achievement_points INT,
    honorable_kills INT,
    thumbnail_url   VARCHAR(255),
    region          VARCHAR(255),
    realm           VARCHAR(255),
    last_crawled_at VARCHAR(255),
    profile_url     VARCHAR(255),
    profile_banner  VARCHAR(255),
    raid_progressions_json TEXT
);

CREATE TABLE IF NOT EXISTS warcraft_logs_data (
    id                        BIGSERIAL PRIMARY KEY,
    zone_name                 VARCHAR(255),
    metric                    VARCHAR(255),
    difficulty                VARCHAR(255),
    best_performance_average  DOUBLE PRECISION
);

CREATE TABLE IF NOT EXISTS character_info (
    id                     BIGSERIAL PRIMARY KEY,
    name                   VARCHAR(255),
    guild                  VARCHAR(255),
    region                 VARCHAR(255),
    realm                  VARCHAR(255),
    ranking                VARCHAR(255),
    commentary             VARCHAR(2000),
    languages              VARCHAR(255),
    is_russian             BOOLEAN NOT NULL DEFAULT FALSE,
    raider_io_data_id      BIGINT REFERENCES raider_io_data (id),
    warcraft_logs_data_id  BIGINT REFERENCES warcraft_logs_data (id)
);

CREATE TABLE IF NOT EXISTS raid_progression (
    id                 BIGSERIAL PRIMARY KEY,
    raid_name          VARCHAR(255),
    summary            VARCHAR(255),
    character_info_id  BIGINT REFERENCES character_info (id)
);

CREATE TABLE IF NOT EXISTS boss_rank (
    id                 BIGSERIAL PRIMARY KEY,
    encounter_name     VARCHAR(255),
    rank_percent       DOUBLE PRECISION,
    character_info_id  BIGINT REFERENCES character_info (id)
);

CREATE TABLE IF NOT EXISTS users (
    id          BIGSERIAL PRIMARY KEY,
    username    VARCHAR(255) UNIQUE NOT NULL,
    password    VARCHAR(255) NOT NULL,
    role        VARCHAR(255) NOT NULL,
    email       VARCHAR(255),
    enabled     BOOLEAN DEFAULT TRUE,
    created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
