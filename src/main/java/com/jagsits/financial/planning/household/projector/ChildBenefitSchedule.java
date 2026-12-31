package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitRequest;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitResponse;
import com.jagsits.financial.personal.benefit.child.ChildBenefits;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import com.jagsits.financial.planning.person.Dependant;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

/**
 * Each benefit year runs July to June on the adjusted income (ITA s. 122.6: the recipient's and their spouse's at its
 * end, split income in it) of the calendar year before it: a calendar year's January-June are last year's benefit
 * year's, its July-December this year's; none for a benefit year whose base year is before the projection.
 */
@RequiredArgsConstructor
final class ChildBenefitSchedule implements BenefitSchedule {

    private final ChildBenefitCalculator calculator;
    private final BenefitPaymentDates paymentDates;

    @Override
    public List<HouseholdFlow.Scheduled> payments(Inputs inputs) {
        if (inputs.dependants().isEmpty()) {
            return List.of();
        }
        Year year = inputs.year();
        var payments = new ArrayList<HouseholdFlow.Scheduled>();
        for (var benefitYear : List.of(year.minusYears(1), year)) {
            requests(inputs, benefitYear)
                    .forEach((recipient, request) -> pay(inputs, recipient, calculator.calculate(request), payments));
        }
        return payments;
    }

    /**
     * The year's July to December, its benefit year's on last year's return, again on the return as now assessed,
     * what they paid as refunded: the calculator's overpaid, each recipient's.
     */
    @Override
    public Map<PersonId, BenefitOverpayments> overpaid(Inputs asPaid, Inputs asAssessed) {
        Year year = asAssessed.year();
        var paid = requests(asPaid, year);
        var owed = new LinkedHashMap<PersonId, BenefitOverpayments>();
        requests(asAssessed, year).forEach((recipient, request) -> {
            var before = paid.get(recipient);
            var refunded = refunded(
                    year,
                    before == null ? List.of() : calculator.calculate(before).months());
            calculator
                    .calculate(request.toBuilder().refunded(refunded).build())
                    .findOverpaid()
                    .ifPresent(overpaid -> owed.merge(
                            recipient,
                            BenefitOverpayments.builder()
                                    .childBenefits(overpaid)
                                    .build(),
                            BenefitOverpayments::plus));
        });
        owed.values().removeIf(BenefitOverpayments::isNone);
        return owed;
    }

    /** What the year's months of a benefit year paid, through its December. */
    private static ChildBenefitCalculator.Refunded refunded(Year year, List<ChildBenefitResponse.Month> paid) {
        var months = paid.stream()
                .filter(m -> Year.from(m.month()).equals(year))
                .map(ChildBenefitResponse.Month::monthly)
                .reduce(ChildBenefits.NONE, ChildBenefits::plus);
        return ChildBenefitCalculator.Refunded.builder()
                .through(year.atMonth(12))
                .canadaChildBenefit(months.canadaChildBenefit())
                .childDisabilityBenefit(months.childDisabilityBenefit())
                .provincialChildBenefit(months.provincialChildBenefit())
                .build();
    }

    /** Each recipient's request for the benefit year, its incomes completed; none before the projection. */
    private static Map<PersonId, ChildBenefitRequest> requests(Inputs inputs, Year benefitYear) {
        var completed = new LinkedHashMap<PersonId, ChildBenefitRequest>();
        ChildBenefitRequests.of(
                        benefitYear,
                        inputs::provinceOf,
                        inputs::periodsAbroadOf,
                        inputs.inflation().rate(),
                        inputs.dependants(),
                        inputs.events())
                .forEach((recipient, request) ->
                        completed(inputs, recipient, request).ifPresent(r -> completed.put(recipient, r)));
        return completed;
    }

    /**
     * The recipient's and each spouse's incomes for the base year; none where the recipient's base year is before the
     * projection. A spouse's unknown base year is nil.
     */
    private static Optional<ChildBenefitRequest> completed(
            Inputs inputs, PersonId recipient, ChildBenefitRequest request) {
        var benefitYear = request.getBenefitYear();
        var assessed = inputs.baseYearIncomes().baseTaxationYear(recipient, benefitYear);
        if (assessed.isEmpty()) {
            return Optional.empty();
        }
        var completed = request.toBuilder()
                .netIncome(assessed.get().netIncome().atLeastZero())
                .adjustedIncome(assessed.get().adjustedIncome().atLeastZero());
        if (!inputs.inflation().rates().isEmpty()) {
            completed.prices(InflationIndexRequest.of(inputs.inflation()));
        }
        return Optional.of(ChildBenefitRequests.withCohabitation(
                completed.build(), recipient, inputs.events(), spouse -> spouse(inputs, spouse, benefitYear)));
    }

    private static ChildBenefitRequest.Spouse spouse(Inputs inputs, PersonId spouse, BenefitYear benefitYear) {
        var assessed = inputs.baseYearIncomes().baseTaxationYear(spouse, benefitYear);
        return ChildBenefitRequest.Spouse.builder()
                .netIncome(assessed.map(AssessedIncome::netIncome)
                        .orElse(Money.ZERO)
                        .atLeastZero())
                .adjustedIncome(assessed.map(AssessedIncome::adjustedIncome)
                        .orElse(Money.ZERO)
                        .atLeastZero())
                .build();
    }

    private void pay(
            Inputs inputs, PersonId recipient, ChildBenefitResponse response, List<HouseholdFlow.Scheduled> payments) {
        var read = response.engine().tablesUsed().plus(paymentDates.tablesUsed());
        boolean counted = false;
        for (var month : response.months()) {
            if (!Year.from(month.month()).equals(inputs.year())) {
                continue;
            }
            var date = paymentDates.childBenefitPaymentDate(month.month());
            if (!inputs.isPaid(date)) {
                continue;
            }
            counted |= month.children() > 0;
            var benefits = month.monthly();
            var eligibleChildren = eligibleChildren(inputs, recipient, month.month());
            var eligibleDtc = eligibleChildren.stream()
                    .filter(Dependant::isDisabilityTaxCredit)
                    .toList();
            if (inputs.isPaid(date)) {
                if (benefits.canadaChildBenefit().isPositive()) {
                    payments.add(inputs.benefit(
                            date,
                            recipient,
                            HouseholdFlow.Benefit.Program.CANADA_CHILD_BENEFIT,
                            benefits.canadaChildBenefit(),
                            splitEqually(benefits.canadaChildBenefit(), eligibleChildren),
                            read));
                }
                if (benefits.childDisabilityBenefit().isPositive()) {
                    payments.add(inputs.benefit(
                            date,
                            recipient,
                            HouseholdFlow.Benefit.Program.CHILD_DISABILITY_BENEFIT,
                            benefits.childDisabilityBenefit(),
                            splitEqually(benefits.childDisabilityBenefit(), eligibleDtc),
                            read));
                }
                if (benefits.provincialChildBenefit().isPositive()) {
                    payments.add(inputs.benefit(
                            date,
                            recipient,
                            HouseholdFlow.Benefit.Program.PROVINCIAL_CHILD_BENEFIT,
                            benefits.provincialChildBenefit(),
                            splitEqually(benefits.provincialChildBenefit(), eligibleChildren),
                            read));
                }
            }
        }
        if (counted) {
            inputs.booked().read(response.engine().tablesUsed());
        }
    }

    private static List<Dependant> eligibleChildren(Inputs inputs, PersonId recipient, YearMonth month) {
        LocalDate start = month.atDay(1);
        return inputs.dependants().stream()
                .filter(d -> d.getType() == Dependant.Type.CHILD
                        && d.getBirthDate().isBefore(start)
                        && d.getBirthDate().plusYears(18).isAfter(start)
                        && d.findLastYear()
                                .map(y -> !month.isAfter(
                                        YearMonth.of(y.getValue(), 12).plusMonths(6)))
                                .orElse(true)
                        && ChildBenefitRequests.isRecipient(d, recipient, month, inputs.events()))
                .toList();
    }

    private static Map<PersonId, Money> splitEqually(Money amount, List<Dependant> children) {
        if (!amount.isPositive() || children.isEmpty()) {
            return Map.of();
        }
        var weights = new LinkedHashMap<PersonId, BigDecimal>(children.size());
        for (var child : children) {
            weights.put(child.getId(), BigDecimal.ONE);
        }
        return amount.sharedAmong(weights);
    }
}
