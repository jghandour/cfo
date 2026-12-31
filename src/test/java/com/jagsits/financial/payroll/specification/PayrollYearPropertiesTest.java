package com.jagsits.financial.payroll.specification;

import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.*;
import com.jagsits.financial.payroll.specification.PayrollModel.Case;
import com.jagsits.financial.payroll.specification.PayrollModel.Frequency;
import com.jagsits.financial.payroll.specification.PayrollModel.NonPeriodic;
import com.jagsits.financial.payroll.specification.PayrollModel.YearToDate;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Employee;
import com.jagsits.financial.payroll.specification.PayrollYearModel.EmployeeYear;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Employer;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Group;
import com.jagsits.financial.payroll.specification.PayrollYearModel.HealthTax;
import com.jagsits.financial.payroll.specification.PayrollYearModel.NotRecovered;
import com.jagsits.financial.payroll.specification.PayrollYearModel.OtherEmployer;
import com.jagsits.financial.payroll.specification.PayrollYearModel.OtherPaid;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Paid;
import com.jagsits.financial.payroll.specification.PayrollYearModel.PastYear;
import com.jagsits.financial.payroll.specification.PayrollYearModel.PayResult;
import com.jagsits.financial.payroll.specification.PayrollYearModel.PayrollYear;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Remittance;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Remitting;
import com.jagsits.financial.payroll.specification.PayrollYearModel.T4;
import com.jagsits.financial.payroll.specification.PayrollYearModel.WoundUp;
import com.jagsits.financial.payroll.specification.PayrollYearModel.WoundUpClass;
import com.jagsits.financial.payroll.specification.PayrollYearModel.WoundUpHolding;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * What the law gives an employer's year of payroll, held on the model (and on the engine through
 * PayrollModelComparisonTest): the remittances are the year's withholdings with the employer's CPP and EI; each T4 box
 * the sum of the pays, within the year's maximums; every pay remitted once, due after it's paid; nothing contributed in
 * a month excluded by disability, nor to a revocation's month; and no health tax within the exemption.
 */
class PayrollYearPropertiesTest implements WithAssertions {

    @Property(tries = Tries.NORMAL)
    void remittancesAreTheWithholdingsAndTheEmployersShares(@ForAll("employers") Employer e) {
        PayrollYear y = PayrollYearModel.calculate(e);
        BigDecimal withheld = BigDecimal.ZERO;
        for (EmployeeYear employee : y.employees()) {
            for (PayResult p : employee.pays()) {
                var pay = p.pay();
                withheld = withheld.add(pay.cpp())
                        .add(pay.secondCpp())
                        .add(pay.ei())
                        .add(p.incomeTax())
                        .add(pay.cpp().add(pay.secondCpp()))
                        .add(pay.employerEi());
            }
        }
        BigDecimal remitted = y.remittances().stream().map(Remittance::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(remitted).as("%s", e).isEqualByComparingTo(withheld);
    }

    /** Each box the year to date's with its pays' sum; the pays take none past its maximum (the year to date may). */
    @Property(tries = Tries.NORMAL)
    void eachT4BoxIsItsPaysSumWithinTheYearsMaximums(@ForAll("employers") Employer e) {
        PayrollYear y = PayrollYearModel.calculate(e);
        if (!y.refused().isEmpty()) {
            return;
        }
        var failures = new ArrayList<String>();
        for (int i = 0; i < y.employees().size(); i++) {
            EmployeeYear employee = y.employees().get(i);
            Employee given = e.employees().get(i);
            YearToDate before = given.opening();
            BigDecimal taxBefore = given.yearToDate() == null
                    ? BigDecimal.ZERO
                    : given.yearToDate().incomeTax();
            T4 t4 = employee.t4();
            var t = employee.tables();
            check(
                    failures,
                    "box 14",
                    t4.box14(),
                    Objects.requireNonNull(before.remuneration()).add(sum(employee, PayResult::remuneration)));
            check(
                    failures,
                    "box 16",
                    t4.box16(),
                    before.cpp().add(sum(employee, p -> p.pay().cpp())));
            check(
                    failures,
                    "box 16A",
                    t4.box16A(),
                    before.secondCpp().add(sum(employee, p -> p.pay().secondCpp())));
            check(
                    failures,
                    "box 18",
                    t4.box18(),
                    before.ei()
                            // The year's entries, payments the year to date holds: in D1, never deducted.
                            .subtract(given.notRecovered().stream()
                                    .filter(n ->
                                            n.payDate().getYear() == e.year().getValue())
                                    .map(PayrollYearModel.NotRecovered::ei)
                                    .reduce(BigDecimal.ZERO, BigDecimal::add))
                            .add(sum(employee, PayResult::eiDeducted))
                            .add(PayrollYearModel.eiRecoveredOfTheYear(employee.pays())));
            check(failures, "box 22", t4.box22(), taxBefore.add(sum(employee, PayResult::incomeTax)));
            check(failures, "box 20", t4.box20(), rppBefore(given).add(sum(employee, PayResult::rpp)));
            int months = employee.maximumMonths();
            if (t4.box16().compareTo(PayrollModel.cents(t.maximumCpp(months)).max(before.cpp())) > 0) {
                failures.add("box 16 " + t4.box16() + " over the maximum");
            }
            if (t4.box16A()
                            .compareTo(PayrollModel.cents(t.maximumSecondCpp(months))
                                    .max(before.secondCpp()))
                    > 0) {
                failures.add("box 16A " + t4.box16A() + " over the maximum");
            }
            if (t4.box18().compareTo(t.maximumPremium().max(before.ei())) > 0) {
                failures.add("box 18 " + t4.box18() + " over the maximum");
            }
            if (t4.box24().compareTo(t.maximumInsurableEarnings()) > 0) {
                failures.add("box 24 " + t4.box24() + " over the maximum");
            }
        }
        assertThat(failures).as("%s", e).isEmpty();
    }

    /** The RPP contributions the year to date says were deducted before the first pay given. */
    private static BigDecimal rppBefore(PayrollYearModel.Employee given) {
        var opening = given.yearToDate();
        return opening == null || opening.rpp() == null ? BigDecimal.ZERO : opening.rpp();
    }

    @Property(tries = Tries.NORMAL)
    void everyPayIsRemittedOnceAndDueAfterItsPaid(@ForAll("employers") Employer e) {
        PayrollYear y = PayrollYearModel.calculate(e);
        var failures = new ArrayList<String>();
        for (EmployeeYear employee : y.employees()) {
            for (PayResult p : employee.pays()) {
                if (p.cash() != null && p.cash().nothingRequired()) {
                    continue; // T4130: nothing to remit on a benefit that's the only remuneration
                }
                var holding = y.remittances().stream()
                        .filter(r -> !p.date().isBefore(r.from()) && !p.date().isAfter(r.to()))
                        .toList();
                if (holding.size() != 1) {
                    failures.add(p.date() + " in " + holding.size() + " remittances");
                }
            }
        }
        for (Remittance r : y.remittances()) {
            if (!r.due().isAfter(r.to())) {
                failures.add(r + " due by its period's end");
            }
        }
        assertThat(failures).as("%s", e).isEmpty();
    }

    /**
     * Nothing received in a month a disability excludes is contributory salary and wages (CPP Act s. 12(1)(b)): no CPP,
     * second CPP or pensionable earnings on a pay received in one. Pay owed at the death is received at the death (ITA
     * s. 70(1)(a), (2); docs/model/payroll.md, Pay owed at death), so its month is the death's where the death is given,
     * its own date's where it isn't.
     */
    @Property(tries = Tries.NORMAL)
    void nothingContributesInAMonthExcludedByDisability(@ForAll("employers") Employer e) {
        PayrollYear y = PayrollYearModel.calculate(e);
        var failures = new ArrayList<String>();
        for (int i = 0; i < y.employees().size(); i++) {
            Employee employee = e.employees().get(i);
            Set<Integer> disabled = employee.disabledMonths();
            for (PayResult p : y.employees().get(i).pays()) {
                var death = employee.dateOfDeath();
                int received = p.paid().owedAtDeath() && death != null
                        ? death.getMonthValue()
                        : p.date().getMonthValue();
                if (disabled.contains(received)
                        && p.pay()
                                        .cpp()
                                        .add(p.pay().secondCpp())
                                        .add(p.pay().pensionable())
                                        .signum()
                                != 0) {
                    failures.add(
                            p.date() + ": " + p.pay().cpp() + ", " + p.pay().secondCpp());
                }
            }
        }
        assertThat(failures).as("%s", e).isEmpty();
    }

    /**
     * A revoked election has effect to the end of the revocation's month (CPP Act s. 12(1.1)(c)): no pay dated in or
     * before it contributes but one owed at the death, and box 28's CPP is blank, the employee having given a CPT30
     * (RC4120).
     */
    @Property(tries = Tries.NORMAL)
    void nothingContributesToTheRevocationsMonth(@ForAll("employers") Employer e) {
        PayrollYear y = PayrollYearModel.calculate(e);
        if (!y.refused().isEmpty()) {
            return;
        }
        var failures = new ArrayList<String>();
        for (int i = 0; i < y.employees().size(); i++) {
            var revoked = e.employees().get(i).cppElectionRevoked();
            if (revoked == null) {
                continue;
            }
            for (PayResult p : y.employees().get(i).pays()) {
                if (p.date().getMonthValue() <= revoked.getMonthValue()
                        && !p.paid().owedAtDeath()
                        && p.pay().cpp().add(p.pay().pensionable()).signum() != 0) {
                    failures.add(p.date() + ": " + p.pay().cpp());
                }
            }
            if (y.employees().get(i).t4().cppExempt()) {
                failures.add("box 28 CPP marked");
            }
        }
        assertThat(failures).as("%s", e).isEmpty();
    }

    @Property(tries = Tries.NORMAL)
    void noHealthTaxWithinTheExemption(@ForAll("employers") Employer e) {
        var h = PayrollYearModel.calculate(e).healthTax();
        if (h.remuneration().compareTo(h.exemption()) <= 0) {
            assertThat(h.tax()).as("%s", h).isZero();
        }
        assertThat(h.exemption()).as("%s", h).isLessThanOrEqualTo(h.threshold());
    }

    /**
     * CPP Regulations s. 5(6), worked before the model ran: 2026 begins on a Thursday, so a schedule of weekly periods
     * ending on Thursdays has 53 ending in it. $1,403.85 a week: s. 5(2)'s ($1,403.85 − $67.30) × 5.95% = $79.524725,
     * $79.52; s. 5(6) adds ($67.30 − $3,500/53 = $66.03, cents dropped) × 5.95% = $0.075565, $0.08: $79.60. Periods
     * ending on Thursdays paid the Friday after are 53 periods all the same, the last paid January 1, 2027: 52 pays in
     * the year at $79.60. Periods ending on Fridays are 52, so $79.52.
     */
    @Test
    void fiftyThreeWeeklyPeriods() {
        LocalDate thursday = LocalDate.parse("2026-01-01");
        var thursdays = year(weekly(thursday, null, 53, "1403.85"));
        assertThat(thursdays.periods()).isEqualTo(53);
        assertThat(thursdays.pays().getFirst().pay().cpp()).isEqualByComparingTo("79.60");

        var fridays = year(weekly(thursday.plusDays(1), thursday, 52, "1403.85"));
        assertThat(fridays.periods()).isEqualTo(53);
        assertThat(fridays.pays().getFirst().pay().cpp()).isEqualByComparingTo("79.60");

        var fridayPeriods = year(weekly(thursday.plusDays(1), null, 52, "1403.85"));
        assertThat(fridayPeriods.periods()).isEqualTo(52);
        assertThat(fridayPeriods.pays().getFirst().pay().cpp()).isEqualByComparingTo("79.52");
    }

    /**
     * CPP Regulations s. 5(2) with (6) on a pay under the period's exemption, worked before the model ran: 2026's
     * bi-weekly pays from January 1 are 27, B $134.61, (6)(a) $3,500 ÷ 27 = $129.62, (6)'s amount ($134.61 − $129.62)
     * × 5.95% = $0.296905, $0.30. $2,000: (2) $1,865.39 × 5.95% = $110.990705, $110.99, $111.29. $132: (2) −$2.61 ×
     * 5.95% = −$0.155295, −$0.16, $0.14. $100: −$34.61 × 5.95% = −$2.059295, −$2.06, −$1.76, nil. $10: −$124.61 × 5.95%
     * = −$7.414295, −$7.41, nil. At the tie, $144.61: $10 × 5.95% = $0.595, $0.60, $0.90; $124.61: −$0.595 to the
     * higher, −$0.59, −$0.29, nil. In a year of 26 the $132 deducts nothing.
     */
    @Test
    void aPayUnderTheExemptionInAYearOf27() {
        Case pay = PayrollYearModel.probe(PayrollModelComparisonTest.WORKED, BigDecimal.ZERO).toBuilder()
                .frequency(Frequency.BIWEEKLY)
                .payDate(LocalDate.parse("2026-01-01"))
                .build();
        assertThat(PayrollModel.context(pay).pays()).isEqualTo(27);
        Map<String, String> expected =
                Map.of("2000", "111.29", "132", "0.14", "100", "0", "10", "0", "144.61", "0.90", "124.61", "0");
        expected.forEach((gross, cpp) -> assertThat(PayrollModel.pay(
                                pay.toBuilder().grossPay(new BigDecimal(gross)).build())
                        .cpp())
                .as(gross)
                .isEqualByComparingTo(cpp));
        BigDecimal b = PayrollLaw.PERIOD_EXEMPTION.get(26);
        BigDecimal rates = PayrollModel.tables(pay).cppRate();
        assertThat(PayrollModel.formula(new BigDecimal("124.61"), b, rates)).isEqualByComparingTo("-0.59");
        assertThat(PayrollModel.formula(new BigDecimal("132"), b, rates)).isEqualByComparingTo("-0.16");
        assertThat(PayrollModel.pay(pay.toBuilder()
                                .payDate(LocalDate.parse("2026-01-08"))
                                .grossPay(new BigDecimal("132"))
                                .build())
                        .cpp())
                .isEqualByComparingTo("0");
    }

    /**
     * s. 5(2) with (6), weekly, worked before the model ran: 2026's weekly pays from January 1 are 53, B $67.30, (6)(a)
     * $3,500 ÷ 53 = $66.03, (6)'s amount $1.27 × 5.95% = $0.075565, $0.08. $67.29: (2) −$0.000595, $0.00, $0.08.
     * $66.50: −$0.0476, −$0.05, $0.03. $66.04: −$0.07497, −$0.07, $0.01. $66.03: −$0.075565, −$0.08, nil.
     */
    @Test
    void aPayJustUnderTheExemptionInAYearOf53() {
        Case pay = PayrollYearModel.probe(PayrollModelComparisonTest.WORKED, BigDecimal.ZERO).toBuilder()
                .frequency(Frequency.WEEKLY)
                .payDate(LocalDate.parse("2026-01-01"))
                .build();
        assertThat(PayrollModel.context(pay).pays()).isEqualTo(53);
        Map.of("67.29", "0.08", "66.50", "0.03", "66.04", "0.01", "66.03", "0")
                .forEach((gross, cpp) -> assertThat(PayrollModel.pay(pay.toBuilder()
                                        .grossPay(new BigDecimal(gross))
                                        .build())
                                .cpp())
                        .as(gross)
                        .isEqualByComparingTo(cpp));
    }

    /**
     * The year of 27 bi-weekly pays of $2,000 from January 1, 2026, the 10th $132, worked before the model ran: 26 ×
     * $111.29 + $0.14 = $2,893.68, under the year's maximum.
     */
    @Test
    void aYearOf27WithOnePayUnderTheExemption() {
        var pays = new ArrayList<Paid>();
        for (int k = 0; k < 27; k++) {
            pays.add(paid(LocalDate.parse("2026-01-01").plusWeeks(2L * k), k == 9 ? "132" : "2000"));
        }
        var year = year(employee(Frequency.BIWEEKLY, null, pays));
        assertThat(year.periods()).isEqualTo(27);
        assertThat(year.pays().get(9).pay().cpp()).isEqualByComparingTo("0.14");
        assertThat(year.pays().stream().map(p -> p.pay().cpp()).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("2893.68");
    }

    /**
     * CPP Regulations s. 5(2)'s A is "the qualifying payment of remuneration for the pay period", B the exemption "in
     * respect of the pay period": one of each a period, so two pays on one pay day are the period's A paid in parts, the
     * second deducting the period's figure ((2) with (6), nil at least) on both less that on the first. Worked before
     * the model ran, 2026, 27 bi-weekly pays from January 1: $132 then $2,000, the first $0.14 and the period's on
     * $2,132 ($1,997.39 × 5.95% = $118.844705, $118.84, + $0.30 = $119.14) less it, $119.00; $10 then $2,000, the
     * first nil and $2,010's ($1,875.39 × 5.95% = $111.585705, $111.59, + $0.30) $111.89.
     */
    @Test
    void twoPaysOfOnePeriodInAYearOf27() {
        assertThat(sameDay(LocalDate.parse("2026-01-01"), "132", "2000")).containsExactly("0.14", "119.00");
        assertThat(sameDay(LocalDate.parse("2026-01-01"), "10", "2000")).containsExactly("0.00", "111.89");
    }

    /**
     * The same in a year of 26 (bi-weekly from January 2, 2026), a first pay over its share, worked before the model
     * ran: $1,000.10, (2) $865.49 × 5.95% = $51.496655, $51.50; with $100.10 more, $965.59 × 5.95% = $57.452605,
     * $57.45, so the second deducts $5.95, where its own $100.10 × 5.95% = $5.95595 rounded alone would be $5.96.
     */
    @Test
    void twoPaysOfOnePeriodInAYearOf26() {
        assertThat(sameDay(LocalDate.parse("2026-01-02"), "1000.10", "100.10")).containsExactly("51.50", "5.95");
    }

    /**
     * A lapse's pay of its own on a pay day, 27 bi-weekly pays from January 1, 2026, worked before the model ran: Alex
     * dies May 1; $0.10 of cash and $131.90 of benefits owed at the death paid to the estate on the pay day of May 7
     * deduct $0.14 of CPP ((2) −$2.61 × 5.95% = −$0.155295, −$0.16, + $0.30), none of it from $0.10 of cash; the right
     * to recover it ends that day (no payment after the death is made to the employee), a pay of its own on May 7: its
     * benefit B, the least fixed point of B = $0.14 + its own CPP, isn't ordinary remuneration (the contribution owed on
     * the earlier payment, that period's employment's: CPP Regulations s. 3), so s. 5(3)'s, B × 5.95%. B = $0.15:
     * $0.008925, $0.01, so B = $0.14 + $0.01.
     */
    @Test
    void aLapseOnAPayDayInAYearOf27() {
        LocalDate day = LocalDate.parse("2026-05-07");
        Paid estate = paid(day, "0.10").toBuilder()
                .benefits(new BigDecimal("131.90"))
                .owedAtDeath(true)
                .build();
        var year = year(employee(Frequency.BIWEEKLY, null, List.of(estate)).toBuilder()
                .dateOfDeath(LocalDate.parse("2026-05-01"))
                .build());
        assertThat(year.periods()).isEqualTo(27);
        assertThat(year.pays()).hasSize(2);
        PayResult own = year.pays().get(1);
        assertThat(own.date()).isEqualTo(day);
        assertThat(year.pays().getFirst().pay().cpp()).isEqualByComparingTo("0.14");
        assertThat(own.remuneration()).isEqualByComparingTo("0.15");
        assertThat(own.pay().cpp()).isEqualByComparingTo("0.01");
    }

    /**
     * Arrears aren't ordinary remuneration, "paid ... on a pay day in respect of employment in the relevant pay period"
     * (CPP Regulations s. 3), the period this pay day pays: they're paid for another's, so s. 5(3)'s portion, no
     * exemption, with a bonus one portion rounded once, a negative s. 5(2) figure not netted against it. Worked before
     * the model ran, 2026 bi-weekly, B $134.61: (26 periods) $1,000 with $1,000 of arrears, $865.39 × 5.95% =
     * $51.490705, $51.49, and $59.50, $110.99; $100 with $1,000 of arrears, (2) −$2.06, nil, and $59.50; $1,000 with $10
     * of arrears and a $10 bonus, $51.49 and $20 × 5.95% = $1.19 ($1.20 rounded apart), $52.68; (27 periods, from
     * January 1) $132 with $1,000 of arrears, (2) −$0.16 + (6) $0.30 = $0.14, and $59.50, $59.64.
     */
    @Test
    void arrearsAreNotOrdinaryRemuneration() {
        LocalDate day = LocalDate.parse("2026-01-16");
        assertThat(cpp(List.of(paid(day, "1000").toBuilder()
                        .arrears(new BigDecimal("1000"))
                        .build())))
                .containsExactly("110.99");
        assertThat(cpp(List.of(paid(day, "100").toBuilder()
                        .arrears(new BigDecimal("1000"))
                        .build())))
                .containsExactly("59.50");
        assertThat(cpp(List.of(paid(day, "1000").toBuilder()
                        .arrears(BigDecimal.TEN)
                        .bonus(BigDecimal.TEN)
                        .build())))
                .containsExactly("52.68");
        assertThat(cpp(List.of(paid(LocalDate.parse("2026-01-01"), "132").toBuilder()
                        .arrears(new BigDecimal("1000"))
                        .build())))
                .containsExactly("59.64");
    }

    /**
     * What of a period's earlier payment is its ordinary remuneration (s. 3: "the remuneration paid ... on a pay day in
     * respect of employment in the relevant pay period"), worked before the model ran: 2026, bi-weekly from January 2
     * (26 periods), B $134.61, each first payment $130 in all, then $1,000 on the same day. Where the $130 is all the
     * period's A, the first deducts nil and the second the period's figure on $1,130, $995.39 × 5.95% = $59.225705,
     * $59.23: $100 with $30 of taxable benefits. Where $30 of it isn't, the second's figure is on $1,100, $965.39 ×
     * 5.95% = $57.440705, $57.44, the $30 s. 5(3)'s on the first ($1.785, $1.79): $30 of arrears, for another period's
     * employment; a $30 benefit of an amount not recovered whose 12 months ended January 5, given with the pay (the
     * contribution owed on that earlier payment, its period's employment's, not this period's); or a retroactive
     * increase. A bonus paid on its own ($500, $29.75) names its period's regular pay of
     * $1,000 (periodRegular), which it doesn't pay: the second's figure on $1,000 alone, $865.39 × 5.95% = $51.490705,
     * $51.49.
     */
    @Test
    void whatOfAnEarlierPaymentIsThePeriodsA() {
        LocalDate day = LocalDate.parse("2026-01-16");
        Paid hundred = paid(day, "100");
        Paid thousand = paid(day, "1000");
        assertThat(cpp(List.of(hundred.toBuilder().arrears(new BigDecimal("30")).build(), thousand)))
                .containsExactly("1.79", "57.44");
        assertThat(cpp(List.of(
                        hundred.toBuilder().benefits(new BigDecimal("30")).build(), thousand)))
                .containsExactly("0.00", "59.23");
        assertThat(cpp(
                        List.of(hundred, thousand),
                        List.of(new NotRecovered(
                                LocalDate.parse("2025-01-05"), new BigDecimal("30"), BigDecimal.ZERO))))
                .containsExactly("1.79", "57.44");
        Paid retroactive = hundred.toBuilder()
                .bonus(new BigDecimal("30"))
                .nonPeriodic(new NonPeriodic.RetroactiveIncrease(new BigDecimal("90"), 3))
                .build();
        assertThat(cpp(List.of(retroactive, thousand))).containsExactly("1.79", "57.44");
        Paid alone = paid(day, "0").toBuilder()
                .bonus(new BigDecimal("500"))
                .periodRegular(PayrollModel.RegularPay.builder()
                        .grossPay(new BigDecimal("1000"))
                        .arrears(BigDecimal.ZERO)
                        .benefits(BigDecimal.ZERO)
                        .rpp(BigDecimal.ZERO)
                        .support(BigDecimal.ZERO)
                        .unionDues(BigDecimal.ZERO)
                        .enhancedCpp(BigDecimal.ZERO)
                        .build())
                .build();
        assertThat(cpp(List.of(alone, thousand))).containsExactly("29.75", "51.49");
    }

    private static List<String> cpp(List<Paid> pays) {
        return cpp(pays, List.of());
    }

    /** Each pay's CPP, a bi-weekly employee of 2026 given {@code pays} and {@code notRecovered}. */
    private static List<String> cpp(List<Paid> pays, List<NotRecovered> notRecovered) {
        var year = year(employee(Frequency.BIWEEKLY, null, pays).toBuilder()
                .deductionsNotRecovered(notRecovered)
                .build());
        return year.pays().stream()
                .map(p -> p.pay().cpp().setScale(2).toPlainString())
                .toList();
    }

    /**
     * Monthly, 2026, B $291.66, worked before the model ran. $3,000 then $1,000: $2,708.34 × 5.95% = $161.14623,
     * $161.15; the period's $3,708.34 × 5.95% = $220.64623, $220.65, so the second $59.50. Three of $100, $100 and
     * $200: nil, nil, and $108.34 × 5.95% = $6.44623, $6.45. $200 then $91.67: the period's $0.01 × 5.95%, $0.00, so
     * nil; (7)'s cent doesn't apply, $91.67 not exceeding "the employee's basic exemption for the pay period", (5)'s
     * $291.66 (none of the words make it what an earlier payment left of it).
     */
    @Test
    void paysOfOneMonth() {
        LocalDate day = LocalDate.parse("2026-03-31");
        assertThat(sameDay(Frequency.MONTHLY, day, "3000", "1000")).containsExactly("161.15", "59.50");
        assertThat(sameDay(Frequency.MONTHLY, day, "100", "100", "200")).containsExactly("0.00", "0.00", "6.45");
        assertThat(sameDay(Frequency.MONTHLY, day, "200", "91.67")).containsExactly("0.00", "0.00");
    }

    /** Each pay's CPP, bi-weekly pays of 2026 on {@code day}. */
    private static List<String> sameDay(LocalDate day, String... grosses) {
        return sameDay(Frequency.BIWEEKLY, day, grosses);
    }

    /** Each pay's CPP, pays of 2026 on {@code day}. */
    private static List<String> sameDay(Frequency frequency, LocalDate day, String... grosses) {
        var year = year(employee(
                frequency, null, Arrays.stream(grosses).map(g -> paid(day, g)).toList()));
        return year.pays().stream()
                .map(p -> p.pay().cpp().setScale(2).toPlainString())
                .toList();
    }

    /**
     * Arrears are the period's remuneration for income tax and EI (PayrollModel.pay): a missed week's $1,000 paid with
     * the next week's $1,000 (Fridays, 52 periods in 2026) withholds as one $2,000 week does and EI $2,000 × 1.63% =
     * $32.60; for CPP the arrears are s. 5(3)'s, ($1,000 − $67.30) × 5.95% = $55.49565, $55.50, and $1,000 × 5.95% =
     * $59.50, $115.00, worked before the model ran.
     */
    @Test
    void arrearsArePaidAsThePeriodsRemuneration() {
        Case week = PayrollYearModel.probe(PayrollModelComparisonTest.WORKED, BigDecimal.ZERO).toBuilder()
                .frequency(Frequency.WEEKLY)
                .payDate(LocalDate.parse("2026-03-06"))
                .build();
        var late = PayrollModel.pay(week.toBuilder()
                .grossPay(new BigDecimal("1000"))
                .arrears(new BigDecimal("1000"))
                .build());
        var oneWeek = PayrollModel.pay(
                week.toBuilder().grossPay(new BigDecimal("2000")).build());
        assertThat(late.cpp()).isEqualByComparingTo("115.00");
        assertThat(late.ei()).isEqualByComparingTo("32.60");
        assertThat(late.tax().perPay()).isEqualByComparingTo(oneWeek.tax().perPay());
    }

    /**
     * Reg. 108(1.1), (1.2), (1.11), (1.12): T4001's "two monthly remittances totalling $120,000" average $60,000,
     * Threshold 1; with the year before's $24,999.99 and the election, regular; the year before's under $3,000, still
     * Threshold 1 (s. 108(1.1) is subject to (1.11) alone), quarterly once elected down to regular, compliant and
     * choosing to; no year with amounts, no average and regular.
     */
    @Test
    void remitterTypes() {
        var two =
                PastYear.builder().required(new BigDecimal("120000")).months(2).build();
        var under = PastYear.builder()
                .required(new BigDecimal("24999.99").multiply(BigDecimal.valueOf(12)))
                .months(12)
                .build();
        var small =
                PastYear.builder().required(new BigDecimal("2999.99")).months(1).build();
        Remitting base =
                Remitting.builder().compliant(true).associatedMonthly(Map.of()).build();
        assertThat(PayrollYearModel.average(two)).isEqualByComparingTo("60000");
        // Reg. 108(1.3): another employer whose business's property the employer acquired in its taxation year ending
        // in 2024 is deemed associated with it in that year and those ending in 2025 and 2026, not in 2027.
        var acquired = PastYear.builder()
                .required(BigDecimal.ZERO)
                .months(0)
                .remitted(Map.of(1, new BigDecimal("10000")))
                .others(List.of(PayrollYearModel.OtherEmployer.builder()
                        .remitted(Map.of(1, new BigDecimal("20000"), 2, new BigDecimal("30000")))
                        .acquired(Year.of(2024))
                        .build()))
                .build();
        assertThat(PayrollYearModel.average(acquired, Year.of(2026))).isEqualByComparingTo("30000");
        assertThat(PayrollYearModel.average(acquired, Year.of(2027))).isEqualByComparingTo("10000");
        assertThat(PayrollYearModel.type(base.toBuilder().secondBefore(two).build(), PayrollModelComparisonTest.WORKED))
                .isEqualTo(PayrollYearModel.THRESHOLD_1_TYPE);
        assertThat(PayrollYearModel.type(
                        base.toBuilder()
                                .secondBefore(two)
                                .firstBefore(under)
                                .electsPrecedingYear(true)
                                .build(),
                        PayrollModelComparisonTest.WORKED))
                .isEqualTo(PayrollYearModel.REGULAR);
        var smallLastYear = base.toBuilder()
                .secondBefore(two)
                .firstBefore(small)
                .remitsQuarterly(true)
                .build();
        assertThat(PayrollYearModel.type(smallLastYear, PayrollModelComparisonTest.WORKED))
                .isEqualTo(PayrollYearModel.THRESHOLD_1_TYPE);
        assertThat(PayrollYearModel.type(
                        smallLastYear.toBuilder().electsPrecedingYear(true).build(), PayrollModelComparisonTest.WORKED))
                .isEqualTo(PayrollYearModel.QUARTERLY);
        assertThat(PayrollYearModel.type(
                        base.toBuilder()
                                .secondBefore(PastYear.builder()
                                        .required(BigDecimal.ZERO)
                                        .months(0)
                                        .build())
                                .remitsQuarterly(true)
                                .build(),
                        PayrollModelComparisonTest.WORKED))
                .isEqualTo(PayrollYearModel.REGULAR);
    }

    /**
     * Reg. 108(1.3)(c) and ITA s. 88(1), worked before the model ran: employer remitted $10,000 in month 1; the wound-up
     * subsidiary remitted $20,000 in month 1 and $30,000 in month 2 (average $30,000 when deemed associated, $10,000
     * otherwise). Winding-up in 2024: 90% owned (aggregated across two holdings of 60 and 30) with an arm's-length
     * minority is deemed associated in 2024–2026 ($30,000) and not in 2027 ($10,000); unlisted remaining 10% is taken
     * as arm's length ($30,000); 89% of a single class, 100% of one class and 89% of a second class, or 95% with a
     * non-arm's-length minority (s. 251(1)) all fail s. 88(1) and are not deemed associated ($10,000).
     */
    @Test
    void windingUpDeemedAssociated() {
        var qualifying = woundUpPastYear(WoundUp.builder()
                .year(Year.of(2024))
                .employerId("parent")
                .shareClasses(List.of(new WoundUpClass("common", new BigDecimal("100"))))
                .shareholders(List.of(
                        new WoundUpHolding("parent", "common", new BigDecimal("60")),
                        new WoundUpHolding("parent", "common", new BigDecimal("30")),
                        new WoundUpHolding("outsider", "common", new BigDecimal("10"))))
                .notAtArmsLengthPersons(Set.of())
                .build());
        assertThat(PayrollYearModel.average(qualifying, Year.of(2026))).isEqualByComparingTo("30000");
        assertThat(PayrollYearModel.average(qualifying, Year.of(2027))).isEqualByComparingTo("10000");

        var unlistedMinority = woundUpPastYear(WoundUp.builder()
                .year(Year.of(2024))
                .employerId("parent")
                .shareClasses(List.of(new WoundUpClass("common", new BigDecimal("100"))))
                .shareholders(List.of(new WoundUpHolding("parent", "common", new BigDecimal("90"))))
                .notAtArmsLengthPersons(Set.of())
                .build());
        assertThat(PayrollYearModel.average(unlistedMinority, Year.of(2026))).isEqualByComparingTo("30000");

        var belowNinety = woundUpPastYear(WoundUp.builder()
                .year(Year.of(2024))
                .employerId("parent")
                .shareClasses(List.of(new WoundUpClass("common", new BigDecimal("100"))))
                .shareholders(List.of(
                        new WoundUpHolding("parent", "common", new BigDecimal("89")),
                        new WoundUpHolding("outsider", "common", new BigDecimal("11"))))
                .notAtArmsLengthPersons(Set.of())
                .build());
        assertThat(PayrollYearModel.average(belowNinety, Year.of(2026))).isEqualByComparingTo("10000");

        var secondClassShort = woundUpPastYear(WoundUp.builder()
                .year(Year.of(2024))
                .employerId("parent")
                .shareClasses(List.of(
                        new WoundUpClass("common", new BigDecimal("100")),
                        new WoundUpClass("preferred", new BigDecimal("100"))))
                .shareholders(List.of(
                        new WoundUpHolding("parent", "common", new BigDecimal("100")),
                        new WoundUpHolding("parent", "preferred", new BigDecimal("89")),
                        new WoundUpHolding("outsider", "preferred", new BigDecimal("11"))))
                .notAtArmsLengthPersons(Set.of())
                .build());
        assertThat(PayrollYearModel.average(secondClassShort, Year.of(2026))).isEqualByComparingTo("10000");

        var nonArmsLength = woundUpPastYear(WoundUp.builder()
                .year(Year.of(2024))
                .employerId("parent")
                .shareClasses(List.of(new WoundUpClass("common", new BigDecimal("100"))))
                .shareholders(List.of(
                        new WoundUpHolding("parent", "common", new BigDecimal("95")),
                        new WoundUpHolding("related", "common", new BigDecimal("5"))))
                .notAtArmsLengthPersons(Set.of("related"))
                .build());
        assertThat(PayrollYearModel.average(nonArmsLength, Year.of(2026))).isEqualByComparingTo("10000");
    }

    private static PastYear woundUpPastYear(WoundUp woundUp) {
        return PastYear.builder()
                .required(BigDecimal.ZERO)
                .months(0)
                .remitted(Map.of(1, new BigDecimal("10000")))
                .others(List.of(OtherEmployer.builder()
                        .remitted(Map.of(1, new BigDecimal("20000"), 2, new BigDecimal("30000")))
                        .woundUp(woundUp)
                        .build()))
                .build();
    }

    /**
     * Reg. 108(1.1)(b): a period ending Friday August 7, 2026 is due Wednesday August 12 (Saturday and Sunday not
     * counted); the 22nd to the 31st, ending Monday, Thursday September 3. (1.1)(a): the 1st to the 15th by the 25th,
     * the rest by the 10th of the next month. s. 108(1): the 15th of the next month; (1.12) the 15th after the quarter.
     */
    @Test
    void dueDates() {
        assertThat(PayrollYearModel.due(PayrollYearModel.THRESHOLD_2_TYPE, LocalDate.parse("2026-08-07")))
                .isEqualTo(LocalDate.parse("2026-08-12"));
        assertThat(PayrollYearModel.due(PayrollYearModel.THRESHOLD_2_TYPE, LocalDate.parse("2026-08-31")))
                .isEqualTo(LocalDate.parse("2026-09-03"));
        assertThat(PayrollYearModel.due(PayrollYearModel.THRESHOLD_1_TYPE, LocalDate.parse("2026-08-15")))
                .isEqualTo(LocalDate.parse("2026-08-25"));
        assertThat(PayrollYearModel.due(PayrollYearModel.THRESHOLD_1_TYPE, LocalDate.parse("2026-08-31")))
                .isEqualTo(LocalDate.parse("2026-09-10"));
        assertThat(PayrollYearModel.due(PayrollYearModel.REGULAR, LocalDate.parse("2026-12-31")))
                .isEqualTo(LocalDate.parse("2027-01-15"));
        assertThat(PayrollYearModel.due(PayrollYearModel.QUARTERLY, LocalDate.parse("2026-03-31")))
                .isEqualTo(LocalDate.parse("2026-04-15"));
    }

    /**
     * Interpretation Act s. 26, worked before the model ran: February 2026's remittance, due Sunday March 15, is
     * payable Monday March 16; a Threshold 2 period ending Tuesday March 31, 2026 counts Wednesday April 1, Thursday April 2
     * and, past Good Friday, the weekend and Easter Monday (April 3 to 6), Tuesday April 7; one ending Thursday May 14
     * counts Friday 15, Tuesday 19 (past Victoria Day, May 18) and Wednesday 20. Christmas Day, Friday December 25,
     * 2026, a Threshold 1 remittance's due date, makes it payable Saturday December 26, Saturday not a holiday; Saturday
     * August 15, 2026's stays. July 1, 2029 is a Sunday, so Canada Day is Monday July 2 (Holidays Act s. 2(2)); June
     * 2029's remittance, due Sunday July 15, is payable Monday July 16. Threshold 2's days are never holidays. Monday
     * February 15, 2027 is Family Day (the third Monday), Ontario's holiday and not Canada's: the Employer Health Tax
     * instalment on January's pay is due that day and payable Tuesday the 16th (Legislation Act, 2006 s. 89(1)), while
     * January's PD7A remittance, due the same day, stays.
     */
    @Test
    void dueDatesOnHolidays() {
        assertThat(PayrollYearModel.due(PayrollYearModel.REGULAR, LocalDate.parse("2026-02-28")))
                .isEqualTo(LocalDate.parse("2026-03-15"));
        assertThat(PayrollYearModel.notAHoliday(LocalDate.parse("2026-03-15")))
                .isEqualTo(LocalDate.parse("2026-03-16"));
        assertThat(PayrollYearModel.due(PayrollYearModel.THRESHOLD_2_TYPE, LocalDate.parse("2026-03-31")))
                .isEqualTo(LocalDate.parse("2026-04-07"));
        assertThat(PayrollYearModel.due(PayrollYearModel.THRESHOLD_2_TYPE, LocalDate.parse("2026-05-14")))
                .isEqualTo(LocalDate.parse("2026-05-20"));
        assertThat(PayrollYearModel.due(PayrollYearModel.THRESHOLD_1_TYPE, LocalDate.parse("2026-12-15")))
                .isEqualTo(LocalDate.parse("2026-12-25"));
        assertThat(PayrollYearModel.notAHoliday(LocalDate.parse("2026-12-25")))
                .isEqualTo(LocalDate.parse("2026-12-26"));
        assertThat(PayrollYearModel.due(PayrollYearModel.REGULAR, LocalDate.parse("2026-07-31")))
                .isEqualTo(LocalDate.parse("2026-08-15"));
        assertThat(PayrollYearModel.notAHoliday(LocalDate.parse("2026-08-15")))
                .isEqualTo(LocalDate.parse("2026-08-15"));
        assertThat(PayrollYearModel.holiday(LocalDate.parse("2029-07-02"))).isTrue();
        assertThat(PayrollYearModel.due(PayrollYearModel.REGULAR, LocalDate.parse("2029-06-30")))
                .isEqualTo(LocalDate.parse("2029-07-15"));
        assertThat(PayrollYearModel.notAHoliday(LocalDate.parse("2029-07-15")))
                .isEqualTo(LocalDate.parse("2029-07-16"));
        assertThat(PayrollYearModel.ontarioHoliday(LocalDate.parse("2027-02-15")))
                .isTrue();
        assertThat(PayrollYearModel.ontarioHoliday(LocalDate.parse("2027-02-16")))
                .isFalse();
        assertThat(PayrollYearModel.due(PayrollYearModel.REGULAR, LocalDate.parse("2027-01-31")))
                .isEqualTo(LocalDate.parse("2027-02-15"));
        assertThat(PayrollYearModel.notAHoliday(LocalDate.parse("2027-02-15")))
                .isEqualTo(LocalDate.parse("2027-02-15"));
    }

    /**
     * T4001 chapter 8's Zach's Auto Repairs: a new employer's monthly withholding of $500, $1,500 and $1,500 in the first
     * quarter remits it by April 15, then monthly from April (due May 15).
     */
    @Test
    void aNewEmployerRemitsMonthlyAfterTheQuarterItFails() {
        var month = Map.of(1, new BigDecimal("500"), 2, new BigDecimal("1500"), 3, new BigDecimal("1500"));
        Employer e = Employer.builder()
                .year(PayrollModelComparisonTest.WORKED)
                .inflation(BigDecimal.ZERO)
                .employees(List.of(weekly(LocalDate.parse("2026-01-08"), null, 52, "0")))
                .remitting(Remitting.builder()
                        .compliant(true)
                        .remitsQuarterly(true)
                        .newEmployerFrom(1)
                        .associatedMonthly(month)
                        .build())
                .healthTax(HealthTax.builder()
                        .eligible(true)
                        .groups(List.of())
                        .otherPaid(List.of())
                        .build())
                .build();
        var remittances = PayrollYearModel.calculate(e).remittances();
        assertThat(remittances.getFirst().type()).isEqualTo(PayrollYearModel.QUARTERLY);
        assertThat(remittances.getFirst().due()).isEqualTo(LocalDate.parse("2026-04-15"));
        assertThat(remittances.get(1).type()).isEqualTo(PayrollYearModel.REGULAR);
        assertThat(remittances.get(1).due()).isEqualTo(LocalDate.parse("2026-05-15"));
    }

    /**
     * EHT Act s. 2.1(2), (7), worked before the model ran: an employer with a permanent establishment in Ontario 146
     * days of 2026's 365 has $1,000,000 × 146/365 = $400,000 exempt and a $2,000,000 threshold; on $900,000, 1.95% of
     * $500,000, $9,750. In a group whose $3,000,000 is within its threshold and allocates it $600,000, the lesser with
     * its own: $600,000, so 1.95% of $300,000, $5,850; the group over $5,000,000 allocates nil, so $17,550.
     */
    @Test
    void healthTaxPartYearAndGroups() {
        Employer e = Employer.builder()
                .year(PayrollModelComparisonTest.WORKED)
                .inflation(BigDecimal.ZERO)
                .employees(List.of(weekly(LocalDate.parse("2026-01-01"), null, 1, "900000")))
                .remitting(Remitting.builder().associatedMonthly(Map.of()).build())
                .healthTax(HealthTax.builder()
                        .eligible(true)
                        .establishmentDays(146)
                        .groups(List.of())
                        .otherPaid(List.of())
                        .build())
                .build();
        var alone = PayrollYearModel.calculate(e).healthTax();
        assertThat(alone.exemption()).isEqualByComparingTo("400000");
        assertThat(alone.threshold()).isEqualByComparingTo("2000000");
        assertThat(alone.tax()).isEqualByComparingTo("9750");
        var group = Group.builder()
                .remuneration(new BigDecimal("3000000"))
                .allocated(new BigDecimal("600000"))
                .build();
        var within = e.toBuilder()
                .healthTax(e.healthTax().toBuilder()
                        .establishmentDays(null)
                        .groups(List.of(group))
                        .build())
                .build();
        assertThat(PayrollYearModel.calculate(within).healthTax().tax()).isEqualByComparingTo("5850");
        var over = within.toBuilder()
                .healthTax(within.healthTax().toBuilder()
                        .groups(List.of(group.toBuilder()
                                .remuneration(new BigDecimal("5000000.01"))
                                .build()))
                        .build())
                .build();
        assertThat(PayrollYearModel.calculate(over).healthTax().tax()).isEqualByComparingTo("17550");
    }

    /**
     * EHT Act s. 3(4), (4.01) and Reg. 319 s. 2, worked before the model ran: $120,000 paid each month of 2026,
     * $1,440,000 in all (over s. 3(1)'s $1,200,000), the $1,000,000 exemption deducted from the instalments in turn:
     * February 15 to September 15 take January's to August's $960,000 whole, so none; October 15 the $40,000 left of
     * September's, (120,000 − 40,000) × R; November 16 (the 15th a Sunday), December 15 and January 15, 2027 each
     * 120,000 × R. Last year's $1,440,000 gives R 1.95%: $1,560 and $2,340 three times, the year's $8,580 tax in all.
     * Last year's $300,000 gives the s. 2(2) Table's 1.465%: $1,172 and $1,758, the rest of the $8,580 with the return.
     */
    @Test
    void healthTaxInstalmentsFromEachMonthsPay() {
        var paid = new ArrayList<OtherPaid>();
        for (int month = 1; month <= 12; month++) {
            paid.add(OtherPaid.builder()
                    .paid(LocalDate.of(2026, month, 20))
                    .amount(new BigDecimal("120000"))
                    .build());
        }
        Employer e = Employer.builder()
                .year(PayrollModelComparisonTest.WORKED)
                .inflation(BigDecimal.ZERO)
                .employees(List.of())
                .remitting(Remitting.builder().associatedMonthly(Map.of()).build())
                .healthTax(HealthTax.builder()
                        .eligible(true)
                        .groups(List.of())
                        .otherPaid(paid)
                        .yearsSubjectToTax(Set.of(
                                PayrollModelComparisonTest.WORKED.minusYears(2),
                                PayrollModelComparisonTest.WORKED.minusYears(1)))
                        .priorYearRemuneration(new BigDecimal("1440000"))
                        .build())
                .build();
        var top = PayrollYearModel.calculate(e).healthTax();
        assertThat(top.tax()).isEqualByComparingTo("8580");
        assertThat(top.instalments())
                .extracting(
                        i -> i.paymentDate().toString(),
                        i -> i.amount().stripTrailingZeros().toPlainString())
                .containsExactly(
                        tuple("2026-10-15", "1560"),
                        tuple("2026-11-16", "2340"),
                        tuple("2026-12-15", "2340"),
                        tuple("2027-01-15", "2340"));
        var lower = e.toBuilder()
                .healthTax(e.healthTax().toBuilder()
                        .priorYearRemuneration(new BigDecimal("300000"))
                        .build())
                .build();
        assertThat(PayrollYearModel.calculate(lower).healthTax().instalments())
                .extracting(i -> i.amount().stripTrailingZeros().toPlainString())
                .containsExactly("1172", "1758", "1758", "1758");

        // Early-December cessation (Dec 5 -> return due Jan 14, 2027 < Jan 15): December's instalment is omitted and
        // remains in the return balance due (EHT Act s. 5(2), (11); Reg. 319 ss. 2, 3(2)).
        var earlyDecPaid = new ArrayList<OtherPaid>();
        for (int month = 1; month <= 12; month++) {
            earlyDecPaid.add(OtherPaid.builder()
                    .paid(LocalDate.of(2026, month, 1))
                    .amount(new BigDecimal("120000"))
                    .build());
        }
        var earlyDec = e.toBuilder()
                .healthTax(e.healthTax().toBuilder()
                        .otherPaid(earlyDecPaid)
                        .ceasedEstablishment(LocalDate.parse("2026-12-05"))
                        .build())
                .build();
        var earlyDecTax = PayrollYearModel.calculate(earlyDec).healthTax();
        assertThat(earlyDecTax.dueDate()).isEqualTo(LocalDate.parse("2027-01-14"));
        assertThat(earlyDecTax.instalments())
                .extracting(i -> i.due().toString())
                .containsExactly("2026-09-15", "2026-10-15", "2026-11-15", "2026-12-15");
        assertThat(earlyDecTax.tax().subtract(PayrollYearModel.instalmentsPaid(earlyDecTax)))
                .isEqualByComparingTo("2340");
    }

    private static EmployeeYear year(Employee employee) {
        Employer e = Employer.builder()
                .year(PayrollModelComparisonTest.WORKED)
                .inflation(BigDecimal.ZERO)
                .employees(List.of(employee))
                .remitting(Remitting.builder().associatedMonthly(Map.of()).build())
                .healthTax(HealthTax.builder()
                        .eligible(true)
                        .groups(List.of())
                        .otherPaid(List.of())
                        .build())
                .build();
        return PayrollYearModel.calculate(e).employees().getFirst();
    }

    /** {@code count} weekly pays of {@code gross} from {@code first}, the periods ending on {@code periodEnd}'s day. */
    private static Employee weekly(LocalDate first, LocalDate periodEnd, int count, String gross) {
        var pays = new ArrayList<Paid>();
        for (int k = 0; k < count; k++) {
            pays.add(paid(first.plusWeeks(k), gross));
        }
        return employee(count == 1 ? Frequency.YEARLY : Frequency.WEEKLY, periodEnd, pays);
    }

    private static Paid paid(LocalDate date, String gross) {
        return Paid.builder()
                .date(date)
                .grossPay(new BigDecimal(gross))
                .arrears(BigDecimal.ZERO)
                .benefits(BigDecimal.ZERO)
                .bonus(BigDecimal.ZERO)
                .nonPeriodic(NonPeriodic.BONUS)
                .rpp(BigDecimal.ZERO)
                .bonusRpp(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .build();
    }

    private static Employee employee(Frequency frequency, LocalDate periodEnd, List<Paid> pays) {
        return Employee.builder()
                .frequency(frequency)
                .periodEnd(periodEnd)
                .age(40)
                .disabledMonths(Set.of())
                .additionalTax(BigDecimal.ZERO)
                .northern(BigDecimal.ZERO)
                .authorized(PayrollModel.Authorized.NONE)
                .pays(pays)
                .build();
    }

    private static void check(List<String> failures, String box, BigDecimal reported, BigDecimal sum) {
        if (reported.compareTo(sum) != 0) {
            failures.add(box + " " + reported + ", its pays " + sum);
        }
    }

    private static BigDecimal sum(EmployeeYear employee, Function<PayResult, BigDecimal> amount) {
        return employee.pays().stream().map(amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // The runner calls it by name, from @ForAll.
    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<Employer> employers() {
        return PayrollModelComparisonTest.employers();
    }
}
