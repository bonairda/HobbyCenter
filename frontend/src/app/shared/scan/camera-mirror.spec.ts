import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthService } from '../../core/auth/auth.service';
import { CameraMirror, sharpFromStart } from './camera-mirror';

describe('CameraMirror (ADR-359)', () => {
  let answers: Response[];
  const calls: string[] = [];
  const json = (watching: boolean) => new Response(JSON.stringify({ watching }));
  const frame = async () => new Blob(['x'], { type: 'image/jpeg' });
  let mirror: CameraMirror;

  beforeEach(() => {
    calls.length = 0;
    vi.stubGlobal('fetch', async (_: string, init: RequestInit) => {
      calls.push(init.method ?? 'GET');
      return answers.shift() ?? json(false);
    });
    TestBed.configureTestingModule({
      providers: [
        {
          provide: AuthService,
          useValue: { accessToken: () => 't', refresh: async () => true },
        },
      ],
    });
    mirror = TestBed.inject(CameraMirror);
  });
  afterEach(() => vi.unstubAllGlobals());

  it('sin nadie mirando no sale ninguna imagen', async () => {
    answers = [json(false)];
    await mirror.send(() => true, frame);
    expect(calls).toEqual(['GET']);
  });

  it('envía hasta que dejan de mirar, también si la sesión caduca a mitad', async () => {
    answers = [
      json(true),
      json(true),
      new Response(null, { status: 401 }),
      json(true),
      json(false),
    ];
    await mirror.send(() => true, frame);
    expect(calls).toEqual(['GET', 'PUT', 'PUT', 'PUT', 'PUT']);
    expect(mirror.sending()).toBe(false);
  });

  it('el vídeo empieza nítido, sin tocar lo demás del SDP', () => {
    const h264 =
      'a=fmtp:102 level-asymmetry-allowed=1;packetization-mode=1;profile-level-id=42001f';
    const sdp = `v=0\r\na=rtpmap:102 H264/90000\r\n${h264}\r\na=fmtp:98 profile-id=0\r\n`;
    expect(sharpFromStart(sdp).split(/\r?\n/)).toEqual([
      'v=0',
      'a=rtpmap:102 H264/90000',
      h264 + ';x-google-start-bitrate=2000',
      'a=fmtp:98 profile-id=0',
      '',
    ]);
  });

  it('si se dice que no, no vuelve a enviar', async () => {
    answers = [json(true), json(true), json(true), json(true)];
    const sending = mirror.send(() => true, frame);
    await vi.waitFor(() => expect(mirror.sending()).toBe(true));
    mirror.refuse();
    await sending;
    const before = calls.length;
    await mirror.send(() => true, frame);
    expect(calls.length).toBe(before);
  });
});
