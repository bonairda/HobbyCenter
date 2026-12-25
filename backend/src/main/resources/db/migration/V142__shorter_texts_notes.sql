-- 0.30.3 · Textos sin repetir y ajustes que se guardan solos (ADR-307): novedades de la versión
UPDATE releases SET changes = (changes - 3) || '[
  {"type": "IMPROVED", "text": {"es": "Las preferencias se guardan solas al cambiarlas: apariencia, avisos, privacidad y lo que sale al registrar.", "en": "Preferences save by themselves when you change them: appearance, alerts, privacy and what is filled in when you record something."}},
  {"type": "IMPROVED", "text": {"es": "Textos más cortos y sin repetir lo mismo en la misma pantalla.", "en": "Shorter texts, without saying the same thing twice on a screen."}},
  {"type": "FIXED", "text": {"es": "En el móvil, «Mis datos» quedaba fuera de la pantalla en Ajustes. Ahora está en «Cuenta y seguridad».", "en": "On phones, “My data” was cut off the screen in Settings. It is now under “Account & security”."}}
]'::jsonb
WHERE version = '0.30.3';
