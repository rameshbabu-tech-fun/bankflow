package io.github.rameshbabu.bankflow.gateway;

import io.github.rameshbabu.bankflow.web.ProblemDetailsHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.ResourceAccessException;

/** The errors of the gateway itself. Errors of a service are passed on as they are; they have the same format. */
@RestControllerAdvice
class ApiExceptionHandler extends ProblemDetailsHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler
    ResponseEntity<ProblemDetail> tooManyRequests(TooManyRequestsException ex) {
        ProblemDetail problem = problem(
                HttpStatus.TOO_MANY_REQUESTS,
                "too-many-requests",
                "Too many requests",
                "You sent too many requests. This one was not processed; send it again after a short wait.");
        return ResponseEntity.status(problem.getStatus())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.retryAfterSeconds()))
                .body(problem);
    }

    /** No connection, or no answer in time. In the second case nobody knows what the service has done. */
    @ExceptionHandler
    ResponseEntity<ProblemDetail> serviceUnavailable(ResourceAccessException ex) {
        log.warn("No answer from a service", ex);
        ProblemDetail problem = problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                "service-unavailable",
                "Service unavailable",
                "There was no answer, so it is not known whether the request was processed. "
                        + "A transfer can safely be sent again with the same Idempotency-Key.");
        return ResponseEntity.status(problem.getStatus())
                .header(HttpHeaders.RETRY_AFTER, "10")
                .body(problem);
    }
}
