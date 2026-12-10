package com.autorescue.notification.application;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.autorescue.notification.domain.OutboxChannel;

/**
 * A message another module wants delivered (push or email). Other modules create it only through
 * {@link #push} or {@link #email}: they may use this module's application package, never its domain
 * (docs/02-architecture.md section 4.1, rule 1, checked by ArchUnit).
 *
 * @param channel PUSH or EMAIL
 * @param type what the message is about, for example REQUEST_ACCEPTED (1 to 40 characters)
 * @param recipientUserId the user who receives it
 * @param notificationId the in-app notification it belongs to, if any
 * @param payload the content to deliver; stored as JSON and never written to the logs. It is copied
 *        completely (nested maps and lists too) into a read-only snapshot when the message is created, so
 *        later changes to the caller's objects cannot change the message. Allowed values: text, finite
 *        numbers, true/false, UUIDs (stored as text), maps with text keys, and lists. No nulls.
 * @param expiresAt do not send after this time, or null for no limit
 */
public record NewOutboxMessage(OutboxChannel channel, String type, UUID recipientUserId, UUID notificationId,
		Map<String, ?> payload, Instant expiresAt) {

	/** Longest type the column allows (outbox_messages.type varchar(40)). */
	public static final int MAX_TYPE_LENGTH = 40;

	public NewOutboxMessage {
		Objects.requireNonNull(channel, "channel");
		Objects.requireNonNull(recipientUserId, "recipientUserId");
		Objects.requireNonNull(payload, "payload");
		if (type == null || type.isBlank() || type.length() > MAX_TYPE_LENGTH) {
			throw new IllegalArgumentException("type must have 1 to " + MAX_TYPE_LENGTH + " characters");
		}
		payload = jsonObject(payload, "payload");
	}

	/** A push notification, optionally linked to the in-app notification it announces. */
	public static NewOutboxMessage push(String type, UUID recipientUserId, UUID notificationId,
			Map<String, ?> payload) {
		return new NewOutboxMessage(OutboxChannel.PUSH, type, recipientUserId, notificationId, payload, null);
	}

	/** An email, optionally with a time after which it must not be sent (for example a reset link). */
	public static NewOutboxMessage email(String type, UUID recipientUserId, Map<String, ?> payload,
			Instant expiresAt) {
		return new NewOutboxMessage(OutboxChannel.EMAIL, type, recipientUserId, null, payload, expiresAt);
	}

	/** Deep, read-only copy of a JSON object; refuses anything JSON cannot represent exactly. */
	private static Map<String, Object> jsonObject(Map<?, ?> map, String path) {
		Map<String, Object> copy = new LinkedHashMap<>();
		for (Map.Entry<?, ?> entry : map.entrySet()) {
			if (!(entry.getKey() instanceof String key)) {
				throw new IllegalArgumentException(path + " has a key that is not text");
			}
			copy.put(key, jsonValue(entry.getValue(), path + "." + key));
		}
		return Collections.unmodifiableMap(copy);
	}

	private static Object finite(boolean finite, Object value, String path) {
		if (!finite) {
			throw new IllegalArgumentException(path + " is not a finite number (NaN or infinity)");
		}
		return value;
	}

	private static Object jsonValue(Object value, String path) {
		if (value == null) {
			throw new IllegalArgumentException(path + " is null (leave the key out instead)");
		}
		if (value instanceof String || value instanceof Boolean || value instanceof Integer || value instanceof Long
				|| value instanceof Short || value instanceof Byte || value instanceof BigInteger
				|| value instanceof BigDecimal) {
			return value; // immutable
		}
		if (value instanceof Double number) {
			return finite(Double.isFinite(number), value, path);
		}
		if (value instanceof Float number) {
			return finite(Float.isFinite(number), value, path);
		}
		if (value instanceof UUID uuid) {
			return uuid.toString();
		}
		if (value instanceof Map<?, ?> map) {
			return jsonObject(map, path);
		}
		if (value instanceof Collection<?> collection) {
			List<Object> copy = new ArrayList<>(collection.size());
			int index = 0;
			for (Object element : collection) {
				copy.add(jsonValue(element, path + "[" + index++ + "]"));
			}
			return Collections.unmodifiableList(copy);
		}
		throw new IllegalArgumentException(path + " has a type JSON cannot store exactly: "
				+ value.getClass().getSimpleName());
	}

}
