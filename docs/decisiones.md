# Decisiones de diseño

Registro de decisiones no triviales: qué se eligió, qué alternativa se descartó y por qué.
Pensado como guion para explicar el proyecto en una entrevista técnica.

---

## D-001 · Spring Boot 4.2.0 + Spring AI 2.1.0, versiones fijadas

- **Decisión:** Boot `4.2.0` como parent y Spring AI `2.1.0` importado por BOM. Java 21.
- **Por qué esa pareja:** el `pom.xml` de Spring AI 2.1.0 (tag `v2.1.0`) declara `spring-boot.version = 4.2.0`.
  Usar otra versión de Boot arriesga incompatibilidades entre las dos librerías.
- **Alternativa descartada:** Boot 3.5.x con Spring AI 1.x. Es más conocido, pero el objetivo era la línea estable actual.
- **Cuidado:** Spring AI cambia mucho entre versiones. En la 2.1.0 el modelo de Ollama se configura con
  `spring.ai.ollama.chat.model` (en la 1.x era `spring.ai.ollama.chat.options.model`). Se comprobó leyendo
  el `spring-configuration-metadata.json` del jar, no de memoria.

## D-002 · Módulo Maven único

- **Decisión:** un solo módulo con paquetes por funcionalidad (`ask`, más adelante `ingestion`, `retrieval`).
- **Alternativa descartada:** multi-módulo como en RutaFlex. Aquí no hay límites de despliegue ni equipos
  distintos que justifiquen la complejidad extra; se puede separar más tarde si hace falta.

## D-003 · Ollama nativo en Windows; en Docker solo como perfil opcional

- **Contexto:** el equipo tiene una AMD Radeon RX 9060 XT (16 GB de VRAM). Docker en Windows no expone GPUs AMD
  a los contenedores.
- **Decisión:** Ollama se ejecuta de forma nativa para usar la GPU. `docker-compose.yml` levanta solo PostgreSQL
  por defecto; el servicio `ollama` existe bajo el perfil `ollama` para Linux, NVIDIA o quien no quiera instalarlo.
- **Alternativa descartada:** Ollama siempre en el compose. Reproducible, pero correría solo en CPU y las
  evaluaciones de la fase 4 (30 preguntas por varias configuraciones) serían mucho más lentas.

## D-004 · Modelos: `qwen3:8b` (chat) y `bge-m3` (embeddings)

- **Embeddings, `bge-m3`:** multilingüe (el contenido está en español), 1024 dimensiones y ventana de 8k tokens,
  lo que da margen al tamaño de fragmento. Pesa ~1,2 GB.
- **Chat, `qwen3:8b`:** con 16 GB de VRAM cabe cuantizado con holgura y sigue bien instrucciones en español.
  Un 8B es lo bastante rápido para repetir la evaluación muchas veces.
- **Alternativa por comparar:** `qwen3:14b`. Se decidirá en la fase 4 con datos, no a priori.
- **Prueba real (fase 1, 3 llamadas a `/api/ask`):** las 3 respuestas salieron en español limpio, sin bloque
  `<think>` en el texto. Latencia: 12 s la primera (carga del modelo en GPU) y ~4,7 s las siguientes.
  Es una muestra pequeña, pero resuelve el problema de idioma observado con `qwen2.5`.
- **Provisional:** la elección se confirma con fragmentos reales (fase 3) y con la evaluación (fase 4).

### Observación (prueba real, fase 1): `qwen2.5:7b-instruct` mezcla idiomas

- Con `qwen2.5:7b-instruct` (el que había instalado), 3 llamadas a `/api/ask` con la misma pregunta dieron 2 respuestas
  limpias y 1 que derivó a chino y se inventó un turno `user`. Un prompt de sistema que exige "solo español" lo
  redujo pero no lo eliminó.
- **Conclusión:** para una demo en español, `qwen2.5` no es fiable. Es un motivo para comparar `qwen3:8b` en la fase 3/4
  con las 30 preguntas de evaluación, y para añadir en la fase 3 una comprobación del idioma de la respuesta.
- Los números son una muestra de 3 llamadas, no una medición: solo indican el riesgo.

## D-005 · El proveedor de modelos se elige por configuración

- **Decisión:** perfiles de Spring (`local` con Ollama, `cloud` en la fase 6). El código depende solo de
  `ChatModel`/`ChatClient`, nunca de una clase de proveedor. Selector: `spring.ai.model.chat`.
- **Por qué:** cambiar de Ollama a un proveedor cloud para la demo no debe tocar código ni tests.

## D-006 · `AskService` recibe `ChatModel`, no `ChatClient.Builder`

- **Decisión:** el servicio construye su `ChatClient` a partir de un `ChatModel` inyectado.
- **Por qué:** los tests unitarios (obligatorios en la fase 3) simulan el `ChatModel` con Mockito. Simular la API
  fluida de `ChatClient` (`prompt().user().call()...`) es engorroso y frágil.
- **Detalle que sorprende:** `ChatClient` llama a `chatModel.getOptions()` y lo copia con `mutate()`. Un mock sin
  configurar devuelve `null` y el test falla con `NullPointerException`. El helper `ChatModelStubs` lo resuelve.

## D-007 · Tests rápidos separados de los de integración

- **Decisión:** Surefire ejecuta `*Test` (sin Docker); Failsafe ejecuta `*IT` (Testcontainers) en `mvn verify`.
- **Por qué:** feedback rápido en local con `mvn test`, y el CI ejecuta todo con `mvn verify`.
- **El CI nunca llama a un modelo real:** el `ChatModel` va simulado con `@MockitoBean` en los tests de integración.

## D-008 · Imagen `pgvector/pgvector:0.8.7-pg17`, fijada por versión

- **Decisión:** versión de pgvector y de PostgreSQL fijadas, la misma en Docker Compose y en Testcontainers.
- **Alternativa descartada:** `latest`. Un cambio de imagen podría romper el CI sin que haya cambiado el código.
- **PostgreSQL 17 y no 18:** el 17 está más asentado; el 18 existe y se podrá probar después.

## D-009 · Esquema de la tabla de fragmentos: lo gestiona Flyway (a decidir en la fase 2)

- **Fase 1:** Flyway solo crea la extensión `vector` (`V1__enable_pgvector.sql`).
- **Pendiente:** si la tabla la crea Flyway o `initialize-schema` de Spring AI. Se prefiere Flyway para controlar
  metadatos e índice HNSW; se justifica en la fase 2.

## D-010 · Los PDF del INSST no se suben al repositorio

- **Decisión:** `data/guias/*` está en `.gitignore`; solo se versiona `.gitkeep`.
- **Por qué:** son públicos pero pesados, y el repositorio no debe cargar con ficheros binarios de terceros.
  La ingesta es reproducible: se descargan de la web del INSST y se dejan en esa carpeta.
