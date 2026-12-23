import { FAN_ITEM, fanLayout } from './fan-layout';

describe('fanLayout', () => {
  for (const width of [320, 360, 390, 430, 600]) {
    it(`reparte de 1 a 18 entradas sin pisarse ni salirse a ${width} px`, () => {
      for (let count = 1; count <= 18; count++) {
        const spots = fanLayout(count, width);
        expect(spots.length).toBe(count);
        spots.forEach((a, i) => {
          expect(Math.abs(a.x) + FAN_ITEM.width / 2).toBeLessThanOrEqual(width / 2);
          // Por encima de la barra y sin tapar el botón (29 px de radio)
          expect(a.y - FAN_ITEM.height / 2).toBeGreaterThan(29);
          for (const b of spots.slice(0, i)) {
            const apart =
              Math.abs(a.x - b.x) >= FAN_ITEM.width || Math.abs(a.y - b.y) >= FAN_ITEM.height;
            expect(apart, `${count}: ${JSON.stringify([a, b])}`).toBe(true);
          }
        });
      }
    });
  }
});
