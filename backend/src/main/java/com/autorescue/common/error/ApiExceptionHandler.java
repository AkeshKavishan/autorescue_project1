package com.autorescue.common.error;

import java.net.URI;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Turns every error into the one approved answer format: RFC 9457 Problem Details plus
 * the AutoRescue "code" and a "traceId" (docs/05-api/README.md section 2,
 * docs/02-architecture.md section 5.5).
 *
 * Unexpected errors become 500 INTERNAL_ERROR: the details are logged on the server with
 * the traceId, and the answer contains no stack trace and no exception message.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	/** Business refusals thrown by application code. */
	@ExceptionHandler(ApiException.class)
	ResponseEntity<ProblemDetail> handleApiException(ApiException ex, HttpServletRequest request) {
		ProblemDetail problem = problem(ex.getCode(), ex.getStatus(), ex.getMessage(), request);
		ex.getProperties().forEach(problem::setProperty);
		HttpHeaders headers = new HttpHeaders();
		if (ex.getRetryAfter() != null) {
			headers.set(HttpHeaders.RETRY_AFTER, Long.toString(Math.max(1, ex.getRetryAfter().toSeconds())));
		}
		return ResponseEntity.status(ex.getStatus()).headers(headers).body(problem);
	}

	/** Invalid JSON body fields (@Valid). */
	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ProblemDetail> handleInvalidBody(MethodArgumentNotValidException ex, HttpServletRequest request) {
		List<ProblemFieldError> errors = new ArrayList<>();
		for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
			errors.add(new ProblemFieldError(fieldError.getField(), fieldError.getDefaultMessage()));
		}
		ex.getBindingResult()
			.getGlobalErrors()
			.forEach((error) -> errors.add(new ProblemFieldError(error.getObjectName(), error.getDefaultMessage())));
		return validationError(errors, request);
	}

	/**
	 * Constraints on controller method parameters failed (Spring "method validation").
	 * Spring 7.1 reports one result per parameter: a simple value (request parameter,
	 * path variable, header) or, for an object such as a @Valid request body, a
	 * ParameterErrors with the object's field errors.
	 */
	@ExceptionHandler(HandlerMethodValidationException.class)
	ResponseEntity<ProblemDetail> handleInvalidParameters(HandlerMethodValidationException ex,
			HttpServletRequest request) {
		List<ProblemFieldError> errors = new ArrayList<>();
		for (ParameterValidationResult result : ex.getParameterValidationResults()) {
			if (result instanceof ParameterErrors objectErrors) {
				for (FieldError fieldError : objectErrors.getFieldErrors()) {
					errors.add(new ProblemFieldError(fieldError.getField(), fieldError.getDefaultMessage()));
				}
				for (ObjectError globalError : objectErrors.getGlobalErrors()) {
					errors.add(new ProblemFieldError(objectErrors.getObjectName(), globalError.getDefaultMessage()));
				}
			}
			else {
				String field = parameterName(result.getMethodParameter());
				for (MessageSourceResolvable error : result.getResolvableErrors()) {
					errors.add(new ProblemFieldError(field, error.getDefaultMessage()));
				}
			}
		}
		for (MessageSourceResolvable error : ex.getCrossParameterValidationResults()) {
			errors.add(new ProblemFieldError("parameters", error.getDefaultMessage()));
		}
		return validationError(errors, request);
	}

	/** A required request parameter is missing. */
	@ExceptionHandler(MissingServletRequestParameterException.class)
	ResponseEntity<ProblemDetail> handleMissingParameter(MissingServletRequestParameterException ex,
			HttpServletRequest request) {
		return validationError(List.of(new ProblemFieldError(ex.getParameterName(), "is required")), request);
	}

	/** Broken JSON, or a value of the wrong type (e.g. text where a number is expected). */
	@ExceptionHandler({ HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class })
	ResponseEntity<ProblemDetail> handleMalformed(Exception ex, HttpServletRequest request) {
		return respond(ErrorCode.MALFORMED_REQUEST, "The request body or a parameter could not be read.", request);
	}

	/** Unknown path, or a method the path does not support: "anything else" is 404 (architecture 5.1). */
	@ExceptionHandler({ NoHandlerFoundException.class, NoResourceFoundException.class,
			HttpRequestMethodNotSupportedException.class })
	ResponseEntity<ProblemDetail> handleNotFound(Exception ex, HttpServletRequest request) {
		return respond(ErrorCode.NOT_FOUND, null, request);
	}

	/** Everything else. Other Spring client errors (4xx) are malformed requests; the rest is our fault. */
	@ExceptionHandler(Exception.class)
	ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
		if (ex instanceof ErrorResponse errorResponse && errorResponse.getStatusCode().is4xxClientError()) {
			return respond(ErrorCode.MALFORMED_REQUEST, "The request could not be processed.", request);
		}
		ProblemDetail problem = problem(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.defaultStatus(),
				"Unexpected error. Please quote the traceId when contacting support.", request);
		log.error("Unexpected error, traceId={}, {} {}", problem.getProperties().get("traceId"), request.getMethod(),
				request.getRequestURI(), ex);
		return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.defaultStatus()).body(problem);
	}

	/** The parameter's name as written in the controller (the build keeps names with -parameters). */
	private static String parameterName(MethodParameter parameter) {
		String name = parameter.getParameterName();
		return (name != null) ? name : "arg" + parameter.getParameterIndex();
	}

	private ResponseEntity<ProblemDetail> validationError(List<ProblemFieldError> errors, HttpServletRequest request) {
		ProblemDetail problem = problem(ErrorCode.VALIDATION_ERROR, ErrorCode.VALIDATION_ERROR.defaultStatus(),
				"One or more fields are invalid.", request);
		problem.setProperty("errors", errors);
		return ResponseEntity.status(ErrorCode.VALIDATION_ERROR.defaultStatus()).body(problem);
	}

	private ResponseEntity<ProblemDetail> respond(ErrorCode code, String detail, HttpServletRequest request) {
		return ResponseEntity.status(code.defaultStatus()).body(problem(code, code.defaultStatus(), detail, request));
	}

	private static ProblemDetail problem(ErrorCode code, HttpStatus status, String detail,
			HttpServletRequest request) {
		ProblemDetail problem = ProblemDetail.forStatus(status);
		problem.setType(code.type());
		problem.setTitle(code.title());
		problem.setDetail(detail);
		try {
			problem.setInstance(URI.create(request.getRequestURI()));
		}
		catch (IllegalArgumentException ex) {
			// a path that is not a valid URI: leave "instance" out rather than fail
		}
		problem.setProperty("code", code.name());
		problem.setProperty("traceId", newTraceId());
		return problem;
	}

	/** A short random id that links the answer to the server log entry. */
	private static String newTraceId() {
		byte[] bytes = new byte[5];
		ThreadLocalRandom.current().nextBytes(bytes);
		return HexFormat.of().formatHex(bytes);
	}

}
