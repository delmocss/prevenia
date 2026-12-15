import { SseParser } from './sse-parser';

describe('SseParser', () => {
  it('parses complete events', () => {
    const parser = new SseParser();

    const events = parser.push('event:token\ndata: {"text":"Hola"}\n\nevent:done\ndata: {"answer":"x"}\n\n');

    expect(events).toEqual([
      { event: 'token', data: '{"text":"Hola"}' },
      { event: 'done', data: '{"answer":"x"}' },
    ]);
  });

  it('waits for the rest when a chunk cuts an event in half', () => {
    const parser = new SseParser();

    expect(parser.push('event:token\ndata: {"te')).toEqual([]);
    expect(parser.push('xt":"Hola"}\n')).toEqual([]);
    expect(parser.push('\n')).toEqual([{ event: 'token', data: '{"text":"Hola"}' }]);
  });

  it('handles a chunk that cuts the blank-line separator itself', () => {
    const parser = new SseParser();

    expect(parser.push('event:a\ndata:1\n')).toEqual([]);
    expect(parser.push('\nevent:b\ndata:2\n\n')).toEqual([
      { event: 'a', data: '1' },
      { event: 'b', data: '2' },
    ]);
  });

  it('accepts CRLF line endings', () => {
    const parser = new SseParser();

    expect(parser.push('event:token\r\ndata: hola\r\n\r\n')).toEqual([{ event: 'token', data: 'hola' }]);
  });

  it('joins several data lines with a newline', () => {
    const parser = new SseParser();

    expect(parser.push('data: uno\ndata: dos\n\n')).toEqual([{ event: 'message', data: 'uno\ndos' }]);
  });

  it('removes only one space after the colon, as the spec says', () => {
    const parser = new SseParser();

    expect(parser.push('data:  dos espacios\n\n')[0].data).toBe(' dos espacios');
  });

  it('ignores comments and blocks without data', () => {
    const parser = new SseParser();

    expect(parser.push(': keep-alive\n\nevent:x\n\ndata: ok\n\n')).toEqual([{ event: 'message', data: 'ok' }]);
  });
});
