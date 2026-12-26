package io.github.rameshbabu.bankflow.account.ledger;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API of the ledger, meant for the transfer-service rather than for customers.
 *
 * <p>Every request needs an {@code Idempotency-Key}, a UUID the caller chooses once per transfer. After a
 * timeout the caller sends the same request with the same key again: the money moves only once.
 */
@RestController
class LedgerController {

    private final LedgerService service;

    LedgerController(LedgerService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/ledger/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    LedgerTransferResponse transfer(
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody LedgerTransferRequest request) {
        return service.transfer(idempotencyKey, request);
    }
}
