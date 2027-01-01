package io.github.rameshbabu.bankflow.transfer.transfer;

import io.github.rameshbabu.bankflow.common.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The first step of a transfer: write down what was asked, within the daily limit, before any money moves.
 *
 * <p>A class of its own because its transaction must be committed before {@link TransferService} calls the ledger.
 */
@Component
class TransferIntake {

    private final TransferRepository transfers;
    private final PayerRepository payers;
    private final DailyLimits limits;

    TransferIntake(TransferRepository transfers, PayerRepository payers, DailyLimits limits) {
        this.transfers = transfers;
        this.payers = payers;
        this.limits = limits;
    }

    /**
     * Returns the saved transfer for this key, new or from an earlier copy of the request.
     *
     * <p>If it is PENDING, the caller has just been given the only right to ask the ledger, for
     * {@link Transfer#ATTEMPT_WINDOW}. Clashes are tried again in a new transaction: the first two transfers
     * of an account both creating its {@link Payer}, one key used twice at once, or two repeats of a pending
     * transfer.
     *
     * @throws TransferInProgressException if someone else has that right now
     */
    @Retryable(
            includes = {ConcurrencyFailureException.class, DataIntegrityViolationException.class},
            maxRetries = 4,
            delay = 20,
            multiplier = 2,
            jitter = 10)
    @Transactional
    public Transfer accept(UUID customerId, UUID idempotencyKey, TransferRequest request) {
        lockPayer(request.fromAccountNumber());

        // Look for the key only after getting the lock, so a copy that was just ahead is always seen.
        Transfer transfer = transfers.findByIdempotencyKey(idempotencyKey).orElse(null);
        if (transfer == null) {
            transfer = Transfer.request(
                    customerId,
                    idempotencyKey,
                    request.fromAccountNumber(),
                    request.toAccountNumber(),
                    request.money(),
                    request.description());
            if (!limits.allows(sentOnTheDayOf(transfer), transfer.getAmount())) {
                transfer.reject(RejectionReason.DAILY_LIMIT_EXCEEDED);
            }
        } else if (!transfer.matches(
                request.fromAccountNumber(), request.toAccountNumber(), request.money(), request.description())) {
            throw new IdempotencyKeyReusedException(idempotencyKey);
        }

        if (transfer.getStatus() == TransferStatus.PENDING && !transfer.startAttempt(Instant.now())) {
            throw new TransferInProgressException(transfer.getId());
        }
        return transfers.saveAndFlush(transfer);
    }

    private void lockPayer(String accountNumber) {
        if (payers.findByAccountNumber(accountNumber).isEmpty()) {
            payers.saveAndFlush(new Payer(accountNumber)); // the new row is locked until this transaction ends
        }
    }

    private Money sentOnTheDayOf(Transfer transfer) {
        LocalDate day = LocalDate.ofInstant(transfer.getCreatedAt(), ZoneOffset.UTC);
        BigDecimal sent = transfers.sumSent(
                transfer.getFromAccountNumber(),
                transfer.getAmount().currency(),
                day.atStartOfDay(ZoneOffset.UTC).toInstant(),
                day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
        return new Money(sent, transfer.getAmount().currency());
    }
}
