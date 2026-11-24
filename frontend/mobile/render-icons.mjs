// Genera los PNG del icono de HobbyCenter a partir de los SVG de mobile/assets:
// iconos de la PWA (public/icons, favicon) y las fuentes de @capacitor/assets para Android.
// Uso: node mobile/render-icons.mjs && npx capacitor-assets generate --android --assetPath mobile/assets
import sharp from 'sharp';
import { mkdirSync } from 'node:fs';

const icon = 'mobile/assets/icon.svg';
const foreground = 'mobile/assets/icon-foreground.svg';

for (const size of [72, 96, 128, 144, 152, 192, 384, 512]) {
  await sharp(icon, { density: 300 }).resize(size, size).png().toFile(`public/icons/icon-${size}x${size}.png`);
}
await sharp(icon, { density: 300 }).resize(48, 48).toFile('public/favicon.png');

mkdirSync('mobile/assets', { recursive: true });
await sharp(icon, { density: 300 }).resize(1024, 1024).png().toFile('mobile/assets/icon-only.png');
await sharp(foreground, { density: 300 }).resize(1024, 1024).png().toFile('mobile/assets/icon-foreground.png');
await sharp({ create: { width: 1024, height: 1024, channels: 4, background: '#5b4399' } }).png().toFile('mobile/assets/icon-background.png');
// Pantalla de arranque: el icono centrado sobre el fondo de la app
const logo = await sharp(icon, { density: 300 }).resize(640, 640).png().toBuffer();
for (const [name, bg] of [['splash.png', '#fef7ff'], ['splash-dark.png', '#141218']]) {
  await sharp({ create: { width: 2732, height: 2732, channels: 4, background: bg } })
    .composite([{ input: logo, gravity: 'center' }])
    .png()
    .toFile(`mobile/assets/${name}`);
}
console.log('icons rendered');
