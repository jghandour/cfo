package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each assignment of the business limit held to ITA s. 125(3.2)'s conditions, every corporation's and row's refusals
 * gathered, each side checking what it holds: the assigner's rows (T2 page 5) against the recipient where it is in the
 * request, or against the recipient's year the row gives; the recipient's rows (Schedule 7 Part 7) from a payer outside
 * the request against its own year; and the total assigned against the limit under s. 125(2) or (3) where the request
 * gives it (alone, or a member whose percentage it gives).
 */
@Documented
@Constraint(validatedBy = AssignmentsWithinTheirConditions.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface AssignmentsWithinTheirConditions {

    String message() default "must meet the conditions of ITA s. 125(3.2)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<AssignmentsWithinTheirConditions, CorporateTaxRequest> {

        static final String ANOTHER = "must be another corporation's id";
        static final String INCOME_MET = "must equal line 610 of the corporation it's assigned to";
        static final String DIRECTLY = "must not be nil where an amount is assigned: ITA s. 125(3.2)(a)";
        static final String WITHIN_INCOME = "must not exceed the income it is part of";
        static final String WITHIN_DIRECT = "must not exceed incomeProvidedDirectly";
        static final String YEARS_MEET = "must be a taxation year the assigner's ends in: ITA s. 125(3.2)(b)";
        static final String PAYERS_YEAR_ENDS_IN = "must be in this corporation's taxation year: ITA s. 125(3.2)(b)";
        static final String WITHIN_A_LESS_B =
                "must not exceed incomeProvidedDirectly less deductibleAgainstSpecifiedIncome: ITA s. 125(3.2)(c)";
        static final String WITHIN_LIMIT = "must not exceed its business limit under ITA s. 125(2) or (3)";
        static final String WITHIN_AGREEMENT = "must not exceed what the agreement can leave it, ITA s. 125(3)";
        static final String OUTSIDE_GIVES = "must be given for a corporation outside the request";
        static final String INSIDE_GIVES = "must be left out: the corporation in the request gives it";
        static final String ASSIGNER_GIVES = "must be left out: the assigner in the request gives them";
        static final String ONLY_WITH_ASSIGNMENT = "must be left out where no business limit is assigned";

        private static final String ASSIGNMENTS = "businessLimitAssignments";
        private static final String INCOMES = "incomeFromPrivateCorporations";
        /** Schedule 23 column 5: a percentage to two decimals, so a fraction to four. */
        private static final int FLOOR_SCALE = 4;

        private final CorporateTaxRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getCorporations() == null
                    || request.findYear().isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var check = new Check(request.getYear(), request.getCorporations(), new Violations(context));
            for (int i = 0; i < check.corporations.size(); i++) {
                var c = check.corporations.get(i);
                if (c == null || c.getId() == null) {
                    continue;
                }
                check.assigner(i, c);
                check.recipient(i, c);
                check.limit(i, c, rules.federalBusinessLimit(request.getYear()));
            }
            check.agreements(rules.federalBusinessLimit(request.getYear()));
            return check.violations.none();
        }

        private static final class Check {

            private final Year year;
            private final List<CorporateTaxYear> corporations;
            private final Violations violations;
            private final Map<CorporationId, CorporateTaxYear> byId = new HashMap<>();

            @SuppressWarnings("ConstantValue")
            Check(Year year, List<CorporateTaxYear> corporations, Violations violations) {
                this.year = year;
                this.corporations = corporations;
                this.violations = violations;
                for (var c : corporations) {
                    if (c != null && c.getId() != null) {
                        byId.putIfAbsent(c.getId(), c);
                    }
                }
            }

            /**
             * Its rows of T2 page 5: each to another corporation, on income from it, the years meeting, within A − B.
             */
            @SuppressWarnings("ConstantValue")
            void assigner(int i, CorporateTaxYear c) {
                var rows = c.getBusinessLimitAssignments();
                if (rows == null) {
                    return;
                }
                for (var entry : rows.entrySet()) {
                    var to = entry.getKey();
                    var row = entry.getValue();
                    if (to == null || row == null) {
                        continue;
                    }
                    if (to.equals(c.getId())) {
                        at(ANOTHER, i, ASSIGNMENTS, to, null);
                        continue;
                    }
                    var recipient = Optional.ofNullable(byId.get(to));
                    if (recipient.isPresent()) {
                        var received = recipient.get().getIncomeFromPrivateCorporations();
                        var income = received == null ? null : received.get(c.getId());
                        if (income == null || !income.getIncome().equals(row.getIncomePaid())) {
                            at(INCOME_MET, i, ASSIGNMENTS, to, "incomePaid");
                        }
                        row.findTaxYearStart().ifPresent(_ -> at(INSIDE_GIVES, i, ASSIGNMENTS, to, "taxYearStart"));
                        row.findTaxYearEnd().ifPresent(_ -> at(INSIDE_GIVES, i, ASSIGNMENTS, to, "taxYearEnd"));
                        if (!holds(recipient.get().taxYear(year), c.taxYearEndIn(year))) {
                            at(YEARS_MEET, i, ASSIGNMENTS, to, null);
                        }
                    } else {
                        var start = row.findTaxYearStart();
                        var end = row.findTaxYearEnd();
                        if (start.isEmpty()) {
                            at(OUTSIDE_GIVES, i, ASSIGNMENTS, to, "taxYearStart");
                        }
                        if (end.isEmpty()) {
                            at(OUTSIDE_GIVES, i, ASSIGNMENTS, to, "taxYearEnd");
                        }
                        if (start.isPresent()
                                && end.isPresent()
                                && !holds(start.get(), end.get(), c.taxYearEndIn(year))) {
                            at(YEARS_MEET, i, ASSIGNMENTS, to, "taxYearEnd");
                        }
                    }
                    conditions(
                            RowTarget.builder()
                                    .index(i)
                                    .map(ASSIGNMENTS)
                                    .key(to)
                                    .amountField("amount")
                                    .build(),
                            row.getIncomePaid(),
                            row.getIncomeProvidedDirectly(),
                            row.getDeductibleAgainstSpecifiedIncome(),
                            row.getAmount());
                }
            }

            /**
             * Its rows of Schedule 7 Part 7: each from another corporation; a payer in the request gives what it
             * assigns itself, one outside it here, with its year's last day, held to the same conditions.
             */
            @SuppressWarnings("ConstantValue")
            void recipient(int i, CorporateTaxYear c) {
                var rows = c.getIncomeFromPrivateCorporations();
                if (rows == null) {
                    return;
                }
                for (var entry : rows.entrySet()) {
                    var from = entry.getKey();
                    var row = entry.getValue();
                    if (from == null || row == null) {
                        continue;
                    }
                    if (from.equals(c.getId())) {
                        at(ANOTHER, i, INCOMES, from, null);
                        continue;
                    }
                    var assigned = row.findBusinessLimitAssigned();
                    if (byId.containsKey(from) || assigned.isEmpty()) {
                        String message = byId.containsKey(from) ? ASSIGNER_GIVES : ONLY_WITH_ASSIGNMENT;
                        assigned.ifPresent(_ -> at(message, i, INCOMES, from, "businessLimitAssigned"));
                        row.findIncomeProvidedDirectly()
                                .ifPresent(_ -> at(message, i, INCOMES, from, "incomeProvidedDirectly"));
                        row.findDeductibleAgainstSpecifiedIncome()
                                .ifPresent(_ -> at(message, i, INCOMES, from, "deductibleAgainstSpecifiedIncome"));
                        row.findTaxYearEnd().ifPresent(_ -> at(message, i, INCOMES, from, "taxYearEnd"));
                        continue;
                    }
                    var end = row.findTaxYearEnd();
                    if (end.isEmpty()) {
                        at(OUTSIDE_GIVES, i, INCOMES, from, "taxYearEnd");
                    } else if (!holds(c.taxYear(year), end.get())) {
                        at(PAYERS_YEAR_ENDS_IN, i, INCOMES, from, "taxYearEnd");
                    }
                    if (row.findIncomeProvidedDirectly().isEmpty()) {
                        at(OUTSIDE_GIVES, i, INCOMES, from, "incomeProvidedDirectly");
                        continue;
                    }
                    conditions(
                            RowTarget.builder()
                                    .index(i)
                                    .map(INCOMES)
                                    .key(from)
                                    .amountField("businessLimitAssigned")
                                    .build(),
                            row.getIncome(),
                            row.findIncomeProvidedDirectly().get(),
                            row.findDeductibleAgainstSpecifiedIncome().orElse(Money.ZERO),
                            assigned.get());
                }
            }

            @Builder(toBuilder = true)
            private record RowTarget(int index, String map, CorporationId key, String amountField) {
                RowTarget {
                    requireNonNull(map);
                    requireNonNull(key);
                    requireNonNull(amountField);
                }
            }

            /**
             * s. 125(3.2)(a) and (c): an amount assigned only on income provided directly, at most that income less
             * what the assigner deducts of it against its own specified income; each part within the one it's of.
             */
            @SuppressWarnings("ConstantValue")
            private void conditions(
                    RowTarget target,
                    @Nullable Money income,
                    @Nullable Money direct,
                    @Nullable Money deductible,
                    @Nullable Money amount) {
                if (income == null || direct == null || deductible == null || amount == null) {
                    return;
                }
                if (direct.isGreaterThan(income)) {
                    at(WITHIN_INCOME, target.index(), target.map(), target.key(), "incomeProvidedDirectly");
                }
                if (deductible.isGreaterThan(direct)) {
                    at(WITHIN_DIRECT, target.index(), target.map(), target.key(), "deductibleAgainstSpecifiedIncome");
                }
                if (amount.isPositive() && !direct.isPositive()) {
                    at(DIRECTLY, target.index(), target.map(), target.key(), "incomeProvidedDirectly");
                } else if (amount.isGreaterThan(direct.minus(deductible))) {
                    at(WITHIN_A_LESS_B, target.index(), target.map(), target.key(), target.amountField());
                }
            }

            /**
             * The total it assigns within its business limit under s. 125(2) or (3), where the request gives it: the
             * whole alone; in an associated group, its percentage's share of it, nil where the group's percentages pass
             * 100% (s. 125(3)(b)). A group whose agreement the policy chooses is checked by {@link #agreements}; one
             * that gives some members' percentages and not others' is refused on its own.
             */
            @SuppressWarnings("ConstantValue")
            void limit(int i, CorporateTaxYear c, Money whole) {
                Money total = assigned(c);
                if (!total.isPositive()) {
                    return;
                }
                var group = c.getAssociatedGroup();
                var limit = group == null
                        ? Optional.of(whole)
                        : c.findBusinessLimitShare()
                                .map(share -> overAllocated(group)
                                        ? Money.ZERO
                                        : whole.times(share).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP));
                if (limit.isPresent() && total.isGreaterThan(limit.get())) {
                    at(WITHIN_LIMIT, i, ASSIGNMENTS, null, null);
                }
            }

            /**
             * s. 125(3): in a group whose agreement the policy chooses (no member gives its percentage), what the
             * agreement can leave the members holds every assigning member's floor, the least percentage of the limit
             * its assignments need at Schedule 23 column 5's precision: 100% less the outside associates' given
             * percentage, nothing known where theirs isn't given or for a named group of one without them (each
             * member's limit nil).
             */
            @SuppressWarnings("ConstantValue")
            void agreements(Money whole) {
                var groups = new LinkedHashMap<String, List<Integer>>();
                for (int i = 0; i < corporations.size(); i++) {
                    var c = corporations.get(i);
                    if (c != null && c.getAssociatedGroup() != null) {
                        groups.computeIfAbsent(c.getAssociatedGroup(), _ -> new ArrayList<>())
                                .add(i);
                    }
                }
                groups.values().forEach(members -> {
                    var assigning = members.stream()
                            .filter(i -> assigned(corporations.get(i)).isPositive())
                            .toList();
                    if (assigning.isEmpty()
                            || members.stream()
                                    .anyMatch(i -> corporations
                                            .get(i)
                                            .findBusinessLimitShare()
                                            .isPresent())) {
                        return;
                    }
                    var outside = members.stream()
                            .map(i -> corporations.get(i).findOutsideAssociates())
                            .flatMap(Optional::stream)
                            .findFirst();
                    var others = outside.isPresent()
                            ? outside.get().findBusinessLimitShare()
                            : members.size() == 1 ? Optional.<Rate>empty() : Optional.of(Rate.ZERO);
                    Rate needed = others.orElse(Rate.ZERO);
                    for (int i : assigning) {
                        needed = needed.plus(assigned(corporations.get(i))
                                .toWorking()
                                .shareOf(whole, FLOOR_SCALE, RoundingMode.CEILING));
                    }
                    if (others.isEmpty() || needed.compareTo(Rate.ONE) > 0) {
                        assigning.forEach(i -> at(WITHIN_AGREEMENT, i, ASSIGNMENTS, null, null));
                    }
                });
            }

            /** Its line 515: every row's amount. */
            @SuppressWarnings("ConstantValue")
            private static Money assigned(CorporateTaxYear c) {
                var rows = c.getBusinessLimitAssignments();
                Money total = Money.ZERO;
                if (rows != null) {
                    for (var row : rows.values()) {
                        if (row != null && row.getAmount() != null) {
                            total = total.plus(row.getAmount());
                        }
                    }
                }
                return total;
            }

            /** The group's members' and outside associates' percentages add to more than 100% (s. 125(3)(b)). */
            @SuppressWarnings("ConstantValue")
            private boolean overAllocated(String group) {
                Rate total = Rate.ZERO;
                boolean outsideCounted = false;
                for (var c : corporations) {
                    if (c == null || !group.equals(c.getAssociatedGroup())) {
                        continue;
                    }
                    total = total.plus(c.findBusinessLimitShare().orElse(Rate.ZERO));
                    var outside = c.findOutsideAssociates().flatMap(OutsideAssociates::findBusinessLimitShare);
                    if (!outsideCounted && outside.isPresent()) {
                        total = total.plus(outside.get());
                        outsideCounted = true;
                    }
                }
                return total.compareTo(Rate.ONE) > 0;
            }

            private static boolean holds(TaxYear year, LocalDate day) {
                return holds(year.start(), year.end(), day);
            }

            private static boolean holds(LocalDate start, LocalDate end, LocalDate day) {
                return !day.isBefore(start) && !day.isAfter(end);
            }

            /** Reports on the corporation's field, a row of its map ({@code key}) or a field of that row. */
            private void at(
                    String message, int i, String field, @Nullable CorporationId key, @Nullable String rowField) {
                if (key == null) {
                    violations.at(message, "corporations", i, field);
                } else if (rowField == null) {
                    violations.at(message, "corporations", i, field, Violations.key(key));
                } else {
                    violations.at(message, "corporations", i, field, Violations.key(key), rowField);
                }
            }
        }
    }
}
