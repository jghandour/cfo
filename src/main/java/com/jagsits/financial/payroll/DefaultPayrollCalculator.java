package com.jagsits.financial.payroll;

import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.affiliation.WindingUpIntoParent;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.payroll.PayrollCalculator.PayPeriodDeductions;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultPayrollCalculator implements PayrollCalculator {

    private final TablesByYear tablesUsed = new TablesByYear();

    private final ContributionTables tables;
    private final PayrollDeductionCalculator deductionCalculator;
    private final ReturnTax returnTax;
    private final PayPeriodCalculator payPeriodCalculator;
    private final EmployerPayroll employerPayroll;
    private final ByProvince<ProvincialPayrollTax> payrollTaxes;
    private final Undated<PayrollTables> remitterTables;

    private final String engineVersion;

    @Override
    public PayrollResponse calculate(PayrollRequest request) {
        var first = request.getEmployees().stream()
                .flatMap(e -> e.getPays().stream())
                .findFirst();
        Year year = request.findYear().orElseThrow(() -> new IllegalStateException("No year until normalized"));
        var inflation = InflationIndex.of(
                year, first.map(PayPeriodRequest::getInflationRate).orElse(Rate.ZERO));
        Province province = request.getPayrollTax()
                .findProvince()
                .orElseGet(() -> first.map(PayPeriodRequest::getProvince).orElse(Province.DEFAULT));
        var prices = request.findPrices().map(InflationIndexRequest::index).orElse(inflation);
        var wages = request.findWages().map(InflationIndexRequest::index).orElse(inflation);
        // Each employee's year, what any of them refuses reported together.
        var worked = new ArrayList<Worked>();
        var refused = new ArrayList<ValidationError>();
        for (int k = 0; k < request.getEmployees().size(); k++) {
            var employee = request.getEmployees().get(k);
            try {
                worked.add(
                        employee.getPays().isEmpty()
                                ? lapsesAlone(k, employee, year, province, wages)
                                : employeeYear(k, employee, year, prices, wages));
            } catch (InvalidRequestException e) {
                refused.addAll(e.getErrors());
            }
        }
        if (!refused.isEmpty()) {
            throw new InvalidRequestException(refused);
        }
        var paid = worked.stream().flatMap(e -> e.paid().stream()).toList();
        var remitting = remitting(request, year, paid);
        var payrollTax = payrollTax(
                request,
                year,
                prices,
                province,
                worked.stream().flatMap(e -> e.remunerated().stream()).toList());
        var used = worked.stream()
                .map(Worked::tables)
                .collect(TablesUsed.summing())
                .plus(employerPayroll.remittanceTablesUsed())
                .plus(employerPayroll.holidaysTablesUsed())
                .plus(payrollTaxes.get(province).tablesUsed())
                .plus(returnTax.tablesUsed(year));
        return PayrollResponse.builder()
                .engine(Engine.of(engineVersion, used))
                .year(year)
                .employees(worked.stream().map(Worked::employee).toList())
                .t4Summary(t4Summary(worked, tables.ei().forYear(year, wages).getEmployerFactor()))
                .remitting(remitting)
                .remittances(remittances(
                        monthTypes(request.getRemitting(), remitting.type(), paid),
                        paid,
                        request.getRemitting().findCeasedBusiness().orElse(null)))
                .payrollTax(payrollTax)
                .build();
    }

    /** An employee's pays deducted in turn, their T4 and their return on it. */
    private Worked employeeYear(
            int index, PayrollRequest.Employee employee, Year year, InflationIndex prices, InflationIndex wages) {
        var facts = withContributoryMonths(electedForTheYear(employee.getPays().getFirst()));
        var toDate = employee.getYearToDate();
        int periods = employee.payPeriods(facts);
        int before = employee.periodsPassed(periods);
        var contributory = payPeriodCalculator
                .contributoryMonths(facts)
                .excludedByDisabilityIn(year, employee.getDisabledMonths());
        var pays = IntStream.range(0, employee.getPays().size())
                .mapToObj(k -> placed(employee, contributory, employee.getPays().get(k), before + k))
                .toList();
        PayPeriodCalculator.PaidYear paidYear;
        try {
            paidYear = payPeriodCalculator.payYear(
                    PayPeriodCalculator.Employment.builder()
                            .opening(toDate)
                            .contributoryPeriod(contributory)
                            .notRecovered(employee.getDeductionsNotRecovered())
                            .pays(pays.stream()
                                    .map(p -> PayPeriodCalculator.Pay.builder()
                                            .request(p.pay())
                                            .payPeriods(p.payPeriods())
                                            .paidOn(p.date())
                                            .build())
                                    .toList())
                            .build(),
                    prices,
                    wages);
        } catch (InvalidRequestException refused) {
            throw refused.under("employees[" + index + "].");
        }
        var stubs = paidYear.pays();
        var worked = paidYear.worked();
        var requests = worked.stream().map(PayPeriodCalculator.Pay::request).toList();
        var deductions = required(facts, beforeElection(employee, contributory), requests, toDate, year, wages);
        var recovered = EiRecovered.of(stubs, year, employee.getDeductionsNotRecovered());
        var t4 = t4(facts, requests, toDate, stubs, deductions, recovered);
        var paid = IntStream.range(0, worked.size())
                .mapToObj(k -> Paid.builder()
                        .employee(index)
                        .pay(requests.get(k))
                        .deductions(stubs.get(k))
                        .month(YearMonth.from(worked.get(k).paidOn()))
                        .date(worked.get(k).paidOn())
                        .build())
                .toList();
        return Worked.builder()
                .employee(EmployeeYear.builder()
                        .name(employee.getName())
                        .payPeriods(periods)
                        .pays(stubs)
                        .t4(t4)
                        .eiPremiumsNotDeducted(recovered.notDeducted())
                        .eiPremiumsRecoveredYearBefore(recovered.yearBefore())
                        .deductionsNotRecovered(paidYear.notRecovered())
                        .t1(new EmploymentReturnCalculator(year, prices, wages)
                                .calculate(facts, toDate, t4, deductions, recovered, stubs))
                        .build())
                .paid(paid)
                .remunerated(paid)
                .yearToDateEiPremiums(toDate.getEiPremiums())
                .tables(stubs.stream()
                        .map(PayPeriodDeductions::tables)
                        .collect(TablesUsed.summing())
                        .plus(deductions.tables()))
                .build();
    }

    /**
     * A year whose only remuneration from the employer is what lapses in it (docs/model/payroll.md, Readings): each
     * day's lapses a pay of their own, the benefit and nothing else, none of the CPP, EI or tax required ("there is no
     * remuneration from which to withhold deductions", T4130; ITA s. 153(1) withholds "from the payment"), the T4's
     * boxes 14, 26 and code 40 the benefits with the year to date's. The employee's death ends the right to recover
     * (CPP Act s. 21(4), EI Act s. 82(6)) and the CPP months (s. 49(b)(ii)). No pay gives the facts the return reads
     * (the age, the province of residence), so no return.
     */
    private Worked lapsesAlone(
            int index, PayrollRequest.Employee employee, Year year, Province province, InflationIndex wages) {
        var toDate = employee.getYearToDate();
        var death = employee.findDateOfDeath();
        // No pay gives an age, so the year's months are contributory to the month of death (CPP Act s. 49(b)(ii)) but
        // for those a disability excludes (s. 12(1)(b)): a lapse in one isn't pensionable.
        var fullYear = ContributoryPeriod.inYear(year, 1, 12);
        var contributory = death.map(fullYear::endedBy)
                .orElse(fullYear)
                .excludedByDisabilityIn(year, employee.getDisabledMonths());
        var byDay = new TreeMap<LocalDate, List<PayrollCalculator.Lapsed>>();
        for (var entry : lapseOrder(employee.getDeductionsNotRecovered())) {
            // No later payment is "made to the employee" after the death (s. 21(4), EI Act s. 82(6)): the right ends
            // with it.
            LocalDate lastDay = death.filter(d -> d.isBefore(entry.lastDay())).orElse(entry.lastDay());
            byDay.computeIfAbsent(lastDay, _ -> new ArrayList<>())
                    .add(PayrollCalculator.Lapsed.builder()
                            .payDate(entry.getPayDate())
                            .lastDay(lastDay)
                            .amount(entry.contributions().plus(entry.getEiPremiums()))
                            .build());
        }
        var paid = byDay.entrySet().stream()
                .map(day -> {
                    Money benefit = sum(day.getValue(), PayrollCalculator.Lapsed::amount);
                    return Paid.builder()
                            .employee(index)
                            .pay(PayPeriodRequest.builder()
                                    .year(year)
                                    .province(province)
                                    .payDate(day.getKey())
                                    .grossPay(Money.ZERO)
                                    .taxableBenefits(benefit)
                                    .build())
                            .deductions(benefitAlone(
                                    day.getKey(), benefit, contributory.covers(day.getKey()), day.getValue()))
                            .month(YearMonth.from(day.getKey()))
                            .date(day.getKey())
                            .build();
                })
                .toList();
        var stubs = paid.stream().map(Paid::deductions).toList();
        Money benefits = sum(stubs, PayPeriodDeductions::grossPay);
        var earnings = deductionCalculator.deductions(
                year,
                sum(stubs, PayPeriodDeductions::pensionableEarnings).plus(toDate.getPensionableEarnings()),
                contributory.factor(year),
                toDate.insurableEarningsOr(toDate.remunerationOr(toDate.getPensionableEarnings())),
                wages);
        var t4 = T4Slip.builder()
                .provinceOfEmployment(province)
                .rppContributions(toDate.getRppContributions())
                .unionDues(toDate.getUnionDues())
                .cppExempt(toDate.getCpp().isZero()
                        && earnings.pensionableEarnings().isZero())
                .eiExempt(toDate.getEiPremiums().isZero()
                        && earnings.insurableEarnings().isZero())
                .employmentIncome(benefits.plus(toDate.remunerationOr(toDate.getPensionableEarnings())))
                .cpp(toDate.getCpp())
                .secondAdditionalCpp(toDate.getSecondAdditionalCpp())
                .eiPremiums(toDate.getEiPremiums())
                .incomeTaxDeducted(toDate.getIncomeTaxDeducted())
                .insurableEarnings(earnings.insurableEarnings())
                .pensionableEarnings(earnings.pensionableEarnings())
                .otherTaxableBenefits(benefits)
                .build();
        return Worked.builder()
                .employee(EmployeeYear.builder()
                        .name(employee.getName())
                        .payPeriods(0)
                        .pays(stubs)
                        .t4(t4)
                        .eiPremiumsNotDeducted(Money.ZERO)
                        .eiPremiumsRecoveredYearBefore(Money.ZERO)
                        .deductionsNotRecovered(List.of())
                        .build())
                .paid(List.of())
                .remunerated(paid)
                .yearToDateEiPremiums(toDate.getEiPremiums())
                .tables(earnings.tables())
                .build();
    }

    /** The entries by their pays' dates, those of a day in the order given: a lapse's benefit's order (a convention). */
    private static List<PayPeriodRequest.DeductionNotRecovered> lapseOrder(
            List<PayPeriodRequest.DeductionNotRecovered> entries) {
        return entries.stream()
                .sorted(Comparator.comparing(PayPeriodRequest.DeductionNotRecovered::getPayDate))
                .toList();
    }

    /** A pay of a lapse's benefit alone: in I, in PI where it's contributory, and nothing required of it. */
    private static PayPeriodDeductions benefitAlone(
            LocalDate day, Money benefit, boolean contributory, List<PayrollCalculator.Lapsed> lapsed) {
        return PayPeriodDeductions.builder()
                .payDate(day)
                .paysPerYear(0)
                .grossPay(benefit)
                .cashPay(Money.ZERO)
                .deemedPayment(Money.ZERO)
                .deemedBonusPayment(Money.ZERO)
                .employerPaidPremiums(Money.ZERO)
                .bonus(Money.ZERO)
                .registeredPlanContributions(Money.ZERO)
                .bonusRegisteredPlanContributions(Money.ZERO)
                .supportPayments(Money.ZERO)
                .unionDues(Money.ZERO)
                .pensionableEarnings(contributory ? benefit : Money.ZERO)
                .insurableEarnings(Money.ZERO)
                .cpp(Money.ZERO)
                .secondAdditionalCpp(Money.ZERO)
                .eiPremiums(Money.ZERO)
                .enhancedCpp(Money.ZERO)
                .bonusEnhancedCpp(Money.ZERO)
                .tax(IncomeTaxWithholding.PayTax.NONE)
                .bonusTax(Money.ZERO)
                .incomeTaxNotWithheld(Money.ZERO)
                .cppNotDeducted(Money.ZERO)
                .secondAdditionalCppNotDeducted(Money.ZERO)
                .eiPremiumsNotDeducted(Money.ZERO)
                .registeredPlanContributionsNotDeducted(Money.ZERO)
                .bonusRegisteredPlanContributionsNotDeducted(Money.ZERO)
                .supportPaymentsNotDeducted(Money.ZERO)
                .unionDuesNotDeducted(Money.ZERO)
                .deductionsNotRecoveredBenefit(lapsed)
                .employerCpp(Money.ZERO)
                .employerEi(Money.ZERO)
                .bonusesEiPremiums(Money.ZERO)
                .bonusesCppDeducted(Money.ZERO)
                .bonusesEiPremiumsDeducted(Money.ZERO)
                .bonusCpp(Money.ZERO)
                .bonusSecondAdditionalCpp(Money.ZERO)
                .bonusEiPremiums(Money.ZERO)
                .tables(TablesUsed.NONE)
                .build();
    }

    /**
     * A pay in its month: its date's, or without one the k-th of the year's pays one each 12/P months from January (pay
     * remittance; outside its contributory months it deducts no CPP (CPP Act ss. 2(2), 12(1)(a), (b), (d): what's
     * received then isn't contributory salary and wages).
     */
    private Placed placed(
            PayrollRequest.Employee employee, ContributoryPeriod contributory, PayPeriodRequest given, int k) {
        var pay = withContributoryMonths(electedForTheYear(given));
        int periods = employee.payPeriods(pay);
        var date = PayrollRequest.Employee.payDate(pay, k, periods);
        // Pay owed at the death is contributory salary and wages of the year of death whatever its date, as received at
        // the death: none of it where the CPP months don't cover the death (s. 12(1)(a), (c), (d): before 18, under an
        // election, after 70, in a month a disability excludes: s. 12(1)(b)), nor a later year's. With no date of death
        // given, the CPP months given end with it (s. 49(b)(ii)): it's within them if the year has any, but not where
        // the pay's own month is one a disability excludes.
        boolean owed = pay.isOwedAtDeath()
                && pay.findDateOfDeath()
                        .or(employee::findDateOfDeath)
                        .map(death -> Year.from(death).equals(Year.from(date)) && contributory.covers(death))
                        .orElseGet(() -> contributory.coversAnyOf(Year.from(date))
                                && !contributory.excludedByDisability().contains(YearMonth.from(date)));
        var placed = contributory.covers(date) || owed ? pay : pay.withCppStopped(true);
        return Placed.builder()
                .pay(placed)
                .payPeriods(periods)
                .month(YearMonth.from(date))
                .date(date)
                .build();
    }

    /**
     * The months the year's pensionable earnings are counted in: the contributory period's, but for an employee whose
     * pays are stopped by an election the year to date was paid before (RC4120: box 26 leaves out only what's paid
     * after it), the months the ages give, the request dating no election.
     */
    private ContributoryPeriod beforeElection(PayrollRequest.Employee employee, ContributoryPeriod contributory) {
        var first = employee.getPays().getFirst();
        return first.isCppStopped()
                ? payPeriodCalculator
                        .contributoryMonths(withContributoryMonths(first))
                        .excludedByDisabilityIn(first.getYear(), employee.getDisabledMonths())
                : contributory;
    }

    /**
     * An election to stop contributing given with the pay stops the year's: none of its months are contributory, so the
     * contributions payable for the year that Income Tax Regulations s. 102(1)(e)(iv) caps the notional ones at are
     * nil. The months stay a pay outside them's own otherwise (placed).
     */
    private static PayPeriodRequest electedForTheYear(PayPeriodRequest pay) {
        return pay.isCppStopped() ? pay.withPensionableMonths(0) : pay;
    }

    /**
     * The pay with its pensionable months worked out where it has none: from the birth date in the year of the 18th or
     * 70th birthday (CPP Act s. 19(a): the months after the month of the 18th; T4001: up to and including the month of
     * the 70th), and to the month of death, the year's months by the age without a birth date (s. 19(a)(ii)(B)). One
     * born February 29 reaches an age on February 28 in a common year (Interpretation Act ss. 28(c), 30): its birth
     * month all the same.
     */
    private PayPeriodRequest withContributoryMonths(PayPeriodRequest pay) {
        var birth = pay.findBirthDate();
        var death = pay.findDateOfDeath();
        if (pay.findPensionableMonths().isPresent() || (birth.isEmpty() && death.isEmpty())) {
            return pay;
        }
        Year year = pay.getYear();
        var ages = tables.cpp().forYear(year, InflationIndex.of(year, pay.getInflationRate()));
        int age = pay.getAge();
        if (birth.isEmpty()) {
            var byAge = ContributoryPeriod.inYear(year, 1, ages.contributesAt(age) ? 12 : 0);
            return pay.withPensionableMonths(byAge.endedBy(death.get()).months(year));
        }
        if (death.isEmpty() && !ages.contributionStartsAt(age) && !ages.contributionEndsAt(age)) {
            return pay;
        }
        var period = ContributoryPeriod.of(birth.get(), ages);
        return pay.withPensionableMonths(
                death.map(period::endedBy).orElse(period).months(year));
    }

    /**
     * The year's pensionable and insurable earnings and the CPP and EI they require: the pays' and the year to date's
     * (its insurable earnings, or its remuneration where they're left out, and its pensionable earnings).
     */
    private PayrollDeductions required(
            PayPeriodRequest facts,
            ContributoryPeriod contributory,
            List<PayPeriodRequest> pays,
            PayPeriodRequest.YearToDate toDate,
            Year year,
            InflationIndex wages) {
        // What's owed at the death and paid to the estate isn't insurable (SOR/97-33 s. 2(1)(a)), nor a bonus's
        // non-cash benefit (s. 2(3)(a)), nor a pay of an excluded employment (EI Act s. 5(2)), each pay's own; the year
        // to date's insurable earnings are as given, else its remuneration where the first pay's employment is
        // insurable.
        Money insurable = sum(
                        pays.stream()
                                .filter(p -> !p.isOwedAtDeath() && !p.isEiExempt())
                                .toList(),
                        p -> p.getGrossPay()
                                .plus(p.getArrears())
                                .plus(p.getBonus())
                                .minus(p.getBonusNonCashBenefit()))
                .plus(toDate.insurableEarningsOr(
                        facts.isEiExempt() ? Money.ZERO : toDate.remunerationOr(toDate.getPensionableEarnings())));
        // The year to date's own pensionable earnings (T4127's PIYTD), not its remuneration: RC4120's box 26 is "the
        // total amount of pensionable earnings paid", what's paid before a CPT30 election in it too.
        Money pensionable = pays.stream()
                .filter(p -> !p.isCppStopped())
                .map(PayPeriodRequest::remuneration)
                .collect(Money.summing())
                .plus(toDate.getPensionableEarnings());
        if (facts.findPensionableMonths().isPresent()
                || facts.findCppElectedToStop().isPresent()
                || facts.findCppElectionRevoked().isPresent()
                || !contributory.excludedByDisability().isEmpty()) {
            return deductionCalculator.deductions(year, pensionable, contributory.factor(year), insurable, wages);
        }
        boolean contributesAtAge = tables.cpp().forYear(year, wages).contributesAt(facts.getAge());
        return deductionCalculator.deductions(
                year, pensionable, contributesAtAge ? Factor.ONE : Factor.ZERO, insurable, wages);
    }

    /** RC4120's boxes for the year: the pays' with what was paid and deducted before them. */
    private static T4Slip t4(
            PayPeriodRequest facts,
            List<PayPeriodRequest> pays,
            PayPeriodRequest.YearToDate toDate,
            List<PayPeriodDeductions> stubs,
            PayrollDeductions deductions,
            EiRecovered recovered) {
        Money cpp = sum(stubs, PayPeriodDeductions::cpp).plus(toDate.getCpp());
        // Box 18 is what the pays deducted (RC4120: "the amount of EI premiums you deducted"), with the year's premiums
        // a later pay in it recovered: reported "for the year they were required" (RC4120), deducted in it (EI Act s.
        // 95). The year to date's are what its pays required (D1, the maximum's), less those of the year not deducted.
        Money ei = sum(stubs, PayPeriodDeductions::eiPremiums)
                .minus(sum(stubs, PayPeriodDeductions::eiPremiumsNotDeducted))
                .plus(recovered.thisYear())
                .plus(toDate.getEiPremiums())
                .minus(recovered.yearToDateNotDeducted());
        return T4Slip.builder()
                .provinceOfEmployment(facts.getProvince())
                .rppContributions(rppDeducted(pays, stubs).plus(toDate.getRppContributions()))
                .unionDues(sum(stubs, PayPeriodDeductions::unionDues).plus(toDate.getUnionDues()))
                .cppExempt(cpp.isZero()
                        && deductions.pensionableEarnings().isZero()
                        && facts.findCppElectedToStop().isEmpty()
                        && facts.findCppElectionRevoked().isEmpty()
                        && !facts.isCppStopped())
                .eiExempt(ei.isZero() && deductions.insurableEarnings().isZero())
                .employmentIncome(employment(pays).plus(toDate.remunerationOr(toDate.getPensionableEarnings())))
                .cpp(cpp)
                .secondAdditionalCpp(
                        sum(stubs, PayPeriodDeductions::secondAdditionalCpp).plus(toDate.getSecondAdditionalCpp()))
                .eiPremiums(ei)
                .incomeTaxDeducted(sum(stubs, PayPeriodDeductions::incomeTax).plus(toDate.getIncomeTaxDeducted()))
                .insurableEarnings(deductions.insurableEarnings())
                .pensionableEarnings(deductions.pensionableEarnings())
                .otherTaxableBenefits(sum(stubs, PayPeriodDeductions::employerPaidPremiums)
                        .plus(sum(
                                stubs, s -> sum(s.deductionsNotRecoveredBenefit(), PayrollCalculator.Lapsed::amount))))
                .build();
    }

    /**
     * Box 20: each pay's RPP contributions as far as its F and F3 deducted from the cash go, the RPP's the last of them
     * left undeducted (a convention: no Act ranks a pension plan's contribution against an RRSP premium).
     */
    private static Money rppDeducted(List<PayPeriodRequest> pays, List<PayPeriodDeductions> stubs) {
        Money total = Money.ZERO;
        for (int k = 0; k < pays.size(); k++) {
            var stub = stubs.get(k);
            Money fromCash = stub.registeredPlanContributions()
                    .plus(stub.bonusRegisteredPlanContributions())
                    .minus(stub.employerPaidPremiums());
            total = total.plus(pays.get(k).getRppContributions().min(fromCash));
        }
        return total;
    }

    /**
     * The slips' totals, and the employer's CPP and EI for the year (RC4120), the year to date's with the pays' as the
     * slips have them: its CPP the employees' (CPP Act s. 9, "an amount equal to"), its second on line 27A; its EI each
     * pay's and 1.4 times the year to date's premiums (EI Act s. 68), each employee's to the cent.
     */
    private static T4Summary t4Summary(List<Worked> worked, Factor employerEiFactor) {
        var slips = worked.stream().map(w -> w.employee().t4()).toList();
        Money employerEi = worked.stream()
                .map(w -> sum(w.employee().pays(), PayPeriodDeductions::employerEi)
                        .plus(w.yearToDateEiPremiums()
                                .times(employerEiFactor)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)))
                .collect(Money.summing());
        return T4Summary.builder()
                .employmentIncome(sum(slips, T4Slip::employmentIncome))
                .cpp(sum(slips, T4Slip::cpp))
                .secondAdditionalCpp(sum(slips, T4Slip::secondAdditionalCpp))
                .eiPremiums(sum(slips, T4Slip::eiPremiums))
                .employerEi(employerEi)
                .rppContributions(sum(slips, T4Slip::rppContributions))
                .incomeTaxDeducted(sum(slips, T4Slip::incomeTaxDeducted))
                .employerCpp(sum(slips, T4Slip::cpp))
                .employerSecondAdditionalCpp(sum(slips, T4Slip::secondAdditionalCpp))
                .slips(slips.size())
                .build();
    }

    /** Schedule 8 and T2204 on what the pays deducted, then the return's tax on the T4 against what was withheld. */
    @RequiredArgsConstructor
    private final class EmploymentReturnCalculator {

        private final Year year;
        private final InflationIndex prices;
        private final InflationIndex wages;

        private EmploymentReturn calculate(
                PayPeriodRequest facts,
                PayPeriodRequest.YearToDate toDate,
                T4Slip t4,
                PayrollDeductions deductions,
                EiRecovered recovered,
                List<PayPeriodDeductions> stubs) {
            var contributions = deductionCalculator.onReturn(
                    year,
                    deductions,
                    PayrollDeductionCalculator.Deducted.builder()
                            .cpp(t4.cpp())
                            .secondAdditionalCpp(t4.secondAdditionalCpp())
                            .eiPremiums(t4.eiPremiums())
                            .eiPremiumsNotDeducted(recovered.notDeducted())
                            .build(),
                    wages);
            Money totalPayable = returnTax.onEmployment(
                            year,
                            ReturnTax.Employment.builder()
                                    .province(facts.getProvince())
                                    .age(facts.getAge())
                                    .employmentIncome(t4.employmentIncome())
                                    .baseCpp(contributions.baseCpp())
                                    .enhancedCpp(contributions.enhancedCpp())
                                    .eiPremiums(contributions.eiPremiums())
                                    .registeredPlanDeduction(sum(
                                                    stubs, PayPeriodDeductions::registeredPlanContributions)
                                            .plus(sum(stubs, PayPeriodDeductions::bonusRegisteredPlanContributions))
                                            .plus(toDate.registeredPlanContributionsOrRpp())
                                            .plus(toDate.getBonusesRegisteredPlanContributions()))
                                    .supportPayments(sum(stubs, PayPeriodDeductions::supportPayments)
                                            .plus(toDate.getSupportPayments()))
                                    .unionDues(t4.unionDues())
                                    .authorizedDeductions(facts.getAuthorizedDeductions())
                                    .northernResidentsDeduction(facts.getNorthernResidentsDeduction())
                                    .build(),
                            prices)
                    // Line 43500 as the T1 has it written, in dollars and cents, so the refund or balance reads it.
                    ;
            Money credits = t4.incomeTaxDeducted().plus(contributions.overpayments());
            return EmploymentReturn.builder()
                    .totalPayable(totalPayable)
                    .cppOverpayment(contributions.cppOverpayment())
                    .eiOverpayment(contributions.eiOverpayment())
                    .refund(credits.minus(totalPayable).atLeastZero())
                    .balanceOwing(totalPayable.minus(credits).atLeastZero())
                    .build();
        }
    }

    /**
     * The year's remitter type (Income Tax Regulations s. 108): accelerated by the second calendar year before's average
     * monthly withholding (s. 108(1.1)), unless it elected to remit by the first year before's where that's lower (s.
     * 108(1.11): (a) under s. 108(1) below $25,000, (b) as (1.1)(a) below $100,000); else a regular remitter (s.
     * 108(1)), who may remit quarterly where the average of either year before is under $3,000, it has remitted and
     * filed on time, and it does (s. 108(1.12)). A year with no amounts to remit, or none given, has no average (s.
     * 108(1.2)), so none of these tests is met. And this year's own average, for the years after.
     */
    private Remitting remitting(PayrollRequest request, Year year, List<Paid> paid) {
        var facts = request.getRemitting();
        var second = facts.findSecondYearBefore().flatMap(y -> average(y, year));
        var first = facts.findFirstYearBefore().flatMap(y -> average(y, year.plusYears(1)));
        RemitterType required = second.map(
                        amwa -> employerPayroll.remitterType(amwa).required())
                .orElse(RemitterType.REGULAR);
        RemitterType type = required;
        if (required != RemitterType.REGULAR && facts.isPrecedingYearElection() && first.isPresent()) {
            RemitterType elected = employerPayroll.remitterType(first.get()).required();
            type = elected.compareTo(required) < 0 ? elected : required;
        }
        boolean quarterly = type == RemitterType.REGULAR
                && facts.isRemitsQuarterly()
                && facts.isCompliant()
                && Stream.of(first, second)
                        .flatMap(Optional::stream)
                        .anyMatch(amwa -> employerPayroll.remitterType(amwa) == RemitterType.QUARTERLY);
        return Remitting.builder()
                .averageMonthlyWithholding(averageMonthlyWithholding(paid)
                        .map(amwa -> amwa.toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .orElse(null))
                .remitted(remitted(paid))
                .type(quarterly ? RemitterType.QUARTERLY : type)
                .build();
    }

    /**
     * s. 108(1.2): (a)'s aggregate required to be remitted for the year by the employer and by each corporation
     * associated with it, divided by (b)'s months for which any of them was required to remit, each counted once and
     * "not exceeding twelve": the statement's total and months with those given by month; none without a month. An
     * other employer given apart counts where it's associated with the employer in its taxation year ending in {@code
     * associatedIn}, the second calendar year after, or is deemed so, the employer having acquired its business's
     * property in its taxation year ending in that year or either of the two before (s. 108(1.3)).
     */
    private static Optional<WorkingMoney> average(PayrollRequest.PastYear year, Year associatedIn) {
        var byMonth = new TreeMap<Integer, Money>(year.getRemitted());
        year.getAssociatedRemitted().forEach((month, amount) -> byMonth.merge(month, amount, Money::plus));
        year.getOtherEmployers().stream()
                .filter(other -> associated(other, associatedIn))
                .forEach(other ->
                        other.getRemitted().forEach((month, amount) -> byMonth.merge(month, amount, Money::plus)));
        int months = Math.min(
                12,
                year.getMonths()
                        + (int) byMonth.values().stream()
                                .filter(Money::isPositive)
                                .count());
        return months == 0
                ? Optional.empty()
                : Optional.of(year.getRequired()
                        .plus(Money.sum(byMonth.values()))
                        .toWorking()
                        .dividedBy(months));
    }

    /** Placeholder id for the wound-up other employer (WindingUpIntoParent reads only its classes and holders). */
    private static final CorporationId OTHER_EMPLOYER = CorporationId.of("other-employer");

    /**
     * Associated with the employer in its taxation year ending in {@code associatedIn} (s. 108(1.2)), or deemed so
     * "in the taxation year and each taxation year ending at any time in the next two following calendar years" after
     * the employer acquired its business's property (s. 108(1.3): by a s. 85 election or s. 87 amalgamation, or on a
     * winding-up s. 88(1) applies to).
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "108(1.3)", name = "Acquired property of another employer")
    private static boolean associated(PayrollRequest.OtherEmployer other, Year associatedIn) {
        return other.isAssociatedInSecondYearAfter()
                || other.findPropertyAcquired()
                        .filter(acquired -> withinTwoYears(acquired, associatedIn))
                        .isPresent()
                || other.findWoundUp()
                        .filter(w -> withinTwoYears(w.getYear(), associatedIn) && woundUpIntoEmployer(w))
                        .isPresent();
    }

    private static boolean withinTwoYears(Year acquired, Year associatedIn) {
        return !acquired.isAfter(associatedIn) && !associatedIn.isAfter(acquired.plusYears(2));
    }

    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    private static boolean woundUpIntoEmployer(PayrollRequest.WoundUp woundUp) {
        if (woundUp.getShareClasses().isEmpty() || woundUp.getShareholders().isEmpty()) {
            return false;
        }
        CorporationId employer = woundUp.getEmployerId();
        var held = woundUp.getShareholders().stream()
                .map(h -> h.getHolderId().value().equals(employer.value()) ? h.withHolderId(employer) : h)
                .toList();
        var notAtArmsLength =
                woundUp.getNotAtArmsLengthPersons().stream().map(PartyId::value).collect(toSet());
        var shares = Shareholdings.builder()
                .corporationId(OTHER_EMPLOYER)
                .shareClasses(woundUp.getShareClasses())
                .shareholders(held)
                .build();
        return WindingUpIntoParent.parent(
                        shares,
                        c -> c.equals(employer)
                                ? held.stream()
                                        .map(Shareholding::getHolderId)
                                        .filter(h -> notAtArmsLength.contains(h.value()))
                                        .toList()
                                : List.of())
                .filter(employer::equals)
                .isPresent();
    }

    /**
     * What this year's pays required to be remitted for each month, each pay's the month it's paid in (s. 108(1.2)):
     * the year's own for the years after, months with nothing to remit left out.
     */
    private static SortedMap<Integer, Money> remitted(List<Paid> paid) {
        var byMonth = new TreeMap<Integer, Money>();
        paid.stream()
                .filter(p -> p.deductions().remittance().isPositive())
                .forEach(p ->
                        byMonth.merge(p.month().getMonthValue(), p.deductions().remittance(), Money::plus));
        return byMonth;
    }

    /**
     * This year's remittances over the months they were required to be remitted for (s. 108(1.2)(b): "the number of
     * months in the particular year, not exceeding twelve, for which such amounts were required to be remitted"), each
     * pay's the month it's paid in; none without a month.
     */
    private static Optional<WorkingMoney> averageMonthlyWithholding(List<Paid> paid) {
        long months = paid.stream()
                .filter(p -> p.deductions().remittance().isPositive())
                .map(Paid::month)
                .distinct()
                .count();
        return months == 0
                ? Optional.empty()
                : Optional.of(
                        sum(paid, p -> p.deductions().remittance()).toWorking().dividedBy(months));
    }

    /**
     * Each month's remitter type: the year's, but quarterly in each month a regular remitter that remits quarterly is a
     * new employer throughout (s. 108(1.13)): from the month it became one (s. 108(1.4)(a)) to the end of the quarter
     * (s. 108(1.41)) of the first month it doesn't meet all of s. 108(1.4)(b)'s conditions, a monthly withholding amount
     * under $1,000 ((i), s. 108(1.21): its pays' remittances for the month with what each corporation associated with
     * it was required to remit for it) and its remittances and returns on time ((ii), (iii)).
     */
    private List<RemitterType> monthTypes(PayrollRequest.Remitting facts, RemitterType type, List<Paid> paid) {
        var types = new ArrayList<>(Collections.nCopies(12, type));
        var from = facts.findNewEmployerFrom();
        if (from.isEmpty() || type != RemitterType.REGULAR || !facts.isRemitsQuarterly()) {
            return types;
        }
        var withheld = new TreeMap<Integer, Money>();
        paid.forEach(
                p -> withheld.merge(p.month().getMonthValue(), p.deductions().remittance(), Money::plus));
        Money below = remitterTables.file().getNewEmployerMonthlyWithholdingBelow();
        int until = 12;
        for (int m = from.get(); m <= 12; m++) {
            Money monthly = withheld.getOrDefault(m, Money.ZERO)
                    .plus(facts.getAssociatedMonthlyWithholding().getOrDefault(m, Money.ZERO));
            if (!facts.isCompliant() || !monthly.isLessThan(below)) {
                until = quarterEnd(m);
                break;
            }
        }
        for (int m = from.get(); m <= until; m++) {
            types.set(m - 1, RemitterType.QUARTERLY);
        }
        return types;
    }

    private static int quarterEnd(int month) {
        return (month - 1) / 3 * 3 + 3;
    }

    /**
     * Each pay's deductions remitted by the day its month's remitter type makes due, or for those withheld by the day
     * the employer ceased to carry on business, within 7 days of it where that's sooner (s. 108(2)): its period ends
     * that day, and a pay after it is remitted apart, by its own day.
     */
    private List<Remittance> remittances(List<RemitterType> types, List<Paid> paid, @Nullable LocalDate ceased) {
        var byPeriod = new TreeMap<LocalDate, List<Paid>>(
                paid.stream().collect(groupingBy(p -> period(types, p.date(), ceased)[0])));
        return byPeriod.values().stream()
                .map(pays -> remittance(types, pays, ceased))
                .toList();
    }

    /**
     * The remitting period a pay on {@code date} is in, by its month's type: a quarter, from its first month remitted
     * quarterly (a new employer's from the month it became one); a month; s. 108(1.1)(a)'s halves of a month (to the
     * 15th, the rest) or (b)'s four parts (the 1st to the 7th, the 8th to the 14th, the 15th to the 21st, the rest).
     */
    private static LocalDate[] period(List<RemitterType> types, LocalDate date, @Nullable LocalDate ceased) {
        var span = period(types, date);
        if (ceased != null && !ceased.isBefore(span[0]) && ceased.isBefore(span[1])) {
            return date.isAfter(ceased)
                    ? new LocalDate[] {ceased.plusDays(1), span[1]}
                    : new LocalDate[] {span[0], ceased};
        }
        return span;
    }

    private static LocalDate[] period(List<RemitterType> types, LocalDate date) {
        LocalDate first = date.withDayOfMonth(1);
        LocalDate last = date.withDayOfMonth(date.lengthOfMonth());
        int day = date.getDayOfMonth();
        return switch (types.get(date.getMonthValue() - 1)) {
            case QUARTERLY -> {
                int end = quarterEnd(date.getMonthValue());
                int start = end - 2;
                while (types.get(start - 1) != RemitterType.QUARTERLY) {
                    start++;
                }
                yield new LocalDate[] {
                    first.withMonth(start), first.withMonth(end).plusMonths(1).minusDays(1)
                };
            }
            case REGULAR -> new LocalDate[] {first, last};
            case ACCELERATED_THRESHOLD_1 ->
                day <= 15
                        ? new LocalDate[] {first, date.withDayOfMonth(15)}
                        : new LocalDate[] {date.withDayOfMonth(16), last};
            case ACCELERATED_THRESHOLD_2 ->
                day > 21
                        ? new LocalDate[] {date.withDayOfMonth(22), last}
                        : new LocalDate[] {
                            date.withDayOfMonth((day - 1) / 7 * 7 + 1), date.withDayOfMonth((day - 1) / 7 * 7 + 7)
                        };
        };
    }

    /**
     * Form PD7A's voucher (T4001): the period, its gross payroll in dollars (a quarterly remitter's, its last month's
     * only), the employees paid in each pay group's last pay period, and the employees' and employer's CPP and EI and
     * the tax, due as the remitter type has it.
     */
    private Remittance remittance(List<RemitterType> types, List<Paid> pays, @Nullable LocalDate ceased) {
        LocalDate paid = pays.getFirst().date();
        RemitterType remitter = types.get(paid.getMonthValue() - 1);
        var span = period(types, paid, ceased);
        var reported = remitter == RemitterType.QUARTERLY
                ? pays.stream()
                        .filter(p -> p.month().equals(YearMonth.from(span[1])))
                        .toList()
                : pays;
        LocalDate due = due(remitter, pays, ceased);
        return Remittance.builder()
                .type(remitter)
                .periodStart(span[0])
                .periodEnd(span[1])
                .dueDate(due)
                .paymentDate(employerPayroll.payableOn(due))
                .grossPayroll(sum(reported, p -> remuneration(p.pay())).roundedTo(Money.of(1), RoundingMode.HALF_UP))
                .numberOfEmployees(employeesInLastPayPeriod(pays))
                .amountPaid(sum(pays, p -> p.deductions().remittance()))
                .tables(employerPayroll.remittanceTablesUsed().plus(employerPayroll.holidaysTablesUsed()))
                .build();
    }

    /**
     * The remitter type's day for the period's pays, or within 7 days of the day the employer ceased to carry on
     * business where that's sooner for pays withheld on or before it: s. 108(2)'s "any amount deducted or withheld ...
     * that has not been remitted" when it ceased.
     */
    private LocalDate due(RemitterType remitter, List<Paid> pays, @Nullable LocalDate ceased) {
        LocalDate due = employerPayroll.remittanceDue(remitter, pays.getFirst().date());
        if (ceased == null || pays.getFirst().date().isAfter(ceased)) {
            return due;
        }
        LocalDate within = employerPayroll.ceasedBusinessDue(ceased);
        return within.isBefore(due) ? within : due;
    }

    /** By pay group (the frequency), those paid on the group's last pay day in the period, no one counted twice. */
    private static int employeesInLastPayPeriod(List<Paid> pays) {
        var groups = pays.stream().collect(groupingBy(p -> p.pay().getFrequency()));
        return (int) groups.values().stream()
                .flatMap(group -> {
                    LocalDate lastDay =
                            group.stream().map(Paid::date).max(naturalOrder()).orElseThrow();
                    return group.stream().filter(p -> p.date().equals(lastDay)).map(Paid::employee);
                })
                .distinct()
                .count();
    }

    /**
     * The province's tax on the year's remuneration, its pays, bonuses and taxable benefits and what's paid apart from
     * them, by month for its instalments: an employee's paid before their first pay given in the months it was paid in,
     * else in that pay's month.
     */
    private PayrollTax payrollTax(
            PayrollRequest request, Year year, InflationIndex prices, Province province, List<Paid> paid) {
        var payrollTax = payrollTaxes.get(province);
        SortedMap<YearMonth, Money> byMonth = new TreeMap<>();
        paid.forEach(p -> byMonth.merge(p.month(), remuneration(p.pay()), Money::plus));
        request.getPayrollTax()
                .getOtherRemuneration()
                .forEach(o -> byMonth.merge(YearMonth.from(o.getPaid()), o.getAmount(), Money::plus));
        for (int i = 0; i < request.getEmployees().size(); i++) {
            int employee = i;
            var toDate = request.getEmployees().get(i).getYearToDate();
            if (!toDate.getRemunerationByMonth().isEmpty()) {
                toDate.getRemunerationByMonth()
                        .forEach((month, amount) -> byMonth.merge(year.atMonth(month), amount, Money::plus));
                continue;
            }
            paid.stream()
                    .filter(p -> p.employee() == employee)
                    .map(Paid::month)
                    .min(naturalOrder())
                    .ifPresent(first ->
                            byMonth.merge(first, toDate.remunerationOr(toDate.getPensionableEarnings()), Money::plus));
        }
        Money remuneration = Money.sum(byMonth.values());
        refuseGroupsUnderTheirMembers(
                request.getPayrollTax().isEligible() ? remuneration : Money.ZERO,
                request.getPayrollTax().getGroups());
        // The exemption as the province's rules give it from what the request says of the employer and its groups.
        Money exemption = payrollTax.claimedExemption(year, prices, remuneration, request.getPayrollTax());
        return payrollTax.yearReturn(year, byMonth, exemption, prices, request.getPayrollTax());
    }

    /**
     * A group's remuneration is its members' together, the employer's included, a group being only employers that are
     * eligible at some time in the year (the province's payroll tax Act): one under the employer's year, where it's
     * eligible, and the eligible members given contradicts them. The employer's is the year's worked here (its pays,
     * year to date and what's paid apart), so a constraint would have to repeat the calculation to check it before.
     */
    private static void refuseGroupsUnderTheirMembers(Money employer, List<PayrollRequest.AssociatedGroup> groups) {
        var errors = new ArrayList<ValidationError>();
        for (int i = 0; i < groups.size(); i++) {
            var group = groups.get(i);
            Money members = employer.plus(group.getMembers().stream()
                    .filter(PayrollRequest.Member::isEligible)
                    .map(PayrollRequest.Member::getRemuneration)
                    .collect(Money.summing()));
            if (group.getRemuneration().isLessThan(members)) {
                errors.add(ValidationError.of(
                        "payrollTax.groups[" + i + "].remuneration",
                        "must be at least its eligible members' together, the employer's included ("
                                + members.asWritten()
                                + ")"));
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    private static Money employment(List<PayPeriodRequest> pays) {
        return sum(pays, DefaultPayrollCalculator::remuneration);
    }

    private static Money remuneration(PayPeriodRequest pay) {
        return pay.remuneration();
    }

    private static <T> Money sum(List<T> items, Function<T, Money> amount) {
        return items.stream().map(amount).collect(Money.summing());
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(
                year,
                y -> payPeriodCalculator
                        .tablesUsed(y)
                        .plus(deductionCalculator.tablesUsed(y))
                        .plus(returnTax.tablesUsed(y))
                        .plus(employerPayroll.remittanceTablesUsed())
                        .plus(employerPayroll.holidaysTablesUsed()),
                payrollTaxes.all(),
                (p, _) -> p.tablesUsed());
    }

    @Builder(toBuilder = true)
    private record Placed(PayPeriodRequest pay, int payPeriods, YearMonth month, LocalDate date) {

        Placed {
            requireNonNull(pay);
            requireNonNull(month);
            requireNonNull(date);
        }
    }

    /** A pay as remitted: whose (the employee's index), its request as deducted, its deductions, its month and day. */
    @Builder(toBuilder = true)
    private record Paid(
            int employee, PayPeriodRequest pay, PayPeriodDeductions deductions, YearMonth month, LocalDate date) {

        Paid {
            requireNonNull(pay);
            requireNonNull(deductions);
            requireNonNull(month);
            requireNonNull(date);
        }
    }

    /**
     * @param paid        the pays remitted on
     * @param remunerated the remuneration paid, by day, the payroll tax's: the pays, or a year's lapses alone
     */
    @Builder(toBuilder = true)
    private record Worked(
            EmployeeYear employee,
            List<Paid> paid,
            List<Paid> remunerated,
            Money yearToDateEiPremiums,
            TablesUsed tables) {

        Worked {
            requireNonNull(employee);
            paid = List.copyOf(paid);
            remunerated = List.copyOf(remunerated);
            requireNonNull(yearToDateEiPremiums);
            requireNonNull(tables);
        }
    }

    /**
     * The year's EI not deducted after what its pays recovered (EI Act s. 82(6)): a premium is reported "for the year
     * they were required" (RC4120), so one of this year's that a pay in it recovered is deducted in it (s. 95), and one
     * of the year before's amends that year's slip (T4001).
     *
     * @param thisYear               the recovered premiums of this year's payments, the year to date's among them: in
     *                               box 18
     * @param yearToDateNotDeducted  the premiums of this year's payments the year to date holds (D1, what they required)
     *                               not deducted by the first pay: out of box 18
     * @param notDeducted            this year's premiums not deducted, the pays' own and the year to date's, less those
     *                               a later pay recovered
     * @param yearBefore             the recovered premiums of the year before's payments
     */
    @Builder(toBuilder = true)
    private record EiRecovered(Money thisYear, Money yearToDateNotDeducted, Money notDeducted, Money yearBefore) {

        EiRecovered {
            requireNonNull(thisYear);
            requireNonNull(yearToDateNotDeducted);
            requireNonNull(notDeducted);
            requireNonNull(yearBefore);
        }

        static EiRecovered of(
                List<PayPeriodDeductions> stubs, Year year, List<PayPeriodRequest.DeductionNotRecovered> outstanding) {
            var recovered = stubs.stream()
                    .flatMap(s -> Optional.ofNullable(s.eiPremiumsRecovered()).stream())
                    .toList();
            Money thisYear = recoveredOf(recovered, r -> Year.from(r.payDate()).equals(year));
            Money yearToDate = sum(
                    outstanding.stream()
                            .filter(n -> Year.from(n.getPayDate()).equals(year))
                            .toList(),
                    PayPeriodRequest.DeductionNotRecovered::getEiPremiums);
            return builder()
                    .thisYear(thisYear)
                    .yearToDateNotDeducted(yearToDate)
                    .notDeducted(sum(stubs, PayPeriodDeductions::eiPremiumsNotDeducted)
                            .plus(yearToDate)
                            .minus(thisYear))
                    .yearBefore(
                            recoveredOf(recovered, r -> Year.from(r.payDate()).isBefore(year)))
                    .build();
        }

        private static Money recoveredOf(
                List<PayrollCalculator.Recovered> recovered, Predicate<PayrollCalculator.Recovered> of) {
            return sum(recovered.stream().filter(of).toList(), PayrollCalculator.Recovered::amount);
        }
    }
}
