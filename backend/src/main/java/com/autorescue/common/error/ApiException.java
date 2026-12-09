package com.autorescue.common.error;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;

/**
 * Thrown by application code to refuse a request with one of the documented error codes.
 * ApiExceptionHandler turns it into the RFC 9457 answer.
 *
 * Example: {@code throw new ApiException(ErrorCode.OFFER_NO_LONGER_AVAILABLE, "The offer timed out.");}
 */
public class ApiException extends RuntimeException {

	private final ErrorCode code;

	private final HttpStatus status;

	private final Map<String, Object> properties = new LinkedHashMap<>();

	private Duration retryAfter;

	public ApiException(ErrorCode code, String detail) {
		this(code, code.defaultStatus(), detail);
	}

	/** Only for codes with a documented second status, such as PROVIDER_AT_CAPACITY (409 or 422). */
	public ApiException(ErrorCode code, HttpStatus status, String detail) {
		super(detail);
		if (!code.allows(status)) {
			throw new IllegalArgumentException(code + " may not be sent with status " + status.value());
		}
		this.code = code;
		this.status = status;
	}

	/** Invalid fields (VALIDATION_ERROR) or missing items (PROFILE_INCOMPLETE). */
	public ApiException withErrors(List<ProblemFieldError> errors) {
		this.properties.put("errors", List.copyOf(errors));
		return this;
	}

	/** For ACTIVE_REQUEST_EXISTS. */
	public ApiException withActiveRequestId(UUID activeRequestId) {
		this.properties.put("activeRequestId", activeRequestId);
		return this;
	}

	/** For STALE_VERSION and ILLEGAL_TRANSITION: the status now stored. */
	public ApiException withCurrentStatus(String currentStatus) {
		this.properties.put("currentStatus", currentStatus);
		return this;
	}

	/** For STALE_VERSION: the version now stored. */
	public ApiException withCurrentVersion(long currentVersion) {
		this.properties.put("currentVersion", currentVersion);
		return this;
	}

	/** For RATE_LIMITED: sent as the Retry-After header, in whole seconds. */
	public ApiException withRetryAfter(Duration retryAfter) {
		this.retryAfter = retryAfter;
		return this;
	}

	public ErrorCode getCode() {
		return this.code;
	}

	public HttpStatus getStatus() {
		return this.status;
	}

	public Map<String, Object> getProperties() {
		return Collections.unmodifiableMap(this.properties);
	}

	public Duration getRetryAfter() {
		return this.retryAfter;
	}

}
