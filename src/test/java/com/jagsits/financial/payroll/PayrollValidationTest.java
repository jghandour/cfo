package com.jagsits.financial.payroll;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.payroll.PayPeriodRequest.AuthorizedDeductions;
import com.jagsits.financial.payroll.PayPeriodRequest.BonusType;
import com.jagsits.financial.payroll.PayPeriodRequest.DeductionNotRecovered;
import com.jagsits.financial.payroll.PayPeriodRequest.RegularRemuneration;
import com.jagsits.financial.payroll.PayPeriodRequest.YearToDate;
import com.jagsits.financial.payroll.PayrollRequest.AssociatedGroup;
import com.jagsits.financial.payroll.PayrollRequest.Employee;
import com.jagsits.financial.payroll.PayrollRequest.Member;
import com.jagsits.financial.payroll.PayrollRequest.OtherEmployer;
import com.jagsits.financial.payroll.PayrollRequest.OtherRemuneration;
import com.jagsits.financial.payroll.PayrollRequest.PastYear;
import com.jagsits.financial.payroll.PayrollRequest.PayrollTaxFacts;
import com.jagsits.financial.payroll.PayrollRequest.WoundUp;
import java.math.BigDecimal;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** What the payroll request's constraints and calculator refuse, each on its field with its message. */
class PayrollValidationTest implements WithAssertions {

    private static Set<ValidationError> errors(PayrollRequest request) {
        try {
            PayrollTestUtils.calculate(request);
            return Set.of();
        } catch (InvalidRequestException e) {
            return e.getErrors();
        }
    }

    private static ValidationError error(String field, String message) {
        return ValidationError.of(field, message);
    }

    private static YearMonth month(String yearMonth) {
        return YearMonth.parse(yearMonth);
    }

    private static PayPeriodRequest.PayPeriodRequestBuilder monthlyPay(String grossPay) {
        return PayPeriodRequest.builder()
                .year(Year.of(2026))
                .frequency(Frequency.MONTHLY)
                .grossPay(money(grossPay))
                .age(40);
    }

    private static PayrollRequest singlePay(PayPeriodRequest pay) {
        return PayrollRequest.builder()
                .employees(List.of(Employee.builder().pays(List.of(pay)).build()))
                .build();
    }

    private static PayrollTaxFacts.PayrollTaxFactsBuilder ehtWith600k() {
        return PayrollTaxFacts.builder()
                .establishmentDays(146)
                .otherRemuneration(List.of(OtherRemuneration.builder()
                        .paid(day("2026-06-30"))
                        .amount(money("600000"))
                        .build()));
    }

    @Test
    void refusesBonusAndRegisteredPlanDeductionInconsistencies() {
        var authorized =
                AuthorizedDeductions.builder().supportPayments(money("1200")).build();
        var pays = new ArrayList<PayPeriodRequest>();
        pays.add(monthlyPay("3000")
                .age(30)
                .bonus(money("500"))
                .bonusRegisteredPlanContributions(money("500.01"))
                .authorizedDeductions(authorized)
                .authorizedDeductionsPaysLeft(13)
                .build());
        pays.add(monthlyPay("3000")
                .age(30)
                .registeredPlanContributions(money("100"))
                .rppContributions(money("100.01"))
                .authorizedDeductions(authorized)
                .build());
        for (int i = 0; i < 10; i++) {
            pays.add(monthlyPay("3000").age(30).authorizedDeductions(authorized).build());
        }
        var employee = Employee.builder()
                .yearToDate(YearToDate.builder()
                        .bonuses(Money.ZERO)
                        .bonusesRegisteredPlanContributions(money("100"))
                        .bonusesNonCashBenefits(money("100"))
                        .build())
                .pays(pays)
                .build();

        assertThat(errors(PayrollRequest.builder().employees(List.of(employee)).build()))
                .containsExactlyInAnyOrder(
                        error(
                                "employees[0].pays[0].authorizedDeductionsPaysLeft",
                                "must not be more than the pays in the year"),
                        error(
                                "employees[0].yearToDate.bonusesNonCashBenefits",
                                "must not be more than the bonuses they're part of"),
                        error(
                                "employees[0].yearToDate.bonusesRegisteredPlanContributions",
                                "must not be more than the bonuses they're deducted from"),
                        error(
                                "employees[0].pays[0].bonusRegisteredPlanContributions",
                                "must not be more than the bonus they're deducted from"),
                        error(
                                "employees[0].pays[1].rppContributions",
                                "must not be more than registeredPlanContributions and"
                                        + " bonusRegisteredPlanContributions, which include it"));
    }

    @Test
    void refusesCeasedBusinessOutsideYearAndEstablishmentDaysPastCeased() {
        var request = PayrollRequest.builder()
                .remitting(PayrollRequest.Remitting.builder()
                        .ceasedBusiness(day("2025-12-31"))
                        .build())
                .payrollTax(PayrollTaxFacts.builder()
                        .ceasedEstablishment(day("2026-06-30"))
                        .establishmentDays(200)
                        .build())
                .employees(List.of(Employee.builder()
                        .pays(List.of(
                                monthlyPay("5000").payDate(day("2026-06-25")).build()))
                        .build()))
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("payrollTax.establishmentDays", "must not be more than the days to ceasedEstablishment"),
                        error("remitting.ceasedBusiness", "must be in the pays' year"));
    }

    @Test
    void refusesCppStopElectionOutsideEligibleMonths() {
        var request = singlePay(PayPeriodRequest.builder()
                .year(Year.of(2026))
                .frequency(Frequency.MONTHLY)
                .grossPay(money("5000"))
                .birthDate(day("1961-05-15"))
                .cppElectedToStop(month("2026-04"))
                .build());

        assertThat(errors(request))
                .containsExactly(error(
                        "employees[0].pays[0].cppElectedToStop",
                        "must be from the month of the day after the 65th birthday to that of the day before the"
                                + " 70th"));
    }

    @Test
    void refusesInvalidCppElectionRevocations() {
        String validRange =
                "must be in a year after an election to stop can first be made, and before the 70th" + " birthday";
        var request = PayrollRequest.builder()
                .employees(List.of(
                        Employee.builder()
                                .pays(List.of(monthlyPay("5000")
                                        .age(67)
                                        .cppElectionRevoked(month("2025-04"))
                                        .build()))
                                .build(),
                        Employee.builder()
                                .pays(List.of(monthlyPay("5000")
                                        .age(67)
                                        .cppElectionRevoked(month("2026-04"))
                                        .cppElectedToStop(month("2026-02"))
                                        .build()))
                                .build(),
                        Employee.builder()
                                .pays(List.of(PayPeriodRequest.builder()
                                        .year(Year.of(2026))
                                        .frequency(Frequency.MONTHLY)
                                        .grossPay(money("5000"))
                                        .birthDate(day("1960-12-31"))
                                        .cppElectionRevoked(month("2026-03"))
                                        .build()))
                                .build(),
                        Employee.builder()
                                .pays(List.of(monthlyPay("5000")
                                        .age(65)
                                        .cppElectionRevoked(month("2026-06"))
                                        .build()))
                                .build(),
                        Employee.builder()
                                .pays(List.of(PayPeriodRequest.builder()
                                        .year(Year.of(2026))
                                        .frequency(Frequency.MONTHLY)
                                        .grossPay(money("5000"))
                                        .birthDate(day("1956-08-10"))
                                        .cppElectionRevoked(month("2026-09"))
                                        .build()))
                                .build(),
                        Employee.builder()
                                .pays(List.of(monthlyPay("5000")
                                        .age(67)
                                        .dateOfDeath(day("2026-05-20"))
                                        .cppElectionRevoked(month("2026-07"))
                                        .build()))
                                .build(),
                        Employee.builder()
                                .pays(List.of(monthlyPay("5000")
                                        .age(67)
                                        .cppElectionRevoked(month("2026-04"))
                                        .cppStopped(true)
                                        .build()))
                                .build(),
                        Employee.builder()
                                .pays(List.of(monthlyPay("5000")
                                        .age(70)
                                        .pensionableMonths(5)
                                        .cppElectionRevoked(month("2026-10"))
                                        .build()))
                                .build()))
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("employees[5].pays[0].cppElectionRevoked", "must not be after the month of the death"),
                        error("employees[0].pays[0].cppElectionRevoked", "must be in the pay's year"),
                        error("employees[2].pays[0].cppElectionRevoked", validRange),
                        error("employees[3].pays[0].cppElectionRevoked", validRange),
                        error("employees[4].pays[0].cppElectionRevoked", validRange),
                        error(
                                "employees[1].pays[0].cppElectionRevoked",
                                "must not be given with cppElectedToStop: an election isn't made and revoked in one"
                                        + " year"),
                        error("employees[7].pays[0].cppElectionRevoked", validRange),
                        error(
                                "employees[6].pays[0].cppStopped",
                                "must not be true with cppElectionRevoked: the revocation gives the months the"
                                        + " election was in effect"));
    }

    @Test
    void refusesMissingPensionableMonthsAtAge70WithoutBirthDate() {
        var request = singlePay(monthlyPay("5000").age(70).build());

        assertThat(errors(request))
                .containsExactly(error(
                        "employees[0].pays[0].pensionableMonths",
                        "must not be null without a birthDate in the year of the 18th or 70th birthday"));
    }

    @Test
    void refusesCppStoppedBefore65OrBeforeItsEffect() {
        assertThat(errors(singlePay(PayPeriodRequest.builder()
                        .year(Year.of(2026))
                        .frequency(Frequency.MONTHLY)
                        .grossPay(money("5000"))
                        .birthDate(day("1962-03-15"))
                        .cppStopped(true)
                        .build())))
                .containsExactly(error(
                        "employees[0].pays[0].cppStopped", "must not be true before the year of the 65th birthday"));

        var beforeEffect = PayrollRequest.builder()
                .employees(List.of(
                        Employee.builder()
                                .pays(List.of(PayPeriodRequest.builder()
                                        .year(Year.of(2026))
                                        .frequency(Frequency.MONTHLY)
                                        .grossPay(money("5000"))
                                        .birthDate(day("1961-11-10"))
                                        .payDate(day("2026-01-31"))
                                        .cppStopped(true)
                                        .build()))
                                .build(),
                        Employee.builder()
                                .pays(List.of(PayPeriodRequest.builder()
                                        .year(Year.of(2026))
                                        .frequency(Frequency.MONTHLY)
                                        .grossPay(money("5000"))
                                        .birthDate(day("1961-03-15"))
                                        .cppStopped(true)
                                        .build()))
                                .build()))
                .build();

        assertThat(errors(beforeEffect))
                .containsExactlyInAnyOrder(
                        error(
                                "employees[0].pays[0].cppStopped",
                                "must not be true on a pay dated before an election made after the 65th birthday has"
                                        + " effect"),
                        error(
                                "employees[1].pays[0].cppStopped",
                                "must not be true on an undated pay in the year of the 65th birthday: an election made"
                                        + " in it is cppElectedToStop"));
    }

    @Test
    void refusesInvalidDaysInPayPeriod() {
        var request = PayrollRequest.builder()
                .employees(List.of(Employee.builder()
                        .name("Alex")
                        .pays(List.of(
                                PayPeriodRequest.builder()
                                        .year(Year.of(2026))
                                        .frequency(Frequency.YEARLY)
                                        .payDate(day("2026-06-30"))
                                        .grossPay(money("1000"))
                                        .age(40)
                                        .daysInPayPeriod(0)
                                        .build(),
                                PayPeriodRequest.builder()
                                        .year(Year.of(2026))
                                        .frequency(Frequency.YEARLY)
                                        .payDate(day("2026-08-31"))
                                        .grossPay(money("1000"))
                                        .age(40)
                                        .notOnPayDay(true)
                                        .daysInPayPeriod(31)
                                        .build()))
                        .build()))
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error(
                                "employees[0].pays[1].daysInPayPeriodOnAPayDay",
                                "daysInPayPeriod must be empty for a pay notOnPayDay"),
                        error("employees[0].pays[0].daysInPayPeriod", "must be greater than or equal to 1"));
    }

    @Test
    void refusesInvalidDeductionsNotRecovered() {
        var request = PayrollRequest.builder()
                .employees(List.of(
                        Employee.builder()
                                .name("Alex")
                                .deductionsNotRecovered(List.of(
                                        DeductionNotRecovered.builder()
                                                .payDate(day("2024-12-31"))
                                                .cpp(money("100"))
                                                .build(),
                                        DeductionNotRecovered.builder()
                                                .payDate(day("2025-03-31"))
                                                .cpp(money("100"))
                                                .build(),
                                        DeductionNotRecovered.builder()
                                                .payDate(day("2025-12-31"))
                                                .build(),
                                        DeductionNotRecovered.builder()
                                                .payDate(day("2025-12-31"))
                                                .cpp(money("4430.11"))
                                                .secondAdditionalCpp(money("396.01"))
                                                .eiPremiums(money("1077.49"))
                                                .build(),
                                        DeductionNotRecovered.builder()
                                                .payDate(day("2026-03-31"))
                                                .eiPremiums(money("10"))
                                                .build(),
                                        DeductionNotRecovered.builder()
                                                .payDate(day("2026-02-27"))
                                                .cpp(money("10"))
                                                .build()))
                                .pays(List.of(monthlyPay("5000")
                                        .payDate(day("2026-03-31"))
                                        .deductionsNotRecovered(List.of(DeductionNotRecovered.builder()
                                                .payDate(day("2026-02-27"))
                                                .cpp(money("10"))
                                                .build()))
                                        .build()))
                                .build(),
                        Employee.builder()
                                .name("Sam")
                                .yearToDate(YearToDate.builder()
                                        .pensionableEarnings(money("10000"))
                                        .build())
                                .deductionsNotRecovered(List.of(DeductionNotRecovered.builder()
                                        .payDate(day("2025-01-30"))
                                        .cpp(money("100"))
                                        .build()))
                                .pays(List.of(monthlyPay("5000")
                                        .payDate(day("2026-03-31"))
                                        .build()))
                                .build()))
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("employees[0].deductionsNotRecovered[4].payDate", "must be before the first pay"),
                        error(
                                "employees[0].deductionsNotRecovered[3].secondAdditionalCpp",
                                "must not be more than its year's maximum contribution"),
                        error(
                                "employees[0].deductionsNotRecovered[3].eiPremiums",
                                "must not be more than its year's maximum premium"),
                        error(
                                "employees[0].pays[0].deductionsNotRecovered[0].payDate",
                                "must be of a pay yearToDate holds (none given)"),
                        error(
                                "employees[0].deductionsNotRecovered[3].cpp",
                                "must not be more than its year's maximum contribution"),
                        error(
                                "employees[0].deductionsNotRecovered[5].payDate",
                                "must be of a pay yearToDate holds (none given)"),
                        error(
                                "employees[1].deductionsNotRecovered[0].payDate",
                                "must be within the 12 months before the first pay where yearToDate is given"),
                        error("employees[0].deductionsNotRecovered[2].cpp", "must be at least a cent with eiPremiums"),
                        error(
                                "employees[0].deductionsNotRecovered[0].payDate",
                                "must be within the 12 months before the pays' year"),
                        error(
                                "employees[0].pays[0].deductionsNotRecovered",
                                "must be empty: the employee's deductions not recovered are before their first pay"));
    }

    @Test
    void refusesDeductionsNotRecoveredWhenPaysEmptyOrOverYearToDate() {
        var emptyPays = PayrollRequest.builder()
                .employees(List.of(
                        Employee.builder()
                                .name("Alex")
                                .pays(List.of(monthlyPay("5000")
                                        .payDate(day("2026-03-31"))
                                        .build()))
                                .build(),
                        Employee.builder()
                                .name("Sam")
                                .deductionsNotRecovered(List.of(
                                        DeductionNotRecovered.builder()
                                                .payDate(day("2026-01-30"))
                                                .cpp(money("10"))
                                                .build(),
                                        DeductionNotRecovered.builder()
                                                .payDate(day("2024-12-31"))
                                                .cpp(money("10"))
                                                .build(),
                                        DeductionNotRecovered.builder()
                                                .payDate(day("2025-06-30"))
                                                .cpp(money("10"))
                                                .build()))
                                .build(),
                        Employee.builder().name("Robin").build()))
                .build();

        assertThat(errors(emptyPays))
                .containsExactlyInAnyOrder(
                        error("employees[1].deductionsNotRecovered[1].payDate", "must lapse in the pays' year"),
                        error("employees[2].pays", "must not be empty without deductionsNotRecovered"),
                        error("employees[1].deductionsNotRecovered[0].payDate", "must be before the pays' year"));

        var overYtd = PayrollRequest.builder()
                .employees(List.of(Employee.builder()
                        .name("Alex")
                        .yearToDate(YearToDate.builder()
                                .remuneration(money("10000"))
                                .pensionableEarnings(money("10000"))
                                .cpp(money("100"))
                                .secondAdditionalCpp(money("10"))
                                .eiPremiums(money("50"))
                                .build())
                        .deductionsNotRecovered(List.of(
                                DeductionNotRecovered.builder()
                                        .payDate(day("2025-12-31"))
                                        .cpp(money("200"))
                                        .eiPremiums(money("100"))
                                        .build(),
                                DeductionNotRecovered.builder()
                                        .payDate(day("2026-02-27"))
                                        .cpp(money("60"))
                                        .eiPremiums(money("30"))
                                        .build(),
                                DeductionNotRecovered.builder()
                                        .payDate(day("2026-03-31"))
                                        .cpp(money("60"))
                                        .secondAdditionalCpp(money("20"))
                                        .eiPremiums(money("30"))
                                        .build()))
                        .pays(List.of(
                                monthlyPay("5000").payDate(day("2026-12-31")).build()))
                        .build()))
                .build();

        assertThat(errors(overYtd))
                .containsExactlyInAnyOrder(
                        error(
                                "employees[0].deductionsNotRecovered[2].cpp",
                                "must not be more, with the year's others, than yearToDate's cpp"),
                        error(
                                "employees[0].deductionsNotRecovered[2].eiPremiums",
                                "must not be more, with the year's others, than yearToDate's eiPremiums"),
                        error(
                                "employees[0].deductionsNotRecovered[2].secondAdditionalCpp",
                                "must not be more, with the year's others, than yearToDate's secondAdditionalCpp"));
    }

    @Test
    void refusesDirectedDeductionsPastCashOrNotDeductedOverDirected() {
        var pastCash = PayrollRequest.builder()
                .employees(List.of(Employee.builder()
                        .name("Sam")
                        .pays(List.of(
                                monthlyPay("3000")
                                        .supportPayments(money("3000"))
                                        .supportPaymentsNotDeducted(Money.ZERO)
                                        .build(),
                                monthlyPay("3000")
                                        .supportPayments(money("2800"))
                                        .supportPaymentsNotDeducted(Money.ZERO)
                                        .build(),
                                monthlyPay("3000")
                                        .supportPayments(money("3000"))
                                        .build()))
                        .build()))
                .build();

        String pastCashMessage =
                "deducts more of the directed deductions than the cash bears after the tax, CPP" + " and EI";
        assertThat(errors(pastCash))
                .containsExactlyInAnyOrder(
                        error("employees[0].pays[1]", pastCashMessage), error("employees[0].pays[0]", pastCashMessage));

        var overDirected = PayrollRequest.builder()
                .employees(List.of(Employee.builder()
                        .name("Sam")
                        .pays(List.of(monthlyPay("3000")
                                .unionDues(money("100"))
                                .unionDuesNotDeducted(money("150"))
                                .registeredPlanContributions(money("500"))
                                .employerPaidRegisteredPlanContributions(money("200"))
                                .taxableBenefits(money("200"))
                                .registeredPlanContributionsNotDeducted(money("300.01"))
                                .build()))
                        .build()))
                .build();

        assertThat(errors(overDirected))
                .containsExactlyInAnyOrder(
                        error("employees[0].pays[0].unionDuesNotDeducted", "must be at most what's directed"),
                        error(
                                "employees[0].pays[0].registeredPlanContributionsNotDeducted",
                                "must be at most what's directed"));
    }

    @Test
    void refusesInvalidEhtAssociatedGroupsAndPriorYearSubjectToTax() {
        assertThat(errors(PayrollRequest.builder()
                        .payrollTax(ehtWith600k()
                                .groups(List.of(AssociatedGroup.builder()
                                        .remuneration(money("2600000"))
                                        .highestDays(200)
                                        .allocated(money("400000"))
                                        .members(List.of(
                                                Member.builder()
                                                        .remuneration(money("2000000"))
                                                        .establishmentDays(200)
                                                        .allocated(money("47945"))
                                                        .build(),
                                                Member.builder()
                                                        .remuneration(money("3000000"))
                                                        .eligible(false)
                                                        .allocated(money("100000"))
                                                        .build()))
                                        .build()))
                                .build())
                        .build()))
                .containsExactly(error(
                        "payrollTax.groups[0].members[1].allocated",
                        "must be nil for a member that isn't eligible: it's no party to the group's agreement"));

        assertThat(errors(PayrollRequest.builder()
                        .payrollTax(ehtWith600k()
                                .groups(List.of(AssociatedGroup.builder()
                                        .remuneration(money("4600000"))
                                        .allocated(money("400000"))
                                        .members(List.of(Member.builder()
                                                .remuneration(money("4000000"))
                                                .allocated(money("700000"))
                                                .build()))
                                        .build()))
                                .build())
                        .build()))
                .containsExactly(error(
                        "payrollTax.groups[0].allocated",
                        "with the members' must not be over the group's total available exemption amount (1000000)"));

        assertThat(errors(PayrollRequest.builder()
                        .payrollTax(ehtWith600k()
                                .groups(List.of(AssociatedGroup.builder()
                                        .remuneration(money("4600000"))
                                        .highestDays(146)
                                        .allocated(money("400000"))
                                        .members(List.of(Member.builder()
                                                .remuneration(money("4000000"))
                                                .allocated(money("600000"))
                                                .build()))
                                        .build()))
                                .build())
                        .build()))
                .containsExactly(error(
                        "payrollTax.groups[0].highestDays",
                        "must be at least the most days of an eligible member's establishment (365)"));

        assertThat(errors(PayrollRequest.builder()
                        .payrollTax(ehtWith600k()
                                .groups(List.of(AssociatedGroup.builder()
                                        .remuneration(money("2500000"))
                                        .highestDays(200)
                                        .allocated(money("400000"))
                                        .members(List.of(
                                                Member.builder()
                                                        .remuneration(money("2000000"))
                                                        .establishmentDays(200)
                                                        .allocated(money("147945"))
                                                        .build(),
                                                Member.builder()
                                                        .remuneration(money("3000000"))
                                                        .eligible(false)
                                                        .build()))
                                        .build()))
                                .build())
                        .build()))
                .containsExactly(error(
                        "payrollTax.groups[0].remuneration",
                        "must be at least its eligible members' together, the employer's included (2600000)"));

        assertThat(errors(PayrollRequest.builder()
                        .payrollTax(ehtWith600k()
                                .groups(List.of(AssociatedGroup.builder()
                                        .remuneration(money("4500000"))
                                        .allocated(money("400000"))
                                        .members(List.of(Member.builder()
                                                .remuneration(money("4000000"))
                                                .allocated(money("600000"))
                                                .build()))
                                        .build()))
                                .build())
                        .build()))
                .containsExactly(error(
                        "payrollTax.groups[0].remuneration",
                        "must be at least its eligible members' together, the employer's included (4600000)"));

        assertThat(errors(PayrollRequest.builder()
                        .payrollTax(PayrollTaxFacts.builder()
                                .yearsSubjectToTax(Set.of(Year.of(2023), Year.of(2024)))
                                .priorYearRemuneration(money("300000"))
                                .otherRemuneration(List.of(OtherRemuneration.builder()
                                        .paid(day("2026-06-30"))
                                        .amount(money("600000"))
                                        .build()))
                                .build())
                        .build()))
                .containsExactly(error(
                        "payrollTax.yearsSubjectToTax",
                        "must include 2025: remuneration paid in it makes it a year subject to the tax"));
    }

    @Test
    void refusesInvalidEmployeeDateOfDeath() {
        var request = PayrollRequest.builder()
                .employees(List.of(
                        Employee.builder()
                                .name("Alex")
                                .dateOfDeath(day("2026-03-20"))
                                .pays(List.of(monthlyPay("3000")
                                        .payDate(day("2026-01-30"))
                                        .build()))
                                .build(),
                        Employee.builder()
                                .name("Sam")
                                .dateOfDeath(day("2027-01-15"))
                                .deductionsNotRecovered(List.of(DeductionNotRecovered.builder()
                                        .payDate(day("2025-05-15"))
                                        .cpp(money("50"))
                                        .build()))
                                .build()))
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("employees[1].dateOfDeath", "must be in the pays' year"),
                        error(
                                "employees[0].dateOfDeath",
                                "must be left out where pays are given (each pay's dateOfDeath)"));
    }

    @Test
    void refusesInvalidFieldConstraintsAndYearBeforeFirstStoredTable() {
        var request = PayrollRequest.builder()
                .remitting(PayrollRequest.Remitting.builder()
                        .secondYearBefore(PastYear.builder()
                                .required(money("-1"))
                                .months(1)
                                .build())
                        .build())
                .employees(List.of(Employee.builder()
                        .yearToDate(YearToDate.builder().cpp(money("-5")).build())
                        .pays(List.of(PayPeriodRequest.builder()
                                .year(Year.of(2026))
                                .frequency(Frequency.SINGLE)
                                .grossPay(money("-1"))
                                .age(10)
                                .provincialReductionDependants(-1)
                                .build()))
                        .build()))
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("employees[0].pays[0].age", "must be greater than or equal to 14"),
                        error(
                                "employees[0].pays[0].provincialReductionDependants",
                                "must be greater than or equal to 0"),
                        error("employees[0].pays[0].grossPay", "must be greater than or equal to 0"),
                        error("employees[0].yearToDate.cpp", "must be greater than or equal to 0"),
                        error("employees[0].pays[0].frequency", "must be a recurring pay frequency"),
                        error("remitting.secondYearBefore.required", "must be greater than or equal to 0"));

        assertThat(errors(singlePay(PayPeriodRequest.builder()
                        .year(Year.of(2024))
                        .frequency(Frequency.YEARLY)
                        .grossPay(money("60000"))
                        .age(40)
                        .build())))
                .containsExactly(error(
                        "employees[0].pays[0].year", "must be 2025 or later: no earlier year's figures are stored"));
    }

    @Test
    void refusesInvalidPayDayPayPeriodsInYearAndTwoFrequenciesOnOnePayDay() {
        assertThat(errors(PayrollRequest.builder()
                        .employees(List.of(Employee.builder()
                                .name("Alex")
                                .pays(List.of(
                                        monthlyPay("3000")
                                                .payDate(day("2026-06-30"))
                                                .build(),
                                        monthlyPay("1000")
                                                .payDate(day("2026-06-10"))
                                                .payDay(day("2026-07-30"))
                                                .build()))
                                .build()))
                        .build()))
                .containsExactly(error(
                        "employees[0].pays[1].payDay",
                        "must be on or after payDate, before its next date on the pay's frequency"));

        assertThat(errors(singlePay(PayPeriodRequest.builder()
                        .year(Year.of(2026))
                        .frequency(Frequency.WEEKLY)
                        .payPeriodsInYear(50)
                        .grossPay(money("1000"))
                        .age(40)
                        .build())))
                .containsExactly(error(
                        "employees[0].pays[0].payPeriodsInYearForHoursOrDays",
                        "payPeriodsInYear is for an HOURLY or DAILY frequency"));

        assertThat(errors(PayrollRequest.builder()
                        .employees(List.of(Employee.builder()
                                .name("Alex")
                                .pays(List.of(
                                        monthlyPay("3000")
                                                .payDate(day("2026-06-30"))
                                                .build(),
                                        PayPeriodRequest.builder()
                                                .year(Year.of(2026))
                                                .frequency(Frequency.BIWEEKLY)
                                                .payDate(day("2026-06-30"))
                                                .grossPay(money("1000"))
                                                .age(40)
                                                .build(),
                                        PayPeriodRequest.builder()
                                                .year(Year.of(2026))
                                                .frequency(Frequency.BIWEEKLY)
                                                .payDate(day("2026-06-30"))
                                                .notOnPayDay(true)
                                                .grossPay(money("500"))
                                                .age(40)
                                                .build()))
                                .build()))
                        .build()))
                .containsExactly(error(
                        "employees[0].pays[1].frequency",
                        "must be the same as the earlier pay's dated the same pay day: they are one pay period's"));
    }

    @Test
    void refusesInvalidPayPeriodRegularRemuneration() {
        var regular = RegularRemuneration.builder().grossPay(money("3000")).build();
        var request = PayrollRequest.builder()
                .employees(List.of(Employee.builder()
                        .pays(List.of(
                                monthlyPay("0")
                                        .payPeriodRegularRemuneration(regular)
                                        .build(),
                                monthlyPay("0")
                                        .bonus(money("500"))
                                        .bonusType(BonusType.RETROACTIVE_INCREASE)
                                        .previousGrossPay(Money.ZERO)
                                        .retroactivePayPeriods(2)
                                        .payPeriodRegularRemuneration(regular)
                                        .build(),
                                monthlyPay("3000")
                                        .bonus(money("500"))
                                        .payPeriodRegularRemuneration(regular)
                                        .build(),
                                monthlyPay("0")
                                        .arrears(money("100"))
                                        .bonus(money("500"))
                                        .payPeriodRegularRemuneration(regular)
                                        .build(),
                                monthlyPay("0")
                                        .bonus(money("500"))
                                        .payPeriodRegularRemuneration(RegularRemuneration.builder()
                                                .grossPay(money("3000"))
                                                .taxableBenefits(money("100"))
                                                .registeredPlanContributions(money("3000"))
                                                .unionDues(money("50"))
                                                .supportPayments(money("25"))
                                                .enhancedCpp(money("25.01"))
                                                .build())
                                        .build()))
                        .build()))
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error(
                                "employees[0].pays[4].payPeriodRegularRemuneration.registeredPlanContributions",
                                "with the support payments, union dues and enhanced CPP, must not be more than the"
                                        + " gross pay, arrears and taxable benefits they're deducted from"),
                        error(
                                "employees[0].pays[3].payPeriodRegularRemuneration",
                                "must be left out of a pay with regular remuneration of its own"),
                        error(
                                "employees[0].pays[1].payPeriodRegularRemuneration",
                                "must be left out of a retroactive increase"),
                        error(
                                "employees[0].pays[2].payPeriodRegularRemuneration",
                                "must be left out of a pay with regular remuneration of its own"),
                        error(
                                "employees[0].pays[0].payPeriodRegularRemuneration",
                                "must be left out of a pay with no bonus"));
    }

    @Test
    void refusesInvalidSourceDeductionsStated() {
        var request = PayrollRequest.builder()
                .employees(List.of(
                        Employee.builder()
                                .name("Sam")
                                .pays(List.of(
                                        monthlyPay("50")
                                                .taxableBenefits(money("3000"))
                                                .cppNotDeducted(Money.ZERO)
                                                .build(),
                                        monthlyPay("3000")
                                                .cppNotDeducted(money("5000"))
                                                .build()))
                                .build(),
                        Employee.builder()
                                .name("Alex")
                                .pays(List.of(monthlyPay("3000")
                                        .eiExempt(true)
                                        .eiPremiumsNotDeducted(money("10"))
                                        .build()))
                                .build()))
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("employees[0].pays[1].cppNotDeducted", "is more than the pay's contributions, 161.15"),
                        error("employees[1].pays[0].eiPremiumsNotDeducted", "is more than the pay's premiums, 0.00"),
                        error(
                                "employees[0].pays[0]",
                                "deducts more of the CPP and EI than the cash bears after the tax"));
    }

    @Test
    void refusesInvalidWoundUpShares() {
        var request = PayrollRequest.builder()
                .remitting(PayrollRequest.Remitting.builder()
                        .secondYearBefore(PastYear.builder()
                                .remitted(Map.of(1, money("10000")))
                                .otherEmployers(List.of(OtherEmployer.builder()
                                        .remitted(Map.of(1, money("20000")))
                                        .woundUp(WoundUp.builder()
                                                .year(Year.of(2025))
                                                .employerId(CorporationId.of("holdco"))
                                                .shareClasses(List.of(ShareClass.builder()
                                                        .id(ShareClassId.of("common"))
                                                        .issuedShares(BigDecimal.valueOf(100))
                                                        .build()))
                                                .shareholders(List.of(
                                                        Shareholding.builder()
                                                                .holderId(PartyId.of("holdco"))
                                                                .shareClassId(ShareClassId.of("missing"))
                                                                .shares(BigDecimal.valueOf(90))
                                                                .build(),
                                                        Shareholding.builder()
                                                                .holderId(PartyId.of("holdco"))
                                                                .shareClassId(ShareClassId.of("common"))
                                                                .shares(BigDecimal.valueOf(120))
                                                                .build()))
                                                .build())
                                        .build()))
                                .build())
                        .build())
                .employees(List.of(Employee.builder()
                        .pays(List.of(PayPeriodRequest.builder()
                                .year(Year.of(2026))
                                .frequency(Frequency.YEARLY)
                                .grossPay(money("60000"))
                                .age(40)
                                .build()))
                        .build()))
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error(
                                "remitting.secondYearBefore.otherEmployers[0].woundUp.shareholders[0].shareClassId",
                                "must be one of the corporation's share classes"),
                        error(
                                "remitting.secondYearBefore.otherEmployers[0].woundUp.shareClasses[0].issuedShares",
                                "must be at least the shares its shareholders hold"));
    }

    @Test
    void refusesInvalidYearToDateAndDeathDates() {
        var request = PayrollRequest.builder()
                .employees(List.of(
                        Employee.builder()
                                .yearToDate(YearToDate.builder()
                                        .pensionableEarnings(money("5000"))
                                        .cpp(money("100"))
                                        .eiPremiums(money("50"))
                                        .bonuses(money("4000"))
                                        .bonusesCpp(money("200"))
                                        .bonusesEiPremiums(money("60"))
                                        .remunerationByMonth(Map.of(3, money("5000")))
                                        .build())
                                .pays(List.of(monthlyPay("3000")
                                        .payDate(day("2026-02-15"))
                                        .build()))
                                .build(),
                        Employee.builder()
                                .pays(List.of(monthlyPay("3000")
                                        .dateOfDeath(day("2027-01-10"))
                                        .build()))
                                .build(),
                        Employee.builder()
                                .pays(List.of(PayPeriodRequest.builder()
                                        .year(Year.of(2026))
                                        .frequency(Frequency.MONTHLY)
                                        .grossPay(money("3000"))
                                        .birthDate(day("1980-05-01"))
                                        .dateOfDeath(day("1979-01-01"))
                                        .build()))
                                .build(),
                        Employee.builder()
                                .pays(List.of(monthlyPay("3000")
                                        .dateOfDeath(day("2026-03-10"))
                                        .payDate(day("2026-03-31"))
                                        .build()))
                                .build()))
                .build();

        assertThat(errors(request))
                .containsExactlyInAnyOrder(
                        error("employees[0].yearToDate.bonusesCpp", "must not be more than the year to date's cpp"),
                        error(
                                "employees[0].yearToDate.bonusesEiPremiums",
                                "must not be more than the year to date's eiPremiums"),
                        error(
                                "employees[0].yearToDate.remunerationByMonth",
                                "must have no month after the first pay's"),
                        error("employees[1].pays[0].dateOfDeath", "must not be after the pay's year"),
                        error("employees[2].pays[0].dateOfDeath", "must not be before birthDate"),
                        error("employees[3].pays[0].payDate", "must not be after dateOfDeath unless owedAtDeath"));
    }
}
