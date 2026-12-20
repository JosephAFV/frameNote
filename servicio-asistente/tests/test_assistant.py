import unittest
from fastapi.testclient import TestClient

from app.llm import OllamaAssistantEngine
from app.main import create_assistant_app
from app.storage import AssistantHistoryStore


class FakeMicroservicesClient:
    async def get_dashboard(self, account_id: str):
        return [
            {
                "id": "p-urgente",
                "name": "Comercial Lanzamiento",
                "client": "Acme",
                "status": "IN_REVIEW",
                "role": "OWNER",
                "dueDate": "2026-12-15",
                "overdue": True,
            },
            {
                "id": "p-normal",
                "name": "Tutorial Interno",
                "client": "RRHH",
                "status": "EDITING",
                "role": "EDITOR",
                "dueDate": None,
                "overdue": False,
            },
        ]

    async def get_project_context(self, project_id: str, account_id: str):
        return {"id": project_id, "name": "Comercial Lanzamiento"}

    async def get_review_summary(self, project_id: str):
        if project_id == "p-urgente":
            return {
                "open": 3,
                "inProgress": 1,
                "resolved": 2,
                "videos": [{"videoId": "v1", "videoTitle": "Spot 30s", "versionId": "ver-99", "version": 2}],
            }
        return {"open": 0, "inProgress": 0, "resolved": 0, "videos": []}

    async def get_version_metadata(self, version_id: str, account_id: str):
        return {
            "versionId": version_id,
            "videoId": "v1",
            "projectId": "p-urgente",
            "videoTitle": "Spot 30s",
            "version": 2,
            "durationMs": 30000,
            "sizeBytes": 15_000_000,
            "originalFormat": "MOV",
            "mimeType": "video/mp4",
            "videoCodec": "h264",
            "width": 1280,
            "height": 720,
            "changeNotes": "Ajuste de música de fondo",
        }

    async def get_version_annotations(self, version_id: str, account_id: str):
        return [
            {
                "id": "a1",
                "timestampMs": 8000,
                "authorName": "Ana",
                "text": "Subir el volumen de la locución principal",
                "geometryJson": None,
                "status": "PENDING",
            }
        ]


class AssistantServiceTest(unittest.TestCase):
    def setUp(self) -> None:
        store = AssistantHistoryStore(":memory:")
        engine = OllamaAssistantEngine("http://127.0.0.1:65530", "qwen2.5:1.5b", timeout_sec=0.2)
        self.client = TestClient(create_assistant_app(store=store, llm_engine=engine, remote=FakeMicroservicesClient()))

    def test_requires_gateway_authentication_header(self):
        res = self.client.get("/api/assistant/recommendations")
        self.assertEqual(res.status_code, 401)

    def test_prioritizes_overdue_projects_with_open_annotations(self):
        res = self.client.get("/api/assistant/recommendations", headers={"X-Account-Id": "u-1"})
        self.assertEqual(res.status_code, 200)
        recs = res.json()["recommendations"]
        self.assertEqual(len(recs), 2)
        self.assertEqual(recs[0]["projectId"], "p-urgente")
        self.assertEqual(recs[0]["priorityLevel"], "ALTA")
        self.assertEqual(recs[0]["deepLink"], "/versions/ver-99")

    def test_generates_titles_description_and_improvements_and_persists_in_sqlite(self):
        res = self.client.post("/api/assistant/versions/ver-99/analyze", headers={"X-Account-Id": "u-1"})
        self.assertEqual(res.status_code, 200)
        data = res.json()
        self.assertEqual(len(data["suggestedTitles"]), 3)
        self.assertIn("Spot 30s", data["suggestedDescription"])
        self.assertTrue(any("00:08" in item for item in data["editorialImprovements"]))

        hist = self.client.get("/api/assistant/history", headers={"X-Account-Id": "u-1"})
        self.assertEqual(hist.status_code, 200)
        self.assertEqual(len(hist.json()), 1)


if __name__ == "__main__":
    unittest.main()
