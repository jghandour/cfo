package com.jagsits.financial.personal.shareholder;

import static java.util.Comparator.comparing;

import com.jagsits.financial.common.Money;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/** When each advance must be repaid by not to be income (ITA s. 15(2), (2.6)). */
public final class RepaymentWindows {

    /**
     * By year lent, those owed at the start before those dated in the same year, then by date; of those lent the same
     * day (or owed at the start from the same year), the smallest first, a fixed order the request's can't change (the
     * owner's choice, 2026-11-13): CRA Folio S3-F1-C1 para. 1.81's oldest first gives them none, and nor does s.
     * 15(2.6), each having the same window (docs/model/shareholder-debts.md, Conventions).
     */
    public static final Comparator<ShareholderDebtRequest.Advance> ORDER_LENT = comparing(
                    ShareholderDebtRequest.Advance::getYear)
            .thenComparing(a -> a.findDate().orElse(LocalDate.MIN))
            .thenComparing(ShareholderDebtRequest.Advance::getAmount);

    private RepaymentWindows() {}

    /**
     * What's still owed of each advance (in the order given) when its window closes, the repayments dated by then each
     * going to the advance it names first, to no more than is actually owed of it ({@code named}), the rest to the
     * oldest first (CRA Folio S3-F1-C1 para. 1.81); of one whose window closed before the start, all of it. No
     * repayment is of more than was lent by its day ({@link RepaidNoMoreThanOwed}), nor names one lent after it
     * ({@link AdvancesNamed}).
     *
     * @param advances   s. 15(2)'s, a series' borrowings left out
     * @param repayments s. 15(2.6)'s, a series' repayments left out
     * @param named      what's actually owed of the advance each named repayment is for ({@link #namedOwed})
     */
    public static List<Money> owedAtClose(
            List<ShareholderDebtRequest.Advance> advances,
            List<ShareholderDebtRequest.Repayment> repayments,
            Map<ShareholderDebtRequest.Repayment, Money> named,
            LocalDate start,
            @Nullable MonthDay yearEnd) {
        int[] order = byYear(advances).toArray();
        var owed = new ArrayList<Money>(advances.size());
        var closes = new ArrayList<LocalDate>(advances.size());
        for (var advance : advances) {
            owed.add(advance.getAmount());
            closes.add(advance.windowCloses(yearEnd));
        }
        var atClose = new ArrayList<@Nullable Money>(Collections.nCopies(advances.size(), null));
        for (int i = 0; i < advances.size(); i++) {
            if (closes.get(i).isBefore(start)) {
                atClose.set(i, advances.get(i).getAmount());
            }
        }
        var byDate = repayments.stream()
                .sorted(comparing(ShareholderDebtRequest.Repayment::getDate))
                .toList();
        for (var repayment : byDate) {
            LocalDate day = repayment.getDate();
            for (int i : order) {
                if (atClose.get(i) == null && closes.get(i).isBefore(day)) {
                    atClose.set(i, owed.get(i));
                }
            }
            Money left = repayment.getAmount();
            var first = namedIndex(advances, repayment);
            if (first.isPresent() && advances.get(first.getAsInt()).lentBy(day)) {
                int i = first.getAsInt();
                Money repaid = owed.get(i).min(left).min(named.getOrDefault(repayment, Money.ZERO));
                owed.set(i, owed.get(i).minus(repaid));
                left = left.minus(repaid);
            }
            for (int i : order) {
                if (!advances.get(i).lentBy(day)) {
                    continue;
                }
                Money repaid = owed.get(i).min(left);
                owed.set(i, owed.get(i).minus(repaid));
                left = left.minus(repaid);
            }
        }
        var result = new ArrayList<Money>(advances.size());
        for (int i = 0; i < advances.size(); i++) {
            var settled = atClose.get(i);
            result.add(settled != null ? settled : owed.get(i));
        }
        return result;
    }

    /**
     * What's actually owed, just before it, of the advance each repayment not of a series names: a repayment repays
     * only a loan "outstanding" (CRA Folio S3-F1-C1 para. 1.81), and a series' repayment extinguished what it repaid
     * (Folio S3-F1-C2 para. 2.37), so the name reaches no further. That part, repaid in a series, isn't excepted (s.
     * 15(2.6): "the repayment was not part of a series"). The debts are actually owed: each advance's and each series'
     * borrowing's from its day, every repayment, a series' too, repaying the debt it names first, then the oldest.
     *
     * @param advances   all of them, a series' borrowings included
     * @param repayments all of them, a series' included
     */
    public static Map<ShareholderDebtRequest.Repayment, Money> namedOwed(
            List<ShareholderDebtRequest.Advance> advances, List<ShareholderDebtRequest.Repayment> repayments) {
        var named = new IdentityHashMap<ShareholderDebtRequest.Repayment, Money>();
        if (repayments.stream().noneMatch(r -> r.findAdvanceId().isPresent())) {
            return named;
        }
        int[] order = byYear(advances).toArray();
        var owed = new ArrayList<Money>(advances.size());
        advances.forEach(a -> owed.add(a.getAmount()));
        var byDate = repayments.stream()
                .sorted(comparing(ShareholderDebtRequest.Repayment::getDate))
                .toList();
        for (var repayment : byDate) {
            LocalDate day = repayment.getDate();
            var first = namedIndex(advances, repayment).stream()
                    .filter(i -> advances.get(i).lentBy(day))
                    .findFirst();
            if (!repayment.isPartOfASeries() && repayment.findAdvanceId().isPresent()) {
                named.put(repayment, first.isPresent() ? owed.get(first.getAsInt()) : Money.ZERO);
            }
            Money left = repayment.getAmount();
            for (int i : IntStream.concat(first.stream(), IntStream.of(order)).toArray()) {
                if (!advances.get(i).lentBy(day)) {
                    continue;
                }
                Money repaid = owed.get(i).min(left);
                owed.set(i, owed.get(i).minus(repaid));
                left = left.minus(repaid);
            }
        }
        return named;
    }

    /** The advance the repayment names (CRA Folio S3-F1-C1 para. 1.81, "unless the facts clearly indicate otherwise"). */
    private static OptionalInt namedIndex(
            List<ShareholderDebtRequest.Advance> advances, ShareholderDebtRequest.Repayment repayment) {
        var id = repayment.findAdvanceId();
        if (id.isEmpty()) {
            return OptionalInt.empty();
        }
        return IntStream.range(0, advances.size())
                .filter(i -> advances.get(i).findId().equals(id))
                .findFirst();
    }

    private static IntStream byYear(List<ShareholderDebtRequest.Advance> advances) {
        return IntStream.range(0, advances.size())
                .boxed()
                .sorted(comparing(i -> advances.get(i), ORDER_LENT))
                .mapToInt(Integer::intValue);
    }
}
