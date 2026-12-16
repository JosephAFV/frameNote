-- Esquema de la versión 0.1 (antes generado por Hibernate). IF NOT EXISTS permite aplicarlo
-- tanto en una base nueva como en una creada por la versión anterior.

CREATE TABLE IF NOT EXISTS account_records (
    id            varchar(255) PRIMARY KEY,
    email         varchar(255) UNIQUE,
    password_hash varchar(255),
    name          varchar(255),
    created_at    timestamp(6) with time zone
);

CREATE TABLE IF NOT EXISTS workspace_records (
    id             varchar(255) PRIMARY KEY,
    owner_id       varchar(255),
    name           varchar(255),
    plan           varchar(255),
    max_bytes      bigint NOT NULL DEFAULT 0,
    used_bytes     bigint NOT NULL DEFAULT 0,
    reserved_bytes bigint NOT NULL DEFAULT 0,
    max_projects   integer NOT NULL DEFAULT 0,
    created_at     timestamp(6) with time zone
);

CREATE TABLE IF NOT EXISTS membership_records (
    id           varchar(255) PRIMARY KEY,
    workspace_id varchar(255),
    account_id   varchar(255),
    role         varchar(255),
    created_at   timestamp(6) with time zone
);

CREATE TABLE IF NOT EXISTS project_records (
    id           varchar(255) PRIMARY KEY,
    workspace_id varchar(255),
    name         varchar(255),
    status       varchar(255),
    created_at   timestamp(6) with time zone
);

CREATE TABLE IF NOT EXISTS projectmember_records (
    id         varchar(255) PRIMARY KEY,
    project_id varchar(255),
    account_id varchar(255),
    role       varchar(255),
    created_at timestamp(6) with time zone
);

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

CREATE TABLE IF NOT EXISTS notification_records (
    id           varchar(255) PRIMARY KEY,
    recipient_id varchar(255),
    message      varchar(255),
    read_flag    boolean NOT NULL DEFAULT false,
    created_at   timestamp(6) with time zone
);

CREATE TABLE IF NOT EXISTS auditlog_records (
    id         varchar(255) PRIMARY KEY,
    actor_id   varchar(255),
    project_id varchar(255),
    action     varchar(255),
    created_at timestamp(6) with time zone
);

CREATE TABLE IF NOT EXISTS invitation_records (
    id         varchar(255) PRIMARY KEY,
    project_id varchar(255),
    token_hash varchar(255),
    role       varchar(255),
    expires_at timestamp(6) with time zone,
    revoked    boolean NOT NULL DEFAULT false,
    created_at timestamp(6) with time zone
);

-- geometry_json pudo crearse como varchar(255) en versiones anteriores.
ALTER TABLE annotation_records ALTER COLUMN geometry_json TYPE text;
