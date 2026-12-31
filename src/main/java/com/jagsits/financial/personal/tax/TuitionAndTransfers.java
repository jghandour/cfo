package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.List;

/**
 * A jurisdiction's tuition amount and what a spouse's return leaves to transfer (ITA s. 118.61, 118.5, 118.8; each
 * province's Act), on its tables: {@link JurisdictionTax#credits} claims the tuition, {@link Schedule2#breakdown} works
 * out the transfer.
 */
interface TuitionAndTransfers {

    TaxTables tables();

    /**
     * The tuition amount the return claims (T1 line 32300) where {@code room} is the amount whose credit the tax left
     * after the credits before it would take (ITA s. 118.61(2)(b)).
     */
    Money tuition(TaxpayerIncome income, Money room);

    /**
     * The year's tuition amount the return may deduct, whatever its tax (ITA s. 118.5's, and the province's like
     * amount): what s. 118.8 C(b)(i) and s. 118.81 A(i) read as "all amounts that may be deducted".
     */
    Money yearsTuition(TaxpayerIncome income);

    /**
     * Schedule 11 line 11 / Schedule 2 line 7 (and each province's counterpart): line 26000 as written when at most the
     * second bracket's start, else the written chart tax (line 76 or provincial equivalent) divided by the lowest rate,
     * cent half-up.
     */
    default Money firstFigure(Money t) {
        if (!t.isGreaterThan(tables().getBrackets().get(1).getFrom())) {
            return t;
        }
        return tables().chartTax(t).dividedBy(tables().getCreditRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * ITA s. 118.61(2)(b), (1) C: the tax left after the credits under s. 118(1) to (10), 118.01 to 118.07, 118.3 and
     * 118.7 (all but the medical expenses, the transfers from a spouse and a child and the tuition itself), as the
     * amount whose credit it is, written to the cent (Schedule 11's line 13, the province's like line).
     */
    default Money tuitionRoom(Money t, Money splitTax, CreditAmounts amounts) {
        return taxPayableAfter(t, splitTax, amounts, amounts.sum(CreditAmounts.BEFORE_TUITION))
                .dividedBy(tables().getCreditRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * ITA s. 118.8 C(a), s. 118.61(2)(b): the tax payable "if no amount were deductible" but {@code credits}' amounts at
     * the credit rate, with the written gross tax on split income ({@code splitTax}: s. 120.4(2), no dividend tax
     * credit, s. 121 and s. 19.1 being deductions) and what the jurisdiction adds; not below 0.
     */
    default WorkingMoney taxPayableAfter(Money t, Money splitTax, CreditAmounts amounts, Money credits) {
        Money splitAmount = splitTax.dividedBy(tables().getCreditRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        return firstFigure(t)
                .plus(splitAmount)
                .minus(credits)
                .atLeastZero()
                .toWorking()
                .times(tables().getCreditRate());
    }

    /** s. 120.4(3)'s floor (A − C) for federal rooms; nil where no split-income floor applies. */
    default Money splitFloor(Money splitTax, CreditAmounts amounts) {
        return Money.ZERO;
    }

    /**
     * ITA s. 118(11): the top-up on {@code creditsAtRate}, the credits deducted at the lowest rate (E, no gifts); nil
     * where the jurisdiction has none.
     */
    default WorkingMoney topUp(WorkingMoney creditsAtRate) {
        return WorkingMoney.ZERO;
    }

    /** The lines s. 118.8 B transfers, and the province's. */
    List<CreditAmounts.Line> transferable();

    /**
     * The lines taken off the tax before the transfer (s. 118.8 C(a), and the province's): whatever else a spouse
     * claims (the spouse amount, a caregiver amount, medical expenses) still leaves their transferable amounts to
     * transfer.
     */
    List<CreditAmounts.Line> usedBeforeTransfer();
}
