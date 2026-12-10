# PrevenIA

Asistente que responde dudas de prevención de riesgos laborales en almacenes usando **solo guías oficiales del INSST**.
Cada respuesta cita documento y página. Si la respuesta no está en las guías, lo dice y no llama al modelo.

> **Aviso:** las guías del INSST no son vinculantes y PrevenIA no sustituye al servicio de prevención.

**Estado:** fase 1 de 6 (base del proyecto). Esta documentación se irá completando fase a fase.

## Ejecutar en local

Requisitos: Java 21, Maven, Docker y [Ollama](https://ollama.com) instalado.

```bash
cp .env.example .env              # y cambia la contraseña
docker compose up -d              # PostgreSQL + pgvector
ollama pull qwen3:8b              # modelo de chat
ollama pull bge-m3                # modelo de embeddings
mvn spring-boot:run               # perfil "local" por defecto
```

```bash
curl -X POST localhost:8080/api/ask \
  -H "Content-Type: application/json" \
  -d '{"question":"¿Qué es un equipo de protección individual?"}'
```

En la fase 1 la respuesta sale directamente del modelo, **sin RAG** y sin citas. Eso llega en las fases 2 y 3.

## Tests

```bash
mvn test      # unitarios, sin Docker
mvn verify    # unitarios + integración (Testcontainers; necesita Docker)
```

El CI no llama nunca a un modelo real: el `ChatModel` va simulado.

## Decisiones

Ver [docs/decisiones.md](docs/decisiones.md).
