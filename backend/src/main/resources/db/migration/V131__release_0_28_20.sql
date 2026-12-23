-- 0.28.20 · Noticias de los dashboards como una portada (ADR-274).
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.28.20', DATE '2026-12-23', '{"es": "Noticias de portada", "en": "Front-page news"}', '[
  {"type": "IMPROVED", "text": {"es": "En los dashboards, las noticias parecen una portada: la última a lo grande y las demás en titulares, con su imagen.", "en": "On dashboards, news looks like a front page: the latest one big and the rest as headlines, with their picture."}},
  {"type": "FIXED", "text": {"es": "La «x» de las etiquetas de una noticia vuelve a estar en su sitio.", "en": "The “x” on a news story''s tags is back in its place."}}
]'::jsonb, true);
