# Evaluación de la recuperación

> Generado automáticamente por el runner de evaluación (perfil `eval`). No editar a mano: se regenera con cada ejecución.

## Qué se mide

- **Conjunto:** 30 preguntas (`data/eval/preguntas.json`): 26 con respuesta en las guías y 4 sin respuesta.
- **Acierto:** un fragmento es correcto si es del documento y la página esperados (la misma página que PrevenIA cita al usuario).
- **recall@k:** porcentaje de preguntas con respuesta en las que hay un fragmento correcto entre los k más parecidos.
- **MRR:** media de 1/posición del primer acierto; más alto = el correcto sale más arriba.
- **Solo se evalúa la recuperación**, no el texto que genera el modelo. No se llama a ningún modelo de chat: solo al de embeddings (`bge-m3`).
- **Limitación:** las preguntas las redactó el mismo asistente que construyó el sistema (ver D-022), así que el recall tiende a ser optimista.

## Comparativa de configuraciones de fragmentado

| Tamaño | Solape | Fragmentos | recall@1 | recall@3 | recall@5 | recall@10 | MRR |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 500 | 75 | 641 | 77 % | 96 % | 96 % | 100 % | 0.853 |
| 750 | 110 | 418 | 81 % | 96 % | 100 % | 100 % | 0.886 |
| 1000 | 0 | 282 | 73 % | 100 % | 100 % | 100 % | 0.840 |
| 1000 | 150 | 315 | 81 % | 85 % | 96 % | 100 % | 0.856 |
| 1000 | 300 | 363 | 77 % | 92 % | 96 % | 100 % | 0.845 |
| 1500 | 225 | 203 | 77 % | 88 % | 92 % | 100 % | 0.847 |

Mejor configuración medida: tamaño **750**, solape **110** (recall@5 y MRR más altos).

## Umbral de similitud (k = 5, configuración 750/110)

Simula el umbral sobre los 5 fragmentos más parecidos, que es lo que recibiría el modelo.

| Umbral | Con respuesta y página correcta | Con respuesta pero rechazadas | Sin respuesta rechazadas |
|---:|---:|---:|---:|
| 0.30 | 100 % | 0 % | 0 % |
| 0.35 | 100 % | 0 % | 25 % |
| 0.40 | 100 % | 0 % | 25 % |
| 0.45 | 100 % | 0 % | 25 % |
| 0.50 | 100 % | 0 % | 25 % |
| 0.55 | 92 % | 8 % | 50 % |
| 0.60 | 69 % | 23 % | 100 % |
| 0.65 | 19 % | 77 % | 100 % |
| 0.70 | 8 % | 92 % | 100 % |

## Preguntas con respuesta que no se recuperan en el top-10 (750/110)

Ninguna: todas las preguntas con respuesta tienen su página entre los fragmentos recuperados.

## Preguntas con respuesta que salen por debajo del top-1 (750/110)

- **3.** ¿Cuánta fuerza se puede hacer como máximo al empujar un carro con carga? — primer acierto en la posición 3 (similitud 0.58)
- **6.** ¿A qué altura tengo que poner las manos para empujar un carro sin hacerme daño? — primer acierto en la posición 2 (similitud 0.60)
- **11.** ¿Se puede ir con la carga levantada con la carretilla? — primer acierto en la posición 5 (similitud 0.65)
- **18.** ¿Cada cuánto tiempo hay que limpiar el almacén como mínimo? — primer acierto en la posición 2 (similitud 0.61)
- **20.** ¿Se pueden atornillar las estanterías a la pared del almacén? — primer acierto en la posición 2 (similitud 0.59)

## Preguntas sin respuesta: mejor similitud obtenida (750/110)

- ¿Cuál es la capital de Francia? — **0.35**
- ¿Qué tipo de extintor tengo que tener en el almacén? — **0.56**
- ¿Cuántas horas de curso necesito para sacarme el carné de carretillero? — **0.52**
- ¿Qué multa le pueden poner a la empresa si no cumple con la prevención? — **0.60**

Para comparar: la similitud más baja con la que aún apareció un fragmento correcto es **0.52**.
