# PrevenIA

[![CI](https://github.com/delmocss/prevenia/actions/workflows/ci.yml/badge.svg)](https://github.com/delmocss/prevenia/actions/workflows/ci.yml)

Asistente que responde dudas de prevención de riesgos laborales en almacenes usando **solo guías oficiales del INSST**.
Cada respuesta cita documento y página. Si la respuesta no está en las guías, lo dice y **no llama al modelo**.

> **Aviso:** las guías del INSST no son vinculantes y PrevenIA no sustituye al servicio de prevención.

**Estado:** las 6 fases completadas. No hay demo en línea (no quise asumir costes ni dejar una clave de pago expuesta): se arranca en local o con Docker.

## Demo

![Respuesta con cita de documento y página](docs/images/ui-respuesta.png)

Pregunta real contra qwen3:8b en local: la respuesta aparece mientras se genera, con `[documento, p. N]` y la lista de fuentes.

## El problema

Quien trabaja o supervisa en un almacén tiene dudas concretas («¿a qué altura circulo con la carga?») y las guías oficiales
existen, pero son PDF de decenas de páginas. Un chat genérico respondería con soltura y sin garantías; aquí el requisito es el
contrario: **responder solo con lo que dicen las guías y poder comprobarlo**.

## Lo técnicamente interesante

- **RAG explícito, sin magia:** búsqueda vectorial (pgvector) → umbral de similitud → prompt con fragmentos numerados `[F1]`.
  Las citas salen de los **metadatos guardados en la ingesta**, no de lo que escriba el modelo: el `[F1]` se reescribe a `[documento, p. N]`.
- **No lo sé, sin gastar modelo:** si ningún fragmento supera el umbral, respuesta fija sin llamar al LLM.
- **Streaming con las citas ya resueltas:** un filtro con estado reescribe `[F1]` mientras llegan los trozos, quita los bloques `<think>` y no repite la misma cita en un párrafo (D-024, D-025).
- **Evaluación medida, no supuesta:** 46 preguntas y recall@k / MRR para elegir tamaño de trozo, solape y umbral (D-023). Ver el resultado más abajo y sus límites.
- **Cambio de proveedor solo por configuración** (`local` = Ollama, `cloud` = Mistral), comprobado con un test (D-029).
- **El CI nunca llama a un modelo real:** el chat va simulado y los embeddings son falsos y deterministas.

## Arquitectura

```mermaid
flowchart LR
    U[Navegador<br/>Angular] -- "POST /api/ask/stream (SSE)" --> C[AskController<br/>+ límite por IP]
    C --> S[AskService]
    S -- "1. embedding de la pregunta" --> E[(Modelo de embeddings)]
    S -- "2. top-k + umbral" --> V[(PostgreSQL + pgvector)]
    S -- "3. prompt con fragmentos F1..Fk" --> L[(Modelo de chat)]
    L -- tokens --> F[StreamingAnswerFilter<br/>F1 a documento y página]
    F --> U
    I[Ingesta de PDF<br/>PDFBox + troceado] --> V
    I -. embeddings .-> E
```

El modelo de chat y el de embeddings son Ollama (`local`) o Mistral (`cloud`); la aplicación no cambia.

## Stack

Java 21 · Spring Boot 4.2 · Spring AI 2.1 · PostgreSQL 17 + pgvector · Flyway · PDFBox · Micrometer ·
Angular 21 (signals, sin librerías de UI) · Ollama (qwen3:8b, bge-m3) / Mistral · JUnit 5, Mockito, Testcontainers · GitHub Actions · Docker.

## Ejecutar en local

Requisitos: Java 21, Maven, Docker y [Ollama](https://ollama.com) instalado.

```bash
cp .env.example .env              # y cambia la contraseña
docker compose up -d              # PostgreSQL + pgvector
ollama pull qwen3:8b              # modelo de chat
ollama pull bge-m3                # modelo de embeddings
# Deja los PDF en data/guias/ (ver docs/fuentes.md) y:
mvn spring-boot:run -Dspring-boot.run.profiles=local,ingest   # ingesta, una vez
mvn spring-boot:run               # perfil "local" por defecto
```

### Con Docker (perfil cloud, Mistral)

Necesita `MISTRAL_API_KEY` en `.env` (nunca en el repositorio). La base de datos del perfil cloud se ingiere aparte, porque los embeddings de Mistral no son los de bge-m3.

```bash
docker compose --profile ingest run --rm ingest     # ingiere data/guias en la base de datos
docker compose --profile app up -d --build          # http://localhost:8080 (interfaz y API)
```

Esta ruta está probada hasta el arranque, la interfaz y la salud; **no con una clave real** (ver D-029).

### Interfaz web

Una sola pantalla en Angular (`frontend/`): pregunta, respuesta que va apareciendo según se genera, y fuentes con
documento y página. Muestra siempre el aviso de que las guías no son vinculantes. En desarrollo, con el backend
arrancado en el puerto 8080:

```bash
cd frontend
npm ci
npm start                         # http://localhost:4200 (el proxy reenvía /api al backend)
npm test -- --watch=false         # 26 tests (Vitest)
```

### API

| Endpoint | Qué hace |
|---|---|
| `POST /api/ask` | Respuesta completa de golpe: `{"answer": "...", "citations": [...]}` |
| `POST /api/ask/stream` | Lo mismo en streaming (Server-Sent Events): eventos `token`, y al final `done` con la respuesta definitiva y sus citas (o `error`) |

Límites: la pregunta admite hasta 500 caracteres (400 si se pasa) y cada IP puede hacer 30 preguntas al día
(`prevenia.rate-limit.requests-per-day`); al pasarse responde 429 con `Retry-After`. Las cabeceras `X-RateLimit-*`
informan del cupo restante.

### Métricas

Con la aplicación arrancada: `http://localhost:8080/actuator/metrics`.

| Métrica | Qué mide |
|---|---|
| `prevenia.ask.duration` | Duración total de una pregunta (etiquetas `mode`: sync/stream y `outcome`: answered/not_found/error) |
| `prevenia.ask.first_token` | Tiempo hasta el primer trozo de texto, que es lo que el usuario espera mirando la pantalla |
| `prevenia.retrieval.best_score` | Similitud del mejor fragmento recuperado, para vigilar si el umbral sigue siendo adecuado |
| `gen_ai.client.token.usage` | Tokens de entrada y salida (lo aporta Spring AI; etiqueta `gen_ai.token.type`) |

### Ingesta de las guías

Deja los PDF del INSST en `data/guias/` (ver [docs/fuentes.md](docs/fuentes.md)) y ejecuta:

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local,ingest
```

Lee cada PDF por páginas, lo trocea y guarda los fragmentos con su documento, título, página y sección en PostgreSQL.
Es idempotente: si el PDF y la configuración no han cambiado, no hace nada; si cambian, reemplaza sus fragmentos.

```bash
curl -X POST localhost:8080/api/ask \
  -H "Content-Type: application/json" \
  -d '{"question":"¿Qué es un equipo de protección individual?"}'
```

La respuesta usa **solo** fragmentos de las guías y devuelve las citas:

```json
{
  "answer": "Circular con la carga a 15 cm del suelo [ntp-715-carretillas-elevadoras-mantenimiento-utilizacion, p. 5].",
  "citations": [{"document": "ntp-715-...pdf", "title": "NTP 715: ...", "page": 5, "section": "..."}]
}
```

Si ningún fragmento supera el umbral de similitud, responde `No lo encuentro en las guías cargadas` con `citations` vacío y
**sin llamar al modelo**. Las citas salen de los metadatos guardados en la ingesta, no del texto que genera el modelo.

## Evaluación de la recuperación

Mide si, para cada pregunta de `data/eval/preguntas.json`, la página correcta aparece entre los k fragmentos más parecidos.
No llama al modelo de chat y **no se ejecuta en CI**: `scripts/evaluar.sh` (o `scripts/evaluar.sh 750:110`).

| Tamaño / solape | recall@1 | recall@3 | recall@5 | MRR |
|---|---:|---:|---:|---:|
| 500 / 75 | 79 % | 92 % | 92 % | 0.856 |
| **750 / 110 (elegida)** | **77 %** | **90 %** | **95 %** | **0.844** |
| 1000 / 0 | 64 % | 92 % | 97 % | 0.775 |
| 1000 / 150 | 74 % | 79 % | 87 % | 0.793 |
| 1500 / 225 | 77 % | 85 % | 92 % | 0.833 |

Detalle y curva del umbral en [docs/evaluacion.md](docs/evaluacion.md).

## Tests

```bash
mvn test      # unitarios, sin Docker
mvn verify    # unitarios + integración (Testcontainers; necesita Docker)
cd frontend && npm test -- --watch=false
```

143 tests de backend (unitarios e integración) y 26 del frontend. El CI no llama nunca a un modelo real.

## Decisiones y limitaciones

Las decisiones, con la alternativa descartada, están en [docs/decisiones.md](docs/decisiones.md) (D-001 a D-030). Limitaciones, sin adornos:

- **Las 46 preguntas de evaluación las escribió el asistente de IA que ayudó a construir el sistema** (16 de ellas después, buscando la página en el texto de los PDF), así que el recall es optimista (D-022, D-032). Solo 7 son sin respuesta.
- Las diferencias entre configuraciones son de 1 a 3 preguntas: no son concluyentes.
- **Un umbral de similitud no separa** las preguntas del mismo tema que no están en las guías (extintores, carné, multas) de las que sí (D-023). Lo que las frena es el propio modelo, que en la prueba real las rechazó todas.
- Se mide la recuperación, **no la fidelidad de la respuesta** (p. ej. puede omitir un matiz como «en condiciones ideales»).
- El perfil cloud no está probado con una clave real y el umbral habría que recalibrarlo (D-029).
- El límite por IP es en memoria (una instancia) y `/actuator/metrics` no tiene autenticación (D-026, D-027).
- El CI corre con cada push a `main`, `develop` y a las ramas `feature/`, `fix/` y `chore/`. Durante el desarrollo, los pushes no lo disparaban por una causa que no llegué a averiguar, y se lanzaba a mano con `workflow_dispatch`.
- Sin historial de conversación, usuarios ni datos de empresa: fuera de alcance a propósito.
