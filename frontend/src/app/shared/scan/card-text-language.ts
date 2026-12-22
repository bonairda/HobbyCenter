/**
 * En qué idioma está una carta, por lo que se lee en ella (ADR-215). Primero el código impreso junto
 * al de la colección («SVI ES», «FDN • EN»); si no, las palabras cortas que solo tiene cada idioma.
 * El lector solo sabe letras latinas: el japonés, el coreano y el chino no se reconocen, y ante la
 * duda no se dice ninguno.
 */
const PRINTED: Record<string, string> = {
  EN: 'EN',
  ES: 'ES',
  SP: 'ES',
  FR: 'FR',
  DE: 'DE',
  IT: 'IT',
  PT: 'PT',
  JP: 'JA',
  JA: 'JA',
};

const WORDS: Record<string, string> = {
  EN: 'the your you this that of from to and with if it its may damage attack attacks card cards deck hand turn each weakness resistance retreat target when whenever creature creatures opponent evolves',
  ES: 'el los las tu tus este esta del al una uno cada puedes si cartas carta baraja mano turno daño dano ataque debilidad resistencia retirada cuando criatura criaturas rival oponente evoluciona monstruo pokemon',
  FR: 'le les votre vous cette ce du des une dans et avec vos carte cartes main tour degats attaque faiblesse retraite quand lorsque creature creatures adversaire evolution infligez piochez',
  DE: 'der die das den dem dein deine du dieses dieser und mit ein eine einer karte karten hand zug schaden schadenspunkte angriff schwache resistenz ruckzug wenn kreatur kreaturen gegner gegners entwickelt',
  IT: 'il gli lo tuo tua tuoi questo questa del della un una ogni puoi se carte carta mazzo mano turno danni attacco debolezza ritirata quando creatura creature avversario evolve pesca infligge',
  PT: 'o os as seu sua seus este esta do da dos um uma cada voce pode se cartas carta baralho mao turno dano ataque fraqueza recuo quando criatura criaturas oponente evolui compre causa',
};

/** Cada palabra vale según en cuántos idiomas está: «carta» dice poco y «baraja», todo. */
const VOTES = new Map<string, Record<string, number>>();
for (const [language, words] of Object.entries(WORDS)) {
  for (const word of new Set(words.split(' '))) {
    VOTES.set(word, { ...VOTES.get(word), [language]: 1 });
  }
}
for (const votes of VOTES.values()) {
  const shared = Object.keys(votes).length;
  for (const language of Object.keys(votes)) votes[language] = 1 / shared ** 1.5;
}

export function cardTextLanguage(text: string): string | null {
  const printed =
    /\b[A-Z0-9]{3,4}\s*[•·.\-*]?\s*(EN|ES|SP|FR|DE|IT|PT|JP|JA)\b(?=\s*(?:\d|$|[^A-Za-z\s]|\s[A-Z]))/m.exec(
      text,
    );
  const words = text
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .toLowerCase()
    .split(/[^a-z]+/);
  const scores: Record<string, number> = {};
  for (const word of words) {
    for (const [language, vote] of Object.entries(VOTES.get(word) ?? {})) {
      scores[language] = (scores[language] ?? 0) + vote;
    }
  }
  const [first, second] = Object.entries(scores).sort((a, b) => b[1] - a[1]);
  const written = first && first[1] >= 2 && first[1] >= 1.6 * (second?.[1] ?? 0) ? first[0] : null;
  // Si el texto dice claramente otro idioma, el código estaba mal leído
  return written ?? (printed ? PRINTED[printed[1]] : null);
}
