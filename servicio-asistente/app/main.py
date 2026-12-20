import os
from typing import Any, Dict, List, Optional
import httpx
from fastapi import FastAPI, Header, HTTPException
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

from .llm import OllamaAssistantEngine, score_projects_for_recommendation
from .storage import AssistantHistoryStore


class InternalMicroservicesClient:
    """Consulta síncrona autenticada con X-Internal-Token hacia espacios, videos y revisiones."""

    def __init__(self, espacios_url: str, videos_url: str, revisiones_url: str, internal_token: str) -> None:
        self.espacios_url = espacios_url.rstrip("/")
        self.videos_url = videos_url.rstrip("/")
        self.revisiones_url = revisiones_url.rstrip("/")
        self.headers = {"X-Internal-Token": internal_token}

    async def get_dashboard(self, account_id: str) -> List[Dict[str, Any]]:
        async with httpx.AsyncClient(timeout=5.0) as client:
            r = await client.get(f"{self.espacios_url}/internal/accounts/{account_id}/dashboard", headers=self.headers)
            return r.json() if r.status_code == 200 else []

    async def get_project_context(self, project_id: str, account_id: str) -> Optional[Dict[str, Any]]:
        async with httpx.AsyncClient(timeout=5.0) as client:
            r = await client.get(
                f"{self.espacios_url}/internal/projects/{project_id}/context",
                params={"accountId": account_id},
                headers=self.headers,
            )
            return r.json() if r.status_code == 200 else None

    async def get_review_summary(self, project_id: str) -> Dict[str, Any]:
        async with httpx.AsyncClient(timeout=5.0) as client:
            r = await client.get(f"{self.revisiones_url}/internal/projects/{project_id}/review-summary", headers=self.headers)
            return r.json() if r.status_code == 200 else {}

    async def get_version_metadata(self, version_id: str, account_id: str) -> Dict[str, Any]:
        async with httpx.AsyncClient(timeout=5.0) as client:
            r = await client.get(
                f"{self.videos_url}/internal/versions/{version_id}/metadata",
                params={"accountId": account_id},
                headers=self.headers,
            )
            if r.status_code == 403:
                raise HTTPException(status_code=403, detail={"error": "Sin acceso al video", "code": "FORBIDDEN"})
            if r.status_code == 404:
                raise HTTPException(status_code=404, detail={"error": "Versión de video no encontrada", "code": "NOT_FOUND"})
            r.raise_for_status()
            return r.json()

    async def get_version_annotations(self, version_id: str, account_id: str) -> List[Dict[str, Any]]:
        async with httpx.AsyncClient(timeout=5.0) as client:
            r = await client.get(
                f"{self.revisiones_url}/internal/versions/{version_id}/annotations",
                params={"accountId": account_id},
                headers=self.headers,
            )
            return r.json() if r.status_code == 200 else []


class ChatRequest(BaseModel):
    question: str = Field(..., min_length=3, max_length=600)
    versionId: Optional[str] = None
    projectId: Optional[str] = None


def create_assistant_app(
    store: Optional[AssistantHistoryStore] = None,
    llm_engine: Optional[OllamaAssistantEngine] = None,
    remote: Optional[InternalMicroservicesClient] = None,
) -> FastAPI:
    db_path = os.getenv("ASSISTANT_SQLITE_PATH", "/data/assistant.db")
    ollama_url = os.getenv("OLLAMA_URL", "http://ollama:11434")
    ollama_model = os.getenv("OLLAMA_MODEL", "qwen2.5:1.5b")
    internal_token = os.getenv("INTERNAL_TOKEN", "dev-only-internal-token-0123456789")

    history_store = store or AssistantHistoryStore(db_path)
    engine = llm_engine or OllamaAssistantEngine(ollama_url, ollama_model)
    client = remote or InternalMicroservicesClient(
        os.getenv("ESPACIOS_URL", "http://servicio-espacios:8082"),
        os.getenv("VIDEOS_URL", "http://servicio-videos:8083"),
        os.getenv("REVISIONES_URL", "http://servicio-revisiones:8084"),
        internal_token,
    )

    app = FastAPI(
        title="FrameNote · Servicio Asistente IA (Python + FastAPI + SQLite + Ollama)",
        version="2.0.0",
        description="Microservicio de recomendación de videos, sugerencia de títulos/descripciones y plan de mejoras con LLM local Ollama.",
    )

    @app.exception_handler(HTTPException)
    async def custom_http_exception(_req, exc: HTTPException):
        if isinstance(exc.detail, dict) and "error" in exc.detail:
            return JSONResponse(status_code=exc.status_code, content=exc.detail)
        return JSONResponse(status_code=exc.status_code, content={"error": str(exc.detail), "code": "RULE_VIOLATION"})

    def require_account(x_account_id: Optional[str]) -> str:
        if not x_account_id or not x_account_id.strip():
            raise HTTPException(
                status_code=401,
                detail={
                    "error": "Acceso permitido únicamente a través del API Gateway autenticado",
                    "code": "AUTHENTICATION_FAILED",
                },
            )
        return x_account_id.strip()

    @app.get("/actuator/health")
    @app.get("/health")
    async def health():
        db_ok = history_store.ping()
        llm_status = await engine.check_status()
        return {
            "status": "UP" if db_ok else "DOWN",
            "language": "Python 3.12 (FastAPI)",
            "database": "SQLite",
            "llm": llm_status,
        }

    @app.get("/v3/api-docs")
    async def openapi_alias():
        return app.openapi()

    @app.get("/api/assistant/recommendations")
    async def recommend_videos(x_account_id: Optional[str] = Header(default=None)):
        account_id = require_account(x_account_id)
        projects = await client.get_dashboard(account_id)
        summaries: Dict[str, Dict[str, Any]] = {}
        for p in projects[:15]:
            inner = p.get("project") if isinstance(p.get("project"), dict) else p
            pid = inner.get("id")
            if pid:
                summaries[pid] = await client.get_review_summary(pid)

        ranked = score_projects_for_recommendation(projects, summaries)
        llm_info = await engine.check_status()
        top_msg = (
            f"Tienes {len(ranked)} proyectos activos priorizados. "
            + (
                f"Te recomendamos empezar por «{ranked[0]['projectName']}» ({', '.join(ranked[0]['reasons'])})."
                if ranked
                else "Crea o sube un video en tu espacio para recibir recomendaciones de revisión."
            )
        )
        return {
            "summary": top_msg,
            "llmConnected": llm_info["ollamaReachable"],
            "configuredModel": llm_info["configuredModel"],
            "recommendations": ranked,
        }

    @app.post("/api/assistant/versions/{version_id}/analyze")
    async def analyze_video_version(version_id: str, x_account_id: Optional[str] = Header(default=None)):
        account_id = require_account(x_account_id)
        meta = await client.get_version_metadata(version_id, account_id)
        annotations = await client.get_version_annotations(version_id, account_id)
        project_ctx = await client.get_project_context(meta.get("projectId", ""), account_id)
        project_name = (project_ctx or {}).get("name") or ""

        used_engine, analysis = await engine.enhance_video_analysis(meta, annotations, project_name)
        saved = history_store.save(account_id, "VIDEO_VERSION", version_id, used_engine, analysis)
        return saved

    @app.post("/api/assistant/chat")
    async def assistant_chat(req: ChatRequest, x_account_id: Optional[str] = Header(default=None)):
        account_id = require_account(x_account_id)
        context_parts: List[str] = []

        if req.versionId:
            meta = await client.get_version_metadata(req.versionId, account_id)
            annotations = await client.get_version_annotations(req.versionId, account_id)
            open_cnt = sum(1 for a in annotations if a.get("status") in ("PENDING", "REOPENED", "IN_PROGRESS"))
            context_parts.append(
                f"Video «{meta.get('videoTitle')}» v{meta.get('version')} ({meta.get('originalFormat')}), "
                f"{open_cnt} observaciones abiertas de {len(annotations)} totales"
            )
        else:
            projects = await client.get_dashboard(account_id)
            overdue_cnt = sum(1 for p in projects if p.get("overdue"))
            context_parts.append(f"{len(projects)} proyectos visibles, {overdue_cnt} vencidos")

        context_str = "; ".join(context_parts)
        used_engine, answer = await engine.chat_reply(req.question, context_str)
        history_store.save(account_id, "CHAT", req.versionId or req.projectId or "dashboard", used_engine, {
            "question": req.question,
            "answer": answer,
        })
        return {"answer": answer, "engine": used_engine, "contextUsed": context_str}

    @app.get("/api/assistant/history")
    async def list_history(x_account_id: Optional[str] = Header(default=None)):
        account_id = require_account(x_account_id)
        return history_store.list_by_account(account_id, limit=15)

    return app


app = create_assistant_app()
