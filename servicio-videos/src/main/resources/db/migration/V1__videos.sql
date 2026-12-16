-- Base de datos del servicio de videos. IF NOT EXISTS permite aplicarlo sobre tablas copiadas del monolito.

CREATE TABLE IF NOT EXISTS video_records (
    id         varchar(255) PRIMARY KEY,
    project_id varchar(255),
    title      varchar(255),
    status     varchar(255),
    created_at timestamp(6) with time zone
);

CREATE TABLE IF NOT EXISTS videoversion_records (
    id             varchar(255) PRIMARY KEY,
    video_id       varchar(255),
    version        integer NOT NULL DEFAULT 0,
    duration_ms    bigint NOT NULL DEFAULT 0,
    size_bytes     bigint NOT NULL DEFAULT 0,
    status         varchar(255),
    storage_key    varchar(255),
    storage_purged boolean,
    created_at     timestamp(6) with time zone
);

CREATE INDEX IF NOT EXISTS ix_video_project ON video_records (project_id);
CREATE INDEX IF NOT EXISTS ix_videoversion_video ON videoversion_records (video_id);
CREATE INDEX IF NOT EXISTS ix_videoversion_status ON videoversion_records (status);
