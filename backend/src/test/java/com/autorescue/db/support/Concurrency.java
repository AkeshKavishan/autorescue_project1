package com.autorescue.db.support;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Tools for REAL race tests between two database sessions, without guessing at timing:
 *
 * 1. Session A changes a row and does not commit yet (it holds the row's lock).
 * 2. Session B's change is started in the background; it must wait for A.
 * 3. awaitWaitingForLock() asks PostgreSQL itself (pg_stat_activity) until B is really blocked
 *    on a lock. No sleep() guesses: if B never blocks, the test fails with a clear message.
 * 4. A commits (or rolls back); result() then collects what B got.
 */
public final class Concurrency {

	private static final long WAIT_SECONDS = 15;

	private Concurrency() {
	}

	/** The server process id of a session, used to watch it in pg_stat_activity. */
	public static int backendPid(Connection session) throws SQLException {
		try (PreparedStatement statement = session.prepareStatement("SELECT pg_backend_pid()");
				ResultSet rows = statement.executeQuery()) {
			rows.next();
			return rows.getInt(1);
		}
	}

	/** Runs a database change on its own thread, so the test can continue while it waits. */
	public static <T> Future<T> inBackground(Callable<T> work) {
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			return executor.submit(work);
		}
		finally {
			executor.shutdown();
		}
	}

	/** Waits until the session with this pid is blocked waiting for a lock held by another session. */
	public static void awaitWaitingForLock(Connection observer, int pid) throws SQLException {
		awaitWaitingForLock(observer, pid, WAIT_SECONDS);
	}

	/** Same, with a custom time limit in seconds. */
	public static void awaitWaitingForLock(Connection observer, int pid, long seconds) throws SQLException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
		while (System.nanoTime() < deadline) {
			try (PreparedStatement statement = observer
				.prepareStatement("SELECT wait_event_type FROM pg_stat_activity WHERE pid = ?")) {
				statement.setInt(1, pid);
				try (ResultSet rows = statement.executeQuery()) {
					if (rows.next() && "Lock".equals(rows.getString(1))) {
						return;
					}
				}
			}
			try {
				Thread.sleep(20);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
				throw new AssertionError("Interrupted while waiting for session " + pid, ex);
			}
		}
		throw new AssertionError("Session " + pid + " never waited for a lock within " + seconds
				+ " s: the race did not happen as intended");
	}

	/** What the background change returned, or the database error it ended with. */
	public static <T> T result(Future<T> background) throws SQLException {
		try {
			return background.get(WAIT_SECONDS, TimeUnit.SECONDS);
		}
		catch (ExecutionException ex) {
			if (ex.getCause() instanceof SQLException sqlException) {
				throw sqlException;
			}
			throw new AssertionError("Background change failed unexpectedly", ex.getCause());
		}
		catch (TimeoutException ex) {
			throw new AssertionError("Background change did not finish within " + WAIT_SECONDS + " s", ex);
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new AssertionError("Interrupted while waiting for the background change", ex);
		}
	}

}
