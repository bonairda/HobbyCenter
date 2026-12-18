package com.hobbycenter.collection.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionEvents.DonationCancelled;
import com.hobbycenter.collection.CollectionEvents.DonationOffered;
import com.hobbycenter.collection.CollectionEvents.DonationReceived;
import com.hobbycenter.collection.CollectionTransfers;
import com.hobbycenter.collection.internal.CollectionDtos.ListDetailView;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.cluster.RateLimiter;
import com.hobbycenter.shared.web.ApiException;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Donar a la lista de otra persona algo de la propia colección (ADR-167). Al ofrecerlo sale de la
 * colección de quien lo da y queda pendiente; cuando quien la recibe confirma que le ha llegado, entra
 * en la suya. Si se cancela, quien lo daba dice si aún lo tiene: vuelve a su colección o se queda
 * fuera. Los cambios de estado son actualizaciones condicionales (ADR-111).
 */
@Service
@Transactional
class DonationService {

	private static final int OFFERS_PER_HOUR = 60;

	private final JdbcClient jdbc;

	private final ListService lists;

	private final ItemRefs refs;

	private final CollectionTransfers transfers;

	private final UserDirectory users;

	private final RateLimiter limiter;

	private final ApplicationEventPublisher events;

	DonationService(JdbcClient jdbc, ListService lists, ItemRefs refs, CollectionTransfers transfers,
			UserDirectory users, RateLimiter limiter, ApplicationEventPublisher events) {
		this.jdbc = jdbc;
		this.lists = lists;
		this.refs = refs;
		this.transfers = transfers;
		this.users = users;
		this.limiter = limiter;
		this.events = events;
	}

	/**
	 * @param mine la ofrezco yo
	 * @param canConfirm soy quien la recibe y está pendiente
	 * @param needsDecision se canceló y tengo que decir si aún la tengo
	 * @param stillHas tras cancelar: null sin decidir; true, volvió a la colección; false, se quedó fuera
	 */
	record DonationView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) UUID listId,
			@Schema(requiredMode = REQUIRED) UUID itemId, @Schema(requiredMode = REQUIRED) String itemTitle,
			@Schema(requiredMode = REQUIRED) String donorUsername, String donorDisplayName,
			@Schema(requiredMode = REQUIRED, description = "PENDING, RECEIVED o CANCELLED") String status,
			@Schema(requiredMode = REQUIRED) boolean mine, @Schema(requiredMode = REQUIRED) boolean canConfirm,
			@Schema(requiredMode = REQUIRED) boolean needsDecision, Boolean stillHas,
			@Schema(requiredMode = REQUIRED) Instant createdAt, Instant resolvedAt) {
	}

	record DonationRequest(@Schema(requiredMode = REQUIRED) UUID itemId) {
	}

	/** @param stillHas solo al cancelar quien la da (o al decidir después): ¿aún la tengo? */
	record DonationDecision(Boolean stillHas) {
	}

	private record Row(UUID id, UUID listId, UUID itemId, UUID donorId, UUID recipientId, String status,
			UUID cancelledBy, Boolean stillHas, Instant createdAt, Instant resolvedAt) {
	}

	/** Ofrecer a la lista algo que tengo en la colección: sale de ella hasta que se reciba o se cancele. */
	DonationView offer(UUID donorId, UUID listId, UUID itemId) {
		ListDetailView list = lists.detail(listId, Optional.of(donorId));
		if (list.mine()) {
			throw ApiException.unprocessable("cannot-target-self", "The list is already yours");
		}
		if (list.items().stream().noneMatch(e -> e.item().id().equals(itemId))) {
			throw ApiException.notFound("Item");
		}
		// Que nadie la ofrezca dos veces a la vez: se bloquea su fila de la colección
		Integer quantity = jdbc.sql("""
				SELECT quantity FROM user_items
				WHERE user_id = :u AND item_id = :i AND deleted_at IS NULL AND in_collection FOR UPDATE
				""").param("u", donorId).param("i", itemId).query(Integer.class).optional().orElse(null);
		if (quantity == null || quantity < 1) {
			throw ApiException.unprocessable("not-in-collection", "Only items in your collection can be donated");
		}
		if (!limiter.tryAcquire("donation|" + donorId, OFFERS_PER_HOUR, Duration.ofHours(1))) {
			throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate-limited", "Too many requests, try again later");
		}
		UUID recipient = users.byUsername(list.ownerUsername())
			.map(PublicUser::id)
			.orElseThrow(() -> ApiException.notFound("List"));
		UUID id = jdbc.sql("""
				INSERT INTO list_donations (list_id, item_id, donor_id, recipient_id) VALUES (:l, :i, :d, :r)
				ON CONFLICT DO NOTHING RETURNING id
				""")
			.param("l", listId)
			.param("i", itemId)
			.param("d", donorId)
			.param("r", recipient)
			.query(UUID.class)
			.optional()
			.orElseThrow(() -> ApiException.conflict("donation-pending", "You already offered this item"));
		transfers.giveAway(donorId, itemId, 1);
		events.publishEvent(new DonationOffered(recipient, donorId, id, title(itemId), list.name(), route(listId)));
		return view(find(id), donorId);
	}

	/** Las de esa lista: quien la tiene las ve todas; quien dona, las suyas. */
	@Transactional(readOnly = true)
	List<DonationView> ofList(UUID viewerId, UUID listId) {
		ListDetailView list = lists.detail(listId, Optional.of(viewerId));
		String filter = list.mine() ? "" : " AND donor_id = :viewer";
		return jdbc.sql("SELECT * FROM list_donations WHERE list_id = :l" + filter + " ORDER BY created_at DESC LIMIT 200")
			.param("l", listId)
			.param("viewer", viewerId)
			.query(DonationService::row)
			.list()
			.stream()
			.map(r -> view(r, viewerId))
			.toList();
	}

	/** Quien la recibe confirma que le ha llegado: entra en su colección. */
	DonationView received(UUID recipientId, UUID donationId) {
		Row row = jdbc.sql("""
				UPDATE list_donations SET status = 'RECEIVED', resolved_at = now()
				WHERE id = :id AND recipient_id = :u AND status = 'PENDING' RETURNING *
				""").param("id", donationId).param("u", recipientId).query(DonationService::row).optional()
			.orElseThrow(() -> ApiException.notFound("Donation"));
		transfers.receive(recipientId, row.itemId(), 1, null, null, null);
		events.publishEvent(new DonationReceived(row.donorId(), recipientId, row.id(), title(row.itemId()),
				route(row.listId())));
		return view(row, recipientId);
	}

	/**
	 * Cancelar una pendiente. Si la cancela quien la da, dice ya si aún la tiene; si la cancela quien la
	 * recibe, se le pregunta después a quien la daba.
	 */
	DonationView cancel(UUID userId, UUID donationId, Boolean stillHas) {
		Row before = find(donationId);
		boolean donor = before.donorId().equals(userId);
		if (!donor && !before.recipientId().equals(userId)) {
			throw ApiException.notFound("Donation");
		}
		if (donor && stillHas == null) {
			throw ApiException.badRequest("validation", "stillHas: required when the donor cancels");
		}
		Row row = jdbc.sql("""
				UPDATE list_donations SET status = 'CANCELLED', cancelled_by = :u, still_has = :still, resolved_at = now()
				WHERE id = :id AND status = 'PENDING' AND (donor_id = :u OR recipient_id = :u) RETURNING *
				""")
			.param("id", donationId)
			.param("u", userId)
			.param("still", donor ? stillHas : null, java.sql.Types.BOOLEAN)
			.query(DonationService::row)
			.optional()
			.orElseThrow(() -> ApiException.conflict("donation-closed", "The donation is no longer pending"));
		if (donor && Boolean.TRUE.equals(stillHas)) {
			transfers.receive(userId, row.itemId(), 1, null, null, null);
		}
		events.publishEvent(new DonationCancelled(row.donorId(), userId, row.id(), title(row.itemId()),
				route(row.listId()), !donor));
		return view(row, userId);
	}

	/** Tras cancelarla quien la recibía: quien la daba dice si aún la tiene (vuelve a su colección) o no. */
	DonationView decide(UUID donorId, UUID donationId, boolean stillHas) {
		Row row = jdbc.sql("""
				UPDATE list_donations SET still_has = :still
				WHERE id = :id AND donor_id = :u AND status = 'CANCELLED' AND still_has IS NULL RETURNING *
				""")
			.param("id", donationId)
			.param("u", donorId)
			.param("still", stillHas)
			.query(DonationService::row)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Donation"));
		if (stillHas) {
			transfers.receive(donorId, row.itemId(), 1, null, null, null);
		}
		return view(row, donorId);
	}

	/** Las que esperan que decida si aún las tengo (para avisarme). */
	@Transactional(readOnly = true)
	List<DonationView> waitingForMe(UUID donorId) {
		return jdbc.sql("""
				SELECT * FROM list_donations
				WHERE donor_id = :u AND status = 'CANCELLED' AND still_has IS NULL ORDER BY resolved_at DESC LIMIT 100
				""").param("u", donorId).query(DonationService::row).list().stream().map(r -> view(r, donorId)).toList();
	}

	// --- Internos -----------------------------------------------------------------------------

	private Row find(UUID id) {
		return jdbc.sql("SELECT * FROM list_donations WHERE id = :id")
			.param("id", id)
			.query(DonationService::row)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Donation"));
	}

	private String title(UUID itemId) {
		ItemSummary item = refs.summaries(Set.of(itemId)).get(itemId);
		return item == null ? "" : ItemRefs.title(item);
	}

	private static String route(UUID listId) {
		return "/lists/" + listId;
	}

	private DonationView view(Row r, UUID viewer) {
		PublicUser donor = users.byId(r.donorId()).orElse(null);
		boolean mine = r.donorId().equals(viewer);
		return new DonationView(r.id(), r.listId(), r.itemId(), title(r.itemId()),
				donor == null ? "" : donor.username(), donor == null ? null : donor.displayName(), r.status(), mine,
				r.recipientId().equals(viewer) && "PENDING".equals(r.status()),
				mine && "CANCELLED".equals(r.status()) && r.stillHas() == null, r.stillHas(), r.createdAt(),
				r.resolvedAt());
	}

	private static Row row(ResultSet rs, int n) throws SQLException {
		java.sql.Timestamp resolved = rs.getTimestamp("resolved_at");
		return new Row(rs.getObject("id", UUID.class), rs.getObject("list_id", UUID.class),
				rs.getObject("item_id", UUID.class), rs.getObject("donor_id", UUID.class),
				rs.getObject("recipient_id", UUID.class), rs.getString("status"), rs.getObject("cancelled_by", UUID.class),
				(Boolean) rs.getObject("still_has"), rs.getTimestamp("created_at").toInstant(),
				resolved == null ? null : resolved.toInstant());
	}

}
