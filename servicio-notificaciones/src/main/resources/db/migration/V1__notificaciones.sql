-- Base de datos del servicio de notificaciones.

CREATE TABLE IF NOT EXISTS notification_records (
    id           varchar(255) PRIMARY KEY,
    recipient_id varchar(255),
    message      varchar(1000),
    read_flag    boolean NOT NULL DEFAULT false,
    created_at   timestamp(6) with time zone
);
CREATE INDEX IF NOT EXISTS ix_notification_recipient ON notification_records (recipient_id, created_at);
