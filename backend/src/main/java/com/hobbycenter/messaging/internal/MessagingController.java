package com.hobbycenter.messaging.internal;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.http.HttpStatus;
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

import com.hobbycenter.files.FileCatalog;
import com.hobbycenter.identity.UserDirectory.PublicUser;
import com.hobbycenter.shared.security.CurrentUser;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/** Mensajes directos y bandeja única (ADR-094). */
@RestController
@RequestMapping("/api/v1")
class MessagingController {

	private final DirectMessageService messages;

	private final InboxService inbox;

	private final MessageItems items;

	MessagingController(DirectMessageService messages, InboxService inbox, MessageItems items) {
		this.items = items;
		this.messages = messages;
		this.inbox = inbox;
	}

	record ChatPersonView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String username,
			String displayName, String avatarUrl, String avatarFrame) {

		static ChatPersonView of(PublicUser u) {
			return u == null ? null
					: new ChatPersonView(u.id(), u.username(), u.displayName(), FileCatalog.thumbUrl(u.avatarFileId()),
							u.avatarFrame());
		}

	}

	record InboxThreadView(@Schema(requiredMode = REQUIRED) String source, @Schema(requiredMode = REQUIRED) UUID id,
			String title, ChatPersonView other, @Schema(requiredMode = REQUIRED) String lastBody,
			@Schema(requiredMode = REQUIRED) boolean lastFromMe, @Schema(requiredMode = REQUIRED) Instant lastAt,
			@Schema(requiredMode = REQUIRED) String route, @Schema(requiredMode = REQUIRED) String icon,
			@Schema(requiredMode = REQUIRED) boolean unread) {
	}

	record InboxUnreadView(@Schema(requiredMode = REQUIRED) long count) {
	}

	record InboxReadRequest(@NotBlank String source, UUID threadId) {
	}

	record SendDirectMessageRequest(@NotBlank String username, String body, UUID itemId) {
	}

	/** Texto, un item o las dos cosas; {@code replyTo}: el mensaje al que responde. */
	record DirectReplyRequest(String body, UUID itemId, UUID replyTo) {
	}

	record DirectMessageSentView(@Schema(requiredMode = REQUIRED) UUID conversationId) {
	}

	/** @param reason si no se puede: user-blocked, messages-closed, messages-friends-only, messages-following-only */
	record MessagingAvailabilityView(@Schema(requiredMode = REQUIRED) ChatPersonView other,
			@Schema(requiredMode = REQUIRED) boolean allowed, String reason, UUID conversationId) {
	}

	/** Item enviado en un mensaje (ADR-313). */
	record MessageItemView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) String hobby,
			@Schema(requiredMode = REQUIRED) String title, Integer year, String coverUrl) {
	}

	/** @param text resumen; si solo llevaba un item, su título */
	record QuotedMessageView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) boolean mine,
			@Schema(requiredMode = REQUIRED) String text, @Schema(requiredMode = REQUIRED) boolean deleted) {
	}

	/** @param itemGone llevaba un item que ya no está en el catálogo */
	record DirectMessageView(@Schema(requiredMode = REQUIRED) UUID id, @Schema(requiredMode = REQUIRED) boolean mine,
			@Schema(requiredMode = REQUIRED) String body, @Schema(requiredMode = REQUIRED) Instant createdAt,
			@Schema(requiredMode = REQUIRED) boolean deleted, MessageItemView item,
			@Schema(requiredMode = REQUIRED) boolean itemGone, QuotedMessageView replyTo) {
	}

	/** @param blockedReason por qué no se puede responder (user-blocked, user-not-found) */
	record DirectConversationView(@Schema(requiredMode = REQUIRED) UUID id, ChatPersonView other,
			@Schema(requiredMode = REQUIRED) boolean canReply, String blockedReason,
			@Schema(requiredMode = REQUIRED) List<DirectMessageView> messages, @Schema(requiredMode = REQUIRED) boolean hasMore) {
	}

	// --- Bandeja -----------------------------------------------------------------------

	@GetMapping("/me/inbox")
	List<InboxThreadView> listMyInbox(@RequestParam(required = false) String source) {
		return views(inbox.inbox(CurrentUser.id(), source));
	}

	/** Busca en mis mensajes, de cualquier tipo; cada resultado es un mensaje (ADR-341). */
	@GetMapping("/me/inbox/search")
	List<InboxThreadView> searchMyMessages(@RequestParam String q) {
		return views(inbox.search(CurrentUser.id(), q));
	}

	private static List<InboxThreadView> views(List<InboxService.Thread> threads) {
		UUID me = CurrentUser.id();
		return threads.stream()
			.map(t -> new InboxThreadView(t.thread().source(), t.thread().id(), t.thread().title(),
					ChatPersonView.of(t.other()), t.thread().lastBody(), me.equals(t.thread().lastAuthorId()),
					t.thread().lastAt(), t.thread().route(), t.thread().icon(), t.unread()))
			.toList();
	}

	@GetMapping("/me/inbox/unread")
	InboxUnreadView countMyUnreadThreads() {
		return new InboxUnreadView(inbox.unreadCount(CurrentUser.id()));
	}

	/** Marca leído un hilo del mercado o de una reserva al abrirlo. */
	@PutMapping("/me/inbox/read")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void markInboxThreadRead(@Valid @RequestBody InboxReadRequest r) {
		if (r.threadId() == null) {
			throw com.hobbycenter.shared.web.ApiException.badRequest("validation", "threadId is required");
		}
		inbox.read(CurrentUser.id(), r.source(), r.threadId());
	}

	// --- Mensajes directos --------------------------------------------------------------

	@GetMapping("/users/{username}/messaging")
	MessagingAvailabilityView getMessagingAvailability(@PathVariable String username) {
		DirectMessageService.Availability a = messages.availability(CurrentUser.id(), username);
		return new MessagingAvailabilityView(ChatPersonView.of(a.other()), a.allowed(), a.reason(), a.conversationId());
	}

	/** Escribe a una persona (abre la conversación si no existía). */
	@PostMapping("/conversations")
	@ResponseStatus(HttpStatus.CREATED)
	DirectMessageSentView sendDirectMessage(@Valid @RequestBody SendDirectMessageRequest r) {
		return new DirectMessageSentView(messages.send(CurrentUser.id(), r.username(),
				new DirectMessageService.Draft(r.body(), r.itemId(), null)));
	}

	@GetMapping("/conversations/{id}")
	DirectConversationView getConversation(@PathVariable UUID id, @RequestParam(required = false) UUID before) {
		UUID me = CurrentUser.id();
		DirectMessageService.Conversation c = messages.conversation(id, me, before);
		return new DirectConversationView(c.id(), ChatPersonView.of(c.other()), c.canReply(), c.blockedReason(),
				views(c.messages(), me), c.hasMore());
	}

	@PostMapping("/conversations/{id}/messages")
	@ResponseStatus(HttpStatus.CREATED)
	DirectMessageView replyInConversation(@PathVariable UUID id, @Valid @RequestBody DirectReplyRequest r) {
		UUID me = CurrentUser.id();
		return views(List.of(messages.reply(id, me, new DirectMessageService.Draft(r.body(), r.itemId(), r.replyTo()))), me)
			.getFirst();
	}

	@DeleteMapping("/direct-messages/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void deleteDirectMessage(@PathVariable UUID id) {
		messages.deleteOwn(id, CurrentUser.id());
	}

	private List<DirectMessageView> views(List<DirectMessageService.Message> list, UUID me) {
		Map<UUID, MessageItems.MessageItem> found = items.find(list.stream()
			.flatMap(m -> Stream.of(m.itemId(), m.replyTo() == null ? null : m.replyTo().itemId()))
			.filter(Objects::nonNull)
			.collect(Collectors.toSet()));
		return list.stream().map(m -> {
			MessageItems.MessageItem i = m.itemId() == null ? null : found.get(m.itemId());
			return new DirectMessageView(m.id(), me.equals(m.authorId()), m.body(), m.createdAt(), m.deleted(),
					i == null ? null : new MessageItemView(i.id(), i.hobby(), i.title(), i.year(), i.coverUrl()),
					m.itemId() != null && i == null, quoted(m.replyTo(), me, found));
		}).toList();
	}

	private static QuotedMessageView quoted(DirectMessageService.Quoted q, UUID me,
			Map<UUID, MessageItems.MessageItem> found) {
		if (q == null) {
			return null;
		}
		MessageItems.MessageItem i = q.itemId() == null ? null : found.get(q.itemId());
		return new QuotedMessageView(q.id(), me.equals(q.authorId()), q.excerpt().isEmpty() && i != null ? i.title() : q.excerpt(),
				q.deleted());
	}

}
