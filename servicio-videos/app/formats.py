import json
import shutil
import subprocess
from pathlib import Path
from typing import Any, Dict, List, Optional, Tuple

FORMATS: List[Dict[str, Any]] = [
    {
        "code": "MP4",
        "extension": ".mp4",
        "mimeType": "video/mp4",
        "browserNative": True,
        "description": "MPEG-4 Part 14 (H.264/AAC)",
    },
    {
        "code": "WEBM",
        "extension": ".webm",
        "mimeType": "video/webm",
        "browserNative": True,
        "description": "WebM (VP8/VP9/AV1)",
    },
    {
        "code": "MOV",
        "extension": ".mov",
        "mimeType": "video/quicktime",
        "browserNative": False,
        "description": "Apple QuickTime Movie",
    },
    {
        "code": "MKV",
        "extension": ".mkv",
        "mimeType": "video/x-matroska",
        "browserNative": False,
        "description": "Matroska Multimedia Container",
    },
    {
        "code": "AVI",
        "extension": ".avi",
        "mimeType": "video/x-msvideo",
        "browserNative": False,
        "description": "Audio Video Interleave",
    },
]

FORMAT_BY_CODE = {f["code"]: f for f in FORMATS}


def detect_format(header: bytes) -> Optional[Dict[str, Any]]:
    """Valida magic bytes de contenedores MP4, WEBM, MOV, MKV y AVI."""
    if not header or len(header) < 12:
        return None
    # ISO BMFF: bytes 4..8 == b'ftyp'
    if header[4:8] == b"ftyp":
        major = header[8:12]
        if major == b"qt  ":
            return FORMAT_BY_CODE["MOV"]
        return FORMAT_BY_CODE["MP4"]
    # EBML (Matroska / WebM): 0x1A 0x45 0xDF 0xA3
    if header[:4] == b"\x1a\x45\xdf\xa3":
        if b"webm" in header[:4096].lower():
            return FORMAT_BY_CODE["WEBM"]
        return FORMAT_BY_CODE["MKV"]
    # RIFF....AVI
    if header[:4] == b"RIFF" and header[8:12] == b"AVI ":
        return FORMAT_BY_CODE["AVI"]
    return None


def probe_media(path: Path) -> Dict[str, Any]:
    """Ejecuta ffprobe para obtener duración (ms), códec de video, ancho y alto."""
    if not shutil.which("ffprobe"):
        return {}
    try:
        proc = subprocess.run(
            [
                "ffprobe",
                "-v",
                "quiet",
                "-print_format",
                "json",
                "-show_format",
                "-show_streams",
                str(path),
            ],
            capture_output=True,
            text=True,
            timeout=30,
            check=False,
        )
        if proc.returncode != 0 or not proc.stdout:
            return {}
        data = json.loads(proc.stdout)
        duration_ms: Optional[int] = None
        fmt_dur = (data.get("format") or {}).get("duration")
        if fmt_dur is not None:
            try:
                val = int(float(fmt_dur) * 1000)
                if val > 0:
                    duration_ms = val
            except ValueError:
                pass
        codec: Optional[str] = None
        width: Optional[int] = None
        height: Optional[int] = None
        for stream in data.get("streams") or []:
            if stream.get("codec_type") == "video":
                codec = stream.get("codec_name")
                w = stream.get("width")
                h = stream.get("height")
                width = int(w) if w else None
                height = int(h) if h else None
                if duration_ms is None and stream.get("duration"):
                    try:
                        val = int(float(stream["duration"]) * 1000)
                        if val > 0:
                            duration_ms = val
                    except ValueError:
                        pass
                break
        return {
            "durationMs": duration_ms,
            "videoCodec": codec,
            "width": width,
            "height": height,
        }
    except Exception:
        return {}


def store_and_normalize(
    tmp_path: Path, media_dir: Path, base_id: str, fmt: Dict[str, Any]
) -> Tuple[str, str, Dict[str, Any]]:
    """Guarda el video en media_dir; si no es nativo web (MOV/MKV/AVI) lo normaliza a MP4 H.264/AAC con FFmpeg."""
    media_dir.mkdir(parents=True, exist_ok=True)
    probed = probe_media(tmp_path)

    if not fmt["browserNative"] and shutil.which("ffmpeg"):
        target_key = f"{base_id}.mp4"
        target_path = media_dir / target_key
        try:
            proc = subprocess.run(
                [
                    "ffmpeg",
                    "-y",
                    "-i",
                    str(tmp_path),
                    "-c:v",
                    "libx264",
                    "-preset",
                    "veryfast",
                    "-crf",
                    "23",
                    "-c:a",
                    "aac",
                    "-movflags",
                    "+faststart",
                    str(target_path),
                ],
                capture_output=True,
                timeout=300,
                check=False,
            )
            if proc.returncode == 0 and target_path.exists() and target_path.stat().st_size > 0:
                norm_probe = probe_media(target_path)
                merged = {
                    "durationMs": norm_probe.get("durationMs") or probed.get("durationMs"),
                    "videoCodec": norm_probe.get("videoCodec") or "h264",
                    "width": norm_probe.get("width") or probed.get("width"),
                    "height": norm_probe.get("height") or probed.get("height"),
                }
                return target_key, "video/mp4", merged
            if target_path.exists():
                target_path.unlink(missing_ok=True)
        except Exception:
            if target_path.exists():
                target_path.unlink(missing_ok=True)

    target_key = f"{base_id}{fmt['extension']}"
    target_path = media_dir / target_key
    shutil.move(str(tmp_path), str(target_path))
    return target_key, fmt["mimeType"], probed
