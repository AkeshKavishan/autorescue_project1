package com.autorescue.db.support;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Set;
import java.util.UUID;

/**
 * Creates small, VALID rows for database-rule tests, so each test only writes the one thing
 * it wants to break. Every value is obviously fake: e-mails end in ".invalid" (a domain that
 * can never exist) and phone numbers are "+94000000000" (not a real Sri Lankan number).
 *
 * This data exists only inside a test's temporary database; it is never a migration.
 */
public final class TestData {

	/** Approximate centre of Colombo (longitude, latitude). */
	public static final double COLOMBO_LON = 79.8612;

	public static final double COLOMBO_LAT = 6.9271;

	public static final String FAKE_PHONE = "+94000000000";

	private static final Set<String> ASSIGNED = Set.of("ACCEPTED", "ON_THE_WAY", "ARRIVED", "IN_PROGRESS", "COMPLETED");

	private static final Set<String> FINAL = Set.of("COMPLETED", "REJECTED", "EXPIRED", "CANCELLED");

	private final Connection db;

	private int counter;

	private Integer categoryId;

	private Integer fuelTypeId;

	private Integer brandId;

	private Integer modelId;

	private Integer serviceId;

	private Integer problemTypeId;

	public TestData(Connection db) {
		this.db = db;
	}

	// ----- accounts ---------------------------------------------------------------------------

	public UUID customer() throws SQLException {
		return user("CUSTOMER");
	}

	public UUID admin() throws SQLException {
		return user("ADMIN");
	}

	public UUID user(String role) throws SQLException {
		return userWithEmail(role, "user" + (++this.counter) + "@test.autorescue.invalid");
	}

	public UUID userWithEmail(String role, String email) throws SQLException {
		return uuid("""
				INSERT INTO users (role, full_name, email, phone, password_hash, age_confirmed, terms_version,
				                   terms_accepted_at)
				VALUES (?, 'Test User', ?, ?, 'not-a-real-hash', true, '1.0', now())
				RETURNING id""", role, email, FAKE_PHONE);
	}

	// ----- catalogue (created once per test database, on first use) --------------------------

	public int vehicleCategory() throws SQLException {
		if (this.categoryId == null) {
			this.categoryId = integer("INSERT INTO vehicle_categories (code, name) VALUES ('CAR', 'Car') RETURNING id");
		}
		return this.categoryId;
	}

	public int fuelType() throws SQLException {
		if (this.fuelTypeId == null) {
			this.fuelTypeId = integer("INSERT INTO fuel_types (code, name) VALUES ('PETROL', 'Petrol') RETURNING id");
		}
		return this.fuelTypeId;
	}

	public int otherFuelType() throws SQLException {
		return integer("INSERT INTO fuel_types (code, name) VALUES ('DIESEL', 'Diesel') RETURNING id");
	}

	public int brand() throws SQLException {
		if (this.brandId == null) {
			this.brandId = integer("INSERT INTO vehicle_brands (name) VALUES ('Toyota') RETURNING id");
		}
		return this.brandId;
	}

	public int model() throws SQLException {
		if (this.modelId == null) {
			this.modelId = integer(
					"INSERT INTO vehicle_models (brand_id, category_id, name) VALUES (?, ?, 'Corolla') RETURNING id",
					brand(), vehicleCategory());
		}
		return this.modelId;
	}

	public int service() throws SQLException {
		if (this.serviceId == null) {
			this.serviceId = integer("""
					INSERT INTO services (code, name, is_roadside) VALUES ('BATTERY_JUMP', 'Battery jump-start', true)
					RETURNING id""");
		}
		return this.serviceId;
	}

	public int problemType() throws SQLException {
		if (this.problemTypeId == null) {
			this.problemTypeId = integer(
					"INSERT INTO problem_types (code, name) VALUES ('BATTERY_DEAD', 'Battery dead') RETURNING id");
		}
		return this.problemTypeId;
	}

	// ----- providers and vehicles ---------------------------------------------------------------

	/** A new provider account with an APPROVED provider profile in Colombo (capacity 1). */
	public UUID approvedProvider() throws SQLException {
		return provider(user("PROVIDER"), "APPROVED");
	}

	/** A new APPROVED provider that can handle this many jobs at the same time (DB-A). */
	public UUID approvedProviderWithCapacity(int maxConcurrentJobs) throws SQLException {
		UUID provider = approvedProvider();
		execute("UPDATE providers SET max_concurrent_jobs = ? WHERE id = ?", maxConcurrentJobs, provider);
		return provider;
	}

	public UUID provider(UUID ownerUserId, String verificationStatus) throws SQLException {
		return uuid("""
				INSERT INTO providers (owner_user_id, business_name, provider_type, phone, address_line, city, district,
				                       location, service_radius_km, verification_status, accepting_requests)
				VALUES (?, 'Test Garage', 'GARAGE', ?, '1 Test Road', 'Colombo', 'Colombo',
				        ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, 10, ?, true)
				RETURNING id""", ownerUserId, FAKE_PHONE, COLOMBO_LON, COLOMBO_LAT, verificationStatus);
	}

	public UUID vehicle(UUID ownerUserId) throws SQLException {
		return uuid("""
				INSERT INTO vehicles (owner_user_id, category_id, fuel_type_id, brand_id, model_id, manufacture_year)
				VALUES (?, ?, ?, ?, ?, 2015)
				RETURNING id""", ownerUserId, vehicleCategory(), fuelType(), brand(), model());
	}

	// ----- assistance requests and offers -------------------------------------------------------

	/**
	 * A valid request in the given status. Accepted-or-later requests get the provider assigned;
	 * final ones get closed_at and a matching close reason.
	 */
	public UUID request(UUID customer, UUID provider, String status) throws SQLException {
		return requestWithKey(customer, provider, status, UUID.randomUUID());
	}

	public UUID requestWithKey(UUID customer, UUID provider, String status, UUID idempotencyKey) throws SQLException {
		String closeReason = switch (status) {
			case "COMPLETED" -> "COMPLETED";
			case "CANCELLED" -> "CANCELLED_BY_CUSTOMER";
			case "EXPIRED" -> "REQUEST_EXPIRED";
			case "REJECTED" -> "MAX_ATTEMPTS";
			default -> null;
		};
		return insertRequest(customer, provider, status, ASSIGNED.contains(status) ? provider : null, closeReason,
				FINAL.contains(status), idempotencyKey);
	}

	/** Full control over the columns that the request rules check (used to break one rule at a time). */
	public UUID insertRequest(UUID customer, UUID selectedProvider, String status, UUID assignedProvider,
			String closeReason, boolean setClosedAt, UUID idempotencyKey) throws SQLException {
		return uuid("""
				INSERT INTO assistance_requests (customer_user_id, vehicle_id, vehicle_snapshot, problem_type_id,
				    service_id, location, selected_provider_id, assigned_provider_id, status, close_reason,
				    attempt_timeout_seconds, max_attempts, expires_at, idempotency_key, accepted_at, closed_at)
				VALUES (?, ?, '{"brand": "Toyota", "model": "Corolla"}'::jsonb, ?, ?,
				        ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?, ?, ?, ?,
				        90, 5, now() + interval '30 minutes', ?,
				        CASE WHEN ? THEN now() END, CASE WHEN ? THEN now() END)
				RETURNING id""", customer, vehicle(customer), problemType(), service(), COLOMBO_LON, COLOMBO_LAT,
				selectedProvider, assignedProvider, status, closeReason, idempotencyKey, assignedProvider != null,
				setClosedAt);
	}

	/** An offer to a provider. Answered offers get responded_at; withdrawn ones get a reason. */
	public UUID attempt(UUID request, UUID provider, int attemptNo, String status) throws SQLException {
		return uuid("""
				INSERT INTO assistance_request_attempts (request_id, provider_id, attempt_no, status, selection,
				    distance_km, offered_at, expires_at, responded_at, withdraw_reason)
				VALUES (?, ?, ?, ?, ?, 1.50, now(), now() + interval '90 seconds',
				        CASE WHEN ? THEN now() END, ?)
				RETURNING id""", request, provider, attemptNo, status,
				(attemptNo == 1) ? "CUSTOMER_SELECTED" : "AUTO_NEXT", !"OFFERED".equals(status),
				"WITHDRAWN".equals(status) ? "REQUEST_CANCELLED" : null);
	}

	/** A history entry written by a user (customer, provider or admin), created now. */
	public void history(UUID request, String actorType, UUID actorUserId) throws SQLException {
		execute("""
				INSERT INTO request_status_history (request_id, from_status, to_status, actor_type, actor_user_id,
				    reason_code)
				VALUES (?, 'PENDING', 'CANCELLED', ?, ?, 'CUSTOMER_CANCELLED')""", request, actorType, actorUserId);
	}

	/** An admin audit entry, created the given number of days ago (0 = now). */
	public long audit(UUID admin, int daysAgo) throws SQLException {
		return number("""
				INSERT INTO admin_audit_log (admin_user_id, action, target_type, target_id, reason, created_at)
				VALUES (?, 'PROVIDER_APPROVED', 'PROVIDER', 'test-target', 'Test entry', now() - make_interval(days => ?))
				RETURNING id""", admin, daysAgo);
	}

	/** Runs a test-data script from src/test/resources (several statements in one go). */
	public void runScript(String resource) throws SQLException {
		String sql;
		try (InputStream in = TestData.class.getResourceAsStream(resource)) {
			if (in == null) {
				throw new IllegalStateException("Test resource not found: " + resource);
			}
			sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new IllegalStateException("Cannot read test resource " + resource, ex);
		}
		try (Statement statement = this.db.createStatement()) {
			statement.execute(sql);
		}
	}

	// ----- plain SQL --------------------------------------------------------------------------

	/** Runs INSERT/UPDATE/DELETE with ? parameters; returns the number of rows changed. */
	public int execute(String sql, Object... parameters) throws SQLException {
		try (PreparedStatement statement = prepare(sql, parameters)) {
			return statement.executeUpdate();
		}
	}

	/** Runs a query whose answer is one number, e.g. SELECT count(*). */
	public long number(String sql, Object... parameters) throws SQLException {
		try (PreparedStatement statement = prepare(sql, parameters); ResultSet rows = statement.executeQuery()) {
			rows.next();
			return rows.getLong(1);
		}
	}

	/** Runs a query whose answer is one piece of text. */
	public String text(String sql, Object... parameters) throws SQLException {
		try (PreparedStatement statement = prepare(sql, parameters); ResultSet rows = statement.executeQuery()) {
			rows.next();
			return rows.getString(1);
		}
	}

	private UUID uuid(String sql, Object... parameters) throws SQLException {
		try (PreparedStatement statement = prepare(sql, parameters); ResultSet rows = statement.executeQuery()) {
			rows.next();
			return rows.getObject(1, UUID.class);
		}
	}

	private int integer(String sql, Object... parameters) throws SQLException {
		return (int) number(sql, parameters);
	}

	private PreparedStatement prepare(String sql, Object... parameters) throws SQLException {
		PreparedStatement statement = this.db.prepareStatement(sql);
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
