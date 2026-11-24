import { Directive, ElementRef, HostListener, inject } from '@angular/core';
import { Camera, CameraResultType, CameraSource } from '@capacitor/camera';
import { isNativeApp } from '../core/native/platform';

/**
 * En la app móvil, un {@code <input type="file">} con esta directiva abre la cámara o la
 * galería del móvil (plugin de Capacitor) en lugar del selector de ficheros, y entrega la foto
 * al mismo {@code (change)} que ya tiene el input. En el navegador no cambia nada.
 */
@Directive({ selector: 'input[type=file][hcNativePhoto]' })
export class NativePhoto {
  private readonly input = inject<ElementRef<HTMLInputElement>>(ElementRef).nativeElement;

  @HostListener('click', ['$event'])
  protected onClick(event: Event): void {
    if (!isNativeApp()) return;
    event.preventDefault();
    void this.take();
  }

  private async take(): Promise<void> {
    try {
      const photo = await Camera.getPhoto({
        source: CameraSource.Prompt,
        resultType: CameraResultType.Uri,
        quality: 85,
        width: 2048,
        correctOrientation: true,
      });
      if (!photo.webPath) return;
      const blob = await (await fetch(photo.webPath)).blob();
      const type = blob.type || `image/${photo.format === 'png' ? 'png' : 'jpeg'}`;
      const file = new File([blob], `foto.${photo.format || 'jpg'}`, { type });
      const files = new DataTransfer();
      files.items.add(file);
      this.input.files = files.files;
      this.input.dispatchEvent(new Event('change', { bubbles: true }));
    } catch {
      // Cancelado o sin permiso: no se hace nada
    }
  }
}
