package com.hobbycenter.collection.internal;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.collection.CollectionEvents.LoanDue;
import com.hobbycenter.collection.internal.CollectionDtos.CollectionItemRef;
import com.hobbycenter.content.ItemCatalog.ItemSummary;
import com.hobbycenter.identity.UserDirectory;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.cluster.ClusterLock;
import com.hobbycenter.shared.safety.ContentGuard;
import com.hobbycenter.shared.web.ApiException;

/**
 * Préstamos (ADR-104): a quién se ha dejado una copia (una persona de HobbyCenter o un nombre),
 * desde cuándo y hasta cuándo, con aviso opcional el día del plazo. Si es alguien de la app, lo ve
 * en «Me han prestado» (y puede ocultarlo si no le corresponde).
 */
@Service
@Transactional
public class LoanService {

	private static final Logger log = LoggerFactory.getLogger(LoanService.class);

	static final int MAX_ACTIVE = 500;

	record Loan(UUID id, UUID ownerId, UUID itemId, UUID borrowerId, String borrowerName, LocalDate lentOn,
			LocalDate dueOn, boolean remind, String notes, LocalDate returnedOn) {
	}

	record LoanData(UUID itemId, String borrowerUsername, String borrowerName, LocalDate lentOn, LocalDate dueOn,
			boolean remind, String notes) {
	}

	/** @param borrower la persona de la app (si lo es); {@code owner}: quien lo prestó */
	record LoanWithRefs(Loan loan, CollectionItemRef item, PublicUser owner, PublicUser borrower) {
	}

	private final JdbcClient jdbc;

	private final UserItemRepository userItems;

	private final ItemRefs refs;

	private final UserDirectory users;

	private final ContentGuard guard;

	private final ApplicationEventPublisher events;

	private final Clock clock;

	LoanService(JdbcClient jdbc, UserItemRepository userItems, ItemRefs refs, UserDirectory users, ContentGuard guard,
			ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.userItems = userItems;
		this.refs = refs;
		this.users = users;
		this.guard = guard;
		this.events = events;
		this.clock = clock;
	}

	/** Lo que he prestado: primero lo que sigue fuera; luego lo devuelto en el último año. */
	@Transactional(readOnly = true)
	List<LoanWithRefs> lent(UUID ownerId, UUID itemId) {
		return withRefs(jdbc.sql("""
				SELECT * FROM item_loans WHERE owner_id = :u
				  AND (returned_on IS NULL OR returned_on >= :since)
				""" + (itemId == null ? "" : " AND item_id = :i") + """
				 ORDER BY returned_on DESC NULLS FIRST, lent_on DESC LIMIT 500
				""")
			.params(itemId == null ? Map.of("u", ownerId, "since", Date.valueOf(LocalDate.now(clock).minusYears(1)))
					: Map.of("u", ownerId, "since", Date.valueOf(LocalDate.now(clock).minusYears(1)), "i", itemId))
			.query(this::map)
			.list());
	}

	/** «Me han prestado»: lo que otras personas me han dejado y aún no he devuelto. */
	@Transactional(readOnly = true)
	List<LoanWithRefs> borrowed(UUID userId) {
		return withRefs(jdbc.sql("""
				SELECT * FROM item_loans WHERE borrower_id = :u AND returned_on IS NULL AND NOT borrower_hidden
				ORDER BY lent_on DESC LIMIT 500
				""").param("u", userId).query(this::map).list());
	}

	LoanWithRefs create(UUID ownerId, LoanData d) {
		if (d.itemId() == null) {
			throw ApiException.badRequest("validation", "itemId: required");
		}
		UserItem copy = userItems.find(ownerId, d.itemId())
			.filter(UserItem::isInCollection)
			.orElseThrow(() -> ApiException.unprocessable("not-in-collection", "You can only lend what you own"));
		UUID borrowerId = null;
		String name = d.borrowerName() == null || d.borrowerName().isBlank() ? null : d.borrowerName().strip();
		if (d.borrowerUsername() != null && !d.borrowerUsername().isBlank()) {
			PublicUser b = users.byUsername(d.borrowerUsername().strip().replaceFirst("^@", ""))
				.filter(u -> !u.id().equals(ownerId) && users.canViewProfile(u, ownerId))
				.orElseThrow(() -> ApiException.notFound("User"));
			borrowerId = b.id();
			name = null;
		}
		if (borrowerId == null && name == null) {
			throw ApiException.badRequest("validation", "borrowerUsername or borrowerName: required");
		}
		if (name != null && name.length() > 80) {
			throw ApiException.badRequest("validation", "borrowerName: up to 80 characters");
		}
		String notes = d.notes() == null || d.notes().isBlank() ? null : d.notes().strip();
		if (notes != null && notes.length() > 1000) {
			throw ApiException.badRequest("validation", "notes: up to 1000 characters");
		}
		LocalDate lentOn = d.lentOn() == null ? LocalDate.now(clock) : d.lentOn();
		if (lentOn.isAfter(LocalDate.now(clock).plusDays(1))) {
			throw ApiException.unprocessable("day-in-future", "The day cannot be in the future");
		}
		if (d.dueOn() != null && d.dueOn().isBefore(lentOn)) {
			throw ApiException.badRequest("validation", "dueOn: on or after lentOn");
		}
		long active = jdbc.sql("SELECT count(*) FROM item_loans WHERE owner_id = :u AND returned_on IS NULL")
			.param("u", ownerId)
			.query(Long.class)
			.single();
		if (active >= MAX_ACTIVE) {
			throw ApiException.unprocessable("too-many-loans", "Up to 500 active loans");
		}
		String text = (name == null ? "" : name) + (notes == null ? "" : " " + notes);
		if (!text.isBlank()) {
			guard.check(ownerId, ContentGuard.Kind.JOURNAL, text);
		}
		UUID id = Ids.newId();
		jdbc.sql("""
				INSERT INTO item_loans (id, owner_id, item_id, borrower_id, borrower_name, lent_on, due_on, remind, notes,
				                        created_at)
				VALUES (:id, :owner, :item, :borrower, :name, :lent, :due, :remind, :notes, :now)
				""")
			.param("id", id)
			.param("owner", ownerId)
			.param("item", copy.getItemId())
			.param("borrower", borrowerId)
			.param("name", name)
			.param("lent", Date.valueOf(lentOn))
			.param("due", d.dueOn() == null ? null : Date.valueOf(d.dueOn()), java.sql.Types.DATE)
			.param("remind", d.remind() && d.dueOn() != null)
			.param("notes", notes)
			.param("now", Timestamp.from(clock.instant()))
			.update();
		LoanWithRefs created = withRefs(List.of(find(id))).getFirst();
		if (borrowerId != null) {
			events.publishEvent(new com.hobbycenter.collection.CollectionEvents.LoanRecorded(ownerId, borrowerId, id,
					created.item() == null ? "" : created.item().title()));
		}
		return created;
	}

	/** Lo marca como devuelto (lo puede hacer quien lo prestó o quien lo tiene). */
	LoanWithRefs markReturned(UUID userId, UUID id) {
		Loan loan = find(id);
		if (!userId.equals(loan.ownerId()) && !userId.equals(loan.borrowerId())) {
			throw ApiException.notFound("Loan");
		}
		jdbc.sql("UPDATE item_loans SET returned_on = :d WHERE id = :id AND returned_on IS NULL")
			.param("d", Date.valueOf(LocalDate.now(clock)))
			.param("id", id)
			.update();
		return withRefs(List.of(find(id))).getFirst();
	}

	/** Quien lo prestó lo borra; quien aparece como prestatario solo lo oculta de su lista. */
	void delete(UUID userId, UUID id) {
		Loan loan = find(id);
		if (userId.equals(loan.ownerId())) {
			jdbc.sql("DELETE FROM item_loans WHERE id = :id").param("id", id).update();
		}
		else if (userId.equals(loan.borrowerId())) {
			jdbc.sql("UPDATE item_loans SET borrower_hidden = true WHERE id = :id").param("id", id).update();
		}
		else {
			throw ApiException.notFound("Loan");
		}
	}

	// --- Recordatorio -----------------------------------------------------------------------

	@Scheduled(cron = "${hobbycenter.collection.loan-reminders-cron:0 0 8 * * *}", zone = "UTC")
	void dailyReminders() {
		try {
			ClusterLock.exclusively("collection.loan-reminders", Duration.ofMinutes(30), () -> {
				int sent = remindDue(LocalDate.now(clock));
				log.info("Loan reminders: {} sent", sent);
			});
		}
		catch (RuntimeException ex) {
			log.warn("Loan reminders failed", ex);
		}
	}

	/** Avisa (una vez) de los préstamos cuyo plazo acaba hoy o ya ha pasado. @return avisos */
	int remindDue(LocalDate today) {
		List<Loan> due = jdbc.sql("""
				SELECT * FROM item_loans WHERE remind AND returned_on IS NULL AND reminded_at IS NULL AND due_on <= :today
				ORDER BY due_on LIMIT 1000
				""").param("today", Date.valueOf(today)).query(this::map).list();
		int sent = 0;
		for (LoanWithRefs l : withRefs(due)) {
			int claimed = jdbc.sql("UPDATE item_loans SET reminded_at = :now WHERE id = :id AND reminded_at IS NULL")
				.param("now", Timestamp.from(clock.instant()))
				.param("id", l.loan().id())
				.update();
			if (claimed > 0) {
				String borrower = l.borrower() != null
						? (l.borrower().displayName() != null ? l.borrower().displayName() : l.borrower().username())
						: l.loan().borrowerName();
				events.publishEvent(new LoanDue(l.loan().ownerId(), l.loan().id(), l.loan().itemId(),
						l.item() == null ? "" : l.item().title(), borrower == null ? "" : borrower));
				sent++;
			}
		}
		return sent;
	}

	// --- Datos personales -------------------------------------------------------------------

	List<Map<String, Object>> export(UUID userId) {
		return jdbc.sql("""
				SELECT item_id, borrower_id, borrower_name, lent_on, due_on, remind, notes, returned_on, created_at
				FROM item_loans WHERE owner_id = :u ORDER BY lent_on
				""").param("u", userId).query().listOfRows();
	}

	void anonymize(UUID userId) {
		jdbc.sql("DELETE FROM item_loans WHERE owner_id = :u").param("u", userId).update();
		jdbc.sql("UPDATE item_loans SET borrower_id = NULL, borrower_name = '—' WHERE borrower_id = :u")
			.param("u", userId)
			.update();
	}

	// --- Internos -------------------------------------------------------------------------

	private Loan find(UUID id) {
		return jdbc.sql("SELECT * FROM item_loans WHERE id = :id")
			.param("id", id)
			.query(this::map)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Loan"));
	}

	private List<LoanWithRefs> withRefs(List<Loan> loans) {
		if (loans.isEmpty()) {
			return List.of();
		}
		Set<UUID> people = new HashSet<>();
		loans.forEach(l -> {
			people.add(l.ownerId());
			if (l.borrowerId() != null) {
				people.add(l.borrowerId());
			}
		});
		Map<UUID, PublicUser> byId = users.byIds(people);
		Map<UUID, ItemSummary> items = refs.summaries(loans.stream().map(Loan::itemId).distinct().toList());
		List<LoanWithRefs> out = new ArrayList<>();
		for (Loan l : loans) {
			ItemSummary item = items.get(l.itemId());
			out.add(new LoanWithRefs(l, item == null ? null : refs.ref(item), byId.get(l.ownerId()),
					l.borrowerId() == null ? null : byId.get(l.borrowerId())));
		}
		return out;
	}

	private Loan map(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		Date due = rs.getDate("due_on");
		Date returned = rs.getDate("returned_on");
		return new Loan(rs.getObject("id", UUID.class), rs.getObject("owner_id", UUID.class),
				rs.getObject("item_id", UUID.class), rs.getObject("borrower_id", UUID.class),
				rs.getString("borrower_name"), rs.getDate("lent_on").toLocalDate(),
				due == null ? null : due.toLocalDate(), rs.getBoolean("remind"), rs.getString("notes"),
				returned == null ? null : returned.toLocalDate());
	}

}
