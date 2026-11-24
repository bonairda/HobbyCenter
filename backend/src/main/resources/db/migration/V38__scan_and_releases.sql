-- Fase 17: añadir items escaneando (ADR-059) y novedades por versión (ADR-060)

-- Códigos de barras que los usuarios han confirmado para un item (además de los atributos como isbn)
CREATE TABLE item_codes
(
    code       varchar(20) NOT NULL,
    item_id    uuid        NOT NULL REFERENCES items (id) ON DELETE CASCADE,
    added_by   uuid,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (code, item_id)
);
CREATE INDEX item_codes_item_idx ON item_codes (item_id);

-- Novedades de cada versión
CREATE TABLE releases
(
    version     varchar(20) PRIMARY KEY,
    released_on date        NOT NULL,
    title_i18n  jsonb       NOT NULL,
    changes     jsonb       NOT NULL DEFAULT '[]'::jsonb, -- [{"type": "NEW|IMPROVED|FIXED|SECURITY", "text": {"es", "en"}}]
    published   boolean     NOT NULL DEFAULT false,
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  uuid
);

INSERT INTO permissions (code, description)
VALUES ('system.release.manage', 'Publicar las novedades de cada versión');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.code IN ('ADMIN', 'SUPER_ADMIN') AND p.code = 'system.release.manage';

INSERT INTO menu_items (id, scope, audience, label_i18n, icon, route, required_module, required_permission, sort_order)
VALUES (gen_random_uuid(), 'HOBBY', 'ALL', '{"es": "Escanear", "en": "Scan"}', 'qr_code_scanner', '/h/:hobby/scan',
        'COLLECTION', NULL, 35),
       (gen_random_uuid(), 'MAIN', 'ALL', '{"es": "Novedades", "en": "What''s new"}', 'new_releases', '/changelog',
        NULL, NULL, 90),
       (gen_random_uuid(), 'ADMIN', 'AUTHENTICATED', '{"es": "Novedades", "en": "Release notes"}', 'new_releases',
        '/admin/releases', NULL, 'system.release.manage', 60);

-- Historial de versiones (una por fase)
INSERT INTO releases (version, released_on, title_i18n, changes, published) VALUES
('0.1.0', '2026-11-19', '{"es": "Primeros pasos", "en": "First steps"}', '[
  {"type": "NEW", "text": {"es": "HobbyCenter se puede instalar como aplicación web, en español e inglés.", "en": "HobbyCenter can be installed as a web app, in Spanish and English."}},
  {"type": "NEW", "text": {"es": "Tema claro y oscuro.", "en": "Light and dark theme."}}
]', true),
('0.2.0', '2026-11-19', '{"es": "Cuentas", "en": "Accounts"}', '[
  {"type": "NEW", "text": {"es": "Registro con verificación del email, inicio de sesión y recuperación de la contraseña.", "en": "Sign-up with email verification, sign-in and password recovery."}},
  {"type": "NEW", "text": {"es": "Perfil y ajustes de idioma, tema y privacidad.", "en": "Profile plus language, theme and privacy settings."}},
  {"type": "NEW", "text": {"es": "Descargar tus datos y borrar tu cuenta.", "en": "Download your data and delete your account."}}
]', true),
('0.3.0', '2026-11-19', '{"es": "Hobbies configurables", "en": "Configurable hobbies"}', '[
  {"type": "NEW", "text": {"es": "Explorar hobbies y menú adaptado a cada uno.", "en": "Explore hobbies with a menu tailored to each one."}},
  {"type": "NEW", "text": {"es": "Administración de hobbies, tipos de contenido y atributos.", "en": "Administration of hobbies, content types and attributes."}}
]', true),
('0.4.0', '2026-11-19', '{"es": "Catálogo", "en": "Catalog"}', '[
  {"type": "NEW", "text": {"es": "Catálogo de cada hobby con búsqueda y filtros.", "en": "Catalog for each hobby with search and filters."}},
  {"type": "NEW", "text": {"es": "Proponer items con imágenes y revisión de las propuestas.", "en": "Propose items with images, with a review of proposals."}}
]', true),
('0.5.0', '2026-11-19', '{"es": "Tu colección", "en": "Your collection"}', '[
  {"type": "NEW", "text": {"es": "Colección, wishlist, seguimiento y listas.", "en": "Collection, wishlist, tracking and lists."}},
  {"type": "NEW", "text": {"es": "Reportar contenido inadecuado.", "en": "Report inappropriate content."}}
]', true),
('0.6.0', '2026-11-19', '{"es": "Dashboards", "en": "Dashboards"}', '[
  {"type": "NEW", "text": {"es": "Dashboards con widgets, temas y plantillas, que puedes compartir.", "en": "Dashboards with widgets, themes and templates that you can share."}}
]', true),
('0.7.0', '2026-11-19', '{"es": "Videojuegos", "en": "Video games"}', '[
  {"type": "NEW", "text": {"es": "Hobby de videojuegos con el catálogo importado de IGDB.", "en": "Video games hobby with its catalog imported from IGDB."}}
]', true),
('0.8.0', '2026-11-19', '{"es": "Social", "en": "Social"}', '[
  {"type": "NEW", "text": {"es": "Seguir a otros usuarios, amistades y bloqueos.", "en": "Follow other users, friendships and blocking."}},
  {"type": "NEW", "text": {"es": "Actividad con comentarios, reacciones y notificaciones.", "en": "Activity feed with comments, reactions and notifications."}}
]', true),
('0.9.0', '2026-11-20', '{"es": "Avisos y entrar con Google", "en": "Alerts and Google sign-in"}', '[
  {"type": "NEW", "text": {"es": "Avisos por email y push en el navegador, con resumen diario o semanal.", "en": "Email and browser push alerts, with a daily or weekly digest."}},
  {"type": "NEW", "text": {"es": "Entrar con Google.", "en": "Sign in with Google."}}
]', true),
('0.10.0', '2026-11-20', '{"es": "Comunidades", "en": "Communities"}', '[
  {"type": "NEW", "text": {"es": "Comunidades con foros, temas, citas y menciones.", "en": "Communities with forums, topics, quotes and mentions."}}
]', true),
('0.11.0', '2026-11-21', '{"es": "Noticias", "en": "News"}', '[
  {"type": "NEW", "text": {"es": "Noticias de cada hobby, relacionadas con los items del catálogo.", "en": "News for each hobby, linked to catalog items."}}
]', true),
('0.12.0', '2026-11-22', '{"es": "Reseñas, estadísticas y logros", "en": "Reviews, stats and achievements"}', '[
  {"type": "NEW", "text": {"es": "Reseñas con nota y avisos de spoiler.", "en": "Reviews with a score and spoiler warnings."}},
  {"type": "NEW", "text": {"es": "Estadísticas de tu colección y logros.", "en": "Collection statistics and achievements."}}
]', true),
('0.13.0', '2026-11-23', '{"es": "Más hobbies", "en": "More hobbies"}', '[
  {"type": "NEW", "text": {"es": "Anime y manga, juegos de cartas, LEGO, libros, series y películas y Warhammer.", "en": "Anime and manga, trading card games, LEGO, books, TV and movies, and Warhammer."}}
]', true),
('0.14.0', '2026-11-23', '{"es": "Premium", "en": "Premium"}', '[
  {"type": "NEW", "text": {"es": "Suscripción Premium con 14 días de prueba: más espacio, temas e insignia.", "en": "Premium subscription with a 14-day trial: more space, themes and a badge."}}
]', true),
('0.15.0', '2026-11-23', '{"es": "Mercado", "en": "Marketplace"}', '[
  {"type": "NEW", "text": {"es": "Compraventa e intercambio entre usuarios, con ofertas y valoraciones.", "en": "Buy, sell and trade between users, with offers and feedback."}}
]', true),
('0.15.1', '2026-11-23', '{"es": "Correcciones y mejoras", "en": "Fixes and improvements"}', '[
  {"type": "IMPROVED", "text": {"es": "Filtros del catálogo con el número de items y orden por mejor valorados.", "en": "Catalog filters show item counts; sort by top rated."}},
  {"type": "NEW", "text": {"es": "Votar reseñas útiles y responderlas.", "en": "Vote reviews as helpful and reply to them."}},
  {"type": "FIXED", "text": {"es": "El tablero de seguimiento solo mostraba 100 items.", "en": "The tracking board only showed 100 items."}},
  {"type": "IMPROVED", "text": {"es": "Miniaturas de las imágenes: las páginas cargan más rápido.", "en": "Image thumbnails: pages load faster."}},
  {"type": "SECURITY", "text": {"es": "Descarga de noticias protegida frente a direcciones internas.", "en": "News downloads are protected against internal addresses."}}
]', true),
('0.16.0', '2026-11-24', '{"es": "App para Android", "en": "Android app"}', '[
  {"type": "NEW", "text": {"es": "App para Android con avisos en el móvil y enlaces que abren la app.", "en": "Android app with phone notifications and links that open the app."}},
  {"type": "NEW", "text": {"es": "Fotos con la cámara del móvil.", "en": "Take photos with your phone camera."}},
  {"type": "IMPROVED", "text": {"es": "Nuevo icono de HobbyCenter.", "en": "New HobbyCenter icon."}}
]', true),
('0.17.0', '2026-11-24', '{"es": "Escanear para añadir", "en": "Scan to add"}', '[
  {"type": "NEW", "text": {"es": "Escanea el código de barras de un juego, un set de LEGO o un libro para encontrarlo y añadirlo a tu colección.", "en": "Scan the barcode of a game, a LEGO set or a book to find it and add it to your collection."}},
  {"type": "NEW", "text": {"es": "Reconoce el nombre de una carta con la cámara.", "en": "Recognize a card name with the camera."}},
  {"type": "NEW", "text": {"es": "Página de novedades de cada versión.", "en": "Release notes for every version."}}
]', true);
