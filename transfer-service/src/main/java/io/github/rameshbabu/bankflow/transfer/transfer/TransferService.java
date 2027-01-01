package io.github.rameshbabu.bankflow.transfer.transfer;

import io.github.rameshbabu.bankflow.transfer.account.AccountClient;
import io.github.rameshbabu.bankflow.transfer.account.AccountNotFoundException;
import io.github.rameshbabu.bankflow.transfer.ledger.LedgerClient;
import io.github.rameshbabu.bankflow.transfer.ledger.LedgerUnavailableException;
import io.github.rameshbabu.bankflow.web.Caller;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Carries out transfers in three steps: save the request, let the ledger move the money, save the outcome.
 * Before that it checks that the paying account belongs to the caller. If not, nothing is saved.
 *
 * <p>No database transaction is open during the calls to the account-service. If anything fails after the first step,
 * the transfer stays PENDING, and the same request sent again picks it up. The ledger gets the transfer's id
 * as its idempotency key, so however often it is asked, the money moves once.
 */
@Service
public class TransferService {

    private final AccountClient accounts;
    private final TransferIntake intake;
    private final TransferRepository transfers;
    private final LedgerClient ledger;
    private final TransferCompletion completion;

    TransferService(
            AccountClient accounts,
            TransferIntake intake,
            TransferRepository transfers,
            LedgerClient ledger,
            TransferCompletion completion) {
        this.accounts = accounts;
        this.intake = intake;
        this.transfers = transfers;
        this.ledger = ledger;
        this.completion = completion;
    }

    /**
     * Makes the transfer, or returns the result if this key already has one. A refusal is a result too: the
     * transfer comes back REJECTED, with the reason.
     *
     * @throws AccountNotFoundException if the paying account is not the caller's, or does not exist
     * @throws LedgerUnavailableException if the outcome is not known; the transfer stays PENDING
     */
    public TransferResponse transfer(Caller caller, UUID idempotencyKey, TransferRequest request) {
        accounts.ownerOf(request.fromAccountNumber())
                .filter(caller::isCustomer) // in person: an admin can see every account, but not spend from it
                .orElseThrow(() -> new AccountNotFoundException(request.fromAccountNumber()));

        Transfer transfer = intake.accept(caller.customerId(), idempotencyKey, request);
        if (transfer.getStatus() != TransferStatus.PENDING) {
            return TransferResponse.from(transfer);
        }

        Optional<RejectionReason> refusal = ledger.move(transfer);
        return TransferResponse.from(completion.complete(transfer, refusal));
    }

    /** Customers find only the transfers they made themselves; someone else's is reported as not found. */
    public TransferResponse get(Caller caller, UUID id) {
        return transfers.findById(id)
                .filter(transfer -> caller.mayAccess(transfer.getCustomerId()))
                .map(TransferResponse::from)
                .orElseThrow(() -> new TransferNotFoundException(id));
    }
}
