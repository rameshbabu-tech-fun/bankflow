package io.github.rameshbabu.bankflow.transfer;

import io.github.rameshbabu.bankflow.transfer.account.AccountNotFoundException;
import io.github.rameshbabu.bankflow.transfer.account.AccountsUnavailableException;
import io.github.rameshbabu.bankflow.transfer.ledger.LedgerUnavailableException;
import io.github.rameshbabu.bankflow.transfer.transfer.IdempotencyKeyReusedException;
import io.github.rameshbabu.bankflow.transfer.transfer.Transfer;
import io.github.rameshbabu.bankflow.transfer.transfer.TransferInProgressException;
import io.github.rameshbabu.bankflow.transfer.transfer.TransferNotFoundException;
import io.github.rameshbabu.bankflow.web.ProblemDetailsHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * The only place that decides which HTTP status a business exception of this service gets. The error format,
 * and the errors every service has, come from {@link ProblemDetailsHandler}.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ProblemDetailsHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler
    ProblemDetail transferNotFound(TransferNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "transfer-not-found", "Transfer not found", ex.getMessage());
    }

    /** The paying account does not exist or belongs to someone else. The answer does not tell which. */
    @ExceptionHandler
    ProblemDetail accountNotFound(AccountNotFoundException ex) {
        return problem(HttpStatus.NOT_FOUND, "account-not-found", "Account not found", ex.getMessage());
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

    @ExceptionHandler
    ResponseEntity<ProblemDetail> transferInProgress(TransferInProgressException ex) {
        return retryLater(
                problem(HttpStatus.CONFLICT, "transfer-in-progress", "Transfer in progress", ex.getMessage()));
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> accountsUnavailable(AccountsUnavailableException ex) {
        log.warn("No answer from the account-service, nothing was saved", ex);
        return retryLater(problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                "accounts-unavailable",
                "Accounts unavailable",
                "The paying account could not be checked and nothing was saved. Send the same request again."));
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> ledgerUnavailable(LedgerUnavailableException ex) {
        log.warn("No answer from the ledger, the transfer stays pending", ex);
        return retryLater(problem(
                HttpStatus.SERVICE_UNAVAILABLE,
                "ledger-unavailable",
                "Ledger unavailable",
                "The transfer is saved but not finished. Send the same request with the same key again."));
    }

    /** The automatic retries ran out. */
    @ExceptionHandler
    ProblemDetail concurrentUpdate(ConcurrencyFailureException ex) {
        return problem(
                HttpStatus.CONFLICT,
                "concurrent-update",
                "Concurrent update",
                "Another request changed this data at the same time. Send the same request with the same key again.");
    }

    private static ResponseEntity<ProblemDetail> retryLater(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus())
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(Transfer.ATTEMPT_WINDOW.toSeconds()))
                .body(problem);
    }
}
