package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.personal.attribution.CorporateAttributionBeanConfig;
import com.jagsits.financial.personal.attribution.CorporateAttributionRequest;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.income.DividendIncome;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomePayment;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.trust.Rollout;
import com.jagsits.financial.planning.trust.Trust;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * {@link CorporateAttributions}'s s. 74.4(4)(a) trust exception ("the only interest that the designated person has in
 * the corporation is a beneficial interest in shares ... held by a trust") resolved on each day's shareholders.
 */
class CorporateAttributionsTest implements WithAssertions {

    private static final AssociationCalculator ASSOCIATIONS = PlanningTestUtils.associationCalculator();
    private static final int DESIGNATED_PERSON_UNDER_AGE = CorporateAttributionBeanConfig.corporateAttributionRules(
                    ReferenceDataTestUtils.of())
            .file()
            .getDesignatedPersonUnderAge();
    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final CorporationId CORP = CorporationId.of("corp");
    private static final TrustId FAMILY_TRUST = TrustId.of("family-trust");
    private static final ShareClassId COMMON = ShareClassId.of("common");
    private static final ShareClassId PREFERRED = ShareClassId.of("preferred");
    private static final Year Y2026 = Year.of(2026);
    private static final Year Y2027 = Year.of(2027);

    private static final WindUpLosses NO_WIND_UP_LOSSES = new WindUpLosses() {
        @Override
        public List<CorporateTaxRequest> precedingYears(Year windUpYear) {
            return List.of();
        }

        @Override
        public List<CorporationsYear> runTo(LocalDate windUpDay, List<CorporateFlow.Scheduled> flows) {
            return List.of();
        }
    };

    /**
     * Alex transfers $100,000 to Corp (not an SBC) in 2026; FamilyTrust (barring designated persons, s. 74.4(4)) holds
     * all 100 common shares with Sam (Alex's spouse) as beneficiary. On July 1, 2027, FamilyTrust rolls out 5% of its
     * shares to Sam (keeping 95%).
     *
     * <p>In 2026, Sam's only interest is through FamilyTrust, so s. 74.4(4) excludes her and no attribution applies. On
     * July 1, 2027, Sam holds 5% directly (< 10% alone), breaking s. 74.4(4)(a); she is then deemed to own FamilyTrust's
     * remaining 95% plus her own 5% (100 of 100 shares, a specified shareholder), so attribution applies in 2027.
     */
    @Test
    void midPlanRolloutBreaksTrustExceptionInThatYear() {
        var trust = Trust.builder()
                .id(FAMILY_TRUST)
                .created(LocalDate.parse("2020-01-01"))
                .designatedPersonsExcluded(true)
                .beneficiaries(List.of(Trust.Beneficiary.builder()
                        .beneficiaryId(SAM)
                        .income(true)
                        .capital(true)
                        .build()))
                .rollout(Rollout.builder()
                        .date(LocalDate.parse("2027-07-01"))
                        .distributions(List.of(Rollout.Distribution.builder()
                                .personId(SAM)
                                .share(Rate.of("0.05"))
                                .build()))
                        .build())
                .build();
        var corp = corpWithTransfer(List.of(holder(ALEX, PREFERRED, 100), holder(FAMILY_TRUST, COMMON, 100)));
        var events = marriedEvents(List.of());
        var attributions = attributions(corp, trust, events, List.of(Y2026, Y2027));

        assertThat(attributions.in(Y2026, CorporateAttributionsTest::emptySoFar))
                .isEmpty();

        var terms2027 = attributions.in(Y2027, CorporateAttributionsTest::emptySoFar);
        assertThat(terms2027).singleElement().satisfies(term -> {
            assertThat(term.designatedPersons()).containsKey(SAM);
            assertThat(term.designatedPersons().get(SAM).getSharesOwned()).anySatisfy(owned -> {
                assertThat(owned.getIssued()).isEqualByComparingTo("100");
                assertThat(owned.getOwned()).isEqualByComparingTo("100");
            });
        });
    }

    /**
     * Alex holds 5 common shares and FamilyTrust (barring designated persons, s. 74.4(4)) holds 95 common shares with
     * Sam (Alex's spouse) as beneficiary. Alex dies on June 30, 2027, passing his 5 shares to Sam at the end of that
     * day ({@link Associations#holderAtEndOf}).
     *
     * <p>In 2026, Sam holds nothing directly and s. 74.4(4) excludes her. On June 30, 2027, Sam holds Alex's 5 shares
     * directly, breaking s. 74.4(4)(a) so she is deemed to own all 100 common shares in 2027.
     */
    @Test
    void inheritingSharesAtDeathBreaksTrustExceptionOnDeathDay() {
        var trust = Trust.builder()
                .id(FAMILY_TRUST)
                .created(LocalDate.parse("2020-01-01"))
                .designatedPersonsExcluded(true)
                .beneficiaries(List.of(Trust.Beneficiary.builder()
                        .beneficiaryId(SAM)
                        .income(true)
                        .capital(true)
                        .build()))
                .build();
        var corp = corpWithTransfer(List.of(
                Corporation.Shareholder.builder()
                        .holderId(ALEX)
                        .holdings(List.of(
                                Corporation.Holding.builder()
                                        .shareClassId(PREFERRED)
                                        .shares(BigDecimal.valueOf(100))
                                        .build(),
                                Corporation.Holding.builder()
                                        .shareClassId(COMMON)
                                        .shares(BigDecimal.valueOf(5))
                                        .build()))
                        .build(),
                holder(FAMILY_TRUST, COMMON, 95)));
        var events = marriedEvents(List.of(LifeEvent.Death.builder()
                .personId(ALEX)
                .date(LocalDate.parse("2027-06-30"))
                .build()));
        var attributions = attributions(corp, trust, events, List.of(Y2026, Y2027));

        assertThat(attributions.in(Y2026, CorporateAttributionsTest::emptySoFar))
                .isEmpty();

        var terms2027 = attributions.in(Y2027, CorporateAttributionsTest::emptySoFar);
        assertThat(terms2027).singleElement().satisfies(term -> {
            assertThat(term.designatedPersons()).containsKey(SAM);
            assertThat(term.designatedPersons().get(SAM).getSharesOwned()).anySatisfy(owned -> {
                assertThat(owned.getIssued()).isEqualByComparingTo("100");
                assertThat(owned.getOwned()).isEqualByComparingTo("100");
            });
        });
    }

    /**
     * A freeze taking effect in 2028 where Sam subscribes for new shares does not give Sam a direct interest in 2026:
     * s. 74.4(4)(a) still excludes FamilyTrust's shares in 2026.
     */
    @Test
    void futureFreezeNewSharesDoNotBreakTrustExceptionBeforeFreezeYear() {
        var trust = Trust.builder()
                .id(FAMILY_TRUST)
                .created(LocalDate.parse("2020-01-01"))
                .designatedPersonsExcluded(true)
                .beneficiaries(List.of(Trust.Beneficiary.builder()
                        .beneficiaryId(SAM)
                        .income(true)
                        .capital(true)
                        .build()))
                .build();
        var corp =
                corpWithTransfer(List.of(holder(ALEX, PREFERRED, 100), holder(FAMILY_TRUST, COMMON, 100))).toBuilder()
                        .freeze(Corporation.Freeze.builder()
                                .freezes(PlanDate.of(LocalDate.parse("2028-01-01")))
                                .shareholders(List.of(Corporation.Freeze.NewShares.builder()
                                        .holderId(SAM)
                                        .shares(BigDecimal.valueOf(10))
                                        .build()))
                                .build())
                        .build();
        var events = marriedEvents(List.of());
        var attributions = attributions(corp, trust, events, List.of(Y2026));

        assertThat(attributions.in(Y2026, CorporateAttributionsTest::emptySoFar))
                .isEmpty();
    }

    /**
     * A designated person's fixed dividend income (s. 74.4(2)(g)) is tested against {@link TosiFree} on each
     * payment's receipt date, so mid-year status changes include only the payments subject to TOSI.
     */
    @Test
    void termEvaluatesDesignatedPersonSplitIncomePerPaymentDate() {
        var corp = corpWithTransfer(List.of(holder(ALEX, PREFERRED, 100), holder(SAM, COMMON, 100)));
        var events = marriedEvents(List.of());
        var incomeId = IncomeId.of("sam-div");
        Income income = DividendIncome.builder()
                .id(incomeId)
                .personId(SAM)
                .payerId(CORP)
                .dividendType(DividendType.NON_ELIGIBLE)
                .amount(PlanAmount.Fixed.builder().value(Money.of(1_000)).build())
                .starts(PlanDate.of(LocalDate.parse("2026-01-01")))
                .build();
        var incomeYear = IncomeYear.builder()
                .year(Y2026)
                .payments(List.of(
                        dividendPayment(incomeId, SAM, LocalDate.parse("2026-03-01"), Money.of(1_000)),
                        dividendPayment(incomeId, SAM, LocalDate.parse("2026-09-01"), Money.of(2_000))))
                .income(Map.of(incomeId, Money.of(3_000)))
                .totalIncome(Money.of(3_000))
                .byPerson(Map.of())
                .checked(TablesUsed.NONE)
                .payrolls(Map.of())
                .deathBenefits(Map.of())
                .cppRequests(Map.of())
                .t4s(List.of())
                .build();

        // Not free before June 30, free after: only March's $1,000 is split income reducing s. 74.4(2).
        var becomesFree = TosiFree.builder()
                .from(Map.of(SAM, Y2026))
                .parts(Map.of(LocalDate.parse("2026-06-30"), Set.of()))
                .build();
        var termsBefore = attributionsWithIncomes(corp, events, List.of(income), Map.of(Y2026, incomeYear), becomesFree)
                .in(Y2026, CorporateAttributionsTest::emptySoFar);
        assertThat(termsBefore)
                .singleElement()
                .satisfies(term -> assertThat(term.designatedPersons().get(SAM).getSplitIncomeDividends())
                        .containsExactly(CorporateAttributionRequest.Dividend.builder()
                                .amount(Money.of(1_000))
                                .type(DividendType.NON_ELIGIBLE)
                                .build()));

        // Free before June 30, not free after: only September's $2,000 is split income reducing s. 74.4(2).
        var losesFree = TosiFree.builder()
                .parts(Map.of(LocalDate.parse("2026-06-30"), Set.of(SAM)))
                .build();
        var termsAfter = attributionsWithIncomes(corp, events, List.of(income), Map.of(Y2026, incomeYear), losesFree)
                .in(Y2026, CorporateAttributionsTest::emptySoFar);
        assertThat(termsAfter)
                .singleElement()
                .satisfies(term -> assertThat(term.designatedPersons().get(SAM).getSplitIncomeDividends())
                        .containsExactly(CorporateAttributionRequest.Dividend.builder()
                                .amount(Money.of(2_000))
                                .type(DividendType.NON_ELIGIBLE)
                                .build()));
    }

    private static IncomePayment dividendPayment(IncomeId incomeId, PersonId person, LocalDate date, Money gross) {
        return new IncomePayment(
                date,
                incomeId,
                person,
                List.of(),
                null,
                IncomePayment.Type.NON_ELIGIBLE_DIVIDEND,
                gross,
                gross,
                Money.ZERO,
                TaxableAmounts.NONE,
                Money.ZERO,
                Money.ZERO,
                AccountId.of("cash"),
                TablesUsed.NONE,
                null,
                null);
    }

    private static CorporateAttributions attributionsWithIncomes(
            Corporation corp,
            LifeEvents events,
            List<Income> incomes,
            Map<Year, IncomeYear> incomeYears,
            TosiFree tosiFree) {
        var alex = taxpayer(ALEX);
        var sam = taxpayer(SAM);
        var taxpayers = List.of(alex, sam);
        var corporations = List.of(corp);
        var shareholders = Shareholders.of(List.of(), corporations, events, SharesAtDeaths.NONE);
        var associations = Associations.of(Associations.Inputs.builder()
                .calculator(ASSOCIATIONS)
                .corporations(corporations)
                .events(events)
                .individuals(List.of(ALEX, SAM))
                .shareholders(shareholders)
                .prescribedRateOn(_ -> Rate.of("0.04"))
                .opening(Y2026)
                .build());
        var market = Market.constant(
                Assumptions.builder()
                        .inflationRate(Rate.ZERO)
                        .wageGrowthRate(Rate.ZERO)
                        .shelterRate(Rate.ZERO)
                        .indexationRate(Rate.ZERO)
                        .build(),
                Y2026);
        var freezes = new FreezesInRun(
                PlanningTestUtils.corporateTaxCalculator(),
                corporations,
                Set.of(ALEX, SAM),
                events,
                market,
                LawChanges.NONE,
                shareholders);
        var rates = new Undated<>(
                PrescribedRates.builder()
                        .rates(List.of(PrescribedRates.DatedRate.builder()
                                .from(LocalDate.parse("2026-01-01"))
                                .rate(Rate.of("0.04"))
                                .build()))
                        .build(),
                TablesUsed.NONE);
        return new CorporateAttributions(
                corporations,
                incomes,
                Map.of(),
                Map.of(ALEX, alex.getBirthDate(), SAM, sam.getBirthDate()),
                taxpayers,
                events,
                rates,
                Map.of(CORP, tosiFree),
                incomeYears,
                market,
                freezes,
                List.of(),
                List.of(),
                shareholders,
                associations,
                _ -> (_, _) -> Associations.Worth.builder()
                        .paidOut(Map.of())
                        .frozen(Map.of())
                        .build(),
                Y2026,
                DESIGNATED_PERSON_UNDER_AGE);
    }

    private static CorporateAttributions attributions(
            Corporation corp, Trust trust, LifeEvents events, List<Year> years) {
        var alex = taxpayer(ALEX);
        var sam = taxpayer(SAM);
        var taxpayers = List.of(alex, sam);
        var corporations = List.of(corp);
        var trusts = List.of(trust);
        var shareholders = Shareholders.of(trusts, corporations, events, SharesAtDeaths.NONE);
        var associations = Associations.of(Associations.Inputs.builder()
                .calculator(ASSOCIATIONS)
                .corporations(corporations)
                .events(events)
                .individuals(List.of(ALEX, SAM))
                .shareholders(shareholders)
                .prescribedRateOn(_ -> Rate.of("0.04"))
                .opening(Y2026)
                .build());
        var market = Market.constant(
                Assumptions.builder()
                        .inflationRate(Rate.ZERO)
                        .wageGrowthRate(Rate.ZERO)
                        .shelterRate(Rate.ZERO)
                        .indexationRate(Rate.ZERO)
                        .build(),
                Y2026);
        var freezes = new FreezesInRun(
                PlanningTestUtils.corporateTaxCalculator(),
                corporations,
                Set.of(ALEX, SAM),
                events,
                market,
                LawChanges.NONE,
                shareholders);
        var incomeYears = years.stream()
                .collect(Collectors.toMap(
                        year -> year,
                        year -> IncomeYear.builder()
                                .year(year)
                                .payments(List.of())
                                .income(Map.of())
                                .totalIncome(Money.ZERO)
                                .byPerson(Map.of())
                                .checked(TablesUsed.NONE)
                                .payrolls(Map.of())
                                .deathBenefits(Map.of())
                                .cppRequests(Map.of())
                                .t4s(List.of())
                                .build()));
        var rates = new Undated<>(
                PrescribedRates.builder()
                        .rates(List.of(PrescribedRates.DatedRate.builder()
                                .from(LocalDate.parse("2026-01-01"))
                                .rate(Rate.of("0.04"))
                                .build()))
                        .build(),
                TablesUsed.NONE);
        return new CorporateAttributions(
                corporations,
                List.of(),
                Map.of(),
                Map.of(ALEX, alex.getBirthDate(), SAM, sam.getBirthDate()),
                taxpayers,
                events,
                rates,
                Map.of(CORP, TosiFree.builder().build()),
                incomeYears,
                market,
                freezes,
                trusts,
                List.of(),
                shareholders,
                associations,
                _ -> (_, _) -> Associations.Worth.builder()
                        .paidOut(Map.of())
                        .frozen(Map.of())
                        .build(),
                Y2026,
                DESIGNATED_PERSON_UNDER_AGE);
    }

    private static Corporation corpWithTransfer(List<Corporation.Shareholder> shareholders) {
        return Corporation.builder()
                .id(CORP)
                .name("Corp")
                .smallBusinessCorporation(false)
                .shareClasses(List.of(
                        Corporation.ShareClass.Common.builder().id(COMMON).build(),
                        Corporation.ShareClass.Preferred.builder()
                                .id(PREFERRED)
                                .nonVoting(true)
                                .redemptionValue(Money.of(100_000))
                                .build()))
                .shareholders(shareholders)
                .transfers(List.of(Corporation.Transfer.builder()
                        .transferorId(ALEX)
                        .date(LocalDate.parse("2026-01-01"))
                        .value(Money.of(100_000))
                        .shareClassId(PREFERRED)
                        .shares(BigDecimal.valueOf(100))
                        .build()))
                .build();
    }

    private static Corporation.Shareholder holder(PartyId holderId, ShareClassId shareClassId, int shares) {
        return Corporation.Shareholder.builder()
                .holderId(holderId)
                .holdings(List.of(Corporation.Holding.builder()
                        .shareClassId(shareClassId)
                        .shares(BigDecimal.valueOf(shares))
                        .build()))
                .build();
    }

    private static Taxpayer taxpayer(PersonId id) {
        return Taxpayer.builder()
                .id(id)
                .birthDate(LocalDate.parse("1980-01-01"))
                .retirementDate(LocalDate.parse("2045-01-01"))
                .lifeExpectancy(90)
                .build();
    }

    private static LifeEvents marriedEvents(List<LifeEvent> extra) {
        var events = new ArrayList<LifeEvent>();
        events.add(LifeEvent.Union.builder()
                .first(ALEX)
                .second(SAM)
                .date(LocalDate.parse("2020-01-01"))
                .cohabitedFrom(LocalDate.MIN)
                .build());
        events.addAll(extra);
        return LifeEvents.of(events);
    }

    private static CorporateAttributions.SoFar emptySoFar() {
        return CorporateAttributions.SoFar.builder()
                .corporations(List.of())
                .paidByCorporations(_ -> Map.of())
                .windUpLosses(NO_WIND_UP_LOSSES)
                .build();
    }
}
