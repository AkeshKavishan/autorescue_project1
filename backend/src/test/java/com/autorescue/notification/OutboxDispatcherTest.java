package com.autorescue.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggerConfiguration;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

import com.autorescue.db.support.TestData;
import com.autorescue.notification.application.NewOutboxMessage;
import com.autorescue.notification.application.OutboxDispatchJob;
import com.autorescue.notification.application.OutboxDispatchResult;
import com.autorescue.notification.application.OutboxDispatcher;
import com.autorescue.notification.application.OutboxProperties;
import com.autorescue.notification.application.OutboxService;
import com.autorescue.notification.domain.OutboxChannel;
import com.autorescue.notification.domain.OutboxMessage;
import com.autorescue.notification.domain.OutboxSender;
import com.autorescue.support.PostgisTestcontainersConfiguration;

/**
 * Backlog M2-BE-06, batch 2: the outbox dispatcher (architecture section 5.3 and 5.4, SD-09; decisions
 * D2 to D5), on a temporary database with the real SQL.
 *
 * Time is a hand-set clock, so retries and expiry are exact. A fake sender delivers PUSH; EMAIL has no
 * sender here and plays the "channel without a sender" (D3). The background job is switched off (D5):
 * every run below is a direct dispatchDue() call. Batch size 5, so batches are easy to fill.
 */
@SpringBootTest(properties = { "autorescue.outbox.dispatcher.enabled=false", "autorescue.outbox.batch-size=5" })
@Import({ PostgisTestcontainersConfiguration.class, OutboxDispatcherTest.Fakes.class })
@ExtendWith(OutputCaptureExtension.class)
class OutboxDispatcherTest {

	static final Instant T0 = Instant.parse("2030-01-01T00:00:00Z");

	/** The notification module's logger (all its classes log below this name). */
	static final String NOTIFICATION_LOGGER = "com.autorescue.notification";

	/** The approved delays (D2), written out here so the test does not just repeat the code's own list. */
	static final List<Duration> APPROVED_DELAYS = List.of(Duration.ofSeconds(30), Duration.ofMinutes(2),
			Duration.ofMinutes(10), Duration.ofMinutes(30), Duration.ofHours(1), Duration.ofHours(2),
			Duration.ofHours(4));

	@TestConfiguration(proxyBeanMethods = false)
	static class Fakes {

		@Bean
		@Primary
		MutableClock testClock() {
			return new MutableClock(T0);
		}

		@Bean
		RecordingSender pushSender() {
			return new RecordingSender(OutboxChannel.PUSH);
		}

	}

	@Autowired
	private OutboxDispatcher dispatcher;

	@Autowired
	private OutboxService outbox;

	@Autowired
	private MutableClock clock;

	@Autowired
	private RecordingSender push;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private ApplicationContext context;

	@Autowired
	private OutboxProperties properties;

	private UUID user;

	@BeforeEach
	void startClean() throws Exception {
		this.jdbc.sql("DELETE FROM outbox_messages").update();
		this.clock.set(T0);
		this.push.reset();
		try (Connection connection = this.dataSource.getConnection()) {
			this.user = new TestData(connection).userWithEmail("CUSTOMER",
					"dispatch-" + UUID.randomUUID() + "@test.autorescue.invalid");
		}
	}

	@Test
	void backgroundJobIsOffHereAndOnlyPushHasASender() {
		assertThat(this.context.getBeansOfType(OutboxDispatchJob.class)).isEmpty();
		assertThat(this.dispatcher.supportedChannels()).containsExactly(OutboxChannel.PUSH);
	}

	@Test
	void dueMessageIsDeliveredAndMarkedSent() {
		UUID id = enqueue(NewOutboxMessage.push("REQUEST_ACCEPTED", this.user, null, Map.of("requestId", "r-1")));

		assertThat(this.dispatcher.dispatchDue()).isEqualTo(new OutboxDispatchResult(1, 0, 0, 0));

		Map<String, Object> row = row(id);
		assertThat(row).containsEntry("status", "SENT");
		assertThat(attempts(row)).isEqualTo(1);
		assertThat(time(row, "sent_at")).isEqualTo(T0);
		assertThat(row.get("last_error")).isNull();
		assertThat(this.push.calls()).singleElement().satisfies((message) -> {
			assertThat(message.id()).isEqualTo(id);
			assertThat(message.channel()).isEqualTo(OutboxChannel.PUSH);
			assertThat(message.type()).isEqualTo("REQUEST_ACCEPTED");
			assertThat(message.recipientUserId()).isEqualTo(this.user);
			assertThat(message.previousAttempts()).isZero();
			assertThat(JsonMapper.builder().build().readValue(message.payloadJson(), Map.class))
				.isEqualTo(Map.of("requestId", "r-1"));
		});
		assertThat(this.dispatcher.dispatchDue()).as("a SENT message is never sent again")
			.isEqualTo(OutboxDispatchResult.NOTHING);
	}

	@Test
	void messageIsNotSentBeforeItIsDue() {
		this.clock.set(T0.plus(Duration.ofMinutes(10)));
		UUID id = enqueue(NewOutboxMessage.push("REQUEST_ACCEPTED", this.user, null, Map.of()));
		Map<String, Object> before = row(id);
		this.clock.set(T0);

		assertThat(this.dispatcher.dispatchDue()).isEqualTo(OutboxDispatchResult.NOTHING);
		assertThat(row(id)).isEqualTo(before);

		this.clock.set(T0.plus(Duration.ofMinutes(10)));
		assertThat(this.dispatcher.dispatchDue().sent()).isEqualTo(1);
	}

	@Test
	void everyRetryDelayIsExactAndAttemptEightIsTheLast() {
		this.push.behave((message) -> {
			throw new IOException("FCM unavailable");
		});
		UUID id = enqueue(NewOutboxMessage.push("REQUEST_ACCEPTED", this.user, null, Map.of()));
		Instant now = T0;

		for (int attempt = 1; attempt <= 7; attempt++) {
			this.clock.set(now);
			assertThat(this.dispatcher.dispatchDue()).as("attempt " + attempt)
				.isEqualTo(new OutboxDispatchResult(0, 1, 0, 0));
			Instant next = now.plus(APPROVED_DELAYS.get(attempt - 1));
			Map<String, Object> row = row(id);
			assertThat(row).as("after attempt " + attempt).containsEntry("status", "PENDING")
				.containsEntry("last_error", "java.io.IOException: FCM unavailable");
			assertThat(attempts(row)).as("after attempt " + attempt).isEqualTo(attempt);
			assertThat(time(row, "next_attempt_at")).as("retry after attempt " + attempt).isEqualTo(next);

			this.clock.set(next.minusMillis(1));
			assertThat(this.dispatcher.dispatchDue()).as("1 ms before retry " + (attempt + 1))
				.isEqualTo(OutboxDispatchResult.NOTHING);
			now = next;
		}

		assertThat(now).isEqualTo(T0.plus(Duration.ofHours(7).plusMinutes(42).plusSeconds(30)));
		this.clock.set(now);
		assertThat(this.dispatcher.dispatchDue()).as("attempt 8").isEqualTo(new OutboxDispatchResult(0, 0, 1, 0));
		Map<String, Object> failed = row(id);
		assertThat(failed).containsEntry("status", "FAILED").containsEntry("last_error",
				"java.io.IOException: FCM unavailable");
		assertThat(attempts(failed)).isEqualTo(8);
		assertThat(failed.get("sent_at")).isNull();
		assertThat(this.push.calls().stream().map(OutboxMessage::previousAttempts).toList())
			.containsExactly(0, 1, 2, 3, 4, 5, 6, 7);

		this.clock.set(now.plus(Duration.ofDays(30)));
		assertThat(this.dispatcher.dispatchDue()).as("a FAILED message is never tried again")
			.isEqualTo(OutboxDispatchResult.NOTHING);
		assertThat(this.push.calls()).hasSize(8);
	}

	@Test
	void temporaryFailuresThenSuccess() {
		AtomicInteger calls = new AtomicInteger();
		this.push.behave((message) -> {
			if (calls.incrementAndGet() <= 2) {
				throw new IOException("temporary " + calls.get());
			}
		});
		UUID id = enqueue(NewOutboxMessage.push("REQUEST_ACCEPTED", this.user, null, Map.of()));

		this.dispatcher.dispatchDue(); // attempt 1 at T0 fails, next at T0 + 30 s
		this.clock.set(T0.plusSeconds(30));
		this.dispatcher.dispatchDue(); // attempt 2 fails, next at T0 + 2 min 30 s
		this.clock.set(T0.plusSeconds(150));
		assertThat(this.dispatcher.dispatchDue()).isEqualTo(new OutboxDispatchResult(1, 0, 0, 0));

		Map<String, Object> row = row(id);
		assertThat(row).containsEntry("status", "SENT").containsEntry("last_error",
				"java.io.IOException: temporary 2");
		assertThat(attempts(row)).isEqualTo(3);
		assertThat(time(row, "sent_at")).isEqualTo(T0.plusSeconds(150));
	}

	@Test
	void everyKindOfSenderExceptionCountsAsAFailedAttempt() {
		this.push.behave((message) -> {
			switch (message.type()) {
				case "CHECKED" -> throw new IOException("network down");
				case "NO_MESSAGE" -> throw new RuntimeException();
				default -> throw new IllegalStateException("x".repeat(2000));
			}
		});
		UUID checked = enqueue(NewOutboxMessage.push("CHECKED", this.user, null, Map.of()));
		UUID noMessage = enqueue(NewOutboxMessage.push("NO_MESSAGE", this.user, null, Map.of()));
		UUID longMessage = enqueue(NewOutboxMessage.push("LONG", this.user, null, Map.of()));

		assertThat(this.dispatcher.dispatchDue()).isEqualTo(new OutboxDispatchResult(0, 3, 0, 0));

		assertThat(row(checked)).containsEntry("last_error", "java.io.IOException: network down");
		assertThat(row(noMessage)).containsEntry("last_error", "java.lang.RuntimeException");
		assertThat((String) row(longMessage).get("last_error")).hasSize(500)
			.startsWith("java.lang.IllegalStateException: xxx");
		for (UUID id : List.of(checked, noMessage, longMessage)) {
			assertThat(row(id)).containsEntry("status", "PENDING");
			assertThat(time(row(id), "next_attempt_at")).isEqualTo(T0.plusSeconds(30));
		}
	}

	@Test
	void oneFailingMessageDoesNotStopTheOthers() {
		this.push.behave((message) -> {
			if (message.type().equals("BAD")) {
				throw new IOException("bad token");
			}
		});
		UUID first = enqueue(NewOutboxMessage.push("OK", this.user, null, Map.of()));
		UUID bad = enqueue(NewOutboxMessage.push("BAD", this.user, null, Map.of()));
		UUID last = enqueue(NewOutboxMessage.push("OK", this.user, null, Map.of()));

		assertThat(this.dispatcher.dispatchDue()).isEqualTo(new OutboxDispatchResult(2, 1, 0, 0));
		assertThat(row(first)).containsEntry("status", "SENT");
		assertThat(row(last)).containsEntry("status", "SENT");
		assertThat(row(bad)).containsEntry("status", "PENDING");
	}

	@Test
	void expiredMessagesBecomeExpiredWithoutBeingSent() {
		UUID expired = enqueue(pushExpiringAt(T0.plusSeconds(60)));
		UUID expiresRightNow = enqueue(pushExpiringAt(T0.plusSeconds(61)));
		UUID stillValid = enqueue(pushExpiringAt(T0.plus(Duration.ofHours(2))));
		this.clock.set(T0.plusSeconds(61));

		assertThat(this.dispatcher.dispatchDue()).isEqualTo(new OutboxDispatchResult(2, 0, 0, 1));

		Map<String, Object> row = row(expired);
		assertThat(row).containsEntry("status", "EXPIRED");
		assertThat(attempts(row)).isZero();
		assertThat(row.get("sent_at")).isNull();
		assertThat(row(expiresRightNow)).as("'do not send after' still allows its exact moment")
			.containsEntry("status", "SENT");
		assertThat(row(stillValid)).containsEntry("status", "SENT");
		assertThat(this.push.calledIds()).containsExactlyInAnyOrder(expiresRightNow, stillValid);
	}

	@Test
	void messageThatExpiresWhileWaitingForARetryIsNotSentAgain() {
		this.push.behave((message) -> {
			throw new IOException("down");
		});
		UUID id = enqueue(pushExpiringAt(T0.plusSeconds(10)));

		this.dispatcher.dispatchDue(); // attempt 1 fails, retry at T0 + 30 s, but it expires at T0 + 10 s
		this.clock.set(T0.plusSeconds(30));
		assertThat(this.dispatcher.dispatchDue()).isEqualTo(new OutboxDispatchResult(0, 0, 0, 1));

		assertThat(row(id)).containsEntry("status", "EXPIRED");
		assertThat(attempts(row(id))).isEqualTo(1);
		assertThat(this.push.calls()).hasSize(1);
	}

	@Test
	void messagesOfAChannelWithoutASenderStayExactlyAsTheyWere() {
		UUID email = enqueue(NewOutboxMessage.email("PASSWORD_RESET", this.user, Map.of("link", "https://x.invalid/r"),
				T0.plusSeconds(10)));
		Map<String, Object> before = row(email);

		for (Instant time : List.of(T0, T0.plus(Duration.ofHours(1)), T0.plus(Duration.ofDays(30)))) {
			this.clock.set(time);
			assertThat(this.dispatcher.dispatchDue()).isEqualTo(OutboxDispatchResult.NOTHING);
		}

		assertThat(row(email)).as("status, attempts, retry time, error: all unchanged").isEqualTo(before);
		assertThat(this.push.calls()).isEmpty();
	}

	@Test
	void messagesWithoutASenderCannotBlockTheBatch() {
		this.clock.set(T0.minus(Duration.ofHours(1)));
		List<UUID> emails = new ArrayList<>();
		for (int i = 0; i < 12; i++) { // more than two full batches, all due earlier than the push message
			emails.add(enqueue(NewOutboxMessage.email("PASSWORD_RESET", this.user, Map.of("n", i), null)));
		}
		this.clock.set(T0);
		UUID pushMessage = enqueue(NewOutboxMessage.push("REQUEST_ACCEPTED", this.user, null, Map.of()));

		assertThat(this.dispatcher.dispatchDue()).isEqualTo(new OutboxDispatchResult(1, 0, 0, 0));

		assertThat(row(pushMessage)).containsEntry("status", "SENT");
		for (UUID email : emails) {
			assertThat(row(email)).containsEntry("status", "PENDING");
			assertThat(attempts(row(email))).isZero();
		}
	}

	@Test
	void moreMessagesThanOneBatchAreAllDeliveredExactlyOnce() {
		List<UUID> ids = new ArrayList<>();
		for (int i = 0; i < 12; i++) {
			ids.add(enqueue(NewOutboxMessage.push("BULK", this.user, null, Map.of("n", i))));
		}

		assertThat(this.dispatcher.dispatchDue().sent()).isEqualTo(5);
		assertThat(this.dispatcher.dispatchDue().sent()).isEqualTo(5);
		assertThat(this.dispatcher.dispatchDue().sent()).isEqualTo(2);
		assertThat(this.dispatcher.dispatchDue()).isEqualTo(OutboxDispatchResult.NOTHING);

		assertThat(this.push.calledIds()).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(ids);
		assertThat(countWithStatus("SENT")).isEqualTo(12);
		assertThat(countWithStatus("PENDING")).isZero();
	}

	@Test
	void twoDispatchersAtTheSameTimeNeverTakeTheSameMessage() throws Exception {
		List<UUID> ids = new ArrayList<>();
		for (int i = 0; i < 10; i++) {
			ids.add(enqueue(NewOutboxMessage.push("PARALLEL", this.user, null, Map.of("n", i))));
		}
		CountDownLatch firstIsHoldingItsBatch = new CountDownLatch(1);
		CountDownLatch secondHasFinished = new CountDownLatch(1);
		AtomicBoolean firstMessage = new AtomicBoolean(true);
		this.push.behave((message) -> {
			if (firstMessage.compareAndSet(true, false)) {
				// The first dispatcher keeps its 5 locked rows until the second one has finished. Without
				// SKIP LOCKED the second would wait for these rows and this await would time out.
				firstIsHoldingItsBatch.countDown();
				if (!secondHasFinished.await(20, TimeUnit.SECONDS)) {
					throw new IllegalStateException("the second dispatcher did not skip the locked messages");
				}
			}
		});
		ExecutorService worker = Executors.newSingleThreadExecutor();
		try {
			Future<OutboxDispatchResult> first = worker.submit(this.dispatcher::dispatchDue);
			assertThat(firstIsHoldingItsBatch.await(20, TimeUnit.SECONDS)).isTrue();

			OutboxDispatchResult second = this.dispatcher.dispatchDue();
			secondHasFinished.countDown();

			assertThat(second.sent()).as("second dispatcher: the 5 messages the first had not locked").isEqualTo(5);
			assertThat(first.get(30, TimeUnit.SECONDS).sent()).as("first dispatcher: its own 5").isEqualTo(5);
		}
		finally {
			secondHasFinished.countDown();
			worker.shutdownNow();
		}
		assertThat(this.push.calledIds()).hasSize(10).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(ids);
		assertThat(countWithStatus("SENT")).isEqualTo(10);
	}

	@Test
	void messageThatExpiresWhileEarlierMessagesAreSentIsNotSentLate() {
		this.clock.set(T0.minusSeconds(1));
		UUID first = enqueue(NewOutboxMessage.push("SLOW", this.user, null, Map.of())); // due first
		this.clock.set(T0);
		UUID second = enqueue(pushExpiringAt(T0.plusSeconds(60)));
		this.push.behave((message) -> {
			if (message.id().equals(first)) {
				this.clock.advance(Duration.ofMinutes(2)); // a slow delivery: the second message expires meanwhile
			}
		});

		assertThat(this.dispatcher.dispatchDue()).isEqualTo(new OutboxDispatchResult(1, 0, 0, 1));

		assertThat(this.push.calledIds()).containsExactly(first);
		assertThat(time(row(first), "sent_at")).as("the real send time, not the start of the run")
			.isEqualTo(T0.plus(Duration.ofMinutes(2)));
		Map<String, Object> late = row(second);
		assertThat(late).containsEntry("status", "EXPIRED");
		assertThat(attempts(late)).isZero();
		assertThat(late.get("sent_at")).isNull();
	}

	@Test
	void linkageAndAssertionErrorsFromASenderAreFailedAttemptsAndTheRunContinues() {
		this.push.behave((message) -> {
			switch (message.type()) {
				case "MISSING_CLASS" -> throw new NoClassDefFoundError("com/example/MissingClass");
				case "ASSERTION" -> throw new AssertionError("broken sender");
				default -> {
				}
			}
		});
		UUID missingClass = enqueue(NewOutboxMessage.push("MISSING_CLASS", this.user, null, Map.of()));
		UUID assertion = enqueue(NewOutboxMessage.push("ASSERTION", this.user, null, Map.of()));
		UUID fine = enqueue(NewOutboxMessage.push("FINE", this.user, null, Map.of()));

		assertThat(this.dispatcher.dispatchDue()).isEqualTo(new OutboxDispatchResult(1, 2, 0, 0));

		assertThat(row(fine)).containsEntry("status", "SENT");
		assertThat(row(missingClass)).containsEntry("status", "PENDING")
			.containsEntry("last_error", "java.lang.NoClassDefFoundError: com/example/MissingClass");
		assertThat(row(assertion)).containsEntry("status", "PENDING")
			.containsEntry("last_error", "java.lang.AssertionError: broken sender");
		for (UUID id : List.of(missingClass, assertion)) {
			assertThat(attempts(row(id))).isEqualTo(1);
			assertThat(time(row(id), "next_attempt_at")).isEqualTo(T0.plusSeconds(30));
		}
	}

	@Test
	void seriousJvmErrorsAreNotSwallowedAndTheRunIsUndoneWithoutLosingAnything() {
		this.push.behave((message) -> {
			throw new OutOfMemoryError("simulated");
		});
		UUID id = enqueue(NewOutboxMessage.push("REQUEST_ACCEPTED", this.user, null, Map.of()));
		Map<String, Object> before = row(id);

		assertThatThrownBy(this.dispatcher::dispatchDue).isInstanceOf(OutOfMemoryError.class);

		assertThat(row(id)).as("still PENDING with 0 attempts: tried again in a later run").isEqualTo(before);
	}

	@Test
	void logsNeverContainPayloadsPersonalDataOrErrorTexts(CapturedOutput output) {
		// The most detailed level for this module, for THIS test only, so every log line the outbox can write
		// is checked. Restored in finally (also if an assertion fails), so other tests are not affected.
		LoggingSystem logging = LoggingSystem.get(getClass().getClassLoader());
		LoggerConfiguration original = logging.getLoggerConfiguration(NOTIFICATION_LOGGER);
		LogLevel originalLevel = (original != null) ? original.getConfiguredLevel() : null;
		logging.setLogLevel(NOTIFICATION_LOGGER, LogLevel.DEBUG);
		try {
			String personal = "PERSONAL-DATA-MARKER-7f3a";
			String email = "leak.check@example.invalid";
			String resetUrl = "https://reset.example.invalid/reset?token=RESET-TOKEN-MARKER-91";
			String errorMarker = "SENDER-ERROR-MARKER-42";
			Map<String, Object> payload = Map.of("name", personal, "email", email, "link", resetUrl);
			this.push.behave((message) -> {
				if (message.type().startsWith("WILL_FAIL")) {
					throw new IOException(errorMarker + " while sending to " + email + " " + resetUrl);
				}
				if (message.type().equals("WILL_ERROR")) {
					throw new NoClassDefFoundError(errorMarker + " " + email);
				}
			});
			UUID delivered = enqueue(NewOutboxMessage.push("DELIVERED", this.user, null, payload));
			UUID failing = enqueue(NewOutboxMessage.push("WILL_FAIL", this.user, null, payload));
			UUID erroring = enqueue(NewOutboxMessage.push("WILL_ERROR", this.user, null, payload));
			UUID expiring = enqueue(new NewOutboxMessage(OutboxChannel.PUSH, "WILL_FAIL_THEN_EXPIRE", this.user, null,
					payload, T0.plusSeconds(40)));

			Instant now = T0;
			for (int run = 1; run <= 8; run++) { // 5 h apart: every retry is due, so failures run to FAILED
				this.clock.set(now);
				this.dispatcher.dispatchDue();
				now = now.plus(Duration.ofHours(5));
			}
			OutboxDispatcher broken = new OutboxDispatcher(null, this.clock, this.properties,
					new StaticListableBeanFactory().getBeanProvider(OutboxSender.class)) {
				@Override
				public OutboxDispatchResult dispatchDue() {
					throw new IllegalStateException(errorMarker + " database said: " + email);
				}
			};
			new OutboxDispatchJob(broken).run();

			assertThat(row(delivered)).containsEntry("status", "SENT");
			assertThat(row(failing)).containsEntry("status", "FAILED");
			assertThat(row(erroring)).containsEntry("status", "FAILED");
			assertThat(row(expiring)).containsEntry("status", "EXPIRED");
			String logs = output.getAll();
			assertThat(logs).as("the outbox did write log lines, with message ids")
				.contains("Outbox message " + delivered + " queued")
				.contains("Outbox message " + failing + " (PUSH WILL_FAIL) FAILED after 8 attempts")
				.contains("Outbox message " + erroring + " (PUSH WILL_ERROR) FAILED after 8 attempts")
				.contains("Outbox run failed (java.lang.IllegalStateException)");
			assertThat(logs).as("no payload, personal data or error text in the logs")
				.doesNotContain(personal, email, "RESET-TOKEN-MARKER-91", "reset.example.invalid", errorMarker);
		}
		finally {
			logging.setLogLevel(NOTIFICATION_LOGGER, originalLevel); // null = inherit again, as before
		}
	}

	@Test
	void noTestLeavesTheNotificationLoggerAtDebug() {
		LoggerConfiguration configuration = LoggingSystem.get(getClass().getClassLoader())
			.getLoggerConfiguration(NOTIFICATION_LOGGER);
		assertThat((configuration != null) ? configuration.getConfiguredLevel() : null)
			.as("set only inside the log-safety test and restored afterwards")
			.isNotEqualTo(LogLevel.DEBUG);
	}

	private NewOutboxMessage pushExpiringAt(Instant expiresAt) {
		return new NewOutboxMessage(OutboxChannel.PUSH, "OFFER_CREATED", this.user, null, Map.of(), expiresAt);
	}

	private UUID enqueue(NewOutboxMessage message) {
		return this.transaction.execute((status) -> this.outbox.enqueue(message));
	}

	private Map<String, Object> row(UUID id) {
		return this.jdbc.sql("SELECT * FROM outbox_messages WHERE id = :id").param("id", id).query().singleRow();
	}

	private int countWithStatus(String status) {
		return this.jdbc.sql("SELECT count(*) FROM outbox_messages WHERE status = :status")
			.param("status", status)
			.query(Integer.class)
			.single();
	}

	private static int attempts(Map<String, Object> row) {
		return ((Number) row.get("attempts")).intValue();
	}

	private static Instant time(Map<String, Object> row, String column) {
		Object value = row.get(column);
		return (value instanceof OffsetDateTime offset) ? offset.toInstant() : ((Timestamp) value).toInstant();
	}

}
