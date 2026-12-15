import { TestBed } from '@angular/core/testing';
import { App, MAX_QUESTION_LENGTH, NOT_FOUND_MESSAGE } from './app';
import { AskApi, AskEvent, AskFailedError, RateLimitError } from './ask-api';

/** API simulada: cada prueba decide qué eventos devuelve (o qué error lanza). */
class FakeAskApi {
  lastQuestion = '';
  script: (signal: AbortSignal) => AsyncGenerator<AskEvent> = async function* () {};

  ask(question: string, signal: AbortSignal): AsyncGenerator<AskEvent> {
    this.lastQuestion = question;
    return this.script(signal);
  }
}

describe('App', () => {
  let api: FakeAskApi;

  function setup() {
    api = new FakeAskApi();
    TestBed.configureTestingModule({ imports: [App], providers: [{ provide: AskApi, useValue: api }] });
    const fixture = TestBed.createComponent(App);
    const root = fixture.nativeElement as HTMLElement;
    return { fixture, root };
  }

  async function type(fixture: ReturnType<typeof setup>['fixture'], text: string) {
    const textarea = (fixture.nativeElement as HTMLElement).querySelector('textarea')!;
    textarea.value = text;
    textarea.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  async function ask(fixture: ReturnType<typeof setup>['fixture'], text = '¿Dónde pongo lo pesado?') {
    await type(fixture, text);
    (fixture.nativeElement as HTMLElement).querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
  }

  const submitButton = (root: HTMLElement) => root.querySelector<HTMLButtonElement>('button[type="submit"]')!;

  it('always shows the non-binding notice', async () => {
    const { fixture, root } = setup();
    await fixture.whenStable();

    expect(root.querySelector('.notice')?.textContent).toContain('no son vinculantes');
    expect(root.querySelector('.notice')?.textContent).toContain('no sustituye al servicio de prevención');
  });

  it('shows an inline error and focuses the field when the question is empty, without calling the API', async () => {
    const { fixture, root } = setup();
    document.body.appendChild(root); // el foco real solo funciona con el elemento en el documento
    await fixture.whenStable();
    expect(submitButton(root).disabled).toBe(false); // el botón no se desactiva

    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();

    expect(root.querySelector('.field-error')?.textContent).toContain('Escribe tu pregunta');
    expect(document.activeElement).toBe(root.querySelector('textarea'));
    expect(api.lastQuestion).toBe('');
    root.remove();
  });

  it('clears the inline error as soon as the user types', async () => {
    const { fixture, root } = setup();
    await fixture.whenStable();
    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
    expect(root.querySelector('.field-error')).not.toBeNull();

    await type(fixture, 'Ya escribo');

    expect(root.querySelector('.field-error')).toBeNull();
  });

  it('rejects a question over the maximum with an inline error and shows the counter', async () => {
    const { fixture, root } = setup();
    await type(fixture, 'a'.repeat(MAX_QUESTION_LENGTH + 1));
    expect(root.querySelector('.counter')?.textContent).toContain(`${MAX_QUESTION_LENGTH + 1} / ${MAX_QUESTION_LENGTH}`);
    expect(root.querySelector('.counter')?.classList).toContain('over');

    root.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();

    expect(root.querySelector('.field-error')?.textContent).toContain(`${MAX_QUESTION_LENGTH} caracteres`);
    expect(api.lastQuestion).toBe('');
  });

  it('streams the text and finishes with the definitive answer and its sources', async () => {
    const { fixture, root } = setup();
    api.script = async function* () {
      yield { type: 'meta', remaining: 28 };
      yield { type: 'token', text: 'Colocar lo pesado abajo ' };
      yield {
        type: 'done',
        answer: 'Colocar lo pesado abajo [riesgos, p. 9].',
        citations: [{ document: 'riesgos.pdf', title: 'Riesgos en el almacenamiento', page: 9, section: 'Medidas' }],
      };
    };

    await ask(fixture);

    expect(api.lastQuestion).toBe('¿Dónde pongo lo pesado?');
    expect(root.querySelector('.answer-text')?.textContent).toContain('Colocar lo pesado abajo');
    expect(root.querySelector('.cite')?.textContent).toContain('[riesgos, p. 9]');
    expect(root.querySelector('.sources')?.textContent).toContain('Riesgos en el almacenamiento');
    expect(root.querySelector('.sources')?.textContent).toContain('p.\u00a09'); // espacio duro
    expect(root.querySelector('.sources')?.textContent).toContain('Medidas');
    expect(root.querySelector('.remaining')?.textContent).toContain('28 preguntas');
  });

  it('replaces the streamed text with the definitive one', async () => {
    const { fixture, root } = setup();
    api.script = async function* () {
      yield { type: 'token', text: 'Texto provisional con [F1]' };
      yield { type: 'done', answer: 'Texto definitivo.', citations: [] };
    };

    await ask(fixture);

    expect(root.querySelector('.answer-text')?.textContent).toContain('Texto definitivo.');
    expect(root.querySelector('.answer-text')?.textContent).not.toContain('provisional');
  });

  it('shows guidance instead of an answer when the guides do not cover the question', async () => {
    const { fixture, root } = setup();
    api.script = async function* () {
      yield { type: 'done', answer: NOT_FOUND_MESSAGE, citations: [] };
    };

    await ask(fixture, '¿Capital de Francia?');

    expect(root.querySelector('.not-found')?.textContent).toContain(NOT_FOUND_MESSAGE);
    expect(root.querySelector('.not-found')?.textContent).toContain('servicio de prevención');
    expect(root.querySelector('.answer')).toBeNull();
  });

  it('tells the user when the daily limit is reached', async () => {
    const { fixture, root } = setup();
    api.script = async function* () {
      throw new RateLimitError('Has alcanzado el límite de preguntas de hoy. Vuelve a intentarlo mañana.');
    };

    await ask(fixture);

    const alert = root.querySelector('[role="alert"]')!;
    expect(alert.textContent).toContain('Límite diario alcanzado');
    expect(alert.textContent).toContain('Vuelve a intentarlo mañana');
  });

  it('shows a clear error and no partial answer when the server fails mid-stream', async () => {
    const { fixture, root } = setup();
    api.script = async function* () {
      yield { type: 'token', text: 'Empiezo a responder' };
      yield { type: 'error', message: 'No se pudo generar la respuesta.' };
    };

    await ask(fixture);

    expect(root.querySelector('[role="alert"]')?.textContent).toContain('No se pudo generar la respuesta.');
    expect(root.querySelector('.answer')).toBeNull();
  });

  it('shows a connection error', async () => {
    const { fixture, root } = setup();
    api.script = async function* () {
      throw new AskFailedError('No se pudo conectar con el servidor.');
    };

    await ask(fixture);

    expect(root.querySelector('[role="alert"]')?.textContent).toContain('No se pudo conectar');
  });

  it('treats a stream that ends without a final answer as an error', async () => {
    const { fixture, root } = setup();
    api.script = async function* () {
      yield { type: 'token', text: 'Me corto' };
    };

    await ask(fixture);

    expect(root.querySelector('[role="alert"]')?.textContent).toContain('se cortó');
  });

  it('keeps the partial text, warning it is incomplete, when the user stops it', async () => {
    const { fixture, root } = setup();
    api.script = async function* (signal: AbortSignal) {
      yield { type: 'token', text: 'Primera parte ' };
      await new Promise<void>((_, reject) => signal.addEventListener('abort', () => reject(new DOMException('', 'AbortError'))));
    };

    await ask(fixture);
    const stop = root.querySelector<HTMLButtonElement>('button.secondary')!;
    expect(stop.textContent).toContain('Detener');
    stop.click();
    await fixture.whenStable();

    expect(root.querySelector('.answer-text')?.textContent).toContain('Primera parte');
    expect(root.querySelector('.warning')?.textContent).toContain('incompleta');
  });

  it('asks the example question when an example is pressed', async () => {
    const { fixture, root } = setup();
    api.script = async function* () {
      yield { type: 'done', answer: 'Respuesta.', citations: [] };
    };
    await fixture.whenStable();

    root.querySelector<HTMLButtonElement>('.chip')!.click();
    await fixture.whenStable();

    expect(api.lastQuestion).toContain('estantería');
  });

  it('does not repeat the section when it is the same as the title, nor the file name when it is the title', async () => {
    const { fixture, root } = setup();
    api.script = async function* () {
      yield {
        type: 'done',
        answer: 'Respuesta [ntp-715, p. 4].',
        citations: [
          { document: 'ntp-715.pdf', title: 'NTP 715: Carretillas', page: 4, section: 'NTP 715: Carretillas' },
          { document: 'riesgos.pdf', title: 'riesgos', page: 9 },
        ],
      };
    };

    await ask(fixture);

    expect(root.querySelectorAll('.source-section').length).toBe(0);
    const files = Array.from(root.querySelectorAll('.source-file')).map((e) => e.textContent);
    expect(files).toEqual(['ntp-715.pdf']); // el de "riesgos" no se repite: su título es el nombre del fichero
  });
});
