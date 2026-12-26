/**
 * Traductor en el propio dispositivo (ADR-334): el de Firefox, con el modelo de Mozilla del inglés al
 * español. Se sirve desde /mt y el navegador lo guarda: solo se baja la primera vez que se traduce.
 */
const BASE = '/mt/';
const PAIR = { from: 'en', to: 'es' };
/** Con el modelo cargado ocupa mucha memoria: se suelta si no se usa. */
const IDLE_MS = 120_000;

interface Manifest {
  files: Record<'lex' | 'model' | 'vocab', { size: number; parts: { path: string }[] }>;
}

let engine: Promise<Engine> | null = null;
let idle: ReturnType<typeof setTimeout> | undefined;

export const canTranslate = (from: string, to: string) =>
  from === PAIR.from && to === PAIR.to && typeof WebAssembly !== 'undefined';

/** @param progress de 0 a 1, mientras se baja el modelo */
export async function translateOnDevice(
  text: string,
  progress: (done: number) => void,
): Promise<string> {
  clearTimeout(idle);
  engine ??= start(progress);
  try {
    return await (await engine).translate(text);
  } catch (e) {
    release();
    throw e;
  } finally {
    clearTimeout(idle);
    idle = setTimeout(release, IDLE_MS);
  }
}

function release(): void {
  void engine?.then(
    (e) => e.stop(),
    () => undefined,
  );
  engine = null;
}

async function start(progress: (done: number) => void): Promise<Engine> {
  const response = await fetch(BASE + 'manifest.json');
  if (!response.ok) throw new Error('translator: ' + response.status);
  const { files } = (await response.json()) as Manifest;
  const total = files.lex.size + files.model.size + files.vocab.size;
  let done = 0;
  const read = async ({ size, parts }: Manifest['files']['lex']) => {
    const all = new Uint8Array(size);
    let at = 0;
    for (const part of parts) {
      const file = await fetch(BASE + part.path);
      if (!file.ok || !file.body) throw new Error('translator: ' + file.status);
      const reader = file.body.getReader();
      for (let chunk = await reader.read(); !chunk.done; chunk = await reader.read()) {
        all.set(chunk.value, at);
        at += chunk.value.length;
        done += chunk.value.length;
        progress(done / total);
      }
    }
    if (at !== size) throw new Error('translator: incomplete model');
    return all.buffer;
  };
  const [model, shortlist, vocab] = [
    await read(files.model),
    await read(files.lex),
    await read(files.vocab),
  ];
  const created = new Engine();
  try {
    await created.call('initialize', {});
    await created.call('loadTranslationModel', PAIR, { model, shortlist, vocabs: [vocab] });
    return created;
  } catch (e) {
    created.stop();
    throw e;
  }
}

/** Habla con el worker de Bergamot: pide por nombre de método y contesta con el mismo id. */
class Engine {
  private readonly worker = new Worker(BASE + 'translator-worker.js');
  private readonly waiting = new Map<
    number,
    { resolve: (value: unknown) => void; reject: (e: Error) => void }
  >();
  private last = 0;

  constructor() {
    this.worker.onmessage = ({ data }: MessageEvent) => {
      const { id, result, error } = data as {
        id: number;
        result?: unknown;
        error?: { message: string };
      };
      const call = this.waiting.get(id);
      this.waiting.delete(id);
      if (error) call?.reject(new Error(error.message));
      else call?.resolve(result);
    };
    this.worker.onerror = () => this.fail();
  }

  call(name: string, ...args: unknown[]): Promise<unknown> {
    const id = ++this.last;
    return new Promise((resolve, reject) => {
      this.waiting.set(id, { resolve, reject });
      this.worker.postMessage({ id, name, args });
    });
  }

  async translate(text: string): Promise<string> {
    const [answer] = (await this.call('translate', {
      models: [PAIR],
      texts: [{ text, html: false, qualityScores: false }],
    })) as { target: { text: string } }[];
    return answer.target.text;
  }

  stop(): void {
    this.worker.terminate();
    this.fail();
  }

  private fail(): void {
    this.waiting.forEach((call) => call.reject(new Error('translator: stopped')));
    this.waiting.clear();
  }
}
