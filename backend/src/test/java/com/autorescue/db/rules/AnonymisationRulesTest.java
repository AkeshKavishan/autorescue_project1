package com.autorescue.db.rules;

import static com.autorescue.db.support.Refusals.Rule.CHECK;
import static com.autorescue.db.support.Refusals.assertRefusedBy;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.autorescue.db.support.IsolatedDatabaseTest;
import com.autorescue.db.support.Transitions;

/**
 * M1 database tests 33-36 (docs/03-database.md section 8.3, DB-G): a deleted account can be
 * anonymised without breaking any rule, while an ACTIVE user or APPROVED provider must keep
 * a phone number. The anonymisation steps follow the section 8.3 table; the Java version is
 * built with account deletion (AD-08).
 */
@DisplayName("Database rules: account deletion and anonymisation (M1 tests 33-36, DB-G)")
class AnonymisationRulesTest extends IsolatedDatabaseTest {

	/** Section 8.3, the users row: name, e-mail, phone, password, status, deleted_at, token_version. */
	private static final String ANONYMISE_USER = """
			UPDATE users SET
			    full_name = 'Deleted user',
			    email = 'deleted+' || id || '@invalid',
			    phone = NULL, suspended_reason = NULL, last_login_at = NULL,
			    password_hash = '!deleted-account-no-login',
			    status = 'DELETED', deleted_at = now(), token_version = token_version + 1, updated_at = now()
			WHERE id = ?""";

	/** Exact location rounded to about 1 km (0.01 degree). */
	private static final String ROUNDED_LOCATION = """
			ST_SetSRID(ST_MakePoint(round(ST_X(location::geometry)::numeric, 2)::float8,
			                        round(ST_Y(location::geometry)::numeric, 2)::float8), 4326)::geography""";

	@Test
	@DisplayName("DB-33 A customer can be anonymised (name, e-mail and phone erased) without breaking any rule")
	void db33_customerAnonymisationIsAccepted() throws SQLException {
		UUID customer = this.data.customer();
		UUID provider = this.data.approvedProvider();
		UUID vehicle = this.data.vehicle(customer);
		this.data.execute("UPDATE vehicles SET registration_number = 'WP CAB-0000', nickname = 'Test car', "
				+ "notes = 'Test notes' WHERE id = ?", vehicle);
		UUID request = this.data.request(customer, provider, "COMPLETED");
		this.data.execute("""
				UPDATE assistance_requests SET description = 'Battery is dead', location_note = 'Near the gate',
				    vehicle_snapshot = vehicle_snapshot || '{"registrationNumber": "WP CAB-0000"}'::jsonb
				WHERE id = ?""", request);
		this.data.execute("""
				INSERT INTO reviews (request_id, provider_id, customer_user_id, rating, comment)
				VALUES (?, ?, ?, 5, 'Very helpful')""", request, provider, customer);

		this.db.setAutoCommit(false);
		this.data.execute(ANONYMISE_USER, customer);
		this.data.execute("DELETE FROM refresh_tokens WHERE user_id = ?", customer);
		this.data.execute("DELETE FROM device_tokens WHERE user_id = ?", customer);
		this.data.execute("DELETE FROM notifications WHERE user_id = ?", customer);
		this.data.execute("""
				UPDATE vehicles SET registration_number = NULL, nickname = NULL, notes = NULL, deleted_at = now()
				WHERE owner_user_id = ?""", customer);
		this.data.execute("UPDATE assistance_requests SET description = NULL, location_note = NULL, cancel_reason = NULL, "
				+ "vehicle_snapshot = vehicle_snapshot - 'registrationNumber', location = " + ROUNDED_LOCATION
				+ " WHERE customer_user_id = ?", customer);
		this.data.execute("UPDATE reviews SET comment = NULL WHERE customer_user_id = ?", customer);
		this.db.commit();
		this.db.setAutoCommit(true);

		assertThat(this.data.text("SELECT full_name || '|' || email || '|' || coalesce(phone, '-') || '|' || status "
				+ "FROM users WHERE id = ?", customer))
			.isEqualTo("Deleted user|deleted+" + customer + "@invalid|-|DELETED");
		assertThat(this.data.number("SELECT count(*) FROM vehicles WHERE id = ? AND registration_number IS NULL "
				+ "AND deleted_at IS NOT NULL", vehicle)).isOne();
		assertThat(this.data.number("SELECT count(*) FROM assistance_requests WHERE id = ? AND description IS NULL "
				+ "AND vehicle_snapshot -> 'registrationNumber' IS NULL", request)).isOne();
		// The anonymous star rating stays, so the provider's rating remains fair.
		assertThat(this.data.text("SELECT rating_avg || ' (' || rating_count || ')' FROM providers WHERE id = ?",
				provider)).isEqualTo("5.00 (1)");
		assertThat(this.data.number("SELECT count(*) FROM v_provider_stats_mismatch")).isZero();
	}

	@Test
	@DisplayName("DB-34 A provider account can be closed and anonymised without breaking any rule")
	void db34_providerCloseAndAnonymisationIsAccepted() throws SQLException {
		UUID owner = this.data.user("PROVIDER");
		UUID provider = this.data.provider(owner, "APPROVED");
		this.data.execute("""
				INSERT INTO provider_verification_documents (provider_id, doc_type, storage_key, original_filename,
				    content_type, size_bytes)
				VALUES (?, 'NIC', 'documents/nic', 'nic.pdf', 'application/pdf', 1024)""", provider);
		// Some finished work, which must stay (anonymously) for the customers' history.
		UUID request = this.data.request(this.data.customer(), provider, "PENDING");
		Transitions.acceptRequest(this.db, request, provider);
		Transitions.completeRequest(this.db, request);

		this.db.setAutoCommit(false);
		this.data.execute(ANONYMISE_USER, owner);
		this.data.execute("UPDATE providers SET business_name = 'Deleted provider', phone = NULL, address_line = NULL, "
				+ "description = NULL, verification_status = 'CLOSED', accepting_requests = false, location = "
				+ ROUNDED_LOCATION + ", updated_at = now() WHERE id = ?", provider);
		this.data.execute("DELETE FROM provider_verification_documents WHERE provider_id = ?", provider);
		this.db.commit();
		this.db.setAutoCommit(true);

		assertThat(this.data.text("SELECT business_name || '|' || verification_status || '|' || coalesce(phone, '-') "
				+ "FROM providers WHERE id = ?", provider)).isEqualTo("Deleted provider|CLOSED|-");
		assertThat(this.data.number("SELECT count(*) FROM provider_verification_documents")).isZero();
		assertThat(this.data.text("SELECT status FROM assistance_requests WHERE id = ?", request)).isEqualTo("COMPLETED");
	}

	@Test
	@DisplayName("DB-35 An ACTIVE user cannot be left without a phone number")
	void db35_activeUserWithoutPhoneIsRefused() throws SQLException {
		UUID customer = this.data.customer();

		assertRefusedBy(CHECK, "ck_users_phone",
				() -> this.data.execute("UPDATE users SET phone = NULL WHERE id = ?", customer));
	}

	@Test
	@DisplayName("DB-36 An APPROVED provider cannot be left without a phone number")
	void db36_approvedProviderWithoutPhoneIsRefused() throws SQLException {
		UUID provider = this.data.approvedProvider();

		assertRefusedBy(CHECK, "ck_providers_contact",
				() -> this.data.execute("UPDATE providers SET phone = NULL WHERE id = ?", provider));
	}

}
