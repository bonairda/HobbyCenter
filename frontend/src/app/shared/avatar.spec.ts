import { TestBed } from '@angular/core/testing';
import { Avatar } from './avatar';
import { avatarFrame } from './avatar-frames';
import { sizeFor } from './crop-dialog';

describe('foto de perfil (ADR-314)', () => {
  it('lleva la inicial y, si lo tiene, su marco', async () => {
    const f = TestBed.createComponent(Avatar);
    f.componentRef.setInput('name', 'bea');
    f.detectChanges();
    expect(f.nativeElement.textContent.trim()).toBe('B');
    expect(f.nativeElement.querySelector('.ring')).toBeNull();

    f.componentRef.setInput('frame', 'GOLD');
    f.detectChanges();
    await import('./avatar-frames');
    await f.whenStable();
    f.detectChanges();
    expect(f.nativeElement.querySelector('.ring')).not.toBeNull();
    expect(f.nativeElement.querySelectorAll('path').length).toBeGreaterThan(0);

    f.componentRef.setInput('frame', undefined);
    f.detectChanges();
    expect(f.nativeElement.querySelector('.ring')).toBeNull();
  });

  it('un marco que esta versión no conoce no rompe nada', () => {
    expect(avatarFrame('DEL_FUTURO')).toBeNull();
    expect(avatarFrame(null)).toBeNull();
  });

  it('la imagen siempre tapa el recorte', () => {
    expect(sizeFor(2, 1, 1)).toEqual({ w: 2, h: 1 });
    expect(sizeFor(0.5, 1, 1)).toEqual({ w: 1, h: 2 });
    expect(sizeFor(1.5, 4, 2).w).toBe(2);
    expect(sizeFor(1.5, 4, 1).h).toBeGreaterThan(1);
  });
});
