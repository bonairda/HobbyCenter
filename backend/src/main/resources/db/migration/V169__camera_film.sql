-- La cámara del móvil, en vídeo también fuera de la misma red (ADR-366)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.35.5', DATE '2026-12-29', '{"es": "La cámara del móvil, en vídeo desde cualquier red", "en": "Phone camera video on any network"}', '[
  {"type": "IMPROVED", "text": {"es": "La cámara del móvil se ve en vídeo en el ordenador aunque no estén en la misma wifi.", "en": "Your phone camera plays as video on the computer even on a different Wi-Fi."}},
  {"type": "FIXED", "text": {"es": "«Cámara no conectada» ya no se queda puesto con la cámara encendida.", "en": "“Camera not connected” no longer sticks while the camera is on."}},
  {"type": "IMPROVED", "text": {"es": "Cada noticia cita su fuente, con enlace a la original.", "en": "Every news story credits its source, with a link to the original."}}
]', true);
