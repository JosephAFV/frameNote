import json
from typing import Any, Dict, List, Tuple
import httpx


def format_timestamp(ms: int) -> str:
    total_sec = max(0, int(ms or 0) // 1000)
    minutes, seconds = divmod(total_sec, 60)
    return f"{minutes:02d}:{seconds:02d}"


def build_heuristic_video_analysis(
    meta: Dict[str, Any],
    annotations: List[Dict[str, Any]],
    project_name: str = "",
) -> Dict[str, Any]:
    """Motor analítico determinístico en español: respaldo instantáneo si no hay OPENAI_API_KEY configurada."""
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
        f"{prefix}{base_title} — Entrega Oficial v{version_num}",
        f"{base_title} | Master Final ({fmt}{' ' + str(height) + 'p' if height else ''})",
        f"{prefix}{base_title}: Versión {version_num} lista para publicación",
    ]

    open_notes = [a for a in annotations if a.get("status") in ("PENDING", "REOPENED", "IN_PROGRESS")]
    resolved_notes = [a for a in annotations if a.get("status") == "RESOLVED"]

    desc_parts = [
        f"Entregable audiovisual «{base_title}» (versión {version_num}, duración {format_timestamp(meta.get('durationMs', 0))}, formato {fmt})."
    ]
    if notes:
        desc_parts.append(f"Actualizaciones incluidas: {notes}.")
    if open_notes:
        desc_parts.append(f"Registra {len(open_notes)} observaciones activas en revisión.")
    else:
        desc_parts.append("Todas las revisiones han sido completadas: listo para descarga y publicación.")

    technical: List[str] = []
    if fmt in ("MOV", "MKV", "AVI"):
        technical.append(
            f"El archivo original se subió en {fmt}; exportar en MP4 (H.264 + AAC con faststart) reduce tiempos de carga y garantiza máxima compatibilidad."
        )
    if height and height < 1080:
        technical.append(
            f"Resolución detectada {width}x{height}. Para publicación comercial se recomienda exportar en Full HD (1920x1080) o 4K."
        )
    elif height and height >= 1080:
        technical.append(f"Resolución óptima ({width}x{height}) para publicación en web y redes.")
    if bitrate_mbps > 25:
        technical.append(
            f"Bitrate alto (~{bitrate_mbps:.1f} Mbps). Usar CRF 20-22 en H.264 ahorra espacio sin pérdida perceptible."
        )
    if not technical:
        technical.append(
            f"Parámetros técnicos equilibrados ({fmt}/{codec.upper()}, {size_mb:.1f} MB) para streaming y descarga rápida."
        )

    editorial: List[str] = []
    for item in open_notes[:6]:
        ts = format_timestamp(item.get("timestampMs", 0))
        author = item.get("authorName") or "Revisor"
        txt = (item.get("text") or "Revisión visual con trazo sobre el fotograma").strip()
        editorial.append(f"[{ts}] Atender nota de {author}: {txt}.")

    if not editorial:
        if resolved_notes:
            editorial.append(
                f"Las {len(resolved_notes)} observaciones fueron resueltas. Verifica niveles finales de audio (-14 LUFS) y miniatura antes de publicar."
            )
        else:
            editorial.append(
                "Sin observaciones pendientes. Revisa el gancho inicial de los primeros 5 segundos y añade subtítulos para mejorar retención."
            )

    clean_tag = "".join(ch for ch in (project_name or base_title) if ch.isalnum())[:20] or "Video"
    hashtags = [f"#{clean_tag}", "#ProduccionAudiovisual", "#VideoMarketing", "#FrameNote"]

    return {
        "suggestedTitles": suggested_titles,
        "suggestedDescription": " ".join(desc_parts),
        "suggestedHashtags": hashtags,
        "technicalImprovements": technical,
        "editorialImprovements": editorial,
        "readyForRelease": len(open_notes) == 0,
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
            reasons.append("Revisiones completadas: listo para aprobar y descargar")
        if status == "CHANGES_REQUESTED":
            score += 20
            reasons.append("Se solicitaron cambios en el corte")
        if len(videos) == 0:
            score += 10
            reasons.append("Proyecto activo aún sin versiones de video")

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


class OpenAiAssistantEngine:
    """Cliente asíncrono hacia OpenAI Chat Completions (gpt-4o-mini-2024-07-18) con respaldo heurístico."""

    def __init__(self, api_key: str, model: str = "gpt-4o-mini-2024-07-18", timeout_sec: float = 20.0) -> None:
        self.api_key = (api_key or "").strip()
        self.model = (model or "gpt-4o-mini-2024-07-18").strip()
        self.timeout_sec = timeout_sec
        self.endpoint = "https://api.openai.com/v1/chat/completions"

    async def check_status(self) -> Dict[str, Any]:
        return {
            "provider": "openai" if self.api_key else "heuristic-local",
            "aiConnected": bool(self.api_key),
            "configuredModel": self.model,
        }

    async def enhance_video_analysis(
        self,
        meta: Dict[str, Any],
        annotations: List[Dict[str, Any]],
        project_name: str = "",
    ) -> Tuple[str, Dict[str, Any]]:
        baseline = build_heuristic_video_analysis(meta, annotations, project_name)
        if not self.api_key:
            return ("heuristic-local", baseline)

        notes_text = "\n".join(
            f"- [{format_timestamp(a.get('timestampMs', 0))}] ({a.get('status')}): {a.get('text') or 'Marca gráfica en video'}"
            for a in annotations[:12]
        ) or "Sin observaciones pendientes (revisiones completadas)."

        system_msg = (
            "Eres el asistente experto de producción y publicación de video de FrameNote. "
            "Responde ÚNICAMENTE con un objeto JSON válido en español con estas claves exactas: "
            '"suggestedTitles" (lista de 3 títulos atractivos y profesionales), '
            '"suggestedDescription" (descripción lista para publicar de 2 a 3 oraciones), '
            '"suggestedHashtags" (lista de 4 a 6 hashtags relevantes empezando con #), '
            '"technicalImprovements" (lista de 2 a 3 recomendaciones técnicas claras) y '
            '"editorialImprovements" (lista de 2 a 4 acciones concretas de contenido/edición).'
        )
        user_msg = (
            f"Proyecto: {project_name or 'General'}\n"
            f"Video: {meta.get('videoTitle')} (v{meta.get('version')})\n"
            f"Formato: {meta.get('originalFormat')} | Códec: {meta.get('videoCodec') or 'N/D'} | "
            f"Resolución: {meta.get('width') or 'N/D'}x{meta.get('height') or 'N/D'} | "
            f"Duración: {format_timestamp(meta.get('durationMs', 0))}\n"
            f"Notas de cambio: {meta.get('changeNotes') or 'Ninguna'}\n"
            f"Observaciones del equipo:\n{notes_text}"
        )

        try:
            async with httpx.AsyncClient(timeout=self.timeout_sec) as client:
                resp = await client.post(
                    self.endpoint,
                    headers={
                        "Authorization": f"Bearer {self.api_key}",
                        "Content-Type": "application/json",
                    },
                    json={
                        "model": self.model,
                        "response_format": {"type": "json_object"},
                        "temperature": 0.45,
                        "max_tokens": 550,
                        "messages": [
                            {"role": "system", "content": system_msg},
                            {"role": "user", "content": user_msg},
                        ],
                    },
                )
                if resp.status_code == 200:
                    content = resp.json()["choices"][0]["message"]["content"]
                    parsed = json.loads(content)
                    titles = parsed.get("suggestedTitles")
                    desc = parsed.get("suggestedDescription")
                    if isinstance(titles, list) and titles and isinstance(desc, str) and desc.strip():
                        return (
                            f"openai:{self.model}",
                            {
                                "suggestedTitles": [str(t) for t in titles[:4]],
                                "suggestedDescription": desc.strip(),
                                "suggestedHashtags": [
                                    str(h) for h in (parsed.get("suggestedHashtags") or baseline["suggestedHashtags"])[:6]
                                ],
                                "technicalImprovements": [
                                    str(x) for x in (parsed.get("technicalImprovements") or baseline["technicalImprovements"])[:4]
                                ],
                                "editorialImprovements": [
                                    str(x) for x in (parsed.get("editorialImprovements") or baseline["editorialImprovements"])[:5]
                                ],
                                "readyForRelease": baseline["readyForRelease"],
                                "stats": baseline["stats"],
                            },
                        )
        except Exception:
            pass

        return ("heuristic-local", baseline)

    async def chat_reply(self, question: str, context_summary: str) -> Tuple[str, str]:
        if not self.api_key:
            return (
                "heuristic-local",
                f"Con base en tu estado actual en FrameNote ({context_summary}), te recomiendo resolver primero las observaciones abiertas, exportar en MP4 H.264 1080p y usar títulos claros orientados al beneficio principal del video.",
            )

        try:
            async with httpx.AsyncClient(timeout=self.timeout_sec) as client:
                resp = await client.post(
                    self.endpoint,
                    headers={
                        "Authorization": f"Bearer {self.api_key}",
                        "Content-Type": "application/json",
                    },
                    json={
                        "model": self.model,
                        "temperature": 0.5,
                        "max_tokens": 320,
                        "messages": [
                            {
                                "role": "system",
                                "content": "Eres el asistente de IA de FrameNote para productores y revisores de video. Responde en español de forma clara, práctica y directa (máximo 6 líneas).",
                            },
                            {
                                "role": "user",
                                "content": f"Contexto actual: {context_summary}\n\nPregunta: {question}",
                            },
                        ],
                    },
                )
                if resp.status_code == 200:
                    answer = (resp.json()["choices"][0]["message"]["content"] or "").strip()
                    if answer:
                        return (f"openai:{self.model}", answer)
        except Exception:
            pass

        return (
            "heuristic-local",
            f"Con base en tu estado actual ({context_summary}), revisa las entregas con observaciones pendientes o fecha próxima antes de aprobar y exportar.",
        )
