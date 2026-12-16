-- Novedades de la 0.27.6: HobbyCenter solo se ve con cuenta (ADR-130)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.27.6', DATE '2026-12-16', '{"es": "Solo con cuenta", "en": "Members only"}', '[
  {"type": "IMPROVED", "text": {"es": "Para ver HobbyCenter hay que entrar con una cuenta: catálogo, perfiles, listas, comunidades, mercado y tiendas ya no se ven sin ella. Los enlaces que compartas piden entrar y después llevan a su sitio.", "en": "You now need an account to see HobbyCenter: the catalogue, profiles, lists, communities, marketplace and shops are no longer visible without one. Links you share ask to sign in and then go to the right place."}}
]'::jsonb, true);
