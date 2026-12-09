/**
 * Module "auth": Login, access and refresh tokens (rotation and reuse detection), password reset.
 * <p>
 * Owns tables: refresh_tokens, password_reset_tokens.<br>
 * Requirements: FR-AUTH-*.<br>
 * Design: docs/02-architecture.md section 4.
 */
package com.autorescue.auth;
