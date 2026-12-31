package com.jagsits.financial.personal.registered;

import static java.util.Collections.nCopies;
import static java.util.Comparator.comparing;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

final class RrspSteps {

    private RrspSteps() {}

    /** s. 146(1) "earned income". */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"earned income\"", name = "Earned income")
    static Money earnedIncome(RrspRequest.EarnedIncome income) {
        return income.getEmployment()
                .plus(income.getBusiness())
                .plus(income.getRentalAndRoyalties())
                .plus(income.getSupportAndOther())
                .plus(income.getCppDisability())
                .minus(income.getBusinessLoss())
                .minus(income.getRentalLoss())
                .minus(income.getSupportPaid())
                .atLeastZero();
    }

    /**
     * B of the RRSP deduction limit (s. 146(1) "RRSP deduction limit"), at the cent, half up, as Schedule 7's line 11
     * (the notice of assessment's limit) sums it.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"RRSP deduction limit\"", name = "RRSP deduction limit")
    static Money newRoom(Money dollarLimit, Rate earnedIncomeRate, Money earnedIncome, Money pensionAdjustment) {
        return earnedIncome
                .toWorking()
                .times(earnedIncomeRate)
                .min(dollarLimit.toWorking())
                .minus(pensionAdjustment.toWorking())
                .atLeastZero()
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * A + B + R − C, nil where it is below nil (s. 257: the definition has no "positive or negative", the unused
     * room's has). Schedule 7's line 11 and T1-OVP show it in brackets: the form departs.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"RRSP deduction limit\"", name = "RRSP deduction limit")
    static Money deductionLimit(Money unusedRoom, Money newRoom, Money reversal, Money netPastService) {
        return unusedRoom.plus(newRoom).plus(reversal).minus(netPastService).atLeastZero();
    }

    /** s. 146(5)(a), (b); (5.1) takes the spouse's plans' premiums in the same limit, less what (5) deducted. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146(5)", name = "Amount of RRSP premiums deductible")
    static Money deductible(Money contributionsAvailable, Money deductionLimit, Money prppEmployerContributions) {
        return contributionsAvailable.min(
                deductionLimit.minus(prppEmployerContributions).atLeastZero());
    }

    /**
     * A + B + R − (C + D); D(i), (iii): "which can be positive or negative", so from its own formula, not from the
     * deduction limit that s. 257 floors.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "146(1) \"unused RRSP deduction room\"",
            name = "Unused RRSP deduction room")
    static Money unusedRoom(
            Money unusedRoom,
            Money newRoom,
            Money reversal,
            Money netPastService,
            Money deduction,
            Money prppEmployerContributions) {
        return unusedRoom
                .plus(newRoom)
                .plus(reversal)
                .minus(netPastService.plus(deduction).plus(prppEmployerContributions));
    }

    /** C of s. 204.2(1.1)(b). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.1)", name = "Cumulative excess amount in respect of RRSPs")
    static Money buffer(LocalDate birthDate, int bufferAge, Year year, Money buffer) {
        return Year.from(birthDate.plusYears(bufferAge)).isBefore(year) ? buffer : Money.ZERO;
    }

    /**
     * s. 204.2(1.1): the premiums past (b), the formula A + B + R + C + D + E, which s. 257 makes nil where it is
     * below nil (A, the unused room, may be negative inside it; only the total is floored). T1-OVP's line 17 takes
     * line 11 unfloored: the form departs.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.1)", name = "Cumulative excess amount in respect of RRSPs")
    static Money cumulativeExcess(Money undeductedPremiums, Money formula) {
        return undeductedPremiums.minus(formula.atLeastZero()).atLeastZero();
    }

    /**
     * E of s. 204.2(1.1) (s. 204.2(1.5)): M is the formula of (1.1)(b) with D and E nil and s. 257 not applying (A + B
     * + R + C, which can be below nil); L − M below nil is nil (s. 257).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.5)", name = "Transitional amount")
    static Money transitionalAmount(Money premiums, Money allowed, Money maximum) {
        return premiums.isPositive() ? maximum.min(premiums.minus(allowed).atLeastZero()) : Money.ZERO;
    }

    /**
     * D of s. 204.2(1.1) (s. 204.2(1.3)): the lesser of F, F − (G − K) (nil when below nil, s. 257) and the cumulative
     * excess with D nil; G is (1.1)(b) with C, D and E nil, A + B + R, nil when below nil (s. 257).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.3)", name = "Group plan amount")
    static Money groupPlanAmount(Money qualifyingPaid, Money room, Money lastYear, Money excessWithoutIt) {
        return qualifyingPaid
                .min(qualifyingPaid.minus(room.atLeastZero().minus(lastYear)).atLeastZero())
                .min(excessWithoutIt);
    }

    /**
     * Each payment's part past the fund's minimum amount, in the request's order (s. 146.3(5.1)(b), (c); Reg.
     * 103(6)(d.1)); payments are taken in date order, after paidBefore, what the fund paid before them in the year
     * that counts toward its minimum.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(5.1)", name = "Spousal or common-law partner fund payments")
    static List<Money> pastMinimum(RrspRequest.Rrif fund, Money paidBefore) {
        var payments = fund.getPayments();
        var past = new ArrayList<>(nCopies(payments.size(), Money.ZERO));
        var order = IntStream.range(0, payments.size())
                .boxed()
                .sorted(comparing(i -> payments.get(i).getDate()))
                .toList();
        Money paid = paidBefore;
        for (int i : order) {
            Money amount = payments.get(i).getAmount();
            paid = paid.plus(amount);
            past.set(i, amount.min(paid.minus(fund.getMinimumAmount()).atLeastZero()));
        }
        return past;
    }

    /** H of s. 204.2(1.2) for the next year (b)(i), (ii). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.2)", name = "Undeducted RRSP premiums")
    static Money undeductedPremiumsCarriedForward(Money atYearEnd, Money deduction, Money prppEmployerContributions) {
        return atYearEnd.minus(deduction).minus(prppEmployerContributions).atLeastZero();
    }
}
