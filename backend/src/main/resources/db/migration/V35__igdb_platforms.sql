-- Deuda técnica · IGDB: también se importan plataformas (tipo PLATFORM, ids «platform:N»).
UPDATE integrations SET mapping = mapping || '{"platformType": "PLATFORM"}'::jsonb WHERE code = 'IGDB';
