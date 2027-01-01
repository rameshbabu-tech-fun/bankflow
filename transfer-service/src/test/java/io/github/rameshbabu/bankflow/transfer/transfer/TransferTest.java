package io.github.rameshbabu.bankflow.transfer.transfer;

import static io.github.rameshbabu.bankflow.common.Money.usd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Plain unit tests of the transfer's business rules. No Spring, no database. */
class TransferTest {

    private static final UUID CUSTOMER = UUID.randomUUID();

    private static final UUID KEY = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final String FROM = "100000000001";
    private static final String TO = "100000000002";

    private static Transfer newTransfer() {
        return Transfer.request(CUSTOMER, KEY, FROM, TO, usd("25.50"), "Rent");
    }

    @Test
    void startsPendingWithWhatWasAskedFor() {
        Transfer transfer = newTransfer();

        assertThat(transfer.getId()).isNotNull();
        assertThat(transfer.getIdempotencyKey()).isEqualTo(KEY);
        assertThat(transfer.getFromAccountNumber()).isEqualTo(FROM);
        assertThat(transfer.getToAccountNumber()).isEqualTo(TO);
        assertThat(transfer.getAmount()).isEqualTo(usd("25.50"));
        assertThat(transfer.getDescription()).isEqualTo("Rent");
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.PENDING);
        assertThat(transfer.getCreatedAt()).isNotNull();
        assertThat(transfer.getCompletedAt()).isNull();
        assertThat(transfer.getRejectionReason()).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"12345", "1000000000011", "10000000000A", " 100000000001"})
    void rejectsAccountNumbersThatAreNotTwelveDigits(String number) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Transfer.request(CUSTOMER, KEY, number, TO, usd("1"), null))
                .withMessageStartingWith("from account number must be 12 digits");
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Transfer.request(CUSTOMER, KEY, FROM, number, usd("1"), null))
                .withMessageStartingWith("to account number must be 12 digits");
    }

    @Test
    void rejectsATransferToTheSameAccount() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Transfer.request(CUSTOMER, KEY, FROM, FROM, usd("1"), null))
                .withMessageContaining("to itself");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-0.01"})
    void rejectsAmountsThatAreNotPositive(String amount) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Transfer.request(CUSTOMER, KEY, FROM, TO, usd(amount), null))
                .withMessageContaining("amount must be positive");
    }

    @Test
    void rejectsAMissingAmount() {
        assertThatNullPointerException().isThrownBy(() -> Transfer.request(CUSTOMER, KEY, FROM, TO, null, null));
    }

    @Test
    void rejectsAMissingIdempotencyKey() {
        assertThatNullPointerException()
                .isThrownBy(() -> Transfer.request(CUSTOMER, null, FROM, TO, usd("1"), null))
                .withMessageContaining("idempotencyKey");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void treatsABlankDescriptionAsNone(String description) {
        assertThat(Transfer.request(CUSTOMER, KEY, FROM, TO, usd("1"), description).getDescription()).isNull();
    }

    @Test
    void limitsTheDescriptionAfterRemovingSurroundingSpaces() {
        String longest = "x".repeat(Transfer.MAX_DESCRIPTION_LENGTH);

        assertThat(Transfer.request(CUSTOMER, KEY, FROM, TO, usd("1"), "  " + longest + " ").getDescription())
                .isEqualTo(longest);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> Transfer.request(CUSTOMER, KEY, FROM, TO, usd("1"), longest + "x"))
                .withMessageContaining("at most 140 characters, got 141");
    }

    @Test
    void postingCompletesTheTransfer() {
        Transfer transfer = newTransfer();

        transfer.post();

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.POSTED);
        assertThat(transfer.getCompletedAt()).isAfterOrEqualTo(transfer.getCreatedAt());
        assertThat(transfer.getRejectionReason()).isNull();
    }

    @Test
    void rejectingCompletesTheTransferWithAReason() {
        Transfer transfer = newTransfer();

        transfer.reject(RejectionReason.INSUFFICIENT_FUNDS);

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.REJECTED);
        assertThat(transfer.getRejectionReason()).isEqualTo(RejectionReason.INSUFFICIENT_FUNDS);
        assertThat(transfer.getCompletedAt()).isAfterOrEqualTo(transfer.getCreatedAt());
    }

    @Test
    void rejectingNeedsAReasonAndOtherwiseChangesNothing() {
        Transfer transfer = newTransfer();

        assertThatNullPointerException().isThrownBy(() -> transfer.reject(null));

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.PENDING);
        assertThat(transfer.getCompletedAt()).isNull();
    }

    @Test
    void aPostedTransferIsFinal() {
        Transfer transfer = newTransfer();
        transfer.post();

        assertThatExceptionOfType(TransferStateException.class)
                .isThrownBy(transfer::post)
                .withMessageContaining("because it is POSTED");
        assertThatExceptionOfType(TransferStateException.class)
                .isThrownBy(() -> transfer.reject(RejectionReason.ACCOUNT_NOT_ACTIVE));
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.POSTED);
        assertThat(transfer.getRejectionReason()).isNull();
    }

    @Test
    void aRejectedTransferIsFinal() {
        Transfer transfer = newTransfer();
        transfer.reject(RejectionReason.ACCOUNT_NOT_FOUND);

        assertThatExceptionOfType(TransferStateException.class).isThrownBy(transfer::post);
        assertThatExceptionOfType(TransferStateException.class)
                .isThrownBy(() -> transfer.reject(RejectionReason.INSUFFICIENT_FUNDS));
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.REJECTED);
        assertThat(transfer.getRejectionReason()).isEqualTo(RejectionReason.ACCOUNT_NOT_FOUND);
    }

    @Test
    void onlyOneAttemptRunsAtATime() {
        Transfer transfer = newTransfer();
        Instant start = Instant.parse("2026-12-27T10:00:00Z");

        assertThat(transfer.startAttempt(start)).isTrue();
        assertThat(transfer.startAttempt(start.plus(Transfer.ATTEMPT_WINDOW).minusMillis(1))).isFalse();
        assertThat(transfer.startAttempt(start.plus(Transfer.ATTEMPT_WINDOW))).isTrue();
    }

    @Test
    void aFinishedTransferCannotBeAttempted() {
        Transfer transfer = newTransfer();
        transfer.post();

        assertThatExceptionOfType(TransferStateException.class)
                .isThrownBy(() -> transfer.startAttempt(Instant.now()));
    }

    @Test
    void matchesOnlyTheSameRequest() {
        Transfer transfer = newTransfer();

        assertThat(transfer.matches(FROM, TO, usd("25.5"), " Rent ")).isTrue();
        assertThat(transfer.matches(TO, FROM, usd("25.50"), "Rent")).isFalse();
        assertThat(transfer.matches(FROM, TO, usd("25.51"), "Rent")).isFalse();
        assertThat(transfer.matches(FROM, TO, usd("25.50"), null)).isFalse();
    }
}
