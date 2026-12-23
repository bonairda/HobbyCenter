-- 0.28.21 · La página de noticias, también como una portada (ADR-275).
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.21', DATE '2026-12-23', '{"es": "Portada en Noticias", "en": "A front page for News"}', '[
  {"type": "IMPROVED", "text": {"es": "La página de noticias de cada hobby también es una portada: la última a lo grande y las demás en titulares, con su imagen al lado.", "en": "Each hobby''s news page is a front page too: the latest story big and the rest as headlines, with their picture beside them."}}
]'::jsonb, true);
