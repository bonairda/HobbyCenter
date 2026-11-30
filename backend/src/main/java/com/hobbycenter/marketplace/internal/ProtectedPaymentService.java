package com.hobbycenter.marketplace.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hobbycenter.shared.Ids;
import com.hobbycenter.shared.cluster.ClusterLock;
import com.hobbycenter.shared.web.ApiException;

/**
 * Pago protegido del mercado (ADR-106), PREPARADO Y DESACTIVADO. El comprador paga en HobbyCenter;
 * el dinero queda retenido y se entrega al vendedor cuando el comprador confirma que lo ha recibido
 * o acaba el plazo desde el envío; una disputa lo congela y su resolución lo entrega o lo devuelve.
 * <p>
 * Mientras {@link ProtectedPaymentsProperties#enabled()} sea false o no haya pasarela, nada de esto se
 * usa: no se crea ningún pago y los cambios de estado de las transacciones no hacen nada aquí.
 */
@Service
@Transactional
class ProtectedPaymentService {

	private static final Logger log = LoggerFactory.getLogger(ProtectedPaymentService.class);

	enum Status {

		REQUIRES_PAYMENT, HELD, DISPUTED, RELEASED, REFUNDED, CANCELLED, FAILED;

		private static final Map<Status, Set<Status>> NEXT = Map.of(REQUIRES_PAYMENT,
				Set.of(HELD, CANCELLED, FAILED), HELD, Set.of(DISPUTED, RELEASED, REFUNDED), DISPUTED,
				Set.of(RELEASED, REFUNDED), RELEASED, Set.of(), REFUNDED, Set.of(), CANCELLED, Set.of(), FAILED,
				Set.of());

		boolean canMoveTo(Status next) {
			return NEXT.get(this).contains(next);
		}

		boolean open() {
			return this == REQUIRES_PAYMENT || this == HELD || this == DISPUTED;
		}

	}

	record Payment(UUID id, UUID transactionId, UUID buyerId, UUID sellerId, long amountCents, long feeCents,
			String currency, Status status, String providerPaymentId, Instant holdUntil) {
	}

	/** @param checkoutUrl adónde ir a pagar (solo al empezar) */
	record Started(Payment payment, String checkoutUrl) {
	}

	/** Lo que la web necesita saber: si se ofrece y con qué condiciones. */
	record Config(boolean enabled, int feePercent, int holdDays) {
	}

	private final JdbcClient jdbc;

	private final PaymentGateway gateway;

	private final ProtectedPaymentsProperties props;

	private final Clock clock;

	ProtectedPaymentService(JdbcClient jdbc, PaymentGateway gateway, ProtectedPaymentsProperties props, Clock clock) {
		this.jdbc = jdbc;
		this.gateway = gateway;
		this.props = props;
		this.clock = clock;
	}

	/** Comisión de la plataforma, redondeada al céntimo. */
	static long fee(long amountCents, int percent) {
		return Math.round(amountCents * percent / 100.0);
	}

	boolean enabled() {
		return props.enabled() && gateway.available();
	}

	Config config() {
		return new Config(enabled(), props.feePercent(), (int) props.hold().toDays());
	}

	/** El comprador empieza a pagar una transacción acordada con importe. */
	Started start(UUID buyerId, UUID transactionId, String returnUrl) {
		if (!enabled()) {
			throw ApiException.conflict("protected-payments-disabled", "Protected payments are not available");
		}
		record Tx(UUID seller, UUID buyer, Long amount, String currency, String status) {
		}
		Tx tx = jdbc.sql("SELECT seller_id, buyer_id, amount_cents, currency, status FROM marketplace_transactions WHERE id = :id")
			.param("id", transactionId)
			.query((rs, n) -> new Tx(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
					(Long) rs.getObject(3), rs.getString(4), rs.getString(5)))
			.optional()
			.filter(t -> t.buyer().equals(buyerId))
			.orElseThrow(() -> ApiException.notFound("Transaction"));
		if (!"AGREED".equals(tx.status()) || tx.amount() == null || tx.amount() <= 0) {
			throw ApiException.unprocessable("not-payable", "Only agreed transactions with an amount can be paid");
		}
		if (sellerAccount(tx.seller()).isEmpty()) {
			throw ApiException.unprocessable("seller-cannot-receive", "The seller cannot receive protected payments yet");
		}
		Optional<Payment> existing = byTransaction(transactionId);
		if (existing.isPresent() && existing.get().status() != Status.CANCELLED
				&& existing.get().status() != Status.FAILED) {
			throw ApiException.conflict("payment-exists", "This transaction already has a payment");
		}
		existing.ifPresent(p -> jdbc.sql("DELETE FROM marketplace_payments WHERE id = :id").param("id", p.id()).update());
		UUID id = Ids.newId();
		long fee = fee(tx.amount(), props.feePercent());
		PaymentGateway.Charge charge = gateway.charge(id, tx.amount(), fee, tx.currency(), returnUrl);
		jdbc.sql("""
				INSERT INTO marketplace_payments (id, transaction_id, buyer_id, seller_id, amount_cents, fee_cents, currency,
				                                  status, provider, provider_payment_id)
				VALUES (:id, :tx, :buyer, :seller, :amount, :fee, :currency, 'REQUIRES_PAYMENT', :provider, :ref)
				""")
			.param("id", id)
			.param("tx", transactionId)
			.param("buyer", buyerId)
			.param("seller", tx.seller())
			.param("amount", tx.amount())
			.param("fee", fee)
			.param("currency", tx.currency())
			.param("provider", gateway.provider())
			.param("ref", charge.providerPaymentId())
			.update();
		jdbc.sql("""
				UPDATE marketplace_transactions SET payment_provider = :provider, payment_reference = :ref, fee_cents = :fee,
				       updated_at = now()
				WHERE id = :tx
				""")
			.param("provider", gateway.provider())
			.param("ref", charge.providerPaymentId())
			.param("fee", fee)
			.param("tx", transactionId)
			.update();
		return new Started(find(id), charge.checkoutUrl());
	}

	/** La pasarela confirma el cobro (webhook): el dinero queda retenido. */
	void markPaid(String providerPaymentId) {
		Payment p = jdbc.sql("SELECT * FROM marketplace_payments WHERE provider_payment_id = :ref")
			.param("ref", providerPaymentId)
			.query(this::map)
			.optional()
			.orElseThrow(() -> ApiException.notFound("Payment"));
		move(p, Status.HELD, "paid_at");
	}

	/** Mi pago de una transacción (como comprador o vendedor). */
	@Transactional(readOnly = true)
	Optional<Payment> ofTransaction(UUID userId, UUID transactionId) {
		return byTransaction(transactionId).filter(p -> p.buyerId().equals(userId) || p.sellerId().equals(userId));
	}

	/**
	 * Sigue a la transacción: al enviarla empieza el plazo; al confirmarse la recepción se entrega; en
	 * disputa se congela; al cancelarse se devuelve. Sin pago protegido no hace nada.
	 */
	void onTransactionStatus(UUID transactionId, String status) {
		Optional<Payment> found = byTransaction(transactionId);
		if (found.isEmpty()) {
			return;
		}
		Payment p = found.get();
		switch (status) {
			case "SHIPPED" -> {
				if (p.status() == Status.HELD) {
					jdbc.sql("UPDATE marketplace_payments SET hold_until = :until, updated_at = now() WHERE id = :id")
						.param("until", Timestamp.from(clock.instant().plus(props.hold())))
						.param("id", p.id())
						.update();
				}
			}
			case "COMPLETED" -> {
				if (p.status() == Status.HELD || p.status() == Status.DISPUTED) {
					release(p);
				}
			}
			case "DISPUTED" -> {
				if (p.status() == Status.HELD) {
					move(p, Status.DISPUTED, null);
				}
			}
			case "CANCELLED" -> {
				if (p.status() == Status.HELD || p.status() == Status.DISPUTED) {
					gateway.refund(p.providerPaymentId());
					move(p, Status.REFUNDED, "refunded_at");
				}
				else if (p.status() == Status.REQUIRES_PAYMENT) {
					move(p, Status.CANCELLED, null);
				}
			}
			default -> {
				// sin efecto en el pago
			}
		}
	}

	/** Entrega lo retenido cuyo plazo ha acabado sin disputa. @return pagos entregados */
	int releaseExpired() {
		List<Payment> due = jdbc.sql("""
				SELECT * FROM marketplace_payments WHERE status = 'HELD' AND hold_until IS NOT NULL AND hold_until <= :now
				ORDER BY hold_until LIMIT 500
				""").param("now", Timestamp.from(clock.instant())).query(this::map).list();
		due.forEach(this::release);
		return due.size();
	}

	@Scheduled(cron = "${hobbycenter.marketplace.protected-payments.release-cron:0 45 * * * *}", zone = "UTC")
	void hourly() {
		if (!enabled()) {
			return;
		}
		try {
			ClusterLock.exclusively("marketplace.protected-payments", Duration.ofMinutes(20), () -> {
				int released = releaseExpired();
				log.info("Protected payments: {} released after the hold period", released);
			});
		}
		catch (RuntimeException ex) {
			log.warn("Protected payments release failed", ex);
		}
	}

	// --- Internos -------------------------------------------------------------------------

	private void release(Payment p) {
		String account = sellerAccount(p.sellerId())
			.orElseThrow(() -> ApiException.unprocessable("seller-cannot-receive", "The seller has no payout account"));
		String transfer = gateway.release(p.providerPaymentId(), account, p.amountCents() - p.feeCents(), p.currency());
		move(p, Status.RELEASED, "released_at");
		jdbc.sql("UPDATE marketplace_payments SET provider_transfer_id = :t WHERE id = :id")
			.param("t", transfer)
			.param("id", p.id())
			.update();
	}

	private void move(Payment p, Status next, String timeColumn) {
		if (!p.status().canMoveTo(next)) {
			throw ApiException.conflict("payment-state", "Payment " + p.status() + " cannot become " + next);
		}
		jdbc.sql("UPDATE marketplace_payments SET status = :s, updated_at = now()"
				+ (timeColumn == null ? "" : ", " + timeColumn + " = now()") + " WHERE id = :id AND status = :from")
			.param("s", next.name())
			.param("from", p.status().name())
			.param("id", p.id())
			.update();
	}

	private Optional<String> sellerAccount(UUID sellerId) {
		return jdbc.sql("SELECT provider_account_id FROM seller_payout_accounts WHERE user_id = :u AND status = 'ACTIVE'")
			.param("u", sellerId)
			.query(String.class)
			.optional();
	}

	private Optional<Payment> byTransaction(UUID transactionId) {
		return jdbc.sql("SELECT * FROM marketplace_payments WHERE transaction_id = :tx")
			.param("tx", transactionId)
			.query(this::map)
			.optional();
	}

	private Payment find(UUID id) {
		return jdbc.sql("SELECT * FROM marketplace_payments WHERE id = :id").param("id", id).query(this::map).single();
	}

	private Payment map(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
		Timestamp hold = rs.getTimestamp("hold_until");
		return new Payment(rs.getObject("id", UUID.class), rs.getObject("transaction_id", UUID.class),
				rs.getObject("buyer_id", UUID.class), rs.getObject("seller_id", UUID.class), rs.getLong("amount_cents"),
				rs.getLong("fee_cents"), rs.getString("currency"), Status.valueOf(rs.getString("status")),
				rs.getString("provider_payment_id"), hold == null ? null : hold.toInstant());
	}

}
