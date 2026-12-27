package io.github.rameshbabu.bankflow.transfer.transfer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** An account that sends money. Its row is what new transfers from the account lock, to go one at a time. */
@Entity
@Table(name = "payer")
class Payer {

    @Id
    @Column(name = "account_number", length = 12)
    private String accountNumber;

    /** For JPA only. */
    protected Payer() {}

    Payer(String accountNumber) {
        this.accountNumber = accountNumber;
    }
}
