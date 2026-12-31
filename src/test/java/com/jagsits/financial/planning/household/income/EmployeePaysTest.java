package com.jagsits.financial.planning.household.income;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.payroll.PayPeriodRequest;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The payroll request the plan's salary pays make: what a short salary's arrears, a dying employee's pay, the
 * employer's benefits and a bonus give.
 */
class EmployeePaysTest implements WithAssertions {

    private static final IncomeId SALARY = IncomeId.of("salary");
    private static final IncomeId BONUS = IncomeId.of("bonus");
    private static final AccountId CHEQUING = AccountId.of("chequing");

    @Test
    void aSalaryPartOwedFromEarlierPaysIsThePaysArrearsNotABonus() {
        var date = LocalDate.parse("2027-02-15");
        var pay = employee(
                        Year.of(2027),
                        sam("1990-01-01"),
                        contributor("1990-01-01", null),
                        Map.of(SALARY, Map.of(date, Money.of(4_000))),
                        payment(date, 6_000))
                .employee()
                .getPays()
                .getFirst();

        assertThat(pay.getArrears()).isEqualByComparingTo(Money.of(4_000));
        assertThat(pay.getGrossPay()).isEqualByComparingTo(Money.of(2_000));
        assertThat(pay.getBonus()).isEqualByComparingTo(Money.ZERO);
    }

    /**
     * Sam, born March 10, 2008, turns 18 in March 2026 and dies July 25: the pay gives the birth date and the death, the
     * facts the payroll calculator works the CPP months from (April to July), not the months.
     */
    @Test
    void thePayGivesTheBirthDateAndTheDeathNotTheMonths() {
        var sam = sam("2008-03-10");

        var pay = employee(
                        Year.of(2026),
                        sam,
                        contributor("2008-03-10", "2026-07-25"),
                        Map.of(),
                        payment(LocalDate.parse("2026-05-25"), 5_000))
                .employee()
                .getPays()
                .getFirst();

        var sent = Json.mapper().valueToTree(pay);
        assertThat(sent.path("birthDate").asString()).isEqualTo("2008-03-10");
        assertThat(sent.path("dateOfDeath").asString()).isEqualTo("2026-07-25");
        assertThat(sent.has("pensionableMonths")).isFalse();
    }

    /** A death after the year isn't the year's: the pay gives none. */
    @Test
    void aDeathAfterTheYearIsntGiven() {
        var pay = employee(
                        Year.of(2026),
                        sam("1990-01-01"),
                        contributor("1990-01-01", "2050-01-01"),
                        Map.of(),
                        payment(LocalDate.parse("2026-05-25"), 5_000))
                .employee()
                .getPays()
                .getFirst();

        assertThat(Json.mapper().valueToTree(pay).has("dateOfDeath")).isFalse();
    }

    /**
     * The employer's benefits shared over the pays as a yearly figure is, by the running total: $0.10 over twelve
     * monthly pays, through each $0.10 × k ÷ 12 at the cent, half up ($0.01, $0.02, $0.03, $0.03, $0.04, ... $0.10), so
     * each pay gives a cent or none and none is negative (each pay $0.01 half up would leave the last -$0.01).
     */
    @Test
    void benefitsOverThePaysNeverGoNegative() {
        var pays = IntStream.rangeClosed(1, 12)
                .mapToObj(month -> payment(LocalDate.of(2027, month, 15), 5_000))
                .toArray(IncomePayment[]::new);

        var benefits = employee(
                        Year.of(2027),
                        sam("1990-01-01"),
                        contributor("1990-01-01", null),
                        Map.of(),
                        Money.of("0.10"),
                        Map.of(),
                        pays)
                .employee()
                .getPays()
                .stream()
                .map(PayPeriodRequest::getTaxableBenefits)
                .toList();

        assertThat(benefits)
                .containsExactly(Stream.of(
                                "0.01", "0.01", "0.01", "0.00", "0.01", "0.01", "0.01", "0.01", "0.01", "0.00", "0.01",
                                "0.01")
                        .map(Money::of)
                        .toArray(Money[]::new));
    }

    /**
     * A bonus is a pay of its own with no gross pay on its own date, after the salary's pay of the same day, at the
     * salary's pay periods (Income Tax Regulations s. 103(2)(a)(ii)), given none of the benefits; its pay period's pay
     * is the salary's pay it falls after, within the period (s. 103(2)(a)(i)), none before the first or past the last's.
     */
    @Test
    void aBonusIsAPayOfItsOwnInItsPayPeriodsPay() {
        var employee = employee(
                Year.of(2027),
                sam("1990-01-01"),
                contributor("1990-01-01", null),
                Map.of(),
                Money.of(100),
                Map.of(),
                payment(LocalDate.parse("2027-05-01"), 400, BONUS),
                payment(LocalDate.parse("2027-06-15"), 2_500, BONUS),
                payment(LocalDate.parse("2027-06-15"), 5_000),
                payment(LocalDate.parse("2027-07-14"), 1_000, BONUS),
                payment(LocalDate.parse("2027-07-15"), 5_000),
                payment(LocalDate.parse("2027-08-14"), 700, BONUS),
                payment(LocalDate.parse("2027-08-15"), 300, BONUS));
        var pays = employee.employee().getPays();

        assertThat(pays)
                .extracting(PayPeriodRequest::getGrossPay, PayPeriodRequest::getBonus)
                .containsExactly(
                        tuple(Money.ZERO, Money.of(400)),
                        tuple(Money.of(5_000), Money.ZERO),
                        tuple(Money.ZERO, Money.of(2_500)),
                        tuple(Money.ZERO, Money.of(1_000)),
                        tuple(Money.of(5_000), Money.ZERO),
                        tuple(Money.ZERO, Money.of(700)),
                        tuple(Money.ZERO, Money.of(300)));
        assertThat(pays).allMatch(p -> p.getFrequency() == Frequency.MONTHLY);
        assertThat(pays.get(1).getTaxableBenefits().plus(pays.get(4).getTaxableBenefits()))
                .isEqualTo(Money.of(100));
        // June 15 to July 14 is June's pay period, July 15 to August 14 July's; May 1 is before the salary's first pay,
        // August 15 a month after its last.
        var june = employee.pays().get(1);
        var july = employee.pays().get(4);
        assertThat(employee.periodPays())
                .containsOnlyKeys(
                        employee.pays().get(2),
                        employee.pays().get(3),
                        employee.pays().get(5));
        assertThat(employee.periodPays().get(employee.pays().get(2))).isSameAs(june);
        assertThat(employee.periodPays().get(employee.pays().get(3))).isSameAs(june);
        assertThat(employee.periodPays().get(employee.pays().get(5))).isSameAs(july);
        assertThat(employee.lastPays()).containsEntry(SALARY, july);
    }

    /**
     * A January bonus before the salary's first pay of the year falls in the period of the year before's last pay (s.
     * 103(2)(a)(i) has no "in the year"): its regular remuneration is that pay's, as the year before's payroll gave it;
     * past that period, none.
     */
    @Test
    void aJanuaryBonusTakesTheYearBeforesLastPay() {
        var december = PayPeriodRequest.RegularRemuneration.builder()
                .grossPay(Money.of(5_000))
                .enhancedCpp(Money.of("47.08"))
                .build();
        var employee = employee(
                Year.of(2027),
                sam("1990-01-01"),
                contributor("1990-01-01", null),
                Map.of(),
                Money.ZERO,
                Map.of(
                        SALARY,
                        PayrollRequests.LastPay.builder()
                                .date(LocalDate.parse("2026-12-15"))
                                .regular(december)
                                .build()),
                payment(LocalDate.parse("2027-01-10"), 1_000, BONUS),
                payment(LocalDate.parse("2027-01-15"), 600, BONUS),
                payment(LocalDate.parse("2027-01-15"), 5_000));
        var pays = employee.employee().getPays();

        assertThat(pays.get(0)).isEqualTo(pays.get(0).withPayPeriodRegularRemuneration(december));
        assertThat(pays.get(2).getBonus()).isEqualTo(Money.of(600));
        assertThat(pays.get(2)).isEqualTo(pays.get(2).withPayPeriodRegularRemuneration(null));
        assertThat(employee.periodPays()).containsOnlyKeys(employee.pays().get(2));
    }

    /**
     * Two RRSP pays deducted with one salary pay are its premium, T4127's F, directed whole; where the payroll
     * calculator deducts less (its CPP, EI and tax past the salary's cash), each goes in whole while what's deducted
     * covers it, the later bearing the rest.
     */
    @Test
    void rrspPaysDeductedWithAPayGoInWholeOrNotAtAll() {
        var rrsp = AccountId.of("rrsp");
        var first = payment(LocalDate.parse("2027-02-10"), 3_000).withToAccountId(rrsp);
        var second = payment(LocalDate.parse("2027-02-12"), 2_000).withToAccountId(rrsp);
        var salary = payment(LocalDate.parse("2027-02-15"), 10);
        var employee = new PayrollRequests(
                        LocalDate.parse("2027-01-01"),
                        Set.of(rrsp),
                        Set.of(),
                        Map.of(),
                        Map.of(SALARY, employment(Frequency.MONTHLY, false, null)),
                        IncomeProjector.ExcludedEmployment.NONE)
                .employee(
                        Year.of(2027),
                        sam("1990-01-01"),
                        contributor("1990-01-01", null),
                        List.of(first, second, salary),
                        Money.ZERO,
                        Map.of());

        assertThat(employee.pays()).containsExactly(salary);
        assertThat(employee.employee().getPays().getFirst().getRegisteredPlanContributions())
                .isEqualTo(Money.of(5_000));
        var deducted = employee.intoRrspSent(List.of(Money.of(5_000)));
        assertThat(deducted.get(first)).isEqualTo(Money.of(3_000));
        assertThat(deducted.get(second)).isEqualTo(Money.of(2_000));
        var notDeducted = employee.intoRrspSent(List.of(Money.ZERO));
        assertThat(notDeducted.get(first)).isEqualTo(Money.ZERO);
        assertThat(notDeducted.get(second)).isEqualTo(Money.ZERO);
    }

    /**
     * A quarterly salary from the employer of a monthly one is paid for its own quarter, not the pay period's
     * employment (CPP Regulations s. 3), so it's no ordinary remuneration on the monthly salary's pay day either: not
     * on a pay day, so no pay period's: the payroll calculator's one-pay-period check of same-day pays (OnePayrollYear)
     * leaves it out.
     */
    @Test
    void aLongerSalaryOfTheEmployerIsNotThePayPeriods() {
        var quarterly = IncomeId.of("quarterly");
        var date = LocalDate.parse("2027-03-31");
        var employee = new PayrollRequests(
                        LocalDate.parse("2027-01-01"),
                        Set.of(),
                        Set.of(),
                        Map.of(),
                        Map.of(
                                SALARY,
                                employment(Frequency.MONTHLY, false, null),
                                quarterly,
                                employment(Frequency.QUARTERLY, false, null)),
                        IncomeProjector.ExcludedEmployment.NONE)
                .employee(
                        Year.of(2027),
                        sam("1990-01-01"),
                        contributor("1990-01-01", null),
                        List.of(payment(date, 5_000), payment(date, 3_000, quarterly)),
                        Money.ZERO,
                        Map.of());
        var pays = employee.employee().getPays();

        assertThat(pays).extracting(PayPeriodRequest::isNotOnPayDay).containsExactly(false, true);
        assertThat(pays)
                .extracting(PayPeriodRequest::getFrequency)
                .containsExactly(Frequency.MONTHLY, Frequency.QUARTERLY);
    }

    /**
     * A yearly salary paid in June, before the employer's monthly salary starts in December, is the only salary being
     * paid then: its day is the employee's pay day and its year the usual pay period (CPP Regulations s. 3), so it's
     * ordinary remuneration with the year's share of the basic exemption, not s. 5(3)'s
     * (`salary-rrsp-pay-after-last`).
     */
    @Test
    void aLongerSalaryPaidBeforeTheShorterStartsIsThePayPeriods() {
        var monthly = IncomeId.of("monthly");
        var employee = new PayrollRequests(
                        LocalDate.parse("2026-01-01"),
                        Set.of(),
                        Set.of(),
                        Map.of(),
                        Map.of(
                                SALARY,
                                employment(Frequency.YEARLY, false, null),
                                monthly,
                                employment(Frequency.MONTHLY, false, null)),
                        IncomeProjector.ExcludedEmployment.NONE)
                .employee(
                        Year.of(2026),
                        sam("1976-01-01"),
                        contributor("1976-01-01", null),
                        List.of(
                                payment(LocalDate.parse("2026-06-15"), 12_000),
                                payment(LocalDate.parse("2026-12-15"), 1_000, monthly)),
                        Money.ZERO,
                        Map.of());

        assertThat(employee.employee().getPays())
                .extracting(PayPeriodRequest::isNotOnPayDay)
                .containsExactly(false, false);
    }

    /**
     * Two monthly salaries of one employer, the first listed paid on the 30th, the other on the 15th: the pay period is
     * the first's, so each pay of the other names the first's next pay day after it as its pay period's (CPP
     * Regulations s. 3, `payDay`), where it falls before the pay's own next date; before the first's first pay and
     * after its last, its own period's.
     */
    @Test
    void anotherSalaryOfTheFrequencyNamesTheFirstListedsPayDay() {
        var second = IncomeId.of("second");
        var employments = new LinkedHashMap<IncomeId, IncomeEmployment>();
        employments.put(SALARY, employment(Frequency.MONTHLY, false, null));
        employments.put(second, employment(Frequency.MONTHLY, false, null));
        var employee = new PayrollRequests(
                        LocalDate.parse("2026-01-01"),
                        Set.of(),
                        Set.of(),
                        Map.of(),
                        employments,
                        IncomeProjector.ExcludedEmployment.NONE)
                .employee(
                        Year.of(2026),
                        sam("1976-01-01"),
                        contributor("1976-01-01", null),
                        List.of(
                                payment(LocalDate.parse("2026-05-15"), 1_000, second),
                                payment(LocalDate.parse("2026-06-15"), 1_000, second),
                                payment(LocalDate.parse("2026-06-30"), 3_000),
                                payment(LocalDate.parse("2026-07-15"), 1_000, second),
                                payment(LocalDate.parse("2026-07-30"), 3_000),
                                payment(LocalDate.parse("2026-08-15"), 1_000, second)),
                        Money.ZERO,
                        Map.of());

        assertThat(employee.employee().getPays())
                .extracting(pay -> Json.mapper().valueToTree(pay).path("payDay").asString(""))
                .containsExactly("", "2026-06-30", "", "2026-07-30", "", "");
    }

    /**
     * A plan corporation's salary is EI-exempt on the pays its employee controls more than 40% of its voting shares on
     * (EI Act s. 5(2)(b)), each pay's own: from July 1 here, the June pay insurable and the July pay not; the tick
     * exempts every pay.
     */
    @Test
    void aPlanCorporationsSalaryIsExemptOnThePaysItsEmployeeControlsIt() {
        var corporation = CorporationId.of("opco");
        var paid = employment(Frequency.MONTHLY, false, null).toBuilder()
                .employer(Employer.builder().corporationId(corporation).build())
                .payerId(corporation)
                .build();
        IncomeProjector.ExcludedEmployment fromJuly = (person, payer, day, _) -> person.equals(PersonId.of("p1"))
                && payer.equals(corporation)
                && !day.isBefore(LocalDate.parse("2026-07-01"));
        List<IncomePayment> pays =
                List.of(payment(LocalDate.parse("2026-06-15"), 3_000), payment(LocalDate.parse("2026-07-15"), 3_000));

        var held = new PayrollRequests(
                        LocalDate.parse("2026-01-01"), Set.of(), Set.of(), Map.of(), Map.of(SALARY, paid), fromJuly)
                .employee(
                        Year.of(2026), sam("1976-01-01"), contributor("1976-01-01", null), pays, Money.ZERO, Map.of());
        var ticked = new PayrollRequests(
                        LocalDate.parse("2026-01-01"),
                        Set.of(),
                        Set.of(),
                        Map.of(),
                        Map.of(SALARY, paid.toBuilder().eiExempt(true).build()),
                        IncomeProjector.ExcludedEmployment.NONE)
                .employee(
                        Year.of(2026), sam("1976-01-01"), contributor("1976-01-01", null), pays, Money.ZERO, Map.of());

        assertThat(held.employee().getPays())
                .extracting(PayPeriodRequest::isEiExempt)
                .containsExactly(false, true);
        assertThat(ticked.employee().getPays())
                .extracting(PayPeriodRequest::isEiExempt)
                .containsExactly(true, true);
    }

    /**
     * Two monthly salaries all year, one paid on the 15th and one on the 30th (February's the 28th), in either order
     * listed: the 30th's pays fall latest in the cycle, so each 15th's pay names that month's: twelve pay periods, as
     * many as the frequency has, never thirteen (CPP Regulations s. 3, s. 5(2): one basic exemption a pay period).
     */
    @Test
    void thePayPeriodsAreTheLatestSalarysWhateverTheOrderListed() {
        var fifteenth = IncomeId.of("fifteenth");
        var thirtieth = IncomeId.of("thirtieth");
        var pays = new ArrayList<IncomePayment>();
        for (int month = 1; month <= 12; month++) {
            var date = LocalDate.of(2026, month, 15);
            pays.add(payment(date, 1_000, fifteenth));
            pays.add(payment(date.withDayOfMonth(Math.min(30, date.lengthOfMonth())), 3_000, thirtieth));
        }
        var expected = pays.stream()
                .map(p -> p.getIncomeId().equals(fifteenth)
                        ? p.date()
                                .withDayOfMonth(Math.min(30, p.date().lengthOfMonth()))
                                .toString()
                        : "")
                .toList();

        for (var listed : List.of(List.of(fifteenth, thirtieth), List.of(thirtieth, fifteenth))) {
            var employments = new LinkedHashMap<IncomeId, IncomeEmployment>();
            listed.forEach(id -> employments.put(id, employment(Frequency.MONTHLY, false, null)));
            var given = new PayrollRequests(
                            LocalDate.parse("2026-01-01"),
                            Set.of(),
                            Set.of(),
                            Map.of(),
                            employments,
                            IncomeProjector.ExcludedEmployment.NONE)
                    .employee(
                            Year.of(2026),
                            sam("1976-01-01"),
                            contributor("1976-01-01", null),
                            pays,
                            Money.ZERO,
                            Map.of())
                    .employee()
                    .getPays();

            assertThat(given)
                    .extracting(
                            pay -> Json.mapper().valueToTree(pay).path("payDay").asString(""))
                    .containsExactlyElementsOf(expected);
        }
    }

    /**
     * A monthly salary paid while a bi-weekly one is, paid for its own longer period ({@code notOnPayDay}), is no pay
     * period's payment, so names no pay day, though another monthly salary's pay falls after it.
     */
    @Test
    void aPayForItsOwnLongerPeriodNamesNoPayDay() {
        var biweekly = IncomeId.of("biweekly");
        var fifth = IncomeId.of("fifth");
        var employments = new LinkedHashMap<IncomeId, IncomeEmployment>();
        employments.put(biweekly, employment(Frequency.BIWEEKLY, false, null));
        employments.put(SALARY, employment(Frequency.MONTHLY, false, null));
        employments.put(fifth, employment(Frequency.MONTHLY, false, null));
        var pays = employee(
                        employments,
                        payment(LocalDate.parse("2026-06-01"), 2_000, biweekly),
                        payment(LocalDate.parse("2026-06-05"), 500, fifth),
                        payment(LocalDate.parse("2026-06-15"), 1_000),
                        payment(LocalDate.parse("2026-06-15"), 2_000, biweekly),
                        payment(LocalDate.parse("2026-06-29"), 2_000, biweekly))
                .employee()
                .getPays();

        assertThat(pays).extracting(PayPeriodRequest::isNotOnPayDay).containsExactly(false, true, true, false, false);
        assertThat(pays)
                .extracting(pay -> Json.mapper().valueToTree(pay).path("payDay").asString(""))
                .containsOnly("");
    }

    private static PayrollRequests.EmployeePays employee(
            Map<IncomeId, IncomeEmployment> employments, IncomePayment... pays) {
        return new PayrollRequests(
                        LocalDate.parse("2026-01-01"),
                        Set.of(),
                        Set.of(),
                        Map.of(),
                        employments,
                        IncomeProjector.ExcludedEmployment.NONE)
                .employee(
                        Year.of(2026),
                        sam("1976-01-01"),
                        contributor("1976-01-01", null),
                        List.of(pays),
                        Money.ZERO,
                        Map.of());
    }

    private static PayrollDeductionCalculator.Contributor contributor(String birthDate, @Nullable String death) {
        return PayrollDeductionCalculator.Contributor.builder()
                .birthDate(LocalDate.parse(birthDate))
                .dateOfDeath(death == null ? null : LocalDate.parse(death))
                .build();
    }

    private static PayrollRequests.EmployeePays employee(
            Year year,
            Taxpayer person,
            PayrollDeductionCalculator.Contributor contributor,
            Map<IncomeId, Map<LocalDate, Money>> arrears,
            IncomePayment... pays) {
        return employee(year, person, contributor, arrears, Money.ZERO, Map.of(), pays);
    }

    private static PayrollRequests.EmployeePays employee(
            Year year,
            Taxpayer person,
            PayrollDeductionCalculator.Contributor contributor,
            Map<IncomeId, Map<LocalDate, Money>> arrears,
            Money benefits,
            Map<IncomeId, PayrollRequests.LastPay> lastYear,
            IncomePayment... pays) {
        return new PayrollRequests(
                        LocalDate.parse(year + "-01-01"),
                        Set.of(),
                        Set.of(),
                        arrears,
                        Map.of(
                                SALARY,
                                employment(Frequency.MONTHLY, true, null),
                                BONUS,
                                employment(Frequency.MONTHLY, true, SALARY)),
                        IncomeProjector.ExcludedEmployment.NONE)
                .employee(year, person, contributor, List.of(pays), benefits, lastYear);
    }

    private static IncomeEmployment employment(Frequency frequency, boolean eiExempt, @Nullable IncomeId bonusToId) {
        return IncomeEmployment.builder()
                .employer(Employer.builder().incomeId(SALARY).build())
                .frequency(frequency)
                .eiExempt(eiExempt)
                .bonusToId(bonusToId)
                .build();
    }

    private static IncomePayment payment(LocalDate date, long gross) {
        return payment(date, gross, SALARY);
    }

    private static IncomePayment payment(LocalDate date, long gross, IncomeId incomeId) {
        return IncomePayment.builder()
                .date(date)
                .incomeId(incomeId)
                .personId(PersonId.of("p1"))
                .type(IncomePayment.Type.SALARY)
                .gross(Money.of(gross))
                .net(Money.of(gross))
                .toAccountId(CHEQUING)
                .build();
    }

    private static Taxpayer sam(String birthDate) {
        return Taxpayer.builder()
                .id(PersonId.of("p1"))
                .name("Sam")
                .birthDate(LocalDate.parse(birthDate))
                .retirementDate(LocalDate.parse("2060-01-01"))
                .lifeExpectancy(90)
                .residences(List.of(Residence.builder()
                        .from(LocalDate.MIN)
                        .province(Province.ON)
                        .build()))
                .build();
    }
}
