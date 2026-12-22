-- 0.28.10: modo feria (ADR-227) y el escáner, solo el escáner (ADR-226)
-- Cómo acabó lo que la app empezó en el navegador del sistema (ADR-229)
CREATE TABLE app_returns
(
    state_hash varchar(64) PRIMARY KEY,  -- SHA-256 del state
    path       bytea       NOT NULL,     -- cifrada: lleva un código de un solo uso
    expires_at timestamptz NOT NULL      -- 2 minutos
);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.10', DATE '2026-12-22', '{"es": "Modo feria", "en": "Fair mode"}', '[
  {"type": "NEW", "text": {"es": "Modo feria, para cambiar cartas cara a cara: escanea lo que das y lo que recibes y mira al momento quién sale ganando. Te avisa si buscas la carta que te ofrecen, si ya la tienes o si te quedas sin copias. Está en «Añadir», dentro de un juego de cartas, y en «Intercambios».", "en": "Fair mode, for trading cards face to face: scan what you give and what you get, and see at once who comes out ahead. It tells you if you want the card you are offered, if you already have it, or if you will have no copies left. Find it under Add, inside a card game, and in Trades."}},
  {"type": "FIXED", "text": {"es": "En la app, entrar con Google teniendo la verificación en dos pasos ya pide el código. Antes te devolvía a la pantalla de acceso sin decir nada.", "en": "In the app, signing in with Google when you use two-step verification now asks for the code. Before, it took you back to the sign-in screen without a word."}},
  {"type": "IMPROVED", "text": {"es": "La barra de abajo del móvil tiene siempre los mismos cinco botones. El del centro lleva a lo del hobby en el que estás y, fuera de ellos, abre un menú rápido.", "en": "The bottom bar on phones always has the same five buttons. The middle one takes you to things for the hobby you are in and, outside of them, opens a quick menu."}},
  {"type": "IMPROVED", "text": {"es": "Al crear una cuenta, la contraseña se escribe dos veces y se puede ver.", "en": "When creating an account you type the password twice, and you can show it."}},
  {"type": "NEW", "text": {"es": "Un intercambio a medias se queda guardado en el móvil, aunque cierres la app o te quedes sin conexión.", "en": "An unfinished trade stays saved on your phone, even if you close the app or lose your connection."}},
  {"type": "IMPROVED", "text": {"es": "Al escanear en el móvil solo se ve el escáner desde que entras, también mientras se enciende la cámara o si falta el permiso.", "en": "When you scan on a phone you only see the scanner from the start, even while the camera turns on or if permission is missing."}},
  {"type": "IMPROVED", "text": {"es": "Cuando hay una versión nueva, la app te avisa y pasa a ella sola al cambiar de pantalla. Ya no hace falta cerrarla y volver a abrirla.", "en": "When there is a new version, the app tells you and moves to it when you change screens. You no longer need to close and reopen it."}}
]'::jsonb, true);
