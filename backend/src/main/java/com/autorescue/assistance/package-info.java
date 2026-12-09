/**
 * Module "assistance": Help requests and offers to providers: the request and attempt state machines, offer-next, timeouts.
 * <p>
 * Owns tables: assistance_requests, assistance_request_attempts, request_status_history.<br>
 * Requirements: FR-ASSIST-*, BR-03..13.<br>
 * Design: docs/02-architecture.md section 4.
 */
package com.autorescue.assistance;
