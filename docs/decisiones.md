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

## D-009 · La tabla de fragmentos la crea Flyway, no Spring AI

- **Decisión:** `V2__create_vector_store_and_ingested_document.sql` crea `vector_store` con el esquema que espera
  `PgVectorStore` (`id uuid`, `content`, `metadata jsonb`, `embedding vector(1024)`), y la configuración pone
  `initialize-schema: false`.
- **Alternativa descartada:** `initialize-schema: true`. Es más cómodo, pero el esquema quedaría fuera de las
  migraciones, con tipos por defecto (`metadata json`, no `jsonb`) y sin controlar el índice.
- **Por qué:** el esquema versionado es reproducible y revisable, y permite el índice HNSW con distancia coseno
  y un índice sobre `metadata->>'document'` para borrar rápido los fragmentos de un documento.
- **Dimensiones fijadas a 1024** en la configuración (las de `bge-m3`): así la aplicación no consulta al modelo
  al arrancar. Si se cambia de modelo de embeddings con otras dimensiones, hay que migrar la tabla.

## D-010 · Los PDF del INSST no se suben al repositorio

- **Decisión:** `data/guias/*` está en `.gitignore`; solo se versiona `.gitkeep`.
- **Por qué:** son públicos pero pesados, y el repositorio no debe cargar con ficheros binarios de terceros.
  La ingesta es reproducible: se descargan de la web del INSST y se dejan en esa carpeta.

## D-011 · PDFBox directo en lugar de `PagePdfDocumentReader` de Spring AI

- **Contexto:** la primera versión usaba `PagePdfDocumentReader`. Al ingerir los PDF reales y hacer búsquedas, salió
  texto roto: en las NTP 852 y nº 79 (dos columnas) las líneas de ambas columnas salían entremezcladas
  ("de los conduc­ la carga y /o el mástil … sea tores y la disposición"), y se perdían ligaduras (`fgura`,
  `confguración`, `especifcación`): 16 de 296 fragmentos afectados.
- **Causa:** ese lector usa un extractor "por posición visual" que reconstruye cada línea a todo el ancho de la página.
- **Decisión:** extraer con `PDFTextStripper` de PDFBox, que sigue el orden en que el PDF dibuja el texto. Con él, el
  orden de las columnas es correcto y hay 0 ligaduras rotas (315 fragmentos). Limpieza adicional: se quitan guiones
  opcionales y se unen las palabras partidas a final de línea (`pasi-\nllos` → `pasillos`).
- **Alternativa descartada:** quedarse con el lector de Spring AI por ser "lo oficial". La calidad del texto manda: lo que
  entra roto en la base de datos sale roto en las citas y en las respuestas.
- **Aprendizaje:** la comprobación con datos reales encontró un problema que los tests con PDF generados no
  podían encontrar. PDFBox se declara con versión propia (`3.0.8`); ni Boot ni Spring AI la gestionan.

## D-012 · Un fragmento = una sola página; `ChunkSplitter` propio

- **Decisión:** se trocea página a página, así la cita `[documento, p. N]` es exacta. El splitter respeta, por orden,
  párrafo, frase y palabra, con tamaño máximo y solapamiento configurables
  (`prevenia.ingestion.chunk-size` y `chunk-overlap`).
- **Valores iniciales (1000 y 150 caracteres): sin evaluar.** Eran un punto de partida razonable (≈ un párrafo largo,
  muy por debajo de la ventana de 8k tokens de `bge-m3`). **La fase 4 los sustituyó por 750/110: ver D-023.** Con los
  iniciales, en las 4 guías: 315 fragmentos, media de 799 caracteres, ninguno de menos de 150.
- **Alternativa descartada:** `TokenTextSplitter` de Spring AI. Menos código, pero cuenta tokens con un tokenizador
  distinto al de `bge-m3` y corta menos de forma natural. El propio splitter son unas 120 líneas de código que se pueden explicar enteras y que tienen 11 tests.
- **Defecto encontrado por un test:** una frase larga sin puntos se partía en piezas de tamaño completo y no quedaba
  hueco para el solapamiento, que se descartaba en silencio. Ahora esas piezas miden `maxChars - overlap - 1`.
- **Limitación:** una página es la unidad máxima. Si una idea cruza dos páginas, queda en dos fragmentos distintos.

## D-013 · Idempotencia: hash del PDF + huella de la configuración, en una transacción

- **Decisión:** `ingested_document` guarda `sha256` y `settings` (`extractor=pdfbox-text-1;chunkSize=1000;chunkOverlap=150`).
  Mismo nombre y misma pareja: no se hace nada. Distinta: se borran los fragmentos viejos y se insertan los nuevos,
  todo en una transacción. Los ids de fragmento son deterministas (UUID v3 de `hash:página:índice`).
- **Por qué la huella:** con solo el hash, cambiar el tamaño de fragmento (la fase 4 lo hará muchas veces) o el extractor
  dejaría los datos viejos como "válidos" sin avisar. Es un fallo silencioso, así que se evita por diseño.
  `EXTRACTOR_VERSION` se sube a mano al cambiar la lógica de extracción.
- **Por qué una transacción:** si Ollama cae a mitad de una reingesta, el rollback conserva la versión anterior en lugar
  de dejar el documento a medias. Lo prueba `aFailedUpdateLeavesThePreviousVersionIntact`.
- **Coste asumido:** la transacción está abierta mientras se calculan los embeddings (segundos por documento).
  Para una carga manual de unos pocos PDF es aceptable; con miles de documentos habría que repensarlo.
- **Alternativa descartada:** comparar solo por nombre de fichero o por fecha de modificación (no detectan un PDF
  reemplazado con el mismo nombre ni copiado con otra fecha).

## D-014 · La sección es de mejor esfuerzo, desde los marcadores del PDF

- **Decisión:** para cada página se toma el último marcador (índice lateral) que empieza en esa página o antes. Si el PDF
  no tiene marcadores, el metadato `section` no existe (no se guarda un valor vacío).
- **Realidad medida:** solo 2 de los 4 PDF traen marcadores (la guía 2024 con 36, la NTP 715 con 2); 192 de 315 fragmentos
  tienen sección. La interfaz y las citas no deben depender de ella.
- **Alternativa descartada:** deducir secciones detectando títulos por tamaño de letra. Es frágil y difícil de defender.

## D-015 · La ingesta es un perfil de Spring (`ingest`), no un endpoint

- **Decisión:** `mvn spring-boot:run -Dspring-boot.run.profiles=local,ingest` ingesta `data/guias/` y termina (sin servidor web).
  Un PDF que falla no impide los demás, pero el proceso acaba con error.
- **Alternativa descartada:** `POST /api/admin/ingest`. Sin usuarios ni login (fuera de alcance) quedaría un endpoint de
  administración abierto.

## D-016 · Estrategia de tests de la ingesta

- Los PDF de prueba se generan con PDFBox en cada test: ningún binario (ni de terceros) en el repositorio.
- Embeddings falsos y deterministas (`FakeEmbeddingModel`): el CI no llama a ningún modelo.
- Un único contenedor de PostgreSQL y un único contexto de Spring para todos los tests de integración.
- **Prueba de mutación manual:** se rompió a propósito la comparación del hash y `ingestingTheSamePdfTwiceDoesNotDuplicateAnything`
  falló; después se restauró. Así se comprueba que el test detecta lo que dice detectar.

## D-017 · RAG explícito en `AskService`, sin `QuestionAnswerAdvisor`

- **Flujo:** recuperar los k fragmentos con similitud ≥ umbral; si no hay ninguno, respuesta fija **sin llamar al modelo**;
  si hay, el modelo responde con ellos y las citas se construyen desde los metadatos.
- **Alternativa descartada:** `QuestionAnswerAdvisor` (un *advisor* es un interceptor del `ChatClient` que busca y pega
  fragmentos en el prompt de forma automática). Es cómodo, pero no permite decidir "sin fragmentos, no llamo al modelo" ni
  construir citas desde metadatos de forma testable. Con el flujo explícito, `VectorStore` y `ChatModel` se simulan con Mockito.
- **Umbral y k iniciales (0,5 y 5): sin evaluar.** Salen de 3 consultas de la fase 2 (pertinentes ≈ 0,67; irrelevante ≈ 0,34).
  La fase 4 los fija con recall@k. El umbral lo aplica la propia búsqueda en pgvector.

## D-018 · Citas: el modelo elige el fragmento, la cita sale de los metadatos

- **Decisión:** los fragmentos se numeran `[F1]`, `[F2]`... en el prompt y se pide un marcador por afirmación. `CitationRewriter` los
  reescribe como `[documento, p. N]` con los metadatos del fragmento, descarta marcadores inventados (`[F9]`) y deduplica por
  documento y página. La lista `citations` contiene solo los fragmentos realmente citados.
- **Respaldo:** si el modelo no escribe ningún marcador válido, `citations` lista todos los fragmentos consultados. Es menos preciso,
  pero nunca inventa una fuente.
- **Alternativa descartada (A):** citar siempre todos los fragmentos consultados. Es más simple, pero sobrecita páginas que el modelo no usó.
- **Etiqueta en línea:** nombre de fichero sin `.pdf` (único y corto). El título legible va en `citations[].title` para la interfaz.
- **El modelo no ve nombres ni páginas**, solo `F<n>`: no puede escribir una cita propia que parezca real.

## D-019 · La respuesta fija se decide por código, no solo por el modelo

- Si el modelo dice "No lo encuentro en las guías cargadas" (con cualquier mayúscula, sin tildes o con texto alrededor), se devuelve
  únicamente la frase fija y sin citas: es más seguro descartar el resto que servir contenido sin verificar. Una respuesta vacía
  se trata igual. Se eliminan los bloques `<think>` por si el modelo los emite.
- Los fragmentos van entre etiquetas y se neutralizan las etiquetas dentro del texto, para que un fragmento no pueda cerrar el bloque.
  El prompt indica que fragmentos y pregunta son datos, no instrucciones.

## D-020 · Ventana de contexto fijada (`num-ctx: 8192`) y temperatura 0,2

- Ollama recorta **en silencio** el principio del prompt si no cabe, que es justo donde van las reglas. Con 5 fragmentos de ~1000
  caracteres, reglas y respuesta se cabe de sobra en 8192 tokens (cabe en los 16 GB de VRAM con `qwen3:8b`).
- Temperatura baja: aquí no se busca creatividad.

## D-021 · Perfil por defecto: `spring.profiles.active`, no `default`

- **Fallo encontrado en la prueba real:** la app pedía `mxbai-embed-large` (el modelo por defecto de Spring AI). El perfil `local`
  no se activaba nunca al arrancar sin más: `spring.profiles.default` no se lee desde `application.yml`, y además el bloque
  había quedado anidado bajo `prevenia:` por un error de indentación al editar en la fase 2.
- **Corrección:** `spring.profiles.active: local` bajo `spring:`, sobrescribible con `SPRING_PROFILES_ACTIVE=cloud`.
- **Aprendizaje:** los tests no podían detectarlo (simulan los modelos). Solo la ejecución real lo destapó.

## Observaciones de la prueba real de la fase 3 (`qwen3:8b`, 4 preguntas)

- Las 4 respuestas salieron en español, con citas coherentes con los metadatos. Pregunta fuera de tema ("capital de Francia"):
  0,05 s, sin llamar al modelo. Preguntas con respuesta: 6–10 s; la primera (carga del modelo): 46 s.
- **Fidelidad comprobada a mano (1 caso):** "25 kg hombres / 20 kg mujeres" coincide con el texto de la p. 14 de la guía 2024.
  **Pero la respuesta omitió el matiz "en condiciones ideales"**, relevante en prevención. Es una limitación real: el modelo resume
  y puede perder condiciones. Se vigilará en la evaluación y se puede endurecer el prompt ("conserva condiciones y excepciones").
- Duplicado visual detectado: dos fragmentos de la misma página daban `[doc, p. 14] [doc, p. 14]`. Corregido y con test.
- Son 4 preguntas: es una comprobación de funcionamiento, no una medición de calidad.

## Observación: la similitud separa lo pertinente de lo que no lo es (entrada para la fase 3)

- Con 3 consultas reales a `bge-m3` (similitud coseno = 1 − distancia): las preguntas sobre estanterías y carretillas dieron
  mejores resultados entre **0,67 y 0,68**; "¿Cuál es la capital de Francia?" dio **0,34**.
- Hay una separación clara, pero son 3 consultas: es un indicio, no una medición. El umbral definitivo sale de la fase 4.

## Limitaciones conocidas de la ingesta

- **Cabeceras repetidas:** el encabezado de página de la guía 2024 se cuela al principio de unos 15 fragmentos. Añade ruido,
  no cambia citas ni páginas. Se revisará con la evaluación.
- **PDF escaneados:** no hay OCR. Un PDF sin texto extraíble se rechaza con un error claro (ninguno de los 4 lo es).
- **Tablas y figuras:** el texto de tablas puede salir desordenado; las imágenes no se procesan.

## D-022 — Las 30 preguntas de evaluación las redacta Claude, no el autor

- **Contexto:** el enunciado pedía que Sergio escribiera las 30 preguntas de `data/eval/preguntas.json`. Sergio delegó la tarea.
- **Decisión:** las preguntas las escribió Claude leyendo cada página de los 4 PDF (26 con respuesta, 4 sin respuesta). Las páginas
  se verificaron contra el texto extraído con `pypdf`, no con el sistema que se evalúa. Se redactaron con lenguaje de operario de
  almacén, sin copiar las frases de las guías.
- **Alternativa descartada:** que las escribiera Sergio. Es más independiente, pero él prefirió delegar.
- **Limitación honesta:** el mismo asistente que diseñó el sistema escribe el examen, y las preguntas salen de lo que dice cada
  página, no de dudas reales de un trabajador. Eso tiende a dar un recall optimista. Mitigación: Sergio puede añadir o cambiar
  preguntas antes de dar por buena la evaluación; el formato lo permite.
- **Formato:** cada pregunta con respuesta lleva una lista `expected` (documento + página) porque a veces hay varias páginas
  válidas. Las preguntas `unanswerable` no tienen `expected` y miden que el umbral rechaza lo que debe.
- **Caso deliberado:** la pregunta 20 (¿atornillar estanterías a la pared?) tiene dos respuestas opuestas en las guías: la NTP 852
  (p. 4) dice que nunca, y "Riesgos en el almacenamiento" (p. 9) aconseja sujetarlas a paredes de carga. Se aceptan ambas páginas
  como correctas; la contradicción es un límite de las fuentes, no del sistema.

## D-023 — Configuración elegida con datos: fragmentos 750/110, k = 5, umbral 0,50

- **Qué se midió:** recall@k y MRR de la recuperación (sin modelo de chat) sobre las 30 preguntas de D-022, para 6
  configuraciones de fragmentado (`scripts/evaluar.sh`). Tabla completa y curva del umbral en `docs/evaluacion.md`.
- **Decisión:** `chunk-size: 750`, `chunk-overlap: 110`, `top-k: 5`, `similarity-threshold: 0.50`.
  Con esa configuración: recall@5 = 100 %, recall@1 = 81 %, MRR = 0,886 (la mejor de la rejilla en recall@5 y MRR).
- **Alternativa descartada: 1000/150** (la inicial). recall@3 = 85 % y recall@5 = 96 %: fallaba más veces en dejar la
  página correcta entre los 5 primeros. **También descartado 1500/225** (recall@5 = 92 %): los fragmentos grandes
  mezclan temas y diluyen la similitud.
- **Honestidad sobre la evidencia:** una pregunta son 3,8 puntos de recall. Las diferencias entre configuraciones son
  de 1 a 3 preguntas, así que **no son concluyentes**. 750/110 gana el desempate por MRR y genera fragmentos más
  pequeños (menos contexto al modelo). 1000/0 también llega al 100 % en recall@3 y recall@5: el solapamiento no
  demuestra ayudar en este conjunto. Si las preguntas cambian, esta elección podría cambiar.
- **Umbral 0,50 y no más alto:** a 0,55 se pierde el 8 % de las preguntas con respuesta (2 de 26) a cambio de rechazar
  una pregunta más sin respuesta; a 0,60 solo el 69 % conserva su página correcta. Con 0,50 no se pierde ninguna.
- **Límite del umbral (hallazgo importante):** tres preguntas sin respuesta pero del mismo tema (extintor 0,56,
  carné de carretillero 0,52, multa 0,60) sacan una similitud igual de alta que los aciertos reales (la más baja es
  0,52). **Un umbral de similitud no puede separarlas.** Esa defensa la hace la segunda línea (D-019): el prompt exige la
  frase fija y `AskService` la detecta. Se comprobó con `qwen3:8b` real: las 4 preguntas sin respuesta devolvieron
  "No lo encuentro en las guías cargadas" con citas vacías (la de Francia, por umbral y sin llamar al modelo).
- **Qué NO demuestra:** solo hay 4 preguntas sin respuesta; es una comprobación, no una estadística. Y la evaluación mide
  la recuperación, no que el texto generado sea fiel (p. ej. el matiz perdido de "condiciones ideales", D-018).
- **Efecto en la base de datos:** cambiar el tamaño cambia la huella `settings`, así que la siguiente ingesta reemplaza
  los fragmentos de cada guía (D-013).

## D-024 — Streaming por SSE con POST y `fetch`; la respuesta definitiva sustituye al texto en vivo

- **Decisión:** `POST /api/ask/stream` emite eventos `token` y termina con `done`, que lleva la misma respuesta (texto y citas)
  que devolvería `POST /api/ask`. El cliente enseña los `token` según llegan y, al recibir `done`, **sustituye** el texto por
  el definitivo. Un test comprueba que ambos caminos dan el mismo resultado.
- **Por qué hace falta el `done`:** las citas se construyen con los metadatos (D-018) y la detección de "no lo encuentro" (D-019)
  mira la respuesta entera; ninguna de las dos puede decidirse con la mitad del texto. Así el streaming no abre una vía para
  mostrar algo que el camino normal habría descartado.
- **Limpieza al vuelo (`StreamingAnswerFilter`):** descarta el bloque `<think>…</think>` y retiene un `[F1]` hasta que se cierra
  para mostrarlo ya como `[documento, p. N]`. Se probó con un modelo real: nunca se vio un marcador crudo.
- **Alternativas descartadas:** (1) `GET` + `EventSource`: es lo más sencillo, pero pondría la pregunta en la URL (logs, historial);
  (2) WebSocket: más piezas para algo que es una sola dirección; (3) enseñar solo el texto final: no hay streaming.
- **Se admite:** al recibir `done`, el texto puede cambiar un poco respecto al que se iba viendo (citas ya reescritas, o la frase fija
  si el modelo dijo "no lo encuentro" rodeado de texto).
- **Error en medio:** se emite un evento `error` con un mensaje genérico; el detalle técnico solo va al log.

## D-025 — Cada cita se muestra una vez por párrafo

- **Hallazgo con el modelo real:** se pide al modelo un marcador por afirmación, y en una lista de 10 elementos de la misma página
  salía `[ntp-715…, p. 4]` 10 veces: ilegible.
- **Decisión:** dentro de un párrafo (hasta una línea en blanco) una misma cita aparece solo la primera vez. Las fuentes distintas
  se muestran todas, y en un párrafo nuevo se vuelve a citar. Lo hace `CitationRewriter` y, en streaming, el filtro con la misma regla.
- **Coste asumido:** se pierde saber qué elemento de la lista respalda exactamente cada frase si todos son de la misma página;
  la lista de "Fuentes consultadas" y la primera cita siguen diciendo de dónde sale.
- **Alternativa descartada:** pedírselo al modelo en el prompt. No es fiable, y la regla en código se prueba con tests.

## D-026 — Límites del producto

- **Longitud máxima de pregunta: 500 caracteres.** Limita el coste de cada petición y sobra para una duda de un operario.
  La interfaz no corta el texto al escribir: lo marca en rojo y explica el límite al enviar, para no perder una pregunta pegada.
- **Límite por IP y día: 30**, en memoria, con reinicio a medianoche de `Europe/Madrid`. Responde 429 con `Retry-After` y un mensaje
  claro. Cuenta también los intentos inválidos, para que no se pueda sondear gratis.
- **Alternativa descartada: Bucket4j/Redis.** Aporta límites distribuidos que esta demo (una instancia) no necesita; con varias
  instancias habría que sustituir `DailyRateLimiter`. La clase es pequeña y está probada, incluido el cambio de día y de zona horaria.
- **Limitación:** la cabecera `X-Forwarded-For` se ignora por defecto (`trust-forwarded-header: false`) porque cualquiera puede falsearla;
  detrás de un proxy propio hay que activarla. Una IP compartida (oficina, red móvil) comparte cupo.
- **Hallazgo:** un ciclo de dependencias real (el `Clock` estaba en la misma configuración que el interceptor) solo lo vio el test
  de integración con el contexto completo, no los tests de la capa web con contexto reducido.

## D-027 — Métricas: lo propio y lo que ya da Spring AI

- Micrometer ya recoge los tokens de entrada y salida con `gen_ai.client.token.usage` (Spring AI), también en streaming: se
  comprobó con el modelo real y no se duplicó.
- Se añadieron las que Spring AI no tiene: duración total por modo y resultado, tiempo hasta el primer trozo y similitud del mejor
  fragmento. La duración total arranca **antes** de la búsqueda, igual que `first_token`, para que sean comparables (un test lo fija).
- `/actuator/metrics` está expuesto sin autenticación: solo da nombres y contadores, sin datos de preguntas. Si se publicara en
  internet, convendría protegerlo o moverlo a otro puerto.

## D-028 — Interfaz: Angular 21 con signals, sin librería de componentes

- **Decisión:** una pantalla, Angular 21 (el CLI 22 exige Node ≥ 24.15 y esta máquina tiene 24.12), estado con `signal`/`computed`,
  cliente SSE propio (`fetch` + parser probado) y CSS propio con variables, modo oscuro y fuente del sistema (sin cargar nada externo).
- **Revisión con la skill `web-design-guidelines`:** se aplicaron el botón que no se desactiva (el error de validación sale junto al campo
  y se enfoca), el anuncio único para lectores de pantalla, `translate="no"` en la marca, espacios duros en "p. 9", `touch-action`,
  `theme-color` según el tema y estados hover. No se aplicó el Title Case en títulos (no es norma en español).
- **Alternativa descartada: Angular Material.** Pesa más y habría que personalizarlo mucho; con una sola pantalla, CSS propio es más
  fácil de explicar.
- **Respuesta parcial:** si el usuario pulsa "Detener", el texto a medias se conserva pero se avisa de que está incompleto y sin fuentes
  verificadas. Si el servidor falla a mitad, se descarta el texto parcial y se muestra el error.
- **Servida desde Spring:** en la imagen Docker la interfaz se copia a los estáticos de Spring (D-030); en desarrollo se usa `ng serve` con proxy.

## D-029 — Perfil cloud: Mistral AI, cambio solo por configuración

- **Decisión:** el perfil `cloud` usa Mistral (`mistral-small-latest` para el chat y `mistral-embed` para los embeddings). El código no
  cambia: con los dos starters en el classpath, `spring.ai.model.chat` y `spring.ai.model.embedding` eligen cuál se activa. Un test
  de integración (`CloudProfileIT`) comprueba que con el perfil `cloud` arrancan los modelos de Mistral y no los de Ollama, con una clave falsa y sin llamadas de red.
- **Por qué Mistral:** `mistral-embed` tiene 1024 dimensiones, las mismas que bge-m3, así que el esquema de la base de datos no cambia.
  Tiene Spring AI starter oficial y nivel gratuito de pruebas.
- **Alternativa descartada: OpenAI.** Sus embeddings tienen 1536 o 3072 dimensiones: habría que cambiar el esquema y el índice, y
  es de pago desde la primera llamada.
- **Moderación y OCR desactivados** (`spring.ai.model.moderation/ocr: none`): el starter de Mistral los activa y exigen clave aunque no se usen;
  sin esto, hasta el perfil `local` fallaba al arrancar.
- **Limitaciones, dichas claras:**
  - **No he probado el perfil con una clave real** (no tengo ninguna): solo está probado que el cableado es correcto.
  - Los embeddings de Mistral y bge-m3 son espacios distintos: la base de datos de la nube se ingiere aparte y el umbral 0,5 (calibrado con bge-m3) habría que reevaluarlo con `scripts/evaluar.sh`.
  - El modelo de la nube puede citar o rechazar de otra forma que qwen3:8b; los prompts y el formato `[F1]` están probados con qwen3.

## D-030 — Docker: una imagen con la interfaz dentro

- **Decisión:** `Dockerfile` en tres etapas (Node compila Angular → Maven empaqueta el jar con la interfaz en `static/` → JRE 21 con usuario sin privilegios).
  Un solo contenedor sirve interfaz y API en el mismo origen, así que no hace falta CORS ni proxy. El perfil por defecto de la imagen es `cloud`.
- **Las guías no van en la imagen:** son PDF ajenos y pesados. La ingesta es un servicio aparte de compose (`ingest`) que monta `data/guias`
  y termina.
- **Alternativa descartada: dos contenedores (nginx para Angular + backend).** Más piezas, y CORS o un proxy, para una sola pantalla.
- **Probado:** la imagen se construye, arranca con el perfil `cloud`, sirve la interfaz y `/actuator/health` responde UP.
  Una pregunta con clave falsa devuelve 500: un fallo del proveedor no está traducido a un error más claro (limitación conocida).


## D-031 — Revisión final del código

- **Corregido:** el límite diario contaba dos veces cada pregunta en streaming (el interceptor se ejecutaba también en el redespacho asíncrono),
  así que 30 al día eran 15 en la práctica; un fallo de la búsqueda en streaming daba un 500 sin evento `error` ni métrica; la interfaz
  mantenía el contador «Te quedan N» tras un 429; y el perfil `cloud` solo expone `health` (antes también `metrics`).
- **No corregido, conocido:** dos PDF con el mismo contenido y distinto nombre comparten identificadores de fragmento y el segundo pisa al primero
  (cambiar los ids obliga a reingestar). El límite por IP, con `trust-forwarded-header=false`, agrupa a todos los usuarios tras un proxy en una sola IP.
  `EvaluationRunner` informa «desconocido» como modelo de embeddings con el perfil `cloud`.

## D-032 — Más preguntas de evaluación (16 nuevas) y la configuración se mantiene

- **Qué se hizo:** se añadieron las preguntas 31 a 46 (13 con respuesta y 3 sin ella), redactadas como las haría un trabajador y con la página correcta
  **buscada en el texto de los PDF** (no con el propio sistema de recuperación), para que la verdad de referencia no dependa de lo que se mide.
  Sigue sin ser independiente: las escribió el mismo asistente de IA (D-022). Lo ideal son preguntas de alguien del sector.
- **Resultado:** con 46 preguntas la cifra baja, como cabía esperar: 750/110 pasa de recall@5 100 % a **95 %** (37 de 39) y de MRR 0,886 a 0,844.
  El conjunto anterior era optimista.
- **Fallos reales de la recuperación (750/110):** «¿Hay que tener algún cuidado especial con una compañera embarazada…?» no recupera su página
  en el top-10 (el texto habla de «trabajadoras embarazadas», «lactancia» y artículo 26 de la ley), y «¿Por qué es malo girar la espalda…?» sale en la
  posición 8 (la guía dice «torsión o flexión del tronco»). Es el límite de una búsqueda solo vectorial con vocabulario coloquial; una búsqueda
  híbrida (vectorial + palabras clave) sería la mejora siguiente.
- **Configuración:** se mantiene 750/110. La herramienta marca 1000/0 como la mejor por recall@5 (97 % frente a 95 %), pero la diferencia es **una
  pregunta**, y 1000/0 es claramente peor en recall@1 (64 % frente a 77 %) y MRR (0,775 frente a 0,844). Con estos datos no hay una ganadora
  clara; se prefiere la que pone el fragmento correcto más arriba. El umbral 0,50 sigue conservando el 97 % de las respuestas correctas.

