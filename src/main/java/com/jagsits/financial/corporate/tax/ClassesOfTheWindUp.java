package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A wind-up's shares are given by class or as one: with shareClasses, each once, its paidUpCapital is theirs (left
 * at 0) and its statedCapital their accounts (left out); its shareholders, each once, hold only those classes (none
 * without them), and their holdings with those of its otherShareholders, who hold only those classes too, are a
 * class's issued shares or fewer; a class with shares entered and none issued has no paid-up capital; one class with
 * shares issued has the right to the remaining property on dissolution.
 */
@Documented
@Constraint(validatedBy = ClassesOfTheWindUp.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ClassesOfTheWindUp {

    String message() default "must each be given once, holding only the shareClasses given";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ClassesOfTheWindUp, WindUpYear> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(WindUpYear windUp, ConstraintValidatorContext context) {
            if (windUp == null || windUp.getShareClasses() == null || windUp.getShareholders() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            if (!windUp.getShareClasses().isEmpty()
                    && windUp.getPaidUpCapital() != null
                    && !windUp.getPaidUpCapital().isZero()) {
                violation(context, "must be 0 with shareClasses: theirs is returned", "paidUpCapital");
                return false;
            }
            if (!windUp.getShareClasses().isEmpty()
                    && windUp.findStatedCapital().isPresent()) {
                violation(context, "must be left out with shareClasses: theirs are the accounts", "statedCapital");
                return false;
            }
            Set<ShareClassId> classes = new HashSet<>();
            if (!windUp.getShareClasses().stream()
                    .filter(Objects::nonNull)
                    .allMatch(c -> c.getId() == null || classes.add(c.getId()))) {
                violation(context, "must each be given once", "shareClasses");
                return false;
            }
            Set<Object> holders = new HashSet<>();
            boolean valid = windUp.getShareholders().stream()
                    .filter(Objects::nonNull)
                    .allMatch(h -> holders.add(Objects.requireNonNullElse(h.getCorporationId(), new Object()))
                            && (h.getHoldings() == null
                                    || h.getHoldings().stream()
                                            .filter(Objects::nonNull)
                                            .allMatch(holding -> classes.contains(holding.getShareClassId()))));
            if (!valid) {
                violation(context, context.getDefaultConstraintMessageTemplate(), "shareholders");
                return false;
            }
            var others = windUp.getOtherShareholders() == null
                    ? List.<WindUpYear.OtherShareholder>of()
                    : windUp.getOtherShareholders();
            if (!others.stream()
                    .filter(h -> h != null && h.getHoldings() != null)
                    .allMatch(h -> h.getHoldings().stream()
                            .filter(Objects::nonNull)
                            .allMatch(holding -> classes.contains(holding.getShareClassId())))) {
                violation(context, "must hold only the shareClasses given", "otherShareholders");
                return false;
            }
            var shareholders = windUp.getShareholders();
            var issued = new HashMap<ShareClassId, BigDecimal>();
            shareholders.stream()
                    .filter(Objects::nonNull)
                    .forEach(h -> holdings(h).forEach((k, n) -> issued.merge(k, n, BigDecimal::add)));
            others.stream()
                    .filter(h -> h != null && h.getHoldings() != null)
                    .flatMap(h -> h.getHoldings().stream())
                    .filter(holding ->
                            holding != null && holding.getShareClassId() != null && holding.getShares() != null)
                    .forEach(holding -> issued.merge(holding.getShareClassId(), holding.getShares(), BigDecimal::add));
            return issuedHeld(windUp.getShareClasses(), issued, context)
                    && remainingPropertyHeld(windUp, issued, context);
        }

        /**
         * The right to the remaining property on dissolution is attached to at least one class (a federal corporation's
         * as a provincial one's): one with shares issued, where any are, for what's left of the payout to be paid to
         * its holders.
         */
        @Statute(act = Act.CANADA_BUSINESS_CORPORATIONS_ACT, section = "24(3)", name = "Rights attached to shares")
        @Statute(act = Act.CANADA_BUSINESS_CORPORATIONS_ACT, section = "24(4)", name = "Rights to classes of shares")
        private static boolean remainingPropertyHeld(
                WindUpYear windUp, Map<ShareClassId, BigDecimal> held, ConstraintValidatorContext context) {
            if (windUp.getShareClasses().stream().anyMatch(Objects::isNull)) {
                return true;
            }
            var issued = windUp.getShareClasses().stream()
                    .filter(k -> k.findIssuedShares()
                                    .orElseGet(() -> held.getOrDefault(k.getId(), BigDecimal.ZERO))
                                    .signum()
                            > 0)
                    .toList();
            if (!issued.isEmpty() && issued.stream().noneMatch(k -> windUp.holdsRemainingProperty(issued, k))) {
                violation(context, WindUpYear.NO_REMAINING_PROPERTY, "shareClasses");
                return false;
            }
            return true;
        }

        /**
         * s. 84(2): each holder's part is by its shares of the issued shares of the class outstanding, so those
         * given are at least the shares held; a class with none has no paid-up capital (s. 89(1)) to return. Where no
         * shares are entered for any class and none are given issued, the wind-up's shares are taken as one.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        private static boolean issuedHeld(
                List<WindUpYear.ClassOfShares> shareClasses,
                Map<ShareClassId, BigDecimal> held,
                ConstraintValidatorContext context) {
            boolean entered = !held.isEmpty()
                    || shareClasses.stream()
                            .anyMatch(k -> k != null && k.findIssuedShares().isPresent());
            boolean valid = true;
            for (int k = 0; k < shareClasses.size(); k++) {
                var shareClass = shareClasses.get(k);
                if (shareClass == null || shareClass.getId() == null) {
                    continue;
                }
                BigDecimal holders = held.getOrDefault(shareClass.getId(), BigDecimal.ZERO);
                var given = shareClass.findIssuedShares();
                if (given.isPresent() && given.get().compareTo(holders) < 0) {
                    classViolation(
                            context,
                            "must be at least the shares its shareholders and other shareholders hold",
                            "issuedShares",
                            k);
                    valid = false;
                }
                // Checked whatever the issued shares' own refusal: every invalid field is reported (docs/api.md).
                if (entered
                        && given.map(n -> n.signum() == 0).orElse(!held.containsKey(shareClass.getId()))
                        && shareClass.getPaidUpCapital() != null
                        && shareClass.getPaidUpCapital().isPositive()) {
                    classViolation(context, "must be 0 with no shares of the class issued", "paidUpCapital", k);
                    valid = false;
                }
            }
            return valid;
        }

        private static void classViolation(
                ConstraintValidatorContext context, String message, String property, int index) {
            new Violations(context).at(message, "shareClasses", index, property);
        }

        /** The holder's shares by class, those given in full. */
        @SuppressWarnings("ConstantValue")
        private static Map<ShareClassId, BigDecimal> holdings(WindUpYear.Shareholder h) {
            var shares = new HashMap<ShareClassId, BigDecimal>();
            if (h.getHoldings() != null) {
                h.getHoldings().stream()
                        .filter(holding ->
                                holding != null && holding.getShareClassId() != null && holding.getShares() != null)
                        .forEach(holding ->
                                shares.merge(holding.getShareClassId(), holding.getShares(), BigDecimal::add));
            }
            return shares;
        }

        private static void violation(ConstraintValidatorContext context, String message, String property) {
            new Violations(context).at(message, property);
        }
    }
}
