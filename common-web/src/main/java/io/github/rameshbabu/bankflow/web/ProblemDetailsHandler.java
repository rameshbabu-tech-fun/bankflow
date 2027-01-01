package io.github.rameshbabu.bankflow.web;

import java.net.URI;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.databind.exc.MismatchedInputException;

/**
 * Turns exceptions into RFC 9457 "Problem Details" responses, so all errors of all services have one shape.
 *
 * <p>Handles what every REST API needs: invalid input, sign-in problems and unexpected failures. Each service extends it with
 * a {@code @RestControllerAdvice} that adds its own business exceptions. The {@code type} is a stable name a
 * client can test for; {@code detail} is for people and may change. Spring's own exceptions (wrong method,
 * missing parameter and so on) are handled by the superclass.
 */
public abstract class ProblemDetailsHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ProblemDetailsHandler.class);

    /** The start of every bankflow problem {@code type}. */
    public static final String TYPE_PREFIX = "urn:bankflow:problem:";

    /** One invalid input: which field or parameter, and what is wrong with it. */
    record FieldProblem(String field, String message) {}

    /** Anything unplanned. The client gets no internal details; they go to the log instead. */
    @ExceptionHandler
    ResponseEntity<Object> unexpected(Exception ex, WebRequest request) {
        ProblemDetail problem = problem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "internal-error",
                "Internal error",
                "Something went wrong on our side. Please try again later.");
        return handleExceptionInternal(
                ex, problem, new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request);
    }

    /** No access token, or one that is expired, forged or not meant for bankflow. */
    @ExceptionHandler
    ResponseEntity<Object> notSignedIn(AuthenticationException ex, WebRequest request) {
        ProblemDetail problem = problem(
                HttpStatus.UNAUTHORIZED,
                "not-signed-in",
                "Not signed in",
                "Send a valid access token in the Authorization header.");
        return handleExceptionInternal(ex, problem, new HttpHeaders(), HttpStatus.UNAUTHORIZED, request);
    }

    /** Signed in, but without the role that this request needs. */
    @ExceptionHandler
    ResponseEntity<Object> notAllowed(AccessDeniedException ex, WebRequest request) {
        ProblemDetail problem = problem(
                HttpStatus.FORBIDDEN, "not-allowed", "Not allowed", "Your role does not allow this request.");
        return handleExceptionInternal(ex, problem, new HttpHeaders(), HttpStatus.FORBIDDEN, request);
    }

    /** The access token could not be checked, because Keycloak does not answer. */
    @ExceptionHandler
    ResponseEntity<Object> signInUnavailable(AuthenticationServiceException ex, WebRequest request) {
        ProblemDetail problem = problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                "sign-in-unavailable",
                "Sign-in unavailable",
                "Your access token cannot be checked right now. Please try again later.");
        return handleExceptionInternal(ex, problem, new HttpHeaders(), HttpStatus.SERVICE_UNAVAILABLE, request);
    }

    /** A request body, or a group of query parameters, that breaks the validation rules. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldProblem> errors = ex.getFieldErrors().stream()
                .map(ProblemDetailsHandler::fieldProblem)
                .toList();
        return handleExceptionInternal(ex, invalidRequest(errors), headers, status, request);
    }

    /** A path variable or query parameter that breaks the validation rules. */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError()) { // an invalid return value is our bug, not the client's
            return unexpected(ex, request);
        }
        List<FieldProblem> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> error instanceof FieldError fieldError
                                ? fieldProblem(fieldError)
                                : new FieldProblem(
                                        result.getMethodParameter().getParameterName(), error.getDefaultMessage())))
                .toList();
        return handleExceptionInternal(ex, invalidRequest(errors), headers, status, request);
    }

    /** A body that is not JSON, or has a value of the wrong type. Names the field when it is known. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail problem;
        if (ex.getCause() instanceof MismatchedInputException mismatch && !mismatch.getPath().isEmpty()) {
            problem = invalidRequest(List.of(new FieldProblem(fieldName(mismatch), expected(mismatch))));
        } else {
            problem = problem(
                    HttpStatus.BAD_REQUEST,
                    "invalid-request",
                    "Invalid request",
                    "The request body is missing or is not valid JSON.");
        }
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    /** Every {@code ResponseEntity} error passes through here, so no server error goes unlogged. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError()) {
            log.error("Request failed: {}", request.getDescription(false), ex);
        }
        return super.handleExceptionInternal(ex, body, headers, status, request);
    }

    private static ProblemDetail invalidRequest(List<FieldProblem> errors) {
        ProblemDetail problem = problem(
                HttpStatus.BAD_REQUEST, "invalid-request", "Invalid request", "Some values are missing or not valid.");
        problem.setProperty(
                "errors",
                errors.stream().sorted(Comparator.comparing(FieldProblem::field)).toList());
        return problem;
    }

    protected static ProblemDetail problem(HttpStatus status, String type, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(TYPE_PREFIX + type));
        problem.setTitle(title);
        return problem;
    }

    /** For text that cannot be converted, Spring's own message names Java classes, so it is replaced. */
    private static FieldProblem fieldProblem(FieldError error) {
        return new FieldProblem(
                error.getField(), error.isBindingFailure() ? "is not a valid value" : error.getDefaultMessage());
    }

    private static String fieldName(MismatchedInputException ex) {
        return ex.getPath().stream()
                .map(step -> step.getPropertyName() != null ? step.getPropertyName() : "[" + step.getIndex() + "]")
                .collect(Collectors.joining("."));
    }

    private static String expected(MismatchedInputException ex) {
        Class<?> target = ex.getTargetType();
        if (target != null && target.isEnum()) {
            return "must be one of " + Arrays.stream(target.getEnumConstants())
                    .map(Object::toString)
                    .collect(Collectors.joining(", "));
        }
        return "is not a valid value";
    }
}
