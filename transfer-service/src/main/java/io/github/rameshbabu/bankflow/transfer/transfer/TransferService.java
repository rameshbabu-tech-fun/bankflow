package io.github.rameshbabu.bankflow.transfer.transfer;

import io.github.rameshbabu.bankflow.transfer.ledger.LedgerClient;
import io.github.rameshbabu.bankflow.transfer.ledger.LedgerUnavailableException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Carries out transfers in three steps: save the request, let the ledger move the money, save the outcome.
 *
 * <p>No database transaction is open during the call to the ledger. If anything fails after the first step,
 * the transfer stays PENDING, and the same request sent again picks it up. The ledger gets the transfer's id
 * as its idempotency key, so however often it is asked, the money moves once.
 */
@Service
public class TransferService {

    private final TransferIntake intake;
    private final TransferRepository transfers;
    private final LedgerClient ledger;

    TransferService(TransferIntake intake, TransferRepository transfers, LedgerClient ledger) {
        this.intake = intake;
        this.transfers = transfers;
        this.ledger = ledger;
    }

    /**
     * Makes the transfer, or returns the result if this key already has one. A refusal is a result too: the
     * transfer comes back REJECTED, with the reason.
     *
     * @throws LedgerUnavailableException if the outcome is not known; the transfer stays PENDING
     */
    public TransferResponse transfer(UUID idempotencyKey, TransferRequest request) {
        Transfer transfer = intake.accept(idempotencyKey, request);
        if (transfer.getStatus() != TransferStatus.PENDING) {
            return TransferResponse.from(transfer);
        }

        Optional<RejectionReason> refusal = ledger.move(transfer);
        refusal.ifPresentOrElse(transfer::reject, transfer::post);
        // The version check makes this fail if, against all timeouts, another attempt has started since.
        return TransferResponse.from(transfers.saveAndFlush(transfer));
    }

    public TransferResponse get(UUID id) {
        return transfers.findById(id).map(TransferResponse::from).orElseThrow(() -> new TransferNotFoundException(id));
    }
}
