package com.hobbycenter.integration.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Género de un disco a partir de los de MusicBrainz (ADR-234), que son unos dos mil («post-britpop»,
 * «melodic death metal»). Aquí se queda en los grandes; el detalle va aparte, como estilo.
 */
final class MusicGenres {

	private static final Map<String, Pattern> GENRES = new LinkedHashMap<>();

	private static void genre(String code, String words) {
		GENRES.put(code, Pattern.compile("\\b(?:" + words + ")\\b"));
	}

	static {
		genre("METAL", "metal|metalcore|deathcore|djent|grindcore");
		genre("PUNK", "punk|hardcore punk|post-hardcore|emo|screamo|oi|riot grrrl|ska punk");
		genre("ALTERNATIVE", "alternative|indie|grunge|shoegaze|britpop|post-britpop|post-rock|dream pop|new wave|post-punk|gothic rock|noise rock|slowcore");
		genre("ROCK", "rock|rockabilly|grunge|psychedelia|neo-psychedelia|aor|britpop");
		genre("POP", "pop|electropop|synth-pop|synthpop|britpop|k-pop|j-pop|c-pop|teen pop|europop|schlager");
		genre("ASIAN_POP", "k-pop|j-pop|c-pop|mandopop|cantopop|city pop|j-rock|k-rap|visual kei|anison|t-pop");
		genre("HIP_HOP", "hip hop|hip-hop|rap|trap|drill|grime|boom bap|g-funk|cloud rap|phonk");
		genre("RNB_SOUL", "r&b|rnb|rhythm & blues|soul|neo soul|motown|quiet storm|doo-wop");
		genre("FUNK_DISCO", "funk|disco|boogie|nu-disco|p-funk");
		genre("ELECTRONIC", "electronic|electronica|electro|techno|house|trance|drum and bass|dubstep|edm|idm|breakbeat|"
				+ "big beat|synthwave|downtempo|trip hop|hardstyle|garage|uk garage|electropop|synth-pop|synthpop|eurodance|dance|"
				+ "jungle|chillwave|vaporwave|hyperpop|electroclash|industrial|ebm");
		genre("AMBIENT", "ambient|new age|drone|lo-fi|chillout|lounge");
		genre("JAZZ", "jazz|bebop|hard bop|swing|big band|bossa nova|fusion|ragtime");
		genre("BLUES", "blues");
		genre("CLASSICAL", "classical|opera|baroque|romantic classical|orchestral|symphony|chamber music|choral|modern classical|minimalism|gregorian chant");
		genre("FOLK", "folk|singer-songwriter|americana|celtic|bluegrass|indie folk|fado|canción de autor|nueva canción|nueva trova");
		genre("COUNTRY", "country|bluegrass|americana|honky tonk|outlaw country");
		genre("REGGAE", "reggae|ska|dub|dancehall|rocksteady|ragga");
		genre("FLAMENCO", "flamenco|nuevo flamenco|copla|rumba|rumba flamenca|rumba catalana");
		genre("LATIN", "latin|reggaeton|reggaetón|salsa|bachata|merengue|cumbia|tango|bolero|mariachi|ranchera|corrido|corridos|"
				+ "corrido tumbado|norteño|banda|vallenato|dembow|latin pop|bossa nova|samba|mpb|sertanejo|trap latino|"
				+ "rock en español|nueva trova|nueva canción|son cubano|neoperreo|funk carioca|forró");
		genre("WORLD", "world|afrobeat|afrobeats|amapiano|highlife|qawwali|bollywood|klezmer|gamelan|raï|balkan|african");
		genre("GOSPEL", "gospel|christian|ccm|worship|spiritual|spirituals");
		genre("SOUNDTRACK", "soundtrack|film score|score|video game music|musical|show tunes|stage & screen|film soundtrack");
		genre("EXPERIMENTAL", "experimental|avant-garde|noise|musique concrète|free improvisation|industrial|art pop|art rock");
		genre("SPOKEN", "comedy|spoken word|stand-up comedy|audiobook|audio drama|hörspiel|poetry");
		genre("KIDS", "children's music|kids|nursery rhymes");
	}

	private MusicGenres() {
	}

	/** @param styles los del disco, del más votado al menos */
	static List<String> of(List<String> styles, List<String> secondaryTypes) {
		List<String> out = new ArrayList<>();
		if (secondaryTypes.contains("Soundtrack")) {
			out.add("SOUNDTRACK");
		}
		for (String style : styles) {
			String s = style.toLowerCase(Locale.ROOT);
			GENRES.forEach((code, words) -> {
				if (!out.contains(code) && words.matcher(s).find()) {
					out.add(code);
				}
			});
		}
		return out.size() > 5 ? List.copyOf(out.subList(0, 5)) : List.copyOf(out);
	}

}
