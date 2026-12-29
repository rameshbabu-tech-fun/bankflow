package io.github.rameshbabu.bankflow.transfer.transfer;

import io.github.rameshbabu.bankflow.transfer.outbox.Outbox;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The last step of a transfer: write down how it ended and, if the money moved, the event that says so.
 *
 * <p>Both are saved in one transaction, so there is never a posted transfer without its event, or an event for
 * a transfer that was not posted. A class of its own because {@link TransferService} calls the ledger before
 * this transaction starts.
 */
@Component
class TransferCompletion {

    private final TransferRepository transfers;
    private final Outbox outbox;

    TransferCompletion(TransferRepository transfers, Outbox outbox) {
        this.transfers = transfers;
        this.outbox = outbox;
    }

    /** @param refusal why the ledger refused, or empty if the money moved */
    @Transactional
    public Transfer complete(Transfer transfer, Optional<RejectionReason> refusal) {
        refusal.ifPresentOrElse(transfer::reject, transfer::post);
        // The version check makes this fail if, against all timeouts, another attempt has started since.
        Transfer saved = transfers.saveAndFlush(transfer);
        if (saved.getStatus() == TransferStatus.POSTED) {
            outbox.add(TransferPosted.TYPE, saved.getId(), TransferPosted.from(saved));
        }
        return saved;
    }
}
