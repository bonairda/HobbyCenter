-- Fase 13 (cierre de pendientes): Pokémon TCG API y YGOPRODeck (Yu-Gi-Oh!) para el hobby TCG.
-- Solo datos (ADR-050): importan al mismo tipo CARD que Scryfall, con el atributo game.
-- Nacen inactivas; ninguna pide credenciales.

INSERT INTO integrations (id, code, name, hobby_id, target_content_type_id, mapping, active, schedule_cron)
VALUES ('01900000-0000-7000-8000-000000000922', 'POKEMONTCG', 'Pokémon TCG API',
        '01900000-0000-7000-8000-000000000901', '01900000-0000-7000-8000-000000000902',
        '{"rarities": {"Common": "COMMON", "Uncommon": "UNCOMMON", "Rare": "RARE", "Promo": "SPECIAL",
                       "Classic Collection": "SPECIAL"}}', false, '0 0 6 * * MON'),
       ('01900000-0000-7000-8000-000000000923', 'YGOPRODECK', 'YGOPRODeck (Yu-Gi-Oh!)',
        '01900000-0000-7000-8000-000000000901', '01900000-0000-7000-8000-000000000902',
        '{}', false, NULL);
