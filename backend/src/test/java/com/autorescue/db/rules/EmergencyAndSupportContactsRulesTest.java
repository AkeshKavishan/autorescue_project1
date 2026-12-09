package com.autorescue.db.rules;

import static com.autorescue.db.support.Refusals.Rule.CHECK;
import static com.autorescue.db.support.Refusals.Rule.UNIQUE;
import static com.autorescue.db.support.Refusals.assertNotNullRefused;
import static com.autorescue.db.support.Refusals.assertRefusedBy;
import static com.autorescue.db.support.Refusals.assertRefusedByTrigger;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.autorescue.db.support.IsolatedDatabaseTest;

/**
 * UI-7 checks (docs/03-database.md section 5.7): the public emergency numbers and the support
 * contacts. Each test starts from the real V2 seed: Sri Lanka Police 119, Ambulance 1990, Fire 110.
 *
 * Support numbers used here are deliberately unassignable test values (+94 followed by zeros),
 * never real contact details (UI-5), and they exist only in the test's temporary database.
 */
@DisplayName("Database rules: emergency numbers and support contacts (UI-7)")
class EmergencyAndSupportContactsRulesTest extends IsolatedDatabaseTest {

	private static final String INSERT_EMERGENCY = """
			INSERT INTO emergency_contacts (country_code, service_code, name, phone, description, source,
			    last_verified_on, sort_order)
			VALUES ('LK', ?, 'Test service', ?, 'Test description', ?, DATE '2026-12-09', 9)""";

	private static final String INSERT_SUPPORT = "INSERT INTO support_contacts (country_code, channel, value) VALUES ('LK', ?, ?)";

	@Test
	@DisplayName("UI7-01 An emergency number that is not 3-15 digits is refused")
	void ui7_01_invalidEmergencyNumberIsRefused() throws SQLException {
		for (String invalid : new String[] { "11", "+94119", "11 9", "119a", "" }) {
			assertRefusedBy(CHECK, "emergency_contacts_phone_check",
					() -> this.data.execute(INSERT_EMERGENCY, "COAST_GUARD", invalid, "Test source"));
		}
		assertThat(activeLkNumbers()).isEqualTo(3);
	}

	@Test
	@DisplayName("UI7-02 An emergency number without a source is refused")
	void ui7_02_missingSourceIsRefused() throws SQLException {
		assertNotNullRefused("emergency_contacts", "source",
				() -> this.data.execute(INSERT_EMERGENCY, "COAST_GUARD", "118", null));
		assertRefusedBy(CHECK, "emergency_contacts_source_check",
				() -> this.data.execute(INSERT_EMERGENCY, "COAST_GUARD", "118", "   "));
	}

	@Test
	@DisplayName("UI7-03 The same service cannot be listed twice for one country")
	void ui7_03_duplicateServiceIsRefused() throws SQLException {
		assertRefusedBy(UNIQUE, "ux_emergency_contacts",
				() -> this.data.execute(INSERT_EMERGENCY, "POLICE", "118", "Test source"));
	}

	@Test
	@DisplayName("UI7-04 Deleting all of a country's emergency numbers is refused at COMMIT")
	void ui7_04_deletingAllNumbersIsRefusedAtCommit() throws SQLException {
		this.db.setAutoCommit(false);
		// The DELETE itself is allowed (the check waits until commit, see UI7-06)...
		assertThat(this.data.execute("DELETE FROM emergency_contacts WHERE country_code = 'LK'")).isEqualTo(3);
		// ...but the commit is refused, and the whole transaction is undone.
		assertRefusedByTrigger("EMERGENCY_CONTACTS_EMPTY", this.db::commit);
		this.db.setAutoCommit(true);

		assertThat(activeLkNumbers()).isEqualTo(3);
	}

	@Test
	@DisplayName("UI7-05 Deactivating all of a country's emergency numbers is refused at COMMIT")
	void ui7_05_deactivatingAllNumbersIsRefusedAtCommit() throws SQLException {
		this.db.setAutoCommit(false);
		assertThat(this.data.execute("UPDATE emergency_contacts SET active = false WHERE country_code = 'LK'"))
			.isEqualTo(3);
		assertRefusedByTrigger("EMERGENCY_CONTACTS_EMPTY", this.db::commit);
		this.db.setAutoCommit(true);

		assertThat(activeLkNumbers()).isEqualTo(3);
	}

	@Test
	@DisplayName("UI7-06 Replacing the whole list in one transaction is allowed")
	void ui7_06_replacingTheListInOneTransactionIsAllowed() throws SQLException {
		this.db.setAutoCommit(false);
		this.data.execute("DELETE FROM emergency_contacts WHERE country_code = 'LK'");
		this.data.execute(INSERT_EMERGENCY, "POLICE", "119", "Re-verified test source");
		this.data.execute(INSERT_EMERGENCY, "AMBULANCE", "1990", "Re-verified test source");
		this.data.execute(INSERT_EMERGENCY, "FIRE", "110", "Re-verified test source");
		this.db.commit();
		this.db.setAutoCommit(true);

		assertThat(activeLkNumbers()).isEqualTo(3);
		assertThat(this.data.number(
				"SELECT count(*) FROM emergency_contacts WHERE source = 'Re-verified test source' AND active")).isEqualTo(3);
	}

	@Test
	@DisplayName("UI7-07 A support WhatsApp number not in international format is refused")
	void ui7_07_supportWhatsappNotInternationalIsRefused() throws SQLException {
		for (String invalid : new String[] { "0000000000", "94000000000", "+94 000 000 000", "+0400000000" }) {
			assertRefusedBy(CHECK, "ck_support_value", () -> this.data.execute(INSERT_SUPPORT, "WHATSAPP", invalid));
		}
		assertThat(this.data.number("SELECT count(*) FROM support_contacts")).isZero();
	}

	@Test
	@DisplayName("UI7-08 A support number in international format is accepted (phone and WhatsApp)")
	void ui7_08_validInternationalSupportNumberIsAccepted() throws SQLException {
		assertThat(this.data.execute(INSERT_SUPPORT, "PHONE", "+94000000001")).isOne();
		assertThat(this.data.execute(INSERT_SUPPORT, "WHATSAPP", "+94000000002")).isOne();
	}

	@Test
	@DisplayName("UI7-09 A support e-mail address is checked")
	void ui7_09_supportEmailIsChecked() throws SQLException {
		for (String invalid : new String[] { "support", "support@autorescue", "support @test.invalid" }) {
			assertRefusedBy(CHECK, "ck_support_value", () -> this.data.execute(INSERT_SUPPORT, "EMAIL", invalid));
		}
		assertThat(this.data.execute(INSERT_SUPPORT, "EMAIL", "support@test.autorescue.invalid")).isOne();
	}

	private long activeLkNumbers() throws SQLException {
		return this.data.number("SELECT count(*) FROM emergency_contacts WHERE country_code = 'LK' AND active");
	}

}
