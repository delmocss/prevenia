import { Injectable } from '@angular/core';
import { SseParser } from './sse-parser';

export interface Citation {
  document: string;
  title: string;
  page: number;
  section?: string;
}

/** Lo que el servidor va emitiendo mientras responde. */
export type AskEvent =
  | { type: 'meta'; remaining: number | null }
  | { type: 'token'; text: string }
  | { type: 'done'; answer: string; citations: Citation[] }
  | { type: 'error'; message: string };

/** El servidor rechazó la pregunta por haber agotado el cupo diario (HTTP 429). */
export class RateLimitError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'RateLimitError';
  }
}

/** La petición no llegó a buen puerto (red caída, error del servidor, pregunta no válida...). */
export class AskFailedError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'AskFailedError';
  }
}

@Injectable({ providedIn: 'root' })
export class AskApi {
  /**
   * Hace la pregunta y devuelve los eventos según llegan. Se cancela con la señal (botón "Detener" o
   * una pregunta nueva). Usa `fetch` con un lector de streams porque `EventSource` no admite POST.
   */
  async *ask(question: string, signal: AbortSignal): AsyncGenerator<AskEvent> {
    let response: Response;
    try {
      response = await fetch('/api/ask/stream', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
        body: JSON.stringify({ question }),
        signal,
      });
    } catch (error) {
      if (signal.aborted) {
        throw error;
      }
      throw new AskFailedError('No se pudo conectar con el servidor. Revisa tu conexión e inténtalo de nuevo.');
    }

    if (response.status === 429) {
      throw new RateLimitError(await this.messageFrom(response, 'Has alcanzado el límite de preguntas de hoy.'));
    }
    if (response.status === 400) {
      throw new AskFailedError('La pregunta no es válida. Escribe entre 1 y 500 caracteres.');
    }
    if (!response.ok || !response.body) {
      throw new AskFailedError('El servidor no pudo responder. Inténtalo de nuevo en unos segundos.');
    }

    const remaining = Number.parseInt(response.headers.get('X-RateLimit-Remaining') ?? '', 10);
    yield { type: 'meta', remaining: Number.isNaN(remaining) ? null : remaining };

    const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
    const parser = new SseParser();
    try {
      while (true) {
        const { done, value } = await reader.read();
        if (done) {
          return;
        }
        for (const sse of parser.push(value)) {
          const event = this.toAskEvent(sse.event, sse.data);
          if (event) {
            yield event;
          }
        }
      }
    } finally {
      await reader.cancel().catch(() => undefined);
    }
  }

  private toAskEvent(name: string, data: string): AskEvent | null {
    try {
      const payload = JSON.parse(data);
      switch (name) {
        case 'token':
          return { type: 'token', text: String(payload.text ?? '') };
        case 'done':
          return { type: 'done', answer: String(payload.answer ?? ''), citations: payload.citations ?? [] };
        case 'error':
          return { type: 'error', message: String(payload.message ?? 'Error desconocido') };
        default:
          return null;
      }
    } catch {
      return null; // un evento mal formado no tumba toda la respuesta
    }
  }

  private async messageFrom(response: Response, fallback: string): Promise<string> {
    try {
      const body = await response.json();
      return typeof body.error === 'string' ? body.error : fallback;
    } catch {
      return fallback;
    }
  }
}
