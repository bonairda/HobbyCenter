package com.hobbycenter.integration.internal;

import static com.hobbycenter.integration.internal.ConnectorHttp.encode;
import static com.hobbycenter.integration.internal.ConnectorHttp.text;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cómics y novelas gráficas (ADR-247; sin credenciales): los de Open Library. Una novela con una
 * adaptación en cómic también lleva esa materia, así que se piden los que además ha publicado una
 * editorial de cómics. El manga ya tiene su hobby.
 */
@Component
class OpenLibraryComicsConnector extends OpenLibraryConnector {

	static final String CODE = "OPENLIBRARY_COMICS";

	private static final String COMICS = "subject:(\"comics & graphic novels\" OR \"graphic novels\" OR \"comic books, strips, etc\""
			+ " OR \"comic books\" OR \"bandes dessinées\" OR \"cómics\" OR superheroes) AND NOT subject:manga";

	private static final int READERS = 3;

	private static final int NEW_COMICS = 200;

	/** Nombre para el filtro → cómo aparece entre las editoriales de Open Library. */
	private static final Map<String, Pattern> PUBLISHERS = new LinkedHashMap<>();

	private static final Map<String, Pattern> GENRES = new LinkedHashMap<>();

	/** Lo que se busca de cada editorial; va aparte porque la búsqueda no entiende de patrones. */
	private static final List<String> QUERIES = new ArrayList<>();

	private static void publisher(String name, String pattern, String... queries) {
		PUBLISHERS.put(name, Pattern.compile("\\b(?:" + pattern + ")\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
		for (String q : queries) {
			QUERIES.add('"' + q + '"');
		}
	}

	private static void genre(String code, String words) {
		GENRES.put(code, Pattern.compile("\\b(?:" + words + ")\\b"));
	}

	static {
		publisher("Marvel", "marvel", "marvel");
		publisher("DC Comics", "dc comics|dc", "dc comics");
		publisher("Vertigo", "vertigo", "vertigo");
		publisher("Image Comics", "image comics|image|skybound", "image comics", "skybound");
		publisher("Dark Horse", "dark horse", "dark horse");
		publisher("IDW", "idw", "idw");
		publisher("BOOM! Studios", "boom! studios|boom!? town|boom entertainment", "boom! studios");
		publisher("Dynamite", "dynamite", "dynamite");
		publisher("Oni Press", "oni press", "oni press");
		publisher("Titan Comics", "titan comics", "titan comics");
		publisher("Archie Comics", "archie", "archie");
		publisher("Valiant", "valiant", "valiant");
		publisher("Rebellion", "rebellion", "rebellion");
		publisher("Fantagraphics", "fantagraphics", "fantagraphics");
		publisher("Drawn & Quarterly", "drawn (?:&|and) quarterly", "drawn & quarterly");
		publisher("Top Shelf", "top shelf", "top shelf");
		publisher("First Second", "first second", "first second");
		publisher("Graphix", "graphix", "graphix");
		publisher("Pantheon", "pantheon", "pantheon");
		publisher("Andrews McMeel", "andrews,? (?:and )?mcmeel", "andrews mcmeel");
		publisher("Panini", "panini", "panini comics");
		publisher("ECC Ediciones", "ecc", "ecc");
		publisher("Norma Editorial", "norma", "norma editorial");
		publisher("Planeta Cómic", "planeta deagostini.*|planeta de agostini.*|planeta c[oó]mic", "planeta deagostini", "planeta cómic");
		publisher("Astiberri", "astiberri", "astiberri");
		publisher("La Cúpula", "(?:ediciones )?la c[uú]pula", "la cúpula");
		publisher("Salamandra Graphic", "salamandra graphic", "salamandra graphic");
		publisher("Reservoir Books", "reservoir books", "reservoir books");
		publisher("Dargaud", "dargaud", "dargaud");
		publisher("Dupuis", "dupuis", "dupuis");
		publisher("Casterman", "casterman", "casterman");
		publisher("Glénat", "gl[ée]nat", "glénat");
		publisher("Delcourt", "delcourt", "delcourt");
		publisher("Soleil", "soleil", "soleil");
		publisher("Le Lombard", "lombard", "lombard");
		publisher("Humanoids", "humanoids|humano[iï]des associ[ée]s", "humanoids");

		genre("SUPERHEROES", "superhero(?:es)?|super heroes?|superman|batman|spider-man|x-men|avengers|justice league");
		genre("SCI_FI", "science fiction|sci-fi|dystopias?");
		genre("FANTASY", "fantasy|magic|wizards|fairy tales|mythology");
		genre("HORROR", "horror|zombies|vampires|ghost stories|monsters");
		genre("CRIME", "crime|mystery|detectives?|noir|gangsters|thrillers?|suspense");
		genre("ADVENTURE", "adventure|adventures|adventure stories|action & adventure");
		genre("HUMOR", "humor|humour|humorous|satire|cartoons|wit and humor|jokes");
		genre("ROMANCE", "romance|love stories|dating");
		genre("BIOGRAPHY", "biography|autobiography|memoirs?|autobiographical");
		genre("HISTORICAL", "history|historical|world war,? .*|holocaust.*");
		genre("WAR", "war|war stories|soldiers");
		genre("WESTERN", "western|westerns|west \\(u\\.s\\.\\)");
		genre("LGBT", "lgbtq?.*|gay|gays|lesbians?|transgender.*|queer");
		genre("CHILDREN", "juvenile fiction|juvenile literature|children's fiction|children's stories");
	}

	private final Clock clock;

	OpenLibraryComicsConnector(IntegrationProperties props, JsonMapper json, Clock clock) {
		super(props, json, clock);
		this.clock = clock;
	}

	@Override
	public String code() {
		return CODE;
	}

	@Override
	String only() {
		return " AND " + COMICS;
	}

	/** Los que más gente tiene en su lista de lectura. */
	@Override
	public List<String> popular(Map<String, String> credentials, int limit) {
		Set<String> ids = new LinkedHashSet<>();
		collect(ids, limit, query("first_publish_year:[1925 TO *] AND readinglog_count:[" + READERS + " TO *]"), "docs");
		return List.copyOf(ids);
	}

	/** Lo publicado desde el año pasado que aún no está. */
	@Override
	public List<String> changedSince(Map<String, String> credentials, Collection<String> externalIds, Instant since) {
		if (externalIds.isEmpty()) {
			return List.of();
		}
		Set<String> ids = new LinkedHashSet<>();
		int year = clock.instant().atZone(ZoneOffset.UTC).getYear();
		collect(ids, NEW_COMICS, query("first_publish_year:[" + (year - 1) + " TO *]"), "docs");
		ids.removeAll(new HashSet<>(externalIds));
		return List.copyOf(ids);
	}

	private static String query(String more) {
		return "/search.json?fields=key&sort=readinglog&q=" + encode(COMICS + " AND NOT subject:\"classic literature\""
				+ " AND publisher:(" + String.join(" OR ", QUERIES) + ") AND NOT publisher:(viz OR \"yen press\" OR tokyopop"
				+ " OR \"kodansha comics\" OR \"recorded books\" OR \"brilliance audio\" OR \"listening library\") AND " + more);
	}

	@Override
	List<String> genres(List<String> subjects) {
		return genresOf(subjects);
	}

	static List<String> genresOf(List<String> subjects) {
		List<String> clean = subjects.stream().map(s -> s.toLowerCase(Locale.ROOT)).filter(s -> !s.startsWith("nyt:")).toList();
		return GENRES.entrySet()
			.stream()
			.filter(g -> clean.stream().anyMatch(s -> g.getValue().matcher(s).find()))
			.map(Map.Entry::getKey)
			.toList();
	}

	/** Solo las conocidas: entre las de una obra salen librerías, imprentas y la misma escrita de diez formas. */
	@Override
	void publisher(Map<String, Object> attributes, JsonNode publishers) {
		List<String> all = new ArrayList<>();
		publishers.forEach(p -> all.add(text(p)));
		attributes.put("publishers", publishersOf(all));
	}

	static List<String> publishersOf(List<String> names) {
		return PUBLISHERS.entrySet()
			.stream()
			.filter(p -> names.stream().anyMatch(n -> p.getValue().matcher(n).find()))
			.map(Map.Entry::getKey)
			.limit(10)
			.toList();
	}

}
