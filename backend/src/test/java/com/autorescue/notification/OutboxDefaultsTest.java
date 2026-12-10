package com.autorescue.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

import com.autorescue.db.support.TestData;
import com.autorescue.notification.application.NewOutboxMessage;
import com.autorescue.notification.application.OutboxDispatchJob;
import com.autorescue.notification.application.OutboxDispatchResult;
import com.autorescue.notification.application.OutboxDispatcher;
import com.autorescue.notification.application.OutboxProperties;
import com.autorescue.notification.application.OutboxService;
import com.autorescue.support.PostgisTestcontainersConfiguration;

/**
 * The application as it is configured by default (no test overrides): the approved settings
 * (architecture section 5.6), the background job switched on, and no sender yet (M10 adds them), so the
 * dispatcher leaves every message untouched.
 */
@SpringBootTest
@Import(PostgisTestcontainersConfiguration.class)
class OutboxDefaultsTest {

	@Autowired
	private OutboxProperties properties;

	@Autowired
	private ApplicationContext context;

	@Autowired
	private OutboxDispatcher dispatcher;

	@Autowired
	private OutboxService outbox;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private DataSource dataSource;

	@Test
	void approvedSettingsAndTheBackgroundJobAreOnByDefault() {
		assertThat(this.properties.interval()).isEqualTo(Duration.ofSeconds(5));
		assertThat(this.properties.maxAttempts()).isEqualTo(8);
		assertThat(this.properties.batchSize()).isEqualTo(50);
		assertThat(this.properties.dispatcher().enabled()).isTrue();
		assertThat(this.context.getBeansOfType(OutboxDispatchJob.class)).hasSize(1);
	}

	@Test
	void withoutAnySenderNothingIsTouched() throws Exception {
		UUID user;
		try (Connection connection = this.dataSource.getConnection()) {
			user = new TestData(connection).userWithEmail("CUSTOMER", "defaults-" + UUID.randomUUID() + "@test.autorescue.invalid");
		}
		UUID id = this.transaction
			.execute((status) -> this.outbox.enqueue(NewOutboxMessage.push("REQUEST_ACCEPTED", user, null, Map.of("a", 1))));
		Map<String, Object> before = row(id);

		assertThat(this.dispatcher.supportedChannels()).isEmpty();
		assertThat(this.dispatcher.dispatchDue()).isEqualTo(OutboxDispatchResult.NOTHING);
		assertThat(row(id)).isEqualTo(before).containsEntry("status", "PENDING");
	}

	private Map<String, Object> row(UUID id) {
		return this.jdbc.sql("SELECT * FROM outbox_messages WHERE id = :id").param("id", id).query().singleRow();
	}

}
