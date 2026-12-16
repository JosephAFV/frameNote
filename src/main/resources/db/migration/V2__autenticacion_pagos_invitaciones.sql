-- Google, refresh tokens rotativos, restablecimiento de contraseña, invitaciones por correo y pagos.

ALTER TABLE account_records ADD COLUMN IF NOT EXISTS google_subject varchar(255);
ALTER TABLE account_records ADD COLUMN IF NOT EXISTS email_verified boolean NOT NULL DEFAULT false;
CREATE UNIQUE INDEX IF NOT EXISTS ux_account_google_subject ON account_records (google_subject);

ALTER TABLE workspace_records ADD COLUMN IF NOT EXISTS plan_expires_at timestamp(6) with time zone;
UPDATE workspace_records SET plan = 'FREE' WHERE plan IS NULL;

ALTER TABLE invitation_records ADD COLUMN IF NOT EXISTS email varchar(255);
ALTER TABLE invitation_records ADD COLUMN IF NOT EXISTS invited_by varchar(255);
ALTER TABLE invitation_records ADD COLUMN IF NOT EXISTS accepted_at timestamp(6) with time zone;

-- Los mensajes de notificación pueden incluir nombres de proyecto largos.
ALTER TABLE notification_records ALTER COLUMN message TYPE varchar(1000);
ALTER TABLE auditlog_records ALTER COLUMN action TYPE varchar(1000);

CREATE TABLE IF NOT EXISTS refreshtoken_records (
    id          varchar(255) PRIMARY KEY,
    account_id  varchar(255) NOT NULL,
    token_hash  varchar(255) NOT NULL UNIQUE,
    expires_at  timestamp(6) with time zone NOT NULL,
    revoked_at  timestamp(6) with time zone,
    replaced_by varchar(255),
    created_at  timestamp(6) with time zone
);

CREATE TABLE IF NOT EXISTS onetimetoken_records (
    id         varchar(255) PRIMARY KEY,
    account_id varchar(255) NOT NULL,
    purpose    varchar(255) NOT NULL,
    token_hash varchar(255) NOT NULL UNIQUE,
    expires_at timestamp(6) with time zone NOT NULL,
    used_at    timestamp(6) with time zone,
    created_at timestamp(6) with time zone
);

CREATE TABLE IF NOT EXISTS payment_records (
    id                varchar(255) PRIMARY KEY,
    workspace_id      varchar(255) NOT NULL,
    account_id        varchar(255) NOT NULL,
    plan              varchar(255) NOT NULL,
    amount_cents      integer NOT NULL,
    currency          varchar(255) NOT NULL,
    provider          varchar(255) NOT NULL,
    provider_order_id varchar(255),
    status            varchar(255) NOT NULL,
    created_at        timestamp(6) with time zone,
    completed_at      timestamp(6) with time zone
);

-- Índices para las consultas más frecuentes.
CREATE INDEX IF NOT EXISTS ix_membership_account ON membership_records (account_id);
CREATE INDEX IF NOT EXISTS ix_membership_workspace ON membership_records (workspace_id, account_id);
CREATE INDEX IF NOT EXISTS ix_project_workspace ON project_records (workspace_id);
CREATE INDEX IF NOT EXISTS ix_projectmember_project ON projectmember_records (project_id, account_id);
CREATE INDEX IF NOT EXISTS ix_projectmember_account ON projectmember_records (account_id);
CREATE INDEX IF NOT EXISTS ix_video_project ON video_records (project_id);
CREATE INDEX IF NOT EXISTS ix_videoversion_video ON videoversion_records (video_id);
CREATE INDEX IF NOT EXISTS ix_videoversion_status ON videoversion_records (status);
CREATE INDEX IF NOT EXISTS ix_annotation_version ON annotation_records (version_id);
CREATE INDEX IF NOT EXISTS ix_comment_annotation ON comment_records (annotation_id);
CREATE INDEX IF NOT EXISTS ix_notification_recipient ON notification_records (recipient_id, created_at);
CREATE INDEX IF NOT EXISTS ix_auditlog_project ON auditlog_records (project_id, created_at);
CREATE INDEX IF NOT EXISTS ix_invitation_project ON invitation_records (project_id);
CREATE INDEX IF NOT EXISTS ix_invitation_token ON invitation_records (token_hash);
CREATE INDEX IF NOT EXISTS ix_refreshtoken_account ON refreshtoken_records (account_id);
CREATE INDEX IF NOT EXISTS ix_onetimetoken_account ON onetimetoken_records (account_id);
CREATE INDEX IF NOT EXISTS ix_payment_workspace ON payment_records (workspace_id, created_at);
CREATE INDEX IF NOT EXISTS ix_workspace_plan_expiry ON workspace_records (plan, plan_expires_at);
