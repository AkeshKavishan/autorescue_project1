package com.autorescue.db.rules;

import static com.autorescue.db.support.Refusals.Rule.CHECK;
import static com.autorescue.db.support.Refusals.assertRefusedBy;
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
 * M1 database tests 20-24 (docs/03-database.md section 5.4, DB-A): a provider never has more
 * accepted, unfinished jobs than their capacity, even when two acceptances happen at once.
 */
@DisplayName("Database rules: provider capacity (M1 tests 20-24, DB-A)")
class ProviderCapacityRulesTest extends IsolatedDatabaseTest {

	@Test
	@DisplayName("DB-20 A capacity-1 provider cannot accept a second job")
	void db20_secondJobForACapacityOneProviderIsRefused() throws SQLException {
		UUID provider = this.data.approvedProvider();
		UUID first = this.data.request(this.data.customer(), provider, "PENDING");
		UUID second = this.data.request(this.data.customer(), provider, "PENDING");
		assertThat(Transitions.acceptRequest(this.db, first, provider)).isOne();

		assertRefusedBy(CHECK, "ck_providers_capacity", () -> Transitions.acceptRequest(this.db, second, provider));

		assertThat(activeJobs(provider)).isOne();
		assertThat(this.data.text("SELECT status FROM assistance_requests WHERE id = ?", second)).isEqualTo("PENDING");
	}

	@Test
	@DisplayName("DB-21 Race: two sessions accept jobs for one capacity-1 provider at the same moment")
	void db21_concurrentAcceptancesCannotExceedCapacity() throws Exception {
		UUID provider = this.data.approvedProvider();
		UUID first = this.data.request(this.data.customer(), provider, "PENDING");
		UUID second = this.data.request(this.data.customer(), provider, "PENDING");

		// Session A accepts the first job; not committed yet, so A holds the provider row's lock.
		Connection sessionA = openSession();
		sessionA.setAutoCommit(false);
		assertThat(Transitions.acceptRequest(sessionA, first, provider)).isOne();

		// Session B accepts the second job at the same moment. Its trigger must WAIT for A.
		Connection sessionB = openSession();
		sessionB.setAutoCommit(false);
		int pidB = Concurrency.backendPid(sessionB);
		Future<Integer> acceptB = Concurrency.inBackground(() -> Transitions.acceptRequest(sessionB, second, provider));
		Concurrency.awaitWaitingForLock(this.db, pidB);

		sessionA.commit();

		// After A commits, B sees active_jobs = 1 and is refused by the capacity rule.
		assertRefusedBy(CHECK, "ck_providers_capacity", () -> Concurrency.result(acceptB));
		sessionB.rollback();

		assertThat(activeJobs(provider)).isOne();
		assertThat(this.data.text("SELECT status FROM assistance_requests WHERE id = ?", first)).isEqualTo("ACCEPTED");
		assertThat(this.data.text("SELECT status FROM assistance_requests WHERE id = ?", second)).isEqualTo("PENDING");
	}

	@Test
	@DisplayName("DB-22 A capacity-2 provider can take a second job")
	void db22_capacityTwoProviderTakesASecondJob() throws SQLException {
		UUID provider = this.data.approvedProviderWithCapacity(2);
		UUID first = this.data.request(this.data.customer(), provider, "PENDING");
		UUID second = this.data.request(this.data.customer(), provider, "PENDING");

		assertThat(Transitions.acceptRequest(this.db, first, provider)).isOne();
		assertThat(Transitions.acceptRequest(this.db, second, provider)).isOne();

		assertThat(activeJobs(provider)).isEqualTo(2);
	}

	@Test
	@DisplayName("DB-23 Capacity cannot be lowered below the current active jobs")
	void db23_capacityBelowActiveJobsIsRefused() throws SQLException {
		UUID provider = this.data.approvedProviderWithCapacity(2);
		Transitions.acceptRequest(this.db, this.data.request(this.data.customer(), provider, "PENDING"), provider);
		Transitions.acceptRequest(this.db, this.data.request(this.data.customer(), provider, "PENDING"), provider);

		assertRefusedBy(CHECK, "ck_providers_capacity",
				() -> this.data.execute("UPDATE providers SET max_concurrent_jobs = 1 WHERE id = ?", provider));
		assertThat(this.data.number("SELECT max_concurrent_jobs FROM providers WHERE id = ?", provider)).isEqualTo(2);
	}

	@Test
	@DisplayName("DB-24 Completing a job frees the capacity")
	void db24_completingAJobFreesCapacity() throws SQLException {
		UUID provider = this.data.approvedProvider();
		UUID request = this.data.request(this.data.customer(), provider, "PENDING");
		Transitions.acceptRequest(this.db, request, provider);
		assertThat(activeJobs(provider)).isOne();

		assertThat(Transitions.completeRequest(this.db, request)).isOne();

		assertThat(activeJobs(provider)).isZero();
		// The freed capacity is usable: the same provider can now accept another job.
		UUID next = this.data.request(this.data.customer(), provider, "PENDING");
		assertThat(Transitions.acceptRequest(this.db, next, provider)).isOne();
	}

	private long activeJobs(UUID provider) throws SQLException {
		return this.data.number("SELECT active_jobs FROM providers WHERE id = ?", provider);
	}

}
