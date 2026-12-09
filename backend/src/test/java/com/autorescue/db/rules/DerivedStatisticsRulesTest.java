package com.autorescue.db.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.autorescue.db.support.IsolatedDatabaseTest;
import com.autorescue.db.support.Transitions;

/**
 * M1 database tests 27-30 (docs/03-database.md section 5.5, DB-D): the provider's summary numbers
 * (rating, offer counters, active jobs) always agree with the original records, and the
 * reconciliation view detects and helps correct any disagreement.
 */
@DisplayName("Database rules: derived statistics and reconciliation (M1 tests 27-30, DB-D)")
class DerivedStatisticsRulesTest extends IsolatedDatabaseTest {

	/** The nightly ReconciliationJob's correction: copy the true values from the view (section 5.5). */
	private static final String CORRECT_FROM_ORIGINAL_RECORDS = """
			UPDATE providers p SET
			    active_jobs      = m.actual_active_jobs,
			    offers_accepted  = m.actual_offers_accepted,
			    offers_rejected  = m.actual_offers_rejected,
			    offers_timed_out = m.actual_offers_timed_out,
			    rating_count     = m.actual_rating_count,
			    rating_avg       = m.actual_rating_avg
			FROM v_provider_stats_mismatch m
			WHERE p.id = m.provider_id""";

	@Test
	@DisplayName("DB-27 The rating is recomputed from visible reviews: 4.00 (1), then 0.00 (0) after an admin hides it")
	void db27_ratingIsRecomputedWhenAReviewIsHidden() throws SQLException {
		UUID customer = this.data.customer();
		UUID provider = this.data.approvedProvider();
		UUID request = this.data.request(customer, provider, "COMPLETED");
		this.data.execute("INSERT INTO reviews (request_id, provider_id, customer_user_id, rating) VALUES (?, ?, ?, 4)",
				request, provider, customer);
		assertThat(rating(provider)).isEqualTo("4.00 (1)");

		this.data.execute("""
				UPDATE reviews SET status = 'HIDDEN', hidden_by = ?, hidden_reason = 'Abusive language'
				WHERE request_id = ?""", this.data.admin(), request);

		assertThat(rating(provider)).isEqualTo("0.00 (0)");
	}

	@Test
	@DisplayName("DB-28 Reconciliation finds no mismatch on clean data")
	void db28_reconciliationOnCleanDataFindsNothing() throws SQLException {
		createActivity();

		assertThat(mismatches()).isZero();
	}

	@Test
	@DisplayName("DB-29 A deliberately corrupted counter is detected")
	void db29_corruptedCounterIsDetected() throws SQLException {
		UUID provider = createActivity();

		this.data.execute("UPDATE providers SET offers_rejected = offers_rejected + 5 WHERE id = ?", provider);

		assertThat(mismatches()).isOne();
		assertThat(this.data.text("""
				SELECT offers_rejected || ' stored, ' || actual_offers_rejected || ' actual'
				FROM v_provider_stats_mismatch WHERE provider_id = ?""", provider)).isEqualTo("6 stored, 1 actual");
	}

	@Test
	@DisplayName("DB-30 The reconciliation correction brings mismatches back to 0")
	void db30_correctionRemovesTheMismatch() throws SQLException {
		UUID provider = createActivity();
		this.data.execute("UPDATE providers SET offers_rejected = offers_rejected + 5 WHERE id = ?", provider);
		assertThat(mismatches()).isOne();

		assertThat(this.data.execute(CORRECT_FROM_ORIGINAL_RECORDS)).isOne();

		assertThat(mismatches()).isZero();
		assertThat(this.data.number("SELECT offers_rejected FROM providers WHERE id = ?", provider)).isOne();
	}

	/**
	 * Realistic activity for one provider: one offer rejected, one timed out, one accepted job
	 * still active, one completed job with a 5-star review. Returns the provider.
	 */
	private UUID createActivity() throws SQLException {
		UUID provider = this.data.approvedProviderWithCapacity(2);

		UUID rejected = this.data.request(this.data.customer(), this.data.approvedProvider(), "PENDING");
		Transitions.rejectOffer(this.db, this.data.attempt(rejected, provider, 1, "OFFERED"));

		UUID timedOut = this.data.request(this.data.customer(), this.data.approvedProvider(), "PENDING");
		Transitions.timeOutOffer(this.db, this.data.attempt(timedOut, provider, 1, "OFFERED"));

		UUID active = this.data.request(this.data.customer(), provider, "PENDING");
		this.data.attempt(active, provider, 1, "OFFERED");
		Transitions.acceptOffer(this.db, active, provider);
		Transitions.acceptRequest(this.db, active, provider);

		UUID customer = this.data.customer();
		UUID completed = this.data.request(customer, provider, "PENDING");
		this.data.attempt(completed, provider, 1, "OFFERED");
		Transitions.acceptOffer(this.db, completed, provider);
		Transitions.acceptRequest(this.db, completed, provider);
		Transitions.completeRequest(this.db, completed);
		this.data.execute("INSERT INTO reviews (request_id, provider_id, customer_user_id, rating) VALUES (?, ?, ?, 5)",
				completed, provider, customer);

		assertThat(this.data.text("""
				SELECT active_jobs || '/' || offers_accepted || '/' || offers_rejected || '/' || offers_timed_out
				       || '/' || rating_avg || '/' || rating_count
				FROM providers WHERE id = ?""", provider)).isEqualTo("1/2/1/1/5.00/1");
		return provider;
	}

	private String rating(UUID provider) throws SQLException {
		return this.data.text("SELECT rating_avg || ' (' || rating_count || ')' FROM providers WHERE id = ?", provider);
	}

	private long mismatches() throws SQLException {
		return this.data.number("SELECT count(*) FROM v_provider_stats_mismatch");
	}

}
