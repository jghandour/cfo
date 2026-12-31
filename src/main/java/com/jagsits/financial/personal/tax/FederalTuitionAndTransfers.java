package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.List;
import lombok.Builder;

/** The federal tuition amount (Schedule 11) and transfer (Schedule 2). */
@Builder(toBuilder = true)
record FederalTuitionAndTransfers(TaxTables.Federal tables) implements TuitionAndTransfers {

    /** ITA s. 118.8 B; the caregiver amount for infirm children is s. 118(1)(b.1). */
    private static final List<CreditAmounts.Line> TRANSFERABLE = List.of(
            CreditAmounts.Line.AGE,
            CreditAmounts.Line.PENSION,
            CreditAmounts.Line.DISABILITY,
            CreditAmounts.Line.CAREGIVER_CHILDREN);

    /**
     * ITA s. 118.8 C(a): the basic personal amount (s. 118(1) B(c)), the Canada employment amount (s. 118(10)), the
     * adoption and home buyers' amounts (s. 118.01, 118.05), the CPP and EI amounts (s. 118.7) and s. 118.3 whole: the
     * spouse's own disability amount, which B transfers as well, and a dependant's.
     */
    private static final List<CreditAmounts.Line> USED_BEFORE_TRANSFER = List.of(
            CreditAmounts.Line.BASIC_PERSONAL,
            CreditAmounts.Line.CANADA_EMPLOYMENT,
            CreditAmounts.Line.ADOPTION_EXPENSES,
            CreditAmounts.Line.HOME_BUYERS,
            CreditAmounts.Line.CPP_CONTRIBUTIONS,
            CreditAmounts.Line.SELF_EMPLOYED_CPP_CONTRIBUTIONS,
            CreditAmounts.Line.EI_PREMIUMS,
            CreditAmounts.Line.DISABILITY,
            CreditAmounts.Line.DEPENDANT_DISABILITY);

    FederalTuitionAndTransfers {
        requireNonNull(tables);
    }

    static FederalTuitionAndTransfers of(TaxTables.Federal federal) {
        return FederalTuitionAndTransfers.builder().tables(federal).build();
    }

    /**
     * s. 118.61(2): the amount carried forward, up to the room; then s. 118.5(1)'s fees, up to what is left (s.
     * 118.61(1) C; s. 118.92 puts s. 118.61 before s. 118.5).
     */
    @Override
    public Money tuition(TaxpayerIncome income, Money room) {
        Money carried = income.tuition().carriedForward().min(room);
        return carried.plus(income.tuition().fees().min(room.minus(carried)));
    }

    /** s. 118.5(1): the year's fees, which no tax limits. */
    @Override
    public Money yearsTuition(TaxpayerIncome income) {
        return income.tuition().fees();
    }

    /**
     * With s. 120.4(3)'s floor, "notwithstanding any other provision": the tax on split income less the s. 118.3
     * credits the hypothetical deducts (D, the dividend and foreign tax credits, being none there).
     */
    @Override
    public WorkingMoney taxPayableAfter(Money t, Money splitTax, CreditAmounts amounts, Money credits) {
        WorkingMoney tax = TuitionAndTransfers.super.taxPayableAfter(t, splitTax, amounts, credits);
        return splitTax.isPositive() ? tax.max(splitFloor(splitTax, amounts).toWorking()) : tax;
    }

    /**
     * Schedule 11's room: {@link #firstFigure} (line 11) plus T1206 line 8A (gross split tax divided by the lowest
     * rate, cent half-up), less the credits before tuition, kept at s. 120.4(3)'s floor.
     */
    @Override
    public Money tuitionRoom(Money t, Money splitTax, CreditAmounts amounts) {
        Money before = amounts.sum(CreditAmounts.BEFORE_TUITION);
        Money line8A = tosiAdjustedTaxableIncome(splitTax);
        Money room = firstFigure(t).plus(line8A).minus(before).atLeastZero();
        if (!splitTax.isPositive()) {
            return room;
        }
        Money floorRoom = splitFloor(splitTax, amounts)
                .dividedBy(tables.getCreditRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return room.max(floorRoom);
    }

    @FormLine(form = Form.T1206, line = "8A", name = "TOSI-adjusted taxable income", precision = Precision.CENTS)
    Money tosiAdjustedTaxableIncome(Money splitTax) {
        return splitTax.dividedBy(tables.getCreditRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    @Override
    public Money splitFloor(Money splitTax, CreditAmounts amounts) {
        if (!splitTax.isPositive()) {
            return Money.ZERO;
        }
        return splitTax.minus(amounts.sum(CreditAmounts.DISABILITY_AMOUNTS)
                        .times(tables.getCreditRate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .atLeastZero();
    }

    /** ITA s. 118(11), in its years: (A − B × C) × D, A here {@code creditsAtRate}. */
    @Override
    public WorkingMoney topUp(WorkingMoney creditsAtRate) {
        var topUpCredit = tables.getTopUpCredit();
        if (tables.getTaxYear().isAfter(topUpCredit.getLastYear())) {
            return WorkingMoney.ZERO;
        }
        return creditsAtRate
                .minus(tables.getBrackets().get(1).getFrom().toWorking().times(tables.getCreditRate()))
                .atLeastZero()
                .times(topUpCredit.getRate());
    }

    @Override
    public List<CreditAmounts.Line> transferable() {
        return TRANSFERABLE;
    }

    @Override
    public List<CreditAmounts.Line> usedBeforeTransfer() {
        return USED_BEFORE_TRANSFER;
    }
}
