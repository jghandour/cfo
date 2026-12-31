package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.credit.OntarioResidence;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.CreditMonth;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.GroceriesPayment;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.Overpaid;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.PaidTo;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.ProvincialBenefit;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.ProvincialCredit;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCredits;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.payment.PaymentDatesTestUtils;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.OntarioHome;
import com.jagsits.financial.planning.person.ProvincialHome;
import com.jagsits.financial.planning.person.Residence;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class SalesTaxCreditScheduleTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final AccountId CASH = AccountId.of("cash");

    @Test
    void postDeathMonthsDoNotRedirectToDeceasedSpouseWhenBothDieInSameYear() {
        Year year = Year.of(2026);
        var alex = taxpayer(ALEX, LocalDate.parse("1960-01-01"));
        var sam = taxpayer(SAM, LocalDate.parse("1962-01-01"));
        // Alex dies March 15, 2026; Sam dies May 15, 2026 (both in 2026).
        var events = LifeEvents.of(List.of(
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("1990-01-01"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-03-15"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2026-05-15"))
                        .build()));

        // Stand-in calculator emitting $50 provincial benefit in Mar, Apr, May, Jun for Alex (not Sam).
        SalesTaxCreditCalculator calculator = new SalesTaxCreditCalculator() {
            @Override
            public SalesTaxCreditsResponse calculate(SalesTaxCreditsRequest request) {
                var months = new ArrayList<CreditMonth>();
                boolean forAlex = request.getIndividual().getBirthDate().equals(alex.getBirthDate());
                if (forAlex && request.getBenefitYear().startYear().equals(Year.of(2025))) {
                    for (int m : List.of(3, 4, 5, 6)) {
                        YearMonth ym = YearMonth.of(2026, m);
                        LocalDate payDay = ym.atDay(10);
                        months.add(CreditMonth.builder()
                                .month(ym)
                                .spouse(true)
                                .children(0)
                                .groceriesAndEssentials(GroceriesPayment.builder()
                                        .annual(Money.ZERO)
                                        .paid(Money.ZERO)
                                        .tables(TablesUsed.NONE)
                                        .build())
                                .provincialSalesTaxCredit(ProvincialCredit.builder()
                                        .paidTo(PaidTo.INDIVIDUAL)
                                        .annual(Money.of(600))
                                        .build())
                                .provincialBenefit(new FixedProvincialBenefit(Money.of(50), payDay))
                                .build());
                    }
                }
                return SalesTaxCreditsResponse.builder()
                        .engine(Engine.of("test", TablesUsed.NONE))
                        .province(Province.ON)
                        .benefitYear(request.getBenefitYear())
                        .months(months)
                        .paid(SalesTaxCredits.builder()
                                .provincialBenefit(forAlex ? Money.of(200) : Money.ZERO)
                                .build())
                        .overpaid(
                                request.findRefunded().isPresent() && forAlex
                                        ? Overpaid.builder()
                                                .groceriesAndEssentials(Money.ZERO)
                                                .provincialBenefit(Money.of(20))
                                                .build()
                                        : null)
                        .build();
            }

            @Override
            public TablesUsed tablesUsed(Year y) {
                return TablesUsed.NONE;
            }
        };

        var schedule = new SalesTaxCreditSchedule(
                calculator,
                ByProvince.of(List.of(new OntarioResidenceMapping()), ProvincialResidenceMapping::province),
                PaymentDatesTestUtils.DATES);
        var inputs = inputs(year, List.of(alex, sam), events);

        var payments = schedule.payments(inputs);
        // March 1: Alex alive -> Alex.
        // April 1: Alex dead, Sam alive -> Sam (surviving spouse).
        // May 1: Alex dead, Sam alive (dies May 15) -> Sam.
        // June 1: Alex dead, Sam dead -> Alex (never redirected to dead Sam).
        assertThat(payments)
                .map(flow -> (HouseholdFlow.Benefit) flow)
                .extracting(HouseholdFlow.Benefit::date, HouseholdFlow.Benefit::personId)
                .containsExactly(
                        tuple(LocalDate.parse("2026-03-10"), ALEX),
                        tuple(LocalDate.parse("2026-04-10"), SAM),
                        tuple(LocalDate.parse("2026-05-10"), SAM),
                        tuple(LocalDate.parse("2026-06-10"), ALEX));

        // Overpaid evaluated at December 1 (both spouses dead) -> attributed to Alex, never dead Sam.
        var overpaid = schedule.overpaid(inputs, inputs);
        assertThat(overpaid.keySet()).containsExactly(ALEX);
    }

    @Test
    void salesTaxCreditRequestsFiltersMismatchedProvincialHomeBeforeMappingLookup() {
        var events = LifeEvents.of(List.of(LifeEvent.Death.builder()
                .personId(ALEX)
                .date(LocalDate.parse("2060-12-31"))
                .build()));
        var mappingCalled = new AtomicBoolean(false);
        ProvincialResidenceMapping trackingMapping = new ProvincialResidenceMapping() {
            @Override
            public Province province() {
                return Province.ON;
            }

            @Override
            public SalesTaxCreditsRequest.ProvincialResidence residence(ProvincialHome home) {
                mappingCalled.set(true);
                return OntarioResidence.builder().northern(true).build();
            }
        };
        var mappings = ByProvince.of(List.of(trackingMapping), ProvincialResidenceMapping::province);
        var benefit = BenefitYear.starting(Year.of(2026));

        // Mismatched ProvincialHome (returns null != Province.ON): skipped before calling mappings.get(...).
        ProvincialHome mismatched = () -> null;
        var mismatchedPerson = taxpayer(ALEX, LocalDate.parse("1970-01-01")).withProvincialHome(mismatched);
        var mismatchedReq = SalesTaxCreditRequests.of(
                mismatchedPerson, List.of(mismatchedPerson), List.of(), events, benefit, mappings);
        assertThat(mismatchedReq.getIndividual().findResidence()).isEmpty();
        assertThat(mappingCalled).isFalse();

        // Matching ProvincialHome (Province.ON): mapped and attached.
        var matchingPerson = taxpayer(ALEX, LocalDate.parse("1970-01-01"))
                .withProvincialHome(OntarioHome.builder().northern(true).build());
        var matchingReq = SalesTaxCreditRequests.of(
                matchingPerson, List.of(matchingPerson), List.of(), events, benefit, mappings);
        assertThat(matchingReq.getIndividual().findResidence()).isPresent();
        assertThat(mappingCalled).isTrue();
    }

    private static Taxpayer taxpayer(PersonId id, LocalDate birthDate) {
        return Taxpayer.builder()
                .id(id)
                .name(id.value())
                .birthDate(birthDate)
                .retirementDate(birthDate.plusYears(65))
                .lifeExpectancy(85)
                .residences(List.of(Residence.builder()
                        .from(birthDate)
                        .province(Province.ON)
                        .build()))
                .build();
    }

    private static BenefitSchedule.Inputs inputs(Year year, List<Taxpayer> people, LifeEvents events) {
        BaseYearIncomes.AsKnown incomes = new BaseYearIncomes.AsKnown() {
            @Override
            public Optional<AssessedIncome> calendarYear(PersonId id, Year y) {
                return Optional.of(AssessedIncome.builder()
                        .netIncome(Money.of(10_000))
                        .adjustedIncome(Money.of(10_000))
                        .workersBenefit(Money.ZERO)
                        .workersBenefitDisabilitySupplement(Money.ZERO)
                        .build());
            }

            @Override
            public Optional<GisRequest.BaseYearReturn> gisCalendarYear(PersonId id, Year y) {
                return Optional.empty();
            }
        };
        var trades = new TradeRecord(
                (party, _) -> Set.of(party),
                Map.of(),
                new RequestCache<>(
                        _ -> {
                            throw new UnsupportedOperationException();
                        },
                        1),
                30);
        return BenefitSchedule.Inputs.builder()
                .year(year)
                .from(year.atDay(1))
                .people(people)
                .dependants(List.of())
                .events(events)
                .plannedIncome(YearIncome.of(List.of()))
                .baseYearIncomes(incomes)
                .estimatedIncomes(new EstimatedIncomes(
                        List.of(),
                        List.of(),
                        Map.of(),
                        (_, _) -> Money.ZERO,
                        (_, _) -> Optional.empty(),
                        (_, _) -> Optional.empty(),
                        (_, _) -> Optional.empty(),
                        (_, _, _) -> Optional.empty()))
                .gisAdjustments(new GisAdjustments())
                .statementsFiled(new StatementsFiled())
                .residenceCosts(_ -> Optional.empty())
                .inflation(InflationIndex.of(year, Rate.ZERO))
                .booked(new BookedFlows(List.of(), trades, year))
                .cashFlowAccountId(CASH)
                .oasPensions(Map.of())
                .build();
    }

    @RequiredArgsConstructor
    private static final class FixedProvincialBenefit implements ProvincialBenefit {
        private final Money paid;
        private final LocalDate date;

        @Override
        public Money paid() {
            return paid;
        }

        @Override
        public Money paidToSpouse() {
            return Money.ZERO;
        }

        @Override
        public Optional<LocalDate> findPaymentDate() {
            return Optional.of(date);
        }

        @Override
        public TablesUsed tables() {
            return TablesUsed.NONE;
        }
    }
}
