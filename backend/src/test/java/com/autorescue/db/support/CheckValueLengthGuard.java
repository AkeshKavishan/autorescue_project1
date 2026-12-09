package com.autorescue.db.support;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Schema-wide guard (added in M2-DB-02 after the doc_type defect): no CHECK constraint may
 * allow a text value that is longer than the column it is compared with. Such a value passes
 * the rule but can never be stored ("value too long").
 *
 * How it works: PostgreSQL gives back every CHECK in a fixed form, e.g.
 *   ((doc_type)::text = ANY ((ARRAY['BUSINESS_REGISTRATION'::character varying, ...])::text[]))
 *   ((status)::text = 'DELETED'::text)
 * (after some column changes PostgreSQL writes the list as ARRAY[('A'::character varying)::text, ...]:
 * both forms are understood).
 * The guard finds every "column compared with value(s)", looks up the column's maximum length,
 * and reports each value that is too long. Regular-expression patterns (the ~ operator) are not
 * values and are skipped. To make sure nothing is skipped by accident, it also counts every
 * quoted value in every CHECK and reports any value it could not link to a column.
 */
public final class CheckValueLengthGuard {

	/** A column compared with one value or with ANY of a list of values. */
	private static final Pattern COMPARISON = Pattern.compile(
			"\\(?\\(?(\\w+)\\)?(?:::[a-z ]+?)?\\s+(?:=|<>|IS DISTINCT FROM|IS NOT DISTINCT FROM)\\s+"
					+ "(?:ANY \\(\\(?ARRAY\\[(.*?)\\]|('(?:[^']|'')*'))");

	/** A quoted value with its type, e.g. 'NIC'::character varying. */
	private static final Pattern VALUE = Pattern.compile("'((?:[^']|'')*)'::(?:text|character varying|bpchar)");

	/** A quoted value used as a regular-expression pattern: not a value. */
	private static final Pattern PATTERN_VALUE = Pattern.compile("!?~\\*?\\s+'(?:[^']|'')*'::text");

	/** Everything the guard found. */
	public record Result(List<String> tooLong, List<String> unlinkedValues, int valuesChecked) {
	}

	private CheckValueLengthGuard() {
	}

	public static Result scan(Connection db) throws SQLException {
		Map<String, Integer> maxLength = new HashMap<>();
		List<String[]> checks = new ArrayList<>();
		try (Statement statement = db.createStatement()) {
			try (ResultSet rows = statement.executeQuery("""
					SELECT table_name, column_name, character_maximum_length FROM information_schema.columns
					WHERE table_schema = 'public' AND character_maximum_length IS NOT NULL""")) {
				while (rows.next()) {
					maxLength.put(rows.getString(1) + "." + rows.getString(2), rows.getInt(3));
				}
			}
			try (ResultSet rows = statement.executeQuery("""
					SELECT c.relname, con.conname, pg_get_constraintdef(con.oid)
					FROM pg_constraint con JOIN pg_class c ON c.oid = con.conrelid
					WHERE con.contype = 'c' AND c.relnamespace = 'public'::regnamespace
					  AND c.relname <> 'flyway_schema_history'
					  AND NOT EXISTS (SELECT 1 FROM pg_depend d
					                  WHERE d.classid = 'pg_class'::regclass AND d.objid = c.oid AND d.deptype = 'e')""")) {
				while (rows.next()) {
					checks.add(new String[] { rows.getString(1), rows.getString(2), rows.getString(3) });
				}
			}
		}

		List<String> tooLong = new ArrayList<>();
		List<String> unlinked = new ArrayList<>();
		int checked = 0;
		for (String[] check : checks) {
			String table = check[0];
			String definition = PATTERN_VALUE.matcher(check[2]).replaceAll("<pattern>");
			int linked = 0;
			Matcher comparison = COMPARISON.matcher(definition);
			while (comparison.find()) {
				String column = comparison.group(1);
				String values = (comparison.group(2) != null) ? comparison.group(2) : comparison.group(3);
				Matcher value = Pattern.compile("'((?:[^']|'')*)'").matcher(values);
				while (value.find()) {
					linked++;
					checked++;
					String text = value.group(1).replace("''", "'");
					Integer limit = maxLength.get(table + "." + column);
					if (limit != null && text.length() > limit) {
						tooLong.add(table + "." + column + " is limited to " + limit + " characters, but "
								+ check[1] + " allows '" + text + "' (" + text.length() + " characters)");
					}
				}
			}
			int quoted = 0;
			for (Matcher value = VALUE.matcher(definition); value.find();) {
				quoted++;
			}
			if (quoted != linked) {
				unlinked.add(table + "." + check[1] + ": " + quoted + " values, " + linked + " linked to a column");
			}
		}
		return new Result(tooLong, unlinked, checked);
	}

}
