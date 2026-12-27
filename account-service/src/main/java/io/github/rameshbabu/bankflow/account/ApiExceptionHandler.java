package io.github.rameshbabu.bankflow.account;

import io.github.rameshbabu.bankflow.account.account.AccountNotFoundException;
import io.github.rameshbabu.bankflow.account.account.AccountStateException;
import io.github.rameshbabu.bankflow.account.account.InsufficientFundsException;
import io.github.rameshbabu.bankflow.account.customer.CustomerNotFoundException;
import io.github.rameshbabu.bankflow.account.ledger.IdempotencyKeyReusedException;
import io.github.rameshbabu.bankflow.common.CurrencyMismatchException;
import io.github.rameshbabu.bankflow.web.ProblemDetailsHandler;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * The only place that decides which HTTP status a business exception of this service gets. The error format,
 * and the errors every service has, come from {@link ProblemDetailsHandler}.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ProblemDetailsHandler {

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
}
