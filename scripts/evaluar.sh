#!/usr/bin/env bash
# Mide recall@k para varias configuraciones de fragmentado.
# Para cada par "tamaño:solape": re-ingesta las guías con esa configuración y ejecuta el runner de evaluación.
# Requisitos: PostgreSQL arriba (docker compose up -d postgres), Ollama con bge-m3 y data/guias/ con los PDF.
# Uso: scripts/evaluar.sh [tamaño:solape ...]   (sin argumentos usa la rejilla por defecto)
# No llama a ningún modelo de chat. Nunca se ejecuta en CI.
set -euo pipefail
cd "$(dirname "$0")/.."

set -a; source .env; set +a

CONFIGS=("$@")
if [ ${#CONFIGS[@]} -eq 0 ]; then
  CONFIGS=(500:75 750:110 1000:0 1000:150 1000:300 1500:225)
fi

for config in "${CONFIGS[@]}"; do
  size="${config%%:*}"
  overlap="${config##*:}"
  echo "=== Configuración tamaño=$size solape=$overlap ==="
  PREVENIA_INGESTION_CHUNK_SIZE="$size" PREVENIA_INGESTION_CHUNK_OVERLAP="$overlap" \
    mvn -q -B spring-boot:run -Dspring-boot.run.profiles=local,ingest
  PREVENIA_INGESTION_CHUNK_SIZE="$size" PREVENIA_INGESTION_CHUNK_OVERLAP="$overlap" \
    mvn -q -B spring-boot:run -Dspring-boot.run.profiles=local,eval
done
echo "Listo: ver docs/evaluacion.md"
