/**
 * El marco de todo lo que enfoca una cámara, la de aquí o la del móvil (ADR-374): filo con la chispa,
 * esquinas de visor y su halo. Va en los `styles` de quien lo use.
 */
export const LENS = `
  .lens {
    --lens: var(--hc-spark-from);
    --corner: linear-gradient(#000 0 0);
    position: relative;
    border-radius: var(--hc-radius);
    box-shadow: 0 14px 48px -18px color-mix(in srgb, var(--hc-spark-to) 80%, transparent);
    &::before,
    &::after {
      content: '';
      position: absolute;
      inset: 0;
      z-index: 1;
      box-sizing: border-box;
      border-radius: inherit;
      pointer-events: none;
    }
    &::before {
      padding: 2px;
      background: var(--hc-spark);
      opacity: 0.6;
      mask:
        linear-gradient(#000 0 0) content-box exclude,
        linear-gradient(#000 0 0);
    }
    &::after {
      border: 4px solid var(--lens);
      mask:
        var(--corner) 0 0 / 36px 36px no-repeat,
        var(--corner) 100% 0 / 36px 36px no-repeat,
        var(--corner) 0 100% / 36px 36px no-repeat,
        var(--corner) 100% 100% / 36px 36px no-repeat;
    }
  }
`;

/** La mesa de escanear: lo que enfoca a un lado y lo que sale al otro; en estrecho, uno debajo de otro. */
export const DESK = `
  .desk {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: 16px;
    @media (min-width: 1000px) {
      grid-template-columns: minmax(300px, auto) minmax(300px, 1fr);
      gap: 32px;
      align-items: start;
      .eye {
        position: sticky;
        top: 80px;
      }
    }
  }
  .eye,
  .out {
    min-width: 0;
  }
  .eye.hc-scan-stage,
  .eye .hc-scan-stage {
    width: 440px;
    max-width: 100%;
  }
  /* Con la cámara apagada, el marco sigue ahí con lo que se puede hacer */
  .idle {
    box-sizing: border-box;
    display: grid;
    place-content: center;
    justify-items: center;
    gap: 10px;
    max-width: 440px;
    min-height: 340px;
    padding: 28px 20px;
    background:
      radial-gradient(
        90% 70% at 50% 0,
        color-mix(in srgb, var(--hc-hobby, var(--mat-sys-primary)) 22%, transparent),
        transparent
      ),
      var(--mat-sys-surface-container-low);
    > mat-icon {
      width: 56px;
      height: 56px;
      margin-bottom: 6px;
      font-size: 56px;
      color: var(--lens);
    }
  }
  .none {
    display: grid;
    place-items: center;
    align-content: center;
    gap: 8px;
    min-height: 338px;
    margin: 0;
    border: 1px dashed var(--mat-sys-outline-variant);
    border-radius: var(--hc-radius);
    color: var(--mat-sys-on-surface-variant);
    @media (max-width: 999.98px) {
      display: none;
    }
  }
`;
