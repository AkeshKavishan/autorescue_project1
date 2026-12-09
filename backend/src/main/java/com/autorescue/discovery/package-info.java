/**
 * Module "discovery": Finding, matching and ranking nearby providers; open-now. Owns no tables: read-only PostGIS queries on the provider and catalog tables (the one listed exception).
 * <p>
 * Owns tables: none.<br>
 * Requirements: FR-DISC-*, BR-01..02.<br>
 * Design: docs/02-architecture.md section 4.
 */
package com.autorescue.discovery;
