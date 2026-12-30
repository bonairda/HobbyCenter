-- El estado de los juegos sigue a lo que se juega en Steam (ADR-382)

-- Desde cuándo tiene ese estado: lo puesto a mano después de jugar se respeta. null = no se sabe
ALTER TABLE user_items ADD COLUMN status_since timestamptz;

ALTER TABLE steam_accounts ADD COLUMN auto_status boolean NOT NULL DEFAULT true;

-- Novedades de la versión (ADR-060)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.40.0', DATE '2026-12-30', '{"es": "Tus juegos, siempre al día", "en": "Your games, always up to date"}', '[
  {"type": "NEW", "text": {"es": "Con Steam vinculado, lo pendiente pasa a «Jugando» en cuanto lo juegas, y vuelve a pendiente si pasas dos semanas sin entrar. Se puede quitar en la página de Steam.", "en": "With Steam linked, a pending game moves to “Playing” as soon as you play it, and back to pending after two weeks without opening it. You can turn it off on the Steam page."}},
  {"type": "IMPROVED", "text": {"es": "La cámara del móvil se ve en grande también sin pantalla completa, con la última carta y el total a los lados.", "en": "Your phone camera now looks big without going full screen too, with the last card and the total on each side."}},
  {"type": "IMPROVED", "text": {"es": "A pantalla completa, los controles están siempre en el centro y, en horizontal, la cámara llega a los bordes.", "en": "In full screen, the controls are always in the centre and, sideways, the camera reaches the edges."}}
]', true);
