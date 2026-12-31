package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Schedule 2, and the province's: a person's transferable amounts their own tax doesn't need, which their spouse may
 * claim (ITA s. 118.8).
 *
 * @param provincial on the receiver's province's amounts
 */
@Builder(toBuilder = true)
record Schedule2(
        Money federal,
        @Nullable Schedule2Lines federalLines,
        Money provincial,
        @Nullable ProvincialLines provincialLines) {

    /** A province's Schedule 2 lines, implemented by the province's own record. */
    interface ProvincialLines extends Deflatable<ProvincialLines> {}

    /** A province's unused credits and its Schedule 2 lines (null when nothing is transferable). */
    @Builder
    record ProvincialUnused(Money amount, @Nullable ProvincialLines lines) {
        ProvincialUnused {
            requireNonNull(amount);
        }
    }

    /** Working breakdown of Schedule 2 on any jurisdiction's tables. */
    @Builder
    record Breakdown(
            CreditAmounts amounts,
            Money tuitionTransferred,
            Money totalTransferable,
            Money spouseTaxableIncome,
            Money spouseCreditsUsed,
            Money spouseAdjustedTaxableIncome,
            Money transferred) {}

    static final Schedule2 NONE =
            Schedule2.builder().federal(Money.ZERO).provincial(Money.ZERO).build();

    Schedule2 {
        requireNonNull(federal);
        requireNonNull(provincial);
    }

    /** The spouse's income figures read by Schedule 2 (and the province's counterpart). */
    @Builder(toBuilder = true)
    record SpouseFigures(Money taxableIncome, Money netIncome, Money adjustedIncome, Money splitIncome) {

        SpouseFigures {
            requireNonNull(taxableIncome);
            requireNonNull(netIncome);
            requireNonNull(adjustedIncome);
            requireNonNull(splitIncome);
        }
    }

    static Schedule2 of(
            YearReturns returns,
            TaxTables.Federal federal,
            ProvincialTax receiver,
            TaxpayerIncome income,
            SpouseFigures spouse) {
        var fed = breakdown(
                FederalTuitionAndTransfers.of(federal),
                income,
                income.separateReturns().federalLineCaps(),
                spouse);
        var prov = receiver.unusedCredits(returns.year(), returns.inflation(), income, spouse);
        Schedule2Lines fedLines = fed.transferred().isPositive()
                ? Schedule2Lines.builder()
                        .age(fed.amounts().age())
                        .caregiverChildren(fed.amounts().caregiverChildren())
                        .pension(fed.amounts().pension())
                        .disability(fed.amounts().disability())
                        .tuition(fed.tuitionTransferred())
                        .totalTransferable(fed.totalTransferable())
                        .spouseTaxableIncome(fed.spouseTaxableIncome())
                        .spouseCreditsUsed(fed.spouseCreditsUsed())
                        .spouseAdjustedTaxableIncome(fed.spouseAdjustedTaxableIncome())
                        .transferred(fed.transferred())
                        .build()
                : null;
        return Schedule2.builder()
                .federal(fed.transferred())
                .federalLines(fedLines)
                .provincial(prov.amount())
                .provincialLines(prov.lines())
                .build();
    }

    /**
     * ITA s. 118.8 A + B − C on the jurisdiction's rules, as the amount whose credit it is (Schedule 2 line 13
     * divides the tax by the lowest rate past the first bracket). The credits taken off first are {@link
     * TuitionAndTransfers#usedBeforeTransfer}'s. splitIncome (grossed up) is deducted from {@code t}.
     */
    static Breakdown breakdown(
            TuitionAndTransfers rules, TaxpayerIncome income, TaxpayerIncome.LineCaps lineCaps, SpouseFigures spouse) {
        Money t = spouse.taxableIncome();
        Money net = spouse.netIncome();
        Money adjusted = spouse.adjustedIncome();
        Money splitIncome = spouse.splitIncome();
        var tables = rules.tables();
        var amounts =
                Schedule1.creditAmounts(tables, income, net, adjusted, TaxpayerIncome.MedicalAmounts.NONE, lineCaps);
        Rate rate = tables.getCreditRate();
        Money transferable = amounts.sum(rules.transferable());
        Money splitTax = splitIncome.times(tables.splitIncomeRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        var tuition = yearsTuition(rules, income, t, splitTax, amounts);
        Money carried = tuition.carried();
        WorkingMoney ofYear = tuition.ofYear();
        Money usedCredits = amounts.sum(rules.usedBeforeTransfer())
                .plus(carried)
                .plus(ofYear.toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        WorkingMoney needed = rules.taxPayableAfter(
                        t,
                        splitTax,
                        amounts,
                        amounts.sum(rules.usedBeforeTransfer()).plus(carried))
                .minus(ofYear.times(rate))
                .atLeastZero();
        // A, the tuition the spouse transfers (s. 118.81), nets with B against C: A + B − C, not below nil (s. 257).
        WorkingMoney tuitionTransfer = tuitionTransferred(tables, income, ofYear);
        WorkingMoney transferred = transferable.toWorking().plus(tuitionTransfer);
        Money finalTransferred = !needed.isGreaterThan(WorkingMoney.ZERO)
                ? transferred.toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                : transferred
                        .times(rate)
                        .minus(needed)
                        .atLeastZero()
                        .dividedBy(rate)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return Breakdown.builder()
                .amounts(amounts)
                .tuitionTransferred(tuitionTransfer.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .totalTransferable(transferred.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .spouseTaxableIncome(rules.firstFigure(t))
                .spouseCreditsUsed(usedCredits)
                .spouseAdjustedTaxableIncome(needed.dividedBy(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .transferred(finalTransferred)
                .build();
    }

    /**
     * The spouse's carried tuition (s. 118.61) the return deducts, which C(a) takes off with the credits it names, and
     * the year's tuition their tax takes, as the amounts whose credits they are: s. 118.8 C(b), the lesser of (i) the
     * year's s. 118.5 amount, which no tax limits, and (ii) the tax left after the credits under ss. 118 to 118.07,
     * 118.3, 118.61 and 118.7, which s. 120.4(3)'s floor keeps even where the carried tuition took the room. That tax is
     * s. 118.81 B too, so what the year's fees leave past it is what s. 118.81(a) may transfer.
     */
    static YearsTuition yearsTuition(
            TuitionAndTransfers rules, TaxpayerIncome income, Money t, Money splitTax, CreditAmounts amounts) {
        Rate rate = rules.tables().getCreditRate();
        Money room = rules.tuitionRoom(t, splitTax, amounts);
        Money carried = rules.tuition(income.withTuition(income.tuition().withFees(Money.ZERO)), room);
        // C(b)(ii)'s and s. 118.81 B's "any of sections 118 to 118.07" take in s. 118(11)'s top-up on the credits they
        // deduct; s. 118.61(2)(b)'s "subsections 118(1) to (10)" and C(a)'s list don't.
        WorkingMoney afterList = room.minus(carried).toWorking().times(rate);
        WorkingMoney listTopUp = rules.topUp(amounts.sum(CreditAmounts.BEFORE_TUITION)
                        .plus(carried)
                        .toWorking()
                        .times(rate))
                .min(afterList);
        // s. 120.4(3)'s floor holds "notwithstanding any other provision", the top-up's too.
        WorkingMoney left = afterList
                .minus(listTopUp)
                .max(rules.splitFloor(splitTax, amounts).toWorking());
        WorkingMoney ofYear = rules.yearsTuition(income).toWorking().min(left.dividedBy(rate));
        return YearsTuition.builder().carried(carried).ofYear(ofYear).build();
    }

    /**
     * {@link #yearsTuition}'s amounts.
     *
     * @param carried the carried tuition (s. 118.61) the return deducts
     * @param ofYear  the year's tuition (s. 118.5) the return's tax takes
     */
    @Builder(toBuilder = true)
    record YearsTuition(Money carried, WorkingMoney ofYear) {

        YearsTuition {
            requireNonNull(carried);
            requireNonNull(ofYear);
        }
    }

    /**
     * ITA s. 118.81, as the amount whose credit it is: the lesser of (b) the amount designated and (a) the year's fees up
     * to {@link TaxTables.Credits#tuitionTransferMax} less B, the tax left after the credits under ss. 118 to 118.07,
     * 118.3, 118.61 and 118.7: the year's fees past {@code ofYear}, what of them that tax takes ({@link #yearsTuition}).
     * Not below 0 (s. 257).
     */
    static WorkingMoney tuitionTransferred(TaxTables tables, TaxpayerIncome income, WorkingMoney ofYear) {
        Money designated = income.tuition().designated();
        return designated.isPositive()
                ? tuitionTransferable(tables, income, ofYear).min(designated.toWorking())
                : WorkingMoney.ZERO;
    }

    /** s. 118.81(a) of {@link #tuitionTransferred}: what may be transferred, whatever is designated. */
    static WorkingMoney tuitionTransferable(TaxTables tables, TaxpayerIncome income, WorkingMoney ofYear) {
        return income.tuition()
                .fees()
                .min(tables.getCredits().getTuitionTransferMax())
                .toWorking()
                .minus(ofYear)
                .atLeastZero();
    }
}
