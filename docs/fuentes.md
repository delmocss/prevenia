# Fuentes: guías del INSST

Los PDF no están en el repositorio (ver D-010 en [decisiones.md](decisiones.md)). Se descargan de la web del
Instituto Nacional de Seguridad y Salud en el Trabajo (INSST) y se dejan en `data/guias/`.
Descargados el 2026-12-10. El SHA-256 es el prefijo de 16 caracteres, para comprobar que tienes la misma versión.

| Fichero en `data/guias/` | Documento | Origen | SHA-256 (prefijo) |
|---|---|---|---|
| `guia-manipulacion-manual-cargas-2024.pdf` | Guía técnica para la evaluación y prevención de los riesgos relativos a la manipulación manual de cargas (2024) | [insst.es](https://www.insst.es/documents/94886/203536/Guia+tecnica+para+la+evaluacion+y+prevencion+de+los+riesgos+relativos+a+la+manipulacion+manual+de+cargas+2024.pdf) | `1576120d95fbcf68` |
| `ntp-852-almacenamiento-estanterias-metalicas.pdf` | NTP 852: Almacenamiento en estanterías metálicas | [insst.es](https://www.insst.es/documentacion/colecciones-tecnicas/ntp-notas-tecnicas-de-prevencion/24-serie-ntp-numeros-821-a-855-ano-2009/nota-tecnica-de-prevencion-ntp-852) | `2e57f04b2a661738` |
| `ntp-715-carretillas-elevadoras-mantenimiento-utilizacion.pdf` | NTP 715: Carretillas elevadoras automotoras (III): mantenimiento y utilización | [insst.es](https://www.insst.es/documentacion/colecciones-tecnicas/ntp-notas-tecnicas-de-prevencion/20-serie-ntp-numeros-681-a-715-ano-2005/ntp-715-carretillas-elevadoras-automotoras-iii-mantenimiento-y-utilizacion) | `74d65873f408ee01` |
| `riesgos-almacenamiento-materiales.pdf` | Riesgos en el almacenamiento de materiales (nº 79) | [insst.es](https://www.insst.es/documents/94886/160689/N%C3%BAmero+79.+RIESGOS+EN+EL+ALMACENAMIENTO+DE+MATERIALES.pdf) | `d413c44a27f5a92e` |

## Notas

- No existe una guía del INSST dedicada solo a almacenes. Estos documentos cubren lo que hace un mozo:
  manipulación de cargas, estanterías y carretillas.
- El INSST sirve la página HTML de descarga si la petición no pide `Accept: application/pdf`. Comprueba que el
  fichero descargado empieza por `%PDF-`.
- El nº 79 es un boletín de 2012 que incluye un caso práctico ajeno al almacenamiento (p. 11). Se mantiene,
  pero conviene vigilarlo en la evaluación (fase 4).
- Las guías no son vinculantes. PrevenIA no sustituye al servicio de prevención.
