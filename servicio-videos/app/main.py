import os
import tempfile
import time
import uuid
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional

import httpx
from fastapi import FastAPI, File, Form, Header, HTTPException, Request, UploadFile
from fastapi.responses import JSONResponse, StreamingResponse
from pydantic import BaseModel

from app.db import get_conn, init_schema
from app.formats import FORMATS, detect_format, store_and_normalize
from app.signer import MediaUrlSigner

INTERNAL_TOKEN = os.getenv("INTERNAL_TOKEN", "dev-only-internal-token-0123456789")
ESPACIOS_URL = os.getenv("ESPACIOS_URL", "http://servicio-espacios:8082").rstrip("/")
NOTIFICACIONES_URL = os.getenv("NOTIFICACIONES_URL", "http://servicio-notificaciones:8086").rstrip("/")
MEDIA_DIR = Path(os.getenv("MEDIA_DIR", "/media"))
MEDIA_LINK_TTL_SEC = int(os.getenv("MEDIA_LINK_TTL_SEC", "3600"))
MAX_CHANGE_NOTES = 1000
MAX_NAME_LENGTH = 120

signer = MediaUrlSigner(INTERNAL_TOKEN)


@asynccontextmanager
async def lifespan(_: FastAPI):
    MEDIA_DIR.mkdir(parents=True, exist_ok=True)
    init_schema()
    yield


app = FastAPI(
    title="FrameNote · Servicio de Videos (Python FastAPI + FFmpeg)",
    version="2.0.0",
    openapi_url="/v3/api-docs",
    lifespan=lifespan,
)


@app.exception_handler(HTTPException)
async def http_exception_handler(_: Request, exc: HTTPException):
    detail = exc.detail if isinstance(exc.detail, str) else "Error en la solicitud"
    return JSONResponse(status_code=exc.status_code, content={"error": detail})


def _require_account(x_account_id: Optional[str]) -> str:
    if not x_account_id or not x_account_id.strip():
        raise HTTPException(status_code=401, detail="No autenticado")
    return x_account_id.strip()


def _require_internal(x_internal_token: Optional[str]) -> None:
    if not x_internal_token or x_internal_token != INTERNAL_TOKEN:
        raise HTTPException(status_code=401, detail="Token interno inválido")


def _iso(val: Any) -> Optional[str]:
    if val is None:
        return None
    if isinstance(val, datetime):
        if val.tzinfo is None:
            val = val.replace(tzinfo=timezone.utc)
        return val.isoformat().replace("+00:00", "Z")
    return str(val)


def _video_view(row: Dict[str, Any]) -> Dict[str, Any]:
    return {
        "id": row["id"],
        "projectId": row["project_id"],
        "title": row["title"],
        "status": row["status"],
        "createdAt": _iso(row["created_at"]),
    }


def _version_view(row: Dict[str, Any]) -> Dict[str, Any]:
    return {
        "id": row["id"],
        "videoId": row["video_id"],
        "version": int(row["version"]),
        "durationMs": int(row["duration_ms"]),
        "sizeBytes": int(row["size_bytes"]),
        "status": row["status"],
        "storageKey": row["storage_key"],
        "storagePurged": bool(row["storage_purged"]) if row["storage_purged"] is not None else False,
        "changeNotes": row.get("change_notes"),
        "originalFormat": row.get("original_format") or "MP4",
        "mimeType": row.get("mime_type") or "video/mp4",
        "videoCodec": row.get("video_codec"),
        "width": row.get("width"),
        "height": row.get("height"),
        "createdAt": _iso(row["created_at"]),
    }


def _espacios_request(method: str, path: str, params: Optional[dict] = None, json_body: Optional[dict] = None) -> Any:
    url = f"{ESPACIOS_URL}{path}"
    with httpx.Client(timeout=15.0) as client:
        res = client.request(
            method,
            url,
            params=params,
            json=json_body,
            headers={"X-Internal-Token": INTERNAL_TOKEN},
        )
    if res.status_code >= 400:
        msg = f"Error de espacios ({res.status_code})"
        try:
            body = res.json()
            msg = body.get("error") or body.get("message") or msg
        except Exception:
            pass
        raise HTTPException(status_code=res.status_code, detail=msg)
    if not res.content:
        return None
    try:
        return res.json()
    except Exception:
        return None


def _project_context(project_id: str, account_id: str) -> Dict[str, Any]:
    return _espacios_request("GET", f"/internal/projects/{project_id}/context", params={"accountId": account_id})


def _require_editor(ctx: Dict[str, Any]) -> None:
    if ctx.get("role") not in ("OWNER", "EDITOR"):
        raise HTTPException(status_code=403, detail="No tienes permiso para esta acción")
    if not ctx.get("editable"):
        raise HTTPException(status_code=400, detail="El proyecto no admite cambios en su estado actual")


def _record_audit(project_id: str, actor_id: str, action: str) -> None:
    try:
        _espacios_request("POST", f"/internal/projects/{project_id}/audit", json_body={"actorId": actor_id, "action": action})
    except Exception:
        pass


def _notify(recipient_ids: List[str], message: str, link: str) -> None:
    distinct = list(dict.fromkeys([r for r in recipient_ids if r]))
    if not distinct:
        return
    try:
        with httpx.Client(timeout=5.0) as client:
            client.post(
                f"{NOTIFICACIONES_URL}/internal/notifications",
                json={"recipientIds": distinct, "message": message, "link": link},
                headers={"X-Internal-Token": INTERNAL_TOKEN},
            )
    except Exception:
        pass


def _active_video(cur, video_id: str) -> Dict[str, Any]:
    cur.execute("SELECT * FROM video_records WHERE id = %s", (video_id,))
    row = cur.fetchone()
    if not row or row["status"] == "DELETED":
        raise HTTPException(status_code=404, detail="Recurso no encontrado")
    return row


def _active_version(cur, version_id: str) -> Dict[str, Any]:
    cur.execute("SELECT * FROM videoversion_records WHERE id = %s", (version_id,))
    row = cur.fetchone()
    if not row or row["status"] == "DELETED":
        raise HTTPException(status_code=404, detail="Recurso no encontrado")
    return row


class VideoCreateRequest(BaseModel):
    title: str


@app.get("/actuator/health")
def health():
    with get_conn() as conn:
        with conn.cursor() as cur:
            cur.execute("SELECT 1")
    return {"status": "UP", "service": "servicio-videos", "runtime": "Python 3.12 (FastAPI + FFmpeg)"}


@app.get("/api/videos/formats")
def supported_formats():
    return FORMATS


@app.post("/api/projects/{pid}/videos")
def create_video(pid: str, req: VideoCreateRequest, x_account_id: Optional[str] = Header(default=None)):
    actor = _require_account(x_account_id)
    ctx = _project_context(pid, actor)
    _require_editor(ctx)
    title = (req.title or "").strip()
    if not title or len(title) > MAX_NAME_LENGTH:
        raise HTTPException(status_code=400, detail=f"Título inválido: entre 1 y {MAX_NAME_LENGTH} caracteres")
    vid = str(uuid.uuid4())
    now = datetime.now(timezone.utc)
    with get_conn() as conn:
        with conn.cursor() as cur:
            cur.execute(
                "INSERT INTO video_records (id, project_id, title, status, created_at) VALUES (%s, %s, %s, 'ACTIVE', %s) RETURNING *",
                (vid, pid, title, now),
            )
            row = cur.fetchone()
        conn.commit()
    _record_audit(pid, actor, f"VIDEO_CREATED:{vid}")
    return _video_view(row)


@app.get("/api/projects/{pid}/videos")
def list_videos(pid: str, x_account_id: Optional[str] = Header(default=None)):
    actor = _require_account(x_account_id)
    _project_context(pid, actor)
    with get_conn() as conn:
        with conn.cursor() as cur:
            cur.execute(
                "SELECT * FROM video_records WHERE project_id = %s AND status <> 'DELETED' ORDER BY created_at ASC",
                (pid,),
            )
            rows = cur.fetchall()
    return [_video_view(r) for r in rows]


@app.get("/api/videos/{vid}")
def get_video(vid: str, x_account_id: Optional[str] = Header(default=None)):
    actor = _require_account(x_account_id)
    with get_conn() as conn:
        with conn.cursor() as cur:
            row = _active_video(cur, vid)
    _project_context(row["project_id"], actor)
    return _video_view(row)


@app.get("/api/videos/{vid}/versions")
def list_versions(vid: str, x_account_id: Optional[str] = Header(default=None)):
    actor = _require_account(x_account_id)
    with get_conn() as conn:
        with conn.cursor() as cur:
            video = _active_video(cur, vid)
            _project_context(video["project_id"], actor)
            cur.execute(
                "SELECT * FROM videoversion_records WHERE video_id = %s AND status <> 'DELETED' ORDER BY version DESC",
                (vid,),
            )
            rows = cur.fetchall()
    return [_version_view(r) for r in rows]


@app.post("/api/videos/{vid}/upload")
async def upload_version(
    vid: str,
    file: UploadFile = File(...),
    durationMs: Optional[int] = Form(default=None),
    changeNotes: Optional[str] = Form(default=None),
    x_account_id: Optional[str] = Header(default=None),
):
    actor = _require_account(x_account_id)
    with get_conn() as conn:
        with conn.cursor() as cur:
            video = _active_video(cur, vid)
    ctx = _project_context(video["project_id"], actor)
    _require_editor(ctx)

    notes: Optional[str] = None
    if changeNotes is not None and changeNotes.strip():
        if len(changeNotes.strip()) > MAX_CHANGE_NOTES:
            raise HTTPException(status_code=400, detail=f"Las notas de cambio no pueden superar {MAX_CHANGE_NOTES} caracteres")
        notes = changeNotes.strip()

    tmp_fd, tmp_name = tempfile.mkstemp(prefix="fn_upload_", dir=str(MEDIA_DIR))
    os.close(tmp_fd)
    tmp_path = Path(tmp_name)
    total_bytes = 0
    header = bytearray()
    try:
        with tmp_path.open("wb") as out:
            while True:
                chunk = await file.read(1024 * 1024)
                if not chunk:
                    break
                if len(header) < 4096:
                    header.extend(chunk[: 4096 - len(header)])
                out.write(chunk)
                total_bytes += len(chunk)

        if total_bytes <= 0:
            raise HTTPException(status_code=400, detail="Selecciona un archivo de video (MP4, WEBM, MOV, MKV, AVI)")

        fmt = detect_format(bytes(header))
        if not fmt:
            raise HTTPException(status_code=400, detail="Formato de video no soportado. Formatos admitidos: MP4, WEBM, MOV, MKV, AVI")

        _espacios_request(
            "POST",
            f"/internal/projects/{video['project_id']}/storage/reserve",
            json_body={"accountId": actor, "bytes": total_bytes},
        )
        base_id = str(uuid.uuid4())
        try:
            stored_key, mime_type, probed = store_and_normalize(tmp_path, MEDIA_DIR, base_id, fmt)
        except Exception:
            _espacios_request("POST", f"/internal/projects/{video['project_id']}/storage/release", json_body={"bytes": total_bytes})
            raise HTTPException(status_code=400, detail="No se pudo guardar o procesar el video. Intenta de nuevo.")

        resolved_duration = probed.get("durationMs")
        if resolved_duration and resolved_duration > 0:
            final_duration = int(resolved_duration)
        elif durationMs and durationMs > 0:
            final_duration = int(durationMs)
        else:
            (MEDIA_DIR / stored_key).unlink(missing_ok=True)
            _espacios_request("POST", f"/internal/projects/{video['project_id']}/storage/release", json_body={"bytes": total_bytes})
            raise HTTPException(status_code=400, detail="No se pudo determinar la duración del video")

        version_id = str(uuid.uuid4())
        now = datetime.now(timezone.utc)
        try:
            with get_conn() as conn:
                with conn.cursor() as cur:
                    cur.execute("SELECT COALESCE(MAX(version), 0) AS max_v FROM videoversion_records WHERE video_id = %s", (vid,))
                    number = int(cur.fetchone()["max_v"]) + 1
                    cur.execute(
                        """
                        INSERT INTO videoversion_records
                          (id, video_id, version, duration_ms, size_bytes, status, storage_key, storage_purged,
                           created_at, change_notes, original_format, mime_type, video_codec, width, height)
                        VALUES (%s, %s, %s, %s, %s, 'AVAILABLE', %s, false, %s, %s, %s, %s, %s, %s, %s)
                        RETURNING *
                        """,
                        (
                            version_id,
                            vid,
                            number,
                            final_duration,
                            total_bytes,
                            stored_key,
                            now,
                            notes,
                            fmt["code"],
                            mime_type,
                            probed.get("videoCodec"),
                            probed.get("width"),
                            probed.get("height"),
                        ),
                    )
                    row = cur.fetchone()
                conn.commit()
        except Exception:
            (MEDIA_DIR / stored_key).unlink(missing_ok=True)
            _espacios_request("POST", f"/internal/projects/{video['project_id']}/storage/release", json_body={"bytes": total_bytes})
            raise

        _record_audit(video["project_id"], actor, f"VERSION_UPLOADED:{version_id}:v{number}:{fmt['code']}")
        team = [m["accountId"] for m in (ctx.get("members") or []) if m.get("accountId") and m.get("accountId") != actor]
        suffix = "" if not notes else f": {notes if len(notes) <= 120 else notes[:117] + '…'}"
        _notify(team, f"Nueva versión {number} ({fmt['code']}) de «{video['title']}» lista para revisar{suffix}", f"/versions/{version_id}")
        return _version_view(row)
    finally:
        if tmp_path.exists():
            tmp_path.unlink(missing_ok=True)


@app.get("/api/versions/{vid}")
def get_version(vid: str, x_account_id: Optional[str] = Header(default=None)):
    actor = _require_account(x_account_id)
    with get_conn() as conn:
        with conn.cursor() as cur:
            ver = _active_version(cur, vid)
            video = _active_video(cur, ver["video_id"])
    _project_context(video["project_id"], actor)
    return _version_view(ver)


@app.get("/api/versions/{vid}/stream")
def stream_link(vid: str, x_account_id: Optional[str] = Header(default=None)):
    actor = _require_account(x_account_id)
    with get_conn() as conn:
        with conn.cursor() as cur:
            ver = _active_version(cur, vid)
            video = _active_video(cur, ver["video_id"])
    _project_context(video["project_id"], actor)
    if ver["status"] != "AVAILABLE":
        raise HTTPException(status_code=400, detail="Video no disponible")
    exp_sec = int(time.time()) + MEDIA_LINK_TTL_SEC
    sig = signer.sign(ver["id"], exp_sec)
    expires_iso = datetime.fromtimestamp(exp_sec, tz=timezone.utc).isoformat().replace("+00:00", "Z")
    return {
        "url": f"/api/media/{ver['id']}?exp={exp_sec}&sig={sig}",
        "expiresAt": expires_iso,
        "mimeType": ver.get("mime_type") or "video/mp4",
        "originalFormat": ver.get("original_format") or "MP4",
    }


@app.get("/api/media/{version_id}")
def serve_media(version_id: str, exp: int, sig: str, request: Request):
    if not signer.verify(version_id, exp, sig):
        raise HTTPException(status_code=403, detail="Enlace de video vencido o inválido")
    with get_conn() as conn:
        with conn.cursor() as cur:
            cur.execute("SELECT storage_key, mime_type, status FROM videoversion_records WHERE id = %s", (version_id,))
            ver = cur.fetchone()
    if not ver or ver["status"] != "AVAILABLE" or not ver["storage_key"]:
        raise HTTPException(status_code=404, detail="Recurso no encontrado")
    file_path = MEDIA_DIR / ver["storage_key"]
    if not file_path.exists():
        raise HTTPException(status_code=404, detail="Archivo multimedia no encontrado")

    file_size = file_path.stat().st_size
    mime_type = ver["mime_type"] or "video/mp4"
    range_header = request.headers.get("range")
    start = 0
    end = file_size - 1
    status_code = 200

    if range_header and range_header.startswith("bytes="):
        parts = range_header.replace("bytes=", "").split("-", 1)
        try:
            if parts[0]:
                start = int(parts[0])
            if len(parts) > 1 and parts[1]:
                end = min(int(parts[1]), file_size - 1)
            if start > end or start >= file_size:
                return JSONResponse(status_code=416, content={"error": "Range Not Satisfiable"})
            status_code = 206
        except ValueError:
            start, end, status_code = 0, file_size - 1, 200

    content_length = end - start + 1

    def iter_file():
        with file_path.open("rb") as f:
            f.seek(start)
            remaining = content_length
            while remaining > 0:
                chunk = f.read(min(65536, remaining))
                if not chunk:
                    break
                remaining -= len(chunk)
                yield chunk

    headers = {
        "Accept-Ranges": "bytes",
        "Content-Length": str(content_length),
        "Cache-Control": "private, max-age=3600",
    }
    if status_code == 206:
        headers["Content-Range"] = f"bytes {start}-{end}/{file_size}"

    return StreamingResponse(iter_file(), status_code=status_code, media_type=mime_type, headers=headers)


@app.delete("/api/videos/{vid}")
def delete_video(vid: str, x_account_id: Optional[str] = Header(default=None)):
    actor = _require_account(x_account_id)
    with get_conn() as conn:
        with conn.cursor() as cur:
            video = _active_video(cur, vid)
            ctx = _project_context(video["project_id"], actor)
            _require_editor(ctx)
            cur.execute("UPDATE videoversion_records SET status = 'DELETED' WHERE video_id = %s", (vid,))
            cur.execute("UPDATE video_records SET status = 'DELETED' WHERE id = %s", (vid,))
        conn.commit()
    _record_audit(video["project_id"], actor, f"VIDEO_DELETED:{vid}")
    return {"deleted": True}


@app.delete("/api/versions/{vid}")
def delete_version(vid: str, x_account_id: Optional[str] = Header(default=None)):
    actor = _require_account(x_account_id)
    with get_conn() as conn:
        with conn.cursor() as cur:
            ver = _active_version(cur, vid)
            cur.execute("SELECT * FROM video_records WHERE id = %s", (ver["video_id"],))
            video = cur.fetchone()
            if not video:
                raise HTTPException(status_code=404, detail="Recurso no encontrado")
            ctx = _project_context(video["project_id"], actor)
            _require_editor(ctx)
            cur.execute("UPDATE videoversion_records SET status = 'DELETED' WHERE id = %s", (vid,))
        conn.commit()
    _record_audit(video["project_id"], actor, f"VERSION_DELETED:{vid}")
    return {"deleted": True}


# ==================== API INTERNA ====================


@app.get("/internal/versions/{vid}/context")
def internal_version_context(vid: str, accountId: str, x_internal_token: Optional[str] = Header(default=None)):
    _require_internal(x_internal_token)
    with get_conn() as conn:
        with conn.cursor() as cur:
            ver = _active_version(cur, vid)
            video = _active_video(cur, ver["video_id"])
            ctx = _project_context(video["project_id"], accountId)
            cur.execute(
                "SELECT id FROM videoversion_records WHERE video_id = %s AND status <> 'DELETED' ORDER BY version DESC LIMIT 1",
                (video["id"],),
            )
            latest_row = cur.fetchone()
            latest = latest_row is not None and latest_row["id"] == ver["id"]
    return {
        "id": ver["id"],
        "videoId": video["id"],
        "projectId": video["project_id"],
        "version": int(ver["version"]),
        "durationMs": int(ver["duration_ms"]),
        "status": ver["status"],
        "latest": latest,
        "editable": bool(ctx.get("editable")),
        "role": ctx.get("role"),
    }


@app.get("/internal/versions/{vid}/metadata")
def internal_version_metadata(vid: str, accountId: str, x_internal_token: Optional[str] = Header(default=None)):
    _require_internal(x_internal_token)
    with get_conn() as conn:
        with conn.cursor() as cur:
            ver = _active_version(cur, vid)
            video = _active_video(cur, ver["video_id"])
    _project_context(video["project_id"], accountId)
    return {
        "versionId": ver["id"],
        "videoId": video["id"],
        "projectId": video["project_id"],
        "videoTitle": video["title"],
        "version": int(ver["version"]),
        "durationMs": int(ver["duration_ms"]),
        "sizeBytes": int(ver["size_bytes"]),
        "originalFormat": ver.get("original_format") or "MP4",
        "mimeType": ver.get("mime_type") or "video/mp4",
        "videoCodec": ver.get("video_codec"),
        "width": ver.get("width"),
        "height": ver.get("height"),
        "changeNotes": ver.get("change_notes"),
    }


@app.get("/internal/projects/{pid}/latest-versions")
def internal_latest_versions(pid: str, x_internal_token: Optional[str] = Header(default=None)):
    _require_internal(x_internal_token)
    result = []
    with get_conn() as conn:
        with conn.cursor() as cur:
            cur.execute("SELECT id, title FROM video_records WHERE project_id = %s AND status <> 'DELETED'", (pid,))
            vids = cur.fetchall()
            for v in vids:
                cur.execute(
                    """
                    SELECT id, version FROM videoversion_records
                    WHERE video_id = %s AND status = 'AVAILABLE'
                    ORDER BY version DESC LIMIT 1
                    """,
                    (v["id"],),
                )
                latest = cur.fetchone()
                if latest:
                    result.append(
                        {
                            "videoId": v["id"],
                            "videoTitle": v["title"],
                            "versionId": latest["id"],
                            "version": int(latest["version"]),
                        }
                    )
    return result


@app.get("/internal/projects/{pid}/available-version")
def internal_available_version(pid: str, x_internal_token: Optional[str] = Header(default=None)):
    _require_internal(x_internal_token)
    with get_conn() as conn:
        with conn.cursor() as cur:
            cur.execute(
                """
                SELECT 1 FROM videoversion_records vv
                JOIN video_records v ON v.id = vv.video_id
                WHERE v.project_id = %s AND v.status <> 'DELETED' AND vv.status = 'AVAILABLE'
                LIMIT 1
                """,
                (pid,),
            )
            found = cur.fetchone() is not None
    return {"available": found}


@app.post("/internal/projects/{pid}/remove-content")
def internal_remove_content(pid: str, x_internal_token: Optional[str] = Header(default=None)):
    _require_internal(x_internal_token)
    with get_conn() as conn:
        with conn.cursor() as cur:
            cur.execute("SELECT id FROM video_records WHERE project_id = %s AND status <> 'DELETED'", (pid,))
            vids = [r["id"] for r in cur.fetchall()]
            if vids:
                cur.execute("UPDATE videoversion_records SET status = 'DELETED' WHERE video_id = ANY(%s)", (vids,))
                cur.execute("UPDATE video_records SET status = 'DELETED' WHERE id = ANY(%s)", (vids,))
        conn.commit()
    return {"videos": len(vids)}
