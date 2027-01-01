package io.github.rameshbabu.bankflow.account.statement;

import io.github.rameshbabu.bankflow.web.Caller;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** REST API for account statements. */
@RestController
class StatementController {

    private final StatementService service;

    StatementController(StatementService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/accounts/{accountNumber}/statement")
    StatementResponse find(
            @AuthenticationPrincipal Jwt token,
            @PathVariable @Pattern(regexp = "\\d{12}", message = "account number must be 12 digits")
                    String accountNumber,
            @Valid @ModelAttribute StatementQuery query) {
        return service.find(Caller.from(token), accountNumber, query);
    }
}
