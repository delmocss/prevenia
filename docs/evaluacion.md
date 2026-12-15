# Evaluación de la recuperación

> Generado automáticamente por el runner de evaluación (perfil `eval`). No editar a mano: se regenera con cada ejecución.

## Qué se mide

- **Conjunto:** 46 preguntas (`data/eval/preguntas.json`): 39 con respuesta en las guías y 7 sin respuesta.
- **Acierto:** un fragmento es correcto si es del documento y la página esperados (la misma página que PrevenIA cita al usuario).
- **recall@k:** porcentaje de preguntas con respuesta en las que hay un fragmento correcto entre los k más parecidos.
- **MRR:** media de 1/posición del primer acierto; más alto = el correcto sale más arriba.
- **Solo se evalúa la recuperación**, no el texto que genera el modelo. No se llama a ningún modelo de chat: solo al de embeddings (`bge-m3`).
- **Limitación:** las preguntas las redactó el mismo asistente que construyó el sistema (ver D-022 y D-032), así que el recall tiende a ser optimista. Las preguntas 31 a 46 se escribieron después, con la página correcta buscada en el texto de los PDF y no con el propio sistema.

## Comparativa de configuraciones de fragmentado

| Tamaño | Solape | Fragmentos | recall@1 | recall@3 | recall@5 | recall@10 | MRR |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 500 | 75 | 641 | 79 % | 92 % | 92 % | 100 % | 0.856 |
| 750 | 110 | 418 | 77 % | 90 % | 95 % | 97 % | 0.844 |
| 1000 | 0 | 282 | 64 % | 92 % | 97 % | 100 % | 0.775 |
| 1000 | 150 | 315 | 74 % | 79 % | 87 % | 95 % | 0.793 |
| 1000 | 300 | 363 | 69 % | 90 % | 92 % | 97 % | 0.799 |
| 1500 | 225 | 203 | 77 % | 85 % | 92 % | 97 % | 0.833 |

Mejor configuración medida: tamaño **1000**, solape **0** (recall@5 y MRR más altos).

## Umbral de similitud (k = 5, configuración 1000/0)

Simula el umbral sobre los 5 fragmentos más parecidos, que es lo que recibiría el modelo.

| Umbral | Con respuesta y página correcta | Con respuesta pero rechazadas | Sin respuesta rechazadas |
|---:|---:|---:|---:|
| 0.30 | 97 % | 0 % | 0 % |
| 0.35 | 97 % | 0 % | 14 % |
| 0.40 | 97 % | 0 % | 14 % |
| 0.45 | 97 % | 0 % | 29 % |
| 0.50 | 97 % | 0 % | 29 % |
| 0.55 | 90 % | 5 % | 57 % |
| 0.60 | 67 % | 31 % | 100 % |
| 0.65 | 18 % | 79 % | 100 % |
| 0.70 | 5 % | 92 % | 100 % |

## Preguntas con respuesta que no se recuperan en el top-10 (1000/0)

Ninguna: todas las preguntas con respuesta tienen su página entre los fragmentos recuperados.

## Preguntas con respuesta que salen por debajo del top-1 (1000/0)

- **3.** ¿Cuánta fuerza se puede hacer como máximo al empujar un carro con carga? — primer acierto en la posición 2 (similitud 0.58)
- **4.** ¿A partir de cuántos kilos hay que empezar a tener cuidado al coger una caja? — primer acierto en la posición 2 (similitud 0.59)
- **11.** ¿Se puede ir con la carga levantada con la carretilla? — primer acierto en la posición 3 (similitud 0.65)
- **12.** ¿Qué hay que hacer con una carretilla que está esperando reparación? — primer acierto en la posición 3 (similitud 0.62)
- **20.** ¿Se pueden atornillar las estanterías a la pared del almacén? — primer acierto en la posición 3 (similitud 0.59)
- **21.** ¿Dónde pongo en la estantería lo que más pesa? — primer acierto en la posición 2 (similitud 0.60)
- **22.** ¿A qué velocidad máxima pueden circular las carretillas por dentro del almacén? — primer acierto en la posición 3 (similitud 0.51)
- **33.** ¿Qué compruebo antes de cargar o descargar un camión con la carretilla? — primer acierto en la posición 2 (similitud 0.69)
- **35.** ¿Cómo se evita que las carretillas golpeen las estanterías? — primer acierto en la posición 9 (similitud 0.56)
- **39.** Si cargamos una caja entre dos personas, ¿se puede levantar el doble? — primer acierto en la posición 2 (similitud 0.57)
- **40.** ¿Influye el frío o el calor a la hora de coger cargas? — primer acierto en la posición 5 (similitud 0.57)
- **41.** ¿Hay que tener algún cuidado especial con una compañera embarazada que levanta peso? — primer acierto en la posición 3 (similitud 0.56)
- **42.** ¿Por qué es malo girar la espalda mientras llevo una caja? — primer acierto en la posición 4 (similitud 0.53)
- **43.** ¿Cómo tiene que ser un muelle de carga para que sea seguro? — primer acierto en la posición 2 (similitud 0.59)

## Preguntas sin respuesta: mejor similitud obtenida (1000/0)

- ¿Cuál es la capital de Francia? — **0.33**
- ¿Qué tipo de extintor tengo que tener en el almacén? — **0.57**
- ¿Cuántas horas de curso necesito para sacarme el carné de carretillero? — **0.51**
- ¿Qué multa le pueden poner a la empresa si no cumple con la prevención? — **0.60**
- ¿Cada cuánto tiempo tienen que pasar el reconocimiento médico los trabajadores del almacén? — **0.55**
- ¿Cuántos días de baja me corresponden si me lesiono la espalda en el trabajo? — **0.56**
- ¿Cuánto cobra un mozo de almacén al mes? — **0.44**

Para comparar: la similitud más baja con la que aún apareció un fragmento correcto es **0.51**.
