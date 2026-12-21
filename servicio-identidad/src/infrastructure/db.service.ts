import { Injectable, OnModuleInit, OnModuleDestroy } from '@nestjs/common';
import { Pool } from 'pg';

@Injectable()
export class DbService implements OnModuleInit, OnModuleDestroy {
  readonly pool: Pool;

  constructor() {
    this.pool = new Pool({
      host: process.env.DB_HOST || 'postgres',
      port: Number(process.env.DB_PORT || 5432),
      database: process.env.DB_NAME || 'identidad',
      user: process.env.DB_USERNAME || 'framenote',
      password: process.env.DB_PASSWORD || 'framenote_dev',
      max: 15,
    });
  }

  async onModuleInit(): Promise<void> {
    await this.pool.query(`
      CREATE TABLE IF NOT EXISTS account_records (
        id             varchar(255) PRIMARY KEY,
        email          varchar(255) UNIQUE,
        password_hash  varchar(255),
        name           varchar(255),
        google_subject varchar(255),
        email_verified boolean NOT NULL DEFAULT false,
        created_at     timestamp(6) with time zone
      );
      CREATE UNIQUE INDEX IF NOT EXISTS ux_account_google_subject ON account_records (google_subject);
      CREATE TABLE IF NOT EXISTS refreshtoken_records (
        id          varchar(255) PRIMARY KEY,
        account_id  varchar(255) NOT NULL,
        token_hash  varchar(255) NOT NULL UNIQUE,
        expires_at  timestamp(6) with time zone NOT NULL,
        revoked_at  timestamp(6) with time zone,
        replaced_by varchar(255),
        created_at  timestamp(6) with time zone
      );
      CREATE INDEX IF NOT EXISTS ix_refreshtoken_account ON refreshtoken_records (account_id);
      CREATE TABLE IF NOT EXISTS onetimetoken_records (
        id         varchar(255) PRIMARY KEY,
        account_id varchar(255) NOT NULL,
        purpose    varchar(255) NOT NULL,
        token_hash varchar(255) NOT NULL UNIQUE,
        expires_at timestamp(6) with time zone NOT NULL,
        used_at    timestamp(6) with time zone,
        created_at timestamp(6) with time zone
      );
      CREATE INDEX IF NOT EXISTS ix_onetimetoken_account ON onetimetoken_records (account_id);
    `);
  }

  async onModuleDestroy(): Promise<void> {
    await this.pool.end();
  }
}
