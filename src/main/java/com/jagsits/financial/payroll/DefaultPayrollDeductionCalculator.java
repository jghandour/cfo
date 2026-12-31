package com.jagsits.financial.payroll;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultPayrollDeductionCalculator implements PayrollDeductionCalculator {

    private final TablesByYear tablesUsed = new TablesByYear();

    private final ContributionTables tables;

    @Override
    public PayrollDeductions deductions(
            Year year, int age, boolean stopped, Money employment, Money insurable, InflationIndex wages) {
        var cpp = tables.cpp().forYear(year, wages);
        boolean contributes = !stopped && cpp.contributesAt(age);
        return deductions(year, employment, contributes ? Factor.ONE : Factor.ZERO, insurable, wages);
    }

    @Override
    public PayrollDeductions deductions(
            Year year, Money pensionable, Factor contributoryFactor, Money insurable, InflationIndex wages) {
        // The basic exemption prorated as the maximums are (CPP Act s. 19(a) to (c)), as Schedule 8 Part 2 has the
        // filer copy it from its table (line E), to the cent.
        Money exemption = cents(tables.cpp()
                .forYear(year, wages)
                .getBasicExemption()
                .toWorking()
                .times(contributoryFactor));
        return deductions(year, pensionable, contributoryFactor, exemption, insurable, wages);
    }

    @Override
    public PayrollDeductions deductions(
            Year year,
            Money pensionable,
            Factor contributoryFactor,
            Money basicExemption,
            Money insurable,
            InflationIndex wages) {
        var cpp = tables.cpp().forYear(year, wages);
        var ei = tables.ei().forYear(year, wages);
        var contributions = PayrollDeductions.CppContributions.NONE;
        Money pensionableEarnings = Money.ZERO;
        if (contributoryFactor.compareTo(Factor.ZERO) > 0) {
            // The person's maximum pensionable earnings (CPP Act ss. 17, 17.1), prorated as Schedule 8 Part 2 has the
            // filer copy them from its table (lines B and D), to the cent.
            WorkingMoney ympe =
                    cents(cpp.getYmpe().toWorking().times(contributoryFactor)).toWorking();
            WorkingMoney yampe =
                    cents(cpp.getYampe().toWorking().times(contributoryFactor)).toWorking();
            WorkingMoney exemption = basicExemption.toWorking();
            // T4 box 26, in dollars and cents (RC4120): at its cap the prorated YAMPE.
            pensionableEarnings = pensionable.min(cents(yampe));
            WorkingMoney base =
                    pensionable.toWorking().min(ympe).minus(exemption).atLeastZero();
            // Each part as Schedule 8 and the T4 write it (lines 30800 and 22215, boxes 16 and 16A), to the cent, half
            // up: a part year's prorated maximums leave fractions of a cent.
            contributions = PayrollDeductions.CppContributions.builder()
                    .base(cents(base.times(cpp.getEmployeeRates().getBaseRate())))
                    .firstAdditional(cents(base.times(cpp.getEmployeeRates().getFirstAdditionalRate())))
                    .secondAdditional(cents(pensionable
                            .toWorking()
                            .min(yampe)
                            .minus(ympe)
                            .atLeastZero()
                            .times(cpp.getEmployeeRates().getSecondAdditionalRate())))
                    .build();
        }
        Money insurableEarnings = insurable.min(ei.getMaxInsurableEarnings());
        Money eiPremiums = cents(insurableEarnings.toWorking().times(ei.getEmployeeRate()));
        return PayrollDeductions.builder()
                .cpp(contributions)
                .eiPremiums(eiPremiums)
                .employerCpp(cents(contributions.total().toWorking().times(cpp.getEmployerFactor())))
                .employerEi(cents(eiPremiums.toWorking().times(ei.getEmployerFactor())))
                .pensionableEarnings(pensionableEarnings)
                .insurableEarnings(insurableEarnings)
                .tables(tables.cpp().used(year).plus(tables.ei().used(year)))
                .build();
    }

    @Override
    public Money basicExemptionInPensionYear(
            Year year, Contributor contributor, YearMonth firstPayment, Money contributory, InflationIndex wages) {
        return basicExemptionInPensionYear(year, contributor, true, firstPayment, contributory, wages);
    }

    @Override
    public Money basicExemptionInPensionYear(
            Year year,
            Contributor contributor,
            boolean hasEmploymentIncome,
            YearMonth firstPayment,
            Money contributory,
            InflationIndex wages) {
        var cpp = tables.cpp().forYear(year, wages);
        int before = Math.max(
                0,
                firstPayment.getMonthValue() - 1 - contributor.disabledMonths().size());
        // Payable to the month of death (s. 68), whose later months (II) subtracts again: the text's oddity, kept.
        int lastPaid = contributor
                .findDateOfDeath()
                .filter(death -> Year.from(death).equals(year))
                .map(LocalDate::getMonthValue)
                .orElse(12);
        int payable = Math.max(0, lastPaid - firstPayment.getMonthValue() + 1);
        int increasing = Math.max(
                0,
                payable
                        - contributoryPeriod(year, contributor, hasEmploymentIncome, wages)
                                .monthsAfter(year));
        Money exemption = prorated(cpp.getBasicExemption(), before);
        Money maximum = prorated(cpp.getYmpe(), before);
        if (!contributory.isGreaterThan(maximum)) {
            return exemption;
        }
        return exemption.plus(prorated(cpp.getBasicExemption(), increasing).min(contributory.minus(maximum)));
    }

    @Override
    public boolean coversPartOfYearAt(Year year, int age) {
        return tables.coversPartOfYearAt(year, age);
    }

    @Override
    public int contributoryMonths(Year year, Contributor contributor) {
        return contributoryPeriod(year, contributor, InflationIndex.of(year, Rate.ZERO))
                .maximumMonths(year);
    }

    @Override
    public Money pensionableSelfEmploymentEarnings(
            Year year,
            Contributor contributor,
            boolean hasEmploymentIncome,
            Money selfEmployedEarnings,
            InflationIndex wages) {
        return prorated(
                selfEmployedEarnings,
                contributoryPeriod(year, contributor, hasEmploymentIncome, wages)
                        .selfEmployedMonths(year));
    }

    @Override
    public ReturnContributions onReturn(
            Year year, PayrollDeductions required, Deducted deducted, InflationIndex wages) {
        var cpp = tables.cpp().forYear(year, wages);
        var part3 = part3(cpp, required.cpp(), deducted);
        var claimed = ReturnContributions.builder();
        if (part3.l24().isGreaterThan(Money.ZERO)) {
            claimed.baseCpp(required.cpp().base())
                    .enhancedCpp(
                            required.cpp().firstAdditional().plus(required.cpp().secondAdditional()))
                    .cppOverpayment(part3.l24());
        } else {
            reallocateEmploymentCpp(part3, required.cpp(), deducted, claimed);
            claimed.cppOverpayment(Money.ZERO);
        }
        return withEiOnReturn(year, required, deducted, wages, claimed).build();
    }

    @Override
    public ReturnContributions onReturn(
            Year year, Contributor contributor, List<T4Earnings> slips, InflationIndex wages) {
        return onReturn(year, contributor, slips, Money.ZERO, BasicExemptions.NONE, wages);
    }

    @Override
    public ReturnContributions onReturn(
            Year year,
            Contributor contributor,
            List<T4Earnings> slips,
            Money selfEmployedEarnings,
            InflationIndex wages) {
        return onReturn(year, contributor, slips, selfEmployedEarnings, BasicExemptions.NONE, wages);
    }

    @Override
    public ReturnContributions onReturn(
            Year year,
            Contributor contributor,
            List<T4Earnings> slips,
            Money selfEmployedEarnings,
            @Nullable Money basicExemption,
            InflationIndex wages) {
        return onReturn(year, contributor, slips, selfEmployedEarnings, BasicExemptions.of(basicExemption), wages);
    }

    @Override
    public ReturnContributions onReturn(
            Year year,
            Contributor contributor,
            List<T4Earnings> slips,
            Money selfEmployedEarnings,
            BasicExemptions basicExemptions,
            InflationIndex wages) {
        var cpp = tables.cpp().forYear(year, wages);
        Money totalPensionable =
                slips.stream().map(T4Earnings::pensionableEarnings).collect(Money.summing());
        Money totalInsurable = slips.stream().map(T4Earnings::insurableEarnings).collect(Money.summing());
        Deducted deducted = slips.stream().map(T4Earnings::deducted).reduce(Deducted.NONE, Deducted::plus);
        boolean hasEmployment = totalPensionable.isPositive();
        var period = contributoryPeriod(year, contributor, hasEmployment, wages);
        int maxMonths = period.maximumMonths(year);
        Money exemption =
                basicExemptions.combined() != null ? basicExemptions.combined() : maximumBasicExemption(cpp, maxMonths);
        Money salaryExemption = basicExemptions.employer() != null ? basicExemptions.employer() : exemption;
        var required = deductions(year, totalPensionable, period.factor(year), salaryExemption, totalInsurable, wages);
        if (!selfEmployedEarnings.isPositive()) {
            return onReturn(year, required, deducted, wages);
        }
        Money contributorySe = prorated(selfEmployedEarnings, period.selfEmployedMonths(year));
        if (!contributorySe.isPositive()) {
            return onReturn(year, required, deducted, wages);
        }
        Money b = maximumPensionableEarnings(cpp, maxMonths);
        Money d = additionalMaximumPensionableEarnings(cpp, maxMonths);
        Money c = maximumSecondAdditionalEarnings(d, b);
        var seRates = cpp.selfEmployedRates();
        boolean hasEmploymentOrDeducted = hasEmployment
                || deducted.cpp().isPositive()
                || deducted.secondAdditionalCpp().isPositive();
        if (!hasEmploymentOrDeducted) {
            // Schedule 8 Part 4: contributions on self-employment income only (CPP Act s. 10).
            Money l4 = d.min(contributorySe);
            Money l6 = l4.minus(b).atLeastZero();
            Money l7 = l4.minus(l6).atLeastZero();
            Money l9 = l7.minus(exemption).atLeastZero();
            Money l10 = cents(l9.toWorking().times(seRates.getBaseRate()));
            Money l11 = cents(l9.toWorking().times(seRates.getFirstAdditionalRate()));
            Money l12 = cents(l6.toWorking().times(seRates.getSecondAdditionalRate()));
            Money l13 = part4EnhancedSelfEmployed(l11, l12);
            Money l14 = l10.plus(l13);
            Money l15 = half(l10);
            Money l17 = l15.plus(l13);
            var claimed = ReturnContributions.builder()
                    .baseCpp(Money.ZERO)
                    .enhancedCpp(Money.ZERO)
                    .cppOverpayment(Money.ZERO)
                    // ITA s. 118.7 B(c): what the contribution "exceeds ... the amount deductible under paragraph
                    // 60(e)" by, so the cent of an odd half is the deduction's, never both's.
                    .selfEmployedBaseCpp(l10.minus(l15))
                    .selfEmployedDeduction(l17)
                    .selfEmployedPayable(l14)
                    .selfEmployedRequired(PayrollDeductions.CppContributions.builder()
                            .base(l10)
                            .firstAdditional(l11)
                            .secondAdditional(l12)
                            .build());
            return withEiOnReturn(year, required, deducted, wages, claimed).build();
        }
        // Schedule 8 Part 5: contributions on self-employment income when you also have employment income.
        var part3 = part3(cpp, required.cpp(), deducted);
        Money l7 = deducted.cpp().minus(part3.l20().atLeastZero());
        Money l9 = part3.l20().isLessThan(Money.ZERO) && part3.l23().isGreaterThan(Money.ZERO)
                ? part3.l23().min(part3.l20().negate())
                : Money.ZERO;
        Money l10 = l7.plus(l9);
        Money l13 = deducted.secondAdditionalCpp().minus(part3.l23().atLeastZero());
        Money l15 = part3.l20().isGreaterThan(Money.ZERO) && part3.l23().isLessThan(Money.ZERO)
                ? part3.l20().min(part3.l23().negate())
                : Money.ZERO;
        Money l16 = l13.plus(l15);
        Money l19 = b.minus(exemption).atLeastZero();
        var empRates = cpp.getEmployeeRates();
        Rate combinedEmployeeRate = empRates.getBaseRate().plus(empRates.getFirstAdditionalRate());
        // CPP Act s. 15(1): salary on which contributions were made is deducted divided by the employee rate.
        Money l20 = cents(l10.toWorking().dividedBy(combinedEmployeeRate));
        Money l21 = l19.minus(l20).atLeastZero();
        // s. 10(1)(a)(i), (b): contributory self-employed earnings less the basic exemption the employers didn't
        // deduct, up to the remaining maximum contributory earnings (lines 21, 22, 25, 29, 30).
        Money employerDeducted = totalPensionable.min(salaryExemption);
        Money l25 = exemption.minus(employerDeducted).atLeastZero();
        Money l30 = contributorySe.minus(l25).min(l21).atLeastZero();
        // CPP Act s. 10(1.2): the contributory self-employed earnings, "not exceeding the individual's additional
        // maximum pensionable earnings", over the maximum pensionable earnings, "minus ... salary and wages, if any, on
        // which a second additional contribution has been made". Schedule 8 Part 5's lines 31 to 42 measure the band
        // the salary and the earnings reach together instead (docs/model/payroll.md, Readings).
        Money l35 = cents(l16.toWorking().dividedBy(empRates.getSecondAdditionalRate()));
        Money l42 = contributorySe.minus(b).atLeastZero().min(c).minus(l35).atLeastZero();
        if (!l30.isPositive() && !l42.isPositive()) {
            return onReturn(year, required, deducted, wages);
        }
        Money l43 = cents(l30.toWorking().times(seRates.getBaseRate()));
        Money l44 = cents(l30.toWorking().times(seRates.getFirstAdditionalRate()));
        Money l45 = cents(l42.toWorking().times(seRates.getSecondAdditionalRate()));
        Money l46 = l44.plus(l45);
        Money l47 = l43.plus(l46);
        Money l48 = part3.l24().atLeastZero().times(2);
        Money l49 = l47.minus(l48);
        Money payable = l49.atLeastZero();
        Money overpayment = l49.isLessThan(Money.ZERO) ? half(l49.negate()) : Money.ZERO;
        var claimed = ReturnContributions.builder();
        reallocateEmploymentCpp(part3, required.cpp(), deducted, claimed);
        Money l70 = half(l43);
        Money l71 = half(l44);
        Money l72 = l70.plus(l71);
        Money l73 = part3.l24().atLeastZero();
        Money l74 = l72.minus(l73);
        Money a = l72.min(l73);
        Money l75 = cents(a.toWorking().times(cpp.getActualBaseContributionShare()));
        Money l77 = a.minus(l75);
        Money l80 = l70.minus(l75);
        Money l84 = half(l45);
        Money l86 = l74.isLessThan(Money.ZERO) ? l74.negate() : Money.ZERO;
        // Line 88, ITA s. 60(e): (i) half the s. 10(1) contribution (line 80), (ii) the s. 10(1.1) and (1.2)
        // contributions whole. The form adds each as two rounded halves (lines 81 and 83, 84 and 87), a cent over the
        // Act's on an odd cent: lines 81 and 84 are kept at the cent as the form writes them, and the other halves are
        // what's left of the whole (line 44 less line 71, line 45 less line 84), the employment overpayment taken from
        // them as the form takes it (line 83 less line 77; line 87 less line 86, at least nil): a convention
        // (docs/model/conventions.md, A form's precision).
        Money l83 = l44.minus(l71).minus(l77);
        Money l87 = l45.minus(l84).minus(l86).atLeastZero();
        Money l88 = l80.plus(l71).plus(l83).plus(l84).plus(l87);
        claimed.cppOverpayment(overpayment)
                // ITA s. 118.7 B(c): the base contribution less the half s. 60(e)(i) deducts of it (line 70).
                .selfEmployedBaseCpp(l43.minus(l70))
                .selfEmployedDeduction(l88)
                .selfEmployedPayable(payable)
                .selfEmployedRequired(PayrollDeductions.CppContributions.builder()
                        .base(l43)
                        .firstAdditional(l44)
                        .secondAdditional(l45)
                        .build());
        return withEiOnReturn(year, required, deducted, wages, claimed).build();
    }

    @FormLine(
            form = Form.T1_SCHEDULE_8,
            line = "B",
            name = "Your maximum pensionable earnings",
            precision = Precision.CENTS)
    private static Money maximumPensionableEarnings(ContributionTables.Cpp cpp, int maxMonths) {
        return prorated(cpp.getYmpe(), maxMonths);
    }

    @FormLine(
            form = Form.T1_SCHEDULE_8,
            line = "C",
            name = "Your maximum amount subject to second additional contributions",
            precision = Precision.CENTS)
    private static Money maximumSecondAdditionalEarnings(Money d, Money b) {
        return d.minus(b).atLeastZero();
    }

    @FormLine(
            form = Form.T1_SCHEDULE_8,
            line = "D",
            name = "Your additional maximum pensionable earnings",
            precision = Precision.CENTS)
    private static Money additionalMaximumPensionableEarnings(ContributionTables.Cpp cpp, int maxMonths) {
        return prorated(cpp.getYampe(), maxMonths);
    }

    @FormLine(form = Form.T1_SCHEDULE_8, line = "E", name = "Your maximum basic exemption", precision = Precision.CENTS)
    private static Money maximumBasicExemption(ContributionTables.Cpp cpp, int maxMonths) {
        return prorated(cpp.getBasicExemption(), maxMonths);
    }

    @FormLine(
            form = Form.T1_SCHEDULE_8,
            line = "Part 4 line 16",
            name = "Amount from line 13",
            precision = Precision.CENTS)
    private static Money part4EnhancedSelfEmployed(Money l11, Money l12) {
        return l11.plus(l12);
    }

    /** Schedule 8 Part 3 intermediates: actual split (lines 9, 10) and each part's excess (lines 16, 19, 20, 23, 24). */
    @Builder
    private record Part3(
            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "9",
                    name = "Actual base contributions on CPP pensionable earnings",
                    precision = Precision.CENTS)
            Money base,

            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "10",
                    name = "Actual first additional contributions on CPP pensionable earnings",
                    precision = Precision.CENTS)
            Money first,

            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "16",
                    name = "Line 14 minus line 15",
                    precision = Precision.CENTS)
            Money l16,

            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "19",
                    name = "Line 17 minus line 18",
                    precision = Precision.CENTS)
            Money l19,

            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "20",
                    name = "Line 16 plus line 19",
                    precision = Precision.CENTS)
            Money l20,

            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "23",
                    name = "Line 21 minus line 22",
                    precision = Precision.CENTS)
            Money l23,

            @FormLine(
                    form = Form.T1_SCHEDULE_8,
                    line = "24",
                    name = "Line 20 plus line 23",
                    precision = Precision.CENTS)
            Money l24) {}

    private static Part3 part3(ContributionTables.Cpp cpp, PayrollDeductions.CppContributions req, Deducted deducted) {
        Money base = cents(deducted.cpp().toWorking().times(cpp.getActualBaseContributionShare()));
        Money first = deducted.cpp().minus(base);
        Money l16 = base.minus(req.base());
        Money l19 = first.minus(req.firstAdditional());
        Money l20 = l16.plus(l19);
        Money l23 = deducted.secondAdditionalCpp().minus(req.secondAdditional());
        Money l24 = l20.plus(l23);
        return Part3.builder()
                .base(base)
                .first(first)
                .l16(l16)
                .l19(l19)
                .l20(l20)
                .l23(l23)
                .l24(l24)
                .build();
    }

    /** Schedule 8 Part 3b (lines 30 to 48) and Part 5 (lines 51 to 69): each shortfall made up from another's excess. */
    private static void reallocateEmploymentCpp(
            Part3 part3,
            PayrollDeductions.CppContributions req,
            Deducted deducted,
            ReturnContributions.ReturnContributionsBuilder claimed) {
        Money l35 = Money.ZERO;
        Money baseClaimed = req.base();
        if (part3.l16().isLessThan(Money.ZERO)) {
            Money l31 = part3.l16().negate();
            Money l32 = part3.l19().isGreaterThan(Money.ZERO) ? part3.l19().min(l31) : Money.ZERO;
            Money l33 = l31.minus(l32);
            l35 = part3.l23().isGreaterThan(Money.ZERO) && l33.isGreaterThan(Money.ZERO)
                    ? part3.l23().min(l33)
                    : Money.ZERO;
            baseClaimed = part3.base().plus(l32).plus(l35);
        }
        Money firstClaimed = req.firstAdditional();
        if (part3.l19().isLessThan(Money.ZERO)) {
            Money l38 = part3.l19().negate();
            Money l39 = part3.l16().isGreaterThan(Money.ZERO) ? part3.l16().min(l38) : Money.ZERO;
            Money l40 = l38.minus(l39);
            Money l42 = part3.l23().isGreaterThan(Money.ZERO) && l40.isGreaterThan(Money.ZERO)
                    ? l40.min(part3.l23().minus(l35))
                    : Money.ZERO;
            firstClaimed = part3.first().plus(l39).plus(l42);
        }
        Money secondClaimed = req.secondAdditional();
        if (part3.l23().isLessThan(Money.ZERO)) {
            Money l46 = part3.l20().isGreaterThan(Money.ZERO)
                    ? part3.l20().min(part3.l23().negate())
                    : Money.ZERO;
            secondClaimed = deducted.secondAdditionalCpp().plus(l46);
        }
        claimed.baseCpp(baseClaimed).enhancedCpp(firstClaimed.plus(secondClaimed));
    }

    /** T2204 (EI Act s. 96, ITA s. 118.7(a)) lines onto {@code claimed}. */
    private ReturnContributions.ReturnContributionsBuilder withEiOnReturn(
            Year year,
            PayrollDeductions required,
            Deducted deducted,
            InflationIndex wages,
            ReturnContributions.ReturnContributionsBuilder claimed) {
        var ei = tables.ei().forYear(year, wages);
        // T2204: insurable earnings at or under the refund threshold have every premium refunded (note 1: line 1 is
        // nil).
        Money insurable = required.insurableEarnings().isGreaterThan(ei.getPremiumsRefundedEarnings())
                ? required.insurableEarnings()
                : Money.ZERO;
        Money paid = deducted.eiPremiums();
        Money l7 = insurable.minus(ei.getPremiumsRefundedEarnings()).atLeastZero();
        Money l8 = paid.minus(l7).atLeastZero();
        Money l12 = insurable.isPositive() ? required.eiPremiums() : Money.ZERO;
        Money l13 = paid.minus(l12).atLeastZero();
        // T2204 line 15 refunds only more than the minimum, but the Act floors only s. 96(5)'s part (line 8 above the
        // premium-refund earnings): the premiums past those required (s. 96(1), (3), line 13) and all of them on
        // earnings at or under it (s. 96(4)) are refunded to the cent.
        Money s965 = insurable.isPositive() && !l8.isGreaterThan(ei.getOverpaymentRefundedOver()) ? Money.ZERO : l8;
        Money overpayment = paid.min(s965.max(l13));
        // ITA s. 118.7(a) credits the employee's premiums payable (EI Act s. 67) not refunded under s. 96, so when
        // s. 96(5)'s $1 threshold denies the refund, the full deducted premium up to line 12 stays claimed (T2204
        // line 16's shortcut min(line 7, line 9, line 12) assumes line 8 was refunded).
        Money eiClaimed = paid.minus(overpayment);
        // Line 31200 is on the premium "payable" (ITA s. 118.7(a)): what the pays deducted as T2204 claims it, and what
        // they required but couldn't deduct, at most the premium the insurable earnings require (EI Act s. 67: "a
        // premium equal to the employee's insurable earnings multiplied by the premium rate", within the year's
        // maximum; T2204 line 10); the refunds count only what was deducted (s. 96: "amounts deducted as required").
        Money payable = eiClaimed.plus(deducted.eiPremiumsNotDeducted()).min(required.eiPremiums());
        return claimed.eiPremiums(payable)
                .eiOverpayment(overpayment)
                .eiNotRefunded(paid.minus(eiClaimed).minus(overpayment));
    }

    /**
     * By the birth date, ended by the death or an election to stop, or resumed after the election's revocation, less the
     * months a disability excludes.
     */
    private ContributoryPeriod contributoryPeriod(Year year, Contributor contributor, InflationIndex wages) {
        return contributoryPeriod(year, contributor, true, wages);
    }

    private ContributoryPeriod contributoryPeriod(
            Year year, Contributor contributor, boolean hasEmploymentIncome, InflationIndex wages) {
        var byAge = ContributoryPeriod.of(contributor.birthDate(), tables.cpp().forYear(year, wages));
        var lived = contributor.findDateOfDeath().map(byAge::endedBy).orElse(byAge);
        var withElection = contributor
                .findElectionRevoked()
                .map(hasEmploymentIncome ? lived::revokedIn : lived::selfEmployedRevokedIn)
                .or(() -> contributor
                        .findElectedToStop()
                        .map(hasEmploymentIncome ? lived::electedToStopIn : lived::selfEmployedElectedToStopIn))
                .orElse(lived);
        return withElection.excludedByDisabilityIn(year, contributor.disabledMonths());
    }

    private static Money half(Money amount) {
        return cents(amount.toWorking().dividedBy(2));
    }

    /** A year's amount × months / 12, to the cent as Schedule 8 Part 2's table writes it. */
    private static Money prorated(Money amount, int months) {
        return cents(amount.toWorking().times(Factor.of(months).dividedBy(Factor.of(12))));
    }

    /** Half up to the cent, as a contribution, premium or line is written. */
    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(year, y -> tables.cpp().used(y).plus(tables.ei().used(y)));
    }
}
