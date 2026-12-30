package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.collection.internal.SetService.Detail;
import com.hobbycenter.collection.internal.SetService.Member;
import com.hobbycenter.collection.internal.SetService.Progress;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.configuration.HobbyCatalog.HobbySummary;
import com.hobbycenter.shared.security.CurrentUser;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Coleccionar sets (ADR-116): explorar, ver un set, seguirlo y marcar lo que se tiene. */
@RestController
@RequestMapping("/api/v1")
class SetsController {

	/** Cómo sigue la persona el set; null si no lo sigue. */
	record SetFollowView(@Schema(requiredMode = REQUIRED) boolean goal, LocalDate goalDue,
			@Schema(requiredMode = REQUIRED) boolean alertOnSale, Instant completedAt) {
	}

	/**
	 * @param key clave del set para la URL ({@code card:…}, {@code series:…} o {@code list:…})
	 * @param kind CARD, SERIES o LIST (set propio)
	 * @param owned cuántos tiene quien mira (null sin sesión o si el hobby no lleva colección)
	 * @param duplicates copias de más (repetidas) de quien mira (null sin sesión)
	 * @param owner dueño de un set propio
	 * @param mine es un set propio de quien mira
	 * @param plain es una lista normal: se abre en {@code /lists/:id} (ADR-177)
	 */
	record SetSummaryView(@Schema(requiredMode = REQUIRED) String key, @Schema(requiredMode = REQUIRED) String kind,
			@Schema(requiredMode = REQUIRED) String name, String description,
			@Schema(requiredMode = REQUIRED) String hobby, String group, String groupLabel, CollectionItemRef cover,
			LocalDate releasedOn, @Schema(requiredMode = REQUIRED) int total, Integer owned, Integer duplicates,
			SetFollowView follow, String owner, @Schema(requiredMode = REQUIRED) boolean mine,
			@Schema(requiredMode = REQUIRED) boolean publicSet, @Schema(requiredMode = REQUIRED) boolean plain) {
	}

	/**
	 * @param quantity copias que tiene quien mira (0 si no lo tiene)
	 * @param rarityLabel etiqueta de la rareza en el idioma pedido
	 * @param facts sus valores en los atributos por los que se filtra (ADR-348)
	 * @param added la ha añadido el equipo a mano: en la fuente no está (ADR-379)
	 */
	record SetMemberView(@Schema(requiredMode = REQUIRED) CollectionItemRef item, String number, String rarity,
			String rarityLabel, @Schema(requiredMode = REQUIRED) int quantity,
			@Schema(requiredMode = REQUIRED) boolean inWishlist,
			@Schema(requiredMode = REQUIRED) Map<String, List<String>> facts,
			@Schema(requiredMode = REQUIRED) boolean added) {
	}

	record SetRarityView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String label,
			@Schema(requiredMode = REQUIRED) int total, @Schema(requiredMode = REQUIRED) int owned) {
	}

	/** @param coverChosen la portada la eligió la administración (ADR-173) */
	record SetDetailView(@Schema(requiredMode = REQUIRED) SetSummaryView set,
			@Schema(requiredMode = REQUIRED) List<SetMemberView> members,
			@Schema(requiredMode = REQUIRED) List<SetRarityView> rarities,
			@Schema(requiredMode = REQUIRED) boolean coverChosen) {
	}

	record SetGroupView(@Schema(requiredMode = REQUIRED) String code, @Schema(requiredMode = REQUIRED) String label) {
	}

	record SetExploreView(@Schema(requiredMode = REQUIRED) List<SetSummaryView> content,
			@Schema(requiredMode = REQUIRED) int page, @Schema(requiredMode = REQUIRED) int size,
			@Schema(requiredMode = REQUIRED) long totalElements,
			@Schema(requiredMode = REQUIRED) List<SetGroupView> groups) {
	}

	/** @param goalDue solo con {@code goal} */
	record SetFollowRequest(boolean goal, LocalDate goalDue, boolean alertOnSale) {
	}

	/** @param owned {@code true} los añade a la colección; {@code false} los quita */
	record SetMarkRequest(@NotNull @Size(min = 1, max = SetService.MAX_MARKS) List<UUID> itemIds, boolean owned) {
	}

	/** @param included {@code true} los añade al set; {@code false} los quita */
	record SetItemsRequest(@NotNull @Size(min = 1, max = SetService.MAX_MEMBERS) List<UUID> itemIds, boolean included) {
	}

	record SetWishlistResult(@Schema(requiredMode = REQUIRED) int added) {
	}

	private final SetService sets;

	private final ItemRefs refs;

	private final HobbyRules rules;

	SetsController(SetService sets, ItemRefs refs, HobbyRules rules) {
		this.sets = sets;
		this.refs = refs;
		this.rules = rules;
	}

	/** Todos los sets de un hobby: de cartas, series y sets propios públicos; los más nuevos primero. */
	@GetMapping("/hobbies/{hobby}/sets")
	SetExploreView exploreSets(@PathVariable String hobby, @RequestParam(required = false) String q,
			@RequestParam(required = false) String group, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "24") int size) {
		SetService.Explore e = sets.explore(hobby, q, group, page, size, CurrentUser.idIfPresent().orElse(null));
		Map<UUID, ItemSummary> covers = refs.summaries(e.page()
			.stream()
			.map(p -> p.set().coverItemId())
			.filter(java.util.Objects::nonNull)
			.toList());
		return new SetExploreView(e.page().stream().map(p -> summary(p, covers)).toList(), e.pageNumber(), e.size(),
				e.total(), e.groups().stream().map(g -> new SetGroupView(g.code(), g.label())).toList());
	}

	/** Un set con sus items en orden y, con sesión, lo que tengo de cada uno. */
	@GetMapping("/hobbies/{hobby}/sets/{key}")
	SetDetailView getSet(@PathVariable String hobby, @PathVariable String key) {
		Detail d = sets.detail(key, CurrentUser.idIfPresent().orElse(null));
		ensureHobby(d.progress(), hobby);
		Map<UUID, ItemSummary> items = d.items();
		List<SetMemberView> members = d.progress()
			.set()
			.members()
			.stream()
			.filter(m -> items.containsKey(m.itemId()))
			.map(m -> member(m, items.get(m.itemId()), d))
			.toList();
		return new SetDetailView(summary(d.progress(), items), members,
				d.rarities().stream().map(r -> new SetRarityView(r.code(), r.label(), r.total(), r.owned())).toList(),
				sets.coverChosen(d.progress().set()));
	}

	/** La sección «Listas» de un hobby: expansiones y series que sigo o he empezado y todas mis listas (ADR-177). */
	record ItemSetView(@Schema(requiredMode = REQUIRED) String key, @Schema(requiredMode = REQUIRED) String name) {
	}

	/** Las expansiones o series del catálogo en las que está un item, para ir a ellas desde su ficha. */
	@GetMapping("/items/{itemId}/sets")
	List<ItemSetView> listItemSets(@PathVariable UUID itemId) {
		UUID viewer = CurrentUser.idIfPresent().orElse(null);
		return sets.keysOf(itemId)
			.stream()
			.filter(k -> !k.startsWith("list:"))
			.flatMap(k -> sets.name(k, viewer).map(n -> new ItemSetView(k, n)).stream())
			.toList();
	}

	@GetMapping("/me/sets")
	List<SetSummaryView> listMySets(@RequestParam String hobby,
			@RequestParam(required = false) String section) {
		List<Progress> mine = new java.util.ArrayList<>(sets.mySets(CurrentUser.id(), hobby, section));
		mine.addAll(sets.myPlainLists(CurrentUser.id(), hobby, section));
		Map<UUID, ItemSummary> covers = refs.summaries(
				mine.stream().map(p -> p.set().coverItemId()).filter(java.util.Objects::nonNull).toList());
		return mine.stream().map(p -> summary(p, covers)).toList();
	}

	/** Sigo el set (o cambio cómo): objetivo con fecha y aviso cuando se venda lo que me falta. */
	@PutMapping("/me/sets/{key}/follow")
	SetSummaryView followSet(@PathVariable String key, @Valid @RequestBody SetFollowRequest request) {
		return summary(sets.follow(CurrentUser.id(), key, request.goal(), request.goalDue(), request.alertOnSale()));
	}

	@DeleteMapping("/me/sets/{key}/follow")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void unfollowSet(@PathVariable String key) {
		sets.unfollow(CurrentUser.id(), key);
	}

	/** Marca (añade a mi colección) o desmarca (quita de ella) items del set, hasta 500 de una vez. */
	@PostMapping("/me/sets/{key}/marks")
	SetSummaryView markSetItems(@PathVariable String key, @Valid @RequestBody SetMarkRequest request) {
		return summary(sets.mark(CurrentUser.id(), key, request.itemIds(), request.owned()));
	}

	/** Pone en mi wishlist todo lo que me falta del set. */
	@PostMapping("/me/sets/{key}/wishlist")
	SetWishlistResult wishlistSetMissing(@PathVariable String key) {
		return new SetWishlistResult(sets.wishlistMissing(CurrentUser.id(), key));
	}

	/** El equipo añade items a una expansión o serie del catálogo, o los quita de ella (ADR-379). */
	@PutMapping("/admin/sets/{key}/items")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("hasAuthority('content.item.write')")
	void editSetItems(@PathVariable String key, @Valid @RequestBody SetItemsRequest request) {
		sets.editItems(CurrentUser.id(), key, request.itemIds(), request.included());
	}

	/** Lo que se ha quitado a mano de una expansión o serie, lo último primero. */
	@GetMapping("/admin/sets/{key}/removed")
	@PreAuthorize("hasAuthority('content.item.write')")
	List<CollectionItemRef> listRemovedSetItems(@PathVariable String key) {
		return sets.removedItems(key).stream().map(refs::ref).toList();
	}

	private void ensureHobby(Progress p, String hobby) {
		String slug = rules.activeHobby(p.set().hobbyId()).map(HobbySummary::slug).orElse(null);
		if (!hobby.equals(slug)) {
			throw ApiException.notFound("Set");
		}
	}

	private SetMemberView member(Member m, ItemSummary item, Detail d) {
		return new SetMemberView(refs.ref(item), m.number(), m.rarity(),
				m.rarity() == null ? null : d.rarityLabels().getOrDefault(m.rarity(), m.rarity()),
				d.mine().quantities().getOrDefault(m.itemId(), 0), d.mine().wished().contains(m.itemId()), refs.facts(item),
				d.added().contains(m.itemId()));
	}

	private SetSummaryView summary(Progress p) {
		UUID cover = p.set().coverItemId();
		return summary(p, cover == null ? Map.of() : refs.summaries(List.of(cover)));
	}

	private SetSummaryView summary(Progress p, Map<UUID, ItemSummary> items) {
		SetService.SetInfo s = p.set();
		HobbySummary hobby = rules.activeHobby(s.hobbyId()).orElse(null);
		String slug = hobby == null ? null : hobby.slug();
		// Sin el módulo Colección no se cuenta lo que se tiene (ADR-312)
		boolean collects = hobby != null && hobby.moduleEnabled(HobbyRules.COLLECTION);
		ItemSummary cover = s.coverItemId() == null ? null : items.get(s.coverItemId());
		SetService.Follow f = p.follow();
		return new SetSummaryView(s.key().format(), s.key().kind().name(), s.name(), s.description(), slug, s.group(),
				sets.groupLabel(s), cover == null ? null : refs.ref(cover), s.releasedOn(), s.total(),
				collects ? p.owned() : null, collects ? p.duplicates() : null,
				f == null ? null : new SetFollowView(f.goal(), f.goalDue(), f.alertOnSale(), f.completedAt()), p.ownerUsername(),
				p.mine(), s.publicSet(), p.plain());
	}

}
