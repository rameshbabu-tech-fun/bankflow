package io.github.rameshbabu.bankflow.account.ledger;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API of the ledger, meant for the transfer-service rather than for customers.
 *
 * <p>Not idempotent yet: sending the same request twice moves the money twice.
 */
@RestController
class LedgerController {

    private final LedgerService service;

    LedgerController(LedgerService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/ledger/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    LedgerTransferResponse transfer(@Valid @RequestBody LedgerTransferRequest request) {
        return service.transfer(request);
    }
}
