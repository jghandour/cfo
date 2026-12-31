package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.capital.CapitalPropertyRules;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.association.AssociationRequest;
import com.jagsits.financial.estate.ProbateCalculator;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.estate.ProvincialTrustees;
import com.jagsits.financial.personal.attribution.CorporateAttributionRules;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.EstateWills;
import com.jagsits.financial.planning.corporation.model.IssuedShares;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.corporation.projector.CorporateCaches;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporatePlan;
import com.jagsits.financial.planning.corporation.projector.CorporatePolicies;
import com.jagsits.financial.planning.corporation.projector.CorporateProjector;
import com.jagsits.financial.planning.corporation.projector.CorporateRound;
import com.jagsits.financial.planning.corporation.projector.CorporateWindUps;
import com.jagsits.financial.planning.corporation.projector.LastRunPools;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.debt.RevolvingFacility;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.drawdown.DrawdownPlanner;
import com.jagsits.financial.planning.household.drawdown.FundingEntry;
import com.jagsits.financial.planning.household.funding.CorporateSource;
import com.jagsits.financial.planning.household.funding.ShareholderLoan;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.funding.TrustPaying;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.projector.AccountPlan;
import com.jagsits.financial.planning.household.projector.AccountProjector;
import com.jagsits.financial.planning.household.projector.AccountSimulation;
import com.jagsits.financial.planning.household.projector.EmploymentEnd;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.trust.ContributedProperty;
import com.jagsits.financial.planning.projection.trust.RoundTrustPaying;
import com.jagsits.financial.planning.projection.trust.TrustAffiliations;
import com.jagsits.financial.planning.projection.trust.TrustDividendsPaid;
import com.jagsits.financial.planning.projection.trust.TrustInvestments;
import com.jagsits.financial.planning.projection.trust.TrustLoans;
import com.jagsits.financial.planning.projection.trust.TrustPayouts;
import com.jagsits.financial.planning.projection.trust.TrustProjector;
import com.jagsits.financial.planning.shareholder.Affiliations;
import com.jagsits.financial.planning.shareholder.FreezeRedemptionTracker;
import com.jagsits.financial.planning.shareholder.InheritedShares;
import com.jagsits.financial.planning.trust.Trust;
import com.jagsits.financial.planning.trust.TrustPayout;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Runs a round in three steps: its opening (the funding's sources, the trades with each closing's wind-up, the pools),
 * the corporations' run (apart from the household's or in step with it, a {@link CorporateRun}) and the household's,
 * year by year, the run so far ({@link RunningPlan}) what reads it as each year starts or ends.
 */
@RequiredArgsConstructor
final class DefaultYearRunner implements YearRunner {

    private static final int MAX_IN_YEAR_RETRIES = 6;

    private final AccountProjector accountProjector;
    private final CorporateProjector corporateProjector;
    private final DrawdownPlanner drawdownPlanner;
    private final ProbateCalculator probate;
    private final PropertyAtDeathCalculator propertyAtDeath;
    private final AssociationCalculator associationCalculator;
    private final CapitalPropertyCalculator capitalProperty;
    private final CapitalPropertyRules capitalPropertyRules;
    private final CorporateAttributionRules corporateAttributionRules;
    private final TrustProjector trustProjector;
    /** A specified class's cap on its dividend, the rate when its shares were issued (s. 256(1.1)(d)). */
    private final Undated<PrescribedRates> prescribedRates;
    /** Who acts for a trust whose trustees have all died (a will's estate trustees, s. 104(1)). */
    private final ByProvince<ProvincialTrustees> trusteeLaw;

    @Override
    public Associations associations(DatedPlan plan) {
        return Associations.of(Associations.Inputs.builder()
                .calculator(associationCalculator)
                .corporations(plan.request().getCorporations())
                .events(plan.events())
                .individuals(plan.request().getTaxpayers().stream()
                        .map(Taxpayer::getId)
                        .toList())
                .trusts(year -> plan.request().getTrusts().stream()
                        .map(trust -> associationTrust(trust, year, plan))
                        .toList())
                // Who holds alone, for control: no first death's shares' cost; an earlier estate's shares gone from
                // the day its corporation redeems them.
                .shareholders(Shareholders.of(
                        plan.request().getTrusts(),
                        plan.request().getCorporations(),
                        plan.events(),
                        SharesAtDeaths.redeemedIn(plan.events())))
                // One outside the plan (a will's trustee or gift-over beneficiary) manages none of its corporations.
                .managed(person -> plan.request()
                        .findPerson(person)
                        .map(Person::getIndependentlyManagedCorporationIds)
                        .orElse(List.of()))
                .prescribedRateOn(prescribedRates.file()::on)
                .wills(estateWills(plan))
                // Each trust's trustees as named and its new trustees, Associations giving those acting in each period
                // (s. 104(1)).
                .trustees(plan.request().getTrusts().stream()
                        .collect(Collectors.toMap(Trust::getId, Trust::getTrusteeIds)))
                .newTrustees(plan.request().getTrusts().stream()
                        .collect(Collectors.toMap(Trust::getId, Trust::getNewTrusteeIds)))
                .opening(plan.timeline().getStartYear())
                .build());
    }

    /**
     * Each taxpayer's will as the estate's association reads it: its trustees (s. 104(1)) and its gift over's
     * beneficiaries by their fixed shares (s. 256(1.2)(f)(iii)), whether its trustees act for the trusts the testator was
     * the last trustee of (the trustee law of the province they live in at the death), and the plan's people each one
     * outside it is related to.
     */
    private EstateWills estateWills(DatedPlan plan) {
        var byTestator = new HashMap<PersonId, EstateWills.Will>();
        var outsideRelated = new HashMap<PersonId, Set<PersonId>>();
        plan.request()
                .getOutsidePeople()
                .forEach(p -> outsideRelated.put(p.getId(), Set.copyOf(p.getRelatedPersonIds())));
        for (var taxpayer : plan.request().getTaxpayers()) {
            if (taxpayer.getEstateTrusteeIds().isEmpty()
                    && taxpayer.getGiftOverBeneficiaries().isEmpty()) {
                continue;
            }
            var giftOver = new ArrayList<AssociationRequest.Trust.Beneficiary>();
            for (var b : taxpayer.getGiftOverBeneficiaries()) {
                giftOver.add(AssociationRequest.Trust.Beneficiary.builder()
                        .id(b.getId())
                        .discretionary(false)
                        .interestValue(b.findInterestValue().orElse(null))
                        .build());
            }
            byTestator.put(
                    taxpayer.getId(),
                    EstateWills.Will.builder()
                            .trusteeIds(taxpayer.getEstateTrusteeIds())
                            .newTrusteeIds(taxpayer.getNewEstateTrusteeIds())
                            .giftOver(giftOver)
                            .representativesAct(plan.events()
                                    .findDeath(taxpayer.getId())
                                    .map(death -> trusteeLaw
                                            .get(taxpayer.provinceOn(death))
                                            .representativesOfLastTrusteeAct())
                                    .orElse(false))
                            .build());
        }
        return EstateWills.builder()
                .byTestator(byTestator)
                .outsideRelated(outsideRelated)
                .build();
    }

    /** What the round's trusts pay the plan's corporations: none where no trust names one. */
    private static TrustPayoutsToCorporations trustPayoutsToCorporations(@Nullable RoundTrustPaying trustPaying) {
        return trustPaying == null ? TrustPayoutsToCorporations.NONE : trustPaying;
    }

    /**
     * A plan's trust as s. 256(1.2)(f) reads it: each beneficiary alive at a time in the year, a family trust's
     * discretionary ((ii); docs/model/trusts.md, Conventions), an alter ego or joint trust's not, its settlor (and
     * spouse) entitled to all its income and the capital interests fixed by its deed, so each deemed to own the part
     * of its shares their interest's value is ((iii)); and each contributor whose gift, made by the year's end, s.
     * 75(2) reaches, while they exist and are resident in Canada at a time in the year ((iv)).
     */
    private static AssociationRequest.Trust associationTrust(Trust trust, Year year, DatedPlan plan) {
        var named = trust.getBeneficiaries();
        // A corporate beneficiary is one while it exists at a time in the year, paid or not (s. 248(25)(a): a right to
        // receive any of the income).
        var alive = named.stream()
                .filter(b -> b.getBeneficiaryId()
                        .findPerson()
                        .map(person -> plan.events().isAlive(person, year)
                                && !Year.from(plan.request().getPerson(person).getBirthDate())
                                        .isAfter(year))
                        .orElseGet(() -> TrustPayouts.exists(
                                b.getBeneficiaryId().findCorporation().orElseThrow(), year.atDay(1), plan)))
                .toList();
        boolean discretionary = !trust.getTrustType().isLifetimeBenefit();
        return AssociationRequest.Trust.builder()
                .id(trust.getId())
                // None alive, those it names: the plan has no one else it holds for (a convention).
                .beneficiaries((alive.isEmpty() ? named : alive)
                        .stream()
                                .map(b -> AssociationRequest.Trust.Beneficiary.builder()
                                        .id(b.getBeneficiaryId())
                                        .discretionary(discretionary)
                                        .interestValue(
                                                discretionary
                                                        ? null
                                                        : b.findInterestValue().orElse(null))
                                        .build())
                                .toList())
                .contributorIds(List.copyOf(ContributedProperty.reachedIn(trust, year, plan)))
                .build();
    }

    /**
     * The capital property calculator's answers, kept through one projection: it runs its plan again while a corporation
     * can't pay what's asked of it (its payment rounds), and each run asks again of the years that came out the same. On
     * a stress case's worst paths every request was asked in each of 8 rounds, each carrying a hundred suspended losses
     * (2026-11-09). The projection's, not the calculator's: shared by a stress request's runs at once, the others'
     * answers pushed out a run's before its next round asked again (docs/performance.md). More than the distinct
     * requests of a run (the worst stress path asked about 400) and than a year's CDA quotes ask while a run's rounds
     * come back to them (each quote's day its own request): stress asked 56,275 times kept to 1,000, 51,000 to 2,000,
     * 47,000 to 4,000 and 47,550 to 10,000 (2026-11-30), an answer and its request about 35 kB held, so some 140 MB
     * when full.
     */
    @Override
    public RequestCache<CapitalPropertyRequest, CapitalPropertyResponse> capitalPropertyCache() {
        return new RequestCache<>(capitalProperty::calculate, 4_000);
    }

    @Override
    public CorporateCaches corporateCaches() {
        return corporateProjector.caches();
    }

    @Override
    public PlanRun run(PlanInputs given, RoundInputs round) {
        given.tosiFree().values().forEach(TosiFree::clearDecided);
        var opening = opening(given, round);
        var soFar = new RunningPlan(given.plan().request(), opening.trades(), round.freezeRedemptions());
        var trustPaying = trustPaying(given, round, soFar);
        var corporations = corporations(given, round, opening, trustPaying, soFar);
        return household(given, round, opening, trustPaying, corporations, soFar);
    }

    @Override
    public PrefixRun runPrefix(PlanInputs given, RoundInputs round, Year stopBefore) {
        given.tosiFree().values().forEach(TosiFree::clearDecided);
        var opening = opening(given, round);
        var soFar = new RunningPlan(given.plan().request(), opening.trades(), round.freezeRedemptions());
        var trustPaying = trustPaying(given, round, soFar);
        var corporations = corporations(given, round, opening, trustPaying, soFar);
        var household = startHousehold(given, round, opening, corporations, soFar);
        return new YearLoop(given, round, opening, trustPaying, corporations, household, soFar, prescribedRates)
                .runPrefix(stopBefore);
    }

    @Override
    public @Nullable PrefixSnapshot prefixSnapshot(PlanInputs given, RoundInputs round, Year stopBefore) {
        var plan = given.plan();
        var request = plan.request();
        if (given.corporationsApart()
                || request.getCorporations().isEmpty()
                || (request.getCorporations().stream()
                                .anyMatch(c -> c.findTaxYearEnd().isPresent())
                        && request.getCorporations().stream()
                                .anyMatch(c -> c.findFreeze().isPresent()))) {
            return null;
        }
        given.tosiFree().values().forEach(TosiFree::clearDecided);
        var opening = opening(given, round);
        var soFar = new RunningPlan(request, opening.trades(), round.freezeRedemptions());
        var trustPaying = trustPaying(given, round, soFar);
        var corporations = corporations(given, round, opening, trustPaying, soFar);
        var household = startHousehold(given, round, opening, corporations, soFar);
        return new YearLoop(given, round, opening, trustPaying, corporations, household, soFar, prescribedRates)
                .prefixSnapshot(stopBefore);
    }

    /**
     * What the run opens with, for the corporations' run and the household's alike.
     *
     * @param sources the corporations the household's funding draws on
     * @param fundingPayers their ids
     * @param trades every owner's trades through the run, the trusts' last round's published, each closing's wind-up
     * @param loans the corporations' shareholder loans, those the funding order draws on first
     */
    @Builder(toBuilder = true)
    private record Opening(
            List<CorporateSource> sources,
            Set<CorporationId> fundingPayers,
            LossHarvesting lossHarvesting,
            Shareholders shareholders,
            TradeRecord trades,
            CorporateWindUps windUps,
            PlanDividendPools pools,
            List<ShareholderLoan> loans,
            AccountId cashFlowAccountId) {

        private Opening {
            sources = List.copyOf(sources);
            fundingPayers = Set.copyOf(fundingPayers);
            requireNonNull(lossHarvesting);
            requireNonNull(shareholders);
            requireNonNull(trades);
            requireNonNull(windUps);
            requireNonNull(pools);
            loans = List.copyOf(loans);
            requireNonNull(cashFlowAccountId);
        }
    }

    /** The opening of the run: the funding's sources, the trades (with each closing's wind-up), the pools. */
    private Opening opening(PlanInputs given, RoundInputs round) {
        var plan = given.plan();
        var request = plan.request();
        var events = plan.events();
        var sources = corporateSources(plan, PlanInputs.fundingCorporations(request), given.tosiFree(), events);
        var shareholders = Shareholders.of(request.getTrusts(), request.getCorporations(), events, round.atDeaths());
        var trades = new TradeRecord(
                TrustAffiliations.of(Affiliations.of(given.associations(), request.getCorporations(), events), plan),
                windingUp(given, shareholders),
                given.capitalPropertyCache(),
                capitalPropertyRules.getSuperficialLossPeriodDays());
        round.trustTrades().publishTo(trades);
        return Opening.builder()
                .sources(sources)
                .fundingPayers(
                        sources.stream().map(CorporateSource::corporationId).collect(Collectors.toSet()))
                .lossHarvesting(LossHarvesting.of(request.isHarvestLosses()))
                .shareholders(shareholders)
                .trades(trades)
                .windUps(CorporateWindUps.builder()
                        .policies(DefaultPlanEstates.policiesAtClosings(request, events))
                        .freezes(round.closingPayouts().freezes())
                        .build())
                .pools(new PlanDividendPools(request))
                .loans(shareholderLoans(request))
                .cashFlowAccountId(
                        CashAccount.getCashFlowAccount(request.getAccounts()).getId())
                .build();
    }

    /**
     * Each closing corporation's wind-up: its shares, who holds them on the day and who of them don't deal at arm's
     * length.
     */
    private static Map<CorporationId, TradeRecord.WindingUp> windingUp(PlanInputs given, Shareholders shareholders) {
        var events = given.plan().events();
        var windingUp = new HashMap<CorporationId, TradeRecord.WindingUp>();
        given.plan()
                .request()
                .getCorporations()
                .forEach(c -> events.findClosing(c.getId()).ifPresent(day -> {
                    var shares = IssuedShares.atClosing(c, shareholders, day);
                    var notAtArmsLength =
                            IssuedShares.notAtArmsLengthAtClosing(shares, given.associations(), day).entrySet().stream()
                                    .map(e -> CapitalPropertyRequest.NotAtArmsLength.builder()
                                            .corporationId(e.getKey())
                                            .personIds(e.getValue())
                                            .build())
                                    .toList();
                    windingUp.put(
                            c.getId(),
                            TradeRecord.WindingUp.builder()
                                    .request(CapitalPropertyRequest.WindingUp.builder()
                                            .corporationId(c.getId())
                                            .date(day)
                                            .shareClasses(shares.getShareClasses())
                                            .shareholders(shares.getShareholders())
                                            .notAtArmsLength(notAtArmsLength)
                                            .build())
                                    .build());
                }));
        return windingUp;
    }

    /**
     * What the round's trusts pay, with the dividends to them known as each year starts as the run has them: none where
     * the plan has no trusts.
     */
    private @Nullable RoundTrustPaying trustPaying(PlanInputs given, RoundInputs round, RunningPlan soFar) {
        var plan = given.plan();
        return plan.request().getTrusts().isEmpty()
                ? null
                : trustProjector.paying(
                        plan,
                        given.tosiFreeThroughTrusts(),
                        round.trustInvestments(),
                        soFar::knownToTrusts,
                        round.trustDividends()::funding);
    }

    /**
     * The corporations' run: apart from the household's, or in step with it where the household's funding draws on
     * them, they lend to the household or pay people out of pools; where they hold securities (their trades and the
     * household's matched year by year); and where a freeze redeeming shares meets another corporation (its frozen
     * value, which the association by value reads, what's left of it after the household's redemptions).
     */
    private CorporateRun corporations(
            PlanInputs given,
            RoundInputs round,
            Opening opening,
            @Nullable RoundTrustPaying trustPaying,
            RunSoFar soFar) {
        var plan = given.plan();
        var request = plan.request();
        var events = plan.events();
        var staticDebtScope = StaticDebtScope.builder()
                .corporateDebtYears(given.corporateDebtYears())
                .flows(round.corporateFlows())
                .request(request)
                .events(events)
                .planStart(plan.timeline().startDate())
                .build();
        var corporatePlan = CorporatePlan.builder()
                .corporations(request.getCorporations())
                .market(plan.market())
                .timeline(plan.timeline())
                .events(events)
                .associations(given.associations())
                .shareholders(opening.shareholders())
                .interCorporateLoans(request.getInterCorporateLoans())
                .lawChanges(given.lawChanges())
                .extraHstAssociates(given.extraHstAssociatesOrNone())
                .primeRate(request.getAssumptions().findPrimeRate().orElse(null))
                .propertyValue((propId, date) -> corporatePropertyValueOn(
                        propId, date, given.corporatePropertyValues(), request, plan.timeline(), plan.market()))
                .propertyBasis((propId, date) -> {
                    var byDate = given.corporatePropertyBases().get(propId);
                    if (byDate == null) {
                        return null;
                    }
                    var entry = byDate.floorEntry(date);
                    return entry == null ? null : entry.getValue();
                })
                .staticPropertyEncumbrance((propId, date) -> given.staticPropertyEncumbrances()
                        .getOrDefault(Year.from(date), Map.of())
                        .getOrDefault(propId, Money.ZERO))
                .staticDebtBalance((corpId, date) -> staticDebtBalanceOn(corpId, date, staticDebtScope))
                .build();
        var corporatePolicies = CorporatePolicies.builder()
                .funding(drawdownPlanner.corporateFunding(request.getDrawdown()))
                .dividendPools(opening.pools())
                .lossHarvesting(opening.lossHarvesting())
                .build();
        var corporateRound = CorporateRound.builder()
                .trades(opening.trades())
                .elections(round.elections())
                .payrolls(round.payrolls())
                .yearEndValues(round.yearEnds().paying(soFar::paidByCorporations))
                .trustPayouts(trustPayoutsToCorporations(trustPaying))
                .build();
        if (given.corporationsApart()) {
            var simulation = corporateProjector.project(
                    corporatePlan,
                    corporatePolicies,
                    opening.windUps(),
                    corporateRound,
                    round.corporateFlows(),
                    given.corporateCaches());
            return CorporateRun.Apart.builder()
                    .years(simulation.years())
                    .windUpLosses(simulation)
                    .throughDeaths(simulation::receivedOnSharesThroughDeaths)
                    .build();
        }
        var funding = new LockstepFunding(
                corporateProjector.start(
                        corporatePlan, corporatePolicies, opening.windUps(), corporateRound, given.corporateCaches()),
                round.corporateFlows(),
                given.shareholderLoans().scheduled(),
                given.shareholderLoans().atDeath(),
                round.drawLimits(),
                request.getCorporations().stream().collect(toMap(Corporation::getId, Corporation::statedCapital)),
                trustPaying == null ? TrustPaying.NONE : trustPaying,
                trustPayoutsToCorporations(trustPaying),
                round.freezeRedemptions() != null
                        ? round.freezeRedemptions()
                        : com.jagsits.financial.planning.household.funding.FreezeRedemptions.NONE);
        return CorporateRun.InStep.builder()
                .funding(funding)
                .sources(opening.sources())
                .loans(opening.loans())
                .round(round)
                .events(events)
                .tosiFree(given.tosiFree())
                .cashFlowAccountId(opening.cashFlowAccountId())
                .dependants(request.getDependants().stream().collect(toMap(Dependant::getId, d -> d, (a, _) -> a)))
                .cashAccountOf(id -> CashAccount.findSoleCashAccount(request.getAccounts(), id)
                        .map(Account::getId)
                        .orElse(opening.cashFlowAccountId()))
                .freezeRedemptions(round.freezeRedemptions())
                .build();
    }

    /** The household's run, year by year beside the corporations'. */
    private PlanRun household(
            PlanInputs given,
            RoundInputs round,
            Opening opening,
            @Nullable RoundTrustPaying trustPaying,
            CorporateRun corporations,
            RunningPlan soFar) {
        var household = startHousehold(given, round, opening, corporations, soFar);
        return new YearLoop(given, round, opening, trustPaying, corporations, household, soFar, prescribedRates).run();
    }

    private AccountSimulation startHousehold(
            PlanInputs given, RoundInputs round, Opening opening, CorporateRun corporations, RunningPlan soFar) {
        var plan = given.plan();
        var request = plan.request();
        var drawnDebtIds = request.getDrawdown().findSources().orElse(List.of()).stream()
                .filter(FundingEntry.Debt.class::isInstance)
                .map(e -> ((FundingEntry.Debt) e).getDebtId())
                .collect(toSet());
        var dynamicDebts = request.getDebts().stream()
                .filter(d -> RevolvingFacility.isDynamic(d, drawnDebtIds.contains(d.getId())))
                .toList();
        var accountPlan = AccountPlan.builder()
                .accounts(request.getAccounts())
                .market(plan.market())
                .timeline(plan.timeline())
                .events(plan.events())
                .flows(round.payments())
                .tax(round.householdTax())
                .drawdown(plan.policy())
                .earnings(round.earnings())
                .dependants(request.getDependants())
                .probate(Estates.probate(probate))
                .deathDispositions(PropertyAtDeathDispositions.of(propertyAtDeath))
                .realEstateAtDeath(given.realEstateAtDeath())
                .oasPensions(given.oasPensions())
                .lossHarvesting(opening.lossHarvesting())
                .trades(opening.trades())
                .employmentEnds(employmentEnds(request))
                .businessEnds(given.businessYears().ends())
                .businessNetIncome(given.businessYears().netIncomeByBusiness())
                .spousalLoans(spousalLoans(request))
                .charitableGiftsByWill(plan.charitableGiftsByWill())
                .retypesReachTheYearBefore(request.getCorporations().stream()
                        .anyMatch(c -> c.findTaxYearEnd().isPresent()))
                .dynamicDebts(dynamicDebts)
                .drawnDebtIds(drawnDebtIds)
                .primeRate(request.getAssumptions().findPrimeRate().orElse(null))
                .properties(request.getProperties())
                .propertyValues(given.propertyValues())
                .staticPropertyEncumbrances(given.staticPropertyEncumbrances())
                .staticPropertyPayoffsAtSale(given.staticPropertyPayoffsAtSale());
        corporations.fund(accountPlan);
        var household = accountProjector.start(accountPlan.build());
        corporations.householdStarted(household);
        soFar.started(corporations);
        return household;
    }

    /** A household year's flows with the trusts', and what's attributed to it with their payouts' split income. */
    @Builder(toBuilder = true)
    private record WithTrusts(
            List<HouseholdFlow.Scheduled> decided, List<AccountPlan.CorporateAttribution> attributions) {

        private WithTrusts {
            decided = List.copyOf(decided);
            attributions = List.copyOf(attributions);
        }
    }

    /** Steps a single round's years, holding the run's invariant state and in-year retry snapshots. */
    @RequiredArgsConstructor(access = lombok.AccessLevel.PRIVATE)
    private static final class YearLoop {
        private final PlanInputs given;
        private final RoundInputs round;
        private final Opening opening;
        private final @Nullable RoundTrustPaying trustPaying;
        private final CorporateRun corporations;
        private final AccountSimulation household;
        private final RunningPlan soFar;
        private final Undated<PrescribedRates> prescribedRates;
        private final Map<PersonId, Money> estatesLeft = new LinkedHashMap<>();
        private AccountSimulation.AfterPlan afterPlan = AccountSimulation.AfterPlan.NONE;

        private PlanRun run() {
            var plan = given.plan();
            var request = plan.request();
            Year resumeFrom = round.resumeFrom();
            if (resumeFrom != null && round.resumeSnapshot() instanceof YearSnapshot prefix) {
                restoreSnapshot(prefix);
                round.elections().restorePrefix(prefix.elections);
            } else {
                resumeFrom = null;
            }
            boolean canSettleInYear = !given.corporationsApart()
                    && !request.getCorporations().isEmpty()
                    && request.getCorporations().stream()
                            .noneMatch(c -> c.findTaxYearEnd().isPresent());
            for (Year year : plan.timeline().years().toList()) {
                if (resumeFrom != null && year.isBefore(resumeFrom)) {
                    continue;
                }
                var beforeYear = canSettleInYear ? captureSnapshot(false) : null;
                for (int attempt = 0; ; attempt++) {
                    stepYear(year);
                    if (beforeYear != null
                            && attempt < MAX_IN_YEAR_RETRIES
                            && !round.drawLimits().hasTightened(year)) {
                        var corpYear = corporations.lastYear();
                        if (corpYear != null
                                && corpYear.year().equals(year)
                                && round.elections().settleInYear(corpYear, beforeYear.elections)) {
                            restoreSnapshot(beforeYear);
                            continue;
                        }
                    }
                    break;
                }
            }
            var trades = opening.trades();
            return PlanRun.of(
                            soFar.accountYears(),
                            corporations.closed(),
                            corporations.windUpLosses(),
                            trades,
                            soFar.redemptions())
                    .withAfterPlan(afterPlan)
                    .withReworkedForEstatesLeft(estatesLeft)
                    .withToTrusts(trades.toTrusts())
                    .withReceivedOnSharesThroughDeaths(request.getCorporations().stream()
                            .collect(toMap(
                                    Corporation::getId,
                                    c -> corporations.receivedOnSharesThroughDeaths(c.getId()),
                                    (a, _) -> a,
                                    LinkedHashMap::new)));
        }

        private PrefixRun runPrefix(Year stopBefore) {
            var plan = given.plan();
            var request = plan.request();
            boolean canSettleInYear = !given.corporationsApart()
                    && !request.getCorporations().isEmpty()
                    && request.getCorporations().stream()
                            .noneMatch(c -> c.findTaxYearEnd().isPresent());
            PrefixSnapshot snap = null;
            for (Year year : plan.timeline().years().toList()) {
                if (!year.isBefore(stopBefore)) {
                    snap = captureSnapshot(true);
                    break;
                }
                var beforeYear = canSettleInYear ? captureSnapshot(false) : null;
                for (int attempt = 0; ; attempt++) {
                    stepYear(year);
                    if (beforeYear != null
                            && attempt < MAX_IN_YEAR_RETRIES
                            && !round.drawLimits().hasTightened(year)) {
                        var corpYear = corporations.lastYear();
                        if (corpYear != null
                                && corpYear.year().equals(year)
                                && round.elections().settleInYear(corpYear, beforeYear.elections)) {
                            restoreSnapshot(beforeYear);
                            continue;
                        }
                    }
                    break;
                }
            }
            var trades = opening.trades();
            var planRun = PlanRun.of(
                            soFar.accountYears(),
                            corporations.closed(),
                            corporations.windUpLosses(),
                            trades,
                            soFar.redemptions())
                    .withAfterPlan(afterPlan)
                    .withReworkedForEstatesLeft(estatesLeft)
                    .withToTrusts(trades.toTrusts())
                    .withReceivedOnSharesThroughDeaths(request.getCorporations().stream()
                            .collect(toMap(
                                    Corporation::getId,
                                    c -> corporations.receivedOnSharesThroughDeaths(c.getId()),
                                    (a, _) -> a,
                                    LinkedHashMap::new)));
            return PrefixRun.builder().run(planRun).snapshot(snap).build();
        }

        private @Nullable PrefixSnapshot prefixSnapshot(Year stopBefore) {
            var plan = given.plan();
            var request = plan.request();
            boolean canSettleInYear = request.getCorporations().stream()
                    .noneMatch(c -> c.findTaxYearEnd().isPresent());
            for (Year year : plan.timeline().years().toList()) {
                if (!year.isBefore(stopBefore)) {
                    return captureSnapshot(true);
                }
                var beforeYear = canSettleInYear ? captureSnapshot(false) : null;
                if (canSettleInYear && beforeYear == null) {
                    return null;
                }
                for (int attempt = 0; ; attempt++) {
                    stepYear(year);
                    if (round.drawLimits().hasTightened(year)) {
                        return null;
                    }
                    var corpYear = corporations.lastYear();
                    if (corpYear != null && corpYear.year().equals(year)) {
                        for (var entry : corpYear.corporations().entrySet()) {
                            var payer = entry.getKey();
                            var row = entry.getValue();
                            if (!corpYear.capitalDividendsPastCda(payer).isEmpty()) {
                                return null;
                            }
                            for (var cur = row; cur != null; cur = cur.earlierYear()) {
                                for (var room : cur.paymentRooms()) {
                                    if (room.affordableShare().compareTo(Rate.ONE) < 0) {
                                        return null;
                                    }
                                }
                            }
                        }
                        if (beforeYear != null && round.elections().settleInYear(corpYear, beforeYear.elections)) {
                            if (attempt >= MAX_IN_YEAR_RETRIES) {
                                return null;
                            }
                            restoreSnapshot(beforeYear);
                            continue;
                        }
                    }
                    break;
                }
            }
            return null;
        }

        private void stepYear(Year year) {
            var plan = given.plan();
            round.tosiDecisions().decide(year, soFar);
            var decided = corporations.startYear(year, soFar);
            var closingFlows = round.closingPayouts()
                    .flows(year, plan, given.tosiFree(), round.householdTax(), opening.cashFlowAccountId());
            if (!closingFlows.isEmpty()) {
                decided = Stream.concat(decided.stream(), closingFlows.stream()).toList();
            }
            var firstDeathFlows = round.firstDeaths().flows(year, plan.events());
            if (!firstDeathFlows.isEmpty()) {
                decided = Stream.concat(decided.stream(), firstDeathFlows.stream())
                        .toList();
            }
            var attributions = round.attributions().in(year, soFar);
            var trustPaying = this.trustPaying;
            if (trustPaying != null) {
                var known = round.trustDividends().asPaid(corporations.dividendsToTrusts(year));
                soFar.putKnownToTrusts(year, known);
                var withTrusts = withTrusts(year, trustPaying, known, decided, attributions);
                decided = withTrusts.decided();
                attributions = withTrusts.attributions();
            }
            var accountsYear = household.step(year, decided, attributions);
            soFar.add(accountsYear);
            var rework = corporations.endYear(year, accountsYear, household);
            if (!rework.corporateDividends().isEmpty()) {
                var dividends = new LinkedHashMap<>(accountsYear.corporateDividends());
                dividends.putAll(rework.corporateDividends());
                accountsYear = accountsYear.withCorporateDividends(dividends);
                soFar.replaceLast(accountsYear);
            }
            if (!rework.corporateDividendsYearBefore().isEmpty()) {
                soFar.retypedYearBefore(rework.corporateDividendsYearBefore());
            }
            afterPlan = afterPlan.plus(rework.estate());
            rework.estatesLeft().forEach((deceased, owed) -> estatesLeft.merge(deceased, owed, Money::plus));
            if (!rework.januaryAdvance().isEmpty() || !rework.totalPayable().isEmpty()) {
                soFar.replaceLast(accountsYear.withJanuaryAdvance(
                        rework.totalPayable(), rework.januaryAdvance(), rework.workersBenefitAdvances()));
            }
        }

        /**
         * The year's flows with the trusts': what they pay out of the dividends to them (through the household's ledger
         * where the funding draws on a class they hold), their loans' interest and transfers in, and their payouts'
         * split income.
         *
         * @param known the dividends to them known as the year starts, as paid
         */
        private WithTrusts withTrusts(
                Year year,
                RoundTrustPaying trustPaying,
                List<TrustReceipt> known,
                List<HouseholdFlow.Scheduled> decided,
                List<AccountPlan.CorporateAttribution> attributions) {
            var plan = given.plan();
            var rebooked = heldByTrusts(opening.sources(), year);
            var payouts = new ArrayList<TrustPayout>();
            var splitOnly = new ArrayList<TrustPayout>();
            var paysOut = new ArrayList<HouseholdFlow.Scheduled>();
            for (var trust : plan.request().getTrusts()) {
                var ofYear = trustPaying.ofYear(trust.getId(), year);
                if (rebooked.contains(trust.getId())) {
                    // Booked by the household's ledger as the funding draws (DividendLedger.rebook): on each day the
                    // trust receives a dividend known as the year starts, each draw and fill, the year's end.
                    paysOut.addAll(paysOut(trust.getId(), known));
                    // Of a payer the funding doesn't draw on, s. 74.4(2)(g)'s split income isn't the ledger's.
                    ofYear.stream()
                            .filter(p -> !opening.fundingPayers().contains(p.payerId()))
                            .forEach(splitOnly::add);
                } else {
                    payouts.addAll(ofYear);
                }
            }
            TrustPayouts.addSplitIncome(payouts, round.householdTax(), year);
            return WithTrusts.builder()
                    .decided(Stream.of(
                                    decided,
                                    TrustPayouts.householdFlows(payouts, plan),
                                    paysOut,
                                    TrustLoans.paid(year, plan, prescribedRates.used()),
                                    TrustInvestments.transfersIn(year, plan))
                            .flatMap(List::stream)
                            .toList())
                    .attributions(TrustPayouts.withSplitIncome(
                            attributions,
                            Stream.concat(payouts.stream(), splitOnly.stream()).toList()))
                    .build();
        }

        private @Nullable YearSnapshot captureSnapshot(boolean forPrefix) {
            var householdSnap = household.snapshot();
            if (householdSnap == null) {
                return null;
            }
            var corpSnap = corporations.snapshot();
            if (corpSnap == null) {
                return null;
            }
            var electionsSnap = forPrefix
                    ? round.elections().prefixSnapshot()
                    : round.elections().snapshot();
            if (electionsSnap == null) {
                return null;
            }
            FreezeRedemptionTracker.@Nullable Snapshot freezeSnap = null;
            var freezeRedemptions = round.freezeRedemptions();
            if (freezeRedemptions != null) {
                freezeSnap = freezeRedemptions.snapshot();
                if (freezeSnap == null) {
                    return null;
                }
            }
            var tosiSnaps = new LinkedHashMap<CorporationId, TosiFree.Snapshot>(
                    given.tosiFree().size());
            given.tosiFree().forEach((id, tf) -> tosiSnaps.put(id, tf.snapshot()));
            return new YearSnapshot(
                    householdSnap,
                    corpSnap,
                    electionsSnap,
                    round.trustDividends().snapshot(),
                    opening.trades().snapshot(),
                    round.householdTax().snapshot(),
                    soFar.snapshot(),
                    tosiSnaps,
                    freezeSnap,
                    afterPlan,
                    new LinkedHashMap<>(estatesLeft));
        }

        private void restoreSnapshot(YearSnapshot snapshot) {
            household.restore(snapshot.household);
            corporations.restore(snapshot.corporations);
            round.trustDividends().restore(snapshot.trustDividends);
            opening.trades().restore(snapshot.trades);
            round.householdTax().restore(snapshot.tax);
            soFar.restore(snapshot.soFar);
            snapshot.tosiFree.forEach(
                    (id, tfSnap) -> getRequired(given.tosiFree(), id).restore(tfSnap));
            var freezeRedemptions = round.freezeRedemptions();
            if (snapshot.freezeRedemptions != null && freezeRedemptions != null) {
                freezeRedemptions.restore(snapshot.freezeRedemptions);
            }
            estatesLeft.clear();
            estatesLeft.putAll(snapshot.estatesLeft);
            afterPlan = snapshot.afterPlan;
        }
    }

    /** Each direct spousal loan's terms with the prescribed rate in effect on its loan date (Reg. 4301(c)). */
    private List<AccountPlan.SpousalLoanTerms> spousalLoans(ProjectionRequest request) {
        if (request.getSpousalLoans().isEmpty()) {
            return List.of();
        }
        var rates = prescribedRates.file();
        var tables = prescribedRates.used();
        return request.getSpousalLoans().stream()
                .map(loan -> AccountPlan.SpousalLoanTerms.builder()
                        .loan(loan)
                        .prescribedRate(rates.on(loan.getDate()))
                        .tables(tables)
                        .build())
                .toList();
    }

    /** Each salary's end (OAS Act s. 14's statements of estimated income read it). */
    private static List<EmploymentEnd> employmentEnds(ProjectionRequest request) {
        return request.getIncomes().stream()
                .filter(income -> income.getType() == Income.Type.SALARY)
                .flatMap(income -> EmploymentEnd.of(
                        income.getPersonId(),
                        income.getId(),
                        income.getFrequency(),
                        income.getStartDate(),
                        income.getEndDate())
                        .stream())
                .toList();
    }

    /**
     * The corporations' shareholder loans: the ON_DEMAND ones the household's funding order names, in its order, then
     * the others.
     */
    private static List<ShareholderLoan> shareholderLoans(ProjectionRequest request) {
        var loans = new LinkedHashMap<AccountId, ShareholderLoan>();
        var onDemand = new HashSet<AccountId>();
        request.getCorporations()
                .forEach(c -> c.shareholderLoans().forEach(loan -> {
                    loans.put(
                            loan.getId(),
                            ShareholderLoan.builder()
                                    .corporationId(c.getId())
                                    .loanAccountId(loan.getId())
                                    .shareholderId(loan.getShareholderId())
                                    .build());
                    if (loan.getRepayment().onDemand()) {
                        onDemand.add(loan.getId());
                    }
                }));
        var drawn = new LinkedHashSet<AccountId>();
        request.getDrawdown().getSourceIds().stream()
                .flatMap(source -> source.findAccount().stream())
                .filter(onDemand::contains)
                .forEach(drawn::add);
        var all = new ArrayList<ShareholderLoan>();
        drawn.forEach(
                id -> all.add(getRequired(loans, id).toBuilder().drawn(true).build()));
        loans.forEach((id, loan) -> {
            if (!drawn.contains(id)) {
                all.add(loan);
            }
        });
        return all;
    }

    /**
     * The trusts holding some of a class the funding draws on in the year (FundingClass): their payouts reach the
     * household through its ledger as the funding draws (DividendLedger.rebook), the known dividends' with them.
     */
    private static Set<TrustId> heldByTrusts(List<CorporateSource> sources, Year year) {
        var trusts = new HashSet<TrustId>();
        for (var source : sources) {
            if (!source.classes().any()) {
                continue;
            }
            source.classes()
                    .classesIn(year)
                    .forEach(c -> c.others()
                            .keySet()
                            .forEach(holder -> holder.findTrust().ifPresent(trusts::add)));
        }
        return trusts;
    }

    /**
     * The days the trust pays out what it receives known as the year starts (the funding's draws, and the year's end,
     * book the rest: DividendLedger).
     */
    private static List<HouseholdFlow.TrustPays> paysOut(TrustId trustId, List<TrustReceipt> known) {
        var days = new TreeSet<LocalDate>();
        known.stream().filter(r -> r.trustId().equals(trustId)).forEach(r -> days.add(r.date()));
        return days.stream()
                .map(day -> HouseholdFlow.TrustPays.builder()
                        .date(day)
                        .trustId(trustId)
                        .build())
                .toList();
    }

    private static @Nullable Money corporatePropertyValueOn(
            PropertyId propId,
            LocalDate date,
            Map<Year, Map<PropertyId, Money>> valuesByYear,
            ProjectionRequest request,
            Timeline timeline,
            Market market) {
        Year year = Year.from(date);
        var inYear = valuesByYear.get(year);
        if (inYear != null) {
            return inYear.get(propId);
        }
        Year lastYear = timeline.getLastYear();
        if (!year.isAfter(lastYear)) {
            return null;
        }
        var atLastYear = valuesByYear.get(lastYear);
        if (atLastYear == null) {
            return null;
        }
        Money lastValue = atLastYear.get(propId);
        if (lastValue == null) {
            return null;
        }
        for (var corp : request.getCorporations()) {
            for (var property : corp.getProperties()) {
                if (property.getId().equals(propId)) {
                    LocalDate from = lastYear.plusYears(1).atDay(1);
                    if (!date.isAfter(from)) {
                        return lastValue;
                    }
                    var growth = property.getGrowth().between(from, date, market);
                    return lastValue.times(growth).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                }
            }
        }
        return lastValue;
    }

    @Builder(toBuilder = true)
    record StaticDebtScope(
            @SharedMutable("transient read-once parameter record")
            Map<CorporationId, Map<Year, Map<DebtId, DebtYear>>> corporateDebtYears,

            @SharedMutable("transient read-once parameter record")
            List<CorporateFlow.Scheduled> flows,

            ProjectionRequest request,
            LifeEvents events,
            LocalDate planStart) {

        StaticDebtScope {
            requireNonNull(corporateDebtYears);
            requireNonNull(flows);
            requireNonNull(request);
            requireNonNull(events);
            requireNonNull(planStart);
        }
    }

    static Money staticDebtBalanceOn(CorporationId corpId, LocalDate date, StaticDebtScope scope) {
        var corporateDebtYears = scope.corporateDebtYears();
        var flows = scope.flows();
        var request = scope.request();
        var events = scope.events();
        var planStart = scope.planStart();
        var byYear = corporateDebtYears.get(corpId);
        if (byYear == null || byYear.isEmpty()) {
            return Money.ZERO;
        }
        Year year = Year.from(date);
        var yearDebts = byYear.get(year);
        if (yearDebts == null || yearDebts.isEmpty()) {
            Year latest = null;
            for (Year y : byYear.keySet()) {
                if (y.isBefore(year) && (latest == null || y.isAfter(latest))) {
                    latest = y;
                }
            }
            if (latest == null) {
                return Money.ZERO;
            }
            var priorDebts = byYear.get(latest);
            if (priorDebts == null || priorDebts.isEmpty()) {
                return Money.ZERO;
            }
            var corp = request.getCorporation(corpId);
            LocalDate paidOffOn = events.findClosing(corpId).orElse(null);
            if (paidOffOn != null && !paidOffOn.isAfter(date)) {
                return Money.ZERO;
            }
            Money total = Money.ZERO;
            for (var entry : priorDebts.entrySet()) {
                var debt = corp.getDebts().stream()
                        .filter(d -> d.getId().equals(entry.getKey()))
                        .findFirst()
                        .orElse(null);
                if (debt == null) {
                    continue;
                }
                var soldDate =
                        debt.findSecuredByPropertyId().flatMap(events::findSale).orElse(null);
                if (soldDate != null && !soldDate.isAfter(date)) {
                    continue;
                }
                LocalDate scheduleStart =
                        debt.findAdvanced().flatMap(d -> d.findDay(events)).orElse(planStart);
                if (scheduleStart.isAfter(date)) {
                    continue;
                }
                total = total.plus(entry.getValue().closingBalance());
            }
            return total;
        }
        if (date.equals(Years.lastDay(year))) {
            return yearDebts.values().stream().map(DebtYear::closingBalance).collect(Money.summing());
        }
        var corp = request.getCorporation(corpId);
        LocalDate paidOffOn = events.findClosing(corpId).orElse(null);
        Money total = Money.ZERO;
        for (var entry : yearDebts.entrySet()) {
            var debtId = entry.getKey();
            var debtYear = entry.getValue();
            var debt = corp.getDebts().stream()
                    .filter(d -> d.getId().equals(debtId))
                    .findFirst()
                    .orElse(null);
            if (debt == null) {
                continue;
            }
            if (paidOffOn != null && !paidOffOn.isAfter(date)) {
                continue;
            }
            var soldDate =
                    debt.findSecuredByPropertyId().flatMap(events::findSale).orElse(null);
            if (soldDate != null && !soldDate.isAfter(date)) {
                continue;
            }
            LocalDate scheduleStart =
                    debt.findAdvanced().flatMap(d -> d.findDay(events)).orElse(planStart);
            if (scheduleStart.isAfter(date)) {
                continue;
            }
            Money opening = debtYear.openingBalance().isPositive()
                    ? debtYear.openingBalance()
                    : (Year.from(scheduleStart).equals(year) ? debt.getBalance() : Money.ZERO);
            Money repaid = Money.ZERO;
            for (var flow : flows) {
                if (flow instanceof CorporateFlow.DebtPayment dp
                        && dp.corporationId().equals(corpId)
                        && dp.debtId().equals(debtId)
                        && Year.from(dp.date()).equals(year)
                        && !dp.date().isAfter(date)) {
                    repaid = repaid.plus(dp.principalPaid());
                }
            }
            total = total.plus(opening.minus(repaid).atLeastZero());
        }
        return total;
    }

    private List<CorporateSource> corporateSources(
            DatedPlan plan, List<CorporationId> fundingIds, Map<CorporationId, TosiFree> tosiFree, LifeEvents events) {
        var request = plan.request();
        var sources = new ArrayList<CorporateSource>();
        // Who holds alone, and their heirs: no first death's shares' cost; an earlier estate's redeemed from the day.
        var shareholders = Shareholders.of(
                request.getTrusts(), request.getCorporations(), events, SharesAtDeaths.redeemedIn(events));
        var taxpayers = request.getTaxpayers().stream().map(Taxpayer::getId).collect(toSet());
        for (var id : fundingIds) {
            var c = request.getCorporation(id);
            // A holder's heir receives once the shares are theirs (dividends go to people alive in the year).
            var holders = c.getShareholders().stream()
                    .map(Corporation.Shareholder::getHolderId)
                    .flatMap(party -> party.findPerson().stream())
                    .filter(h -> request.findTaxpayer(h).isPresent())
                    .toList();
            var recipients = Stream.concat(
                            holders.stream(), holders.stream().flatMap(h -> InheritedShares.heir(events, h).stream()))
                    .distinct()
                    .toList();
            sources.add(CorporateSource.builder()
                    .corporationId(id)
                    .recipientIds(recipients)
                    .tosiFree(getRequired(tosiFree, id))
                    .runs(request.getDrawdown().dividendRuns(id).size())
                    .classes(FundingDividendClasses.of(
                            c, shareholders, taxpayers, plan, corporateAttributionRules.getDesignatedPersonUnderAge()))
                    .build());
        }
        return sources;
    }

    @RequiredArgsConstructor(access = lombok.AccessLevel.PRIVATE)
    private static final class YearSnapshot implements PrefixSnapshot {
        private final AccountSimulation.Snapshot household;
        private final CorporateRun.Snapshot corporations;
        private final LastRunPools.Snapshot elections;
        private final TrustDividendsPaid.Snapshot trustDividends;
        private final TradeRecord.Snapshot trades;
        private final HouseholdTax.Snapshot tax;
        private final RunningPlan.Snapshot soFar;
        private final Map<CorporationId, TosiFree.Snapshot> tosiFree;
        private final FreezeRedemptionTracker.@Nullable Snapshot freezeRedemptions;
        private final AccountSimulation.AfterPlan afterPlan;
        private final Map<PersonId, Money> estatesLeft;
    }
}
