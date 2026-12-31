package com.jagsits.financial.personal.tax;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.OnForm;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * What a year's returns carry into the next, each pool by the year its amount arose, oldest used first, and what
 * expired at the year's end.
 *
 * @param donations         the household's gifts not yet claimed (s. 118.1(1) "total charitable gifts": a gift made
 *     in the year or the five before), either return's to claim
 * @param ownDonations      each person's own gifts not yet claimed, only their return's: made when the other wasn't
 *     their spouse (s. 118.1(1) "total charitable gifts" (c)(i)(A), the donor's status at the gift)
 * @param estateGifts       of each person's estateGifts, those their returns didn't deduct: their graduated rate
 *     estate's to claim on its T3s (s. 118.1(1) "total charitable gifts" (c)(ii)), none where nil
 * @param donationsExpired  gifts made five years before, still unclaimed, the household's and each one's own
 * @param minimumTax        each person's additional taxes (s. 120.2(3), T691 Part 7 line 14) not yet recovered (s.
 *     120.2(1): the seven years before; T691 Part 8, next year's line 1)
 * @param tuition           each person's unused tuition amount (ITA s. 118.61(1): the year's fees and the amount
 *     carried in, less what the return claimed), next year's Schedule 11 carry-forward; none where nil
 * @param provincialTuition each person's province's unused tuition credits, as an amount: those carried in less what
 *     its return claimed; none where nil
 * @param minimumTaxExpired each person's minimum tax paid seven years before, still unrecovered: off next year's
 *     T691 Part 8 line 1
 * @param netCapitalLosses  each person's net capital losses at the year's end, one balance a loss year at its rate:
 *     the return's, the year's own less what T1A carried back of it (s. 111(1)(b))
 * @param pre1986CapitalLossBalance each person's pre-1986 capital loss balance for the next year (s. 111(8)): the
 *     year's less what its claim took of the losses of the loss years before 1986 (A's and B's G and I); none where
 *     nil
 * @param nonCapitalLosses  each person's non-capital losses at the year's end, one balance a loss year: the return's,
 *     the year's own less what T1A carried back of it (s. 111(1)(a))
 * @param nonCapitalLossesExpired each person's non-capital losses expired (s. 111(1)(a): the 20 taxation years
 *     before the year), before the year (older, or of a loss year before 2006) and at its end (20 years old, left
 *     unclaimed); none where nil
 * @param lossCarrybacks    each person's T1A as granted, where it carries any loss back
 */
@Builder(toBuilder = true)
public record CarriedForward(
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
        Map<Year, Money> donations,

        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
        Map<PersonId, Map<Year, Money>> ownDonations,

        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
        Map<PersonId, Money> estateGifts,

        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
        Money donationsExpired,

        @FormLine(
                form = Form.T691,
                line = "Part 8 line 1",
                name = "Minimum tax carryover from previous years",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T691,
                line = "Part 8 line 17",
                name = "Total minimum tax carryover available for next year",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
        Map<PersonId, Map<Year, Money>> minimumTax,

        @FormLine(
                form = Form.T691,
                line = "Part 8 line 16",
                name = "Unapplied minimum tax carryover expired",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
        Map<PersonId, Money> minimumTaxExpired,

        @FormLine(form = Form.T1, line = "32300", name = "Your federal tuition amount", precision = Precision.CENTS)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "118.61(1)",
                name = "Unused tuition, textbook and education tax credits")
        Map<PersonId, Money> tuition,

        @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "tuitionClaimed")
        Map<PersonId, Money> provincialTuition,

        @FormLine(
                form = Form.T1A,
                line = "Part 5 balance",
                name = "Balance of net capital loss available for carryforward",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        Map<PersonId, Map<Year, Money>> netCapitalLosses,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "111(8) \"pre-1986 capital loss balance\"",
                name = "Pre-1986 capital loss balance")
        Map<PersonId, Money> pre1986CapitalLossBalance,

        @FormLine(
                form = Form.T1A,
                line = "Part 2 balance",
                name = "Balance of non-capital loss available for carryforward",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
        Map<PersonId, Map<Year, Money>> nonCapitalLosses,

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
        Map<PersonId, Money> nonCapitalLossesExpired,

        @OnForm(Form.T1A) Map<PersonId, T1ALossCarryback> lossCarrybacks) {

    public CarriedForward {
        donations = copy(donations);
        requireNonNull(donationsExpired);
        ownDonations = copyNested(ownDonations);
        estateGifts = copy(estateGifts);
        minimumTax = copyNested(minimumTax);
        minimumTaxExpired = copy(minimumTaxExpired);
        tuition = copy(tuition);
        provincialTuition = copy(provincialTuition);
        netCapitalLosses = copyNested(netCapitalLosses);
        pre1986CapitalLossBalance = copy(pre1986CapitalLossBalance);
        nonCapitalLosses = copyNested(nonCapitalLosses);
        nonCapitalLossesExpired = copy(nonCapitalLossesExpired);
        lossCarrybacks = copy(lossCarrybacks);
    }

    private static <K, V> Map<K, V> copy(Map<K, V> map) {
        int size = map.size();
        if (size == 0) {
            return Map.of();
        }
        if (size == 1) {
            var entry = map.entrySet().iterator().next();
            return Map.of(entry.getKey(), entry.getValue());
        }
        return unmodifiableMap(new LinkedHashMap<>(map));
    }

    private static <K, V> Map<PersonId, Map<K, V>> copyNested(Map<PersonId, Map<K, V>> map) {
        int size = map.size();
        if (size == 0) {
            return Map.of();
        }
        if (size == 1) {
            var entry = map.entrySet().iterator().next();
            return Map.of(entry.getKey(), copy(entry.getValue()));
        }
        var out = LinkedHashMap.<PersonId, Map<K, V>>newLinkedHashMap(size);
        for (var entry : map.entrySet()) {
            out.put(entry.getKey(), copy(entry.getValue()));
        }
        return unmodifiableMap(out);
    }

    public static CarriedForwardBuilder builder() {
        return new CarriedForwardBuilder().estateGifts(Map.of()).nonCapitalLossesExpired(Map.of());
    }

    /** With what had expired before the year ({@code in}'s, as {@link PersonalTaxEngine#carriedIn} gave) added. */
    public CarriedForward withExpiredBefore(CarriedForward in) {
        if (in.donationsExpired.isZero() && in.minimumTaxExpired.isEmpty() && in.nonCapitalLossesExpired.isEmpty()) {
            return this;
        }
        var expired = new LinkedHashMap<>(minimumTaxExpired);
        in.minimumTaxExpired.forEach((id, amount) -> expired.merge(id, amount, Money::plus));
        var nonCapitalExpired = new LinkedHashMap<>(nonCapitalLossesExpired);
        in.nonCapitalLossesExpired.forEach((id, amount) -> nonCapitalExpired.merge(id, amount, Money::plus));
        return toBuilder()
                .donationsExpired(donationsExpired.plus(in.donationsExpired))
                .minimumTaxExpired(expired)
                .nonCapitalLossesExpired(nonCapitalExpired)
                .build();
    }
}
