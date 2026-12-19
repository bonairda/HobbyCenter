import { TestBed } from '@angular/core/testing';
import { BUMP, PressFeedback } from './press-feedback';

describe('PressFeedback', () => {
  let host: HTMLElement;

  beforeEach(() => {
    host = document.createElement('div');
    host.innerHTML = `
      <button class="mat-mdc-button-base" id="ok"><span class="mdc-button__label">Añadir</span></button>
      <button class="mat-mdc-button-base" id="off" disabled>Quitar</button>
      <div id="plain">Texto</div>`;
    document.body.append(host);
    TestBed.inject(PressFeedback);
  });

  afterEach(() => host.remove());

  it('marks the pressed button, also when the click lands on its label', () => {
    host.querySelector<HTMLElement>('#ok .mdc-button__label')!.click();
    expect(host.querySelector('#ok')!.classList).toContain(BUMP);
  });

  it('leaves disabled buttons and anything that is not pressable alone', () => {
    const plain = host.querySelector<HTMLElement>('#plain')!;
    plain.click();
    TestBed.inject(PressFeedback).bump(host.querySelector('#off'));
    expect(plain.classList).not.toContain(BUMP);
    expect(host.querySelector('#off')!.classList).not.toContain(BUMP);
  });

  it('removes the mark when the animation ends', () => {
    const ok = host.querySelector<HTMLElement>('#ok')!;
    ok.click();
    ok.dispatchEvent(new Event('animationend'));
    expect(ok.classList).not.toContain(BUMP);
  });
});
