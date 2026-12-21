package io.github.rameshbabu.bankflow.account.account;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * REST API for accounts. It only translates between HTTP and {@link AccountService}.
 *
 * <p>Freeze, unfreeze and close are explicit actions instead of a general "update status", so a
 * client can only ask for changes that the business rules know about.
 */
@RestController
@RequestMapping("/api/v1/accounts")
class AccountController {

    private static final String ACCOUNT_NUMBER = "\\d{12}";
    private static final String ACCOUNT_NUMBER_MESSAGE = "account number must be 12 digits";

    private final AccountService service;

    AccountController(AccountService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<AccountResponse> open(
            @Valid @RequestBody OpenAccountRequest request, UriComponentsBuilder uri) {
        AccountResponse account = service.open(request);
        URI location = uri.path("/api/v1/accounts/{accountNumber}").build(account.accountNumber());
        return ResponseEntity.created(location).body(account);
    }

    @GetMapping("/{accountNumber}")
    AccountResponse get(
            @PathVariable @Pattern(regexp = ACCOUNT_NUMBER, message = ACCOUNT_NUMBER_MESSAGE) String accountNumber) {
        return service.get(accountNumber);
    }

    @GetMapping
    List<AccountResponse> listForCustomer(@RequestParam UUID customerId) {
        return service.listForCustomer(customerId);
    }

    @PostMapping("/{accountNumber}/freeze")
    AccountResponse freeze(
            @PathVariable @Pattern(regexp = ACCOUNT_NUMBER, message = ACCOUNT_NUMBER_MESSAGE) String accountNumber) {
        return service.freeze(accountNumber);
    }

    @PostMapping("/{accountNumber}/unfreeze")
    AccountResponse unfreeze(
            @PathVariable @Pattern(regexp = ACCOUNT_NUMBER, message = ACCOUNT_NUMBER_MESSAGE) String accountNumber) {
        return service.unfreeze(accountNumber);
    }

    @PostMapping("/{accountNumber}/close")
    AccountResponse close(
            @PathVariable @Pattern(regexp = ACCOUNT_NUMBER, message = ACCOUNT_NUMBER_MESSAGE) String accountNumber) {
        return service.close(accountNumber);
    }
}
