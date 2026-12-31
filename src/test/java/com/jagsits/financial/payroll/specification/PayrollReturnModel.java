package com.jagsits.financial.payroll.specification;

import static com.jagsits.financial.payroll.specification.PayrollLaw.FIRST_ADDITIONAL_RATE;
import static com.jagsits.financial.payroll.specification.PayrollLaw.SECOND_ADDITIONAL_RATE;
import static com.jagsits.financial.payroll.specification.PayrollLaw.YEARS_BASIC_EXEMPTION;
import static com.jagsits.financial.payroll.specification.PayrollModel.cents;

import com.jagsits.financial.payroll.specification.PayrollModel.Tables;
import com.jagsits.financial.payroll.specification.PayrollYearModel.T4;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The employee's return with the year's T4 as their only income (PayrollCalculator.EmploymentReturn), written from the
 * forms and the Acts: the T1 (5006-R E (25)) steps 2 to 6, ON428 (5006-C E (25)), Schedule 8 (5000-S8 E (25)) Part 3
 * and T2204 E (25), as stored in src/test/resources/forms (read 2026-11-20); the Income Tax Act ss. 8(1)(i)(iv), (m),
 * 60(b), (e.1), 117(2), 117.1, 118(1)(c), (1.1), (10), 118.7; the CPP Act s. 38(1) and the EI Act s. 96; the Taxation
 * Act, 2007 ss. 6, 9, 16, 20, 21.1 and 23, as stored in src/test/resources/law. Each line is written in dollars and
 * cents, as the forms have it, from the law's figure for it.
 *
 * <p>What the return holds beyond the T4 is the calculator's convention (the response's EmploymentReturn): no other
 * income, no spouse and no dependant (the TD1ON's dependants are withholding's Y; Taxation Act, 2007 s. 20(3) B and
 * C's are a qualified dependant's eligible individual's, facts the request can't say), the basic personal amounts and
 * the age amounts (ITA s. 118(2), s. 9(8): 65 by the year's end, an age the request gives) the only personal credits,
 * the pays' registered plan contributions (T4127's F and F3 with the year to date's FYTD and F4), support (F2) and
 * union dues (box 44) deducted whole, and the TD1's northern residents deduction (HD) and the deductions a tax services
 * office authorized (F1: lines 21400, 22000, 22900, 20800, with T691's s. 127.52(1) minimum tax and Ontario's s. 19.2
 * additional tax) claimed as given. The employee was resident in Ontario all year and claims the Ontario tax reduction
 * and the LIFT credit.
 */
final class PayrollReturnModel {

    private PayrollReturnModel() {}

    /**
     * Schedule 8 Part 3, line 9: the base share of box 16, the base rate over it and the first additional rate, to six
     * decimals as the form prints it (0.831933 to 2026; from 2027, 4.75 over 5.75, 0.826087).
     */
    private static BigDecimal baseShare(Tables t) {
        return t.actualBaseContributionShare();
    }

    /**
     * The return's facts.
     *
     * @param months Schedule 8 Part 2's line A, the months the year's maximums are prorated by
     * @param registeredPlans the registered plan contributions deducted from the year's pays (lines 20700 and 20800)
     * @param support the support payments deducted from them and the year to date's pays (line 22000)
     * @param northern the TD1's northern residents deduction (HD)
     * @param authorized the deductions a tax services office authorized (F1), by return line
     * @param age the age reached by the year's end
     * @param inflation the year's inflation, each projected year's indexing factor
     */
    @Builder(toBuilder = true)
    record Facts(
            Year year,
            Tables tables,
            int months,
            T4 t4,
            BigDecimal registeredPlans,
            BigDecimal support,
            BigDecimal northern,
            PayrollModel.Authorized authorized,
            int age,
            BigDecimal inflation) {

        Facts {
            authorized = authorized == null ? PayrollModel.Authorized.NONE : authorized;
        }
    }

    /** The response's lines; the rest are the steps' figures. */
    @Builder(toBuilder = true)
    record Return(
            BigDecimal netIncome,
            BigDecimal federalTax,
            BigDecimal ontarioTax,
            BigDecimal totalPayable,
            BigDecimal cppOverpayment,
            BigDecimal eiOverpayment,
            BigDecimal refund,
            BigDecimal balanceOwing) {}

    /** Schedule 8's lines the return reads: 30800, 22215 and 44800. */
    @Builder(toBuilder = true)
    record Schedule8(BigDecimal baseContributions, BigDecimal enhancedDeduction, BigDecimal overpayment) {}

    /** T2204's lines the return reads: 31200 and 45000. */
    @Builder(toBuilder = true)
    record T2204(BigDecimal premiums, BigDecimal overpayment) {}

    /** One employer's T4 slip for {@link #onReturn(SelfEmployedCase)}. */
    @Builder(toBuilder = true)
    record Slip(
            BigDecimal pensionable,
            BigDecimal insurable,
            BigDecimal cpp,
            BigDecimal secondCpp,
            BigDecimal ei,
            BigDecimal eiNotDeducted) {

        Slip {
            eiNotDeducted = eiNotDeducted == null ? BigDecimal.ZERO : eiNotDeducted;
        }

        static SlipBuilder builder() {
            return new SlipBuilder().eiNotDeducted(BigDecimal.ZERO);
        }
    }

    /** A return's CPP and EI inputs with self-employed earnings (CPP Act ss. 10, 13, 14; Schedule 8 Parts 4 and 5). */
    @Builder(toBuilder = true)
    record SelfEmployedCase(
            Year year,
            BigDecimal inflation,
            LocalDate birthDate,
            @Nullable LocalDate dateOfDeath,
            @Nullable YearMonth electedToStop,
            @Nullable YearMonth electionRevoked,
            Set<Integer> disabledMonths,
            List<Slip> slips,
            BigDecimal selfEmployedEarnings) {}

    /** Schedule 8 and T2204 lines returned by {@link #onReturn(SelfEmployedCase)}. */
    @Builder(toBuilder = true)
    record SelfEmployedResult(
            BigDecimal baseCpp,
            BigDecimal enhancedCpp,
            BigDecimal cppOverpayment,
            BigDecimal eiPremiums,
            BigDecimal eiOverpayment,
            BigDecimal selfEmployedBaseCpp,
            BigDecimal selfEmployedDeduction,
            BigDecimal selfEmployedPayable,
            BigDecimal requiredBase,
            BigDecimal requiredFirst,
            BigDecimal requiredSecond) {}

    static Return of(Facts f) {
        T4 t4 = f.t4();
        Schedule8 cpp = schedule8(f.tables(), f.months(), t4);
        T2204 ei = t2204(f.tables(), t4);
        BigDecimal incomeBeforeFloor = t4.box14()
                .subtract(f.registeredPlans())
                .subtract(t4.box44())
                .subtract(f.support())
                .subtract(f.authorized().total())
                .subtract(cpp.enhancedDeduction());
        BigDecimal netIncome = incomeBeforeFloor.max(BigDecimal.ZERO);
        BigDecimal northern = northernResidents(f.year(), f.northern(), netIncome);
        BigDecimal taxableIncome = netIncome.subtract(northern);
        BigDecimal line35000 = federalCreditsAtRate(f, netIncome, cpp, ei);
        BigDecimal regularFederalTax = partA(
                        taxableIncome,
                        f.tables().federalThresholds(),
                        f.tables().federalRates())
                .subtract(line35000)
                .max(BigDecimal.ZERO);
        BigDecimal federalMinimumTax =
                federalMinimumTax(f, incomeBeforeFloor, northern, cpp, line35000, regularFederalTax);
        BigDecimal federalTax = regularFederalTax.add(federalMinimumTax);
        BigDecimal ontarioTax = ontarioTax(f, taxableIncome, netIncome, cpp, ei, federalMinimumTax);
        BigDecimal totalPayable = federalTax.add(ontarioTax);
        BigDecimal totalCredits = t4.box22().add(cpp.overpayment()).add(ei.overpayment());
        BigDecimal owing = totalPayable.subtract(totalCredits);
        return Return.builder()
                .netIncome(netIncome)
                .federalTax(federalTax)
                .ontarioTax(ontarioTax)
                .totalPayable(totalPayable)
                .cppOverpayment(cpp.overpayment())
                .eiOverpayment(ei.overpayment())
                .refund(owing.negate().max(BigDecimal.ZERO))
                .balanceOwing(owing.max(BigDecimal.ZERO))
                .build();
    }

    /** Line 25500 (s. 110.7(1)(b)): the TD1's amount, at most 20% of the income for the year (line 23600). */
    static BigDecimal northernResidents(Year year, BigDecimal claimed, BigDecimal netIncome) {
        BigDecimal share = PayrollLaw.federalTax(year).northernResidentsIncomeRate();
        return claimed.min(cents(share.multiply(netIncome)));
    }

    /**
     * T1 step 5, line 42000: Part A's tax on line 26000 ({@link #partA}) less Part B's credits at the lowest rate: line 30000 (s. 118(1.1) on line 23600), Schedule
     * 8's base contributions (30800), T2204's premiums (31200) and the Canada employment amount (31260, s. 118(10): the
     * lesser of the amount and line 10100). The top-up tax credit (34990) is the credits' base over the first
     * bracket's tax at 3.45%, which these credits never reach.
     */
    static BigDecimal federalCreditsAtRate(Facts f, BigDecimal netIncome, Schedule8 cpp, T2204 ei) {
        Tables t = f.tables();
        BigDecimal credits = PayrollModel.basicPersonalAmount(t, netIncome)
                .add(federalAgeAmount(f, netIncome))
                .add(cpp.baseContributions())
                .add(ei.premiums())
                .add(t.canadaEmploymentAmount().min(f.t4().box14()));
        return cents(t.federalRates().getFirst().multiply(credits));
    }

    /**
     * T691 (ITA ss. 127.5 to 127.531): 50% of union dues, child care expenses, enhanced CPP, northern residents
     * deduction and non-commission employment expenses (s. 127.52(1)(h)(iv), (i)(i), (j)) added back to unfloored
     * taxable income; 20.5% over the fourth bracket's start, less 50% of non-refundable credits.
     */
    static BigDecimal federalMinimumTax(
            Facts f,
            BigDecimal incomeBeforeFloor,
            BigDecimal northern,
            Schedule8 cpp,
            BigDecimal line35000,
            BigDecimal regularFederalTax) {
        var fed = PayrollLaw.federalTax(f.year());
        BigDecimal disallowedSum = f.t4().box44()
                .add(f.authorized().childCare())
                .add(cpp.enhancedDeduction())
                .add(northern)
                .add(f.authorized().nonCommissionEmploymentExpenses());
        BigDecimal line80 = disallowedSum.signum() == 0
                ? BigDecimal.ZERO
                : cents(disallowedSum.multiply(fed.minimumTaxDisallowedShare()));
        BigDecimal adjustedTaxable =
                incomeBeforeFloor.subtract(northern).add(line80).max(BigDecimal.ZERO);
        BigDecimal exemption = f.tables().federalThresholds().get(fed.minimumTaxExemptionBracket() - 2);
        BigDecimal netAdjusted = adjustedTaxable.subtract(exemption).max(BigDecimal.ZERO);
        BigDecimal grossMinimum =
                netAdjusted.signum() == 0 ? BigDecimal.ZERO : cents(netAdjusted.multiply(fed.minimumTaxRate()));
        BigDecimal creditsAllowed = cents(line35000.multiply(fed.minimumTaxCreditsAllowedShare()));
        BigDecimal minimumAmount = grossMinimum.subtract(creditsAllowed).max(BigDecimal.ZERO);
        return minimumAmount.subtract(regularFederalTax).max(BigDecimal.ZERO);
    }

    /** Line 30100 (s. 118(2)). */
    static BigDecimal federalAgeAmount(Facts f, BigDecimal netIncome) {
        var fed = PayrollLaw.federalTax(f.year());
        return ageAmount(
                f.age(),
                fed.ageFromAge(),
                netIncome,
                f.tables().federalAgeAmount(),
                f.tables().federalAgeThreshold(),
                fed.ageReductionRate());
    }

    /** ON428 line 58080 (s. 9(8)). */
    static BigDecimal ontarioAgeAmount(Facts f, BigDecimal netIncome) {
        var on = PayrollLaw.ontarioTax(f.year());
        return ageAmount(
                f.age(),
                on.ageFromAge(),
                netIncome,
                f.tables().ontarioAgeAmount(),
                f.tables().ontarioAgeThreshold(),
                on.ageReductionRate());
    }

    private static BigDecimal ageAmount(
            int age,
            int fromAge,
            BigDecimal income,
            BigDecimal amount,
            BigDecimal threshold,
            BigDecimal reductionRate) {
        if (age < fromAge) {
            return BigDecimal.ZERO;
        }
        BigDecimal reduction =
                cents(reductionRate.multiply(income.subtract(threshold).max(BigDecimal.ZERO)));
        return amount.subtract(reduction).max(BigDecimal.ZERO);
    }

    /**
     * ON428, line 90: Part A's tax on line 26000 (s. 6(1), its projected years' bands overlapping as PayrollModel's
     * bracketTax reads them), less Part B's credits at 5.05% (s. 9: the basic personal and age amounts, lines 30800 and 31200);
     * the surtax (s. 16, lines 66 and 67); the tax reduction (s. 20, lines 74 to 80: twice the basic reduction less line
     * 73); the LIFT credit (s. 21.1(3.1), line 85); and the health premium (line 89, on line
     * 26000).
     */
    static BigDecimal ontarioTax(
            Facts f,
            BigDecimal taxableIncome,
            BigDecimal netIncome,
            Schedule8 cpp,
            T2204 ei,
            BigDecimal federalMinimumTax) {
        Tables t = f.tables();
        BigDecimal lowest = t.ontarioRates().getFirst();
        BigDecimal line8 = partA(taxableIncome, t.ontarioThresholds(), t.ontarioRates());
        BigDecimal line44 = t.ontarioBasicPersonalAmount()
                .add(ontarioAgeAmount(f, netIncome))
                .add(cpp.baseContributions())
                .add(ei.premiums());
        BigDecimal line53 = line8.subtract(cents(lowest.multiply(line44))).max(BigDecimal.ZERO);
        BigDecimal line68 = surtax(line53, t.surtaxFirst(), t.surtaxFirstRate())
                .add(surtax(line53, t.surtaxSecond(), t.surtaxSecondRate()));
        BigDecimal line72 = BigDecimal.ZERO;
        if (federalMinimumTax.signum() > 0) {
            // Taxation Act, 2007 s. 19.2(3.1) and (4): lowest rate ÷ federal AMT rate, plus the surtax it adds.
            BigDecimal amtRate = PayrollLaw.federalTax(f.year()).minimumTaxRate();
            BigDecimal basicAdditional =
                    cents(federalMinimumTax.multiply(lowest).divide(amtRate, 10, RoundingMode.HALF_EVEN));
            BigDecimal totalSurtax = surtax(line53.add(basicAdditional), t.surtaxFirst(), t.surtaxFirstRate())
                    .add(surtax(line53.add(basicAdditional), t.surtaxSecond(), t.surtaxSecondRate()));
            line72 = basicAdditional.add(totalSurtax.subtract(line68));
        }
        BigDecimal line73 = line53.add(line68).add(line72);
        // s. 20(9)(a) and s. 21.1(2)(d): no Ontario tax reduction or LIFT when federal minimum tax applies.
        BigDecimal line81 = federalMinimumTax.signum() > 0
                ? line73
                : line73.subtract(taxReduction(t, line73)).max(BigDecimal.ZERO);
        BigDecimal line86 = federalMinimumTax.signum() > 0
                ? line81
                : line81.subtract(lift(f.year(), t, f.t4().box14(), netIncome)).max(BigDecimal.ZERO);
        return line86.add(cents(PayrollModel.healthPremium(t, taxableIncome)));
    }

    private static BigDecimal surtax(BigDecimal tax, BigDecimal threshold, BigDecimal rate) {
        return cents(rate.multiply(tax.subtract(threshold).max(BigDecimal.ZERO)));
    }

    /** ON428 lines 74 to 80, no dependant: "0" where line 73 is. */
    private static BigDecimal taxReduction(Tables t, BigDecimal line73) {
        if (line73.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.TWO.multiply(t.reductionBasic()).subtract(line73).max(BigDecimal.ZERO);
    }

    /**
     * s. 21.1(3.1): (D − E) × F, D the lesser of $875 and the lowest rate × employment income (the amounts included
     * in computing income from employment, box 14 before its deductions), E 5% of the adjusted income (s. 122.6's,
     * line 23600 with no spouse, so the personal adjusted income too) over $32,500, F the Ontario allocation factor (1:
     * all the income is Ontario's).
     */
    static BigDecimal lift(Year year, Tables t, BigDecimal employmentIncome, BigDecimal netIncome) {
        var on = PayrollLaw.ontarioTax(year);
        BigDecimal d = on.liftMaximum().min(cents(t.ontarioRates().getFirst().multiply(employmentIncome)));
        BigDecimal e = cents(on.liftReductionRate()
                .multiply(netIncome.subtract(on.liftThreshold()).max(BigDecimal.ZERO)));
        return d.subtract(e).max(BigDecimal.ZERO);
    }

    /**
     * Schedule 8 Part 3 (CPP Act s. 38(1): what's deducted past the contributions required is refunded): Part 2's
     * prorated maximums and exemption to the cent as its table has them (B, D, E), the required contributions (lines
     * 11, 12, 22) on box 26, the actual ones (lines 9, 10, 21) from boxes 16 and 16A, each part's excess (lines 16, 19,
     * 23); then Part 3a where their total (line 24) is positive (the required base and enhanced contributions claimed,
     * the total refunded), else Part 3b, which claims what was deducted, each part's shortfall made up from another's
     * excess as lines 30 to 47 order it.
     */
    static Schedule8 schedule8(Tables t, int months, T4 t4) {
        BigDecimal b = twelfths(t.ympe(), months);
        BigDecimal d = twelfths(t.yampe(), months);
        BigDecimal e = twelfths(YEARS_BASIC_EXEMPTION, months);
        BigDecimal line2 = d.min(t4.box26());
        BigDecimal line4 = line2.subtract(b).max(BigDecimal.ZERO);
        BigDecimal line7 = line2.subtract(line4).subtract(e).max(BigDecimal.ZERO);
        BigDecimal line9 = cents(t4.box16().multiply(baseShare(t)));
        BigDecimal line10 = t4.box16().subtract(line9);
        BigDecimal line11 = cents(line7.multiply(t.baseRate()));
        BigDecimal line12 = cents(line7.multiply(FIRST_ADDITIONAL_RATE));
        BigDecimal line21 = t4.box16A();
        BigDecimal line22 = cents(line4.multiply(SECOND_ADDITIONAL_RATE));
        BigDecimal line16 = line9.subtract(line11);
        BigDecimal line19 = line10.subtract(line12);
        BigDecimal line20 = line16.add(line19);
        BigDecimal line23 = line21.subtract(line22);
        BigDecimal line24 = line20.add(line23);
        if (line24.signum() > 0) {
            return Schedule8.builder()
                    .baseContributions(line11)
                    .enhancedDeduction(line12.add(line22))
                    .overpayment(line24)
                    .build();
        }
        BigDecimal line35 = BigDecimal.ZERO;
        BigDecimal line36;
        if (line16.signum() >= 0) {
            line36 = line11;
        } else {
            BigDecimal line31 = line16.negate();
            BigDecimal line32 = line19.signum() > 0 ? line19.min(line31) : BigDecimal.ZERO;
            BigDecimal line33 = line31.subtract(line32);
            line35 = line23.signum() > 0 && line33.signum() > 0 ? line23.min(line33) : BigDecimal.ZERO;
            line36 = line9.add(line32).add(line35);
        }
        BigDecimal line43;
        if (line19.signum() >= 0) {
            line43 = line12;
        } else {
            BigDecimal line38 = line19.negate();
            BigDecimal line39 = line16.signum() > 0 ? line16.min(line38) : BigDecimal.ZERO;
            BigDecimal line40 = line38.subtract(line39);
            BigDecimal line42 =
                    line23.signum() > 0 && line40.signum() > 0 ? line40.min(line23.subtract(line35)) : BigDecimal.ZERO;
            line43 = line10.add(line39).add(line42);
        }
        BigDecimal line47;
        if (line23.signum() >= 0) {
            line47 = line22;
        } else {
            BigDecimal line45 = line23.negate();
            BigDecimal line46 = line20.signum() > 0 ? line20.min(line45) : BigDecimal.ZERO;
            line47 = line21.add(line46);
        }
        return Schedule8.builder()
                .baseContributions(line36)
                .enhancedDeduction(line43.add(line47))
                .overpayment(BigDecimal.ZERO)
                .build();
    }

    /**
     * T1 Part A (lines 70 to 76) and ON428 Part A (lines 1 to 8), each line written in dollars and cents: the amount
     * over the column's threshold (line 72) times its rate, to the cent (line 74), plus the tax up to the threshold as
     * the column prints it, to the cent (line 75: "8,319.38" for 2025's 14.5% of $57,375), the column the one whose
     * threshold the amount is "more than". The rate is every band's the threshold is in, as PayrollModel's bracketTax
     * reads Ontario's overlapping bands in projected years.
     */
    static BigDecimal partA(BigDecimal amount, List<BigDecimal> thresholds, List<BigDecimal> rates) {
        BigDecimal from = BigDecimal.ZERO;
        for (BigDecimal threshold : thresholds) {
            if (amount.compareTo(threshold) > 0 && threshold.compareTo(from) > 0) {
                from = threshold;
            }
        }
        BigDecimal rate = BigDecimal.ZERO;
        for (int i = 0; i < rates.size(); i++) {
            BigDecimal low = i == 0 ? BigDecimal.ZERO : thresholds.get(i - 1);
            BigDecimal high = i < thresholds.size() ? thresholds.get(i) : null;
            if (from.compareTo(low) >= 0 && (high == null || from.compareTo(high) < 0)) {
                rate = rate.add(rates.get(i));
            }
        }
        BigDecimal line74 = cents(rate.multiply(amount.subtract(from)));
        return line74.add(cents(PayrollModel.exactTax(from, thresholds, rates)));
    }

    /** Part 2's table: the year's amount × the months ÷ 12, to the cent. */
    private static BigDecimal twelfths(BigDecimal amount, int months) {
        return amount.multiply(BigDecimal.valueOf(months)).divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
    }

    /**
     * T2204 by the EI Act: the overpayment (line 45000) PayrollModel's eiOverpayment works by s. 96(1), (4) and (5)
     * on box 24 and box 18 (T2204's line 15 floors every refund at $1; the Act floors only s. 96(5)'s), and the credit
     * (line 31200, s. 118.7's premium "payable") what's deducted less what's refunded, with the premiums the pays
     * required that the employer paid for want of cash (payable by the employee all the same, EI Act s. 67), at most
     * the premiums the insurable earnings require (line 10). The refunds count only "amounts deducted as required"
     * (s. 95(1), s. 96(4), (5)), box 18's: a premium not deducted from its own pay is none of them, recovered or not.
     */
    static T2204 t2204(Tables t, T4 t4) {
        BigDecimal overpayment = PayrollModel.eiOverpayment(t, t4.box24(), t4.box18());
        BigDecimal required = cents(t4.box24().multiply(t.eiRate())).min(t.maximumPremium());
        return T2204.builder()
                .premiums(
                        t4.box18().add(t4.eiNotDeducted()).subtract(overpayment).min(required))
                .overpayment(overpayment)
                .build();
    }

    /**
     * Independent reference model of {@code PayrollDeductionCalculator.onReturn} with self-employed earnings: CPP Act
     * ss. 2(2), 10, 12, 13, 14, 15, 17, 17.1, 19 and Schedule 8 (5000-S8 E (25)) Parts 3, 4 and 5, plus T2204.
     */
    static SelfEmployedResult onReturn(SelfEmployedCase c) {
        Tables t = PayrollModel.tables(c.year(), c.inflation());
        BigDecimal totalPensionable =
                c.slips().stream().map(Slip::pensionable).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalInsurable = c.slips().stream().map(Slip::insurable).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCpp = c.slips().stream().map(Slip::cpp).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalSecond = c.slips().stream().map(Slip::secondCpp).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalEi = c.slips().stream().map(Slip::ei).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalEiNotDeducted =
                c.slips().stream().map(Slip::eiNotDeducted).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean hasEmployment = totalPensionable.signum() > 0;
        int maxMonths = contributoryMonths(c, hasEmployment, true);
        int seMonths = contributoryMonths(c, hasEmployment, false);
        T4 aggregatedT4 = T4.builder()
                .box14(BigDecimal.ZERO)
                .box16(totalCpp)
                .box16A(totalSecond)
                .box18(totalEi)
                .box22(BigDecimal.ZERO)
                .box24(totalInsurable.min(t.maximumInsurableEarnings()))
                .box26(totalPensionable)
                .box44(BigDecimal.ZERO)
                .eiNotDeducted(totalEiNotDeducted)
                .build();
        T2204 ei = t2204(t, aggregatedT4);
        BigDecimal se =
                c.selfEmployedEarnings().signum() > 0 ? twelfths(c.selfEmployedEarnings(), seMonths) : BigDecimal.ZERO;
        if (se.signum() <= 0) {
            Schedule8 p3 = schedule8(t, maxMonths, aggregatedT4);
            return SelfEmployedResult.builder()
                    .baseCpp(p3.baseContributions())
                    .enhancedCpp(p3.enhancedDeduction())
                    .cppOverpayment(p3.overpayment())
                    .eiPremiums(ei.premiums())
                    .eiOverpayment(ei.overpayment())
                    .selfEmployedBaseCpp(BigDecimal.ZERO)
                    .selfEmployedDeduction(BigDecimal.ZERO)
                    .selfEmployedPayable(BigDecimal.ZERO)
                    .requiredBase(BigDecimal.ZERO)
                    .requiredFirst(BigDecimal.ZERO)
                    .requiredSecond(BigDecimal.ZERO)
                    .build();
        }
        BigDecimal b = twelfths(t.ympe(), maxMonths);
        BigDecimal d = twelfths(t.yampe(), maxMonths);
        BigDecimal e = twelfths(YEARS_BASIC_EXEMPTION, maxMonths);
        BigDecimal seBaseRate = t.baseRate().multiply(BigDecimal.TWO);
        BigDecimal seFirstRate = FIRST_ADDITIONAL_RATE.multiply(BigDecimal.TWO);
        BigDecimal seSecondRate = SECOND_ADDITIONAL_RATE.multiply(BigDecimal.TWO);
        boolean hasEmploymentOrDeducted = hasEmployment || totalCpp.signum() > 0 || totalSecond.signum() > 0;
        if (!hasEmploymentOrDeducted) {
            // Schedule 8 Part 4
            BigDecimal l4 = d.min(se);
            BigDecimal l6 = l4.subtract(b).max(BigDecimal.ZERO);
            BigDecimal l7 = l4.subtract(l6).max(BigDecimal.ZERO);
            BigDecimal l9 = l7.subtract(e).max(BigDecimal.ZERO);
            BigDecimal l10 = cents(l9.multiply(seBaseRate));
            BigDecimal l11 = cents(l9.multiply(seFirstRate));
            BigDecimal l12 = cents(l6.multiply(seSecondRate));
            BigDecimal l13 = l11.add(l12);
            BigDecimal l14 = l10.add(l13);
            BigDecimal l15 = cents(l10.divide(BigDecimal.TWO, 10, RoundingMode.HALF_EVEN));
            BigDecimal l17 = l15.add(l13);
            return SelfEmployedResult.builder()
                    .baseCpp(BigDecimal.ZERO)
                    .enhancedCpp(BigDecimal.ZERO)
                    .cppOverpayment(BigDecimal.ZERO)
                    .eiPremiums(ei.premiums())
                    .eiOverpayment(ei.overpayment())
                    // ITA s. 118.7 B(c): what the contribution exceeds s. 60(e)'s deduction by.
                    .selfEmployedBaseCpp(l10.subtract(l15))
                    .selfEmployedDeduction(l17)
                    .selfEmployedPayable(l14)
                    .requiredBase(l10)
                    .requiredFirst(l11)
                    .requiredSecond(l12)
                    .build();
        }
        // Schedule 8 Part 5
        BigDecimal p3l2 = d.min(totalPensionable);
        BigDecimal p3l4 = p3l2.subtract(b).max(BigDecimal.ZERO);
        BigDecimal p3l7 = p3l2.subtract(p3l4).subtract(e).max(BigDecimal.ZERO);
        BigDecimal p3l9 = cents(totalCpp.multiply(baseShare(t)));
        BigDecimal p3l10 = totalCpp.subtract(p3l9);
        BigDecimal p3l11 = cents(p3l7.multiply(t.baseRate()));
        BigDecimal p3l12 = cents(p3l7.multiply(FIRST_ADDITIONAL_RATE));
        BigDecimal p3l16 = p3l9.subtract(p3l11);
        BigDecimal p3l19 = p3l10.subtract(p3l12);
        BigDecimal p3l20 = p3l16.add(p3l19);
        BigDecimal p3l22 = cents(p3l4.multiply(SECOND_ADDITIONAL_RATE));
        BigDecimal p3l23 = totalSecond.subtract(p3l22);
        BigDecimal p3l24 = p3l20.add(p3l23);
        BigDecimal l7 = totalCpp.subtract(p3l20.max(BigDecimal.ZERO));
        BigDecimal l9 = p3l20.signum() < 0 && p3l23.signum() > 0 ? p3l23.min(p3l20.negate()) : BigDecimal.ZERO;
        BigDecimal l10 = l7.add(l9);
        BigDecimal l13 = totalSecond.subtract(p3l23.max(BigDecimal.ZERO));
        BigDecimal l15 = p3l20.signum() > 0 && p3l23.signum() < 0 ? p3l20.min(p3l23.negate()) : BigDecimal.ZERO;
        BigDecimal l16 = l13.add(l15);
        // s. 10(1), (1.1): the lesser of (a) the earnings less the exemption the employers didn't deduct (the salary's
        // shortfall from it: line 25) and (b) the maximum contributory earnings less the salary contributed on (lines
        // 19 to 21). Lines 22 to 30 come to the same.
        BigDecimal l19 = b.subtract(e).max(BigDecimal.ZERO);
        BigDecimal l20 = l10.divide(t.cppRate(), 2, RoundingMode.HALF_UP);
        BigDecimal l21 = l19.subtract(l20).max(BigDecimal.ZERO);
        BigDecimal l25 = e.subtract(totalPensionable).max(BigDecimal.ZERO);
        BigDecimal l30 = se.subtract(l25).min(l21).max(BigDecimal.ZERO);
        // s. 10(1.2): the earnings alone, to D, over B, less the salary a second additional contribution was made on
        // (line 35: line 16 ÷ 4%). Lines 33 to 42 take the band the salary and the earnings reach together instead.
        BigDecimal l35 = l16.divide(SECOND_ADDITIONAL_RATE, 2, RoundingMode.HALF_UP);
        BigDecimal l42 =
                d.min(se).subtract(b).max(BigDecimal.ZERO).subtract(l35).max(BigDecimal.ZERO);
        if (l30.signum() <= 0 && l42.signum() <= 0) {
            Schedule8 p3 = schedule8(t, maxMonths, aggregatedT4);
            return SelfEmployedResult.builder()
                    .baseCpp(p3.baseContributions())
                    .enhancedCpp(p3.enhancedDeduction())
                    .cppOverpayment(p3.overpayment())
                    .eiPremiums(ei.premiums())
                    .eiOverpayment(ei.overpayment())
                    .selfEmployedBaseCpp(BigDecimal.ZERO)
                    .selfEmployedDeduction(BigDecimal.ZERO)
                    .selfEmployedPayable(BigDecimal.ZERO)
                    .requiredBase(BigDecimal.ZERO)
                    .requiredFirst(BigDecimal.ZERO)
                    .requiredSecond(BigDecimal.ZERO)
                    .build();
        }
        BigDecimal l43 = cents(l30.multiply(seBaseRate));
        BigDecimal l44 = cents(l30.multiply(seFirstRate));
        BigDecimal l45 = cents(l42.multiply(seSecondRate));
        BigDecimal l46 = l44.add(l45);
        BigDecimal l47 = l43.add(l46);
        BigDecimal l48 = p3l24.max(BigDecimal.ZERO).multiply(BigDecimal.TWO);
        BigDecimal l49 = l47.subtract(l48);
        BigDecimal payable = l49.max(BigDecimal.ZERO);
        BigDecimal overpayment = l49.signum() < 0
                ? cents(l49.negate().divide(BigDecimal.TWO, 10, RoundingMode.HALF_EVEN))
                : BigDecimal.ZERO;
        // Lines 51 to 69: identical to Part 3b reallocation
        BigDecimal l56 = BigDecimal.ZERO;
        BigDecimal baseClaimed;
        if (p3l16.signum() >= 0) {
            baseClaimed = p3l11;
        } else {
            BigDecimal l52 = p3l16.negate();
            BigDecimal l53 = p3l19.signum() > 0 ? p3l19.min(l52) : BigDecimal.ZERO;
            BigDecimal l54 = l52.subtract(l53);
            l56 = p3l23.signum() > 0 && l54.signum() > 0 ? p3l23.min(l54) : BigDecimal.ZERO;
            baseClaimed = p3l9.add(l53).add(l56);
        }
        BigDecimal firstClaimed;
        if (p3l19.signum() >= 0) {
            firstClaimed = p3l12;
        } else {
            BigDecimal l59 = p3l19.negate();
            BigDecimal l60 = p3l16.signum() > 0 ? p3l16.min(l59) : BigDecimal.ZERO;
            BigDecimal l61 = l59.subtract(l60);
            BigDecimal l63 = p3l23.signum() > 0 && l61.signum() > 0 ? l61.min(p3l23.subtract(l56)) : BigDecimal.ZERO;
            firstClaimed = p3l10.add(l60).add(l63);
        }
        BigDecimal secondClaimed;
        if (p3l23.signum() >= 0) {
            secondClaimed = p3l22;
        } else {
            BigDecimal l66 = p3l23.negate();
            BigDecimal l67 = p3l20.signum() > 0 ? p3l20.min(l66) : BigDecimal.ZERO;
            secondClaimed = totalSecond.add(l67);
        }
        // Lines 70 to 88
        BigDecimal l70 = cents(l43.divide(BigDecimal.TWO, 10, RoundingMode.HALF_EVEN));
        BigDecimal l71 = cents(l44.divide(BigDecimal.TWO, 10, RoundingMode.HALF_EVEN));
        BigDecimal l72 = l70.add(l71);
        BigDecimal l73 = p3l24.max(BigDecimal.ZERO);
        BigDecimal l74 = l72.subtract(l73);
        BigDecimal a = l72.min(l73);
        BigDecimal l75 = cents(a.multiply(baseShare(t)));
        BigDecimal l77 = a.subtract(l75);
        BigDecimal l80 = l70.subtract(l75);
        BigDecimal l84 = cents(l45.divide(BigDecimal.TWO, 10, RoundingMode.HALF_EVEN));
        BigDecimal l86 = l74.signum() < 0 ? l74.negate() : BigDecimal.ZERO;
        // Line 22200 as ITA s. 60(e) has it: (i) half the base (line 80), (ii) the first and second additional
        // contributions whole, not the form's two rounded halves of each (lines 71 and 83, 84 and 87): l71 + l83 is
        // l44 - l77, and l84 + l87 the greater of l45 - l86 and l84, each on the whole amount.
        BigDecimal l88 = l80.add(l44.subtract(l77)).add(l45.subtract(l86).max(l84));
        return SelfEmployedResult.builder()
                .baseCpp(baseClaimed)
                .enhancedCpp(firstClaimed.add(secondClaimed))
                .cppOverpayment(overpayment)
                .eiPremiums(ei.premiums())
                .eiOverpayment(ei.overpayment())
                .selfEmployedBaseCpp(l43.subtract(l70))
                .selfEmployedDeduction(l88)
                .selfEmployedPayable(payable)
                .requiredBase(l43)
                .requiredFirst(l44)
                .requiredSecond(l45)
                .build();
    }

    /**
     * Months in {@code c.year()} under CPP Act ss. 17/17.1/19 ({@code prorateForDeath = true}) or s. 13
     * ({@code prorateForDeath = false}).
     */
    static int contributoryMonths(SelfEmployedCase c, boolean hasEmployment, boolean prorateForDeath) {
        Year y = c.year();
        YearMonth start = YearMonth.from(c.birthDate().plusYears(18)).plusMonths(1);
        YearMonth end = YearMonth.from(c.birthDate().plusYears(70)).plusMonths(1); // exclusive
        if (prorateForDeath && c.dateOfDeath() != null) {
            YearMonth afterDeath = YearMonth.from(c.dateOfDeath()).plusMonths(1);
            if (afterDeath.isBefore(end)) {
                end = afterDeath;
            }
        }
        YearMonth revoked = c.electionRevoked();
        YearMonth elected = c.electedToStop();
        if (revoked != null) {
            YearMonth resumed = hasEmployment ? revoked.plusMonths(1) : revoked;
            if (resumed.isAfter(start)) {
                start = resumed;
            }
            if (Year.from(revoked).equals(y)) {
                int count = 0;
                for (int m = 1; m <= 12; m++) {
                    YearMonth ym = y.atMonth(m);
                    if (!ym.isBefore(start) && ym.isBefore(end)) {
                        count++;
                    }
                }
                return count;
            }
        } else if (elected != null) {
            YearMonth stop = hasEmployment ? elected.plusMonths(1) : elected;
            if (stop.isBefore(end)) {
                end = stop;
            }
            if (Year.from(elected).equals(y) && elected.isBefore(end)) {
                end = elected;
            }
        }
        int count = 0;
        for (int m = 1; m <= 12; m++) {
            YearMonth ym = y.atMonth(m);
            if (!ym.isBefore(start) && ym.isBefore(end) && !c.disabledMonths().contains(m)) {
                count++;
            }
        }
        return count;
    }

    static Map<String, String> paths(SelfEmployedResult r) {
        var out = new LinkedHashMap<String, String>();
        out.put("baseCpp", exact(r.baseCpp()));
        out.put("enhancedCpp", exact(r.enhancedCpp()));
        out.put("cppOverpayment", exact(r.cppOverpayment()));
        out.put("eiPremiums", exact(r.eiPremiums()));
        out.put("eiOverpayment", exact(r.eiOverpayment()));
        out.put("selfEmployedBaseCpp", exact(r.selfEmployedBaseCpp()));
        out.put("selfEmployedDeduction", exact(r.selfEmployedDeduction()));
        out.put("selfEmployedPayable", exact(r.selfEmployedPayable()));
        out.put("selfEmployedRequired.base", exact(r.requiredBase()));
        out.put("selfEmployedRequired.firstAdditional", exact(r.requiredFirst()));
        out.put("selfEmployedRequired.secondAdditional", exact(r.requiredSecond()));
        return out;
    }

    private static String exact(BigDecimal amount) {
        return amount.signum() == 0 ? "0" : amount.stripTrailingZeros().toPlainString();
    }
}
