# syntax=docker/dockerfile:1
# Microservicio Asistente IA en Python 3.12 (FastAPI) con SQLite y conexión a LLM local Ollama.

FROM python:3.12-slim
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/* \
    && useradd --system --create-home --uid 10001 framenote \
    && mkdir -p /data /app && chown -R framenote:framenote /data /app
WORKDIR /app
COPY requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt
COPY app ./app
COPY tests ./tests
RUN python -m unittest discover -s tests -v && chown -R framenote:framenote /data /app && chmod 777 /data
USER framenote
ENV PORT=8088
ENV ASSISTANT_SQLITE_PATH=/data/assistant.db
EXPOSE 8088
HEALTHCHECK --interval=10s --timeout=3s --start-period=15s --retries=6 \
  CMD curl -fs http://localhost:${PORT}/actuator/health || exit 1
CMD ["sh", "-c", "exec uvicorn app.main:app --host 0.0.0.0 --port ${PORT}"]
