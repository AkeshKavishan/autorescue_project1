package com.autorescue.db.support;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The admin and support moves of SM-1, written as SQL steps that follow
 * docs/04-request-state-machine.md section 3.2 ("What a suspension does, step by step"):
 * R17 (cancel a suspended customer's PENDING request), R18 + R19 (move an ACCEPTED job of a
 * suspended provider to a replacement request), open offers WITHDRAWN + offer-next, support
 * interventions for ongoing jobs, and S1 (support resolves an intervention by reassigning).
 *
 * Every step is a conditional UPDATE in the caller's transaction (section 5.3). Choosing the
 * "next eligible provider" is the Java ranking's job (M9), so the tests pass it in.
 * The Java implementation of these moves is built and tested again in M9 (SM-T01...T40).
 */
public final class AdminActions {

	/** What a suspension changed. */
	public record Suspension(int offersWithdrawn, int jobsReassigned, int interventionsOpened) {
	}

	private AdminActions() {
	}

	/** Suspends a provider in the caller's transaction (section 3.2, provider rows). */
	public static Suspension suspendProvider(Connection session, UUID provider, UUID admin, UUID nextProvider)
			throws SQLException {
		// First statement: locks the provider row, so it WAITS for any acceptance in progress (race, test 46).
		update(session, """
				UPDATE providers SET verification_status = 'SUSPENDED', accepting_requests = false, updated_at = now()
				WHERE id = ?""", provider);
		update(session, """
				UPDATE users SET status = 'SUSPENDED', suspended_reason = 'Suspended in test',
				    token_version = token_version + 1, updated_at = now()
				WHERE id = (SELECT owner_user_id FROM providers WHERE id = ?)""", provider);
		audit(session, admin, "PROVIDER_SUSPENDED", "PROVIDER", provider);

		// Open offers: WITHDRAWN (PROVIDER_SUSPENDED), then offer-next moves the request on.
		List<UUID[]> offers = pairs(session, """
				SELECT id, request_id FROM assistance_request_attempts
				WHERE provider_id = ? AND status = 'OFFERED' FOR UPDATE""", provider);
		for (UUID[] offer : offers) {
			expectOne(update(session, """
					UPDATE assistance_request_attempts
					   SET status = 'WITHDRAWN', withdraw_reason = 'PROVIDER_SUSPENDED', responded_at = now()
					 WHERE id = ? AND status = 'OFFERED'""", offer[0]), "withdraw offer " + offer[0]);
			offerNext(session, offer[1], nextProvider);
			audit(session, admin, "OFFER_WITHDRAWN", "REQUEST", offer[1]);
		}

		// ACCEPTED jobs (not on the way yet): R18 closes the job, R19 creates the replacement.
		List<UUID> accepted = ids(session, """
				SELECT id FROM assistance_requests
				WHERE assigned_provider_id = ? AND status = 'ACCEPTED' FOR UPDATE""", provider);
		for (UUID job : accepted) {
			expectOne(update(session, """
					UPDATE assistance_requests
					   SET status = 'CANCELLED', close_reason = 'REASSIGNED_BY_ADMIN', closed_at = now(), updated_at = now()
					 WHERE id = ? AND status = 'ACCEPTED'""", job), "R18 for " + job);
			history(session, job, "ACCEPTED", "CANCELLED", "ADMIN", admin, "REASSIGNED");
			createReplacement(session, job, nextProvider);
			audit(session, admin, "REQUEST_REASSIGNED", "REQUEST", job);
		}

		// Ongoing jobs: NOT cancelled; a support intervention is opened instead.
		List<UUID> ongoing = ids(session, """
				SELECT id FROM assistance_requests
				WHERE assigned_provider_id = ? AND status IN ('ON_THE_WAY', 'ARRIVED', 'IN_PROGRESS') FOR UPDATE""",
				provider);
		for (UUID job : ongoing) {
			expectOne(update(session, """
					UPDATE assistance_requests
					   SET intervention_status = 'OPEN', intervention_reason = 'PROVIDER_SUSPENDED',
					       intervention_opened_at = now(), updated_at = now()
					 WHERE id = ? AND intervention_status = 'NONE'""", job), "intervention for " + job);
			audit(session, admin, "INTERVENTION_OPENED", "REQUEST", job);
		}
		return new Suspension(offers.size(), accepted.size(), ongoing.size());
	}

	/** Suspends a customer in the caller's transaction (section 3.2, customer rows; R17). */
	public static void suspendCustomer(Connection session, UUID customer, UUID admin) throws SQLException {
		update(session, """
				UPDATE users SET status = 'SUSPENDED', suspended_reason = 'Suspended in test',
				    token_version = token_version + 1, updated_at = now()
				WHERE id = ?""", customer);
		audit(session, admin, "CUSTOMER_SUSPENDED", "USER", customer);

		for (UUID request : ids(session, """
				SELECT id FROM assistance_requests WHERE customer_user_id = ? AND status = 'PENDING' FOR UPDATE""",
				customer)) {
			update(session, """
					UPDATE assistance_request_attempts
					   SET status = 'WITHDRAWN', withdraw_reason = 'REQUEST_CANCELLED', responded_at = now()
					 WHERE request_id = ? AND status = 'OFFERED'""", request);
			expectOne(update(session, """
					UPDATE assistance_requests
					   SET status = 'CANCELLED', close_reason = 'CANCELLED_BY_ADMIN', closed_at = now(), updated_at = now()
					 WHERE id = ? AND status = 'PENDING'""", request), "R17 for " + request);
			history(session, request, "PENDING", "CANCELLED", "ADMIN", admin, "ACCOUNT_SUSPENDED");
			audit(session, admin, "REQUEST_CANCELLED", "REQUEST", request);
		}
		update(session, """
				UPDATE assistance_requests
				   SET intervention_status = 'OPEN', intervention_reason = 'CUSTOMER_SUSPENDED',
				       intervention_opened_at = now(), updated_at = now()
				 WHERE customer_user_id = ? AND status IN ('ACCEPTED', 'ON_THE_WAY', 'ARRIVED', 'IN_PROGRESS')
				   AND intervention_status = 'NONE'""", customer);
	}

	/** S1: support resolves an OPEN intervention by reassigning the job to a replacement request. */
	public static UUID resolveInterventionByReassigning(Connection session, UUID job, UUID admin, UUID nextProvider)
			throws SQLException {
		String from = text(session, "SELECT status FROM assistance_requests WHERE id = ? FOR UPDATE", job);
		expectOne(update(session, """
				UPDATE assistance_requests
				   SET status = 'CANCELLED', close_reason = 'REASSIGNED_BY_ADMIN', closed_at = now(),
				       intervention_status = 'RESOLVED', intervention_resolved_at = now(), updated_at = now()
				 WHERE id = ? AND intervention_status = 'OPEN'
				   AND status IN ('ON_THE_WAY', 'ARRIVED', 'IN_PROGRESS')""", job), "S1 for " + job);
		history(session, job, from, "CANCELLED", "ADMIN", admin, "REASSIGNED");
		UUID replacement = createReplacement(session, job, nextProvider);
		audit(session, admin, "INTERVENTION_RESOLVED", "REQUEST", job);
		return replacement;
	}

	/**
	 * R19: a new PENDING request for the same customer, vehicle, problem and location, with fresh
	 * timers (15 min / 2 min / 5 attempts), linked by replaces_request_id and offered to the next provider.
	 * The old request must already be closed (one active request per customer).
	 */
	private static UUID createReplacement(Connection session, UUID oldRequest, UUID nextProvider) throws SQLException {
		UUID replacement = UUID.fromString(text(session, """
				INSERT INTO assistance_requests (customer_user_id, vehicle_id, vehicle_snapshot, problem_type_id,
				    service_id, description, location, location_accuracy_m, location_note, selected_provider_id,
				    auto_fallback, attempt_timeout_seconds, max_attempts, expires_at, idempotency_key,
				    replaces_request_id)
				SELECT customer_user_id, vehicle_id, vehicle_snapshot, problem_type_id, service_id, description,
				       location, location_accuracy_m, location_note, ?, auto_fallback, 120, 5,
				       now() + interval '15 minutes', gen_random_uuid(), id
				FROM assistance_requests WHERE id = ?
				RETURNING id""", nextProvider, oldRequest));
		history(session, replacement, null, "PENDING", "SYSTEM", null, "REPLACEMENT_CREATED");
		offerNext(session, replacement, nextProvider);
		return replacement;
	}

	/** Offer-next (section 5): a new AUTO_NEXT offer to the chosen provider, deadline 2 minutes. */
	private static void offerNext(Connection session, UUID request, UUID nextProvider) throws SQLException {
		update(session, """
				INSERT INTO assistance_request_attempts (request_id, provider_id, attempt_no, status, selection,
				    distance_km, offered_at, expires_at)
				SELECT ?, ?, coalesce(max(attempt_no), 0) + 1, 'OFFERED', 'AUTO_NEXT', 2.00, now(),
				       now() + interval '2 minutes'
				FROM assistance_request_attempts WHERE request_id = ?""", request, nextProvider, request);
		update(session, "UPDATE assistance_requests SET attempt_count = attempt_count + 1 WHERE id = ?", request);
	}

	private static void history(Connection session, UUID request, String from, String to, String actorType,
			UUID actor, String reasonCode) throws SQLException {
		update(session, """
				INSERT INTO request_status_history (request_id, from_status, to_status, actor_type, actor_user_id,
				    reason_code)
				VALUES (?, ?, ?, ?, ?, ?)""", request, from, to, actorType, actor, reasonCode);
	}

	private static void audit(Connection session, UUID admin, String action, String targetType, UUID target)
			throws SQLException {
		update(session, """
				INSERT INTO admin_audit_log (admin_user_id, action, target_type, target_id, reason)
				VALUES (?, ?, ?, ?, 'Test reason')""", admin, action, targetType, target.toString());
	}

	private static void expectOne(int rows, String what) {
		if (rows != 1) {
			throw new IllegalStateException(what + ": expected 1 row, changed " + rows);
		}
	}

	private static int update(Connection session, String sql, Object... parameters) throws SQLException {
		try (PreparedStatement statement = prepare(session, sql, parameters)) {
			return statement.executeUpdate();
		}
	}

	private static String text(Connection session, String sql, Object... parameters) throws SQLException {
		try (PreparedStatement statement = prepare(session, sql, parameters); ResultSet rows = statement.executeQuery()) {
			rows.next();
			return rows.getString(1);
		}
	}

	private static List<UUID> ids(Connection session, String sql, Object... parameters) throws SQLException {
		List<UUID> result = new ArrayList<>();
		try (PreparedStatement statement = prepare(session, sql, parameters); ResultSet rows = statement.executeQuery()) {
			while (rows.next()) {
				result.add(rows.getObject(1, UUID.class));
			}
		}
		return result;
	}

	private static List<UUID[]> pairs(Connection session, String sql, Object... parameters) throws SQLException {
		List<UUID[]> result = new ArrayList<>();
		try (PreparedStatement statement = prepare(session, sql, parameters); ResultSet rows = statement.executeQuery()) {
			while (rows.next()) {
				result.add(new UUID[] { rows.getObject(1, UUID.class), rows.getObject(2, UUID.class) });
			}
		}
		return result;
	}

	private static PreparedStatement prepare(Connection session, String sql, Object... parameters) throws SQLException {
		PreparedStatement statement = session.prepareStatement(sql);
		try {
			for (int i = 0; i < parameters.length; i++) {
				statement.setObject(i + 1, parameters[i]);
			}
			return statement;
		}
		catch (SQLException ex) {
			statement.close();
			throw ex;
		}
	}

}
