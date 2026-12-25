package io.github.rameshbabu.bankflow.account.account;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Currency;

/**
 * The currency must be one people can hold money in. ISO 4217 also lists codes that are not
 * spendable money, such as XAU (gold) and XXX (none). Null is allowed; add {@code @NotNull} to forbid it.
 */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = SpendableCurrency.Validator.class)
public @interface SpendableCurrency {

    String message() default "must be a real currency";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SpendableCurrency, Currency> {

        @Override
        public boolean isValid(Currency currency, ConstraintValidatorContext context) {
            return currency == null || currency.getDefaultFractionDigits() >= 0;
        }
    }
}
