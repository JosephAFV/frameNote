#!/bin/sh
# Prepara una base de datos por microservicio en el mismo servidor PostgreSQL.
# Si existe la base del monolito (framenote), copia a cada servicio sus propias tablas la primera vez.
# Es idempotente: una base que ya tiene tablas no se toca. Flyway de cada servicio completa el esquema.
set -eu

HOST=postgres
USER_NAME="${DB_USERNAME:-framenote}"
export PGPASSWORD="${DB_PASSWORD:-framenote_dev}"
LEGACY=framenote

q() { psql -h "$HOST" -U "$USER_NAME" -d "$1" -tAc "$2"; }

until pg_isready -h "$HOST" -U "$USER_NAME" -q; do sleep 1; done

legacy_exists=$(q postgres "SELECT 1 FROM pg_database WHERE datname = '$LEGACY'")

migrate() {
  db="$1"; shift
  if [ -z "$(q postgres "SELECT 1 FROM pg_database WHERE datname = '$db'")" ]; then
    echo "Creando base $db"
    q postgres "CREATE DATABASE $db OWNER \"$USER_NAME\""
  fi
  [ "$legacy_exists" = "1" ] || return 0
  if [ "$(q "$db" "SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public'")" != "0" ]; then
    echo "Base $db ya inicializada"
    return 0
  fi
  tables=""
  for table in "$@"; do
    if [ "$(q "$LEGACY" "SELECT to_regclass('public.$table') IS NOT NULL")" = "t" ]; then
      tables="$tables -t public.$table"
    fi
  done
  [ -n "$tables" ] || return 0
  echo "Copiando a $db:$tables"
  # shellcheck disable=SC2086
  pg_dump -h "$HOST" -U "$USER_NAME" -d "$LEGACY" --no-owner --no-privileges $tables \
    | psql -h "$HOST" -U "$USER_NAME" -d "$db" -q -v ON_ERROR_STOP=1
}

migrate identidad account_records refreshtoken_records onetimetoken_records
migrate espacios workspace_records membership_records project_records projectmember_records invitation_records auditlog_records
migrate videos video_records videoversion_records
migrate revisiones annotation_records comment_records
migrate pagos payment_records
migrate notificaciones notification_records
echo "Bases de datos listas"
