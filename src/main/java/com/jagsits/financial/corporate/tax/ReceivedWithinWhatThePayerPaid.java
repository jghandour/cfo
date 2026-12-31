package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Builder;

/**
 * The taxable dividends a corporation received from a connected payer given by its figures are no more than those the
 * payer paid in its taxation year (s. 186(1)(b): the recipient's share is of the taxable dividends the payer paid):
 * Schedule 3's row for that payer and year, its G over its I, both in dollars. Reported on each dividend of the row. A
 * payer in the request, whose figures are its return's, is read after the calculation.
 */
@Documented
@Constraint(validatedBy = ReceivedWithinWhatThePayerPaid.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ReceivedWithinWhatThePayerPaid {

    String message() default
            "must be at least the dividends received from the payer in its taxation year: s. 186(1)(b) reaches the"
                    + " share of what it paid";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ReceivedWithinWhatThePayerPaid, CorporateTaxYear> {

        /** Schedule 3's row: a payer's dividends of one of its taxation years, which its figures are. */
        @Builder
        private record Row(CorporationId payerId, PayerYear payer) {}

        @Override
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "186(1)(b)",
                name = "Part IV tax on dividends from connected corporations")
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxYear c, ConstraintValidatorContext context) {
            if (c == null || c.getId() == null || c.getDividendsReceived() == null || !wellFormed(c)) {
                return true;
            }
            var received = new LinkedHashMap<Row, Money>();
            var indexes = new LinkedHashMap<Row, List<Integer>>();
            var dividends = c.getDividendsReceived();
            for (int i = 0; i < dividends.size(); i++) {
                var dividend = dividends.get(i);
                if (dividend == null
                        || dividend.getFromCorporationId() == null
                        || dividend.getDividends() == null
                        || dividend.findPayer().isEmpty()
                        || dividend.findPayer().get().getTaxableDividendsPaid() == null
                        || dividend.findPayerShareholdings()
                                .filter(Validator::wellFormed)
                                .isEmpty()
                        || (c.connectionReadsValues(dividend) && !valuesGiven(dividend))
                        || !c.connectedWith(dividend)) {
                    continue;
                }
                var row = Row.builder()
                        .payerId(dividend.getFromCorporationId())
                        .payer(dividend.findPayer().get())
                        .build();
                received.merge(row, dividend.getDividends().taxable(), Money::plus);
                indexes.computeIfAbsent(row, k -> new ArrayList<>()).add(i);
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            received.forEach((row, taxable) -> {
                if (taxable.roundedToDollar()
                        .isGreaterThan(row.payer().getTaxableDividendsPaid().roundedToDollar())) {
                    getRequired(indexes, row)
                            .forEach(i -> violations.at(
                                    context.getDefaultConstraintMessageTemplate(),
                                    "dividendsReceived",
                                    i,
                                    "payer",
                                    "taxableDividendsPaid"));
                }
            });
            return violations.none();
        }

        /** Each class of the payer's shareholdings gives its value ({@link ConnectionValuesGiven}). */
        static boolean valuesGiven(TaxableDividendReceived dividend) {
            return dividend.findPayerShareholdings().stream()
                    .flatMap(held -> held.getShareClasses().stream())
                    .allMatch(k -> k.findFairMarketValuePerShare().isPresent());
        }

        /** The holder's persons not at arm's length all given, which the connection reads. */
        static boolean wellFormed(CorporateTaxYear c) {
            return c.getNotAtArmsLengthPersons() != null
                    && c.getNotAtArmsLengthPersons().stream().allMatch(Objects::nonNull);
        }

        /**
         * Every class and holding the connection's votes read given, each holding of one of the classes (the values,
         * read only where (b) decides, apart: {@link #valuesGiven}).
         */
        static boolean wellFormed(Shareholdings held) {
            if (held.getShareClasses() == null
                    || held.getShareholders() == null
                    || held.getShareClasses().stream()
                            .anyMatch(k -> k == null || k.getId() == null || k.getIssuedShares() == null)) {
                return false;
            }
            Set<ShareClassId> classes =
                    held.getShareClasses().stream().map(ShareClass::getId).collect(Collectors.toSet());
            return held.getShareholders().stream()
                    .allMatch(h -> h != null
                            && h.getHolderId() != null
                            && h.getShares() != null
                            && classes.contains(h.getShareClassId()));
        }
    }
}
