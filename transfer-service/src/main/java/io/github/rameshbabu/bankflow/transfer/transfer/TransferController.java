package io.github.rameshbabu.bankflow.transfer.transfer;

import io.github.rameshbabu.bankflow.web.Caller;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API for transfers.
 *
 * <p>A POST always creates a transfer that can be looked up later, also when it is refused, so both outcomes
 * are {@code 201}: read {@code status} to know whether the money moved.
 */
@RestController
@RequestMapping("/api/v1/transfers")
class TransferController {

    private final TransferService service;

    TransferController(TransferService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<TransferResponse> transfer(
            @AuthenticationPrincipal Jwt token,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        TransferResponse transfer = service.transfer(Caller.from(token), idempotencyKey, request);
        return ResponseEntity.created(URI.create("/api/v1/transfers/" + transfer.id())).body(transfer);
    }

    @GetMapping("/{id}")
    TransferResponse get(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        return service.get(Caller.from(token), id);
    }
}
