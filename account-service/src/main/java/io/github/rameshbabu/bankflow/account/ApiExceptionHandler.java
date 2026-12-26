package io.github.rameshbabu.bankflow.account;

import io.github.rameshbabu.bankflow.account.account.AccountNotFoundException;
import io.github.rameshbabu.bankflow.account.account.AccountStateException;
import io.github.rameshbabu.bankflow.account.account.InsufficientFundsException;
import io.github.rameshbabu.bankflow.account.customer.CustomerNotFoundException;
import io.github.rameshbabu.bankflow.account.ledger.IdempotencyKeyReusedException;
import io.github.rameshbabu.bankflow.common.CurrencyMismatchException;
import java.net.URI;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.databind.exc.MismatchedInputException;

/**
 * Turns every exception into an RFC 9457 "Problem Details" response, so all errors have one shape.
 *
 * <p>This is the only place that decides which HTTP status a business exception gets. The
 * {@code type} is a stable name a client can test for, for example to tell the kinds of 409
 * apart; {@code detail} is for people and may change. Spring's own exceptions (wrong method,
 * missing parameter and so on) are handled by the superclass.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** One invalid input: which field or parameter, and what is wrong with it. */
    record FieldProblem(String field, String message) {}

    @ExceptionHandler
    ProblemDetail accountNotFound(AccountNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "account-not-found", "Account not found", ex.getMessage());
    }

    @ExceptionHandler
    ProblemDetail customerNotFound(CustomerNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "customer-not-found", "Customer not found", ex.getMessage());
    }

    @ExceptionHandler
    ProblemDetail actionNotAllowed(AccountStateException ex) {
        return problem(HttpStatus.CONFLICT, "account-state", "Action not allowed", ex.getMessage());
    }

    @ExceptionHandler
    ProblemDetail insufficientFunds(InsufficientFundsException ex) {
        return problem(HttpStatus.CONFLICT, "insufficient-funds", "Insufficient funds", ex.getMessage());
    }

    @ExceptionHandler
    ProblemDetail currencyMismatch(CurrencyMismatchException ex) {
        return problem(HttpStatus.CONFLICT, "currency-mismatch", "Currency mismatch", ex.getMessage());
    }

    /** 422, not 409: sending the same request again can never succeed; the caller must choose a new key. */
    @ExceptionHandler
    ProblemDetail idempotencyKeyReused(IdempotencyKeyReusedException ex) {
        return problem(
                HttpStatus.UNPROCESSABLE_CONTENT,
                "idempotency-key-reused",
                "Idempotency key reused",
                ex.getMessage());
    }

    /** Two requests changed the same row; {@code @Version} let the first one win. Nothing was saved. */
    @ExceptionHandler
    ProblemDetail concurrentUpdate(OptimisticLockingFailureException ex) {
        return problem(
                HttpStatus.CONFLICT,
                "concurrent-update",
                "Concurrent update",
                "Another request changed this data at the same time. Load it again and retry.");
    }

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

    /** A request body, or a group of query parameters, that breaks the validation rules. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldProblem> errors = ex.getFieldErrors().stream()
                .map(ApiExceptionHandler::fieldProblem)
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

    private static ProblemDetail problem(HttpStatus status, String type, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create("urn:bankflow:problem:" + type));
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
