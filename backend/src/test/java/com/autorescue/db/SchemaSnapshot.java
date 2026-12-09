package com.autorescue.db;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * A text "photograph" of a database's complete AutoRescue structure, read from
 * PostgreSQL's own catalogue. Two databases built the same way give identical snapshots.
 *
 * Each line describes one thing:
 * extension | table | column (position, type, NOT NULL, default, identity) |
 * constraint (primary key, foreign key with ON DELETE, CHECK, UNIQUE: exact definition) |
 * index (exact definition) | sequence | function (exact source) | trigger (exact definition) |
 * view (exact query) | seeded contact rows.
 *
 * Objects that belong to an extension (PostGIS's spatial_ref_sys, its functions and views)
 * and Flyway's own flyway_schema_history table are left out: they are not part of our design.
 */
final class SchemaSnapshot {

	/*
	 * Every catalogue value joined with || is cast to text explicitly. Some catalogue columns use
	 * PostgreSQL's one-byte type "char" (contype, attidentity, attgenerated); "text || \"char\"" is
	 * ambiguous, so PostgreSQL refuses it with "operator is not unique". With ::text everywhere,
	 * only the plain text || text operator can apply.
	 */

	/** Matches objects of schema public that no extension owns. Used as: ... WHERE <filter on class c>. */
	private static final String OUR_RELATION = """
			c.relnamespace = 'public'::regnamespace
			AND c.relname <> 'flyway_schema_history'
			AND NOT EXISTS (SELECT 1 FROM pg_depend d
			                WHERE d.classid = 'pg_class'::regclass AND d.objid = c.oid AND d.deptype = 'e')""";

	private static final String[] QUERIES = {
			// extensions (name only: both databases use the same image)
			"SELECT 'extension|' || extname::text FROM pg_extension",
			// tables and views: name and kind (r = table, v = view, S = sequence)
			"SELECT CASE c.relkind WHEN 'r' THEN 'table|' WHEN 'v' THEN 'view|' WHEN 'S' THEN 'sequence|' END"
					+ " || c.relname::text FROM pg_class c WHERE c.relkind IN ('r', 'v', 'S') AND " + OUR_RELATION,
			// columns: position, exact type (e.g. geography(Point,4326)), NOT NULL, default, identity, generated
			"SELECT 'column|' || c.relname::text || '|' || lpad(a.attnum::text, 3, '0') || '|' || a.attname::text || '|'"
					+ " || format_type(a.atttypid, a.atttypmod) || '|notnull=' || a.attnotnull::text"
					+ " || '|default=' || coalesce(pg_get_expr(ad.adbin, ad.adrelid), '')"
					+ " || '|identity=' || a.attidentity::text || '|generated=' || a.attgenerated::text"
					+ " FROM pg_class c JOIN pg_attribute a ON a.attrelid = c.oid"
					+ " LEFT JOIN pg_attrdef ad ON ad.adrelid = c.oid AND ad.adnum = a.attnum"
					+ " WHERE c.relkind IN ('r', 'v') AND a.attnum > 0 AND NOT a.attisdropped AND " + OUR_RELATION,
			// constraints: p = primary key, f = foreign key, c = CHECK, u = UNIQUE, x = exclusion, t = trigger
			"SELECT 'constraint|' || c.relname::text || '|' || con.conname::text || '|' || con.contype::text || '|'"
					+ " || pg_get_constraintdef(con.oid) || '|deferrable=' || con.condeferrable::text"
					+ " || '|deferred=' || con.condeferred::text"
					+ " FROM pg_constraint con JOIN pg_class c ON c.oid = con.conrelid WHERE " + OUR_RELATION,
			// indexes, including partial (WHERE) and spatial (USING gist) ones
			"SELECT 'index|' || c.relname::text || '|' || i.relname::text || '|' || pg_get_indexdef(i.oid)"
					+ " FROM pg_index x JOIN pg_class c ON c.oid = x.indrelid JOIN pg_class i ON i.oid = x.indexrelid"
					+ " WHERE " + OUR_RELATION,
			// functions written by us: exact source code
			"SELECT 'function|' || p.proname::text || '(' || pg_get_function_identity_arguments(p.oid) || ')|'"
					+ " || pg_get_functiondef(p.oid) FROM pg_proc p"
					+ " WHERE p.pronamespace = 'public'::regnamespace AND NOT EXISTS (SELECT 1 FROM pg_depend d"
					+ " WHERE d.classid = 'pg_proc'::regclass AND d.objid = p.oid AND d.deptype = 'e')",
			// triggers written by us (not PostgreSQL's internal foreign-key triggers): exact definition
			"SELECT 'trigger|' || c.relname::text || '|' || t.tgname::text || '|' || pg_get_triggerdef(t.oid)"
					+ " FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid WHERE NOT t.tgisinternal AND "
					+ OUR_RELATION,
			// views: exact query
			"SELECT 'viewdef|' || c.relname::text || '|' || pg_get_viewdef(c.oid) FROM pg_class c"
					+ " WHERE c.relkind = 'v' AND " + OUR_RELATION,
			// seeded data: emergency numbers (updated_at is "now()", so it is left out) and support contacts
			"SELECT 'row|emergency_contacts|' || concat_ws('|', id, country_code, service_code, name, phone,"
					+ " description, source, last_verified_on, sort_order, active, updated_by) FROM emergency_contacts",
			"SELECT 'rowcount|support_contacts|' || count(*)::text FROM support_contacts" };

	private SchemaSnapshot() {
	}

	/** All lines, sorted, so the order in which things were created does not matter. */
	static List<String> take(Connection connection) throws SQLException {
		TreeSet<String> lines = new TreeSet<>();
		try (Statement statement = connection.createStatement()) {
			for (String query : QUERIES) {
				if (query.contains("FROM emergency_contacts") || query.contains("FROM support_contacts")) {
					if (!tableExists(statement, query.contains("emergency") ? "emergency_contacts" : "support_contacts")) {
						continue;
					}
				}
				try (ResultSet rows = statement.executeQuery(query)) {
					ResultSetMetaData meta = rows.getMetaData();
					while (rows.next()) {
						String line = rows.getString(1);
						if (line != null && meta.getColumnCount() == 1) {
							lines.add(line);
						}
					}
				}
			}
		}
		return new ArrayList<>(lines);
	}

	/** Lines that exist in only one of the two snapshots, marked with where they were found. */
	static List<String> differences(List<String> expected, String expectedName, List<String> actual, String actualName) {
		List<String> result = new ArrayList<>();
		TreeSet<String> left = new TreeSet<>(expected);
		TreeSet<String> right = new TreeSet<>(actual);
		for (String line : left) {
			if (!right.contains(line)) {
				result.add("only in " + expectedName + ": " + line);
			}
		}
		for (String line : right) {
			if (!left.contains(line)) {
				result.add("only in " + actualName + ": " + line);
			}
		}
		return result;
	}

	private static boolean tableExists(Statement statement, String table) throws SQLException {
		try (ResultSet rows = statement.executeQuery("SELECT to_regclass('public." + table + "') IS NOT NULL")) {
			return rows.next() && rows.getBoolean(1);
		}
	}

}
