# Schema migration runs without installing model inference packages.
FROM python:3.13-slim AS migration
COPY --from=ghcr.io/astral-sh/uv:latest /uv /bin/uv
RUN uv pip install --system pymysql "psycopg[binary]>=3.2,<4"
WORKDIR /app
COPY app/migrate.py app/migrate_postgres.py app/postgres.py app/transfer_database.py app/guide_seed.py ./app/
COPY migrations ./migrations
CMD ["python", "-m", "app.migrate"]

# 1단계
FROM python:3.13-slim AS builder

COPY --from=ghcr.io/astral-sh/uv:latest /uv /uvx /bin/

WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential \
    && rm -rf /var/lib/apt/lists/*

RUN --mount=type=cache,target=/root/.cache/uv \
    --mount=type=bind,source=requirements.txt,target=requirements.txt \
    uv venv /opt/venv && \
    . /opt/venv/bin/activate && \
    uv pip install -r requirements.txt

# 실행
FROM python:3.13-slim

WORKDIR /app

ENV PATH="/opt/venv/bin:$PATH"
ENV PYTHONUNBUFFERED=1

COPY --from=builder /opt/venv /opt/venv

COPY app ./app
COPY instructions ./instructions
COPY migrations ./migrations

RUN adduser --disabled-password --gecos "" appuser && \
    mkdir -p /app/chroma_db && \
    chown -R appuser:appuser /app /home/appuser
USER appuser

EXPOSE 8000

HEALTHCHECK --interval=30s --timeout=5s --start-period=5s --retries=3 \
  CMD python -c "import urllib.request; \
  response = urllib.request.urlopen('http://localhost:8000/health'); \
  exit(0 if response.getcode() == 200 else 1)"

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
