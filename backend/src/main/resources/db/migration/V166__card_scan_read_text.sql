-- Lo que se leyó en la carta, para reconocerla al revisar (ADR-361). Nunca la foto
ALTER TABLE card_scans ADD COLUMN read_text varchar(120);

INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.35.2', DATE '2026-12-29', '{"es": "Elegir la carta escaneada, más fácil", "en": "Picking a scanned card made easier"}', '[
  {"type": "IMPROVED", "text": {"es": "Cuando el escáner duda, las cartas posibles salen más grandes, con su nombre, rareza, ilustrador y precio, y con lo que se leyó en la tuya.", "en": "When the scanner is unsure, the possible cards are shown larger, with name, rarity, artist and price, plus what was read on yours."}},
  {"type": "NEW", "text": {"es": "Lo que enfoca la cámara del móvil se ve en el ordenador en vídeo, en tiempo real.", "en": "What your phone camera sees now plays on your computer as real-time video."}},
  {"type": "IMPROVED", "text": {"es": "La cámara del móvil se ve también en Escanear y al revisar las cartas, que además salen solas según las lees.", "en": "Your phone camera also shows in Scan and while reviewing cards, which now appear on their own as you read them."}}
]', true);
