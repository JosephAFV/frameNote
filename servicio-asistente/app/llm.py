import json
from typing import Any, Dict, List, Optional, Tuple
import httpx


def format_timestamp(ms: int) -> str:
    total_sec = max(0, int(ms or 0) // 1000)
    minutes, seconds = divmod(total_sec, 60)
    return f"{minutes:02d}:{seconds:02d}"


def build_heuristic_video_analysis(meta: Dict[str, Any], annotations: List[Dict[str, Any]], project_name: str = "") -> Dict[str, Any]:
    """Motor analítico determinístico en español: sirve como base técnica y respaldo si Ollama no está cargado."""
    base_title = (meta.get("videoTitle") or "Corte de video").strip()
    version_num = meta.get("version") or 1
    fmt = (meta.get("originalFormat") or "MP4").upper()
    codec = (meta.get("videoCodec") or "h264").lower()
    width = meta.get("width")
    height = meta.get("height")
    duration_sec = max(1.0, (meta.get("durationMs") or 10000) / 1000.0)
    size_mb = (meta.get("sizeBytes") or 0) / (1024 * 1024)
    bitrate_mbps = (size_mb * 8.0) / duration_sec if size_mb > 0 else 0.0
    notes = (meta.get("changeNotes") or "").strip()

    prefix = f"{project_name} · " if project_name else ""
    suggested_titles = [
        f"{prefix}{base_title} — Corte Oficial v{version_num}",
        f"{base_title} | Entrega Masterizada ({fmt}{' ' + str(height) + 'p' if height else ''})",
        f"{prefix}{base_title}: Versión {version_num} lista para aprobación",
    ]

    open_notes = [a for a in annotations if a.get("status") in ("PENDING", "REOPENED", "IN_PROGRESS")]
    resolved_notes = [a for a in annotations if a.get("status") == "RESOLVED"]

    desc_parts = [
        f"Entregable audiovisual «{base_title}» (versión {version_num}, duración {format_timestamp(meta.get('durationMs', 0))}, formato origen {fmt})."
    ]
    if notes:
        desc_parts.append(f"Cambios incorporados en esta versión: {notes}.")
    if open_notes:
        desc_parts.append(f"Actualmente registra {len(open_notes)} observaciones activas en revisión colaborativa.")
    else:
        desc_parts.append("Sin observaciones abiertas pendientes: versión candidata para aprobación final.")

    technical: List[str] = []
    if fmt in ("MOV", "MKV", "AVI"):
        technical.append(
            f"El archivo original se subió en contenedor {fmt}; exportar directamente en MP4 (H.264 + AAC con faststart) acelerará las futuras subidas."
        )
    if height and height < 1080:
        technical.append(
            f"La resolución detectada es {width}x{height}. Para entregas comerciales o YouTube se recomienda exportar en Full HD (1920x1080) o 4K."
        )
    elif height and height >= 1080:
        technical.append(f"Excelente resolución de entrega ({width}x{height}) apta para pantallas de alta densidad.")

    if bitrate_mbps > 25:
        technical.append(
            f"Tasa de bits elevada (~{bitrate_mbps:.1f} Mbps, {size_mb:.1f} MB). Usar CRF 20-22 en H.264/VP9 reducirá el consumo de cuota de tu espacio sin pérdida visual."
        )
    elif 0 < bitrate_mbps < 1.2 and (height or 1080) >= 1080:
        technical.append(
            f"Bitrate bajo (~{bitrate_mbps:.2f} Mbps) para alta definición; verifica que no aparezcan macrobloques en escenas con movimiento rápido."
        )
    if not technical:
        technical.append(
            f"Parámetros técnicos equilibrados ({fmt}/{codec.upper()}, {size_mb:.1f} MB, {format_timestamp(meta.get('durationMs', 0))}) para streaming fluido."
        )

    editorial: List[str] = []
    for item in open_notes[:6]:
        ts = format_timestamp(item.get("timestampMs", 0))
        author = item.get("authorName") or "Revisor"
        txt = (item.get("text") or "Revisión visual con trazo sobre el fotograma").strip()
        has_drawing = " (incluye marca gráfica en pantalla)" if item.get("geometryJson") else ""
        editorial.append(f"[{ts}] Atender nota de {author}: {txt}{has_drawing}.")

    if not editorial:
        if resolved_notes:
            editorial.append(
                f"Las {len(resolved_notes)} observaciones previas ya fueron resueltas. Realiza una verificación final de niveles de audio (-14 LUFS) antes de aprobar."
            )
        else:
            editorial.append(
                "Aún no hay observaciones del equipo. Se sugiere revisar gancho inicial en los primeros 5 segundos, niveles de voz y cierre/CTA."
            )

    return {
        "suggestedTitles": suggested_titles,
        "suggestedDescription": " ".join(desc_parts),
        "technicalImprovements": technical,
        "editorialImprovements": editorial,
        "stats": {
            "openAnnotations": len(open_notes),
            "resolvedAnnotations": len(resolved_notes),
            "originalFormat": fmt,
            "durationFormatted": format_timestamp(meta.get("durationMs", 0)),
        },
    }


def score_projects_for_recommendation(
    projects: List[Dict[str, Any]],
    summaries_by_project: Dict[str, Dict[str, Any]],
) -> List[Dict[str, Any]]:
    """Prioriza qué proyectos y videos debe atender o revisar primero el usuario."""
    ranked: List[Dict[str, Any]] = []
    for card in projects:
        # Soporta tanto ProjectCard anidado {"project": {...}, "role": ..., "overdue": ...} como objeto plano
        inner = card.get("project") if isinstance(card.get("project"), dict) else card
        status = inner.get("status") or "DRAFT"
        if status in ("APPROVED", "ARCHIVED"):
            continue
        pid = inner.get("id")
        summary = summaries_by_project.get(pid, {})
        open_count = int(summary.get("open", 0))
        in_progress = int(summary.get("inProgress", 0))
        overdue = bool(card.get("overdue", inner.get("overdue", False)))
        due_date = inner.get("dueDate")
        videos = summary.get("videos") or []

        score = 20
        reasons: List[str] = []
        if overdue:
            score += 55
            reasons.append("Fecha de entrega vencida")
        elif due_date:
            score += 20
            reasons.append(f"Entrega programada: {due_date}")

        if open_count > 0:
            score += min(40, open_count * 10)
            reasons.append(f"{open_count} observaciones pendientes por resolver")
        if in_progress > 0:
            score += min(15, in_progress * 5)
            reasons.append(f"{in_progress} correcciones en curso")
        if status == "IN_REVIEW" and open_count == 0 and len(videos) > 0:
            score += 25
            reasons.append("En revisión sin pendientes: listo para validar y aprobar")
        if status == "CHANGES_REQUESTED":
            score += 20
            reasons.append("El cliente/revisor solicitó cambios")
        if len(videos) == 0:
            score += 10
            reasons.append("Proyecto activo aún sin versiones de video publicadas")

        recommended_video = videos[0] if videos else None
        ranked.append(
            {
                "projectId": pid,
                "projectName": inner.get("name"),
                "client": inner.get("client"),
                "status": status,
                "role": card.get("role", inner.get("role")),
                "dueDate": due_date,
                "overdue": overdue,
                "priorityScore": min(100, score),
                "priorityLevel": "ALTA" if score >= 65 else ("MEDIA" if score >= 40 else "NORMAL"),
                "reasons": reasons or ["Seguimiento regular del proyecto"],
                "recommendedVideo": recommended_video,
                "deepLink": f"/versions/{recommended_video['versionId']}" if recommended_video else f"/projects/{pid}",
            }
        )

    ranked.sort(key=lambda item: item["priorityScore"], reverse=True)
    return ranked


class OllamaAssistantEngine:
    """Cliente asíncrono hacia Ollama (LLM local, p. ej. qwen2.5:1.5b o llama3.2:3b) con fallback resiliente."""

    def __init__(self, ollama_url: str, model: str, timeout_sec: float = 25.0) -> None:
        self.ollama_url = ollama_url.rstrip("/")
        self.model = model
        self.timeout_sec = timeout_sec

    async def check_status(self) -> Dict[str, Any]:
        try:
            async with httpx.AsyncClient(timeout=2.5) as client:
                resp = await client.get(f"{self.ollama_url}/api/tags")
                if resp.status_code == 200:
                    models = [m.get("name") for m in resp.json().get("models", [])]
                    return {"ollamaReachable": True, "configuredModel": self.model, "installedModels": models}
        except Exception:
            pass
        return {"ollamaReachable": False, "configuredModel": self.model, "installedModels": []}

    async def enhance_video_analysis(
        self,
        meta: Dict[str, Any],
        annotations: List[Dict[str, Any]],
        project_name: str = "",
    ) -> Tuple[str, Dict[str, Any]]:
        baseline = build_heuristic_video_analysis(meta, annotations, project_name)
        notes_text = "\n".join(
            f"- [{format_timestamp(a.get('timestampMs', 0))}] ({a.get('status')}): {a.get('text') or 'Marca gráfica en video'}"
            for a in annotations[:10]
        ) or "Sin observaciones registradas."

        prompt = (
            "Eres el asistente experto de postproducción de video de FrameNote. "
            "Responde ÚNICAMENTE con un objeto JSON válido en español con las claves exactas: "
            '"suggestedTitles" (lista de 3 títulos atractivos y profesionales), '
            '"suggestedDescription" (texto de 2 a 3 oraciones), '
            '"technicalImprovements" (lista de 2 a 3 mejoras técnicas concretas) y '
            '"editorialImprovements" (lista de 2 a 4 mejoras de contenido basadas en las observaciones).\n\n'
            f"Proyecto: {project_name or 'General'}\n"
            f"Título actual del video: {meta.get('videoTitle')}\n"
            f"Versión: {meta.get('version')} | Formato: {meta.get('originalFormat')} | "
            f"Resolución: {meta.get('width') or 'N/D'}x{meta.get('height') or 'N/D'} | "
            f"Duración: {format_timestamp(meta.get('durationMs', 0))}\n"
            f"Notas de cambio del editor: {meta.get('changeNotes') or 'Ninguna'}\n"
            f"Observaciones del equipo en línea de tiempo:\n{notes_text}"
        )

        try:
            async with httpx.AsyncClient(timeout=self.timeout_sec) as client:
                resp = await client.post(
                    f"{self.ollama_url}/api/generate",
                    json={
                        "model": self.model,
                        "prompt": prompt,
                        "format": "json",
                        "stream": False,
                        "options": {"temperature": 0.4, "num_predict": 450},
                    },
                )
                if resp.status_code == 200:
                    raw_response = resp.json().get("response", "")
                    parsed = json.loads(raw_response)
                    titles = parsed.get("suggestedTitles")
                    desc = parsed.get("suggestedDescription")
                    tech = parsed.get("technicalImprovements")
                    edit = parsed.get("editorialImprovements")
                    if isinstance(titles, list) and titles and isinstance(desc, str) and desc.strip():
                        return (
                            f"ollama:{self.model}",
                            {
                                "suggestedTitles": [str(t) for t in titles[:4]],
                                "suggestedDescription": desc.strip(),
                                "technicalImprovements": [str(x) for x in (tech or baseline["technicalImprovements"])[:4]],
                                "editorialImprovements": [str(x) for x in (edit or baseline["editorialImprovements"])[:5]],
                                "stats": baseline["stats"],
                            },
                        )
        except Exception:
            pass

        return ("heuristic-local", baseline)

    async def chat_reply(self, question: str, context_summary: str) -> Tuple[str, str]:
        prompt = (
            "Eres el asistente de IA local de FrameNote para productores y revisores de video. "
            "Responde en español de forma clara, breve y accionable (máximo 5 líneas) usando este contexto real:\n"
            f"{context_summary}\n\n"
            f"Pregunta del usuario: {question}"
        )
        try:
            async with httpx.AsyncClient(timeout=self.timeout_sec) as client:
                resp = await client.post(
                    f"{self.ollama_url}/api/generate",
                    json={
                        "model": self.model,
                        "prompt": prompt,
                        "stream": False,
                        "options": {"temperature": 0.4, "num_predict": 260},
                    },
                )
                if resp.status_code == 200:
                    answer = (resp.json().get("response") or "").strip()
                    if answer:
                        return (f"ollama:{self.model}", answer)
        except Exception:
            pass

        # Respuesta inteligente local si el contenedor Ollama aún no tiene el modelo descargado
        return (
            "heuristic-local",
            f"Basado en tus datos actuales en FrameNote ({context_summary}), te recomiendo priorizar primero las entregas con observaciones abiertas o fecha próxima, exportar en MP4 H.264 1080p y detallar siempre las notas de cambio al subir una nueva versión.",
        )
