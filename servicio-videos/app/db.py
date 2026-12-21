import os
from contextlib import contextmanager
from typing import Iterator

import psycopg
from psycopg.rows import dict_row


def get_dsn() -> str:
    host = os.getenv("DB_HOST", "postgres")
    port = os.getenv("DB_PORT", "5432")
    name = os.getenv("DB_NAME", "videos")
    user = os.getenv("DB_USERNAME", "framenote")
    password = os.getenv("DB_PASSWORD", "framenote_dev")
    return f"host={host} port={port} dbname={name} user={user} password={password}"


@contextmanager
def get_conn() -> Iterator[psycopg.Connection]:
    conn = psycopg.connect(get_dsn(), row_factory=dict_row)
    try:
        yield conn
    finally:
        conn.close()


def init_schema() -> None:
    with get_conn() as conn:
        with conn.cursor() as cur:
            cur.execute(
                """
                CREATE TABLE IF NOT EXISTS video_records (
                    id         varchar(255) PRIMARY KEY,
                    project_id varchar(255),
                    title      varchar(255),
                    status     varchar(255),
                    created_at timestamp(6) with time zone
                );
                CREATE TABLE IF NOT EXISTS videoversion_records (
                    id              varchar(255) PRIMARY KEY,
                    video_id        varchar(255),
                    version         integer NOT NULL DEFAULT 0,
                    duration_ms     bigint NOT NULL DEFAULT 0,
                    size_bytes      bigint NOT NULL DEFAULT 0,
                    status          varchar(255),
                    storage_key     varchar(255),
                    storage_purged  boolean,
                    created_at      timestamp(6) with time zone,
                    change_notes    varchar(1000),
                    original_format varchar(16) NOT NULL DEFAULT 'MP4',
                    mime_type       varchar(64) NOT NULL DEFAULT 'video/mp4',
                    video_codec     varchar(32),
                    width           integer,
                    height          integer
                );
                ALTER TABLE videoversion_records ADD COLUMN IF NOT EXISTS change_notes varchar(1000);
                ALTER TABLE videoversion_records ADD COLUMN IF NOT EXISTS original_format varchar(16) NOT NULL DEFAULT 'MP4';
                ALTER TABLE videoversion_records ADD COLUMN IF NOT EXISTS mime_type varchar(64) NOT NULL DEFAULT 'video/mp4';
                ALTER TABLE videoversion_records ADD COLUMN IF NOT EXISTS video_codec varchar(32);
                ALTER TABLE videoversion_records ADD COLUMN IF NOT EXISTS width integer;
                ALTER TABLE videoversion_records ADD COLUMN IF NOT EXISTS height integer;
                CREATE INDEX IF NOT EXISTS ix_video_project ON video_records (project_id);
                CREATE INDEX IF NOT EXISTS ix_videoversion_video ON videoversion_records (video_id);
                CREATE INDEX IF NOT EXISTS ix_videoversion_status ON videoversion_records (status);
                """
            )
        conn.commit()
