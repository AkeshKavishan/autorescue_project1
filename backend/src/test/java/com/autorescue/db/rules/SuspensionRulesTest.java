package com.autorescue.db.rules;

import static com.autorescue.db.support.Refusals.Rule.CHECK;
import static com.autorescue.db.support.Refusals.Rule.UNIQUE;
import static com.autorescue.db.support.Refusals.assertRefusedBy;
import static com.autorescue.db.support.Refusals.assertRefusedByTrigger;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.Future;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.autorescue.db.support.AdminActions;
import com.autorescue.db.support.Concurrency;
import com.autorescue.db.support.IsolatedDatabaseTest;
import com.autorescue.db.support.Transitions;

/**
 * M1 database tests 38-47 (docs/04-request-state-machine.md sections 3.2, 7 and 9.2; SM-1):
 * suspending a provider or customer never leaves a customer without help, and a suspended
 * provider can never take a job, even when the suspension and an acceptance happen at once.
 */
@DisplayName("Database rules: suspension, replacement requests and interventions (M1 tests 38-47, SM-1)")
class SuspensionRulesTest extends IsolatedDatabaseTest {

	/** One provider with an open offer, an ACCEPTED job and an ON_THE_WAY job, plus the next provider. */
	private record Scenario(UUID provider, UUID nextProvider, UUID admin, UUID offeredRequest, UUID acceptedJob,
			UUID acceptedCustomer, UUID onTheWayJob) {
	}

	@Test
	@DisplayName("DB-38 Suspending a provider handles an open offer, an ACCEPTED job and an ON_THE_WAY job in one transaction")
	void db38_providerSuspensionHandlesEveryKindOfWorkAtOnce() throws SQLException {
		Scenario s = scenario();
		long auditBefore = this.data.number("SELECT count(*) FROM admin_audit_log");

		this.db.setAutoCommit(false);
		AdminActions.Suspension result = AdminActions.suspendProvider(this.db, s.provider(), s.admin(), s.nextProvider());
		this.db.commit();
		this.db.setAutoCommit(true);

		assertThat(result.offersWithdrawn() + "/" + result.jobsReassigned() + "/" + result.interventionsOpened())
			.isEqualTo("1/1/1");
		// Open offer: withdrawn, and the request was offered to the next provider.
		assertThat(this.data.text("""
				SELECT string_agg(status || ':' || coalesce(withdraw_reason, '-'), ',' ORDER BY attempt_no)
				FROM assistance_request_attempts WHERE request_id = ?""", s.offeredRequest()))
			.isEqualTo("WITHDRAWN:PROVIDER_SUSPENDED,OFFERED:-");
		assertThat(this.data.number("""
				SELECT count(*) FROM assistance_request_attempts
				WHERE request_id = ? AND provider_id = ? AND status = 'OFFERED'""", s.offeredRequest(), s.nextProvider()))
			.isOne();
		// ACCEPTED job: closed as REASSIGNED_BY_ADMIN and replaced; the customer still has exactly 1 active request.
		assertThat(statusAndReason(s.acceptedJob())).isEqualTo("CANCELLED/REASSIGNED_BY_ADMIN");
		assertThat(this.data.number("""
				SELECT count(*) FROM assistance_requests
				WHERE replaces_request_id = ? AND customer_user_id = ? AND status = 'PENDING'""", s.acceptedJob(),
				s.acceptedCustomer())).isOne();
		assertThat(activeRequestsOf(s.acceptedCustomer())).isOne();
		// ON_THE_WAY job: NOT cancelled; a support intervention is open.
		assertThat(this.data.text("""
				SELECT status || '/' || intervention_status || '/' || intervention_reason
				FROM assistance_requests WHERE id = ?""", s.onTheWayJob())).isEqualTo("ON_THE_WAY/OPEN/PROVIDER_SUSPENDED");
		// 4 audit entries: the suspension, the withdrawn offer, the reassigned job, the opened intervention.
		assertThat(this.data.number("SELECT count(*) FROM admin_audit_log") - auditBefore).isEqualTo(4);
		assertThat(this.data.text("SELECT verification_status || '/' || active_jobs FROM providers WHERE id = ?",
				s.provider())).isEqualTo("SUSPENDED/1");
	}

	@Test
	@DisplayName("DB-39 A suspended provider cannot accept a job (PROVIDER_NOT_ACTIVE)")
	void db39_suspendedProviderCannotAccept() throws SQLException {
		UUID provider = this.data.approvedProvider();
		UUID request = this.data.request(this.data.customer(), provider, "PENDING");
		// The suspension is already committed, e.g. while the provider's app still holds a valid token (<= 30 s).
		this.data.execute("UPDATE providers SET verification_status = 'SUSPENDED' WHERE id = ?", provider);

		assertRefusedByTrigger("PROVIDER_NOT_ACTIVE", () -> Transitions.acceptRequest(this.db, request, provider));

		assertThat(statusAndReason(request)).isEqualTo("PENDING/-");
		assertThat(this.data.number("SELECT active_jobs FROM providers WHERE id = ?", provider)).isZero();
	}

	@Test
	@DisplayName("DB-40 A request cannot get a second replacement")
	void db40_secondReplacementForTheSameRequestIsRefused() throws SQLException {
		UUID customer = this.data.customer();
		UUID provider = this.data.approvedProvider();
		UUID original = this.data.request(customer, provider, "CANCELLED");
		// Both replacements are CANCELLED too, so the one-active-request rule (DB-01) cannot be the reason.
		UUID first = this.data.request(customer, provider, "CANCELLED");
		UUID second = this.data.request(customer, provider, "CANCELLED");
		this.data.execute("UPDATE assistance_requests SET replaces_request_id = ? WHERE id = ?", original, first);

		assertRefusedBy(UNIQUE, "ux_requests_replaces", () -> this.data
			.execute("UPDATE assistance_requests SET replaces_request_id = ? WHERE id = ?", original, second));
	}

	@Test
	@DisplayName("DB-41 An intervention cannot be OPEN without a reason")
	void db41_openInterventionWithoutReasonIsRefused() throws SQLException {
		UUID request = this.data.request(this.data.customer(), this.data.approvedProvider(), "ON_THE_WAY");

		assertRefusedBy(CHECK, "ck_requests_intervention", () -> this.data.execute("""
				UPDATE assistance_requests SET intervention_status = 'OPEN', intervention_opened_at = now()
				WHERE id = ?""", request));
	}

	@Test
	@DisplayName("DB-42 Support resolves an intervention by reassigning: old job closed, intervention RESOLVED, capacity freed")
	void db42_supportReassignResolvesTheIntervention() throws SQLException {
		Scenario s = scenario();
		AdminActions.suspendProvider(this.db, s.provider(), s.admin(), s.nextProvider());
		assertThat(this.data.number("SELECT active_jobs FROM providers WHERE id = ?", s.provider())).isOne();

		this.db.setAutoCommit(false);
		UUID replacement = AdminActions.resolveInterventionByReassigning(this.db, s.onTheWayJob(), s.admin(),
				s.nextProvider());
		this.db.commit();
		this.db.setAutoCommit(true);

		assertThat(this.data.text("""
				SELECT status || '/' || close_reason || '/' || intervention_status
				FROM assistance_requests WHERE id = ?""", s.onTheWayJob())).isEqualTo("CANCELLED/REASSIGNED_BY_ADMIN/RESOLVED");
		assertThat(this.data.text("SELECT status || '/' || replaces_request_id FROM assistance_requests WHERE id = ?",
				replacement)).isEqualTo("PENDING/" + s.onTheWayJob());
		assertThat(this.data.number("SELECT active_jobs FROM providers WHERE id = ?", s.provider())).isZero();
	}

	@Test
	@DisplayName("DB-43 An ADMIN history entry must name the admin")
	void db43_adminHistoryEntryWithoutAdminIsRefused() throws SQLException {
		UUID request = this.data.request(this.data.customer(), this.data.approvedProvider(), "PENDING");

		assertRefusedBy(CHECK, "ck_history_actor", () -> this.data.execute("""
				INSERT INTO request_status_history (request_id, from_status, to_status, actor_type, actor_user_id,
				    reason_code)
				VALUES (?, 'PENDING', 'CANCELLED', 'ADMIN', NULL, 'ACCOUNT_SUSPENDED')""", request));
	}

	@Test
	@DisplayName("DB-44 Suspending a customer cancels their PENDING request (CANCELLED_BY_ADMIN), leaving no open offers")
	void db44_customerSuspensionCancelsThePendingRequest() throws SQLException {
		UUID customer = this.data.customer();
		UUID provider = this.data.approvedProvider();
		UUID request = this.data.request(customer, provider, "PENDING");
		this.data.attempt(request, provider, 1, "OFFERED");

		this.db.setAutoCommit(false);
		AdminActions.suspendCustomer(this.db, customer, this.data.admin());
		this.db.commit();
		this.db.setAutoCommit(true);

		assertThat(statusAndReason(request)).isEqualTo("CANCELLED/CANCELLED_BY_ADMIN");
		assertThat(this.data.number("SELECT count(*) FROM assistance_request_attempts WHERE status = 'OFFERED'"))
			.isZero();
		// A withdrawn offer is not counted against the provider.
		assertThat(this.data.text("SELECT offers_accepted || '/' || offers_rejected || '/' || offers_timed_out "
				+ "FROM providers WHERE id = ?", provider)).isEqualTo("0/0/0");
		assertThat(this.data.text("SELECT status FROM users WHERE id = ?", customer)).isEqualTo("SUSPENDED");
	}

	@Test
	@DisplayName("DB-45 Race, suspension first: the provider's Accept a moment later is refused; the request goes to the next provider")
	void db45_suspensionFirstThenAcceptIsRefused() throws Exception {
		UUID provider = this.data.approvedProvider();
		UUID nextProvider = this.data.approvedProvider();
		UUID admin = this.data.admin();
		UUID request = this.data.request(this.data.customer(), provider, "PENDING");
		this.data.attempt(request, provider, 1, "OFFERED");

		// Session A (admin): suspends the provider; not committed yet, so it holds the offer row's lock.
		Connection adminSession = openSession();
		adminSession.setAutoCommit(false);
		AdminActions.suspendProvider(adminSession, provider, admin, nextProvider);

		// Session B (provider): taps Accept. It must WAIT for the admin's transaction.
		Connection providerSession = openSession();
		int providerPid = Concurrency.backendPid(providerSession);
		Future<Integer> accept = Concurrency.inBackground(() -> Transitions.acceptOffer(providerSession, request, provider));
		Concurrency.awaitWaitingForLock(this.db, providerPid);

		adminSession.commit();

		// The offer is no longer OFFERED: 0 rows, which the API answers with 409 OFFER_NO_LONGER_AVAILABLE.
		assertThat(Concurrency.result(accept)).isZero();
		assertThat(this.data.number("""
				SELECT count(*) FROM assistance_request_attempts
				WHERE request_id = ? AND provider_id = ? AND status = 'OFFERED'""", request, nextProvider)).isOne();
		assertThat(this.data.text("SELECT verification_status || '/' || active_jobs || '/' || offers_accepted "
				+ "FROM providers WHERE id = ?", provider)).isEqualTo("SUSPENDED/0/0");
	}

	@Test
	@DisplayName("DB-45a Race at the provider row: an acceptance that waits for a suspension is refused (PROVIDER_NOT_ACTIVE)")
	void db45a_acceptanceWaitingForASuspensionIsRefused() throws Exception {
		UUID provider = this.data.approvedProvider();
		UUID request = this.data.request(this.data.customer(), provider, "PENDING");

		// Session A (admin): suspends the provider; not committed yet, so A holds the provider row's lock.
		Connection adminSession = openSession();
		adminSession.setAutoCommit(false);
		try (PreparedStatement statement = adminSession.prepareStatement(
				"UPDATE providers SET verification_status = 'SUSPENDED' WHERE id = ?")) {
			statement.setObject(1, provider);
			assertThat(statement.executeUpdate()).isOne();
		}

		// Session B: the request is assigned to this provider (even skipping every application check).
		// The capacity trigger must WAIT for A, then re-check the provider's status.
		Connection providerSession = openSession();
		int providerPid = Concurrency.backendPid(providerSession);
		Future<Integer> accept = Concurrency.inBackground(() -> Transitions.acceptRequest(providerSession, request, provider));
		Concurrency.awaitWaitingForLock(this.db, providerPid);

		adminSession.commit();

		assertRefusedByTrigger("PROVIDER_NOT_ACTIVE", () -> Concurrency.result(accept));
		assertThat(statusAndReason(request)).isEqualTo("PENDING/-");
		assertThat(this.data.number("SELECT active_jobs FROM providers WHERE id = ?", provider)).isZero();
	}

	@Test
	@DisplayName("DB-46 Race, accept first: the suspension waits, then moves the accepted job to a replacement request")
	void db46_acceptFirstThenSuspensionWaitsAndReassigns() throws Exception {
		UUID provider = this.data.approvedProvider();
		UUID nextProvider = this.data.approvedProvider();
		UUID admin = this.data.admin();
		UUID customer = this.data.customer();
		UUID request = this.data.request(customer, provider, "PENDING");
		this.data.attempt(request, provider, 1, "OFFERED");

		// Session B (provider): accepts; not committed yet, so the capacity trigger holds the provider row's lock.
		Connection providerSession = openSession();
		providerSession.setAutoCommit(false);
		assertThat(Transitions.acceptOffer(providerSession, request, provider)).isOne();
		assertThat(Transitions.acceptRequest(providerSession, request, provider)).isOne();

		// Session A (admin): suspends the provider a moment later. It must WAIT for the provider's transaction.
		Connection adminSession = openSession();
		adminSession.setAutoCommit(false);
		int adminPid = Concurrency.backendPid(adminSession);
		Future<AdminActions.Suspension> suspension = Concurrency.inBackground(() -> {
			AdminActions.Suspension result = AdminActions.suspendProvider(adminSession, provider, admin, nextProvider);
			adminSession.commit();
			return result;
		});
		Concurrency.awaitWaitingForLock(this.db, adminPid);

		providerSession.commit();

		// The suspension then sees the accepted job and moves it to a replacement request.
		AdminActions.Suspension result = Concurrency.result(suspension);
		assertThat(result.jobsReassigned()).isOne();
		assertThat(statusAndReason(request)).isEqualTo("CANCELLED/REASSIGNED_BY_ADMIN");
		assertThat(this.data.number("""
				SELECT count(*) FROM assistance_requests r
				JOIN assistance_request_attempts a ON a.request_id = r.id AND a.status = 'OFFERED' AND a.provider_id = ?
				WHERE r.replaces_request_id = ? AND r.customer_user_id = ? AND r.status = 'PENDING'""", nextProvider,
				request, customer)).isOne();
		// Never a job for a suspended provider.
		assertThat(this.data.text("SELECT verification_status || '/' || active_jobs FROM providers WHERE id = ?",
				provider)).isEqualTo("SUSPENDED/0");
	}

	@Test
	@DisplayName("DB-47 After all suspension steps, the derived statistics still reconcile (0 mismatches)")
	void db47_statisticsStillReconcileAfterSuspensions() throws SQLException {
		Scenario s = scenario();
		AdminActions.suspendProvider(this.db, s.provider(), s.admin(), s.nextProvider());
		AdminActions.resolveInterventionByReassigning(this.db, s.onTheWayJob(), s.admin(), s.nextProvider());
		UUID customer = this.data.customer();
		UUID request = this.data.request(customer, s.nextProvider(), "PENDING");
		this.data.attempt(request, s.nextProvider(), 1, "OFFERED");
		AdminActions.suspendCustomer(this.db, customer, s.admin());

		assertThat(this.data.number("SELECT count(*) FROM v_provider_stats_mismatch")).isZero();
		// Not trivially empty: the suspended provider accepted 2 offers, and both jobs have left them.
		assertThat(this.data.text("""
				SELECT verification_status || '/' || active_jobs || '/' || offers_accepted
				FROM providers WHERE id = ?""", s.provider())).isEqualTo("SUSPENDED/0/2");
	}

	/** Builds the DB-38 situation: provider (capacity 3) with an open offer, an ACCEPTED and an ON_THE_WAY job. */
	private Scenario scenario() throws SQLException {
		UUID provider = this.data.approvedProviderWithCapacity(3);
		UUID nextProvider = this.data.approvedProvider();
		UUID admin = this.data.admin();

		UUID offered = this.data.request(this.data.customer(), provider, "PENDING");
		this.data.attempt(offered, provider, 1, "OFFERED");
		this.data.execute("UPDATE assistance_requests SET attempt_count = 1 WHERE id = ?", offered);

		UUID acceptedCustomer = this.data.customer();
		UUID accepted = this.data.request(acceptedCustomer, provider, "PENDING");
		this.data.attempt(accepted, provider, 1, "OFFERED");
		Transitions.acceptOffer(this.db, accepted, provider);
		Transitions.acceptRequest(this.db, accepted, provider);

		UUID onTheWay = this.data.request(this.data.customer(), provider, "PENDING");
		this.data.attempt(onTheWay, provider, 1, "OFFERED");
		Transitions.acceptOffer(this.db, onTheWay, provider);
		Transitions.acceptRequest(this.db, onTheWay, provider);
		this.data.execute("UPDATE assistance_requests SET status = 'ON_THE_WAY' WHERE id = ? AND status = 'ACCEPTED'",
				onTheWay);

		assertThat(this.data.number("SELECT active_jobs FROM providers WHERE id = ?", provider)).isEqualTo(2);
		return new Scenario(provider, nextProvider, admin, offered, accepted, acceptedCustomer, onTheWay);
	}

	private String statusAndReason(UUID request) throws SQLException {
		return this.data.text("SELECT status || '/' || coalesce(close_reason, '-') FROM assistance_requests WHERE id = ?",
				request);
	}

	private long activeRequestsOf(UUID customer) throws SQLException {
		return this.data.number("""
				SELECT count(*) FROM assistance_requests
				WHERE customer_user_id = ? AND status IN ('PENDING', 'ACCEPTED', 'ON_THE_WAY', 'ARRIVED', 'IN_PROGRESS')""",
				customer);
	}

}
