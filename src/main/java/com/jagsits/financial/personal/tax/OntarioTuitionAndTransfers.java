package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import java.util.List;
import lombok.Builder;

/** Ontario's tuition amount (ON428 line 58560, Taxation Act, 2007 s. 9(14)) and transfer (ON(S2), s. 9(17)). */
@Builder(toBuilder = true)
record OntarioTuitionAndTransfers(OntarioTaxTables tables) implements TuitionAndTransfers {

    /** Taxation Act, 2007 s. 9(17) Y: the age, pension and disability credits (s. 9(8), (10), (12)). */
    private static final List<CreditAmounts.Line> TRANSFERABLE =
            List.of(CreditAmounts.Line.AGE, CreditAmounts.Line.PENSION, CreditAmounts.Line.DISABILITY);

    /**
     * s. 9(17) AA: the basic personal credit (s. 9(2)), the CPP and EI credit (s. 9(9)) and the adoption expense credit
     * (s. 9(11)); its (14), the carried tuition, is {@link #tuition}'s.
     */
    private static final List<CreditAmounts.Line> USED_BEFORE_TRANSFER = List.of(
            CreditAmounts.Line.BASIC_PERSONAL,
            CreditAmounts.Line.CPP_CONTRIBUTIONS,
            CreditAmounts.Line.SELF_EMPLOYED_CPP_CONTRIBUTIONS,
            CreditAmounts.Line.EI_PREMIUMS,
            CreditAmounts.Line.ADOPTION_EXPENSES);

    OntarioTuitionAndTransfers {
        requireNonNull(tables);
    }

    static OntarioTuitionAndTransfers of(OntarioTaxTables ontario) {
        return OntarioTuitionAndTransfers.builder().tables(ontario).build();
    }

    /**
     * s. 9(14): the lesser of (a) the room and (b) the unused credits carried in, as an amount; no credit of the year's
     * fees, s. 9(15) and (16) applying only to years before 2018, so the balance falls only by what is claimed.
     */
    @Override
    public Money tuition(TaxpayerIncome income, Money room) {
        return income.tuition().provincialCarriedForward().min(room);
    }

    /** None: s. 9(15) and (16), the year's fees, apply only to years before 2018. */
    @Override
    public Money yearsTuition(TaxpayerIncome income) {
        return Money.ZERO;
    }

    /**
     * s. 9(14)(a): ON(S11) line 2 ({@link #firstFigure}, no surtax or split tax) less the s. 9(2) to (13) credits
     * (ON428 line 31).
     */
    @Override
    public Money tuitionRoom(Money t, Money splitTax, CreditAmounts amounts) {
        return firstFigure(t).minus(amounts.sum(CreditAmounts.BEFORE_TUITION)).atLeastZero();
    }

    /**
     * s. 9(17) AA/BB: basic tax (ON428 line 8 as written) plus surtax (s. 16) and gross split tax (s. 12.1(2)), less
     * the credits deducted at 5.05%; uses {@link #firstFigure} directly when surtax and split tax are nil.
     */
    @Override
    public WorkingMoney taxPayableAfter(Money t, Money splitTax, CreditAmounts amounts, Money credits) {
        Money basic = tables.chartTax(t);
        Money surtax = OntarioSurtax.onTheReturn(tables, basic);
        if (surtax.isZero() && splitTax.isZero()) {
            return firstFigure(t).minus(credits).atLeastZero().toWorking().times(tables.getCreditRate());
        }
        return basic.plus(surtax)
                .plus(splitTax)
                .toWorking()
                .minus(credits.toWorking().times(tables.getCreditRate()))
                .atLeastZero();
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
