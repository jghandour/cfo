package com.jagsits.financial.payroll.specification;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.CalculatorYear;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.payroll.PayPeriodRequest;
import com.jagsits.financial.payroll.PayrollCalculator;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.payroll.PayrollNormalizer;
import com.jagsits.financial.payroll.PayrollRequest;
import java.math.BigDecimal;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationContext;
import org.springframework.util.function.SingletonSupplier;
import tools.jackson.databind.JsonNode;

/**
 * The one class of the specification that knows the engine (SpecificationIsolationTest), run as its endpoint runs it:
 * the normalizer, then calculate.
 */
final class PayrollEngine {

    private static final SingletonSupplier<ApplicationContext> CONTEXT =
            SingletonSupplier.of(SpecificationContextEngine::context);

    private static final Supplier<PayrollCalculator> CALCULATOR =
            SingletonSupplier.of(() -> CONTEXT.obtain().getBean(PayrollCalculator.class));

    private static final Supplier<PayrollNormalizer> NORMALIZER =
            SingletonSupplier.of(() -> CONTEXT.obtain().getBean(PayrollNormalizer.class));

    private static final Supplier<PayrollDeductionCalculator> DEDUCTIONS =
            SingletonSupplier.of(() -> CONTEXT.obtain().getBean(PayrollDeductionCalculator.class));

    private PayrollEngine() {}

    /** A return's CPP and EI with self-employed earnings through {@code PayrollDeductionCalculator.onReturn}. */
    static Map<String, String> onReturn(PayrollReturnModel.SelfEmployedCase c) {
        var contributor = PayrollDeductionCalculator.Contributor.builder()
                .birthDate(c.birthDate())
                .dateOfDeath(c.dateOfDeath())
                .electedToStop(c.electedToStop())
                .electionRevoked(c.electionRevoked())
                .disabledMonths(c.disabledMonths())
                .build();
        var slips = c.slips().stream()
                .map(s -> PayrollDeductionCalculator.T4Earnings.builder()
                        .pensionableEarnings(Money.of(s.pensionable()))
                        .insurableEarnings(Money.of(s.insurable()))
                        .deducted(PayrollDeductionCalculator.Deducted.builder()
                                .cpp(Money.of(s.cpp()))
                                .secondAdditionalCpp(Money.of(s.secondCpp()))
                                .eiPremiums(Money.of(s.ei()))
                                .eiPremiumsNotDeducted(Money.of(s.eiNotDeducted()))
                                .build())
                        .build())
                .toList();
        var result = DEDUCTIONS
                .get()
                .onReturn(
                        c.year(),
                        contributor,
                        slips,
                        Money.of(c.selfEmployedEarnings()),
                        InflationIndex.of(PayrollLaw.LAST_PUBLISHED, Rate.of(c.inflation())));
        var out = new LinkedHashMap<String, String>();
        out.put("baseCpp", exact(result.baseCpp().amount()));
        out.put("enhancedCpp", exact(result.enhancedCpp().amount()));
        out.put("cppOverpayment", exact(result.cppOverpayment().amount()));
        out.put("eiPremiums", exact(result.eiPremiums().amount()));
        out.put("eiOverpayment", exact(result.eiOverpayment().amount()));
        out.put("selfEmployedBaseCpp", exact(result.selfEmployedBaseCpp().amount()));
        out.put("selfEmployedDeduction", exact(result.selfEmployedDeduction().amount()));
        out.put("selfEmployedPayable", exact(result.selfEmployedPayable().amount()));
        out.put(
                "selfEmployedRequired.base",
                exact(result.selfEmployedRequired().base().amount()));
        out.put(
                "selfEmployedRequired.firstAdditional",
                exact(result.selfEmployedRequired().firstAdditional().amount()));
        out.put(
                "selfEmployedRequired.secondAdditional",
                exact(result.selfEmployedRequired().secondAdditional().amount()));
        return out;
    }

    /** The years the calculator offers ({@code GET /api/v1/payroll/years}). */
    static List<Year> offeredYears() {
        return CONTEXT.obtain().getBean(PublishedYears.class).of(CALCULATOR.get()).years().stream()
                .map(CalculatorYear::year)
                .toList();
    }

    /**
     * An employer's year of payroll through the engine's {@code PayrollCalculator.calculate}, by
     * PayrollYearModel.paths' names. A year with no pays has no pay to give its inflation, so the request's prices
     * (and, empty, its wages) give it: the year's rate from the latest tables' year on.
     */
    static Map<String, String> calculateYear(PayrollYearModel.Employer e) {
        var request = PayrollRequest.builder()
                .remitting(PayrollRequest.Remitting.builder()
                        .secondYearBefore(pastYear(e.remitting().secondBefore()))
                        .firstYearBefore(pastYear(e.remitting().firstBefore()))
                        .precedingYearElection(e.remitting().electsPrecedingYear())
                        .compliant(e.remitting().compliant())
                        .remitsQuarterly(e.remitting().remitsQuarterly())
                        .newEmployerFrom(e.remitting().newEmployerFrom())
                        .ceasedBusiness(e.remitting().ceasedBusiness())
                        .associatedMonthlyWithholding(e.remitting().associatedMonthly().entrySet().stream()
                                .collect(Collectors.toMap(Map.Entry::getKey, m -> Money.of(m.getValue()))))
                        .build())
                .payrollTax(PayrollRequest.PayrollTaxFacts.builder()
                        .eligible(e.healthTax().eligible())
                        .establishmentDays(e.healthTax().establishmentDays())
                        .ceasedEstablishment(e.healthTax().ceasedEstablishment())
                        .yearsSubjectToTax(
                                Objects.requireNonNullElse(e.healthTax().yearsSubjectToTax(), Set.of()))
                        .estimatedRemuneration(
                                e.healthTax().estimatedRemuneration() == null
                                        ? null
                                        : Money.of(e.healthTax().estimatedRemuneration()))
                        .priorYearRemuneration(
                                e.healthTax().priorYearRemuneration() == null
                                        ? null
                                        : Money.of(e.healthTax().priorYearRemuneration()))
                        .groups(e.healthTax().groups().stream()
                                .map(g -> PayrollRequest.AssociatedGroup.builder()
                                        .remuneration(Money.of(g.remuneration()))
                                        .highestDays(g.highestDays())
                                        .allocated(Money.of(g.allocated()))
                                        .members(g.members().stream()
                                                .map(m -> PayrollRequest.Member.builder()
                                                        .remuneration(Money.of(m.remuneration()))
                                                        .establishmentDays(m.days())
                                                        .eligible(m.eligible())
                                                        .allocated(Money.of(m.allocated()))
                                                        .build())
                                                .toList())
                                        .build())
                                .toList())
                        .otherRemuneration(e.healthTax().otherPaid().stream()
                                .map(o -> PayrollRequest.OtherRemuneration.builder()
                                        .paid(o.paid())
                                        .amount(Money.of(o.amount()))
                                        .build())
                                .toList())
                        .build())
                .employees(e.employees().stream()
                        .map(employee -> employee(e, employee))
                        .toList())
                .prices(
                        e.employees().stream()
                                        .allMatch(employee -> employee.pays().isEmpty())
                                ? InflationIndexRequest.builder()
                                        .base(PayrollLaw.LAST_PUBLISHED)
                                        .rate(Rate.of(e.inflation()))
                                        .build()
                                : null)
                .wages(
                        e.wageInflation() != null
                                        || e.employees().stream()
                                                .allMatch(employee ->
                                                        employee.pays().isEmpty())
                                ? InflationIndexRequest.builder()
                                        .base(PayrollLaw.LAST_PUBLISHED)
                                        .rate(Rate.of(e.wageGrowth()))
                                        .build()
                                : null)
                .build();
        PayrollCalculator.PayrollResponse response;
        try {
            response = CALCULATOR.get().calculate(NORMALIZER.get().normalize(request));
        } catch (InvalidRequestException refused) {
            return Map.of(
                    "refused",
                    refused.getErrors().stream()
                            .map(ValidationError::field)
                            .sorted()
                            .collect(Collectors.joining(",")));
        }

        var out = new LinkedHashMap<String, String>();
        flatten("", Json.mapper().valueToTree(response), out);
        return out;
    }

    /**
     * Every leaf of the response by its JSON path ({@code employees[0].t4.cpp}, {@code remitting.remitted.3}), each
     * written as the comparison reads it; the engine's own metadata (its version and tables, the year asked) aside.
     */
    private static void flatten(String path, JsonNode node, Map<String, String> out) {
        if (node.isObject()) {
            for (var field : node.properties()) {
                String name = path.isEmpty() ? field.getKey() : path + "." + field.getKey();
                if (!name.equals("engine") && !name.equals("year")) {
                    flatten(name, field.getValue(), out);
                }
            }
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                flatten(path + "[" + i + "]", node.get(i), out);
            }
        } else if (node.isNumber()) {
            out.put(path, exact(node.decimalValue()));
        } else if (!node.isNull()) {
            out.put(path, node.asString());
        }
    }

    private static PayrollRequest.Employee employee(PayrollYearModel.Employer e, PayrollYearModel.Employee employee) {
        var opening = employee.yearToDate();
        return PayrollRequest.Employee.builder()
                .yearToDate(
                        opening == null
                                ? PayPeriodRequest.YearToDate.builder().build()
                                : yearToDate(opening.factors())
                                        .withIncomeTaxDeducted(Money.of(opening.incomeTax()))
                                        .withInsurableEarnings(money(opening.insurable()))
                                        .withRppContributions(
                                                Money.of(Objects.requireNonNullElse(opening.rpp(), BigDecimal.ZERO)))
                                        .withUnionDues(Money.of(
                                                Objects.requireNonNullElse(opening.unionDues(), BigDecimal.ZERO)))
                                        .withRemunerationByMonth(
                                                opening.byMonth() == null ? Map.of() : byMonth(opening.byMonth())))
                .payPeriodEnd(employee.undated() ? null : employee.periodEnd())
                .disabledMonths(employee.disabledMonths())
                // With no pays, the death is the employee's own; with pays, each pay's, and the employee's beside them
                // only where the model gives it so (refused).
                .dateOfDeath(employee.pays().isEmpty() || employee.deathOfItsOwn() ? employee.dateOfDeath() : null)
                .deductionsNotRecovered(employee.notRecovered().stream()
                        .map(n -> PayPeriodRequest.DeductionNotRecovered.builder()
                                .payDate(n.payDate())
                                .cpp(Money.of(n.baseCpp()))
                                .secondAdditionalCpp(Money.of(n.secondCpp()))
                                .eiPremiums(Money.of(n.ei()))
                                .build())
                        .toList())
                .pays(employee.pays().stream()
                        .map(paid -> PayPeriodRequest.builder()
                                .year(e.year())
                                .inflationRate(Rate.of(e.inflation()))
                                .frequency(
                                        Frequency.valueOf(employee.frequency().name()))
                                .payPeriodsInYear(employee.payPeriodsInYear())
                                .payDate(employee.undated() ? null : paid.date())
                                .payDay(paid.payDay())
                                .owedAtDeath(paid.owedAtDeath())
                                .notOnPayDay(paid.notOnPayDay())
                                .grossPay(Money.of(paid.grossPay()))
                                .arrears(Money.of(paid.arrears()))
                                .taxableBenefits(Money.of(paid.benefits()))
                                .bonus(Money.of(paid.bonus()))
                                .bonusType(
                                        switch (paid.nonPeriodic()) {
                                            case PayrollModel.NonPeriodic.Bonus _ -> PayPeriodRequest.BonusType.BONUS;
                                            case PayrollModel.NonPeriodic.RetroactiveIncrease _ ->
                                                PayPeriodRequest.BonusType.RETROACTIVE_INCREASE;
                                        })
                                .previousGrossPay(
                                        paid.nonPeriodic() instanceof PayrollModel.NonPeriodic.RetroactiveIncrease r
                                                ? Money.of(r.previousRate())
                                                : null)
                                .retroactivePayPeriods(
                                        paid.nonPeriodic() instanceof PayrollModel.NonPeriodic.RetroactiveIncrease r
                                                ? r.periods()
                                                : null)
                                .authorizedDeductionsPaysLeft(paid.authorizedPaysLeft())
                                .registeredPlanContributions(Money.of(paid.rpp()))
                                .bonusRegisteredPlanContributions(Money.of(paid.bonusRpp()))
                                .bonusNonCashBenefit(Money.of(Objects.requireNonNull(paid.bonusNonCash())))
                                .employerPaidRegisteredPlanContributions(
                                        Money.of(Objects.requireNonNull(paid.employerPaid())))
                                .bonusEmployerPaidRegisteredPlanContributions(
                                        Money.of(Objects.requireNonNull(paid.bonusEmployerPaid())))
                                .rppContributions(Money.of(Objects.requireNonNull(paid.pensionPlan())))
                                .supportPayments(Money.of(paid.support()))
                                .unionDues(Money.of(paid.unionDues()))
                                .supportPaymentsNotDeducted(money(paid.supportNotDeducted()))
                                .unionDuesNotDeducted(money(paid.unionDuesNotDeducted()))
                                .registeredPlanContributionsNotDeducted(money(paid.rppNotDeducted()))
                                .bonusRegisteredPlanContributionsNotDeducted(money(paid.bonusRppNotDeducted()))
                                .cppNotDeducted(money(paid.cppNotDeducted()))
                                .secondAdditionalCppNotDeducted(money(paid.secondNotDeducted()))
                                .eiPremiumsNotDeducted(money(paid.eiNotDeducted()))
                                .authorizedDeductions(PayPeriodRequest.AuthorizedDeductions.builder()
                                        .childCareExpenses(
                                                Money.of(employee.authorized().childCare()))
                                        .supportPayments(
                                                Money.of(employee.authorized().support()))
                                        .employmentExpenses(
                                                Money.of(employee.authorized().employmentExpenses()))
                                        .commissionEmployeeExpenses(
                                                Money.of(employee.authorized().commissionExpenses()))
                                        .rrspContribution(
                                                Money.of(employee.authorized().rrsp()))
                                        .build())
                                .northernResidentsDeduction(Money.of(employee.northern()))
                                .age(employee.age())
                                .birthDate(employee.birthDate())
                                .dateOfDeath(employee.dateOfDeath())
                                .pensionableMonths(employee.pensionableMonths())
                                .cppElectedToStop(
                                        employee.cppElectedToStop() == null
                                                ? null
                                                : e.year().atMonth(employee.cppElectedToStop()))
                                .cppElectionRevoked(employee.cppElectionRevoked())
                                .cppStopped(employee.cppStopped())
                                .eiExempt(paid.eiExempt())
                                .federalClaim(money(employee.federalClaim()))
                                .provincialClaim(money(employee.provincialClaim()))
                                .provincialReductionDependants(employee.dependants())
                                .additionalTax(Money.of(employee.additionalTax()))
                                .payPeriodRegularRemuneration(regularRemuneration(paid.periodRegular()))
                                .build())
                        .toList())
                .build();
    }

    private static PayrollRequest.@Nullable PastYear pastYear(PayrollYearModel.@Nullable PastYear year) {
        return year == null
                ? null
                : PayrollRequest.PastYear.builder()
                        .required(Money.of(year.required()))
                        .months(year.months())
                        .remitted(byMonth(year.remitted()))
                        .associatedRemitted(byMonth(year.associated()))
                        .otherEmployers(year.others().stream()
                                .map(o -> PayrollRequest.OtherEmployer.builder()
                                        .remitted(byMonth(o.remitted()))
                                        .associatedInSecondYearAfter(o.associated())
                                        .propertyAcquired(o.acquired())
                                        .woundUp(woundUp(o.woundUp()))
                                        .build())
                                .toList())
                        .build();
    }

    private static PayrollRequest.@Nullable WoundUp woundUp(PayrollYearModel.@Nullable WoundUp woundUp) {
        if (woundUp == null) {
            return null;
        }
        return PayrollRequest.WoundUp.builder()
                .year(woundUp.year())
                .employerId(CorporationId.of(woundUp.employerId()))
                .shareClasses(woundUp.shareClasses().stream()
                        .map(k -> ShareClass.builder()
                                .id(ShareClassId.of(k.id()))
                                .issuedShares(k.issuedShares())
                                .build())
                        .toList())
                .shareholders(woundUp.shareholders().stream()
                        .map(h -> Shareholding.builder()
                                .holderId(PartyId.of(h.holderId()))
                                .shareClassId(ShareClassId.of(h.shareClassId()))
                                .shares(h.shares())
                                .build())
                        .toList())
                .notAtArmsLengthPersons(woundUp.notAtArmsLengthPersons().stream()
                        .sorted()
                        .map(PartyId::of)
                        .toList())
                .build();
    }

    /** A bonus's pay period's regular remuneration paid on another day, as the model's RegularPay has it. */
    private static PayPeriodRequest.@Nullable RegularRemuneration regularRemuneration(
            PayrollModel.@Nullable RegularPay regular) {
        return regular == null
                ? null
                : PayPeriodRequest.RegularRemuneration.builder()
                        .grossPay(Money.of(regular.grossPay()))
                        .arrears(Money.of(regular.arrears()))
                        .taxableBenefits(Money.of(regular.benefits()))
                        .registeredPlanContributions(Money.of(regular.rpp()))
                        .supportPayments(Money.of(regular.support()))
                        .unionDues(Money.of(regular.unionDues()))
                        .enhancedCpp(Money.of(regular.enhancedCpp()))
                        .build();
    }

    private static Map<Integer, Money> byMonth(Map<Integer, BigDecimal> amounts) {
        return amounts.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, a -> Money.of(a.getValue())));
    }

    private static PayPeriodRequest.YearToDate yearToDate(PayrollModel.YearToDate ytd) {
        return PayPeriodRequest.YearToDate.builder()
                .remuneration(money(ytd.remuneration()))
                .pensionableEarnings(Money.of(ytd.pensionable()))
                .cpp(Money.of(ytd.cpp()))
                .secondAdditionalCpp(Money.of(ytd.secondCpp()))
                .eiPremiums(Money.of(ytd.ei()))
                .bonuses(Money.of(ytd.bonuses()))
                .bonusesEnhancedCpp(Money.of(ytd.bonusesEnhancedCpp()))
                .bonusesRegisteredPlanContributions(Money.of(ytd.bonusesRpp()))
                .bonusesNonCashBenefits(Money.of(ytd.bonusesNonCash()))
                .mostRecentPay(money(ytd.mostRecentPay()))
                .bonusesCpp(money(ytd.bonusesCpp()))
                .bonusesEiPremiums(money(ytd.bonusesEi()))
                .bonusesCppDeducted(money(ytd.bonusesCppDeducted()))
                .bonusesEiPremiumsDeducted(money(ytd.bonusesEiDeducted()))
                .registeredPlanContributions(money(ytd.registeredPlans()))
                .supportPayments(Money.of(ytd.supportPaid()))
                .insurableEarnings(money(ytd.insurable()))
                .build();
    }

    /** A figure as the response writes it, its trailing zeros dropped. */
    private static String exact(BigDecimal amount) {
        return amount.signum() == 0 ? "0" : amount.stripTrailingZeros().toPlainString();
    }

    private static @Nullable Money money(@Nullable BigDecimal amount) {
        return amount == null ? null : Money.of(amount);
    }
}
