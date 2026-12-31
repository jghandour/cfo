package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.payroll.PayTaxBasis;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * The federal part of a pay's withholding (ITA s. 153(1)): s. 102(1) on Schedule I's ranges, s. 106(1) for a payment
 * past them or a pay period Schedule I has none for, s. 103(2) for a bonus or (3) for a retroactive increase. The
 * payment is what s. 100(3) and (3.1) leave of it (the enhanced CPP deducted as ITA s. 60(e.1), CPP Regulations ss. 5
 * and 5.1), with its share of the northern residents deduction and of the deductions a tax services office authorized
 * (ITA s. 153(1.1)).
 */
@RequiredArgsConstructor
final class FederalWithholding {

    private static final Money FIVE_CENTS = Money.of(new BigDecimal("0.05"));

    private final Undated<RemunerationRanges> scheduleI;

    TablesUsed tablesUsed() {
        return scheduleI.used();
    }

    Withholding withholding(TaxTables.Federal tables, PayTaxBasis basis) {
        WorkingMoney payment = deemed(basis, basis.grossPay(), basis.prescribedEnhancedCpp());
        Money bonus = bonusPayment(basis);
        var expected = expected(basis, bonus);
        var onPay = determination(tables, basis, expected, payment);
        return Withholding.builder()
                .personalCredits(onPay.personalCredits())
                .notionalRemuneration(onPay.notionalRemuneration())
                .notionalTax(onPay.notionalTax())
                .expectedRemuneration(onPay.expectedRemuneration())
                .expectedTax(onPay.expectedTax())
                .perPay(onPay.perPay())
                .bonus(bonus.isPositive() ? onBonus(tables, basis, expected, payment, bonus, onPay) : Money.ZERO)
                .bonusPayment(bonus)
                .build();
    }

    /** s. 100(3) and (3.1). */
    private static WorkingMoney deemed(PayTaxBasis basis, Money remuneration, Money enhancedCpp) {
        int periods = basis.paysPerYear();
        return beforeYearsDeductions(basis, remuneration, enhancedCpp)
                .toWorking()
                .minus(basis.northernResidentsDeduction().toWorking().dividedBy(periods))
                .minus(basis.authorizedDeductions().dividedBy(periods));
    }

    /** s. 100(3) alone; the enhanced CPP as CPP Regulations ss. 5 and 5.1 deduct it (ITA s. 60(e.1)). */
    private static Money beforeYearsDeductions(PayTaxBasis basis, Money remuneration, Money enhancedCpp) {
        return remuneration
                .minus(basis.registeredPlanContributions())
                .minus(basis.unionDues())
                .minus(basis.supportPayments())
                .minus(enhancedCpp);
    }

    /** s. 100(3). */
    private static Money bonusPayment(PayTaxBasis basis) {
        var bonus = basis.nonPeriodic();
        return bonus.amount()
                .minus(bonus.registeredPlanContributions())
                .minus(bonus.prescribedEnhancedCpp())
                .atLeastZero();
    }

    /**
     * What's withheld from the payment: against this pay's regular remuneration, or against its pay period's paid on
     * another day where it's given (s. 103(2)(a)(i): "regular remuneration paid ... in the pay period in which the
     * [bonus] is paid"), against the bonus's year as s. 106(1) expects it (one year, whatever pay it's worked against);
     * never less than nil.
     */
    private Money onBonus(
            TaxTables.Federal tables,
            PayTaxBasis basis,
            Expected expected,
            WorkingMoney payment,
            Money bonus,
            Determination onPay) {
        if (basis.nonPeriodic().findPeriodRegular().isEmpty()) {
            return againstRegular(tables, basis, expected, payment, bonus, onPay)
                    .atLeastZero();
        }
        var period = basis.bonusPeriod();
        WorkingMoney regular = deemed(period, period.grossPay(), period.prescribedEnhancedCpp());
        return againstRegular(
                        tables, period, expected, regular, bonus, determination(tables, period, expected, regular))
                .atLeastZero();
    }

    /**
     * s. 103(2) for a bonus: the amount s. 102 determines on the regular pay with the bonus spread over the year's pay
     * periods, less that on the regular pay, × the pay periods. s. 103(3) for a retroactive increase, the new rate
     * this pay's without its arrears or a lapse's benefit, each paid once, no rate of remuneration. Past Schedule I
     * either s. 102 figure is s. 106(1)(b)'s, which can be less than s. 102's on a pay at the top of the Schedule.
     */
    private Money againstRegular(
            TaxTables.Federal tables,
            PayTaxBasis basis,
            Expected expected,
            WorkingMoney payment,
            Money bonus,
            Determination onPay) {
        return switch (basis.nonPeriodic().inRespectOf()) {
            case PayTaxBasis.InRespectOf.Bonus _ -> {
                int periods = basis.paysPerYear();
                WorkingMoney assumed = payment.plus(bonus.toWorking().dividedBy(periods));
                yield determination(tables, basis, expected, assumed)
                        .perPay()
                        .minus(onPay.perPay())
                        .times(periods);
            }
            case PayTaxBasis.InRespectOf.RetroactiveIncrease increase -> {
                WorkingMoney rate = deemed(
                        basis,
                        basis.grossPay().minus(basis.arrears()).minus(basis.deductionsNotRecoveredBenefit()),
                        increase.newRateEnhancedCpp());
                WorkingMoney previous = deemed(basis, increase.remuneration(), increase.prescribedEnhancedCpp());
                yield determination(tables, basis, expected, rate)
                        .perPay()
                        .minus(determination(tables, basis, expected, previous).perPay())
                        .times(increase.payPeriods());
            }
        };
    }

    /**
     * s. 102(1) where the payment falls in one of Schedule I's ranges for its pay period; s. 106(1)(a) (quarterly,
     * semi-annual and annual pays) or (b) (past the last range). Below the first range there's no range for s.
     * 102(1)(c)'s A to be the mid-point of, so nothing is determined to deduct.
     */
    private Determination determination(
            TaxTables.Federal tables, PayTaxBasis basis, Expected expected, WorkingMoney payment) {
        var period = scheduleI.file().findPayPeriod(basis.frequency());
        if (period.isEmpty() || !payment.isLessThan(period.get().end().toWorking())) {
            return proportion(tables, basis, expected, payment);
        }
        return period.get()
                .midpoint(payment)
                .map(midpoint -> notional(tables, basis, midpoint))
                .orElseGet(() -> Determination.builder()
                        .personalCredits(personalCreditsMidpoint(tables, basis, Money.ZERO))
                        .build());
    }

    /**
     * s. 102(1)(c) to (i): the notional remuneration, the range's mid-point × the year's pay periods; the notional tax,
     * s. 117(2)'s on it less the appropriate percentage × the personal credits' mid-point, its EI premiums and its base
     * CPP contributions on it less the basic exemption, each at most the employee's maximum; ÷ the pay periods, to the
     * five cents, half to the higher.
     */
    private Determination notional(TaxTables.Federal tables, PayTaxBasis basis, Money midpoint) {
        int periods = basis.paysPerYear();
        var rates = basis.contributions();
        Money remuneration = midpoint.times(periods);
        Money credits = personalCreditsMidpoint(tables, basis, remuneration);
        WorkingMoney ei = remuneration
                .toWorking()
                .times(rates.eiRate())
                .min(rates.maximumEiPremium().toWorking());
        WorkingMoney cpp = remuneration
                .minus(rates.basicExemption())
                .atLeastZero()
                .toWorking()
                .times(rates.cppBaseRate())
                .min(rates.maximumBaseCpp());
        WorkingMoney tax = tables.workingBracketTax(remuneration.toWorking())
                .minus(credits.toWorking().plus(ei).plus(cpp).times(tables.getCreditRate()))
                .atLeastZero();
        return Determination.builder()
                .personalCredits(credits)
                .notionalRemuneration(remuneration)
                .notionalTax(tax)
                .perPay(tax.dividedBy(periods).toMoney(FIVE_CENTS, RoundingMode.HALF_UP))
                .build();
    }

    /**
     * s. 102(1)(d) and Schedule I s. 2: the mid-point of the range the personal credits fall in. The credits (s.
     * 100(1)) are the greater of the basic personal amount (s. 118(1)(c)), on the notional remuneration as the amount
     * taxable, and the TD1's claim.
     */
    private Money personalCreditsMidpoint(TaxTables.Federal tables, PayTaxBasis basis, Money remuneration) {
        Money basicPersonal = tables.getCredits().getBasicPersonal().at(remuneration, tables.getBrackets());
        Money credits =
                basis.findFederalClaim().map(claim -> claim.max(basicPersonal)).orElse(basicPersonal);
        return scheduleI.file().personalCreditsMidpoint(credits);
    }

    /**
     * s. 106(1): the proportion of the payment that the tax reasonably expected for the year is of the expected
     * aggregate remuneration, to the cent. The tax is Part I's on the aggregate less the credits the TD1 claims (the
     * basic personal amount without one, ITA s. 227(3)), the year's base CPP and EI (s. 118.7) and the Canada
     * employment amount (s. 118(10)), at the lowest rate.
     */
    private static Determination proportion(
            TaxTables.Federal tables, PayTaxBasis basis, Expected expected, WorkingMoney payment) {
        var rates = basis.contributions();
        Money credits = basis.findFederalClaim()
                .orElseGet(
                        () -> tables.getCredits().getBasicPersonal().at(expected.remuneration(), tables.getBrackets()));
        WorkingMoney cpp = expected.pensionable()
                .toWorking()
                .minus(rates.proratedBasicExemption())
                .atLeastZero()
                .times(rates.cppBaseRate())
                .min(rates.maximumBaseCpp());
        WorkingMoney ei = expected.insurable()
                .toWorking()
                .times(rates.eiRate())
                .min(rates.maximumEiPremium().toWorking());
        Money employment =
                expected.employment().atLeastZero().min(tables.getCredits().getCanadaEmployment());
        WorkingMoney tax = tables.workingBracketTax(expected.remuneration().atLeastZero())
                .minus(credits.toWorking()
                        .plus(cpp)
                        .plus(ei)
                        .plus(employment.toWorking())
                        .times(tables.getCreditRate()))
                .atLeastZero();
        return Determination.builder()
                .personalCredits(credits)
                .expectedRemuneration(expected.remuneration().toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .expectedTax(tax)
                // Nothing is withheld from a payment s. 100(3) leaves below nil: an amount deducted is never negative.
                .perPay(
                        expected.remuneration().isPositive()
                                ? tax.proRata(payment.atLeastZero(), expected.remuneration())
                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                                : Money.ZERO)
                .build();
    }

    /**
     * What s. 106(1) reads as "all remuneration that may reasonably be expected to be paid by the employer to the
     * employee in respect of that taxation year": what the year has paid before this pay's pay period and the period's
     * earlier payments, each as s. 100(3) left it; this payment; and each later pay period the request gives at this
     * pay period's regular pay in all, without arrears, as s. 100(3) would leave it (this pay's deductions, or the
     * period's regular pay alone's as its own cash bears them; enhanced CPP only from a pay in a month CPP covers); a
     * pay period the request doesn't give isn't paid, as in s. 103(1)'s (the owner, 2026-12-16). A bonus paid on its
     * own takes its pay period's regular pay as that rate. The year's deductions for living in a prescribed zone and a
     * tax services office's letter are taken off whole, not as each pay's share × the pays, which would leave a
     * division's rounding in the year's tax. The pensionable, insurable and employment income the year's tax is worked
     * from are counted the same way, gross, what's been paid as it was paid, and a pay pensionable only in a month CPP
     * covers (CPP Act s. 12(1)).
     */
    private static Expected expected(PayTaxBasis basis, Money bonus) {
        var later = basis.laterPayPeriods();
        var rate = basis.bonusPeriod();
        var bonuses = basis.nonPeriodic();
        var paid = basis.paidInYear();
        var inPeriod = basis.earlierInPeriod();
        // The earlier bonuses as s. 100(3) left them: the enhanced CPP the Regulations deducted from each, not T4127's.
        Money earlier = paid.bonusPayment().plus(inPeriod.bonusPayment());
        Money allBonuses = bonuses.amount().plus(bonuses.toDate());
        // A bonus's non-cash part isn't insurable (SOR/97-33 s. 2(3)(a)), so bears no EI the year's tax credits; the
        // year's earlier bonuses are in what's been paid as they were insurable, none where EI didn't apply to them.
        Money insurableBonus = bonuses.amount().minus(bonuses.nonCashBenefit());
        var laterPays = basis.laterPays();
        Money ordinary = laterPays.ordinary();
        Money laterPay = laterPays
                .findDeducted()
                .map(d -> ordinary.minus(d.registeredPlanContributions())
                        .minus(d.unionDues())
                        .minus(d.supportPayments()))
                .orElseGet(() -> beforeYearsDeductions(rate, ordinary, Money.ZERO));
        Money laterPayOutsideCpp = laterPays
                .findDeductedOutsideCpp()
                .map(d -> ordinary.minus(d.registeredPlanContributions())
                        .minus(d.unionDues())
                        .minus(d.supportPayments()))
                .orElse(laterPay);
        Money laterEnhancedCpp = laterPays
                .findCoveredEnhancedCpp()
                .or(() -> laterPays.findDeducted().map(PayTaxBasis.LaterPays.Deducted::enhancedCpp))
                .orElseGet(rate::prescribedEnhancedCppWithoutArrears);
        Money employment = paid.remuneration()
                .plus(inPeriod.remuneration())
                .plus(basis.grossPay())
                .plus(ordinary.times(later.all()))
                .plus(allBonuses);
        Money pensionable = paid.pensionable()
                .plus(inPeriod.pensionable())
                .plus(basis.pensionablePay())
                .plus(ordinary.times(later.contributing()));
        return Expected.builder()
                .remuneration(paid.payment()
                        .plus(inPeriod.payment())
                        .plus(beforeYearsDeductions(basis, basis.grossPay(), basis.prescribedEnhancedCpp()))
                        .plus(laterPay.times(later.contributing()))
                        .plus(laterPayOutsideCpp.times(later.all() - later.contributing()))
                        .minus(laterEnhancedCpp.times(later.contributing()))
                        .minus(basis.northernResidentsDeduction())
                        .plus(bonus)
                        .plus(earlier)
                        .toWorking()
                        .minus(basis.authorizedDeductions()))
                .pensionable(pensionable)
                .insurable(paid.insurable()
                        .plus(inPeriod.insurable())
                        .plus(basis.insurablePay())
                        .plus(laterPays.insurable().times(later.all()))
                        .plus(insurableBonus))
                .employment(employment)
                .build();
    }

    /**
     * @param personalCredits s. 102(1)(d)'s mid-point; under s. 106(1), the credits its expected tax takes
     * @param notionalTax     s. 102(1)(e)'s, with (c)'s remuneration it's on; nil under s. 106(1)
     * @param expectedTax     s. 106(1)'s tax reasonably expected for the year, on the remuneration expected; nil under
     *     s. 102(1)
     * @param bonusPayment    the bonus as s. 100(3) leaves it, for s. 103(1)'s flat rate
     */
    @Builder(toBuilder = true)
    record Withholding(
            Money personalCredits,
            Money notionalRemuneration,
            WorkingMoney notionalTax,
            Money expectedRemuneration,
            WorkingMoney expectedTax,
            Money perPay,
            Money bonus,
            Money bonusPayment) {

        Withholding {
            requireNonNull(personalCredits);
            requireNonNull(notionalRemuneration);
            requireNonNull(notionalTax);
            requireNonNull(expectedRemuneration);
            requireNonNull(expectedTax);
            requireNonNull(perPay);
            requireNonNull(bonus);
            requireNonNull(bonusPayment);
        }
    }

    /**
     * One payment's deduction: s. 102(1)'s figures or s. 106(1)'s, the other rule's nil.
     */
    @Builder(toBuilder = true)
    private record Determination(
            Money personalCredits,
            Money notionalRemuneration,
            WorkingMoney notionalTax,
            Money expectedRemuneration,
            WorkingMoney expectedTax,
            Money perPay) {

        private Determination {
            requireNonNull(personalCredits);
            requireNonNull(notionalRemuneration);
            requireNonNull(notionalTax);
            requireNonNull(expectedRemuneration);
            requireNonNull(expectedTax);
            requireNonNull(perPay);
        }

        /** Nothing determined until a rule's figures are given. */
        static DeterminationBuilder builder() {
            return new DeterminationBuilder()
                    .notionalRemuneration(Money.ZERO)
                    .notionalTax(WorkingMoney.ZERO)
                    .expectedRemuneration(Money.ZERO)
                    .expectedTax(WorkingMoney.ZERO)
                    .perPay(Money.ZERO);
        }
    }

    @Builder(toBuilder = true)
    private record Expected(WorkingMoney remuneration, Money pensionable, Money insurable, Money employment) {

        private Expected {
            requireNonNull(remuneration);
            requireNonNull(pensionable);
            requireNonNull(insurable);
            requireNonNull(employment);
        }
    }
}
