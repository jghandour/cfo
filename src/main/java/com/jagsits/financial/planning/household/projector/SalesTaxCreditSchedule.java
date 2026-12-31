package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;
import static org.apache.commons.lang3.ObjectUtils.max;
import static org.apache.commons.lang3.ObjectUtils.min;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Refunded;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.CreditMonth;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.Overpaid;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCredits;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A single person's for them and their children under 19; of a couple, the first listed claims both credits for the
 * couple while they live together (the other's request saying the spouse is designated), the province's going to the
 * spouse it designates instead, on that spouse's own request. Each claimant's request is built for the benefit year as
 * a whole (SalesTaxCreditRequests), the same in both calendar years its months fall in, so its 12 months are one year
 * however the household changes. A claimant's months after their death that the province's credits keep theirs are paid
 * to the survivor. None before the recipient is an eligible individual (the calculator's test).
 */
@RequiredArgsConstructor
final class SalesTaxCreditSchedule implements BenefitSchedule {

    private final SalesTaxCreditCalculator calculator;
    private final ByProvince<ProvincialResidenceMapping> mappings;
    private final BenefitPaymentDates paymentDates;

    @Override
    public List<HouseholdFlow.Scheduled> payments(Inputs inputs) {
        Year year = inputs.year();
        var payments = new ArrayList<HouseholdFlow.Scheduled>();
        var benefitYears = claimedYears(inputs, (claimant, benefit) -> months(claimant, benefit, inputs, null));
        if (benefitYears.isEmpty()) {
            return payments;
        }
        var firstHalf = BenefitYear.of(year.atMonth(1)).startYear();
        var secondHalf = BenefitYear.of(year.atMonth(12)).startYear();
        var people = inputs.people();
        int peopleCount = people.size();
        var firstClaimed = new @Nullable ClaimedMonths[peopleCount];
        var secondClaimed = new @Nullable ClaimedMonths[peopleCount];
        for (int p = 0; p < peopleCount; p++) {
            var id = people.get(p).getId();
            firstClaimed[p] = benefitYears.get(
                    ClaimedYear.builder().id(id).benefitYear(firstHalf).build());
            secondClaimed[p] = benefitYears.get(
                    ClaimedYear.builder().id(id).benefitYear(secondHalf).build());
        }
        for (int m = 1; m <= 12; m++) {
            var month = year.atMonth(m);
            var active = m <= 6 ? firstClaimed : secondClaimed;
            for (int p = 0; p < peopleCount; p++) {
                var claimed = active[p];
                if (claimed != null) {
                    var credits = claimed.find(month);
                    if (credits != null) {
                        payToRecipients(payments, inputs, claimed.payee(month, inputs), credits);
                    }
                }
            }
        }
        return payments;
    }

    /**
     * Each claimant's year's months again on the base year as now assessed, with what was paid for them as refunded:
     * the calculator's overpaid, owed by the one paid at the year's end.
     */
    @Override
    public Map<PersonId, BenefitOverpayments> overpaid(Inputs asPaid, Inputs asAssessed) {
        var paid = claimedYears(asPaid, (claimant, benefit) -> months(claimant, benefit, asPaid, null));
        var owed = new LinkedHashMap<PersonId, BenefitOverpayments>();
        claimedYears(asAssessed, (claimant, benefit) -> {
                    var before = paid.get(ClaimedYear.builder()
                            .id(claimant.id())
                            .benefitYear(benefit.startYear())
                            .build());
                    return months(
                            claimant,
                            benefit,
                            asAssessed,
                            before == null ? Refunded.builder().build() : before.refunded());
                })
                .values()
                .forEach(claimed -> claimed.findOverpaid()
                        .ifPresent(overpaid -> owed.merge(
                                claimed.payee(asAssessed.year().atMonth(12), asAssessed),
                                BenefitOverpayments.builder()
                                        .salesTaxCredits(overpaid)
                                        .build(),
                                BenefitOverpayments::plus)));
        owed.values().removeIf(BenefitOverpayments::isNone);
        return owed;
    }

    /**
     * The claimants of each benefit year the year's months are in: none of a benefit year once they died by its base
     * year's end (ITA s. 122.5(2)(a)), nor without a return for it.
     */
    private Map<ClaimedYear, ClaimedMonths> claimedYears(
            Inputs inputs, BiFunction<Claimant, BenefitYear, ClaimedMonths> months) {
        var claimed = new LinkedHashMap<ClaimedYear, ClaimedMonths>();
        Year year = inputs.year();
        for (var benefit : List.of(BenefitYear.of(year.atMonth(1)), BenefitYear.of(year.atMonth(12)))) {
            for (var person : inputs.people()) {
                var id = person.getId();
                if (!inputs.isAliveOn(id, benefit.startYear().atDay(1))
                        || inputs.baseYearIncomes()
                                .baseTaxationYear(id, benefit)
                                .isEmpty()) {
                    continue;
                }
                claimed.put(
                        ClaimedYear.builder()
                                .id(id)
                                .benefitYear(benefit.startYear())
                                .build(),
                        months.apply(Claimant.of(person, benefit, inputs, mappings), benefit));
            }
        }
        return claimed;
    }

    private void payToRecipients(
            List<HouseholdFlow.Scheduled> payments, Inputs inputs, PersonId claimant, CreditMonth credits) {
        var groceries = credits.groceriesAndEssentials();
        var provincial = credits.provincialBenefit();
        inputs.booked().read(groceries.tables());
        groceries
                .findPaymentDate()
                .ifPresent(date -> inputs.deposit(
                        payments,
                        date,
                        claimant,
                        HouseholdFlow.Benefit.Program.GROCERIES_AND_ESSENTIALS_BENEFIT,
                        groceries.paid(),
                        groceries.tables().plus(paymentDates.tablesUsed())));
        provincial
                .findPaymentDate()
                .filter(_ -> provincial.paid().isPositive())
                .ifPresent(date -> inputs.deposit(
                        payments,
                        date,
                        claimant,
                        HouseholdFlow.Benefit.Program.PROVINCIAL_BENEFIT,
                        provincial.paid(),
                        provincial.tables().plus(paymentDates.tablesUsed())));
    }

    /** @param refunded what was paid for the months on an earlier assessment; null for none */
    private ClaimedMonths months(Claimant claimant, BenefitYear benefit, Inputs inputs, @Nullable Refunded refunded) {
        Year baseYear = benefit.baseYear();
        var request = claimant.request();
        var individual = request.getIndividual();
        var spouse = request.findSpouse();
        var costs = inputs.residenceCosts()
                .apply(baseYear)
                .orElse(ResidenceCosts.builder()
                        .rent(Money.ZERO)
                        .propertyTax(Money.ZERO)
                        .build());
        var response = calculator.calculate(SalesTaxCreditRequests.withResidenceCosts(
                request.toBuilder()
                        .individual(individual.toBuilder()
                                .netIncome(netIncome(claimant.id(), benefit, inputs))
                                .adjustedIncome(adjustedIncome(claimant.id(), benefit, inputs))
                                .build())
                        .spouse(spouse.map(s -> s.toBuilder()
                                        .netIncome(netIncome(claimant.getSpouse(), benefit, inputs))
                                        .adjustedIncome(adjustedIncome(claimant.getSpouse(), benefit, inputs))
                                        .build())
                                .orElse(null))
                        .refunded(refunded)
                        .firstMonth(max(benefit.firstMonth(), inputs.year().atMonth(1)))
                        .lastMonth(min(
                                benefit.firstMonth().plusMonths(11),
                                inputs.year().atMonth(12)))
                        .build(),
                claimant.id(),
                claimant.findSpouse().orElse(null),
                costs,
                inputs.people(),
                inputs.events()));
        return ClaimedMonths.builder()
                .claimant(claimant.id())
                .spouse(claimant.findSpouse().orElse(null))
                .months(response.months())
                .paid(response.paid())
                .overpaid(response.findOverpaid().orElse(null))
                .build();
    }

    private static Money netIncome(PersonId id, BenefitYear benefit, Inputs inputs) {
        return inputs.baseYearIncomes()
                .baseTaxationYear(id, benefit)
                .map(AssessedIncome::netIncome)
                .orElse(Money.ZERO);
    }

    private static Money adjustedIncome(PersonId id, BenefitYear benefit, Inputs inputs) {
        return inputs.baseYearIncomes()
                .baseTaxationYear(id, benefit)
                .map(AssessedIncome::adjustedIncome)
                .orElse(Money.ZERO);
    }

    /**
     * A person as their claims for a benefit year see them, the same every month.
     *
     * @param spouse  the spouse of the benefit year's union
     * @param request the household as it stands over the benefit year, without the incomes
     */
    @Builder(toBuilder = true)
    private record Claimant(PersonId id, @Nullable PersonId spouse, SalesTaxCreditsRequest request) {

        private Claimant {
            requireNonNull(id);
            requireNonNull(request);
        }

        static Claimant of(
                Taxpayer person, BenefitYear benefit, Inputs inputs, ByProvince<ProvincialResidenceMapping> mappings) {
            var union = SalesTaxCreditRequests.findUnion(person.getId(), inputs.events(), benefit);
            var spouse = union.map(u -> u.first().equals(person.getId()) ? u.second() : u.first())
                    .orElse(null);
            return Claimant.builder()
                    .id(person.getId())
                    .spouse(spouse)
                    .request(SalesTaxCreditRequests.of(
                                    person,
                                    benefit,
                                    SalesTaxCreditRequests.Household.builder()
                                            .people(inputs.people())
                                            .dependants(inputs.dependants())
                                            .events(inputs.events())
                                            .mappings(mappings)
                                            .build(),
                                    union.orElse(null))
                            .toBuilder()
                            .prices(InflationIndexRequest.of(inputs.inflation()))
                            .build())
                    .build();
        }

        Optional<PersonId> findSpouse() {
            return Optional.ofNullable(spouse);
        }

        PersonId getSpouse() {
            return findSpouse().orElseThrow(() -> new IllegalStateException(id + " has no spouse"));
        }
    }

    /**
     * The rows of a claimant's benefit year within the year, as the response has them: after the claimant's death, the
     * months a credit is still theirs.
     *
     * @param spouse the spouse of the benefit year's union
     * @param overpaid null without a refunded asked
     */
    @Builder(toBuilder = true)
    private record ClaimedMonths(
            PersonId claimant,
            @Nullable PersonId spouse,
            List<CreditMonth> months,
            SalesTaxCredits paid,
            @Nullable Overpaid overpaid) {

        private ClaimedMonths {
            requireNonNull(claimant);
            months = List.copyOf(months);
            requireNonNull(paid);
        }

        Refunded refunded() {
            return Refunded.builder()
                    .groceriesAndEssentials(paid.groceriesAndEssentials())
                    .provincialBenefit(paid.provincialBenefit())
                    .build();
        }

        Optional<Overpaid> findOverpaid() {
            return Optional.ofNullable(overpaid);
        }

        /**
         * Who is paid the month's: the claimant; after their death, what a province's credit keeps theirs is the
         * estate's, paid, as the CPP death benefit is, to a surviving spouse alive at the month's beginning.
         */
        PersonId payee(YearMonth month, Inputs inputs) {
            if (inputs.isAliveOn(claimant, month.atDay(1))
                    || spouse == null
                    || !inputs.isAliveOn(spouse, month.atDay(1))) {
                return claimant;
            }
            return spouse;
        }

        @Nullable
        CreditMonth find(YearMonth month) {
            for (int i = 0; i < months.size(); i++) {
                var m = months.get(i);
                if (m.month().equals(month)) {
                    return m;
                }
            }
            return null;
        }
    }

    @Builder(toBuilder = true)
    private record ClaimedYear(PersonId id, Year benefitYear) {

        private ClaimedYear {
            requireNonNull(id);
            requireNonNull(benefitYear);
        }
    }
}
