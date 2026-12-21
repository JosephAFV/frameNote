import { Injectable, OnModuleInit, OnModuleDestroy } from '@nestjs/common';
import { Pool } from 'pg';

@Injectable()
export class DbService implements OnModuleInit, OnModuleDestroy {
  readonly pool: Pool;

  constructor() {
    this.pool = new Pool({
      host: process.env.DB_HOST || 'postgres',
      port: Number(process.env.DB_PORT || 5432),
      database: process.env.DB_NAME || 'revisiones',
      user: process.env.DB_USERNAME || 'framenote',
      password: process.env.DB_PASSWORD || 'framenote_dev',
      max: 10,
    });
  }

  async onModuleInit(): Promise<void> {
    await this.pool.query(`
      CREATE TABLE IF NOT EXISTS annotation_records (
        id            varchar(255) PRIMARY KEY,
        version_id    varchar(255),
        author_id     varchar(255),
        timestamp_ms  bigint NOT NULL DEFAULT 0,
        x             double precision,
        y             double precision,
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
    `);
  }

  async onModuleDestroy(): Promise<void> {
    await this.pool.end();
  }
}
