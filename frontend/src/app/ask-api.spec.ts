import { AskApi, AskEvent, AskFailedError, RateLimitError } from './ask-api';

/** Respuesta de fetch simulada con un cuerpo que llega en los trozos que se indiquen. */
function sseResponse(chunks: string[], headers: Record<string, string> = {}): Response {
  const encoder = new TextEncoder();
  const body = new ReadableStream<Uint8Array>({
    start(controller) {
      for (const chunk of chunks) {
        controller.enqueue(encoder.encode(chunk));
      }
      controller.close();
    },
  });
  return new Response(body, { status: 200, headers: { 'Content-Type': 'text/event-stream', ...headers } });
}

async function collect(generator: AsyncGenerator<AskEvent>): Promise<AskEvent[]> {
  const events: AskEvent[] = [];
  for await (const event of generator) {
    events.push(event);
  }
  return events;
}

describe('AskApi', () => {
  const api = new AskApi();

  afterEach(() => vi.unstubAllGlobals());

  it('posts the question as JSON and turns the stream into events', async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      sseResponse(
        ['event:token\ndata: {"text":"Ho', 'la"}\n\nevent:done\ndata: {"answer":"Hola","citations":[]}\n\n'],
        { 'X-RateLimit-Remaining': '7' },
      ),
    );
    vi.stubGlobal('fetch', fetchMock);

    const events = await collect(api.ask('¿Y esto?', new AbortController().signal));

    expect(events).toEqual([
      { type: 'meta', remaining: 7 },
      { type: 'token', text: 'Hola' },
      { type: 'done', answer: 'Hola', citations: [] },
    ]);
    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('/api/ask/stream');
    expect(init.method).toBe('POST');
    expect(JSON.parse(init.body)).toEqual({ question: '¿Y esto?' });
  });

  it('turns a 429 into a RateLimitError with the server message', async () => {
    vi.stubGlobal(
      'fetch',
      // Un Response nuevo por llamada: el cuerpo solo se puede leer una vez.
      vi.fn().mockImplementation(async () => new Response('{"error":"Vuelve mañana."}', { status: 429 })),
    );

    await expect(collect(api.ask('x', new AbortController().signal))).rejects.toThrow(RateLimitError);
    await expect(collect(api.ask('x', new AbortController().signal))).rejects.toThrow('Vuelve mañana.');
  });

  it('turns a 400 into a clear error', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response('{}', { status: 400 })));

    await expect(collect(api.ask('x', new AbortController().signal))).rejects.toThrow(AskFailedError);
  });

  it('turns a network failure into a friendly error', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));

    await expect(collect(api.ask('x', new AbortController().signal))).rejects.toThrow('No se pudo conectar');
  });

  it('ignores a malformed event without breaking the rest of the answer', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(sseResponse(['event:token\ndata: no-es-json\n\nevent:token\ndata: {"text":"ok"}\n\n'])),
    );

    const events = await collect(api.ask('x', new AbortController().signal));

    expect(events.filter((e) => e.type === 'token')).toEqual([{ type: 'token', text: 'ok' }]);
  });
});
