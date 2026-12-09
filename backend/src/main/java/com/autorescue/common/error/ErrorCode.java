package com.autorescue.common.error;

import java.net.URI;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import org.springframework.http.HttpStatus;

/**
 * The 31 stable error codes of the API, in the same order as the ErrorCode list in
 * docs/05-api/openapi.yaml. HTTP statuses and meanings: docs/05-api/README.md section 2.
 *
 * The app decides what to do from the code, never from the title or detail text.
 */
public enum ErrorCode {

	VALIDATION_ERROR(400, "Some fields are invalid"),
	MALFORMED_REQUEST(400, "The request could not be read"),
	UNAUTHENTICATED(401, "Login required"),
	INVALID_CREDENTIALS(401, "Email or password is incorrect"),
	TOKEN_EXPIRED(401, "Access token expired"),
	TOKEN_INVALID(401, "Access token is not valid"),
	SESSION_REVOKED(401, "Session has ended"),
	ACCOUNT_DISABLED(403, "Account is disabled"),
	FORBIDDEN(403, "Not allowed for this account type"),
	NOT_FOUND(404, "Not found"),
	RATE_LIMITED(429, "Too many requests"),
	EMAIL_ALREADY_REGISTERED(409, "Email is already registered"),
	RESET_TOKEN_INVALID(400, "Reset link is invalid or expired"),
	ACTIVE_JOBS_EXIST(409, "An active request or job is in progress"),
	VEHICLE_IN_ACTIVE_REQUEST(409, "Vehicle is used by an active request"),
	PROVIDER_PROFILE_EXISTS(409, "Business profile already exists"),
	PROFILE_INCOMPLETE(422, "Profile is incomplete"),
	CAPACITY_BELOW_ACTIVE_JOBS(409, "Capacity is below the number of active jobs"),
	FILE_TOO_LARGE(400, "File is too large"),
	UNSUPPORTED_FILE_TYPE(400, "File type is not supported"),
	ACTIVE_REQUEST_EXISTS(409, "You already have an active request"),
	PROVIDER_NOT_ELIGIBLE(422, "Provider is not eligible for this request"),
	PROVIDER_NOT_ACCEPTING(422, "Provider is not accepting requests now"),
	/** 409 when the provider tries to accept; 422 when a customer picks a full provider. */
	PROVIDER_AT_CAPACITY(409, "Provider is at full capacity", 422),
	OFFER_NO_LONGER_AVAILABLE(409, "This request is no longer available"),
	ILLEGAL_TRANSITION(409, "Status change is not allowed"),
	STALE_VERSION(409, "Changed by someone else first"),
	CANCEL_NOT_ALLOWED(409, "Cancellation is not allowed"),
	ALREADY_REVIEWED(409, "Request was already reviewed"),
	REVIEW_NOT_ALLOWED(422, "Review is not allowed"),
	INTERNAL_ERROR(500, "Something went wrong");

	/** Base of the "type" link of every problem, as in the API specification. */
	public static final String TYPE_BASE = "https://autorescue.app/problems/";

	private final HttpStatus defaultStatus;

	private final String title;

	private final Set<HttpStatus> otherAllowedStatuses;

	ErrorCode(int defaultStatus, String title, int... otherAllowedStatuses) {
		this.defaultStatus = HttpStatus.valueOf(defaultStatus);
		this.title = title;
		Set<HttpStatus> others = new HashSet<>();
		for (int status : otherAllowedStatuses) {
			others.add(HttpStatus.valueOf(status));
		}
		this.otherAllowedStatuses = Set.copyOf(others);
	}

	public HttpStatus defaultStatus() {
		return this.defaultStatus;
	}

	public String title() {
		return this.title;
	}

	/** Whether this code may be sent with the given status (the default, or a documented alternative). */
	public boolean allows(HttpStatus status) {
		return this.defaultStatus.equals(status) || this.otherAllowedStatuses.contains(status);
	}

	/** The "type" link, e.g. https://autorescue.app/problems/offer-no-longer-available */
	public URI type() {
		return URI.create(TYPE_BASE + name().toLowerCase(Locale.ROOT).replace('_', '-'));
	}

}
