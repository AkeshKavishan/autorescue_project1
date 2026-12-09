package com.autorescue.db.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.Future;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.autorescue.db.support.Concurrency;
import com.autorescue.db.support.IsolatedDatabaseTest;
import com.autorescue.db.support.Transitions;

/**
 * M1 database tests 15, 25 and 26 (docs/03-database.md sections 5.3 and 5.5): an offer can be
 * answered only once, and the provider's offer counters count each real change exactly once.
 */
@DisplayName("Database rules: offer race and offer counters (M1 tests 15, 25, 26)")
class OfferRaceAndCountersRulesTest extends IsolatedDatabaseTest {

	@Test
	@DisplayName("DB-15 Race: the provider accepts, then a late timeout changes nothing")
	void db15_acceptThenLateTimeoutChangesNothing() throws Exception {
		UUID request = this.data.request(this.data.customer(), this.data.approvedProvider(), "PENDING");
		UUID provider = this.data.approvedProvider();
		UUID attempt = this.data.attempt(request, provider, 1, "OFFERED");

		// Session A: the provider taps Accept; not committed yet, so A holds the offer row's lock.
		Connection providerSession = openSession();
		providerSession.setAutoCommit(false);
		assertThat(Transitions.acceptOffer(providerSession, request, provider)).isOne();

		// Session B: the timeout scheduler reaches the same offer at the same moment. It must WAIT.
		Connection schedulerSession = openSession();
		int schedulerPid = Concurrency.backendPid(schedulerSession);
		Future<Integer> timeout = Concurrency.inBackground(() -> Transitions.timeOutOffer(schedulerSession, attempt));
		Concurrency.awaitWaitingForLock(this.db, schedulerPid);

		providerSession.commit();

		// After A commits, B re-checks "status = 'OFFERED'": no longer true, so B changes 0 rows.
		assertThat(Concurrency.result(timeout)).isZero();
		assertThat(this.data.text("SELECT status FROM assistance_request_attempts WHERE id = ?", attempt))
			.isEqualTo("ACCEPTED");
		assertThat(this.data.text("SELECT offers_accepted || '/' || offers_timed_out FROM providers WHERE id = ?",
				provider)).isEqualTo("1/0");
	}

	@Test
	@DisplayName("DB-25 Rejecting an offer, then retrying the same reject, counts once")
	void db25_retriedRejectIsCountedOnce() throws SQLException {
		UUID request = this.data.request(this.data.customer(), this.data.approvedProvider(), "PENDING");
		UUID provider = this.data.approvedProvider();
		UUID attempt = this.data.attempt(request, provider, 1, "OFFERED");

		assertThat(Transitions.rejectOffer(this.db, attempt)).isOne();
		// A retry (for example after a network error) finds the offer no longer OFFERED: 0 rows.
		assertThat(Transitions.rejectOffer(this.db, attempt)).isZero();

		assertThat(this.data.number("SELECT offers_rejected FROM providers WHERE id = ?", provider)).isOne();
	}

	@Test
	@DisplayName("DB-26 A timeout inside a transaction that is rolled back is counted zero times")
	void db26_rolledBackTimeoutIsNotCounted() throws SQLException {
		UUID request = this.data.request(this.data.customer(), this.data.approvedProvider(), "PENDING");
		UUID provider = this.data.approvedProvider();
		UUID attempt = this.data.attempt(request, provider, 1, "OFFERED");

		this.db.setAutoCommit(false);
		assertThat(Transitions.timeOutOffer(this.db, attempt)).isOne();
		// Inside the transaction the trigger has counted it...
		assertThat(this.data.number("SELECT offers_timed_out FROM providers WHERE id = ?", provider)).isOne();
		this.db.rollback();
		this.db.setAutoCommit(true);

		// ...and the rollback undid the count together with the change.
		assertThat(this.data.number("SELECT offers_timed_out FROM providers WHERE id = ?", provider)).isZero();
		assertThat(this.data.text("SELECT status FROM assistance_request_attempts WHERE id = ?", attempt))
			.isEqualTo("OFFERED");
	}

}
