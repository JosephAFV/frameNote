# syntax=docker/dockerfile:1.7
FROM python:3.12-slim
RUN apt-get update \
 && apt-get install -y --no-install-recommends curl ffmpeg \
 && rm -rf /var/lib/apt/lists/* \
 && useradd -r -u 10001 framenote
WORKDIR /app
COPY requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt
COPY app ./app
COPY tests ./tests
RUN python -m unittest discover -s tests -v \
 && mkdir -p /media \
 && chown -R framenote:framenote /app /media
USER framenote
EXPOSE 8083
HEALTHCHECK --interval=10s --timeout=3s --retries=10 --start-period=15s \
  CMD curl -fsS http://localhost:8083/actuator/health || exit 1
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8083"]
