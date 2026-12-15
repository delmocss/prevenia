# Guía para defender PrevenIA en una entrevista

Documento de repaso, no de presentación. Cada respuesta remite a la decisión de `decisiones.md` donde está el detalle.

## En 30 segundos

PrevenIA responde dudas de prevención de riesgos en almacenes usando **solo** guías oficiales del INSST, y cada respuesta cita
documento y página. Si la información no está en las guías, responde con una frase fija **sin llamar al modelo**. Lo interesante no es
el chat, sino las garantías: citas comprobables, rechazo explícito, evaluación medida y proveedor intercambiable por configuración.

## Cómo funciona una pregunta

1. La pregunta se convierte en un vector (modelo de embeddings) y se buscan los 5 fragmentos más parecidos en pgvector.
2. Si ninguno supera el umbral de similitud (0,5), se responde «No lo encuentro en las guías cargadas» y no se llama al modelo.
3. Si no, se construye un prompt con los fragmentos numerados `[F1]…[F5]` y reglas estrictas (responder solo con ellos).
4. El modelo responde por streaming; un filtro reescribe `[F1]` a `[documento, p. N]` **usando los metadatos de la ingesta**, no lo que diga el modelo.

## Preguntas que pueden hacerte

**¿Por qué RAG y no ajustar un modelo (fine-tuning)?** Las guías cambian y hay que citarlas: con RAG la fuente es verificable y
actualizar es reingerir un PDF. Un modelo ajustado no sabría decir de qué página sale algo.

**¿Por qué no usaste `QuestionAnswerAdvisor` de Spring AI?** Quería controlar el umbral, el rechazo sin llamar al modelo y las
citas desde metadatos. Hacerlo explícito son pocas líneas y se puede probar y explicar.

**¿Cómo evitas que el modelo se invente una cita?** No le dejo escribirla: el modelo solo pone `[F1]` y la aplicación lo traduce
con los metadatos guardados. Si pone un marcador que no existe, se descarta; si no pone ninguno, se listan todos los fragmentos consultados.

**¿Cómo elegiste tamaño de trozo, solape y umbral?** Con recall@k y MRR sobre 30 preguntas, probando una rejilla (D-023). Elegí 750/110
(recall@5 100 %, MRR 0,886). Las diferencias entre configuraciones son de 1 a 3 preguntas, así que lo digo: no son concluyentes.

**¿Qué debilidad tiene tu evaluación?** Las 30 preguntas las escribió el asistente de IA que me ayudó a construir el sistema, así que el
recall es optimista (D-022). Solo 4 preguntas no tienen respuesta. Mide la recuperación, no si la respuesta generada es fiel.

**¿Por qué el umbral no basta para rechazar?** Preguntas del mismo tema que no están en las guías (extintores, carné, multas)
puntúan 0,52–0,60, igual que aciertos reales (mínimo 0,52). Un umbral no las separa; en la prueba real las rechazó el modelo (D-023).

**¿Cómo cambias de proveedor?** Por configuración: `spring.ai.model.chat/embedding` y un perfil (`local` = Ollama, `cloud` = Mistral).
Un test comprueba el cableado sin red (D-029). **No lo he probado con una clave real**, y el umbral habría que recalibrarlo.

**¿Por qué SSE con `fetch` y no WebSocket o `EventSource`?** Es unidireccional, simple, pasa por proxies; `EventSource` solo hace GET y la pregunta va en el cuerpo (D-024).

**¿Cómo limitas el abuso?** 500 caracteres por pregunta y 30 al día por IP, en memoria (D-026). Alternativa descartada: Bucket4j/Redis, que
solo compensa con varias instancias. Limitación: detrás de un proxy hay que activar `trust-forwarded-header`.

**¿Cómo pruebas sin gastar un modelo real?** Chat simulado con Mockito, embeddings falsos y deterministas, PostgreSQL real con Testcontainers.
El CI no puede llamar a un modelo ni tiene claves.

**¿Qué bug te costó más?** Un ciclo de dependencias (el `Clock` estaba en la misma configuración que el interceptor): lo vio el test
de integración con contexto completo, no los de la capa web. Y la revisión final encontró que cada pregunta en streaming gastaba dos
unidades del cupo diario porque el interceptor corría también en el redespacho asíncrono.

**¿Qué harías con más tiempo?** Mis propias preguntas de evaluación (idealmente de alguien del sector), medir la fidelidad de la respuesta,
probar el perfil cloud con clave real, límites distribuidos y proteger las métricas.

## Qué NO está hecho (dilo tú antes de que pregunten)

- Perfil cloud sin probar con clave real; sin demo en línea.
- Evaluación con preguntas escritas por la IA; no mide la fidelidad de la respuesta.
- Límite por IP en memoria; dos PDF idénticos con distinto nombre se pisan (D-031).

## Para repasar antes

`AskService` (flujo y métricas), `StreamingAnswerFilter` (el código más delicado), `CitationRewriter`, `PdfIngestionService` (idempotencia),
`DailyRateLimiter`, `EvaluationMetrics` (recall@k y MRR: sabe explicarlas) y `docs/decisiones.md` entero.
