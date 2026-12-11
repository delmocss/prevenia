# PrevenIA

Asistente que responde dudas de prevención de riesgos laborales en almacenes usando **solo guías oficiales del INSST**.
Cada respuesta cita documento y página. Si la respuesta no está en las guías, lo dice y no llama al modelo.

> **Aviso:** las guías del INSST no son vinculantes y PrevenIA no sustituye al servicio de prevención.

**Estado:** fase 5 de 6 (producto: streaming, interfaz, límites y métricas). Esta documentación se irá completando fase a fase.

## Ejecutar en local

Requisitos: Java 21, Maven, Docker y [Ollama](https://ollama.com) instalado.

```bash
cp .env.example .env              # y cambia la contraseña
docker compose up -d              # PostgreSQL + pgvector
ollama pull qwen3:8b              # modelo de chat
ollama pull bge-m3                # modelo de embeddings
mvn spring-boot:run               # perfil "local" por defecto
```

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

### Evaluación de la recuperación

Mide si, para cada pregunta de `data/eval/preguntas.json`, la página correcta aparece entre los k fragmentos más
parecidos (recall@k). No llama a ningún modelo de chat, solo al de embeddings, y **nunca se ejecuta en CI**:

```bash
scripts/evaluar.sh                # re-ingesta con cada configuración de la rejilla y mide
scripts/evaluar.sh 750:110        # una sola configuración (tamaño:solape)
```

Genera [docs/evaluacion.md](docs/evaluacion.md) con la comparativa y la curva del umbral. Resultado actual
(30 preguntas, 750/110): **recall@5 = 100 %, recall@1 = 81 %**. Ojo con lo que significa: las preguntas las escribió el
mismo asistente que construyó el sistema, así que es una cifra optimista (ver D-022 y D-023 en
[docs/decisiones.md](docs/decisiones.md)).

## Tests

```bash
mvn test      # unitarios, sin Docker
mvn verify    # unitarios + integración (Testcontainers; necesita Docker)
```

El CI no llama nunca a un modelo real: el `ChatModel` va simulado.

## Decisiones

Ver [docs/decisiones.md](docs/decisiones.md).
