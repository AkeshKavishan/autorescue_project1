package com.autorescue.db.rules;

import static com.autorescue.db.support.Refusals.assertRefusedByProtection;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.autorescue.db.support.IsolatedDatabaseTest;

/**
 * M1 database tests 17, 18, 31 and 32 (docs/03-database.md sections 8 and 9.5, DB-E): request
 * history and the admin audit log can never be edited, and can be deleted only after the
 * retention period (provisional: 3 years).
 */
@DisplayName("Database rules: protected history and audit records (M1 tests 17, 18, 31, 32)")
class ProtectedRecordsRulesTest extends IsolatedDatabaseTest {

	private static final String NO_UPDATE = "Table %s is protected: UPDATE is not allowed";

	private static final String TOO_YOUNG = "Table %s is protected: rows younger than the retention period";

	@Test
	@DisplayName("DB-17 A request history row cannot be edited")
	void db17_editingAHistoryRowIsRefused() throws SQLException {
		UUID customer = this.data.customer();
		UUID request = this.data.request(customer, this.data.approvedProvider(), "CANCELLED");
		this.data.history(request, "CUSTOMER", customer);

		assertRefusedByProtection(NO_UPDATE.formatted("request_status_history"),
				() -> this.data.execute("UPDATE request_status_history SET reason_code = 'EDITED' WHERE request_id = ?",
						request));
		assertThat(this.data.text("SELECT reason_code FROM request_status_history WHERE request_id = ?", request))
			.isEqualTo("CUSTOMER_CANCELLED");
	}

	@Test
	@DisplayName("DB-18 An audit row cannot be edited, and a recent one cannot be deleted")
	void db18_editingOrDeletingARecentAuditRowIsRefused() throws SQLException {
		long entry = this.data.audit(this.data.admin(), 0);

		assertRefusedByProtection(NO_UPDATE.formatted("admin_audit_log"),
				() -> this.data.execute("UPDATE admin_audit_log SET reason = 'Edited' WHERE id = ?", entry));
		assertRefusedByProtection(TOO_YOUNG.formatted("admin_audit_log"),
				() -> this.data.execute("DELETE FROM admin_audit_log WHERE id = ?", entry));
		assertThat(this.data.text("SELECT reason FROM admin_audit_log WHERE id = ?", entry)).isEqualTo("Test entry");
	}

	@Test
	@DisplayName("DB-31 An audit row older than the retention period can be deleted")
	void db31_deletingAnAuditRowOlderThanRetentionIsAllowed() throws SQLException {
		UUID admin = this.data.admin();
		long old = this.data.audit(admin, 3 * 366);
		long recent = this.data.audit(admin, 0);

		assertThat(this.data.execute("DELETE FROM admin_audit_log WHERE id = ?", old)).isOne();
		assertThat(this.data.number("SELECT count(*) FROM admin_audit_log WHERE id = ?", recent)).isOne();
	}

	@Test
	@DisplayName("DB-32 A recent request history row cannot be deleted")
	void db32_deletingARecentHistoryRowIsRefused() throws SQLException {
		UUID customer = this.data.customer();
		UUID request = this.data.request(customer, this.data.approvedProvider(), "CANCELLED");
		this.data.history(request, "CUSTOMER", customer);

		assertRefusedByProtection(TOO_YOUNG.formatted("request_status_history"),
				() -> this.data.execute("DELETE FROM request_status_history WHERE request_id = ?", request));
		assertThat(this.data.number("SELECT count(*) FROM request_status_history WHERE request_id = ?", request))
			.isOne();
	}

}
