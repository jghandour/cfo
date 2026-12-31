package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tosi.TosiCalculator;
import com.jagsits.financial.personal.tosi.TosiRequest;
import com.jagsits.financial.personal.tosi.TosiResponse;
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
import com.jagsits.financial.planning.person.Timeline;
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
import java.util.function.Function;
import java.util.stream.Collectors;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * {@link DefaultTosi}'s {@code ownBusinessIncome} for s. 120.4(1) "excluded shares" (c) ("derived, directly or
 * indirectly, from one or more related businesses").
 */
class DefaultTosiTest implements WithAssertions {

    private static final AssociationCalculator ASSOCIATIONS = PlanningTestUtils.associationCalculator();
    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final ShareClassId COMMON = ShareClassId.of("common");
    private static final ShareClassId PREFERRED = ShareClassId.of("preferred");
    private static final CorporationId TOP_HOLDCO = CorporationId.of("top-holdco");
    private static final CorporationId MID_HOLDCO = CorporationId.of("mid-holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final TrustId FAMILY_TRUST = TrustId.of("family-trust");
    private static final Year YEAR = Year.of(2026);
    private static final Year NEXT_YEAR = Year.of(2027);

    /**
     * In a 3-tier chain TopHoldCo -> MidHoldCo -> OpCo where only OpCo carries on a business, TopHoldCo's income is
     * indirectly derived from OpCo's business (s. 120.4(1) "excluded shares" (c)): both TopHoldCo and MidHoldCo have
     * {@code ownBusinessIncome = false}, while OpCo keeps {@code ownBusinessIncome = true}.
     */
    @Test
    void threeTierHoldingChainDeniesOwnBusinessIncomeAtTop() {
        var topHoldCo = corporation(TOP_HOLDCO, false, List.of(holder(ALEX)));
        var midHoldCo = corporation(MID_HOLDCO, false, List.of(holder(TOP_HOLDCO)));
        var opCo = corporation(OPCO, true, List.of(holder(MID_HOLDCO)));

        var ownBusiness = ownBusinessIncomeByCorp(List.of(topHoldCo, midHoldCo, opCo), List.of());

        assertThat(ownBusiness).containsEntry(TOP_HOLDCO, false);
        assertThat(ownBusiness).containsEntry(MID_HOLDCO, false);
        assertThat(ownBusiness).containsEntry(OPCO, true);
    }

    /**
     * TopHoldCo holds MidHoldCo, which is a corporate income beneficiary of a trust holding OpCo (carrying on a
     * business): OpCo's dividends reach TopHoldCo indirectly through the trust and MidHoldCo (s. 104(19)), so both
     * TopHoldCo and MidHoldCo have {@code ownBusinessIncome = false}.
     */
    @Test
    void holdingChainThroughTrustToSubsidiaryDeniesOwnBusinessIncome() {
        var topHoldCo = corporation(TOP_HOLDCO, false, List.of(holder(ALEX)));
        var midHoldCo = corporation(MID_HOLDCO, false, List.of(holder(TOP_HOLDCO)));
        var opCo = corporation(OPCO, true, List.of(holder(FAMILY_TRUST)));
        var trust = familyTrust(MID_HOLDCO);

        var ownBusiness = ownBusinessIncomeByCorp(List.of(topHoldCo, midHoldCo, opCo), List.of(trust));

        assertThat(ownBusiness).containsEntry(TOP_HOLDCO, false);
        assertThat(ownBusiness).containsEntry(MID_HOLDCO, false);
        assertThat(ownBusiness).containsEntry(OPCO, true);
    }

    /**
     * TopHoldCo is a corporate income beneficiary of a trust holding MidHoldCo, which holds OpCo (carrying on a
     * business): OpCo's dividends reach TopHoldCo indirectly through MidHoldCo and the trust, so TopHoldCo has
     * {@code ownBusinessIncome = false}.
     */
    @Test
    void trustOverHoldingCompanyChainDeniesOwnBusinessIncome() {
        var topHoldCo = corporation(TOP_HOLDCO, false, List.of(holder(ALEX)));
        var midHoldCo = corporation(MID_HOLDCO, false, List.of(holder(FAMILY_TRUST)));
        var opCo = corporation(OPCO, true, List.of(holder(MID_HOLDCO)));
        var trust = familyTrust(TOP_HOLDCO);

        var ownBusiness = ownBusinessIncomeByCorp(List.of(topHoldCo, midHoldCo, opCo), List.of(trust));

        assertThat(ownBusiness).containsEntry(TOP_HOLDCO, false);
        assertThat(ownBusiness).containsEntry(MID_HOLDCO, false);
        assertThat(ownBusiness).containsEntry(OPCO, true);
    }

    /**
     * A shareholding cycle (OpCo -> MidHoldCo -> OpCo) terminates without looping; OpCo's own business does not deny
     * OpCo {@code ownBusinessIncome}, while MidHoldCo holds OpCo so {@code holdsABusiness} is true for MidHoldCo.
     */
    @Test
    void shareholdingCycleTerminatesAndDoesNotTreatOwnBusinessAsAnother() {
        var opCo = corporation(OPCO, true, List.of(holder(ALEX), holder(MID_HOLDCO)));
        var midHoldCo = corporation(MID_HOLDCO, false, List.of(holder(OPCO)));
        var events = LifeEvents.of(List.of());
        var facts = new DefaultTosi.Facts(
                List.of(opCo, midHoldCo),
                List.of(),
                List.of(),
                List.of(),
                events,
                Associations.of(ASSOCIATIONS, List.of(), events, List.of()),
                Map.of(),
                false,
                Shareholders.AS_ENTERED,
                null,
                YEAR,
                null);

        assertThat(facts.holdsABusiness(opCo, YEAR)).isFalse();
        assertThat(facts.holdsABusiness(midHoldCo, YEAR)).isTrue();
    }

    /**
     * Mid-year spouse or shareholder status changes classify each {@link IncomePayment} on its own receipt date
     * (ITA s. 120.4(1), (1.1)(c)(i)), in both {@link DefaultTosi#splitDividends} and {@link DefaultTosi#warnings}.
     */
    @Test
    void splitDividendsAndWarningsEvaluateTosiPerPaymentDate() {
        var incomeId = IncomeId.of("sam-div");
        Income income = DividendIncome.builder()
                .id(incomeId)
                .personId(SAM)
                .payerId(OPCO)
                .dividendType(DividendType.NON_ELIGIBLE)
                .amount(PlanAmount.Fixed.builder().value(Money.of(1_000)).build())
                .starts(PlanDate.of(LocalDate.parse("2026-01-01")))
                .build();
        var incomeYear = IncomeYear.builder()
                .year(YEAR)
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
        var tosi = new DefaultTosi(recordingCalculator(new ArrayList<>()));

        // Not free before June 30, free from July 1 onward (e.g. mid-year marriage or share acquisition):
        // only March's $1,000 is split income.
        var becomesFree = Map.of(
                OPCO,
                TosiFree.builder()
                        .from(Map.of(SAM, YEAR))
                        .parts(Map.of(LocalDate.parse("2026-06-30"), Set.of()))
                        .build());
        assertThat(tosi.splitDividends(List.of(income), becomesFree, List.of(incomeYear)))
                .containsEntry(YEAR, Map.of(SAM, SplitDividends.of(Money.ZERO, Money.of(1_000))));
        assertThat(tosi.warnings(
                        List.of(income), becomesFree, List.of(incomeYear), PersonId::value, CorporationId::value))
                .singleElement()
                .satisfies(w -> {
                    assertThat(w.year()).isEqualTo(YEAR);
                    assertThat(w.amount()).isEqualTo(Money.of(1_000));
                });

        // Free before June 30, not free from July 1 onward (e.g. mid-year divorce or share disposal):
        // only September's $2,000 is split income and triggers a warning.
        var losesFree = Map.of(
                OPCO,
                TosiFree.builder()
                        .parts(Map.of(LocalDate.parse("2026-06-30"), Set.of(SAM)))
                        .build());
        assertThat(tosi.splitDividends(List.of(income), losesFree, List.of(incomeYear)))
                .containsEntry(YEAR, Map.of(SAM, SplitDividends.of(Money.ZERO, Money.of(2_000))));
        assertThat(tosi.warnings(
                        List.of(income), losesFree, List.of(incomeYear), PersonId::value, CorporationId::value))
                .singleElement()
                .satisfies(w -> {
                    assertThat(w.year()).isEqualTo(YEAR);
                    assertThat(w.amount()).isEqualTo(Money.of(2_000));
                });
    }

    /**
     * {@link DefaultTosi#freeIn} uses {@code trusts} for s. 120.4(1) "excluded shares" (c) (business held through a
     * trust) and "related business" (c) on other corporations, and resolves {@code shareholders.on(payer, MAX)} so
     * shares rolled out from a trust before death count for s. 120.4(1.1)(b) inheritance.
     */
    @Test
    void freeInUsesTrustsAndResolvesTrustRolloutInheritedShares() {
        var alex = Taxpayer.builder()
                .id(ALEX)
                .birthDate(LocalDate.parse("1960-01-01"))
                .retirementDate(LocalDate.parse("2026-01-01"))
                .lifeExpectancy(66)
                .build();
        var sam = Taxpayer.builder()
                .id(SAM)
                .birthDate(LocalDate.parse("1965-01-01"))
                .retirementDate(LocalDate.parse("2030-01-01"))
                .lifeExpectancy(85)
                .build();
        // Trust holds OpCo (beneficiary HoldCo -> HoldCo derives income from OpCo's business) and also holds HoldCo
        // shares that roll out to Alex on 2026-06-01 before Alex dies on 2026-12-31 (Sam is Alex's spouse/heir).
        var opTrust = Trust.builder()
                .id(TrustId.of("op-trust"))
                .created(LocalDate.parse("2020-01-01"))
                .beneficiaries(List.of(
                        Trust.Beneficiary.builder()
                                .beneficiaryId(TOP_HOLDCO)
                                .income(true)
                                .capital(false)
                                .build(),
                        Trust.Beneficiary.builder()
                                .beneficiaryId(SAM)
                                .income(true)
                                .capital(true)
                                .build()))
                .build();
        var holdTrust = Trust.builder()
                .id(FAMILY_TRUST)
                .created(LocalDate.parse("2020-01-01"))
                .beneficiaries(List.of(Trust.Beneficiary.builder()
                        .beneficiaryId(ALEX)
                        .income(true)
                        .capital(true)
                        .build()))
                .rollout(Rollout.builder()
                        .date(LocalDate.parse("2026-06-01"))
                        .distributions(List.of(Rollout.Distribution.builder()
                                .personId(ALEX)
                                .share(Rate.ONE)
                                .build()))
                        .build())
                .build();
        var topHoldCo = corporation(TOP_HOLDCO, false, List.of(holder(FAMILY_TRUST), holder(SAM)));
        var opCo = corporation(OPCO, true, List.of(holder(opTrust.getId())));
        var corporations = List.of(topHoldCo, opCo);
        var trusts = List.of(opTrust, holdTrust);
        var events = LifeEvents.of(List.of(
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2000-01-01"))
                        .cohabitedFrom(LocalDate.MIN)
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2050-12-31"))
                        .build()));
        var shareholders = Shareholders.of(trusts, corporations, events, SharesAtDeaths.NONE);
        var associations = Associations.of(ASSOCIATIONS, corporations, events, List.of(ALEX, SAM));
        var recorded = new ArrayList<TosiRequest>();
        var tosi = new DefaultTosi(recordingCalculator(recorded));

        tosi.freeIn(Tosi.FreeInInputs.builder()
                .year(NEXT_YEAR)
                .firstYear(YEAR)
                .asOf(LocalDate.parse("2027-12-31"))
                .shareholders(shareholders)
                .payer(topHoldCo)
                .holdings(Map.of(LocalDate.parse("2027-01-01"), Map.of(SAM, Rate.ONE)))
                .corporations(corporations)
                .taxpayers(List.of(alex, sam))
                .dependants(List.of())
                .trusts(trusts)
                .events(events)
                .associations(associations)
                .build());

        var samRequest = recorded.stream()
                .filter(r -> r.getIndividual().getId().equals(SAM))
                .findFirst()
                .orElseThrow();
        var reqHoldCo = samRequest.getCorporations().stream()
                .filter(c -> c.getId().equals(TOP_HOLDCO))
                .findFirst()
                .orElseThrow();
        var reqOpCo = samRequest.getCorporations().stream()
                .filter(c -> c.getId().equals(OPCO))
                .findFirst()
                .orElseThrow();

        // Trusts reached Facts.holdsABusiness (excluded shares (c)) and Facts.trustInterests (related business (c)).
        assertThat(reqHoldCo.isOwnBusinessIncome()).isFalse();
        assertThat(reqOpCo.getShareholders())
                .anySatisfy(s -> assertThat(s.findPersonId()).contains(SAM));
        // Rollout shares received by Alex before death are inherited by Sam (s. 120.4(1.1)(b)).
        assertThat(samRequest.getDividends())
                .anySatisfy(d -> assertThat(d.findInheritedFrom().map(TosiRequest.Individual::getId))
                        .contains(ALEX));
    }

    /** {@link FrozenTosi#decide} forwards {@code trusts} into {@link Tosi#freeIn}. */
    @Test
    void frozenTosiDecidePassesTrustsToTosiFreeIn() {
        var alex = Taxpayer.builder()
                .id(ALEX)
                .birthDate(LocalDate.parse("1970-01-01"))
                .retirementDate(LocalDate.parse("2045-01-01"))
                .lifeExpectancy(80)
                .build();
        var trust = familyTrust(TOP_HOLDCO);
        var fixedCorp = Corporation.builder()
                .id(TOP_HOLDCO)
                .name("FixedCo")
                .shareClasses(List.of(
                        Corporation.ShareClass.Common.builder().id(COMMON).build(),
                        Corporation.ShareClass.Preferred.builder()
                                .id(PREFERRED)
                                .redemptionValue(Money.of(100_000))
                                .build()))
                .shareholders(List.of(holder(ALEX)))
                .specifiedInvestmentBusiness(true)
                .build();
        var corporations = List.of(fixedCorp);
        var trusts = List.of(trust);
        var timeline = Timeline.of(YEAR.atDay(1), List.of(alex));
        var events = timeline.calendar();
        var shareholders = Shareholders.of(trusts, corporations, events, SharesAtDeaths.NONE);
        var associations = Associations.of(ASSOCIATIONS, corporations, events, List.of(ALEX));
        var market = Market.constant(
                Assumptions.builder()
                        .inflationRate(Rate.ZERO)
                        .wageGrowthRate(Rate.ZERO)
                        .shelterRate(Rate.ZERO)
                        .indexationRate(Rate.ZERO)
                        .build(),
                YEAR);
        var freezes = new FreezesInRun(
                PlanningTestUtils.corporateTaxCalculator(),
                corporations,
                Set.of(ALEX),
                events,
                market,
                LawChanges.NONE,
                shareholders);
        var seenTrusts = new ArrayList<List<Trust>>();
        Tosi recordingTosi = new Tosi() {
            @Override
            public Map<CorporationId, TosiFree> free(FreeInputs inputs) {
                return Map.of();
            }

            @Override
            public Map<CorporationId, TosiFree> freeThroughTrusts(FreeInputs inputs) {
                return Map.of();
            }

            @Override
            public Set<PersonId> freeIn(Tosi.FreeInInputs request) {
                seenTrusts.add(request.trusts());
                return Set.of();
            }

            @Override
            public Map<Year, Map<PersonId, SplitDividends>> splitDividends(
                    List<Income> incomes, Map<CorporationId, TosiFree> free, List<IncomeYear> incomeYears) {
                return Map.of();
            }

            @Override
            public List<Warning> warnings(
                    List<Income> incomes,
                    Map<CorporationId, TosiFree> free,
                    List<IncomeYear> incomeYears,
                    Function<PersonId, String> personName,
                    Function<CorporationId, String> corporationName) {
                return List.of();
            }
        };
        var frozenTosi = new FrozenTosi(
                recordingTosi,
                PlanningTestUtils.corporateTaxCalculator(),
                freezes,
                corporations,
                List.of(alex),
                List.of(),
                trusts,
                events,
                associations,
                LawChanges.NONE,
                YEAR);
        var lastYear = CorporationsYear.builder()
                .year(YEAR)
                .corporations(Map.of())
                .booked(Map.of())
                .warnings(List.of())
                .netTaxAsFiled(Money.ZERO)
                .capitalDividendsPastCda(Map.of())
                .notAtArmsLength(Map.of())
                .nextYearNotAtArmsLength(Map.of())
                .dividendsOnShares(Map.of())
                .beforeClosing(Map.of())
                .taxPayments(Map.of())
                .retyped(Map.of())
                .build();
        var soFar = CorporateAttributions.SoFar.builder()
                .corporations(List.of(lastYear))
                .paidByCorporations(_ -> Map.of())
                .windUpLosses(new WindUpLosses() {
                    @Override
                    public List<CorporateTaxRequest> precedingYears(Year windUpYear) {
                        return List.of();
                    }

                    @Override
                    public List<CorporationsYear> runTo(LocalDate windUpDay, List<CorporateFlow.Scheduled> flows) {
                        return List.of();
                    }
                })
                .build();
        var free = TosiFree.forProjection(Map.of(TOP_HOLDCO, TosiFree.builder().build()));

        frozenTosi.decide(NEXT_YEAR, () -> soFar, free);

        assertThat(seenTrusts)
                .isNotEmpty()
                .allSatisfy(passed -> assertThat(passed).containsExactly(trust));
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

    private static TosiCalculator recordingCalculator(List<TosiRequest> recorded) {
        return new TosiCalculator() {
            @Override
            public TosiResponse calculate(TosiRequest request) {
                recorded.add(request);
                return TosiResponse.builder()
                        .engine(Engine.builder()
                                .version("test")
                                .tablesUsed(TablesUsed.NONE)
                                .build())
                        .year(request.getYear())
                        .specifiedIndividual(true)
                        .dividends(request.getDividends().stream()
                                .map(d -> TosiResponse.Dividend.builder()
                                        .corporationId(d.getCorporationId())
                                        .taxableAmount(d.getTaxableAmount())
                                        .excluded(false)
                                        .excludedAmount(Money.ZERO)
                                        .build())
                                .toList())
                        .splitIncome(Money.ZERO)
                        .build();
            }

            @Override
            public TablesUsed tablesUsed(Year year) {
                return TablesUsed.NONE;
            }
        };
    }

    private Map<CorporationId, Boolean> ownBusinessIncomeByCorp(List<Corporation> corporations, List<Trust> trusts) {
        var alex = Taxpayer.builder()
                .id(ALEX)
                .birthDate(LocalDate.parse("1980-01-01"))
                .retirementDate(LocalDate.parse("2045-01-01"))
                .lifeExpectancy(46)
                .build();
        var timeline = Timeline.of(YEAR.atDay(1), List.of(alex));
        var events = timeline.calendar();
        var associations = Associations.of(ASSOCIATIONS, corporations, events, List.of(ALEX));
        var recorded = new ArrayList<TosiRequest>();
        TosiCalculator recording = new TosiCalculator() {
            @Override
            public TosiResponse calculate(TosiRequest request) {
                recorded.add(request);
                return TosiResponse.builder()
                        .engine(Engine.builder()
                                .version("test")
                                .tablesUsed(TablesUsed.NONE)
                                .build())
                        .year(request.getYear())
                        .specifiedIndividual(true)
                        .dividends(request.getDividends().stream()
                                .map(d -> TosiResponse.Dividend.builder()
                                        .corporationId(d.getCorporationId())
                                        .taxableAmount(d.getTaxableAmount())
                                        .excluded(false)
                                        .excludedAmount(Money.ZERO)
                                        .build())
                                .toList())
                        .splitIncome(Money.ZERO)
                        .build();
            }

            @Override
            public TablesUsed tablesUsed(Year year) {
                return TablesUsed.NONE;
            }
        };

        new DefaultTosi(recording)
                .free(Tosi.FreeInputs.builder()
                        .corporations(corporations)
                        .taxpayers(List.of(alex))
                        .dependants(List.of())
                        .trusts(trusts)
                        .events(events)
                        .timeline(timeline)
                        .associations(associations)
                        .build());

        assertThat(recorded).isNotEmpty();
        return recorded.getFirst().getCorporations().stream()
                .collect(
                        Collectors.toMap(TosiRequest.Corporation::getId, TosiRequest.Corporation::isOwnBusinessIncome));
    }

    private static Corporation corporation(
            CorporationId id, boolean carriesOnBusiness, List<Corporation.Shareholder> shareholders) {
        return Corporation.builder()
                .id(id)
                .name(id.value())
                .shareClasses(List.of(
                        Corporation.ShareClass.Common.builder().id(COMMON).build()))
                .shareholders(shareholders)
                .specifiedInvestmentBusiness(carriesOnBusiness)
                .excludedSharesFacts(Corporation.ExcludedSharesFacts.builder().build())
                .build();
    }

    private static Corporation.Shareholder holder(PartyId holderId) {
        return Corporation.Shareholder.builder()
                .holderId(holderId)
                .holdings(List.of(Corporation.Holding.builder()
                        .shareClassId(COMMON)
                        .shares(BigDecimal.valueOf(100))
                        .build()))
                .build();
    }

    private static Trust familyTrust(CorporationId beneficiaryId) {
        return Trust.builder()
                .id(FAMILY_TRUST)
                .created(LocalDate.parse("2020-01-01"))
                .beneficiaries(List.of(Trust.Beneficiary.builder()
                        .beneficiaryId(beneficiaryId)
                        .income(true)
                        .capital(false)
                        .build()))
                .build();
    }
}
