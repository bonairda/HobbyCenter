import { Directive, input, output, signal } from '@angular/core';

const TYPES = ['image/jpeg', 'image/png', 'image/gif', 'image/webp'];

/**
 * Zona donde soltar imágenes arrastradas desde el ordenador (ADR-156). Entrega todas las que
 * valen; el marco y el texto de «suelta aquí» están en styles.scss.
 */
@Directive({
  selector: '[hcDropImages]',
  host: {
    class: 'hc-drop',
    '[class.dropping]': 'over()',
    '[attr.data-drop]': 'dropLabel()',
    '(dragenter)': 'onDrag($event)',
    '(dragover)': 'onDrag($event)',
    '(dragleave)': 'onLeave($event)',
    '(drop)': 'onDrop($event)',
    // Soltar fuera por poco abriría la imagen en el navegador y se perdería lo escrito
    '(document:dragover)': 'guard($event)',
    '(document:drop)': 'guard($event)',
  },
})
export class DropImages {
  /** Si se admite soltar ahora. */
  readonly hcDropImages = input(true);
  readonly dropLabel = input('');
  readonly dropped = output<File[]>();
  /** Se soltaron ficheros y ninguno es una imagen válida. */
  readonly refused = output<void>();
  protected readonly over = signal(false);

  protected onDrag(event: DragEvent): void {
    if (!this.hcDropImages() || !hasFiles(event)) return;
    event.preventDefault();
    event.dataTransfer!.dropEffect = 'copy';
    this.over.set(true);
  }

  protected onLeave(event: DragEvent): void {
    const zone = event.currentTarget as HTMLElement;
    if (!zone.contains(event.relatedTarget as Node | null)) this.over.set(false);
  }

  protected onDrop(event: DragEvent): void {
    this.over.set(false);
    if (!hasFiles(event)) return;
    event.preventDefault();
    if (!this.hcDropImages()) return;
    const files = [...event.dataTransfer!.files].filter((f) => TYPES.includes(f.type));
    if (files.length) this.dropped.emit(files);
    else this.refused.emit();
  }

  protected guard(event: DragEvent): void {
    if (hasFiles(event)) event.preventDefault();
  }
}

function hasFiles(event: DragEvent): boolean {
  return !!event.dataTransfer?.types.includes('Files');
}
