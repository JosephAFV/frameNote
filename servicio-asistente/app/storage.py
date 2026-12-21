import json
import sqlite3
import uuid
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List


class AssistantHistoryStore:
    """Persistencia autónoma en SQLite para historial de análisis y recomendaciones generadas por el asistente IA."""

    def __init__(self, db_path: str) -> None:
        self.db_path = db_path
        if db_path != ":memory:":
            try:
                Path(db_path).parent.mkdir(parents=True, exist_ok=True)
                self._persistent_conn = None
                self._init_schema()
                # Verifica permiso de escritura real (algunos volúmenes Docker montan /data como root)
                test_conn = sqlite3.connect(self.db_path)
                test_conn.execute("PRAGMA user_version = 1")
                test_conn.close()
                return
            except (OSError, sqlite3.OperationalError):
                self.db_path = "/tmp/assistant.db"
                Path(self.db_path).parent.mkdir(parents=True, exist_ok=True)
        self._persistent_conn = sqlite3.connect(":memory:", check_same_thread=False) if self.db_path == ":memory:" else None
        self._init_schema()

    def _connect(self) -> sqlite3.Connection:
        if self._persistent_conn is not None:
            return self._persistent_conn
        return sqlite3.connect(self.db_path)

    def _init_schema(self) -> None:
        conn = self._connect()
        try:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS analysis_history (
                    id TEXT PRIMARY KEY,
                    account_id TEXT NOT NULL,
                    target_type TEXT NOT NULL,
                    target_id TEXT NOT NULL,
                    engine TEXT NOT NULL,
                    payload_json TEXT NOT NULL,
                    created_at TEXT NOT NULL
                )
                """
            )
            conn.execute(
                "CREATE INDEX IF NOT EXISTS idx_history_account_created ON analysis_history(account_id, created_at DESC)"
            )
            conn.commit()
        finally:
            if self._persistent_conn is None:
                conn.close()

    def save(self, account_id: str, target_type: str, target_id: str, engine: str, payload: Dict[str, Any]) -> Dict[str, Any]:
        record_id = str(uuid.uuid4())
        created_at = datetime.now(timezone.utc).isoformat()
        conn = self._connect()
        try:
            conn.execute(
                """
                INSERT INTO analysis_history (id, account_id, target_type, target_id, engine, payload_json, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                (record_id, account_id, target_type, target_id, engine, json.dumps(payload, ensure_ascii=False), created_at),
            )
            conn.commit()
        finally:
            if self._persistent_conn is None:
                conn.close()
        return {"id": record_id, "createdAt": created_at, "engine": engine, **payload}

    def list_by_account(self, account_id: str, limit: int = 20) -> List[Dict[str, Any]]:
        conn = self._connect()
        try:
            rows = conn.execute(
                """
                SELECT id, target_type, target_id, engine, payload_json, created_at
                FROM analysis_history
                WHERE account_id = ?
                ORDER BY created_at DESC
                LIMIT ?
                """,
                (account_id, limit),
            ).fetchall()
            result: List[Dict[str, Any]] = []
            for row in rows:
                result.append(
                    {
                        "id": row[0],
                        "targetType": row[1],
                        "targetId": row[2],
                        "engine": row[3],
                        "analysis": json.loads(row[4]),
                        "createdAt": row[5],
                    }
                )
            return result
        finally:
            if self._persistent_conn is None:
                conn.close()

    def ping(self) -> bool:
        conn = self._connect()
        try:
            conn.execute("SELECT 1").fetchone()
            return True
        finally:
            if self._persistent_conn is None:
                conn.close()
