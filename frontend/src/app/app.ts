import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { AskApi, AskFailedError, Citation, RateLimitError } from './ask-api';

export const MAX_QUESTION_LENGTH = 500;
export const NOT_FOUND_MESSAGE = 'No lo encuentro en las guías cargadas';

/** Estados de la pantalla. "stopped": el usuario cortó la respuesta a medias. */
export type Status = 'idle' | 'searching' | 'streaming' | 'done' | 'stopped' | 'error' | 'limit';

/** Un trozo de la respuesta: texto normal o una cita "[documento, p. N]" que se pinta aparte. */
export interface Segment {
  text: string;
  isCitation: boolean;
}

const CITATION = /(\[[^[\]]+, p\. \d+])/;

@Component({
  selector: 'app-root',
  templateUrl: './app.html',
  styleUrl: './app.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App {
  private readonly api = inject(AskApi);
  private controller: AbortController | null = null;
  private readonly field = viewChild<ElementRef<HTMLTextAreaElement>>('field');

  protected readonly maxLength = MAX_QUESTION_LENGTH;
  protected readonly examples = [
    '¿Dónde pongo en la estantería lo que más pesa?',
    '¿Qué tengo que revisar en la carretilla antes de empezar el turno?',
    '¿Cuántos kilos puede levantar como máximo un hombre?',
  ];

  protected readonly question = signal('');
  protected readonly status = signal<Status>('idle');
  protected readonly answer = signal('');
  protected readonly citations = signal<Citation[]>([]);
  protected readonly message = signal('');
  protected readonly remaining = signal<number | null>(null);
  /** Error de validación junto al campo (pregunta vacía o demasiado larga). */
  protected readonly validationError = signal('');

  protected readonly busy = computed(() => this.status() === 'searching' || this.status() === 'streaming');
  protected readonly overLimit = computed(() => this.question().length > MAX_QUESTION_LENGTH);
  protected readonly describedBy = computed(() =>
    this.validationError() ? 'error-pregunta ayuda contador' : 'ayuda contador',
  );
  protected readonly isNotFound = computed(
    () => this.status() === 'done' && this.answer().trim() === NOT_FOUND_MESSAGE,
  );
  protected readonly showAnswer = computed(() => {
    const status = this.status();
    return (status === 'streaming' || status === 'done' || status === 'stopped') && !this.isNotFound();
  });
  protected readonly segments = computed<Segment[]>(() =>
    this.answer()
      .split(CITATION)
      .filter((part) => part !== '')
      .map((part) => ({ text: part, isCitation: CITATION.test(part) })),
  );
  /** Texto para lectores de pantalla: se anuncia una vez al terminar, no token a token. */
  protected readonly announcement = computed(() => {
    switch (this.status()) {
      case 'searching':
        return 'Buscando en las guías';
      case 'done':
        return this.isNotFound() ? NOT_FOUND_MESSAGE : 'Respuesta lista';
      default:
        return '';
    }
  });

  /** Si el PDF no trae título propio, el título es el nombre del fichero: no se repite. */
  protected showFile(source: Citation): boolean {
    return source.title !== source.document.replace(/\.pdf$/i, '') && source.title !== source.document;
  }

  /** Muchos PDF traen un marcador que repite su propio título: no se enseña dos veces. */
  protected showSection(source: Citation): boolean {
    return !!source.section && source.section.trim() !== source.title.trim();
  }

  protected onInput(event: Event): void {
    this.question.set((event.target as HTMLTextAreaElement).value);
    this.validationError.set('');
  }

  /** Intro envía; Mayús+Intro escribe un salto de línea. */
  protected onKeydown(event: KeyboardEvent): void {
    if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
      event.preventDefault();
      void this.submit();
    }
  }

  protected useExample(example: string): void {
    this.question.set(example);
    void this.submit();
  }

  protected stop(): void {
    this.controller?.abort();
  }

  protected async submit(): Promise<void> {
    if (this.busy()) {
      return;
    }
    const problem = this.validate();
    if (problem) {
      // El botón no se desactiva: el error sale junto al campo y el foco vuelve a él.
      this.validationError.set(problem);
      this.field()?.nativeElement.focus();
      return;
    }
    this.validationError.set('');
    this.controller?.abort();
    const controller = new AbortController();
    this.controller = controller;

    this.status.set('searching');
    this.answer.set('');
    this.citations.set([]);
    this.message.set('');

    try {
      for await (const event of this.api.ask(this.question().trim(), controller.signal)) {
        switch (event.type) {
          case 'meta':
            this.remaining.set(event.remaining);
            break;
          case 'token':
            this.status.set('streaming');
            this.answer.update((text) => text + event.text);
            break;
          case 'done':
            // La respuesta definitiva sustituye a lo que se fue mostrando: es la que lleva las citas verificadas.
            this.answer.set(event.answer);
            this.citations.set(event.citations);
            this.status.set('done');
            break;
          case 'error':
            this.fail(event.message);
            break;
        }
      }
      if (this.busy()) {
        this.fail('La respuesta se cortó antes de terminar. Inténtalo de nuevo.');
      }
    } catch (error) {
      this.handleFailure(error, controller);
    } finally {
      if (this.controller === controller) {
        this.controller = null;
      }
    }
  }

  private validate(): string {
    if (this.question().trim().length === 0) {
      return 'Escribe tu pregunta antes de enviar.';
    }
    if (this.overLimit()) {
      return `La pregunta supera los ${MAX_QUESTION_LENGTH} caracteres: acórtala para poder enviarla.`;
    }
    return '';
  }

  private handleFailure(error: unknown, controller: AbortController): void {
    if (controller.signal.aborted) {
      // Cortó el usuario (o empezó otra pregunta): si hay texto a medias se conserva, avisando de que está incompleto.
      if (this.controller === controller) {
        this.status.set(this.answer() ? 'stopped' : 'idle');
      }
    } else if (error instanceof RateLimitError) {
      this.message.set(error.message);
      this.remaining.set(0); // el contador no puede seguir enseñando preguntas que ya no quedan
      this.status.set('limit');
    } else if (error instanceof AskFailedError) {
      this.fail(error.message);
    } else {
      this.fail('Ocurrió un error inesperado. Inténtalo de nuevo.');
    }
  }

  private fail(message: string): void {
    this.message.set(message);
    this.answer.set('');
    this.status.set('error');
  }
}
