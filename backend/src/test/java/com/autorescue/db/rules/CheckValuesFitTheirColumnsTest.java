package com.autorescue.db.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.autorescue.db.support.CheckValueLengthGuard;
import com.autorescue.db.support.IsolatedDatabaseTest;

/**
 * Schema-wide guard added in M2-DB-02 (fixed by V3): every value a CHECK constraint allows must
 * fit in its column. This catches the whole class of the doc_type defect in any future migration.
 */
@DisplayName("Database rules: every CHECK value fits its column (M2-DB-02 guard)")
class CheckValuesFitTheirColumnsTest extends IsolatedDatabaseTest {

	@Test
	@DisplayName("GUARD-01 No CHECK constraint allows a value longer than its column")
	void guard01_noCheckAllowsAValueLongerThanItsColumn() throws SQLException {
		CheckValueLengthGuard.Result result = CheckValueLengthGuard.scan(this.db);

		assertThat(result.tooLong()).isEmpty();
		// Proof that the scan really looked: every quoted value was linked to a column,
		// and the schema's many allowed values (roles, statuses, reasons...) were all checked.
		assertThat(result.unlinkedValues()).isEmpty();
		assertThat(result.valuesChecked()).isGreaterThan(80);
	}

	@Test
	@DisplayName("GUARD-02 The guard detects planted too-long values (one-column and multi-column CHECKs)")
	void guard02_detectsPlantedTooLongValues() throws SQLException {
		// Only in this test's private database: a varchar(5) column whose rules allow longer values.
		this.data.execute("""
				CREATE TABLE planted_guard_check (
				    kind  varchar(5) CHECK (kind IN ('SHORT', 'TOO_LONG')),
				    note  integer,
				    CONSTRAINT ck_planted_multi CHECK ((kind = 'LONGER_VALUE') = (note IS NULL)))""");

		CheckValueLengthGuard.Result result = CheckValueLengthGuard.scan(this.db);

		assertThat(result.tooLong()).hasSize(2)
			.anyMatch((line) -> line.contains("planted_guard_check.kind") && line.contains("'TOO_LONG'"))
			.anyMatch((line) -> line.contains("ck_planted_multi") && line.contains("'LONGER_VALUE'"));
		assertThat(result.unlinkedValues()).isEmpty();
	}

}
