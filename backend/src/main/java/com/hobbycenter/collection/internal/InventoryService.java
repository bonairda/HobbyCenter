package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.files.FileCatalog;

import io.swagger.v3.oas.annotations.media.Schema;

/** Inventario de lo que se tiene en un hobby (ADR-339): los datos; el PDF lo compone el navegador. */
@Service
class InventoryService {

	/**
	 * @param valueCents lo que valen todas sus copias; null si no se sabe
	 * @param grades copias graduadas («PSA 10 · 12345678»)
	 * @param photoUrl la foto propia, si la hay, o la portada
	 */
	record InventoryLineView(@Schema(requiredMode = REQUIRED) String title, String detail,
			@Schema(requiredMode = REQUIRED) int quantity, String condition,
			@Schema(requiredMode = REQUIRED) List<String> grades, @Schema(requiredMode = REQUIRED) List<String> languages,
			String location, LocalDate acquiredAt, Long paidCents, String paidCurrency, Long valueCents, String photoUrl) {
	}

	/** @param unvalued líneas sin valor conocido, que no suman */
	record InventoryView(@Schema(requiredMode = REQUIRED) String currency, @Schema(requiredMode = REQUIRED) long valueCents,
			@Schema(requiredMode = REQUIRED) int copies, @Schema(requiredMode = REQUIRED) int unvalued,
			@Schema(requiredMode = REQUIRED) List<InventoryLineView> lines) {
	}

	private record OwnCopies(List<String> grades, String photo) {
	}

	private final ValuationService valuation;

	private final HobbyRules rules;

	private final ItemRefs refs;

	private final JdbcClient jdbc;

	InventoryService(ValuationService valuation, HobbyRules rules, ItemRefs refs, JdbcClient jdbc) {
		this.valuation = valuation;
		this.rules = rules;
		this.refs = refs;
		this.jdbc = jdbc;
	}

	/** De más a menos valor; lo que no se sabe cuánto vale, al final. */
	@Transactional(readOnly = true)
	InventoryView of(UUID userId, List<UserItem> rows) {
		HobbyRules.Visibility vis = rules.visibility();
		List<UserItem> owned = rows.stream().filter(vis::inCollection).toList();
		ValuationService.Worths worths = valuation.worths(userId, owned);
		Map<UUID, ItemSummary> items = refs.summaries(owned.stream().map(UserItem::getItemId).toList());
		Map<UUID, OwnCopies> copies = copies(userId);
		List<InventoryLineView> lines = new ArrayList<>();
		long total = 0;
		int quantity = 0;
		int unvalued = 0;
		for (UserItem u : owned) {
			ItemSummary item = items.get(u.getItemId());
			if (item == null) {
				continue;
			}
			CollectionItemRef ref = refs.ref(item);
			OwnCopies own = copies.getOrDefault(u.getItemId(), new OwnCopies(List.of(), null));
			Long value = worths.byItem().get(u.getItemId());
			total += value == null ? 0 : value;
			unvalued += value == null ? 1 : 0;
			quantity += u.getQuantity();
			lines.add(new InventoryLineView(ref.title(), ref.detail(), u.getQuantity(),
					u.getCondition() == null ? null : u.getCondition().name(), own.grades(),
					u.getLanguages().entrySet().stream().filter(e -> e.getValue() > 0).map(Map.Entry::getKey).sorted().toList(),
					u.getLocation(), u.getAcquiredAt(), u.getPurchasePriceCents(), u.getCurrency(), value,
					own.photo() != null ? own.photo() : ref.coverUrl()));
		}
		lines.sort(Comparator.comparing(InventoryLineView::valueCents, Comparator.nullsLast(Comparator.reverseOrder()))
			.thenComparing(InventoryLineView::title));
		return new InventoryView(worths.currency(), total, quantity, unvalued, lines);
	}

	private Map<UUID, OwnCopies> copies(UUID userId) {
		Map<UUID, OwnCopies> out = new HashMap<>();
		jdbc.sql("""
				SELECT item_id, company, grade, certificate, photo_file_ids ->> 0 AS photo FROM item_copies
				WHERE user_id = :u ORDER BY created_at, id
				""").param("u", userId).query((rs, n) -> {
			OwnCopies before = out.getOrDefault(rs.getObject("item_id", UUID.class), new OwnCopies(List.of(), null));
			List<String> grades = new ArrayList<>(before.grades());
			if (rs.getString("company") != null) {
				String certificate = rs.getString("certificate");
				var grade = rs.getBigDecimal("grade");
				grades.add(rs.getString("company") + (grade == null ? "" : " " + grade.stripTrailingZeros().toPlainString())
						+ (certificate == null || certificate.isBlank() ? "" : " · " + certificate));
			}
			String photo = rs.getString("photo");
			out.put(rs.getObject("item_id", UUID.class), new OwnCopies(grades,
					before.photo() != null || photo == null ? before.photo() : FileCatalog.thumbUrl(UUID.fromString(photo))));
			return null;
		}).list();
		return out;
	}

}
