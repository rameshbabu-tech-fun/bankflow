package io.github.rameshbabu.bankflow.notification.message;

/** Account numbers as they may appear in messages and logs: only the last 4 digits. */
public final class MaskedAccount {

    private MaskedAccount() {}

    public static String of(String accountNumber) {
        return "****" + accountNumber.substring(Math.max(0, accountNumber.length() - 4));
    }
}
