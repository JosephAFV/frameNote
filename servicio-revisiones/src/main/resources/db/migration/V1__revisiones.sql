-- Base de datos del servicio de revisiones. IF NOT EXISTS permite aplicarlo sobre tablas copiadas del monolito.

CREATE TABLE IF NOT EXISTS annotation_records (
    id            varchar(255) PRIMARY KEY,
    version_id    varchar(255),
    author_id     varchar(255),
    timestamp_ms  bigint NOT NULL DEFAULT 0,
    x             float(53),
    y             float(53),
    text          varchar(4000),
    geometry_json text,
    status        varchar(255),
    created_at    timestamp(6) with time zone
);

CREATE TABLE IF NOT EXISTS comment_records (
    id            varchar(255) PRIMARY KEY,
    annotation_id varchar(255),
    author_id     varchar(255),
    text          varchar(4000),
    created_at    timestamp(6) with time zone
);

CREATE INDEX IF NOT EXISTS ix_annotation_version ON annotation_records (version_id);
CREATE INDEX IF NOT EXISTS ix_comment_annotation ON comment_records (annotation_id);
