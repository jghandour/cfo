package com.jagsits.financial.personal.shareholder;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AdvanceId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Two ledgers. The tax ledger is the debt s. 15(2) sees: for a shareholder or a person connected with one (s. 15(2)(b),
 * (2.1), including a trust deemed an individual under s. 104(2)), a series' repayments and the borrowings that
 * replaced them are left out of what's repaid within the window, included and deducted (s. 15(2.6), 20(1)(j)). Each
 * repayment goes to the advance it names, where the facts show one, then to the oldest advance lent by its day first
 * (CRA Folio S3-F1-C1 para. 1.81, the oldest first "unless the facts clearly indicate otherwise"), and what's owed on the
 * call date is repaid that day, within the window of each advance whose window is still open (s. 15(2.6)). What's owed
 * of a subject advance when its window closes ({@link ShareholderDebtRequest.Advance#windowCloses}), before the start,
 * within the run or after it (the repayments after the end counted to it), is included in income for the year it was
 * lent (ITA s. 15(2)), and repaying it is deducted (s. 20(1)(j)). The actual ledger is the debt s. 80.4(2)(d) sees
 * ({@link ActualDebts}): what's owed on advances received while a shareholder or connected (Folio S3-F1-C2 para. 2.32)
 * and not included carries interest at the prescribed rate while it's owed, a benefit to the borrower (s. 80.4(2), (8),
 * (3)(b)), less the interest paid for the year by 30 days after its end, taxed as a shareholder's (s. 15(9)).
 */
@RequiredArgsConstructor
class DefaultShareholderDebtCalculator implements ShareholderDebtCalculator {

    private final Undated<PrescribedRates> rates;
    private final String engineVersion;

    @Override
    public TablesUsed tablesUsed(Year year) {
        return rates.used();
    }

    @Override
    public ShareholderDebtResponse calculate(ShareholderDebtRequest asked) {
        var request = asked.withoutSeries();
        LocalDate start = request.getStartDate();
        LocalDate ends = request.findCallDate().orElse(request.getEndDate());
        var named = RepaymentWindows.namedOwed(
                asked.getAdvances(),
                asked.getRepayments().stream()
                        .filter(r -> !r.getDate().isBefore(start))
                        .toList());
        var repaid = request.getRepayments().stream()
                .filter(r -> !r.getDate().isBefore(start))
                .toList();
        var owedAtClose = RepaymentWindows.owedAtClose(
                request.getAdvances(),
                repaid,
                named,
                start,
                request.findLenderTaxYearEnd().orElse(null));
        var order = IntStream.range(0, request.getAdvances().size())
                .boxed()
                .sorted(comparing(i -> request.getAdvances().get(i), RepaymentWindows.ORDER_LENT))
                .toList();
        var advances = order.stream()
                .map(i -> {
                    var a = request.getAdvances().get(i);
                    LocalDate closes =
                            a.windowCloses(request.findLenderTaxYearEnd().orElse(null));
                    boolean repaidByCall = request.findCallDate().isPresent() && !closes.isBefore(ends);
                    return ShareholderDebtResponse.Advance.builder()
                            .id(a.findId().orElse(null))
                            .year(a.getYear())
                            .amount(a.getAmount())
                            .windowCloses(closes)
                            .included(asked.isSubject(a) && !repaidByCall ? owedAtClose.get(i) : Money.ZERO)
                            .build();
                })
                .toList();
        var owed = new ArrayDeque<Part>();
        var actual = new ActualDebts();
        var steps = new ArrayList<Step>();
        for (int k = 0; k < order.size(); k++) {
            var lent = request.getAdvances().get(order.get(k));
            var part = Part.builder()
                    .id(advances.get(k).id())
                    .amount(advances.get(k).amount())
                    .included(advances.get(k).included())
                    .build();
            var debt = Debt.of(lent, part.included(), asked.isSubject(lent));
            var lentOn = lent.findDate().filter(start::isBefore);
            if (lentOn.isPresent()) {
                steps.add(
                        Lent.builder().date(lentOn.get()).part(part).debt(debt).build());
            } else {
                owed.add(part);
                actual.lend(debt);
            }
        }
        seriesBorrowings(asked, start, ends).forEach(steps::add);
        asked.getRepayments().stream()
                .filter(r -> !r.getDate().isBefore(start) && !r.getDate().isAfter(ends))
                .sorted(comparing(ShareholderDebtRequest.Repayment::getDate))
                .forEach(r -> steps.add(Repaid.builder().repayment(r).build()));
        request.findCallDate()
                .ifPresent(called -> steps.add(Called.builder().date(called).build()));
        // On a day, what's lent before what's repaid, the call last: the day's closing balance bears its interest.
        steps.sort(comparing(Step::date).thenComparingInt(Step::order));
        var pending = new ArrayDeque<>(steps);
        var repayments = new ArrayList<ShareholderDebtResponse.Repayment>();
        var benefits = new ArrayList<ShareholderDebtResponse.Benefit>();
        for (Year year = Year.from(start); !year.isAfter(Year.from(ends)); year = year.plusYears(1)) {
            LocalDate from = year.equals(Year.from(start)) ? start : year.atDay(1);
            LocalDate to = Years.lastDay(year).isAfter(ends) ? ends : Years.lastDay(year);
            WorkingMoney rateDays = WorkingMoney.ZERO;
            while (!pending.isEmpty() && Year.from(pending.peekFirst().date()).equals(year)) {
                var step = pending.removeFirst();
                if (step.date().isAfter(from)) {
                    rateDays = rateDays.plus(rateDays(actual, from, step.date().minusDays(1)));
                }
                from = step.date();
                switch (step) {
                    case Lent lent -> {
                        lent.findPart().ifPresent(owed::addLast);
                        actual.lend(lent.debt());
                    }
                    case Repaid r -> {
                        actual.extinguish(r.repayment());
                        if (!r.repayment().isPartOfASeries()) {
                            repay(owed, r.date(), r.repayment().getAmount(), r.advanceId(), named.get(r.repayment()))
                                    .ifPresent(repayments::add);
                        }
                    }
                    case Called c -> {
                        repay(owed, c.date(), null, null, null).ifPresent(repayments::add);
                        actual.repayAll();
                    }
                }
            }
            if (!from.isAfter(to)) {
                rateDays = rateDays.plus(rateDays(actual, from, to));
            }
            // The year's interest exact, the year's days dividing its periods' sum once; the benefit as the
            // shareholder's return writes it, at the cent (line 13000).
            Money benefit = rateDays.dividedBy(year.length())
                    .minus(interestPaid(request, year).toWorking())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            if (benefit.isPositive()) {
                benefits.add(ShareholderDebtResponse.Benefit.builder()
                        .year(year)
                        .date(to)
                        .amount(benefit)
                        .build());
            }
        }
        return ShareholderDebtResponse.builder()
                .engine(Engine.of(engineVersion, rates.used()))
                .advances(advances)
                .repayments(repayments)
                .benefits(benefits)
                .build();
    }

    /**
     * What a repayment pays on the tax ledger, the advance it names first to no more than is actually owed of it
     * ({@code namedOwed}: what a series' repayment repaid of it was repaid, unexcepted, and isn't repaid again), then
     * the oldest first, the named one among them; its part repaying advances that were income deductible; none when
     * nothing's owed. The call ({@code amount} none) repays everything.
     */
    private static Optional<ShareholderDebtResponse.Repayment> repay(
            Deque<Part> owed,
            LocalDate date,
            @Nullable Money amount,
            @Nullable AdvanceId advanceId,
            @Nullable Money namedOwed) {
        Money left = amount != null ? amount : total(owed);
        Money deductible = Money.ZERO;
        Money paid = Money.ZERO;
        var parts = new ArrayList<>(owed);
        int named = IntStream.range(0, parts.size())
                .filter(i -> advanceId != null && advanceId.equals(parts.get(i).id()))
                .findFirst()
                .orElse(-1);
        if (named >= 0) {
            var part = parts.get(named);
            Money repaid = part.amount().min(left).min(namedOwed != null ? namedOwed : Money.ZERO);
            deductible = deductible.plus(repaid.minus(part.notIncluded()).max(Money.ZERO));
            paid = paid.plus(repaid);
            left = left.minus(repaid);
            if (part.amount().minus(repaid).isPositive()) {
                parts.set(
                        named,
                        part.toBuilder().amount(part.amount().minus(repaid)).build());
            } else {
                parts.remove(named);
            }
            owed.clear();
            owed.addAll(parts);
        }
        while (left.isPositive() && !owed.isEmpty()) {
            var part = owed.removeFirst();
            Money repaid = part.amount().min(left);
            deductible = deductible.plus(repaid.minus(part.notIncluded()).max(Money.ZERO));
            paid = paid.plus(repaid);
            left = left.minus(repaid);
            if (part.amount().minus(repaid).isPositive()) {
                owed.addFirst(
                        part.toBuilder().amount(part.amount().minus(repaid)).build());
            }
        }
        return paid.isPositive()
                ? Optional.of(ShareholderDebtResponse.Repayment.builder()
                        .date(date)
                        .amount(paid)
                        .deductible(deductible)
                        .called(amount == null)
                        .build())
                : Optional.empty();
    }

    /** s. 80.4(2)(e)(i): "the amount of interest for the year paid ... not later than 30 days after the end of the year". */
    private static Money interestPaid(ShareholderDebtRequest request, Year year) {
        return request.getInterestPaid().stream()
                .filter(p -> p.countsFor(year))
                .map(ShareholderDebtRequest.InterestPaid::getAmount)
                .collect(Money.summing());
    }

    /**
     * A series' borrowings from the start, by the call or the end: debts actually incurred on their days, though CRA
     * has them add nothing for tax (Folio S3-F1-C1 Example 7). s. 15(2) included the loan the series' repayment repaid, not them, so s.
     * 80.4(3)(b) doesn't reach them.
     */
    private static Stream<Step> seriesBorrowings(ShareholderDebtRequest request, LocalDate start, LocalDate ends) {
        return request.getAdvances().stream()
                .filter(ShareholderDebtRequest.Advance::isPartOfASeries)
                .flatMap(a -> a
                        .findDate()
                        .filter(d -> !d.isBefore(start) && !d.isAfter(ends))
                        .map(d -> (Step) Lent.builder()
                                .date(d)
                                .debt(Debt.of(a, Money.ZERO, request.isSubject(a)))
                                .build())
                        .stream());
    }

    private static Money total(Deque<Part> owed) {
        return owed.stream().map(Part::amount).collect(Money.summing());
    }

    /**
     * s. 80.4(2)(d): interest on each debt "for the period in the year during which it was outstanding", before the
     * year's days divide it.
     */
    private WorkingMoney rateDays(ActualDebts actual, LocalDate from, LocalDate to) {
        Money principal = actual.notIncluded();
        return principal.isPositive() ? rates.file().rateDays(principal, from, to) : WorkingMoney.ZERO;
    }

    /**
     * The debts actually owed, oldest first (Folio S3-F1-C1 para. 1.81): s. 80.4(2)(d) counts each "for the period in
     * the year during which it was outstanding", and a loan ends on "its actual cancellation or extinguishment" (Folio
     * S3-F1-C2 para. 2.37). Every repayment extinguishes debt, a series' too: s. 15(2.6) and 20(1)(j) deny it the
     * exception and the deduction but deem nothing about the debt. What a repayment pays beyond all that's owed repays
     * nothing, with nothing netted against a later borrowing.
     */
    private static final class ActualDebts {
        private final List<Debt> debts = new ArrayList<>();

        void lend(Debt debt) {
            debts.add(debt);
            debts.sort(Debt.OLDEST_FIRST);
        }

        /** To the debt the repayment names, then the oldest. */
        void extinguish(ShareholderDebtRequest.Repayment repayment) {
            Money left = repayment.getAmount();
            for (int i : order(repayment.findAdvanceId().orElse(null))) {
                if (!left.isPositive()) {
                    return;
                }
                var debt = debts.get(i);
                Money paid = debt.owed().min(left);
                debts.set(i, debt.less(paid, repayment.isPartOfASeries()));
                left = left.minus(paid);
            }
        }

        void repayAll() {
            debts.clear();
        }

        /** What's owed that isn't included in income: s. 80.4(3)(b) leaves the rest no benefit. */
        Money notIncluded() {
            return debts.stream().map(Debt::notIncluded).collect(Money.summing());
        }

        /** The debts' indexes, the one {@code advanceId} names first, then the rest oldest first. */
        private List<Integer> order(@Nullable AdvanceId advanceId) {
            var first = IntStream.range(0, debts.size())
                    .filter(i ->
                            advanceId != null && advanceId.equals(debts.get(i).id()))
                    .boxed();
            var rest = IntStream.range(0, debts.size())
                    .filter(i ->
                            advanceId == null || !advanceId.equals(debts.get(i).id()))
                    .boxed();
            return Stream.concat(first, rest).toList();
        }
    }

    /**
     * A debt actually owed: an advance's, or a series' borrowing's.
     *
     * @param lentOn      {@link LocalDate#MIN} where it's owed at the start undated
     * @param lent        what was lent, for the order of debts equally old
     * @param included    what of it is included in income (s. 15(2)), bearing no benefit (s. 80.4(3)(b))
     * @param notIncluded what of a subject debt isn't included, bearing the s. 80.4(2) benefit
     * @param unrelated   what of a debt received while neither a shareholder nor connected bears no s. 80.4(2) benefit
     */
    @Builder(toBuilder = true)
    private record Debt(
            @Nullable AdvanceId id,
            Year year,
            LocalDate lentOn,
            Money lent,
            Money included,
            Money notIncluded,
            Money unrelated) {

        /** By year lent, then by day, then the smallest first, as the tax ledger takes its advances. */
        static final Comparator<Debt> OLDEST_FIRST =
                comparing(Debt::year).thenComparing(Debt::lentOn).thenComparing(Debt::lent);

        private Debt {
            requireNonNull(year);
            requireNonNull(lentOn);
            requireNonNull(lent);
            requireNonNull(included);
            requireNonNull(notIncluded);
            requireNonNull(unrelated);
        }

        static Debt of(ShareholderDebtRequest.Advance advance, Money included, boolean subject) {
            return Debt.builder()
                    .id(advance.findId().orElse(null))
                    .year(advance.getYear())
                    .lentOn(advance.findDate().orElse(LocalDate.MIN))
                    .lent(advance.getAmount())
                    .included(subject ? included : Money.ZERO)
                    .notIncluded(subject ? advance.getAmount().minus(included) : Money.ZERO)
                    .unrelated(subject ? Money.ZERO : advance.getAmount())
                    .build();
        }

        Money owed() {
            return included.plus(notIncluded).plus(unrelated);
        }

        /**
         * {@code paid} of it repaid. A reading, the law naming no order of a debt's parts but s. 15(2) and (2.6)
         * making one: a repayment not of a series repays what isn't included first (s. 15(2) includes what's still
         * owed at the window's close, so what such a repayment repays by then is the rest), a series' repayment the
         * included part first (s. 15(2.6) doesn't except it, so what it repays stays in what s. 15(2) includes).
         */
        Debt less(Money paid, boolean partOfASeries) {
            if (unrelated.isPositive()) {
                Money hit = paid.min(unrelated);
                return toBuilder().unrelated(unrelated.minus(hit)).build();
            }
            Money first = paid.min(partOfASeries ? included : notIncluded);
            Money second = paid.minus(first);
            return partOfASeries
                    ? toBuilder()
                            .included(included.minus(first))
                            .notIncluded(notIncluded.minus(second))
                            .build()
                    : toBuilder()
                            .notIncluded(notIncluded.minus(first))
                            .included(included.minus(second))
                            .build();
        }
    }

    /**
     * @param included what of it is included in income (s. 15(2)): what's owed at its window's close, so what's
     *                 repaid of it before then is of the rest
     */
    @Builder(toBuilder = true)
    private record Part(@Nullable AdvanceId id, Money amount, Money included) {

        private Part {
            requireNonNull(amount);
            requireNonNull(included);
        }

        Money notIncluded() {
            return amount.minus(included).max(Money.ZERO);
        }
    }

    /** What changes the debt on its day: an advance or a series' borrowing lent, a repayment, or the call. */
    private sealed interface Step permits Lent, Repaid, Called {

        LocalDate date();

        /** On a day, what's lent first, the call last. */
        int order();
    }

    /**
     * @param part the tax ledger's, none for a series' borrowing (adding nothing for tax, Folio S3-F1-C1 Example 7)
     * @param debt the actual ledger's
     */
    @Builder(toBuilder = true)
    private record Lent(LocalDate date, @Nullable Part part, Debt debt) implements Step {

        private Lent {
            requireNonNull(date);
            requireNonNull(debt);
        }

        Optional<Part> findPart() {
            return Optional.ofNullable(part);
        }

        @Override
        public int order() {
            return 0;
        }
    }

    @Builder(toBuilder = true)
    private record Repaid(ShareholderDebtRequest.Repayment repayment) implements Step {

        private Repaid {
            requireNonNull(repayment);
        }

        @Override
        public LocalDate date() {
            return repayment.getDate();
        }

        @Nullable
        AdvanceId advanceId() {
            return repayment.findAdvanceId().orElse(null);
        }

        @Override
        public int order() {
            return 1;
        }
    }

    @Builder(toBuilder = true)
    private record Called(LocalDate date) implements Step {

        private Called {
            requireNonNull(date);
        }

        @Override
        public int order() {
            return 2;
        }
    }
}
