package com.autorescue.db.support;

import java.sql.SQLException;

import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

/**
 * Checks that the database refused a change for EXACTLY the expected reason.
 *
 * A rejection test that only checked "some error happened" could pass for the wrong reason,
 * for example a typo in the test's own SQL, a missing row, or a different rule. So every
 * check here compares PostgreSQL's own error details:
 * - the SQLSTATE code (the kind of rule: 23505 unique, 23514 check, 23502 not null), and
 * - the name of the constraint, the column, or the reason code raised by a trigger.
 * Anything else, including the change being accepted, fails the test with a clear message.
 */
public final class Refusals {

	private Refusals() {
	}

	/** The kinds of rules a table can have, with PostgreSQL's SQLSTATE code for each. */
	public enum Rule {

		UNIQUE("23505"), CHECK("23514"), NOT_NULL("23502"), FOREIGN_KEY("23503");

		private final String sqlState;

		Rule(String sqlState) {
			this.sqlState = sqlState;
		}

	}

	/** A piece of test code that talks to the database. */
	@FunctionalInterface
	public interface DatabaseAction {

		void run() throws SQLException;

	}

	/** The change must be refused by the named constraint or unique index. */
	public static void assertRefusedBy(Rule rule, String constraint, DatabaseAction action) {
		String expected = rule + " constraint \"" + constraint + "\"";
		ServerErrorMessage error = serverRefusal(action, expected);
		if (!rule.sqlState.equals(error.getSQLState()) || !constraint.equals(error.getConstraint())) {
			throw new AssertionError("Expected refusal by " + expected + " (SQLSTATE " + rule.sqlState
					+ "), but the database said: " + describe(error));
		}
	}

	/** The change must be refused because the named column was left empty (NULL). */
	public static void assertNotNullRefused(String table, String column, DatabaseAction action) {
		String expected = "NOT NULL on " + table + "." + column;
		ServerErrorMessage error = serverRefusal(action, expected);
		if (!Rule.NOT_NULL.sqlState.equals(error.getSQLState()) || !table.equals(error.getTable())
				|| !column.equals(error.getColumn())) {
			throw new AssertionError("Expected refusal by " + expected + ", but the database said: " + describe(error));
		}
	}

	/**
	 * The change (or the COMMIT, for checks that wait until commit) must be refused by one of our
	 * triggers. Our triggers start their message with a reason code, e.g. "EMERGENCY_CONTACTS_EMPTY:".
	 */
	public static void assertRefusedByTrigger(String reasonCode, DatabaseAction action) {
		String expected = "trigger reason " + reasonCode;
		ServerErrorMessage error = serverRefusal(action, expected);
		String message = error.getMessage();
		if (!Rule.CHECK.sqlState.equals(error.getSQLState()) || message == null
				|| !message.startsWith(reasonCode + ":")) {
			throw new AssertionError("Expected refusal by " + expected + ", but the database said: " + describe(error));
		}
	}

	/**
	 * The change must be refused by one of the record-protection triggers (DB-E: history and audit
	 * rows). They raise a plain exception (SQLSTATE P0001) whose message starts with the given text.
	 */
	public static void assertRefusedByProtection(String messageStart, DatabaseAction action) {
		String expected = "protection trigger \"" + messageStart + "...\"";
		ServerErrorMessage error = serverRefusal(action, expected);
		String message = error.getMessage();
		if (!"P0001".equals(error.getSQLState()) || message == null || !message.startsWith(messageStart)) {
			throw new AssertionError("Expected refusal by " + expected + ", but the database said: " + describe(error));
		}
	}

	private static ServerErrorMessage serverRefusal(DatabaseAction action, String expected) {
		try {
			action.run();
		}
		catch (PSQLException ex) {
			if (ex.getServerErrorMessage() != null) {
				return ex.getServerErrorMessage();
			}
			throw new AssertionError("Expected refusal by " + expected + ", but got a non-database error: " + ex, ex);
		}
		catch (SQLException ex) {
			throw new AssertionError("Expected refusal by " + expected + ", but got: " + ex, ex);
		}
		throw new AssertionError("Expected refusal by " + expected + ", but the database ACCEPTED the change");
	}

	private static String describe(ServerErrorMessage error) {
		return "SQLSTATE " + error.getSQLState() + ", constraint " + error.getConstraint() + ", table "
				+ error.getTable() + ", column " + error.getColumn() + ", message \"" + error.getMessage() + "\"";
	}

}
