package com.autorescue.notification.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.autorescue.notification.RecordingSender;
import com.autorescue.notification.domain.OutboxChannel;

/** Small dispatcher rules that need no database: sender registration, error text, settings checks. */
class OutboxDispatcherRulesTest {

	@Test
	void oneSenderPerChannel() {
		RecordingSender push = new RecordingSender(OutboxChannel.PUSH);
		RecordingSender email = new RecordingSender(OutboxChannel.EMAIL);

		assertThat(OutboxDispatcher.byChannel(List.of(push, email))).containsEntry(OutboxChannel.PUSH, push)
			.containsEntry(OutboxChannel.EMAIL, email);
		assertThat(OutboxDispatcher.byChannel(List.of())).isEmpty();
		assertThatIllegalStateException()
			.isThrownBy(() -> OutboxDispatcher.byChannel(List.of(push, new RecordingSender(OutboxChannel.PUSH))))
			.withMessageContaining("PUSH");
	}

	@Test
	void errorTextIsTypePlusMessageAndFitsTheColumn() {
		assertThat(OutboxDispatcher.describe(new IOException("FCM unavailable")))
			.isEqualTo("java.io.IOException: FCM unavailable");
		assertThat(OutboxDispatcher.describe(new RuntimeException())).isEqualTo("java.lang.RuntimeException");
		String long1 = OutboxDispatcher.describe(new IllegalStateException("x".repeat(2000) + "\u0000"));
		assertThat(long1).hasSize(OutboxDispatcher.MAX_ERROR_LENGTH).startsWith("java.lang.IllegalStateException: x");
		assertThat(OutboxDispatcher.describe(new IllegalStateException("a\u0000b"))).doesNotContain("\u0000");
	}

	@Test
	void settingsMustBeSensible() {
		OutboxProperties.Dispatcher on = new OutboxProperties.Dispatcher(true);
		assertThatIllegalArgumentException().isThrownBy(() -> new OutboxProperties(Duration.ZERO, 8, 50, on));
		assertThatIllegalArgumentException().isThrownBy(() -> new OutboxProperties(Duration.ofSeconds(5), 0, 50, on));
		assertThatIllegalArgumentException().isThrownBy(() -> new OutboxProperties(Duration.ofSeconds(5), 8, 0, on));
		assertThatIllegalArgumentException()
			.isThrownBy(() -> new OutboxProperties(Duration.ofSeconds(5), 8, 1001, on));
	}

}
