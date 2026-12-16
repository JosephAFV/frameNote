-- Base de datos del servicio de pagos. IF NOT EXISTS permite aplicarlo sobre tablas copiadas del monolito.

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

CREATE INDEX IF NOT EXISTS ix_payment_workspace ON payment_records (workspace_id, created_at);
CREATE INDEX IF NOT EXISTS ix_payment_status ON payment_records (status);
