package com.hobbycenter.notification.internal;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

import com.hobbycenter.configuration.HobbyCatalog;
import com.hobbycenter.configuration.HobbyCatalog.ContentTypeSummary;
import com.hobbycenter.content.ContentEvents.ItemPublished;
import com.hobbycenter.content.ContentEvents.ItemRejected;
import com.hobbycenter.moderation.ModerationEvents.UserWarned;
import com.hobbycenter.engagement.EngagementEvents.ReviewReplied;
import com.hobbycenter.community.CommunityEvents.JoinApproved;
import com.hobbycenter.community.CommunityEvents.JoinRequested;
import com.hobbycenter.community.CommunityEvents.PostReplied;
import com.hobbycenter.community.CommunityEvents.UserMentionedInPost;
import com.hobbycenter.billing.BillingEvents.PremiumEnded;
import com.hobbycenter.billing.BillingEvents.PremiumPaymentFailed;
import com.hobbycenter.billing.BillingEvents.PremiumStarted;
import com.hobbycenter.billing.BillingEvents.PremiumTrialEnding;
import com.hobbycenter.engagement.EngagementEvents.AchievementUnlocked;
import com.hobbycenter.engagement.EngagementEvents.GoalReached;
import com.hobbycenter.collection.CollectionEvents.LoanDue;
import com.hobbycenter.marketplace.MarketplaceEvents.MessagePosted;
import com.hobbycenter.marketplace.MarketplaceEvents.OfferAccepted;
import com.hobbycenter.marketplace.MarketplaceEvents.OfferClosed;
import com.hobbycenter.marketplace.MarketplaceEvents.OfferReceived;
import com.hobbycenter.marketplace.MarketplaceEvents.OfferRejected;
import com.hobbycenter.marketplace.MarketplaceEvents.TransactionUpdated;
import com.hobbycenter.shops.ShopEvents.ReservationMessagePosted;
import com.hobbycenter.shops.ShopEvents.ShopEventCancelled;
import com.hobbycenter.shops.ShopEvents.ReservationUpdated;
import com.hobbycenter.content.ItemCatalog;
import com.hobbycenter.identity.SocialGraph;
import com.hobbycenter.identity.events.IdentityEvents.FriendRequestAccepted;
import com.hobbycenter.identity.events.IdentityEvents.FriendRequestSent;
import com.hobbycenter.identity.StaffDirectory;
import com.hobbycenter.identity.events.IdentityEvents.UserFollowed;
import com.hobbycenter.social.SocialEvents.ActivityCommented;
import com.hobbycenter.social.SocialEvents.ActivityReacted;
import com.hobbycenter.social.SocialEvents.UserMentioned;

/**
 * Crea notificaciones in-app a partir de eventos (después del commit, entrega fiable de
 * Modulith). No se notifica a uno mismo, ni si hay un bloqueo entre actor y
 * destinatario, ni si el destinatario desactivó ese tipo.
 */
@Component
class NotificationListeners {

	private final NotificationStore store;

	private final SocialGraph graph;

	private final ItemCatalog items;

	private final HobbyCatalog catalog;

	private final Clock clock;

	private final NotificationStream stream;

	private final DeliveryStore deliveries;

	private final WebPushSender push;

	private final FcmSender fcm;

	private final StaffDirectory staff;

	NotificationListeners(NotificationStore store, SocialGraph graph, ItemCatalog items, HobbyCatalog catalog,
			Clock clock, NotificationStream stream, DeliveryStore deliveries, WebPushSender push, FcmSender fcm,
			StaffDirectory staff) {
		this.staff = staff;
		this.fcm = fcm;
		this.deliveries = deliveries;
		this.push = push;
		this.stream = stream;
		this.store = store;
		this.graph = graph;
		this.items = items;
		this.catalog = catalog;
		this.clock = clock;
	}

	@ApplicationModuleListener
	void on(UserFollowed e) {
		notify(e.followeeId(), NotificationType.NEW_FOLLOWER, e.followerId(), Map.of());
	}

	@ApplicationModuleListener
	void on(FriendRequestSent e) {
		notify(e.addresseeId(), NotificationType.FRIEND_REQUEST, e.requesterId(),
				Map.of("requestId", e.requestId().toString()));
	}

	@ApplicationModuleListener
	void on(FriendRequestAccepted e) {
		notify(e.requesterId(), NotificationType.FRIEND_ACCEPTED, e.addresseeId(), Map.of());
	}

	@ApplicationModuleListener
	void on(ActivityCommented e) {
		notify(e.activityActorId(), NotificationType.ACTIVITY_COMMENT, e.authorId(),
				Map.of("activityId", e.activityId().toString(), "commentId", e.commentId().toString()));
	}

	@ApplicationModuleListener
	void on(ActivityReacted e) {
		notify(e.activityActorId(), NotificationType.ACTIVITY_REACTION, e.userId(),
				Map.of("activityId", e.activityId().toString(), "reaction", e.reaction()));
	}

	@ApplicationModuleListener
	void on(UserMentioned e) {
		notify(e.mentionedUserId(), NotificationType.MENTION, e.authorId(),
				Map.of("activityId", e.activityId().toString(), "commentId", e.commentId().toString()));
	}

	/** Propuesta publicada por moderación (no las altas propias ni las importaciones). */
	@ApplicationModuleListener
	void on(ItemPublished e) {
		if (e.authorId() != null && !e.authorId().equals(e.actorId())) {
			notify(e.authorId(), NotificationType.PROPOSAL_PUBLISHED, null, item(e.itemId(), null));
		}
	}

	// --- Comunidad (Fase 10) ------------------------------------------------------------

	@ApplicationModuleListener
	void on(PostReplied e) {
		Map<String, Object> payload = community(e.communitySlug(), e.topicId(), e.postId(), e.title());
		// A quien se menciona en la respuesta ya le llega ese aviso: uno por mensaje, no dos
		if (!e.mentionedIds().contains(e.topicAuthorId())) {
			notify(e.topicAuthorId(), NotificationType.COMMUNITY_REPLY, e.authorId(), payload);
		}
		if (e.quotedAuthorId() != null && !e.quotedAuthorId().equals(e.topicAuthorId())
				&& !e.mentionedIds().contains(e.quotedAuthorId())) {
			notify(e.quotedAuthorId(), NotificationType.COMMUNITY_REPLY, e.authorId(), payload);
		}
	}

	@ApplicationModuleListener
	void on(UserMentionedInPost e) {
		notify(e.mentionedUserId(), NotificationType.COMMUNITY_MENTION, e.authorId(),
				community(e.communitySlug(), e.topicId(), e.postId(), e.title()));
	}

	@ApplicationModuleListener
	void on(JoinRequested e) {
		Map<String, Object> payload = Map.of("communitySlug", e.communitySlug(), "communityName", e.communityName());
		e.moderatorIds().forEach(m -> notify(m, NotificationType.COMMUNITY_JOIN_REQUEST, e.userId(), payload));
	}

	@ApplicationModuleListener
	void on(JoinApproved e) {
		notify(e.userId(), NotificationType.COMMUNITY_JOIN_APPROVED, e.approvedBy(),
				Map.of("communitySlug", e.communitySlug(), "communityName", e.communityName()));
	}

	/** Sin actor: el aviso enlaza a las estadísticas del propio usuario. */
	@ApplicationModuleListener
	void on(AchievementUnlocked e) {
		notify(e.userId(), NotificationType.ACHIEVEMENT_UNLOCKED, null,
				Map.of("achievement", e.name(), "icon", e.icon(), "code", e.code(), "username",
						e.username() == null ? "" : e.username()));
	}

	/** Reto anual cumplido (ADR-102): enlaza a Mis retos. */
	@ApplicationModuleListener
	void on(GoalReached e) {
		Map<String, Object> payload = new java.util.HashMap<>();
		payload.put("target", e.target());
		payload.put("year", e.year());
		payload.put("metric", e.metric());
		if (e.label() != null) {
			payload.put("label", e.label());
		}
		if (e.hobby() != null) {
			payload.put("hobby", e.hobby());
		}
		notify(e.userId(), NotificationType.GOAL_REACHED, null, payload);
	}

	/** Plazo de un préstamo (ADR-104): enlaza a Préstamos. */
	@ApplicationModuleListener
	void on(LoanDue e) {
		notify(e.ownerId(), NotificationType.LOAN_DUE, null,
				Map.of("title", e.title(), "borrower", e.borrower(), "loanId", e.loanId().toString()));
	}

	/** Un apunte del calendario de la persona (ADR-244): enlaza al mes en el que está. */
	@ApplicationModuleListener
	void on(com.hobbycenter.collection.CollectionEvents.CalendarNoteDue e) {
		notify(e.userId(), NotificationType.CALENDAR_NOTE, null, Map.of("title", e.title(), "day",
				e.day().toString(), "route", "/h/" + e.hobby() + "/releases?month=" + e.day().toString().substring(0, 7)));
	}

	/** Alguien apunta que te ha prestado algo: lo ves en «Me han prestado». */
	@ApplicationModuleListener
	void on(com.hobbycenter.collection.CollectionEvents.LoanRecorded e) {
		notify(e.borrowerId(), NotificationType.LOAN_RECEIVED, e.ownerId(),
				Map.of("title", e.title(), "loanId", e.loanId().toString()));
	}

	/** Te invitan al equipo de una tienda: no entras hasta que aceptas. */
	@ApplicationModuleListener
	void on(com.hobbycenter.shops.ShopEvents.ShopTeamInvited e) {
		notify(e.userId(), NotificationType.SHOP_INVITATION, e.ownerId(),
				Map.of("shop", e.shopName(), "shopId", e.shopId().toString(), "role", e.role()));
	}

	/** Se ha revisado algo que reportaste (sin decir qué se hizo con la otra persona). */
	@ApplicationModuleListener
	void on(com.hobbycenter.moderation.ModerationEvents.ReportClosed e) {
		notify(e.reporterId(), NotificationType.REPORT_CLOSED, null,
				Map.of("targetType", e.targetType(), "status", e.resolved() ? "RESOLVED" : "DISMISSED"));
	}

	// --- Trabajo pendiente del equipo (ADR-193) ------------------------------------------------

	@ApplicationModuleListener
	void on(com.hobbycenter.moderation.ModerationEvents.ReportCreated e) {
		staffReview("moderation.report.manage", "REPORT", e.reporterId(), "/admin/reports");
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.content.ContentEvents.ItemProposed e) {
		staffReview("content.item.moderate", "PROPOSAL", e.authorId(), "/admin/items/pending");
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.shops.ShopEvents.ShopCreated e) {
		staffReview("shop.moderate", "SHOP", e.ownerId(), "/admin/shops?verified=false");
	}

	/** No es de nadie: el aviso va a quien administra la instalación (ADR-252). */
	@ApplicationModuleListener
	void on(com.hobbycenter.system.SystemEvents.BackupLate e) {
		staffReview("audit.read", "BACKUP_" + e.kind(), null, "/admin");
	}

	private void staffReview(String permission, String kind, UUID author, String route) {
		staff.withPermission(permission)
			.stream()
			.filter(id -> !id.equals(author) && !store.hasUnreadStaffReview(id, kind))
			.forEach(id -> notify(id, NotificationType.STAFF_REVIEW, null, Map.of("kind", kind, "route", route)));
	}

	/** Lista compartida contigo (ADR-141): enlaza a la lista (o al set). */
	@ApplicationModuleListener
	void on(com.hobbycenter.collection.CollectionEvents.ListShared e) {
		notify(e.userId(), NotificationType.LIST_SHARED, e.ownerId(), Map.of("title", e.name(), "route", e.route()));
	}

	/** Te ofrecen algo para tu lista (ADR-168): enlaza a la lista para confirmar que te ha llegado. */
	@ApplicationModuleListener
	void on(com.hobbycenter.collection.CollectionEvents.DonationOffered e) {
		notify(e.recipientId(), NotificationType.DONATION_OFFERED, e.donorId(),
				Map.of("title", e.title(), "list", e.listName(), "route", e.route()));
	}

	/** Quien recibía tu donación ya la tiene. */
	@ApplicationModuleListener
	void on(com.hobbycenter.collection.CollectionEvents.DonationReceived e) {
		notify(e.donorId(), NotificationType.DONATION_RECEIVED, e.recipientId(),
				Map.of("title", e.title(), "route", e.route()));
	}

	/** Se canceló una donación tuya: si no la cancelaste tú, tienes que decir si aún la tienes. */
	@ApplicationModuleListener
	void on(com.hobbycenter.collection.CollectionEvents.DonationCancelled e) {
		if (e.askDonor()) {
			notify(e.donorId(), NotificationType.DONATION_CANCELLED, e.cancelledBy(),
					Map.of("title", e.title(), "route", e.route()));
		}
	}

	/** Set completo (ADR-116): enlaza al set. */
	@ApplicationModuleListener
	void on(com.hobbycenter.collection.CollectionEvents.SetCompleted e) {
		notify(e.userId(), NotificationType.SET_COMPLETED, null,
				Map.of("name", e.name(), "hobby", e.hobby(), "setKey", e.setKey(), "size", e.size()));
	}

	/** Se vende algo que falta de un set que se sigue con aviso (ADR-116): enlaza a la oferta. */
	@ApplicationModuleListener
	void on(com.hobbycenter.collection.CollectionEvents.SetItemAvailable e) {
		Map<String, Object> payload = new java.util.HashMap<>();
		payload.put("title", e.title());
		payload.put("set", e.setName());
		payload.put("setKey", e.setKey());
		payload.put("itemId", e.itemId().toString());
		payload.put("route", e.route());
		payload.put("where", e.where() == null ? "" : e.where());
		if (e.priceCents() != null) {
			payload.put("price", java.math.BigDecimal.valueOf(e.priceCents(), 2).toPlainString());
			payload.put("currency", e.currency());
		}
		notify(e.userId(), NotificationType.SET_ITEM_AVAILABLE, null, payload);
	}

	/** Le ha tocado un sorteo (ADR-323). */
	@ApplicationModuleListener
	void on(com.hobbycenter.raffle.RaffleWon e) {
		notify(e.userId(), NotificationType.RAFFLE_WON, null,
				Map.of("raffle", e.title(), "host", e.host(), "raffleId", e.raffleId().toString()));
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.raffle.RaffleInvited e) {
		notify(e.userId(), NotificationType.RAFFLE_INVITED, null,
				Map.of("raffle", e.title(), "host", e.host(), "raffleId", e.raffleId().toString()));
	}

	/** Escaneando con un dispositivo se ve en los demás; no es un aviso y no se guarda nada (ADR-358). */
	@org.springframework.transaction.event.TransactionalEventListener(phase = org.springframework.transaction.event.TransactionPhase.BEFORE_COMMIT)
	void on(com.hobbycenter.collection.CollectionEvents.CardsScanned e) {
		stream.scan(e.userId(), "{\"session\":\"%s\",\"hobby\":\"%s\",\"section\":%s,\"added\":%s,\"chosen\":%s}".formatted(e.sessionId(),
				e.hobby(), quoted(e.section()), e.added(), quoted(e.chosen())));
	}

	private static String quoted(Object value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	// --- Ayuda y sugerencias (ADR-122): sin actor, responde «el equipo» ---------------------

	@ApplicationModuleListener
	void on(com.hobbycenter.support.SupportEvents.SupportNeedsAttention e) {
		NotificationType type = e.news() == com.hobbycenter.support.SupportEvents.StaffNews.CLOSED
				? NotificationType.SUPPORT_CLOSED : NotificationType.SUPPORT_NEW;
		Map<String, Object> payload = Map.of("title", e.title(), "ticketId", e.ticketId().toString(), "news",
				e.news().name());
		e.staffIds().forEach(id -> {
			if (!e.repeated()) {
				notify(id, type, null, payload);
			}
			stream.chat(id);
		});
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.support.SupportEvents.SupportReplied e) {
		notify(e.recipientId(), NotificationType.SUPPORT_REPLY, null,
				Map.of("title", e.title(), "ticketId", e.ticketId().toString()));
		stream.chat(e.recipientId());
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.support.SupportEvents.SupportStatusChanged e) {
		Map<String, Object> payload = Map.of("title", e.title(), "ticketId", e.ticketId().toString(), "status",
				e.status());
		e.recipientIds().forEach(id -> {
			notify(id, NotificationType.SUPPORT_STATUS, null, payload);
			stream.chat(id);
		});
	}

	// --- Premium (Fase 14): sin actor; enlazan a Ajustes › Suscripción ---------------------

	@ApplicationModuleListener
	void on(PremiumStarted e) {
		notify(e.userId(), NotificationType.PREMIUM_STARTED, null, e.trialEnd() == null ? Map.of()
				: Map.of("date", e.trialEnd().atZone(java.time.ZoneOffset.UTC).toLocalDate().toString()));
	}

	@ApplicationModuleListener
	void on(PremiumTrialEnding e) {
		notify(e.userId(), NotificationType.PREMIUM_TRIAL_ENDING, null, e.trialEnd() == null ? Map.of()
				: Map.of("date", e.trialEnd().atZone(java.time.ZoneOffset.UTC).toLocalDate().toString()));
	}

	@ApplicationModuleListener
	void on(PremiumPaymentFailed e) {
		notify(e.userId(), NotificationType.PREMIUM_PAYMENT_FAILED, null, Map.of());
	}

	@ApplicationModuleListener
	void on(PremiumEnded e) {
		notify(e.userId(), NotificationType.PREMIUM_ENDED, null, Map.of());
	}

	// --- Marketplace (Fase 15) -------------------------------------------------------------

	@ApplicationModuleListener
	void on(OfferReceived e) {
		notify(e.recipientId(), NotificationType.MARKETPLACE_OFFER, e.actorId(),
				Map.of("title", e.title(), "listingId", e.listingId().toString(), "offerId", e.offerId().toString()));
	}

	@ApplicationModuleListener
	void on(OfferAccepted e) {
		notify(e.recipientId(), NotificationType.MARKETPLACE_OFFER_ACCEPTED, e.actorId(),
				Map.of("title", e.title(), "transactionId", e.transactionId().toString()));
	}

	@ApplicationModuleListener
	void on(OfferRejected e) {
		notify(e.recipientId(), NotificationType.MARKETPLACE_OFFER_REJECTED, e.actorId(),
				Map.of("title", e.title(), "listingId", e.listingId().toString()));
	}

	@ApplicationModuleListener
	void on(OfferClosed e) {
		notify(e.recipientId(), NotificationType.MARKETPLACE_OFFER_CLOSED, e.actorId(),
				Map.of("title", e.title(), "listingId", e.listingId().toString()));
	}

	@ApplicationModuleListener
	void on(TransactionUpdated e) {
		notify(e.recipientId(), NotificationType.MARKETPLACE_TRANSACTION, e.actorId(),
				Map.of("title", e.title(), "transactionId", e.transactionId().toString(), "status", e.status()));
	}

	@ApplicationModuleListener
	void on(MessagePosted e) {
		notify(e.recipientId(), NotificationType.MARKETPLACE_MESSAGE, e.actorId(),
				Map.of("title", e.title(), "transactionId", e.transactionId().toString()));
		stream.chat(e.recipientId());
	}

	@ApplicationModuleListener
	void on(ReservationUpdated e) {
		notify(e.recipientId(), NotificationType.SHOP_RESERVATION, e.actorId(), Map.of("title", e.title(), "shop",
				e.shopName(), "reservationId", e.reservationId().toString(), "status", e.status(), "reason",
				e.reason() == null ? "" : e.reason()));
	}

	@ApplicationModuleListener
	void on(ShopEventCancelled e) {
		notify(e.recipientId(), NotificationType.SHOP_EVENT_CANCELLED, e.actorId(),
				Map.of("title", e.title(), "shop", e.shopName(), "eventId", e.eventId().toString()));
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.collection.CollectionEvents.WishlistItemAvailable e) {
		Map<String, Object> payload = new java.util.HashMap<>();
		payload.put("title", e.title());
		payload.put("itemId", e.itemId().toString());
		payload.put("kind", e.kind());
		payload.put("route", e.route());
		payload.put("where", e.where() == null ? "" : e.where());
		if (e.priceCents() != null) {
			payload.put("price", java.math.BigDecimal.valueOf(e.priceCents(), 2).toPlainString());
			payload.put("currency", e.currency());
		}
		notify(e.userId(), NotificationType.WISHLIST_AVAILABLE, null, payload);
	}

	@ApplicationModuleListener
	void on(com.hobbycenter.messaging.MessagingEvents.DirectMessageSent e) {
		notify(e.recipientId(), NotificationType.DIRECT_MESSAGE, e.actorId(),
				Map.of("conversationId", e.conversationId().toString()));
		stream.chat(e.recipientId());
	}

	@ApplicationModuleListener
	void on(ReservationMessagePosted e) {
		notify(e.recipientId(), NotificationType.SHOP_MESSAGE, e.actorId(),
				Map.of("title", e.title(), "shop", e.shopName(), "reservationId", e.reservationId().toString()));
		stream.chat(e.recipientId());
	}

	/** Al abrir el hilo, la campana deja de contar sus avisos, también en las demás pestañas (ADR-273). */
	@org.springframework.context.event.EventListener
	void on(com.hobbycenter.shared.inbox.InboxThreadRead e) {
		if (store.markThreadRead(e.userId(), e.source(), e.threadId(), clock.instant()) > 0) {
			stream.push(e.userId());
			stream.chat(e.userId());
		}
	}

	private static Map<String, Object> community(String slug, UUID topicId, UUID postId, String title) {
		return Map.of("communitySlug", slug, "topicId", topicId.toString(), "postId", postId.toString(), "title", title);
	}

	@ApplicationModuleListener
	void on(ReviewReplied e) {
		Map<String, Object> payload = item(e.itemId(), null);
		payload.put("reviewId", e.reviewId().toString());
		payload.put("replyId", e.replyId().toString());
		notify(e.reviewAuthorId(), NotificationType.REVIEW_REPLY, e.replierId(), payload);
	}

	// --- Moderación ------------------------------------------------------------------------

	@ApplicationModuleListener
	void on(UserWarned e) {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("targetType", e.targetType());
		if (e.reason() != null) {
			payload.put("reason", e.reason());
		}
		notify(e.userId(), e.suspended() ? NotificationType.ACCOUNT_SUSPENDED : NotificationType.MODERATION_WARNING, null,
				payload);
	}

	@ApplicationModuleListener
	void on(ItemRejected e) {
		if (e.authorId() != null && !e.authorId().equals(e.actorId())) {
			notify(e.authorId(), NotificationType.PROPOSAL_REJECTED, null, item(e.itemId(), e.reason()));
		}
	}

	private Map<String, Object> item(UUID itemId, String reason) {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("itemId", itemId.toString());
		items.find(itemId).ifPresent(i -> {
			payload.put("title", i.title());
			catalog.contentType(i.contentTypeId())
				.map(ContentTypeSummary::hobbySlug)
				.ifPresent(slug -> payload.put("hobby", slug));
		});
		if (reason != null) {
			payload.put("reason", reason);
		}
		return payload;
	}

	/** Transparencia (ADR-089): la persona sabe que el equipo vio su cuenta y por qué. */
	@ApplicationModuleListener
	void on(com.hobbycenter.identity.events.IdentityEvents.UserImpersonated e) {
		notify(e.userId(), NotificationType.ACCOUNT_VIEWED_BY_SUPPORT, null, Map.of("reason", e.reason()));
	}

	void notify(UUID recipient, NotificationType type, UUID actor, Map<String, Object> payload) {
		if (recipient == null || recipient.equals(actor)) {
			return;
		}
		if (actor != null && graph.blocked(recipient, actor)) {
			return;
		}
		if (!store.enabled(recipient, type, NotificationStore.IN_APP)) {
			return;
		}
		UUID id = store.insert(recipient, type, actor, payload, clock.instant());
		// Canales externos (Fase 9): se entregan en segundo plano con reintentos
		if (store.channelEnabled(NotificationStore.EMAIL) && store.enabled(recipient, type, NotificationStore.EMAIL)) {
			deliveries.create(id, recipient, NotificationStore.EMAIL, clock.instant());
		}
		if (push.enabled() && store.channelEnabled(NotificationStore.WEB_PUSH)
				&& store.enabled(recipient, type, NotificationStore.WEB_PUSH) && !deliveries.devices(recipient).isEmpty()) {
			deliveries.create(id, recipient, NotificationStore.WEB_PUSH, clock.instant());
		}
		if (fcm.enabled() && store.channelEnabled(NotificationStore.MOBILE_PUSH)
				&& store.enabled(recipient, type, NotificationStore.MOBILE_PUSH)
				&& !deliveries.mobileDevices(recipient).isEmpty()) {
			deliveries.create(id, recipient, NotificationStore.MOBILE_PUSH, clock.instant());
		}
		stream.push(recipient);
	}

}
