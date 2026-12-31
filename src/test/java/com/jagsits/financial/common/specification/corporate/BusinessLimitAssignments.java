package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * An assignment of the business limit between Canadian-controlled private corporations, worked from the law
 * independently of the engine: ITA s. 125(3.1), (3.2), s. 125(7) "specified corporate income" (a), as stored in
 * src/test/resources/law (ita-2026-11-29), and the T2's page 5 (lines 490 to 515) and Schedule 7's Part 7 (lines 600 to
 * 625), as stored in src/test/resources/forms (T2 10/2026, Schedule 7 2026), read 2026-12-11. What the assignment does
 * to the limit (s. 125(3.1), (5), (5.1)) is {@link SmallBusinessDeduction}'s and Ontario's s. 31(5.6) {@link
 * OntarioCorporateTaxModel}'s.
 *
 * <p>The case carries the rows (CorporateTaxCase.Association), the request {@code businessLimitAssignments} and {@code
 * incomeFromPrivateCorporations}. Facts the rows can't express, so the model assumes them: that both corporations are
 * CCPCs throughout their years, and that each files the prescribed form ((3.2)(d)).
 */
public final class BusinessLimitAssignments {

    private BusinessLimitAssignments() {}

    /**
     * The assigner's row of T2 page 5, to the corporation its key names.
     *
     * @param incomePaid                       line 500: what it paid the recipient that is the recipient's income
     *                                         under s. 125(1)(a)(i)(B)
     * @param incomeProvidedDirectly           s. 125(3.2)(a) and (c)'s A: of it, from services or property provided
     *                                         directly to the assigner
     * @param deductibleAgainstSpecifiedIncome (c)'s B: the part of A it deducts in computing its own income referred
     *                                         to in s. 125(1)(a)(i)(A) or (B)
     * @param amount                           line 505
     * @param recipientYearStart               the recipient's year, for (b), where it is outside the request
     */
    @Builder(toBuilder = true)
    public record Assignment(
            BigDecimal incomePaid,
            BigDecimal incomeProvidedDirectly,
            BigDecimal deductibleAgainstSpecifiedIncome,
            BigDecimal amount,
            @Nullable LocalDate recipientYearStart,
            @Nullable LocalDate recipientYearEnd) {
        public Assignment {
            requireNonNull(incomePaid);
            requireNonNull(incomeProvidedDirectly);
            requireNonNull(deductibleAgainstSpecifiedIncome);
            requireNonNull(amount);
        }
    }

    /**
     * The recipient's row of Schedule 7's Part 7, from the corporation its key names: line 610, and where the payer is
     * outside the request and assigns to it, line 620 with the facts the assigner's row would give.
     */
    @Builder(toBuilder = true)
    public record Received(
            BigDecimal income,
            @Nullable BigDecimal businessLimitAssigned,
            @Nullable BigDecimal incomeProvidedDirectly,
            @Nullable BigDecimal deductibleAgainstSpecifiedIncome,
            @Nullable LocalDate payerYearEnd) {
        public Received {
            requireNonNull(income);
        }
    }

    /**
     * A corporation's year in the request with its rows, keyed by the other corporation's id.
     *
     * @param limit its business limit under s. 125(2) or (3) where the request gives it ($500,000 unassociated, the
     *              agreement's percentage of it, nil without one), of which (3.2) assigns; none where it isn't known
     */
    @Builder(toBuilder = true)
    public record Corporation(
            String id,
            LocalDate taxYearStart,
            LocalDate taxYearEnd,
            @Nullable BigDecimal limit,
            Map<String, Assignment> assignments,
            Map<String, Received> received) {
        public Corporation {
            requireNonNull(id);
            requireNonNull(taxYearStart);
            requireNonNull(taxYearEnd);
            assignments = Map.copyOf(assignments);
            received = Map.copyOf(received);
        }
    }

    /**
     * T2 page 5's totals, lines 510 ({@code incomePaid}) and 515, and Schedule 7 Part 7's, 615 ({@code income}) and
     * 625, each in dollars.
     */
    @Builder(toBuilder = true)
    public record Lines(
            BigDecimal incomePaid,
            BigDecimal businessLimitAssigned,
            BigDecimal income,
            BigDecimal businessLimitAssignedToIt) {}

    /** Its totals: line 620 from the assigner's line 505 where the assigner is in the request. */
    public static Lines lines(Corporation c, List<Corporation> request) {
        BigDecimal assignedToIt = BigDecimal.ZERO;
        for (var row : c.received().entrySet()) {
            var payer = find(request, row.getKey());
            BigDecimal assigned = payer == null
                    ? nil(row.getValue().businessLimitAssigned())
                    : payer.assignments().containsKey(c.id())
                            ? payer.assignments().get(c.id()).amount()
                            : BigDecimal.ZERO;
            assignedToIt = assignedToIt.add(Amounts.line(assigned));
        }
        return Lines.builder()
                .incomePaid(Amounts.sum(Amounts.lines(c.assignments().values().stream()
                        .map(Assignment::incomePaid)
                        .toList())))
                .businessLimitAssigned(Amounts.sum(Amounts.lines(c.assignments().values().stream()
                        .map(Assignment::amount)
                        .toList())))
                .income(Amounts.sum(Amounts.lines(
                        c.received().values().stream().map(Received::income).toList())))
                .businessLimitAssignedToIt(assignedToIt)
                .build();
    }

    /**
     * Every corporation's refusals, by its id and the field: s. 125(3.2)'s conditions, each side checking what it
     * holds, all gathered.
     */
    public static List<String> refusals(List<Corporation> request) {
        var refused = new ArrayList<String>();
        for (Corporation c : request) {
            for (var row : c.assignments().entrySet()) {
                assignerRow(c, row.getKey(), row.getValue(), request, refused);
            }
            for (var row : c.received().entrySet()) {
                recipientRow(c, row.getKey(), row.getValue(), request, refused);
            }
            BigDecimal limit = c.limit();
            BigDecimal assigned = Amounts.sum(Amounts.lines(
                    c.assignments().values().stream().map(Assignment::amount).toList()));
            // s. 125(3.2): "all or any portion of its business limit under subsection (2), (3) or (4)".
            if (limit != null && assigned.compareTo(limit) > 0) {
                refused.add(c.id() + ":businessLimitAssignments");
            }
        }
        return refused;
    }

    private static void assignerRow(
            Corporation c, String key, Assignment row, List<Corporation> request, List<String> refused) {
        String field = c.id() + ":businessLimitAssignments[" + key + "]";
        // "to another Canadian-controlled private corporation".
        if (key.equals(c.id())) {
            refused.add(field);
            return;
        }
        var recipient = find(request, key);
        if (recipient == null) {
            if (row.recipientYearStart() == null || row.recipientYearEnd() == null) {
                refused.add(field + ".taxYearEnd");
            } else if (!endsIn(c.taxYearEnd(), row.recipientYearStart(), row.recipientYearEnd())) {
                // (b): the year the row names doesn't hold the assigner's last day.
                refused.add(field + ".taxYearEnd");
            }
        } else {
            if (row.recipientYearStart() != null || row.recipientYearEnd() != null) {
                refused.add(field + ".taxYearEnd");
            }
            // "must equal line 610 of the corporation it's assigned to": the two rows are one payment.
            var received = recipient.received().get(c.id());
            if (received == null || received.income().compareTo(row.incomePaid()) != 0) {
                refused.add(field + ".incomePaid");
            }
            // (b): "the first corporation's taxation year ends in the second corporation's taxation year".
            if (!endsIn(c.taxYearEnd(), recipient.taxYearStart(), recipient.taxYearEnd())) {
                refused.add(field);
            }
        }
        conditions(
                field,
                row.incomePaid(),
                row.incomeProvidedDirectly(),
                row.deductibleAgainstSpecifiedIncome(),
                row.amount(),
                refused);
    }

    private static void recipientRow(
            Corporation c, String key, Received row, List<Corporation> request, List<String> refused) {
        String field = c.id() + ":incomeFromPrivateCorporations[" + key + "]";
        var payer = find(request, key);
        boolean given = row.businessLimitAssigned() != null
                || row.incomeProvidedDirectly() != null
                || row.deductibleAgainstSpecifiedIncome() != null
                || row.payerYearEnd() != null;
        if (payer != null) {
            // "must be left out: the assigner in the request gives them".
            if (given) {
                refused.add(field);
            }
            return;
        }
        BigDecimal assigned = row.businessLimitAssigned();
        if (assigned == null || assigned.signum() == 0) {
            return;
        }
        LocalDate payerYearEnd = row.payerYearEnd();
        if (payerYearEnd == null || !endsIn(payerYearEnd, c.taxYearStart(), c.taxYearEnd())) {
            refused.add(field + ".taxYearEnd");
        }
        conditions(
                field,
                row.income(),
                nil(row.incomeProvidedDirectly()),
                nil(row.deductibleAgainstSpecifiedIncome()),
                assigned,
                refused);
    }

    /**
     * s. 125(3.2)(a): income from services or property provided directly; (c): the amount no more than A − B. The
     * request's own bounds (A at most what was paid, B at most A) are its shape's. The amount is line 505 or 620, which
     * (d)'s prescribed form files in dollars: taken half up to the dollar (docs/api.md, Errors and warnings) before it's
     * held to them. The adapter's request is read through JSON, which takes it so; the warning it earns
     * (AMOUNT_TAKEN_AT_FORM_PRECISION) is recorded where the API reads a request, which the comparison doesn't.
     */
    private static void conditions(
            String field,
            BigDecimal incomePaid,
            BigDecimal providedDirectly,
            BigDecimal deductible,
            BigDecimal amount,
            List<String> refused) {
        BigDecimal taken = Amounts.line(amount);
        if (providedDirectly.compareTo(incomePaid) > 0) {
            refused.add(field + ".incomeProvidedDirectly");
        }
        if (deductible.compareTo(providedDirectly) > 0) {
            refused.add(field + ".deductibleAgainstSpecifiedIncome");
        }
        if (taken.signum() > 0 && providedDirectly.signum() == 0) {
            refused.add(field + ".incomeProvidedDirectly");
        } else if (taken.compareTo(providedDirectly.subtract(deductible)) > 0) {
            refused.add(field + ".amount");
        }
    }

    /** s. 125(3.2)(b): a year ending on {@code end} ends in the year from {@code start} to {@code last}. */
    private static boolean endsIn(LocalDate end, LocalDate start, LocalDate last) {
        return !end.isBefore(start) && !end.isAfter(last);
    }

    private static @Nullable Corporation find(List<Corporation> request, String id) {
        return request.stream().filter(c -> c.id().equals(id)).findFirst().orElse(null);
    }

    private static BigDecimal nil(@Nullable BigDecimal amount) {
        return amount == null ? BigDecimal.ZERO : amount;
    }
}
