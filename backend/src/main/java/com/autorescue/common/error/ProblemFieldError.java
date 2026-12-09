package com.autorescue.common.error;

/**
 * One entry of the "errors" list of a problem: an invalid field (VALIDATION_ERROR)
 * or a missing item (PROFILE_INCOMPLETE).
 */
public record ProblemFieldError(String field, String message) {
}
