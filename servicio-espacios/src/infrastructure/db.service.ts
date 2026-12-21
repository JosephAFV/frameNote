import { Injectable, OnModuleInit, OnModuleDestroy } from '@nestjs/common';
import { Pool } from 'pg';

@Injectable()
export class DbService implements OnModuleInit, OnModuleDestroy {
  readonly pool: Pool;

  constructor() {
    this.pool = new Pool({
      host: process.env.DB_HOST || 'postgres',
      port: Number(process.env.DB_PORT || 5432),
      database: process.env.DB_NAME || 'espacios',
      user: process.env.DB_USERNAME || 'framenote',
      password: process.env.DB_PASSWORD || 'framenote_dev',
      max: 15,
    });
  }

  async onModuleInit(): Promise<void> {
    await this.pool.query(`
      CREATE TABLE IF NOT EXISTS workspace_records (
        id              varchar(255) PRIMARY KEY,
        owner_id        varchar(255),
        name            varchar(255),
        plan            varchar(255),
        max_bytes       bigint NOT NULL DEFAULT 0,
        used_bytes      bigint NOT NULL DEFAULT 0,
        reserved_bytes  bigint NOT NULL DEFAULT 0,
        max_projects    integer NOT NULL DEFAULT 0,
        plan_expires_at timestamp(6) with time zone,
        created_at      timestamp(6) with time zone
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
        created_at   timestamp(6) with time zone,
        client       varchar(255),
        description  varchar(1000),
        due_date     date
      );
      ALTER TABLE project_records ADD COLUMN IF NOT EXISTS client varchar(255);
      ALTER TABLE project_records ADD COLUMN IF NOT EXISTS description varchar(1000);
      ALTER TABLE project_records ADD COLUMN IF NOT EXISTS due_date date;
      CREATE TABLE IF NOT EXISTS projectmember_records (
        id         varchar(255) PRIMARY KEY,
        project_id varchar(255),
        account_id varchar(255),
        role       varchar(255),
        created_at timestamp(6) with time zone
      );
      CREATE TABLE IF NOT EXISTS invitation_records (
        id          varchar(255) PRIMARY KEY,
        project_id  varchar(255),
        token_hash  varchar(255),
        role        varchar(255),
        email       varchar(255),
        invited_by  varchar(255),
        expires_at  timestamp(6) with time zone,
        accepted_at timestamp(6) with time zone,
        revoked     boolean NOT NULL DEFAULT false,
        created_at  timestamp(6) with time zone
      );
      CREATE TABLE IF NOT EXISTS auditlog_records (
        id         varchar(255) PRIMARY KEY,
        actor_id   varchar(255),
        project_id varchar(255),
        action     varchar(1000),
        created_at timestamp(6) with time zone
      );
      CREATE TABLE IF NOT EXISTS planextension_records (
        id           varchar(255) PRIMARY KEY,
        workspace_id varchar(255) NOT NULL,
        plan         varchar(255) NOT NULL,
        applied_at   timestamp(6) with time zone
      );
      CREATE INDEX IF NOT EXISTS ix_membership_account ON membership_records (account_id);
      CREATE INDEX IF NOT EXISTS ix_membership_workspace ON membership_records (workspace_id, account_id);
      CREATE INDEX IF NOT EXISTS ix_project_workspace ON project_records (workspace_id);
      CREATE INDEX IF NOT EXISTS ix_projectmember_project ON projectmember_records (project_id, account_id);
      CREATE INDEX IF NOT EXISTS ix_projectmember_account ON projectmember_records (account_id);
      CREATE INDEX IF NOT EXISTS ix_auditlog_project ON auditlog_records (project_id, created_at);
      CREATE INDEX IF NOT EXISTS ix_invitation_project ON invitation_records (project_id);
      CREATE INDEX IF NOT EXISTS ix_invitation_token ON invitation_records (token_hash);
    `);
  }

  async onModuleDestroy(): Promise<void> {
    await this.pool.end();
  }
}
