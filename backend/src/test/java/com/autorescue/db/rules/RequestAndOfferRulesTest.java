package com.autorescue.db.rules;

import static com.autorescue.db.support.Refusals.Rule.CHECK;
import static com.autorescue.db.support.Refusals.Rule.UNIQUE;
import static com.autorescue.db.support.Refusals.assertRefusedBy;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.autorescue.db.support.IsolatedDatabaseTest;

/**
 * M1 database tests 1-7, 16 and 19 (docs/03-database.md section 9): rules that protect
 * assistance requests, offers and their history. Each test tries to break ONE rule and checks
 * that the database refuses it with exactly that rule.
 */
@DisplayName("Database rules: requests, offers and history (M1 tests 1-7, 16, 19)")
class RequestAndOfferRulesTest extends IsolatedDatabaseTest {

	@Test
	@DisplayName("DB-01 A customer cannot have a second active request (BR-09)")
	void db01_secondActiveRequestForTheSameCustomerIsRefused() throws SQLException {
		UUID customer = this.data.customer();
		UUID provider = this.data.approvedProvider();
		this.data.request(customer, provider, "PENDING");

		assertRefusedBy(UNIQUE, "ux_requests_one_active_per_customer",
				() -> this.data.request(customer, provider, "PENDING"));

		// The rule is per customer: another customer may have an active request at the same time.
		this.data.request(this.data.customer(), provider, "PENDING");
	}

	@Test
	@DisplayName("DB-02 The same idempotency key cannot create a second request")
	void db02_sameIdempotencyKeyTwiceIsRefused() throws SQLException {
		UUID customer = this.data.customer();
		UUID provider = this.data.approvedProvider();
		UUID key = UUID.randomUUID();
		// Both requests are CANCELLED, so the one-active-request rule (DB-01) cannot be the reason.
		this.data.requestWithKey(customer, provider, "CANCELLED", key);

		assertRefusedBy(UNIQUE, "ux_requests_idempotency",
				() -> this.data.requestWithKey(customer, provider, "CANCELLED", key));
	}

	@Test
	@DisplayName("DB-03 A request cannot have a second open offer (BR-07)")
	void db03_secondOpenOfferOnTheSameRequestIsRefused() throws SQLException {
		UUID request = this.data.request(this.data.customer(), this.data.approvedProvider(), "PENDING");
		this.data.attempt(request, this.data.approvedProvider(), 1, "OFFERED");

		assertRefusedBy(UNIQUE, "ux_attempts_one_open_offer",
				() -> this.data.attempt(request, this.data.approvedProvider(), 2, "OFFERED"));
	}

	@Test
	@DisplayName("DB-04 The same provider cannot be offered the same request twice (BR-07)")
	void db04_sameProviderOfferedTheSameRequestTwiceIsRefused() throws SQLException {
		UUID request = this.data.request(this.data.customer(), this.data.approvedProvider(), "PENDING");
		UUID provider = this.data.approvedProvider();
		// The first offer is already answered, so the one-open-offer rule (DB-03) cannot be the reason.
		this.data.attempt(request, provider, 1, "REJECTED");

		assertRefusedBy(UNIQUE, "ux_attempts_provider", () -> this.data.attempt(request, provider, 2, "OFFERED"));
	}

	@Test
	@DisplayName("DB-05 A request cannot be ACCEPTED without an assigned provider")
	void db05_acceptedWithoutAssignedProviderIsRefused() throws SQLException {
		UUID customer = this.data.customer();
		UUID provider = this.data.approvedProvider();

		assertRefusedBy(CHECK, "ck_requests_assignment", () -> this.data.insertRequest(customer, provider, "ACCEPTED",
				null, null, false, UUID.randomUUID()));
	}

	@Test
	@DisplayName("DB-06 A request cannot be closed without closed_at")
	void db06_closedWithoutClosedAtIsRefused() throws SQLException {
		UUID customer = this.data.customer();
		UUID provider = this.data.approvedProvider();

		assertRefusedBy(CHECK, "ck_requests_closed", () -> this.data.insertRequest(customer, provider, "CANCELLED",
				null, "CANCELLED_BY_CUSTOMER", false, UUID.randomUUID()));
	}

	@Test
	@DisplayName("DB-07 An offer's deadline cannot be before the offer time")
	void db07_offerDeadlineBeforeOfferTimeIsRefused() throws SQLException {
		UUID request = this.data.request(this.data.customer(), this.data.approvedProvider(), "PENDING");
		UUID provider = this.data.approvedProvider();

		assertRefusedBy(CHECK, "ck_attempts_deadline", () -> this.data.execute("""
				INSERT INTO assistance_request_attempts (request_id, provider_id, attempt_no, selection, distance_km,
				    offered_at, expires_at)
				VALUES (?, ?, 1, 'CUSTOMER_SELECTED', 1.50, now(), now() - interval '1 second')""", request, provider));
	}

	@Test
	@DisplayName("DB-16 A request cannot have a second ACCEPTED offer (no conflicting assignment)")
	void db16_secondAcceptedOfferOnTheSameRequestIsRefused() throws SQLException {
		UUID request = this.data.request(this.data.customer(), this.data.approvedProvider(), "PENDING");
		this.data.attempt(request, this.data.approvedProvider(), 1, "ACCEPTED");

		assertRefusedBy(UNIQUE, "ux_attempts_one_accepted",
				() -> this.data.attempt(request, this.data.approvedProvider(), 2, "ACCEPTED"));
	}

	@Test
	@DisplayName("DB-19 A SYSTEM history entry cannot name a user")
	void db19_systemHistoryEntryWithAUserIsRefused() throws SQLException {
		UUID customer = this.data.customer();
		UUID request = this.data.request(customer, this.data.approvedProvider(), "PENDING");
		String insertHistory = """
				INSERT INTO request_status_history (request_id, from_status, to_status, actor_type, actor_user_id,
				    reason_code)
				VALUES (?, 'PENDING', 'EXPIRED', ?, ?, 'REQUEST_EXPIRED')""";

		assertRefusedBy(CHECK, "ck_history_actor",
				() -> this.data.execute(insertHistory, request, "SYSTEM", customer));

		// The valid forms are accepted: SYSTEM without a user, CUSTOMER with one.
		assertThat(this.data.execute(insertHistory, request, "SYSTEM", null)).isOne();
		assertThat(this.data.execute(insertHistory, request, "CUSTOMER", customer)).isOne();
	}

}
