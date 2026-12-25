-- 0.30.4 · Perfil personalizable: foto, banner y marcos que dan los logros (ADR-314)

ALTER TABLE profiles ADD COLUMN avatar_frame varchar(20);

-- Marco que se consigue con el logro; cómo se dibuja cada uno está en el frontend (frames.scss)
ALTER TABLE achievements ADD COLUMN frame varchar(20);

UPDATE achievements a SET frame = f.frame
FROM (VALUES ('FIRST_ITEM', 'BRONZE'), ('COLLECTOR_25', 'SILVER'), ('COLLECTOR_100', 'GOLD'),
             ('FINISHER_10', 'LAUREL'), ('CRITIC_10', 'STARS'), ('CONVERSATIONALIST', 'CHAT'),
             ('GOAL_REACHED_5', 'FLAME'), ('SET_COMPLETED_5', 'PRISM'), ('GAMER_10', 'PIXEL'),
             ('OTAKU_10', 'SAKURA'), ('DECK_BUILDER_100', 'ARCANE'), ('MASTER_BUILDER_5', 'BRICKS'),
             ('BOOKWORM_12', 'PAPER'), ('BINGE_WATCHER_20', 'FILM'), ('PAINTER_10', 'BRUSH'),
             ('MUSIC_LOVER_25', 'VINYL'), ('COMICS_READER_25', 'COMIC'), ('BOARD_GAMES_PLAYED_25', 'DICE')
     ) AS f (code, frame)
WHERE a.code = f.code;

UPDATE releases
SET title_i18n = '{"es": "Tu perfil a tu manera y mensajes más cómodos", "en": "Your profile your way, and easier messages"}',
    changes    = '[
  {"type": "NEW", "text": {"es": "Pon tu foto y tu banner tocándolos en tu perfil.", "en": "Set your photo and banner by tapping them on your profile."}},
  {"type": "NEW", "text": {"es": "Marcos para tu foto: cada uno se desbloquea con un logro y se ve en chats, foros y reseñas.", "en": "Frames for your photo: each one is unlocked by an achievement and shows in chats, forums and reviews."}}
]'::jsonb || changes::jsonb
WHERE version = '0.30.4';
