/** Un evento Server-Sent Events ya separado en sus campos. */
export interface SseEvent {
  event: string;
  data: string;
}

/**
 * Parser de Server-Sent Events para un stream que llega por trozos de tamaño arbitrario.
 *
 * Se escribe a mano porque `EventSource` solo permite GET, y PrevenIA usa POST para no poner la
 * pregunta en la URL. Un evento termina en una línea en blanco; un trozo puede cortar un evento (o incluso
 * una línea) por la mitad, así que lo incompleto se guarda hasta que llegue el resto.
 */
export class SseParser {
  private buffer = '';

  push(chunk: string): SseEvent[] {
    this.buffer += chunk;
    const events: SseEvent[] = [];
    // Los eventos se separan con una línea en blanco: "\n\n" (o "\r\n\r\n").
    const blocks = this.buffer.split(/\r?\n\r?\n/);
    this.buffer = blocks.pop() ?? '';
    for (const block of blocks) {
      const parsed = this.parseBlock(block);
      if (parsed) {
        events.push(parsed);
      }
    }
    return events;
  }

  private parseBlock(block: string): SseEvent | null {
    let event = 'message';
    const data: string[] = [];
    for (const line of block.split(/\r?\n/)) {
      if (line === '' || line.startsWith(':')) {
        continue; // comentario o línea vacía
      }
      const colon = line.indexOf(':');
      const field = colon === -1 ? line : line.slice(0, colon);
      let value = colon === -1 ? '' : line.slice(colon + 1);
      if (value.startsWith(' ')) {
        value = value.slice(1); // el espacio tras ":" no forma parte del valor
      }
      if (field === 'event') {
        event = value;
      } else if (field === 'data') {
        data.push(value);
      }
    }
    return data.length === 0 ? null : { event, data: data.join('\n') };
  }
}
