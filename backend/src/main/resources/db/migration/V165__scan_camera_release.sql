-- 0.35.1: el QR abre la app y la cámara del móvil se ve en el ordenador (ADR-359, ADR-360). Sin tablas

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.35.1', DATE '2026-12-28', '{"es": "La cámara del móvil, en el ordenador", "en": "Your phone camera on your computer"}', '[
  {"type": "NEW", "text": {"es": "Al escanear con el móvil, en el ordenador se ve también lo que enfoca la cámara. No se guarda nada y puedes quitarlo desde el móvil.", "en": "While you scan with your phone, your computer also shows what the camera sees. Nothing is saved and you can turn it off from the phone."}},
  {"type": "IMPROVED", "text": {"es": "El código QR para escanear abre la app si la tienes instalada.", "en": "The QR code for scanning opens the app if you have it installed."}}
]', true);
