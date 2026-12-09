package com.autorescue.db.support;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Status changes written exactly as the approved atomic transition pattern
 * (docs/03-database.md section 5.3): a conditional UPDATE that only succeeds while the row is
 * still in the expected state. Each method returns the number of rows changed:
 * 1 = this change won, 0 = someone else changed the row first.
 *
 * Every method takes the connection to use, so race tests can run the same change from two
 * separate database sessions. The Java application implements these in M9 (SM-T01...T40).
 */
public final class Transitions {

	private Transitions() {
	}

	/** Provider accepts an open, unexpired offer (section 5.3, word for word). */
	public static int acceptOffer(Connection session, UUID request, UUID provider) throws SQLException {
		return update(session, """
				UPDATE assistance_request_attempts
				   SET status = 'ACCEPTED', responded_at = now()
				 WHERE request_id = ? AND provider_id = ?
				   AND status = 'OFFERED' AND expires_at > now()""", request, provider);
	}

	/** Provider rejects an open offer. */
	public static int rejectOffer(Connection session, UUID attempt) throws SQLException {
		return update(session, """
				UPDATE assistance_request_attempts
				   SET status = 'REJECTED', responded_at = now(), reject_reason = 'Busy'
				 WHERE id = ? AND status = 'OFFERED'""", attempt);
	}

	/** The scheduler times out an offer: same "still OFFERED" condition (section 5.3). */
	public static int timeOutOffer(Connection session, UUID attempt) throws SQLException {
		return update(session, """
				UPDATE assistance_request_attempts
				   SET status = 'TIMED_OUT', responded_at = now()
				 WHERE id = ? AND status = 'OFFERED'""", attempt);
	}

	/** The request is assigned to the provider who accepted (the capacity trigger runs here). */
	public static int acceptRequest(Connection session, UUID request, UUID provider) throws SQLException {
		return update(session, """
				UPDATE assistance_requests
				   SET status = 'ACCEPTED', assigned_provider_id = ?, accepted_at = now(), updated_at = now()
				 WHERE id = ? AND status = 'PENDING'""", provider, request);
	}

	/** The provider completes the job. */
	public static int completeRequest(Connection session, UUID request) throws SQLException {
		return update(session, """
				UPDATE assistance_requests
				   SET status = 'COMPLETED', close_reason = 'COMPLETED', closed_at = now(), updated_at = now()
				 WHERE id = ? AND status IN ('ACCEPTED', 'ON_THE_WAY', 'ARRIVED', 'IN_PROGRESS')""", request);
	}

	private static int update(Connection session, String sql, Object... parameters) throws SQLException {
		try (PreparedStatement statement = session.prepareStatement(sql)) {
			for (int i = 0; i < parameters.length; i++) {
				statement.setObject(i + 1, parameters[i]);
			}
			return statement.executeUpdate();
		}
	}

}
