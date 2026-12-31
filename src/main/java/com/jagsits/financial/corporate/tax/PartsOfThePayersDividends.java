package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * A holder's part of a payer's original dividend is no more than that dividend (s. 185.1(2)(d), s. 184(3)(d)(ii): its
 * shares of the class are at most those outstanding): from a payer in the request, an eligible dividend received on a
 * day no more than the eligible dividends the payer's claims give that day, and a capital dividend no more than the
 * capital dividends its capital dividend account days give as payable that day; a day the payer gives none, unchecked.
 * Reported on the amount.
 */
@Documented
@Constraint(validatedBy = PartsOfThePayersDividends.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PartsOfThePayersDividends {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PartsOfThePayersDividends, CorporateTaxRequest> {

        static final String MESSAGE = "must not be more than the payer's dividends that day";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getCorporations() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            check(request, context.getDefaultConstraintMessageTemplate(), violations);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        static void check(CorporateTaxRequest request, String message, Violations violations) {
            var corporations = request.getCorporations();
            if (corporations == null) {
                return;
            }
            var eligible = new HashMap<CorporationId, Map<LocalDate, Money>>();
            var capital = new HashMap<CorporationId, Map<LocalDate, Money>>();
            for (var c : corporations) {
                if (c == null || c.getId() == null) {
                    continue;
                }
                eligible.put(
                        c.getId(),
                        byDay(
                                c.getExcessiveDesignationClaims(),
                                ExcessiveDesignationClaim::getDate,
                                ExcessiveDesignationClaim::getEligibleDividend));
                capital.put(
                        c.getId(),
                        byDay(c.getCapitalDividendAccountDays(), CdaDay::getDate, CdaDay::getCapitalDividendsPaid));
            }
            var checker = new Checker(violations, message);
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                if (c == null || c.getDividendsReceived() == null) {
                    continue;
                }
                for (int j = 0; j < c.getDividendsReceived().size(); j++) {
                    var received = c.getDividendsReceived().get(j);
                    // One given with the payer's figures is of another of its taxation years than the request's, whose
                    // dividends by day the payer's row doesn't give.
                    if (received == null
                            || received.getFromCorporationId() == null
                            || received.findPayer().isPresent()) {
                        continue;
                    }
                    var payer = received.getFromCorporationId();
                    checker.within(
                            received.getEligibleDividends(), eligible.getOrDefault(payer, Map.of()), i, j, ELIGIBLE);
                    checker.within(
                            received.getCapitalDividends(), capital.getOrDefault(payer, Map.of()), i, j, CAPITAL);
                }
            }
        }

        @SuppressWarnings("ConstantValue")
        private static <T> Map<LocalDate, Money> byDay(
                List<T> items, Function<T, LocalDate> date, Function<T, Money> amount) {
            var byDay = new HashMap<LocalDate, Money>();
            if (items == null) {
                return byDay;
            }
            for (var item : items) {
                if (item == null || date.apply(item) == null || amount.apply(item) == null) {
                    continue;
                }
                byDay.merge(date.apply(item), amount.apply(item), Money::plus);
            }
            byDay.values().removeIf(m -> !m.isGreaterThan(Money.ZERO));
            return byDay;
        }

        private static final DividendPart<EligibleDividendReceived> ELIGIBLE =
                DividendPart.<EligibleDividendReceived>builder()
                        .list("eligibleDividends")
                        .date(EligibleDividendReceived::getDate)
                        .amount(EligibleDividendReceived::getAmount)
                        .build();

        private static final DividendPart<CapitalDividendReceived> CAPITAL =
                DividendPart.<CapitalDividendReceived>builder()
                        .list("capitalDividends")
                        .date(CapitalDividendReceived::getDate)
                        .amount(CapitalDividendReceived::getAmount)
                        .build();

        @Builder(toBuilder = true)
        private record DividendPart<T>(String list, Function<T, LocalDate> date, Function<T, Money> amount) {
            DividendPart {
                requireNonNull(list);
                requireNonNull(date);
                requireNonNull(amount);
            }
        }

        @RequiredArgsConstructor
        private static final class Checker {

            private final Violations violations;
            private final String message;

            @SuppressWarnings("ConstantValue")
            private <T> void within(List<T> parts, Map<LocalDate, Money> payers, int i, int j, DividendPart<T> kind) {
                if (parts == null) {
                    return;
                }
                for (int k = 0; k < parts.size(); k++) {
                    var part = parts.get(k);
                    if (part == null
                            || kind.date().apply(part) == null
                            || kind.amount().apply(part) == null) {
                        continue;
                    }
                    var paid = payers.get(kind.date().apply(part));
                    if (paid != null && kind.amount().apply(part).isGreaterThan(paid)) {
                        violations.at(message, "corporations", i, "dividendsReceived", j, kind.list(), k, "amount");
                    }
                }
            }
        }
    }
}
