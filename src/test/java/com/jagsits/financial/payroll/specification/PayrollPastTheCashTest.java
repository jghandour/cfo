package com.jagsits.financial.payroll.specification;

import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.ForAll;
import com.jagsits.financial.common.specification.property.Property;
import com.jagsits.financial.common.specification.property.Provide;
import com.jagsits.financial.payroll.specification.PayrollModel.Frequency;
import com.jagsits.financial.payroll.specification.PayrollModel.NonPeriodic;
import com.jagsits.financial.payroll.specification.PayrollModel.YearToDate;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Cash;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Employee;
import com.jagsits.financial.payroll.specification.PayrollYearModel.EmployeeYear;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Employer;
import com.jagsits.financial.payroll.specification.PayrollYearModel.HealthTax;
import com.jagsits.financial.payroll.specification.PayrollYearModel.NotRecovered;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Paid;
import com.jagsits.financial.payroll.specification.PayrollYearModel.PayResult;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Recovered;
import com.jagsits.financial.payroll.specification.PayrollYearModel.Remitting;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The model's own reading of a pay whose deductions exceed its cash (docs/model/payroll.md, How it works):
 * what the cash bears, the recovery from later pays within 12 months, the lapse into a benefit, the refusals, and
 * T4001's two recovery examples, each worked from the law; and the identities every such year keeps.
 */
class PayrollPastTheCashTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    /**
     * $100 of cash and a $3,000 taxable benefit: the cash bears the tax first, so nothing is left for CPP or EI, each
     * not deducted whole (CPP Act s. 21(2), EI Act s. 82(4)); the tax is worked with no enhanced CPP deducted (Reg.
     * 100(3)(e)), so it's more than with it; what the payment can't bear isn't withheld (s. 153(1)). Remitted: the $100
     * and the CPP and EI whole, with the employer's shares (CPP Regulations s. 7: "required to be deducted").
     */
    @Test
    void theCashBearsTheTaxFirst() {
        EmployeeYear y = year(List.of(pay(date(1), "100.00", "3000.00")), List.of());
        PayResult p = y.pays().getFirst();
        Cash cash = Objects.requireNonNull(p.cash());
        BigDecimal full = p.pay().incomeTax();
        assertThat(full).isGreaterThan(amount("100.00"));
        assertThat(cash.taxWithheld()).isEqualByComparingTo("100.00");
        assertThat(cash.taxNotWithheld()).isEqualByComparingTo(full.subtract(amount("100.00")));
        assertThat(cash.cppNotDeducted()).isEqualByComparingTo(p.pay().cpp()).isPositive();
        assertThat(cash.eiNotDeducted()).isEqualByComparingTo(p.pay().ei()).isPositive();
        assertThat(p.pay().f5a()).isZero();
        Map<String, String> stub = stub(List.of(pay(date(1), "100.00", "3000.00")), 0);
        assertThat(stub.get("netPay")).isEqualTo("0.00");
        assertThat(stub.get("incomeTax")).isEqualTo("100.00");
        assertThat(new BigDecimal(stub.get("remittance")))
                .isEqualByComparingTo(amount("100.00")
                        .add(p.pay().cpp())
                        .add(p.pay().ei())
                        .add(p.pay().employerCpp())
                        .add(p.pay().employerEi()));
        assertThat(y.t4().box22()).isEqualByComparingTo("100.00");
        assertThat(y.t4().box16()).isEqualByComparingTo(p.pay().cpp());
        assertThat(y.t4().box18()).isZero();
        assertThat(y.notRecovered())
                .containsExactly(new NotRecovered(
                        date(1), p.pay().cpp(), p.pay().ei(), null, p.pay().secondCpp()));
    }

    /**
     * February's $5,000 recovers January's CPP, whose enhanced part (T4127's F5 share, ITA s. 60(e.1)) comes off
     * February's payment (Reg. 100(3)(e): what the employer "deducts or withholds from a payment of remuneration"),
     * so February withholds less than March, the same pay recovering nothing.
     */
    @Test
    void aRecoveryLowersItsPaysTax() {
        var pays = new ArrayList<Paid>(List.of(pay(date(1), "100.00", "3000.00")));
        for (int m = 2; m <= 3; m++) {
            pays.add(pay(date(m), "5000.00", "0"));
        }
        EmployeeYear y = year(pays, List.of());
        Cash february = Objects.requireNonNull(y.pays().get(1).cash());
        assertThat(february.cppRecovered()).isNotNull();
        assertThat(y.pays().get(1).pay().incomeTax())
                .isLessThan(y.pays().get(2).pay().incomeTax());
    }

    /**
     * January's pay short, then $5,000 a month: February recovers January's CPP and EI, one of each, whole (s. 21(4),
     * s. 82(6)), its own CPP and the year to date unmoved by it (T4001: "does not affect the current year-to-date");
     * box 18 holds what the pays deducted, January's EI among them as February recovered it in the year (RC4120: "the
     * EI premiums has to be reported on the T4 slip for the year they were required"), none left not deducted; nothing
     * lapsed.
     */
    @Test
    void theNextPayRecovers() {
        var pays = new ArrayList<Paid>(List.of(pay(date(1), "100.00", "3000.00")));
        for (int m = 2; m <= 12; m++) {
            pays.add(pay(date(m), "5000.00", "0"));
        }
        EmployeeYear y = year(pays, List.of());
        PayResult january = y.pays().getFirst();
        Map<String, String> stub = stub(pays, 1);
        Cash february = Objects.requireNonNull(y.pays().get(1).cash());
        assertThat(Objects.requireNonNull(february.cppRecovered()).amount())
                .isEqualByComparingTo(january.pay().cpp());
        assertThat(Objects.requireNonNull(february.eiRecovered()).amount())
                .isEqualByComparingTo(january.pay().ei());
        assertThat(february.cppRecovered().payDate()).isEqualTo(date(1));
        assertThat(february.lapsed()).isEmpty();
        assertThat(y.t4().box18())
                .isEqualByComparingTo(
                        y.pays().stream().map(p -> p.pay().ei()).reduce(BigDecimal.ZERO, BigDecimal::add));
        assertThat(y.t4().eiNotDeducted()).isZero();
        assertThat(y.notRecovered()).isEmpty();
        assertThat(stub.get("cppRecovered.payDate")).isEqualTo("2026-01-15");
        assertThat(new BigDecimal(stub.get("employerCost")))
                .isEqualByComparingTo(amount("5000.00")
                        .add(y.pays().get(1).pay().employerCpp())
                        .add(y.pays().get(1).pay().employerEi())
                        .subtract(january.pay().cpp())
                        .subtract(january.pay().ei()));
    }

    /** Two short pays, then cash: March recovers January's (the oldest), April February's; never two of a kind. */
    @Test
    void oneOfEachActAPay() {
        var pays = new ArrayList<Paid>(List.of(pay(date(1), "100.00", "3000.00"), pay(date(2), "100.00", "3000.00")));
        for (int m = 3; m <= 6; m++) {
            pays.add(pay(date(m), "5000.00", "0"));
        }
        EmployeeYear y = year(pays, List.of());
        assertThat(Objects.requireNonNull(cash(y, 2).cppRecovered()).payDate()).isEqualTo(date(1));
        assertThat(Objects.requireNonNull(cash(y, 2).eiRecovered()).payDate()).isEqualTo(date(1));
        assertThat(Objects.requireNonNull(cash(y, 3).cppRecovered()).payDate()).isEqualTo(date(2));
        assertThat(cash(y, 4).cppRecovered()).isNull();
    }

    /**
     * The oldest amount doesn't fit what March's cash leaves but February's does: February's is recovered whole, and
     * January's waits (a recovery is "an amount equal to the amount", never a part).
     */
    @Test
    void theOldestThatFitsWhole() {
        EmployeeYear y = year(
                List.of(
                        pay(date(1), "100.00", "10000.00"),
                        pay(date(2), "100.00", "3000.00"),
                        pay(date(3), "400.00", "0")),
                List.of());
        BigDecimal januarysCpp = y.pays().getFirst().pay().cpp();
        Cash march = cash(y, 2);
        assertThat(cash(y, 1).cppNotDeducted())
                .isEqualByComparingTo(y.pays().get(1).pay().cpp());
        assertThat(januarysCpp).isGreaterThan(amount("400.00"));
        assertThat(Objects.requireNonNull(march.cppRecovered()).payDate()).isEqualTo(date(2));
        assertThat(y.notRecovered().getFirst().payDate()).isEqualTo(date(1));
        assertThat(y.notRecovered().getFirst().cpp()).isEqualByComparingTo(januarysCpp);
    }

    /**
     * Interpretation Act s. 28: August 31, 2026's 12 months run to August 31, 2027, that day included, so a pay that
     * day recovers it; a pay on September 1 gives it as a benefit instead (ITA s. 6(1)(a)), in its I and PI. February
     * 29, 2028's run to February 28, 2029.
     */
    @Test
    void twelveMonthsToTheDay() {
        var august = new NotRecovered(LocalDate.parse("2026-08-31"), amount("50.00"), amount("20.00"));
        Employer onTheDay = employer(
                Year.of(2027),
                List.of(
                        pay(LocalDate.parse("2027-01-15"), "0", "0"),
                        pay(LocalDate.parse("2027-08-31"), "5000.00", "0")),
                List.of(august));
        EmployeeYear recovered =
                PayrollYearModel.employee(onTheDay, onTheDay.employees().getFirst());
        assertThat(Objects.requireNonNull(cash(recovered, 1).cppRecovered()).amount())
                .isEqualByComparingTo("50.00");
        assertThat(Objects.requireNonNull(cash(recovered, 1).eiRecovered()).amount())
                .isEqualByComparingTo("20.00");
        Employer dayAfter = employer(
                Year.of(2027),
                List.of(
                        pay(LocalDate.parse("2027-01-15"), "0", "0"),
                        pay(LocalDate.parse("2027-09-01"), "5000.00", "0")),
                List.of(august));
        EmployeeYear lapsed =
                PayrollYearModel.employee(dayAfter, dayAfter.employees().getFirst());
        Cash september = cash(lapsed, 1);
        assertThat(september.cppRecovered()).isNull();
        assertThat(september.lapsed())
                .containsExactly(new PayrollYearModel.Recovered(august.payDate(), amount("70.00"), august.lastDay()));
        assertThat(lapsed.pays().get(1).pay().pensionable()).isEqualByComparingTo("5070.00");
        assertThat(lapsed.pays().get(1).pay().insurable()).isEqualByComparingTo("5000.00");
        assertThat(PayrollYearModel.paths(PayrollYearModel.calculate(dayAfter)))
                .containsEntry("employees[0].pays[1].grossPay", "5070.00")
                .containsEntry("employees[0].pays[1].deductionsNotRecoveredBenefit[0].amount", "70.00");
        assertThat(new NotRecovered(LocalDate.parse("2028-02-29"), BigDecimal.ONE, BigDecimal.ZERO).lastDay())
                .isEqualTo(LocalDate.parse("2029-02-28"));
    }

    /**
     * December 31, 2026's amount with no pay after December 31, 2027: it lapses that day, a pay of its own dated
     * December 31, 2027, in 2027's T4 (box 14 and 26).
     */
    @Test
    void aLapseAfterTheLastPayIsAPayOfItsOwn() {
        Employer e = employer(
                Year.of(2027),
                List.of(pay(LocalDate.parse("2027-06-15"), "0", "0")),
                List.of(new NotRecovered(LocalDate.parse("2026-12-31"), amount("50.00"), amount("20.00"))));
        EmployeeYear y = PayrollYearModel.employee(e, e.employees().getFirst());
        assertThat(y.pays()).hasSize(2);
        assertThat(y.pays().get(1).date()).isEqualTo(LocalDate.parse("2027-12-31"));
        assertThat(Objects.requireNonNull(y.pays().get(1).cash()).ofItsOwn()).isTrue();
        assertThat(y.t4().box14()).isEqualByComparingTo("70.00");
        assertThat(y.t4().box26()).isEqualByComparingTo("70.00");
        assertThat(y.t4().box24()).isZero();
    }

    /**
     * A lapse that is the only remuneration the employer gives the employee in the year (no pays): nothing deducted
     * and no employer's share (T4130), box 14 and 26 alone.
     */
    @Test
    void aLapseAloneDeductsNothing() {
        Employer e = employer(
                Year.of(2027),
                List.of(),
                List.of(new NotRecovered(LocalDate.parse("2026-12-15"), amount("400.00"), amount("30.00"))));
        EmployeeYear y = PayrollYearModel.employee(e, e.employees().getFirst());
        PayResult own = y.pays().getFirst();
        assertThat(own.date()).isEqualTo(LocalDate.parse("2027-12-15"));
        assertThat(own.pay().cpp()).isZero();
        assertThat(own.pay().employerCpp()).isZero();
        assertThat(own.incomeTax()).isZero();
        assertThat(Objects.requireNonNull(own.cash()).taxNotWithheld())
                .isEqualByComparingTo(own.pay().incomeTax());
        assertThat(own.remittance()).isZero();
        assertThat(y.t4().box14()).isEqualByComparingTo("430.00");
        assertThat(y.t4().box26()).isEqualByComparingTo("430.00");
        assertThat(y.t4().box16()).isZero();
    }

    /**
     * A lapse in a year with a later pay is given with it, its CPP and tax on it; that pay short too, its CPP not
     * deducted is the chain's next link.
     */
    @Test
    void aLapseGivenWithAShortPay() {
        var pays = new ArrayList<Paid>();
        for (int m = 1; m <= 6; m++) {
            pays.add(pay(LocalDate.of(2027, m, 15), "100.00", "3000.00"));
        }
        Employer e = employer(
                Year.of(2027),
                pays,
                List.of(new NotRecovered(LocalDate.parse("2026-03-10"), amount("90.00"), amount("0"))));
        EmployeeYear y = PayrollYearModel.employee(e, e.employees().getFirst());
        assertThat(cash(y, 1).lapsed()).isEmpty();
        assertThat(cash(y, 2).lapsed())
                .containsExactly(new PayrollYearModel.Recovered(
                        LocalDate.parse("2026-03-10"), amount("90.00"), LocalDate.parse("2027-03-10")));
        assertThat(y.pays().get(2).pay().cpp())
                .isGreaterThan(y.pays().get(1).pay().cpp());
        assertThat(cash(y, 2).cppNotDeducted())
                .isEqualByComparingTo(y.pays().get(2).pay().cpp());
    }

    /**
     * The employee dies March 20, 2027, short on each of January to March's pays, with September 10, 2026's $90 of CPP
     * open: April's $5,000 owed at the death, paid to the estate, isn't a payment "made to the employee" (CPP Act s.
     * 21(4), EI Act s. 82(6)), so it recovers nothing; each amount's right ended at the death, so each lapses into
     * April's benefit (ITA s. 6(1)(a), 6(15)(a): extinguished then), its last day the death's, none carried.
     */
    @Test
    void aDeathEndsTheRecovery() {
        LocalDate death = LocalDate.parse("2027-03-20");
        var pays = new ArrayList<Paid>();
        for (int m = 1; m <= 3; m++) {
            pays.add(pay(LocalDate.of(2027, m, 15), "100.00", "3000.00"));
        }
        pays.add(pay(LocalDate.parse("2027-04-15"), "5000.00", "0").toBuilder()
                .owedAtDeath(true)
                .build());
        Employer e = employer(
                Year.of(2027),
                pays,
                List.of(new NotRecovered(LocalDate.parse("2026-09-10"), amount("90.00"), amount("0"))));
        Employee dying = e.employees().getFirst().toBuilder().dateOfDeath(death).build();
        EmployeeYear y = PayrollYearModel.employee(
                e.toBuilder().employees(List.of(dying)).build(), dying);
        Cash april = cash(y, 3);
        assertThat(april.cppRecovered()).isNull();
        assertThat(april.eiRecovered()).isNull();
        assertThat(april.lapsed())
                .hasSize(4)
                .allSatisfy(r -> assertThat(r.lastDay()).isEqualTo(death));
        assertThat(april.lapsed().getFirst().payDate()).isEqualTo(LocalDate.parse("2026-09-10"));
        assertThat(y.notRecovered()).isEmpty();
    }

    /**
     * A hand check: January's and February's $100 with
     * $3,000 of benefits, each short of its CPP, and the employee dies March 20, 2026, with no pay after. What's open
     * lapses with the death, $337.46, a pay of its own that day with no cash; its own CPP can't be recovered either
     * (no payment after the death is "made to the employee", CPP Act s. 21(4)), so the employer bears it then, a benefit
     * at the death too (ITA s. 6(1)(a), 6(15)(a)), pensionable in turn (s. 12(1)). March 20 isn't a pay day, so it's
     * no ordinary remuneration (CPP Regulations s. 3) and takes no exemption (s. 5(3)): B = 337.46 + C(B), C 5.95% of
     * B, goes 337.46, 357.54, 358.73, 358.80, 358.81, so PI $358.81 and C $21.35, listed among its benefits on its own
     * day, none carried (the hand check, worked with the monthly $291.66 off, has $340.36 and $2.90).
     */
    @Test
    void aPayOfItsOwnAtTheDeathBearsItsOwnCpp() {
        LocalDate death = LocalDate.parse("2026-03-20");
        Employer e = employer(
                YEAR,
                List.of(
                        pay(LocalDate.parse("2026-01-30"), "100.00", "3000.00"),
                        pay(LocalDate.parse("2026-02-27"), "100.00", "3000.00")),
                List.of());
        Employee dying = e.employees().getFirst().toBuilder().dateOfDeath(death).build();
        EmployeeYear y = PayrollYearModel.employee(
                e.toBuilder().employees(List.of(dying)).build(), dying);
        assertThat(y.pays()).hasSize(3);
        Cash own = cash(y, 2);
        assertThat(own.lapsed().subList(0, own.lapsed().size() - 1).stream()
                        .map(PayrollYearModel.Recovered::amount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("337.46");
        assertThat(own.lapsed().getLast()).isEqualTo(new PayrollYearModel.Recovered(death, amount("21.35"), death));
        assertThat(y.pays().get(2).pay().pensionable()).isEqualByComparingTo("358.81");
        assertThat(y.pays().get(2).pay().cpp()).isEqualByComparingTo("21.35");
        assertThat(own.cppNotDeducted()).isEqualByComparingTo("21.35");
        assertThat(y.notRecovered()).isEmpty();
    }

    /**
     * A hand check, worked from the law: no
     * pays, the employee's own death March 20, 2026 (PayrollRequest.Employee's dateOfDeath). January 30, 2025's $20
     * lapses January 30, 2026, its 12 months' end (Interpretation Act s. 28(c)); May 15's $168.73 and September 30's
     * $50 at the death (CPP Act s. 21(4), EI Act s. 82(6): no later payment is "made to the employee"), one pay of
     * its own of $218.73 that day. The year's only remuneration, so nothing deducted (T4130); box 14 $238.73.
     */
    @Test
    void aLapseAloneEndsAtTheDeath() {
        LocalDate death = LocalDate.parse("2026-03-20");
        Employer e = employer(
                YEAR,
                List.of(),
                List.of(
                        new NotRecovered(LocalDate.parse("2025-01-30"), amount("20.00"), BigDecimal.ZERO),
                        new NotRecovered(LocalDate.parse("2025-05-15"), amount("167.10"), amount("1.63")),
                        new NotRecovered(LocalDate.parse("2025-09-30"), amount("50.00"), BigDecimal.ZERO)));
        Employee dying = e.employees().getFirst().toBuilder().dateOfDeath(death).build();
        Employer dies = e.toBuilder().employees(List.of(dying)).build();
        EmployeeYear y = PayrollYearModel.employee(dies, dying);
        assertThat(y.pays()).extracting(PayResult::date).containsExactly(LocalDate.parse("2026-01-30"), death);
        assertThat(cash(y, 1).lapsed().stream()
                        .map(PayrollYearModel.Recovered::amount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo("218.73");
        assertThat(y.pays()).allSatisfy(p -> assertThat(p.pay().cpp()).isZero());
        assertThat(y.t4().box14()).isEqualByComparingTo("238.73");
        assertThat(y.notRecovered()).isEmpty();
        assertThat(refused(dies)).isEmpty();
    }

    /**
     * The employee's own death refused beside pays (each pay gives it) and, with no pays, outside the request's year
     * (its lapses': September 1, 2025's amount lapses in 2026).
     */
    @Test
    void theEmployeesOwnDeathRefused() {
        Employer paid = employer(YEAR, List.of(pay(date(3), "5000.00", "0")), List.of());
        Employee beside = paid.employees().getFirst().toBuilder()
                .dateOfDeath(LocalDate.parse("2026-05-01"))
                .deathOfItsOwn(true)
                .build();
        assertThat(refused(paid.toBuilder().employees(List.of(beside)).build()))
                .containsExactly("employees[0].dateOfDeath");
        Employer lapses = employer(
                YEAR,
                List.of(),
                List.of(new NotRecovered(LocalDate.parse("2025-09-01"), amount("10.00"), BigDecimal.ZERO)));
        Employee later = lapses.employees().getFirst().toBuilder()
                .dateOfDeath(LocalDate.parse("2027-01-05"))
                .build();
        assertThat(refused(lapses.toBuilder().employees(List.of(later)).build()))
                .containsExactly("employees[0].dateOfDeath");
    }

    /**
     * A hand check, worked from the law: a yearly employee's $1,000 on
     * January 8, 2026. Not on the employee's pay day it's no ordinary remuneration (CPP Regulations s. 3), so s.
     * 5(3)'s rate on all of it, C $59.50; on the pay day, the year's $3,500 exemption leaves nothing.
     */
    @Test
    void aPayNotOnAPayDayTakesNoExemption() {
        Paid paid = pay(LocalDate.parse("2026-01-08"), "1000.00", "0");
        assertThat(yearly(paid.toBuilder().notOnPayDay(true).build())
                        .pays()
                        .getFirst()
                        .pay()
                        .cpp())
                .isEqualByComparingTo("59.50");
        assertThat(yearly(paid).pays().getFirst().pay().cpp()).isZero();
    }

    private static EmployeeYear yearly(Paid paid) {
        Employer e = employer(YEAR, List.of(paid), List.of());
        Employee employee =
                e.employees().getFirst().toBuilder().frequency(Frequency.YEARLY).build();
        return PayrollYearModel.employee(
                e.toBuilder().employees(List.of(employee)).build(), employee);
    }

    /**
     * $3,000 of cash with $2,000 of benefits directing $2,000 of support, $1,000 of union dues and $100 to an RRSP, the
     * employer stating nothing: the tax, CPP and EI whole, then F2 whole; U1 whole with its tax past the cash, so none of
     * it (no Act sizes a part); F, smaller, whole after it. Nothing refused.
     */
    @Test
    void theDirectedEachWholeOrNone() {
        Paid directed = pay(date(1), "3000.00", "2000.00").toBuilder()
                .support(amount("2000.00"))
                .unionDues(amount("1000.00"))
                .rpp(amount("100.00"))
                .build();
        EmployeeYear y = year(List.of(directed), List.of());
        PayResult p = y.pays().getFirst();
        Cash cash = Objects.requireNonNull(p.cash());
        assertThat(cash.notDeducted()).isZero();
        assertThat(cash.taxNotWithheld()).isZero();
        assertThat(p.paid().support()).isEqualByComparingTo("2000.00");
        assertThat(cash.supportNotDeducted()).isZero();
        assertThat(p.paid().unionDues()).isZero();
        assertThat(cash.unionDuesNotDeducted()).isEqualByComparingTo("1000.00");
        assertThat(p.paid().rpp()).isEqualByComparingTo("100.00");
        assertThat(cash.rppNotDeducted()).isZero();
        Map<String, String> stub = stub(List.of(directed), 0);
        assertThat(new BigDecimal(stub.get("netPay"))).isPositive();
        assertThat(stub.get("unionDues")).isEqualTo("0.00");
        assertThat(refused(employer(YEAR, List.of(directed), List.of()))).isEmpty();
        assertThat(y.t4().box44()).isZero();
    }

    /**
     * The same pay, the employer stating it deducted $300 of the union dues and none of the RRSP's $100: U1's $300 as
     * stated, F none, F2 (left out) whole beside them.
     */
    @Test
    void theDirectedAsStated() {
        Paid directed = pay(date(1), "3000.00", "2000.00").toBuilder()
                .support(amount("2000.00"))
                .unionDues(amount("1000.00"))
                .unionDuesNotDeducted(amount("700.00"))
                .rpp(amount("100.00"))
                .rppNotDeducted(amount("100.00"))
                .build();
        PayResult p = year(List.of(directed), List.of()).pays().getFirst();
        Cash cash = Objects.requireNonNull(p.cash());
        assertThat(p.paid().support()).isEqualByComparingTo("2000.00");
        assertThat(p.paid().unionDues()).isEqualByComparingTo("300.00");
        assertThat(cash.unionDuesNotDeducted()).isEqualByComparingTo("700.00");
        assertThat(p.paid().rpp()).isZero();
        assertThat(cash.rppNotDeducted()).isEqualByComparingTo("100.00");
        assertThat(refused(employer(YEAR, List.of(directed), List.of()))).isEmpty();
    }

    /**
     * Stated deductions the cash can't bear are refused on the pay: all of $3,000 of support from $3,000 of cash beside
     * its tax, CPP and EI; and $1 of support stated deducted from a pay whose CPP is short. Left out, the same pays deduct
     * none of the support, and nothing is refused.
     */
    @Test
    void theStatedPastTheCashRefused() {
        Paid all = pay(date(1), "3000.00", "0").toBuilder()
                .support(amount("3000.00"))
                .supportNotDeducted(BigDecimal.ZERO)
                .build();
        Paid shortCpp = pay(date(2), "100.00", "20000.00").toBuilder()
                .support(amount("1.00"))
                .supportNotDeducted(BigDecimal.ZERO)
                .build();
        assertThat(refused(employer(YEAR, List.of(shortCpp, all), List.of())))
                .containsExactlyInAnyOrder("employees[0].pays[0]", "employees[0].pays[1]");
        Paid leftOut = all.toBuilder().supportNotDeducted(null).build();
        Paid leftOutShort = shortCpp.toBuilder().supportNotDeducted(null).build();
        EmployeeYear y = year(List.of(leftOut, leftOutShort), List.of());
        assertThat(refused(employer(YEAR, List.of(leftOut, leftOutShort), List.of())))
                .isEmpty();
        assertThat(cash(y, 0).supportNotDeducted()).isEqualByComparingTo("3000.00");
        assertThat(cash(y, 1).notDeducted()).isPositive();
        assertThat(cash(y, 1).supportNotDeducted()).isEqualByComparingTo("1.00");
    }

    /**
     * $5,000 a month of remuneration, its cash the tax and half the CPP (the rest taxable benefits, so the same tax):
     * nothing states what wasn't deducted, so the CPP, which the cash can't bear whole after the tax, is none of it (no
     * Act sizes a part, CPP Act s. 21(1)), and the EI, which what's left bears whole with the tax worked without the
     * CPP, is deducted whole; February recovers the CPP whole (s. 21(4)).
     */
    @Test
    void aShortPaysSourceDeductionsWholeOrNone() {
        List<Paid> pays = List.of(shortOfHalfTheCpp(), pay(date(2), "5000.00", "0"));
        EmployeeYear y = year(pays, List.of());
        PayResult january = y.pays().getFirst();
        assertThat(cash(y, 0).cppNotDeducted())
                .isEqualByComparingTo(january.pay().cpp());
        assertThat(cash(y, 0).eiNotDeducted()).isZero();
        assertThat(cash(y, 0).taxNotWithheld()).isZero();
        assertThat(Objects.requireNonNull(cash(y, 1).cppRecovered()).amount())
                .isEqualByComparingTo(january.pay().cpp());
        assertThat(refused(employer(YEAR, pays, List.of()))).isEmpty();
    }

    /**
     * The same pay, the employer stating it deducted $10 less than half the CPP: the CPP as stated, its tax a little
     * more than with the whole deducted (less enhanced CPP off the payment, Reg. 100(3)(e)), and the EI, tried with the
     * stated CPP and the tax worked on both, past what's left, so none of it.
     */
    @Test
    void aShortPaysStatedCppAsStated() {
        Paid january = shortOfHalfTheCpp();
        BigDecimal cpp =
                year(List.of(january), List.of()).pays().getFirst().pay().cpp();
        BigDecimal deducted = half(cpp).subtract(amount("10.00"));
        Paid stated = january.toBuilder().cppNotDeducted(cpp.subtract(deducted)).build();
        EmployeeYear y = year(List.of(stated), List.of());
        assertThat(cash(y, 0).cppNotDeducted()).isEqualByComparingTo(cpp.subtract(deducted));
        assertThat(y.pays().getFirst().pay().ei()).isPositive();
        assertThat(cash(y, 0).eiNotDeducted())
                .isEqualByComparingTo(y.pays().getFirst().pay().ei());
        assertThat(refused(employer(YEAR, List.of(stated), List.of()))).isEmpty();
    }

    /**
     * Refused: the same pay stating its CPP deducted whole, which its cash can't bear after the tax (on the pay); a
     * cent more not deducted than its CPP, and a cent of C2 not deducted where it has none (each on its field).
     */
    @Test
    void aShortPaysStatementsRefused() {
        Paid january = shortOfHalfTheCpp();
        BigDecimal cpp =
                year(List.of(january), List.of()).pays().getFirst().pay().cpp();
        assertThat(refused(employer(
                        YEAR,
                        List.of(january.toBuilder()
                                .cppNotDeducted(BigDecimal.ZERO)
                                .build()),
                        List.of())))
                .containsExactly("employees[0].pays[0]");
        assertThat(refused(employer(
                        YEAR,
                        List.of(january.toBuilder()
                                .cppNotDeducted(cpp.add(amount("0.01")))
                                .secondNotDeducted(amount("0.01"))
                                .build()),
                        List.of())))
                .containsExactlyInAnyOrder(
                        "employees[0].pays[0].cppNotDeducted", "employees[0].pays[0].secondAdditionalCppNotDeducted");
    }

    /** January's $5,000 of remuneration, its cash the tax worked with everything deducted and half the CPP. */
    private static Paid shortOfHalfTheCpp() {
        PayResult whole =
                year(List.of(pay(date(1), "5000.00", "0")), List.of()).pays().getFirst();
        BigDecimal cash = whole.pay().incomeTax().add(half(whole.pay().cpp()));
        return pay(
                date(1), cash.toPlainString(), amount("5000.00").subtract(cash).toPlainString());
    }

    private static BigDecimal half(BigDecimal amount) {
        return amount.divide(BigDecimal.TWO, 2, java.math.RoundingMode.DOWN);
    }

    /**
     * February 10, 2025's $10 lapses February 10, 2026, before the year's first pay (March 15) and with no year to date
     * showing an earlier one: enjoyed in the year (ITA s. 6(1)(a), 6(15)(a)), given with that first pay.
     */
    @Test
    void aLapseBeforeTheFirstPayGivenWithIt() {
        Employer e = employer(
                YEAR,
                List.of(pay(date(3), "5000.00", "0")),
                List.of(new NotRecovered(LocalDate.parse("2025-02-10"), amount("10.00"), BigDecimal.ZERO)));
        assertThat(refused(e)).isEmpty();
        assertThat(cash(PayrollYearModel.employee(e, e.employees().getFirst()), 0)
                        .lapsed())
                .containsExactly(new PayrollYearModel.Recovered(
                        LocalDate.parse("2025-02-10"), amount("10.00"), LocalDate.parse("2026-02-10")));
    }

    /**
     * The refusals: an earlier amount dated on the first pay given, one whose 12 months ended before it in the year
     * before, one over its year's maximum, one of nil; two of one date are each a payment's (Settled (3)), not refused.
     */
    @Test
    void theRefusals() {
        LocalDate first = date(3);
        List<NotRecovered> entries = List.of(
                new NotRecovered(first, amount("10.00"), BigDecimal.ZERO),
                new NotRecovered(LocalDate.parse("2024-12-01"), amount("10.00"), BigDecimal.ZERO),
                new NotRecovered(LocalDate.parse("2025-09-01"), amount("10.00"), BigDecimal.ZERO),
                new NotRecovered(LocalDate.parse("2025-09-01"), BigDecimal.ZERO, amount("10.00")),
                new NotRecovered(LocalDate.parse("2025-10-01"), amount("10000.00"), BigDecimal.ZERO),
                new NotRecovered(LocalDate.parse("2025-11-01"), BigDecimal.ZERO, BigDecimal.ZERO),
                new NotRecovered(LocalDate.parse("2025-12-01"), amount("10.00"), amount("10.00")));
        assertThat(refused(employer(YEAR, List.of(pay(first, "5000.00", "0")), entries)))
                .containsExactly(
                        "employees[0].deductionsNotRecovered[0].payDate",
                        "employees[0].deductionsNotRecovered[1].payDate",
                        "employees[0].deductionsNotRecovered[4].cpp",
                        "employees[0].deductionsNotRecovered[5].cpp");
        Employer noPays = employer(
                Year.of(2027),
                List.of(),
                List.of(
                        new NotRecovered(LocalDate.parse("2027-01-05"), amount("10.00"), BigDecimal.ZERO),
                        new NotRecovered(LocalDate.parse("2025-12-05"), amount("10.00"), BigDecimal.ZERO)));
        assertThat(refused(noPays)).containsExactly("employees[0].deductionsNotRecovered[1].payDate");
    }

    /**
     * A hand check: D1 is what the earlier pays required, deducted or not (EI Act s.
     * 82(2), s. 67), and holds March 31's $100 and April 30's $50 not deducted. December 31's $1,500 deducts $22.82
     * (the year's $1,123.07 less D1's $1,100.25) and recovers the $100, the oldest (s. 82(6)). Box 18 is what was
     * deducted (RC4120: "the amount of EI premiums you deducted"): 1,100.25 - 150 + 22.82 + 100 = $1,073.07; the $50
     * not recovered is the year's not deducted; the T4 Summary's employer EI 1.4 times D1 and the pay's $31.95.
     */
    @Test
    void aYearToDatesEiHoldsItsPremiumsNotDeducted() {
        YearToDate before = YearToDate.NONE.toBuilder()
                .remuneration(amount("67500.00"))
                .pensionable(amount("67500.00"))
                .cpp(amount("3800.00"))
                .ei(amount("1100.25"))
                .build();
        Employer e = withYearToDate(
                employer(
                        YEAR,
                        List.of(pay(LocalDate.parse("2026-12-31"), "1500.00", "0")),
                        List.of(
                                new NotRecovered(LocalDate.parse("2026-03-31"), BigDecimal.ZERO, amount("100.00")),
                                new NotRecovered(LocalDate.parse("2026-04-30"), BigDecimal.ZERO, amount("50.00")))),
                before,
                amount("12000.00"));
        e = e.toBuilder()
                .employees(List.of(e.employees().getFirst().toBuilder()
                        .federalClaim(amount("30000.00"))
                        .provincialClaim(amount("30000.00"))
                        .build()))
                .build();
        assertThat(refused(e)).isEmpty();
        EmployeeYear y = PayrollYearModel.employee(e, e.employees().getFirst());
        PayResult p = y.pays().getFirst();
        assertThat(p.eiDeducted()).isEqualByComparingTo("22.82");
        Recovered recovered =
                Objects.requireNonNull(Objects.requireNonNull(p.cash()).eiRecovered());
        assertThat(recovered.amount()).isEqualByComparingTo("100.00");
        assertThat(recovered.payDate()).isEqualTo(LocalDate.parse("2026-03-31"));
        assertThat(y.t4().box18()).isEqualByComparingTo("1073.07");
        assertThat(y.t4().eiNotDeducted()).isEqualByComparingTo("50.00");
        assertThat(y.t4().box16()).isEqualByComparingTo("3871.90");
        assertThat(PayrollYearModel.paths(PayrollYearModel.calculate(e)))
                .containsEntry("employees[0].t4.eiPremiums", "1073.07")
                .containsEntry("employees[0].eiPremiumsNotDeducted", "50.00")
                .containsEntry("t4Summary.employerEi", "1572.30");
    }

    /**
     * payroll/invalid-deductions-not-recovered-year-to-date: D $100, D2 $10 and D1 $50 hold the year's entries, of the
     * pays they're of; 2026's $60 and $60 of C, $20 of C2 and $30 and $30 of EI are more, so the second, which takes
     * each running total past, is refused on all three; 2025's $200 and $100, of the year before, aren't counted.
     */
    @Test
    void theYearsEntriesWithinTheYearToDate() {
        YearToDate before = YearToDate.NONE.toBuilder()
                .remuneration(amount("10000.00"))
                .pensionable(amount("10000.00"))
                .cpp(amount("100.00"))
                .secondCpp(amount("10.00"))
                .ei(amount("50.00"))
                .build();
        Employer e = withYearToDate(
                employer(
                        YEAR,
                        List.of(pay(LocalDate.parse("2026-12-31"), "5000.00", "0")),
                        List.of(
                                new NotRecovered(LocalDate.parse("2025-12-31"), amount("200.00"), amount("100.00")),
                                new NotRecovered(LocalDate.parse("2026-02-27"), amount("60.00"), amount("30.00")),
                                NotRecovered.builder()
                                        .payDate(LocalDate.parse("2026-03-31"))
                                        .cpp(amount("80.00"))
                                        .second(amount("20.00"))
                                        .ei(amount("30.00"))
                                        .build())),
                before,
                BigDecimal.ZERO);
        assertThat(refused(e))
                .containsExactly(
                        "employees[0].deductionsNotRecovered[2].cpp",
                        "employees[0].deductionsNotRecovered[2].secondAdditionalCpp",
                        "employees[0].deductionsNotRecovered[2].eiPremiums");
    }

    /**
     * T4127's L is the "additional tax deductions for the pay period requested by the employee" (TD1; T4001: "more tax
     * deducted from the remuneration they receive"), not Reg. 102's amount: a lapse's pay of its own pays nothing and is
     * no pay period's, so it asks none. July 15, 2025's $300 of CPP lapses July 15, 2026, after the year's last pay
     * (June 15), whose $100 of cash bears none of it, each pay asking $25.
     */
    @Test
    void aLapsesPayOfItsOwnAsksNoAdditionalTax() {
        Employer e = employer(
                YEAR,
                List.of(pay(date(6), "100.00", "3000.00")),
                List.of(new NotRecovered(LocalDate.parse("2025-07-15"), amount("300.00"), BigDecimal.ZERO)));
        e = e.toBuilder()
                .employees(List.of(e.employees().getFirst().toBuilder()
                        .additionalTax(amount("25.00"))
                        .build()))
                .build();
        EmployeeYear y = PayrollYearModel.employee(e, e.employees().getFirst());
        assertThat(y.pays()).hasSize(2);
        assertThat(y.pays().getFirst().pay().tax().l()).isEqualByComparingTo("25.00");
        PayResult own = y.pays().getLast();
        assertThat(Objects.requireNonNull(own.cash()).ofItsOwn()).isTrue();
        assertThat(own.pay().tax().l()).isZero();
        assertThat(own.cash().taxNotWithheld()).isZero();
    }

    /**
     * June 20, 2025's $400 of CPP lapses June 20, 2026, after the year's last pay (June 15): a pay of its own that day,
     * with no cash, whose own CPP isn't deducted; the employee dies September 10, so that amount's right ends then
     * (CPP Act s. 21(4)), a second pay of its own at the death bearing its own CPP in turn, none carried.
     */
    @Test
    void aDeathAfterALapsesPayOfItsOwn() {
        LocalDate death = LocalDate.parse("2026-09-10");
        var pays = new ArrayList<Paid>();
        for (int m = 1; m <= 6; m++) {
            pays.add(pay(date(m), "100.00", "3000.00"));
        }
        Employer e = employer(
                YEAR,
                pays,
                List.of(new NotRecovered(LocalDate.parse("2025-06-20"), amount("400.00"), BigDecimal.ZERO)));
        Employee dying = e.employees().getFirst().toBuilder().dateOfDeath(death).build();
        EmployeeYear y = PayrollYearModel.employee(
                e.toBuilder().employees(List.of(dying)).build(), dying);
        assertThat(y.pays()).hasSize(8);
        Cash june = cash(y, 6);
        assertThat(june.lapsed().getFirst().payDate()).isEqualTo(LocalDate.parse("2025-06-20"));
        assertThat(june.cppNotDeducted()).isPositive();
        Cash atDeath = cash(y, 7);
        assertThat(y.pays().get(7).date()).isEqualTo(death);
        assertThat(atDeath.lapsed())
                .contains(new PayrollYearModel.Recovered(
                        LocalDate.parse("2026-06-20"), june.cppNotDeducted().add(june.eiNotDeducted()), death));
        assertThat(atDeath.lapsed().getLast().payDate()).isEqualTo(death);
        assertThat(y.notRecovered()).isEmpty();
    }

    /**
     * With no pays, the request's year is its first lapse's: December 29, 2029's amounts lapse December 29, 2030, so a
     * cessation of business on December 1, 2031 or of the establishment on October 30, 2031 isn't the year's (each
     * "in the pays' year", Reg. 108(2), EHT Act s. 5(2)), nor is 2030 a year before it subject to the tax.
     */
    @Test
    void theEmployersFactsOfAnotherYear() {
        Employer e = employer(
                Year.of(2031),
                List.of(),
                List.of(new NotRecovered(LocalDate.parse("2029-12-29"), amount("99.55"), amount("123.30"))));
        Employer other = e.toBuilder()
                .remitting(e.remitting().toBuilder()
                        .ceasedBusiness(LocalDate.parse("2031-12-01"))
                        .build())
                .healthTax(e.healthTax().toBuilder()
                        .ceasedEstablishment(LocalDate.parse("2031-10-30"))
                        .yearsSubjectToTax(Set.of(Year.of(2030), Year.of(2026), Year.of(2027)))
                        .build())
                .build();
        assertThat(refused(other))
                .containsExactlyInAnyOrder(
                        "remitting.ceasedBusiness", "payrollTax.ceasedEstablishment", "payrollTax.yearsSubjectToTax");
        assertThat(refused(e)).isEmpty();
    }

    /**
     * T4001 (2025), Recovering CPP contributions: September to December's $23.40, $23.40, $24.10 and $24.70 not
     * deducted, recovered April to July the following year with the current $24.70, $24.70, $25.10 and $25.10, one a
     * pay, oldest first: deductions $48.10, $48.10, $49.20, $49.80. Monthly pays of $706.80 and $713.52 give the
     * current column (CPP Regulations s. 5(2): 5.95% of the pay less the month's $291.66 exemption).
     */
    @Test
    void t4001sCppRecovery() {
        List<String> gross = List.of("706.80", "706.80", "713.52", "713.52");
        var pays = new ArrayList<Paid>();
        for (int k = 0; k < 4; k++) {
            pays.add(pay(LocalDate.of(2026, 4 + k, 15), gross.get(k), "0"));
        }
        List<NotRecovered> entries = List.of(
                new NotRecovered(LocalDate.parse("2025-09-15"), amount("23.40"), BigDecimal.ZERO),
                new NotRecovered(LocalDate.parse("2025-10-15"), amount("23.40"), BigDecimal.ZERO),
                new NotRecovered(LocalDate.parse("2025-11-15"), amount("24.10"), BigDecimal.ZERO),
                new NotRecovered(LocalDate.parse("2025-12-15"), amount("24.70"), BigDecimal.ZERO));
        EmployeeYear y = year(pays, entries);
        List<String> current = List.of("24.70", "24.70", "25.10", "25.10");
        List<String> deduction = List.of("48.10", "48.10", "49.20", "49.80");
        for (int k = 0; k < 4; k++) {
            PayResult p = y.pays().get(k);
            assertThat(p.pay().cpp()).isEqualByComparingTo(current.get(k));
            BigDecimal recovered = Objects.requireNonNull(
                            Objects.requireNonNull(p.cash()).cppRecovered())
                    .amount();
            assertThat(p.cash().cppRecovered().payDate())
                    .isEqualTo(entries.get(k).payDate());
            assertThat(p.pay().cpp().add(recovered)).isEqualByComparingTo(deduction.get(k));
        }
        assertThat(y.t4().box16()).isEqualByComparingTo("99.60");
        assertThat(y.notRecovered()).isEmpty();
    }

    /**
     * T4001 (2025), Recovering EI premiums: September to December's $74.00, $74.00, $78.00 and $75.00, recovered April
     * to July with the current $74.00, $78.00, $80.00 and $80.00: deductions $148.00, $152.00, $158.00, $155.00. The
     * pays are the least cents whose 2026 premium is the current column (SOR/97-33 s. 3).
     */
    @Test
    void t4001sEiRecovery() {
        BigDecimal rate = PayrollModel.tables(PayrollYearModel.probe(YEAR, BigDecimal.ZERO))
                .eiRate();
        List<String> current = List.of("74.00", "78.00", "80.00", "80.00");
        var pays = new ArrayList<Paid>();
        for (int k = 0; k < 4; k++) {
            pays.add(pay(LocalDate.of(2026, 4 + k, 15), insurableFor(amount(current.get(k)), rate), "0"));
        }
        List<NotRecovered> entries = List.of(
                new NotRecovered(LocalDate.parse("2025-09-15"), BigDecimal.ZERO, amount("74.00")),
                new NotRecovered(LocalDate.parse("2025-10-15"), BigDecimal.ZERO, amount("74.00")),
                new NotRecovered(LocalDate.parse("2025-11-15"), BigDecimal.ZERO, amount("78.00")),
                new NotRecovered(LocalDate.parse("2025-12-15"), BigDecimal.ZERO, amount("75.00")));
        EmployeeYear y = year(pays, entries);
        List<String> deduction = List.of("148.00", "152.00", "158.00", "155.00");
        for (int k = 0; k < 4; k++) {
            PayResult p = y.pays().get(k);
            assertThat(p.pay().ei()).isEqualByComparingTo(current.get(k));
            BigDecimal recovered = Objects.requireNonNull(
                            Objects.requireNonNull(p.cash()).eiRecovered())
                    .amount();
            assertThat(p.pay().ei().add(recovered)).isEqualByComparingTo(deduction.get(k));
        }
        assertThat(y.t4().box18()).isEqualByComparingTo("312.00");
    }

    /**
     * Every year the cash bounds: no pay nets below nil; a pay's deductions and net are its cash; what's recovered is
     * within its 12 months; a lapse is past them; and the year's CPP not deducted, recovered and still open add up.
     */
    @Property(tries = com.jagsits.financial.common.specification.Tries.NORMAL)
    void theCashBoundsEveryPay(@ForAll("employers") Employer e) {
        var year = PayrollYearModel.calculate(e);
        if (!year.refused().isEmpty() || !year.healthTax().refused().isEmpty()) {
            return;
        }
        var paths = PayrollYearModel.paths(year);
        for (int i = 0; i < year.employees().size(); i++) {
            EmployeeYear y = year.employees().get(i);
            for (int k = 0; k < y.pays().size(); k++) {
                PayResult p = y.pays().get(k);
                Cash cash = Objects.requireNonNull(p.cash());
                String at = "employees[" + i + "].pays[" + k + "].";
                BigDecimal net = new BigDecimal(paths.get(at + "netPay"));
                assertThat(net).as("%s %s", at, e).isNotNegative();
                assertThat(net.add(new BigDecimal(paths.get(at + "totalDeductions"))))
                        .isEqualByComparingTo(cash.cash());
                for (var r : java.util.Arrays.asList(cash.cppRecovered(), cash.eiRecovered())) {
                    if (r != null) {
                        assertThat(new NotRecovered(r.payDate(), BigDecimal.ZERO, BigDecimal.ZERO)
                                        .recoverableOn(p.date()))
                                .isTrue();
                    }
                }
                for (var r : cash.lapsed()) {
                    LocalDate last = Objects.requireNonNull(r.lastDay());
                    assertThat(last).isBeforeOrEqualTo(r.payDate().plusMonths(12));
                    assertThat(cash.ofItsOwn() ? last.equals(p.date()) : last.isBefore(p.date()))
                            .as("%s %s", at, r)
                            .isTrue();
                }
            }
        }
    }

    @Provide
    Arbitrary<Employer> employers() {
        return PayrollYearDraws.employers(null, e -> PayrollYearDraws.pastTheCash(e));
    }

    private static List<String> refused(Employer e) {
        return PayrollYearModel.calculate(e).refused();
    }

    /** The least cents whose premium at {@code rate} is {@code premium}. */
    private static String insurableFor(BigDecimal premium, BigDecimal rate) {
        BigDecimal x = premium.divide(rate, 2, java.math.RoundingMode.DOWN).subtract(amount("1.00"));
        while (PayrollModel.cents(x.multiply(rate)).compareTo(premium) < 0) {
            x = x.add(amount("0.01"));
        }
        return x.toPlainString();
    }

    private static Cash cash(EmployeeYear y, int k) {
        return Objects.requireNonNull(y.pays().get(k).cash());
    }

    /** The k-th pay's stub by its paths, the employee's year of {@code pays}. */
    private static Map<String, String> stub(List<Paid> pays, int k) {
        var out = new java.util.LinkedHashMap<String, String>();
        String prefix = "employees[0].pays[" + k + "].";
        PayrollYearModel.paths(PayrollYearModel.calculate(employer(YEAR, pays, List.of())))
                .forEach((key, value) -> {
                    if (key.startsWith(prefix)) {
                        out.put(key.substring(prefix.length()), value);
                    }
                });
        return out;
    }

    private static EmployeeYear year(List<Paid> pays, List<NotRecovered> entries) {
        Employer e = employer(YEAR, pays, entries);
        return PayrollYearModel.employee(e, e.employees().getFirst());
    }

    private static LocalDate date(int month) {
        return LocalDate.of(YEAR.getValue(), month, 15);
    }

    private static Paid pay(LocalDate date, String gross, String benefits) {
        return Paid.builder()
                .date(date)
                .grossPay(amount(gross))
                .arrears(BigDecimal.ZERO)
                .benefits(amount(benefits))
                .bonus(BigDecimal.ZERO)
                .nonPeriodic(NonPeriodic.BONUS)
                .rpp(BigDecimal.ZERO)
                .bonusRpp(BigDecimal.ZERO)
                .support(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .owedAtDeath(false)
                .build();
    }

    private static Employer employer(Year year, List<Paid> pays, List<NotRecovered> entries) {
        return Employer.builder()
                .year(year)
                .inflation(BigDecimal.ZERO)
                .employees(List.of(Employee.builder()
                        .frequency(Frequency.MONTHLY)
                        .age(40)
                        .disabledMonths(Set.of())
                        .additionalTax(BigDecimal.ZERO)
                        .northern(BigDecimal.ZERO)
                        .authorized(PayrollModel.Authorized.NONE)
                        .pays(pays)
                        .deductionsNotRecovered(entries)
                        .build()))
                .remitting(Remitting.builder()
                        .compliant(true)
                        .associatedMonthly(Map.of())
                        .build())
                .healthTax(HealthTax.builder()
                        .eligible(true)
                        .groups(List.of())
                        .otherPaid(List.of())
                        .build())
                .build();
    }

    private static Employer withYearToDate(Employer e, YearToDate before, BigDecimal incomeTax) {
        return e.toBuilder()
                .employees(List.of(e.employees().getFirst().toBuilder()
                        .yearToDate(PayrollYearModel.Opening.builder()
                                .factors(before)
                                .incomeTax(incomeTax)
                                .build())
                        .build()))
                .build();
    }

    private static BigDecimal amount(String amount) {
        return new BigDecimal(amount);
    }
}
