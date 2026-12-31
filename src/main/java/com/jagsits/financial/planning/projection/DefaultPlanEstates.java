package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.capital.CapitalPropertyRules;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator;
import com.jagsits.financial.estate.EstateTaxationYears;
import com.jagsits.financial.estate.ProbateCalculator;
import com.jagsits.financial.estate.SharesAtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.PersonsExcludedDividends;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.income.IncomeProjector;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.insurance.LifeInsurancePolicy;
import com.jagsits.financial.planning.insurance.LifeInsuranceProjector;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.trust.EstateIncomeTaxRequests;
import com.jagsits.financial.planning.shareholder.Affiliations;
import com.jagsits.financial.planning.shareholder.Freezes;
import com.jagsits.financial.planning.shareholder.FrozenShares;
import com.jagsits.financial.planning.shareholder.SharesAtFirstDeath;
import com.jagsits.financial.planning.shareholder.SharesAtLastDeath;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.function.Supplier;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class DefaultPlanEstates implements PlanEstates {

    private final CorporateTaxCalculator corporateTaxCalculator;

    private final SharesAtDeathCalculator sharesAtDeathCalculator;
    private final ProbateCalculator probate;
    private final EstateIncomeTaxCalculator estateIncomeTax;
    private final CapitalPropertyRules capitalPropertyRules;

    @Override
    public Freezes.Result freezes(DatedPlan plan, PlanRun run, LawChanges lawChanges, SharesAtDeaths atDeaths) {
        var given = plan.request();
        var timeline = plan.timeline();
        var events = plan.events();
        var market = plan.market();
        return Freezes.of(Freezes.Inputs.builder()
                .corporateTax(corporateTaxCalculator)
                .corporations(given.getCorporations())
                .taxpayers(given.getTaxpayers().stream().map(Taxpayer::getId).collect(toSet()))
                .lastYear(timeline.getLastYear())
                .years(run.corporations())
                .paidIn(run.paidByCorporations(given))
                .events(events)
                .market(market)
                .lawChanges(lawChanges)
                .windUpLosses(run.windUpLosses())
                .shareholders(Shareholders.of(given.getTrusts(), given.getCorporations(), events, atDeaths))
                .redemptions(run.freezeRedemptions())
                .build());
    }

    @Override
    public Map<PersonId, SharesAtFirstDeath.Result> firstDeaths(
            RunContext context,
            Map<PersonId, Money> booked,
            Map<TrustId, Map<PersonId, Map<CorporationId, Money>>> distributedCosts) {
        var plan = context.plan();
        var run = context.run();
        var householdTax = context.householdTax();
        var associations = context.associations();
        var lifeInsurance = context.lifeInsurance();
        var lawChanges = context.lawChanges();
        var sharesAtDeathPolicy = context.sharesAtDeathPolicy();
        var given = plan.request();
        var timeline = plan.timeline();
        var events = plan.events();
        var asked = FirstDeathsAsked.of(given, timeline, events);
        if (asked.isEmpty()) {
            return Map.of();
        }
        // On a first death's day no other first death's shares have passed: a plan has at most two taxpayers
        // (OneOrTwoTaxpayers), so the spouse who took them has no spouse of their own to take theirs at a first death.
        // A
        // trust's rollout's shares cost the beneficiaries what its year made them cost.
        var shareholders = Shareholders.of(given.getTrusts(), given.getCorporations(), events, SharesAtDeaths.NONE)
                .withCosts(distributedCosts);
        var receivedOnShares = SharesAtLastDeath.ReceivedOnShares.builder()
                .entered(given.getCorporations())
                .shareholders(shareholders)
                .received(run.receivedOnSharesThroughDeaths())
                .excluded(given.getCorporations().stream()
                        .collect(toMap(
                                Corporation::getId,
                                c -> new PersonsExcludedDividends(
                                        c,
                                        associations,
                                        shareholders,
                                        events,
                                        timeline.startDate(),
                                        capitalPropertyRules.getSmallHoldingThreshold()))))
                .build();
        var policies = policiesAtDeaths(lifeInsurance, given, events);
        // The freezes as they took effect, their frozen shares before any first death's spouse took them.
        var freezes =
                given.getCorporations().stream().anyMatch(c -> c.findFreeze().isPresent())
                        ? freezes(plan, run, lawChanges, SharesAtDeaths.NONE).frozen()
                        : Map.<CorporationId, FrozenShares>of();
        var step = new SharesAtFirstDeath(
                corporateTaxCalculator, sharesAtDeathCalculator, lawChanges, sharesAtDeathPolicy);
        var deaths = new LinkedHashMap<PersonId, SharesAtFirstDeath.Result>();
        for (var death : asked) {
            var day = events.getDeath(death.deceased());
            Year year = Year.from(day);
            var standing = given.getCorporations().stream()
                    .filter(c -> !Shareholders.closedBefore(
                                    events.findClosing(c.getId()).orElse(null), day)
                            && !events.dissolvedOn(c.getId(), day))
                    .toList();
            var accounts = run.accountsIn(year);
            var frozen = new LinkedHashMap<CorporationId, FrozenShares>();
            standing.forEach(c -> Optional.ofNullable(freezes.get(c.getId()))
                    .filter(f -> !f.year().isAfter(year))
                    .ifPresent(f -> frozen.put(
                            c.getId(),
                            f.on(c, shareholders, day)
                                    .atDeath(
                                            death.deceased(),
                                            day,
                                            Freezes.redemptionsThrough(run.freezeRedemptions(), c.getId(), year)))));
            step.of(SharesAtFirstDeath.Inputs.builder()
                            .death(death)
                            .corporations(shareholders.on(standing, day))
                            .frozen(frozen)
                            .events(events)
                            .year(run.corporationsIn(year))
                            .policies(policies.getOrDefault(year, List.of()))
                            .accounts(accounts)
                            .householdTax(householdTax)
                            .returnAmounts(SharesAtLastDeath.withSharesGains(
                                    householdTax.asReworked(year, accounts.returnAmounts()),
                                    Map.of(
                                            death.deceased(),
                                            booked.getOrDefault(death.deceased(), Money.ZERO)
                                                    .negate())))
                            .inflation(plan.market().indexation())
                            .windUpLosses(run.windUpLosses())
                            .receivedOnShares(receivedOnShares)
                            .build())
                    .filter(result -> !result.rows().isEmpty())
                    .ifPresent(result -> deaths.put(death.deceased(), result));
        }
        return deaths;
    }

    @Override
    public Result of(Inputs request) {
        var context = request.context();
        var plan = context.plan();
        var run = context.run();
        var freezes = request.freezes();
        var shareholders = request.shareholders();
        var associations = context.associations();
        var householdTax = context.householdTax();
        var lifeInsurance = context.lifeInsurance();
        var firstDeathSharesGains = request.firstDeathSharesGains();
        var realEstateGains = request.realEstateGains();
        var lawChanges = context.lawChanges();
        var sharesAtDeathPolicy = context.sharesAtDeathPolicy();
        var incomeYears = request.incomeYears();
        var before = request.before();
        var heldRedemptions = request.heldRedemptions();
        var estateDebtPayoffs = request.estateDebtPayoffs();
        var given = plan.request();
        var timeline = plan.timeline();
        var events = plan.events();
        var market = plan.market();
        var dependants = given.getDependants().stream().map(Dependant::getId).collect(toSet());
        var sharesBefore = new ArrayList<SharesAtLastDeath.Result>();
        if (before != null) {
            sharesBefore.add(before.shares());
            sharesBefore.addAll(before.earlierShares().values());
        }
        var sharesAtDeath = new SharesAtLastDeath(
                corporateTaxCalculator, sharesAtDeathCalculator, lawChanges, sharesAtDeathPolicy, sharesBefore);
        var policies = policiesAtDeaths(lifeInsurance, given, events);
        var deathBenefits = new LinkedHashMap<PersonId, Money>();
        incomeYears.forEach(y -> y.deathBenefits().forEach((deceased, benefit) -> {
            if (benefit.paidTo().isEmpty()) {
                deathBenefits.put(deceased, benefit.amount());
            }
        }));
        var fhsaToEstate = fhsaToEstate(run);
        var gifts = giftsByWill(plan, householdTax);
        var firstYears = firstYears(deathBenefits, fhsaToEstate, gifts);
        var windUpDay = Estates.corporationsWoundUp(given, timeline);
        var lastSameReturn = sameReturn(firstYears, events, windUpDay);
        var receivedOnShares = SharesAtLastDeath.ReceivedOnShares.builder()
                .entered(given.getCorporations())
                .shareholders(shareholders)
                .received(run.receivedOnSharesThroughDeaths())
                .excluded(given.getCorporations().stream()
                        .collect(toMap(
                                Corporation::getId,
                                c -> new PersonsExcludedDividends(
                                        c,
                                        associations,
                                        shareholders,
                                        events,
                                        timeline.startDate(),
                                        capitalPropertyRules.getSmallHoldingThreshold()))))
                .build();
        var shares = run.corporations().isEmpty()
                ? SharesAtLastDeath.Result.NONE
                : sharesAtDeath.of(SharesAtLastDeath.Inputs.builder()
                        .corporations(shareholders.on(given.getCorporations(), Years.lastDay(timeline.getLastYear())))
                        .frozen(FrozenShares.on(
                                freezes.frozen(),
                                given.getCorporations(),
                                shareholders,
                                Years.lastDay(timeline.getLastYear())))
                        .taxpayers(given.getTaxpayers())
                        .dependants(dependants)
                        .events(events)
                        .year(timeline.getLastYear())
                        .lastDeath(true)
                        .windUpDay(windUpDay)
                        .ranOn(run.windUpLosses().runTo(windUpDay, lifeInsurance.corporateClaimsAfterThePlan()))
                        .corporationsYear(run.corporations().getLast())
                        .policies(policies.getOrDefault(timeline.getLastYear(), List.of()))
                        .policiesAtTheWindUp(policiesAtTheWindUp(given, events, windUpDay))
                        .accounts(run.accounts().getLast())
                        .householdTax(householdTax)
                        // The year's returns as ProjectedPlan files them, the response's finalReturns read for them.
                        .returnAmounts(SharesAtLastDeath.withRealEstateGains(
                                householdTax.asReworked(
                                        timeline.getLastYear(),
                                        run.accounts().getLast().returnAmounts()),
                                realEstateGains.getOrDefault(timeline.getLastYear(), Map.of())))
                        .inflation(market.indexation())
                        .windUpLosses(run.windUpLosses())
                        .estatesFirstYears(lastSameReturn)
                        .pipeline(given.findPipeline()
                                .map(p -> SharesAtLastDeath.PipelinePlan.builder()
                                        .distributedOnWindingUp(p.getDistributedOnWindingUp())
                                        .outlaysAndExpenses(p.getOutlaysAndExpenses())
                                        .build())
                                .orElse(null))
                        .receivedOnShares(receivedOnShares)
                        .redemptions(SharesAtLastDeath.Redemptions.NONE)
                        .build());
        // An earlier death's shares with no one to inherit them are taxed then (s. 70(5)).
        var earlier = earlier(EarlierInputs.builder()
                .context(context)
                .freezes(freezes)
                .shareholders(shareholders)
                .sharesAtDeath(sharesAtDeath)
                .dependants(dependants)
                .policies(policies)
                .firstYears(firstYears)
                .receivedOnShares(receivedOnShares)
                .held(heldRedemptions)
                .asked(_ -> true)
                .build());
        var earlierShares = earlier.shares();
        var earlierSameReturn = earlier.sameReturn();
        var sharesReturns = sharesReturns(shares, lastSameReturn, earlierShares, earlierSameReturn);
        var sharesEstateReturnClaims =
                sharesEstateReturnClaims(shares, lastSameReturn, earlierShares, earlierSameReturn);
        return Result.builder()
                .freezes(freezes)
                .shares(shares)
                .earlierShares(earlierShares)
                .estates(Estates.of(Estates.Inputs.builder()
                        .taxpayers(given.getTaxpayers())
                        .events(events)
                        .years(run.accounts())
                        .shares(shares.shares())
                        .earlierShares(earlierShares)
                        .firstDeathSharesGains(firstDeathSharesGains)
                        .realEstateGains(realEstateGains)
                        .probateCalculator(probate)
                        .returns(estateReturns(plan, incomeYears, fhsaToEstate, sharesReturns, gifts))
                        .corporations(run.corporations())
                        .reworked(run.reworkedForEstatesLeft())
                        .afterRun(householdTax.estatesAfterRun())
                        .estateDebtPayoffs(estateDebtPayoffs)
                        .build()))
                .sharesEstateReturnClaims(sharesEstateReturnClaims)
                .build();
    }

    @Override
    public Money estateReturnDonationsClaimed(
            DatedPlan plan,
            PersonId deceased,
            IncomeProjector.EstateDeathBenefit deathBenefit,
            Money fhsaToEstate,
            Money donations,
            Money claimedByTheDeceased) {
        if (!donations.isGreaterThan(claimedByTheDeceased)) {
            return Money.ZERO;
        }
        return estateIncomeTax
                .calculate(EstateIncomeTaxRequests.graduatedRateEstate(
                        plan, deceased, deathBenefit, fhsaToEstate, donations, claimedByTheDeceased))
                .tax()
                .donationsClaimed();
    }

    /**
     * The earlier deaths' shares with no one to inherit them, taxed then (s. 70(5)), in the years {@code asked}: by
     * the year, the shares at death answer, and what the estates' first T3s have beside the wind-ups.
     */
    @Builder
    private record Earlier(
            Map<Year, SharesAtLastDeath.Result> shares,
            Map<Year, Map<PersonId, SharesAtDeathCalculator.Estate>> sameReturn) {
        Earlier {
            shares = Maps.copyOf(shares);
            sameReturn = Maps.copyOf(sameReturn);
        }
    }

    @Builder(toBuilder = true)
    private record EarlierInputs(
            RunContext context,
            Freezes.Result freezes,
            Shareholders shareholders,
            SharesAtLastDeath sharesAtDeath,

            @SharedMutable("transient internal parameter object read once by earlier")
            Set<PersonId> dependants,

            @SharedMutable("transient internal parameter object read once by earlier")
            Map<Year, List<SharesAtDeathCalculator.LifeInsurancePolicy>> policies,

            @SharedMutable("transient internal parameter object read once by earlier")
            Map<PersonId, SharesAtDeathCalculator.Estate> firstYears,

            SharesAtLastDeath.ReceivedOnShares receivedOnShares,

            @SharedMutable("transient internal parameter object read once by earlier")
            Map<CorporationId, HeldRedemption> held,

            Predicate<Year> asked) {
        private EarlierInputs {
            requireNonNull(context);
            requireNonNull(freezes);
            requireNonNull(shareholders);
            requireNonNull(sharesAtDeath);
            requireNonNull(dependants);
            requireNonNull(policies);
            requireNonNull(firstYears);
            requireNonNull(receivedOnShares);
            requireNonNull(held);
            requireNonNull(asked);
        }
    }

    private Earlier earlier(EarlierInputs request) {
        var context = request.context();
        var plan = context.plan();
        var run = context.run();
        var freezes = request.freezes();
        var shareholders = request.shareholders();
        var associations = context.associations();
        var sharesAtDeath = request.sharesAtDeath();
        var dependants = request.dependants();
        var policies = request.policies();
        var lifeInsurance = context.lifeInsurance();
        var householdTax = context.householdTax();
        var firstYears = request.firstYears();
        var receivedOnShares = request.receivedOnShares();
        var held = request.held();
        var asked = request.asked();
        var given = plan.request();
        var timeline = plan.timeline();
        var events = plan.events();
        var earlierShares = new LinkedHashMap<Year, SharesAtLastDeath.Result>();
        var earlierSameReturn = new LinkedHashMap<Year, Map<PersonId, SharesAtDeathCalculator.Estate>>();
        if (run.corporations().isEmpty()) {
            return Earlier.builder()
                    .shares(earlierShares)
                    .sameReturn(earlierSameReturn)
                    .build();
        }
        for (var y : timeline.years()
                .filter(y -> y.isBefore(timeline.getLastYear()) && asked.test(y))
                .toList()) {
            // Wound up, or redeemed, the day after the year ends: on the first year's T3 only where that's in the
            // first year.
            LocalDate after = Years.lastDay(y).plusDays(1);
            var sameReturn = sameReturn(firstYears, events, after);
            var atDeath = refusingRedemptions(
                    plan,
                    () -> sharesAtDeath.of(SharesAtLastDeath.Inputs.builder()
                            .corporations(shareholders.on(given.getCorporations(), Years.lastDay(y)))
                            .frozen(FrozenShares.on(
                                    freezes.frozen(), given.getCorporations(), shareholders, Years.lastDay(y)))
                            .taxpayers(given.getTaxpayers())
                            .dependants(dependants)
                            .events(events)
                            .year(y)
                            .lastDeath(false)
                            .windUpDay(after)
                            .ranOn(List.of())
                            .corporationsYear(run.corporationsIn(y))
                            .policies(policies.getOrDefault(y, List.of()))
                            .policiesAtTheWindUp(policiesAtTheWindUp(given, events, after))
                            .accounts(run.accountsIn(y))
                            .householdTax(householdTax)
                            .returnAmounts(
                                    householdTax.asReworked(y, run.accountsIn(y).returnAmounts()))
                            .inflation(plan.market().indexation())
                            .windUpLosses(run.windUpLosses())
                            .estatesFirstYears(sameReturn)
                            .receivedOnShares(receivedOnShares)
                            .redemptions(redemptions(plan, y, associations, after, held))
                            .build()));
            if (!atDeath.shares().isEmpty()) {
                atDeath = atDeath.toBuilder()
                        .estatesPolicies(estatesPolicies(atDeath, lifeInsurance, given, after, timeline.getLastYear()))
                        .build();
                earlierShares.put(y, atDeath);
                earlierSameReturn.put(y, sameReturn);
            }
        }
        return Earlier.builder()
                .shares(earlierShares)
                .sameReturn(earlierSameReturn)
                .build();
    }

    /**
     * The shares at death as {@code asked}, a redemption the calculator refuses on the run's figures the plan's error on
     * its corporation (SharesAtLastDeath.RedemptionRefused): the law forbids the payment, and the plan has no other way
     * out for the estate.
     */
    private static SharesAtLastDeath.Result refusingRedemptions(
            DatedPlan plan, Supplier<SharesAtLastDeath.Result> asked) {
        try {
            return asked.get();
        } catch (SharesAtLastDeath.RedemptionRefused refused) {
            var corporations = plan.request().getCorporations();
            var errors = new ArrayList<ValidationError>();
            for (int k = 0; k < corporations.size(); k++) {
                var c = corporations.get(k);
                var reason = refused.reasons().get(c.getId());
                if (reason != null) {
                    var redemption = plan.events().findRedemption(c.getId()).orElseThrow();
                    errors.add(ValidationError.of(
                            "corporations[" + k + "]",
                            c.displayName() + " can't redeem "
                                    + plan.request()
                                            .getPerson(redemption.deceased())
                                            .displayName()
                                    + "'s estate's shares on " + redemption.day() + ", as the run has it then: "
                                    + reason));
                }
            }
            throw new InvalidRequestException(errors);
        }
    }

    /**
     * The year's earlier estates' redemptions of the corporations they hold part of, on {@code day} (EarlierEstates):
     * the elections left to the policy (the corporation's s. 83(2) and s. 89(14), the representative's way) but where
     * {@code held} holds them, and whether the estate is affiliated with the corporation immediately after, by the
     * holders left on the day (Affiliations.estateAffiliatedAfterRedemption).
     */
    private static SharesAtLastDeath.Redemptions redemptions(
            DatedPlan plan,
            Year year,
            Associations associations,
            LocalDate day,
            Map<CorporationId, HeldRedemption> held) {
        var events = plan.events();
        var redemptions = new LinkedHashMap<CorporationId, SharesAtDeathCalculator.Redemption>();
        var ways = new LinkedHashMap<PersonId, SharesAtDeath.Way>();
        for (var c : plan.request().getCorporations()) {
            events.findRedemption(c.getId())
                    .filter(r -> r.day().equals(day)
                            && Year.from(events.getDeath(r.deceased())).equals(year))
                    .ifPresent(r -> {
                        var redemption = SharesAtDeathCalculator.Redemption.builder()
                                .date(day)
                                .affiliatedImmediatelyAfter(Affiliations.estateAffiliatedAfterRedemption(
                                        r.deceased(), c.getId(), day, associations, events));
                        var choices = held.get(c.getId());
                        if (choices != null) {
                            redemption
                                    .subsection83_2Elected(false)
                                    .eligibleDividendDesignated(choices.eligibleDividendDesignated());
                            ways.put(r.deceased(), choices.way());
                        }
                        redemptions.put(c.getId(), redemption.build());
                    });
        }
        return SharesAtLastDeath.Redemptions.builder()
                .byCorporation(redemptions)
                .ways(ways)
                .build();
    }

    @Override
    public Map<Year, SharesAtLastDeath.Result> earlierRedemptions(
            RunContext context,
            List<IncomeYear> incomeYears,
            SharesAtDeaths atDeaths,
            Map<TrustId, Map<PersonId, Map<CorporationId, Money>>> distributedCosts,
            Map<CorporationId, HeldRedemption> held) {
        var plan = context.plan();
        var run = context.run();
        var associations = context.associations();
        var householdTax = context.householdTax();
        var lifeInsurance = context.lifeInsurance();
        var lawChanges = context.lawChanges();
        var sharesAtDeathPolicy = context.sharesAtDeathPolicy();
        var given = plan.request();
        var events = plan.events();
        var years = new HashSet<Year>();
        given.getCorporations()
                .forEach(c -> events.findRedemption(c.getId())
                        .ifPresent(r -> years.add(Year.from(events.getDeath(r.deceased())))));
        if (years.isEmpty() || run.corporations().isEmpty()) {
            return Map.of();
        }
        var shareholders = Shareholders.of(given.getTrusts(), given.getCorporations(), events, atDeaths)
                .withCosts(distributedCosts);
        var deathBenefits = new LinkedHashMap<PersonId, Money>();
        incomeYears.forEach(y -> y.deathBenefits().forEach((deceased, benefit) -> {
            if (benefit.paidTo().isEmpty()) {
                deathBenefits.put(deceased, benefit.amount());
            }
        }));
        var receivedOnShares = SharesAtLastDeath.ReceivedOnShares.builder()
                .entered(given.getCorporations())
                .shareholders(shareholders)
                .received(run.receivedOnSharesThroughDeaths())
                .excluded(given.getCorporations().stream()
                        .collect(toMap(
                                Corporation::getId,
                                c -> new PersonsExcludedDividends(
                                        c,
                                        associations,
                                        shareholders,
                                        events,
                                        plan.timeline().startDate(),
                                        capitalPropertyRules.getSmallHoldingThreshold()))))
                .build();
        return earlier(EarlierInputs.builder()
                        .context(context)
                        .freezes(freezes(plan, run, lawChanges, atDeaths))
                        .shareholders(shareholders)
                        .sharesAtDeath(new SharesAtLastDeath(
                                corporateTaxCalculator,
                                sharesAtDeathCalculator,
                                lawChanges,
                                sharesAtDeathPolicy,
                                List.of()))
                        .dependants(given.getDependants().stream()
                                .map(Dependant::getId)
                                .collect(toSet()))
                        .policies(policiesAtDeaths(lifeInsurance, given, events))
                        .firstYears(firstYears(deathBenefits, fhsaToEstate(run), giftsByWill(plan, householdTax)))
                        .receivedOnShares(receivedOnShares)
                        .held(held)
                        .asked(years::contains)
                        .build())
                .shares();
    }

    /**
     * What the estates' first T3s have on the same T3 as the wind-up's dividends (the CPP death benefit, the will's
     * gifts): those of the estates whose first taxation year, which they're in (estateReturns), holds the wind-up day; a
     * later year's T3 has the dividends alone.
     */
    static <V> Map<PersonId, V> sameReturn(Map<PersonId, V> firstYears, LifeEvents events, LocalDate windUpDay) {
        var same = new LinkedHashMap<PersonId, V>();
        firstYears.forEach((deceased, firstYear) -> {
            if (!windUpDay.isAfter(
                    EstateTaxationYears.from(events.getDeath(deceased)).firstEnds())) {
                same.put(deceased, firstYear);
            }
        });
        return same;
    }

    private static Map<PersonId, Money> fhsaToEstate(PlanRun run) {
        var fhsa = new LinkedHashMap<PersonId, Money>();
        run.accounts()
                .forEach(y -> y.fhsaToEstate().forEach((deceased, amount) -> {
                    if (amount.isPositive()) {
                        fhsa.merge(deceased, amount, Money::plus);
                    }
                }));
        return fhsa;
    }

    /**
     * By the deceased, what their estate's first T3 has besides a wind-up's dividends, where it has any: the CPP death
     * benefit it keeps (none paid on, {@code deathBenefits}) and any FHSA distributed to the estate ({@code
     * fhsaToEstate}, ITA s. 146.6(14)), both on T3 line 12 as other income; and the will's gifts to charities, its
     * donations, of which the year before deducted claimedInYearBefore (s. 118.1(1) "total charitable gifts" (c)(i)(C),
     * (c)(ii)): what the final return deducts of the rest, its estateGifts, is each way's own, the calculator's, as is
     * the T3's claim.
     */
    private static Map<PersonId, SharesAtDeathCalculator.Estate> firstYears(
            Map<PersonId, Money> deathBenefits, Map<PersonId, Money> fhsaToEstate, Map<PersonId, GiftsByWill> gifts) {
        var otherIncome = new LinkedHashMap<>(deathBenefits);
        fhsaToEstate.forEach((deceased, amount) -> otherIncome.merge(deceased, amount, Money::plus));
        var firstYears = new LinkedHashMap<PersonId, SharesAtDeathCalculator.Estate>();
        otherIncome.forEach((deceased, amount) -> firstYears.put(
                deceased,
                SharesAtDeathCalculator.Estate.builder()
                        .deceasedId(deceased)
                        .otherIncome(amount)
                        .build()));
        gifts.forEach((deceased, given) -> firstYears.put(
                deceased,
                firstYears
                        .getOrDefault(
                                deceased,
                                SharesAtDeathCalculator.Estate.builder()
                                        .deceasedId(deceased)
                                        .build())
                        .toBuilder()
                        .donations(given.donations())
                        .donationsClaimedInYearBefore(given.claimedInYearBefore())
                        .build()));
        return firstYears;
    }

    /**
     * A will's gifts to charities (Taxpayer.charitableGiftsByWill at the death), the estate's (s. 118.1(5)), and of
     * them what the deceased's returns, as last assessed, deducted (s. 118.1(1) "total charitable gifts" (c)(i)(C)).
     *
     * @param claimedInYearBefore  the year before's, carried back to it from the final return
     * @param claimedByTheDeceased the year before's and the final return's: its estateGifts less what its response
     *     carries forward of them
     */
    @Builder(toBuilder = true)
    private record GiftsByWill(Money donations, Money claimedInYearBefore, Money claimedByTheDeceased) {
        GiftsByWill {
            requireNonNull(donations);
            requireNonNull(claimedInYearBefore);
            requireNonNull(claimedByTheDeceased);
        }
    }

    /** By the deceased in the plan, their will's gifts to charities, where they give any. */
    private static Map<PersonId, GiftsByWill> giftsByWill(DatedPlan plan, HouseholdTax householdTax) {
        var gifts = new LinkedHashMap<PersonId, GiftsByWill>();
        plan.charitableGiftsByWill().forEach((deceased, given) -> {
            var year = Year.from(plan.events().getDeath(deceased));
            Money yearBefore = householdTax.estateGiftsClaimedInYearBefore(deceased, year);
            gifts.put(
                    deceased,
                    GiftsByWill.builder()
                            .donations(given)
                            .claimedInYearBefore(yearBefore)
                            .claimedByTheDeceased(yearBefore.plus(householdTax.estateGiftsDeducted(deceased, year)))
                            .build());
        });
        return gifts;
    }

    /**
     * By the deceased, the T3 the shares at death calculator filed for the way taken where the estate's first T3's CPP
     * death benefit or gifts are on it with the wind-up's dividends (each death year's sameReturn: the estates it sent).
     */
    private static Map<PersonId, GraduatedRateEstateTax> sharesReturns(
            SharesAtLastDeath.Result last,
            Map<PersonId, SharesAtDeathCalculator.Estate> lastSameReturn,
            Map<Year, SharesAtLastDeath.Result> earlier,
            Map<Year, Map<PersonId, SharesAtDeathCalculator.Estate>> earlierSameReturn) {
        var returns = new LinkedHashMap<PersonId, GraduatedRateEstateTax>();
        earlier.forEach((year, result) -> onTheSameReturn(result, getRequired(earlierSameReturn, year), returns));
        onTheSameReturn(last, lastSameReturn, returns);
        return returns;
    }

    private static void onTheSameReturn(
            SharesAtLastDeath.Result result,
            Map<PersonId, SharesAtDeathCalculator.Estate> sameReturn,
            Map<PersonId, GraduatedRateEstateTax> returns) {
        result.shares().forEach((deceased, held) -> {
            var filed = held.estateReturn();
            if (filed != null && sameReturn.containsKey(deceased)) {
                returns.put(deceased, filed);
            }
        });
    }

    private static Map<PersonId, SharesEstateReturn> sharesEstateReturnClaims(
            SharesAtLastDeath.Result last,
            Map<PersonId, SharesAtDeathCalculator.Estate> lastSameReturn,
            Map<Year, SharesAtLastDeath.Result> earlier,
            Map<Year, Map<PersonId, SharesAtDeathCalculator.Estate>> earlierSameReturn) {
        var claims = new LinkedHashMap<PersonId, SharesEstateReturn>();
        earlier.forEach((year, result) ->
                collectSharesEstateReturnClaims(result, getRequired(earlierSameReturn, year), claims));
        collectSharesEstateReturnClaims(last, lastSameReturn, claims);
        return claims;
    }

    private static void collectSharesEstateReturnClaims(
            SharesAtLastDeath.Result result,
            Map<PersonId, SharesAtDeathCalculator.Estate> sameReturn,
            Map<PersonId, SharesEstateReturn> claims) {
        var finalReturns = result.finalReturns();
        var answer = result.answer();
        result.shares().forEach((deceased, held) -> {
            var filed = held.estateReturn();
            if (filed == null || !sameReturn.containsKey(deceased)) {
                return;
            }
            var finalPerson =
                    finalReturns == null ? null : finalReturns.people().get(deceased);
            var finalTax = finalPerson == null ? null : finalPerson.tax();
            Money finalGifts = finalTax == null
                    ? Money.ZERO
                    : finalTax.findAllowableDonations().orElse(Money.ZERO);
            PersonalTaxRequest.RightsOrThingsReturn rightsOrThingsReturn = null;
            PersonalTaxRequest.SeparateReturnClaims finalReturnClaims = null;
            if (answer != null) {
                var deceasedAnswer = answer.deceased().get(deceased);
                if (deceasedAnswer != null) {
                    var personElections =
                            deceasedAnswer.outcome(deceasedAnswer.way()).finalReturnElections().getPeople().stream()
                                    .filter(p -> p.getId().equals(deceased))
                                    .findFirst();
                    if (personElections.isPresent()) {
                        rightsOrThingsReturn =
                                personElections.get().findRightsOrThingsReturn().orElse(null);
                        finalReturnClaims =
                                personElections.get().findFinalReturnClaims().orElse(null);
                    }
                }
            }
            if (finalTax != null && rightsOrThingsReturn != null) {
                if (finalTax.rightsOrThingsTax() != null) {
                    var separateClaims = rightsOrThingsReturn
                            .findClaims()
                            .orElseGet(() -> PersonalTaxRequest.SeparateReturnClaims.builder()
                                    .build());
                    rightsOrThingsReturn = rightsOrThingsReturn.toBuilder()
                            .elected(true)
                            .claims(separateClaims.toBuilder()
                                    .giftsClaimed(finalTax.findRightsOrThingsDonations()
                                            .orElse(Money.ZERO))
                                    .build())
                            .build();
                } else {
                    rightsOrThingsReturn = rightsOrThingsReturn.toBuilder()
                            .elected(false)
                            .claims(null)
                            .build();
                    finalReturnClaims = null;
                }
            }
            claims.put(
                    deceased,
                    SharesEstateReturn.builder()
                            .donationsClaimed(filed.donationsClaimed())
                            .finalReturnGiftsClaimed(finalGifts)
                            .rightsOrThingsReturn(rightsOrThingsReturn)
                            .finalReturnClaims(finalReturnClaims)
                            .build());
        });
    }

    /**
     * Each estate paid the deceased's CPP death benefit (IncomeYear's deathBenefits), or given their will's gifts to
     * charities: its T3 for its first taxation year, the benefit its other income (ITA s. 56(1)(a.1)), less what it pays
     * on to its heirs (s. 104(6)(b)), and the gifts its donations, less what the deceased's final return and the year
     * before deducted of them (s. 118.1(1) "total charitable gifts" (c)(i)(C), (c)(ii)); where the shares' wind-up
     * dividends are on the same T3, the shares at death calculator's ({@code sharesReturns}), not filed again: one
     * return, its tax taken off once, the gifts on it (docs/model/estates.md).
     */
    private Map<PersonId, Estates.EstateReturn> estateReturns(
            DatedPlan plan,
            List<IncomeYear> incomeYears,
            Map<PersonId, Money> fhsaToEstate,
            Map<PersonId, GraduatedRateEstateTax> sharesReturns,
            Map<PersonId, GiftsByWill> gifts) {
        var benefits = new LinkedHashMap<PersonId, IncomeProjector.EstateDeathBenefit>();
        incomeYears.forEach(year -> benefits.putAll(year.deathBenefits()));
        var returns = new LinkedHashMap<PersonId, Estates.EstateReturn>();
        for (var person : plan.timeline().people()) {
            var deceased = person.getId();
            Money fhsa = fhsaToEstate.getOrDefault(deceased, Money.ZERO);
            if (!benefits.containsKey(deceased) && !fhsa.isPositive() && !gifts.containsKey(deceased)) {
                continue;
            }
            var benefit = benefits.getOrDefault(deceased, NO_DEATH_BENEFIT);
            var given = gifts.getOrDefault(deceased, NO_GIFTS);
            var withShares = sharesReturns.get(deceased);
            GraduatedRateEstateTax tax;
            if (withShares != null) {
                tax = withWarnings(withShares, withShares.warnings(), deceased);
            } else {
                var calculated = estateIncomeTax.calculate(EstateIncomeTaxRequests.graduatedRateEstate(
                        plan, deceased, benefit, fhsa, given.donations(), given.claimedByTheDeceased()));
                tax = withWarnings(calculated.tax(), calculated.warnings(), deceased);
            }
            returns.put(
                    deceased,
                    Estates.EstateReturn.builder()
                            .cppDeathBenefit(benefit.amount())
                            .paidOn(benefit.amount().minus(benefit.kept()))
                            .charitableGiftsByWill(given.donations())
                            .tax(tax)
                            .withShares(withShares != null)
                            .build());
        }
        return returns;
    }

    private static GraduatedRateEstateTax withWarnings(
            GraduatedRateEstateTax tax, List<Warning> warnings, PersonId deceased) {
        if (warnings.isEmpty()) {
            return tax;
        }
        var tagged = warnings.stream()
                .map(w -> w.about().isEmpty()
                        ? w.toBuilder().about(List.of(deceased)).build()
                        : w)
                .toList();
        return tax.toBuilder().warnings(tagged).build();
    }

    private static final GiftsByWill NO_GIFTS = GiftsByWill.builder()
            .donations(Money.ZERO)
            .claimedInYearBefore(Money.ZERO)
            .claimedByTheDeceased(Money.ZERO)
            .build();

    private static final IncomeProjector.EstateDeathBenefit NO_DEATH_BENEFIT =
            IncomeProjector.EstateDeathBenefit.builder()
                    .amount(Money.ZERO)
                    .paidTo(Map.of())
                    .build();

    /**
     * By deceased, by year (what's paid after the plan's last year in it), what the policies in force their estate
     * took in kind on its wind-up of their corporations (owner TrustId.estateOf from that day, LifeInsuranceProjector)
     * bring it later in the plan: a claim payable to it, less the policy's value at the wind-up, counted in what the
     * wind-up paid (s. 84(2)), and the premiums it pays. A policy surrendered on a subsidiary's winding-up into its
     * parent isn't the estate's. A claim on a policy someone else owns payable to one of them is whom the province's
     * insurance law pays with no beneficiary left (LifeInsuranceProjector): the estate's in full where the deceased
     * owned the policy and died before its insured, the premiums from the death the estate's too.
     */
    private static Map<PersonId, Map<Year, Money>> estatesPolicies(
            SharesAtLastDeath.Result atDeath,
            LifeInsuranceFlows lifeInsurance,
            ProjectionRequest plan,
            LocalDate windUp,
            Year last) {
        var byId = new HashMap<PolicyId, LifeInsurancePolicy>();
        plan.getLifeInsurance().forEach(p -> byId.put(p.getId(), p));
        var taken = new LinkedHashMap<PersonId, Map<Year, Money>>();
        for (var deceased : atDeath.shares().keySet()) {
            var estate = TrustId.estateOf(deceased);
            var brought = new TreeMap<Year, Money>();
            for (var event : lifeInsurance.events()) {
                var policy = getRequired(byId, event.policyId());
                Year year = Year.from(event.date()).isAfter(last) ? last : Year.from(event.date());
                boolean inKind = policy.getOwnerId()
                        .findCorporation()
                        .filter(atDeath.inKindToHolders()::contains)
                        .isPresent();
                if (!inKind) {
                    // The deceased's own policy, the estate's from the death: the premiums it pays, and a claim the
                    // province's insurance law pays it as the owner's personal representative.
                    switch (event) {
                        case LifeInsuranceProjector.PolicyEvent.Premium p -> {
                            if (p.ownerId().equals(estate)) {
                                brought.merge(year, p.amount().negate(), Money::plus);
                            }
                        }
                        case LifeInsuranceProjector.PolicyEvent.DeathBenefit b -> {
                            if (b.beneficiaryId().equals(estate)) {
                                brought.merge(year, b.amount(), Money::plus);
                            }
                        }
                        case LifeInsuranceProjector.PolicyEvent.OwnerDisposition _ -> {}
                    }
                    continue;
                }
                switch (event) {
                    case LifeInsuranceProjector.PolicyEvent.Premium p -> {
                        if (p.ownerId().equals(estate)) {
                            brought.merge(year, p.amount().negate(), Money::plus);
                        }
                    }
                    case LifeInsuranceProjector.PolicyEvent.DeathBenefit b -> {
                        if (b.ownerId().equals(estate)) {
                            Money claim = b.beneficiaryId().equals(estate) ? b.amount() : Money.ZERO;
                            brought.merge(year, claim.minus(policy.valueOn(windUp)), Money::plus);
                        }
                    }
                    case LifeInsuranceProjector.PolicyEvent.OwnerDisposition _ -> {}
                }
            }
            taken.put(deceased, brought);
        }
        return taken;
    }

    /**
     * Each corporation's plan policies still in force on the estate's wind-up day (their insured alive, its coverage
     * not ended), at their figures that day: its cash surrender value and adjusted cost basis then, and its fair market
     * value, the plan policy's, never below that cash surrender value (s. 148(9) "value"); the wind-up disposes of
     * them (s. 148(7), 84(2)(a); s. 88(1)(a)(iii) to a parent).
     */
    private static Map<CorporationId, List<WindUpYear.LifeInsurancePolicy>> policiesAtTheWindUp(
            ProjectionRequest plan, LifeEvents events, LocalDate windUpDay) {
        var held = new LinkedHashMap<CorporationId, List<WindUpYear.LifeInsurancePolicy>>();
        for (var policy : plan.getLifeInsurance()) {
            var owner =
                    events.corporationOwnerOn(policy.getOwnerId(), windUpDay).findCorporation();
            if (owner.isEmpty() || !policy.inForceOn(windUpDay, events.getDeath(policy.getInsuredId()))) {
                continue;
            }
            Money cashSurrenderValue = policy.cashSurrenderValueOn(windUpDay);
            Money value = policy.valueOn(windUpDay);
            held.computeIfAbsent(owner.get(), _ -> new ArrayList<>())
                    .add(WindUpYear.LifeInsurancePolicy.builder()
                            .cashSurrenderValue(cashSurrenderValue)
                            .adjustedCostBasis(policy.adjustedCostBaseOn(windUpDay))
                            .fairMarketValue(value.equals(cashSurrenderValue) ? null : value)
                            .build());
        }
        return held;
    }

    /**
     * Each closing corporation's plan policies still in force on its closing day (their insured alive, its coverage
     * not ended), at their figures that day: passed to {@code windUp.lifeInsurancePolicies} (s. 88(1)(a)(iii), (c) to
     * its sole corporate parent).
     */
    static Map<CorporationId, List<WindUpYear.LifeInsurancePolicy>> policiesAtClosings(
            ProjectionRequest plan, LifeEvents events) {
        var held = new LinkedHashMap<CorporationId, List<WindUpYear.LifeInsurancePolicy>>();
        for (var c : plan.getCorporations()) {
            var closing = events.findClosing(c.getId());
            if (closing.isEmpty()) {
                continue;
            }
            LocalDate day = closing.get();
            for (var policy : plan.getLifeInsurance()) {
                var owner = events.corporationOwnerOn(policy.getOwnerId(), day).findCorporation();
                if (owner.filter(c.getId()::equals).isEmpty()
                        || !policy.inForceOn(day, events.getDeath(policy.getInsuredId()))) {
                    continue;
                }
                Money csv = policy.cashSurrenderValueOn(day);
                Money value = policy.valueOn(day);
                held.computeIfAbsent(c.getId(), _ -> new ArrayList<>())
                        .add(WindUpYear.LifeInsurancePolicy.builder()
                                .cashSurrenderValue(csv)
                                .adjustedCostBasis(policy.adjustedCostBaseOn(day))
                                .fairMarketValue(value.equals(csv) ? null : value)
                                .build());
            }
        }
        return held;
    }

    /**
     * By the year of the deaths, the corporations' policies the shares at death calculator values the shares with
     * immediately before them (ITA s. 70(5), (5.3)): each on one of the year's deceased, naming its claim's Schedule 89
     * row in its corporation's year (the policy's id, CorporateBookedFlows) where it's paid in the year; and each on
     * another individual in force then, at its cash surrender value immediately before the year's first death: the
     * corporation holds the policy once, however many of its holders die in the year. Each names the year's deceased
     * its insured didn't deal at arm's length with at their death or when it was issued (s. 251(1)(a), (2)(a)), and
     * carries its fair market value (s. 70(5)(a)), the plan policy's, else its cash surrender value (a convention, the
     * owner's): the request keeps it only where s. 70(5.3) doesn't reach the policy for one of its holdings' deceased
     * (SharesAtLastDeath).
     */
    private static Map<Year, List<SharesAtDeathCalculator.LifeInsurancePolicy>> policiesAtDeaths(
            LifeInsuranceFlows lifeInsurance, ProjectionRequest plan, LifeEvents events) {
        var values = new HashMap<Year, List<SharesAtDeathCalculator.LifeInsurancePolicy>>();
        var byId = new HashMap<PolicyId, LifeInsurancePolicy>();
        plan.getLifeInsurance().forEach(p -> byId.put(p.getId(), p));
        var deaths = plan.getTaxpayers().stream()
                .map(Taxpayer::getId)
                .sorted(comparing(events::getDeath))
                .toList();
        // The insured whose final return the request carries: a taxpayer (an insured not one gives their death).
        var taxpayers = Set.copyOf(deaths);
        for (var event : lifeInsurance.events()) {
            switch (event) {
                case LifeInsuranceProjector.PolicyEvent.DeathBenefit b ->
                    b.ownerId().findCorporation().ifPresent(owner -> {
                        var policy = getRequired(byId, b.policyId());
                        var insured = policy.getInsuredId();
                        Year year = Year.from(b.death());
                        boolean paidThen = Year.from(b.date()).equals(year)
                                && b.beneficiaryId().equals(owner);
                        var related = deaths.stream()
                                .filter(d -> !d.equals(insured)
                                        && Year.from(events.getDeath(d)).equals(year))
                                .filter(d -> events.isRelatedOn(d, insured, events.getDeath(d))
                                        || events.isRelatedOn(d, insured, policy.getStartDate()))
                                .toList();
                        values.computeIfAbsent(year, _ -> new ArrayList<>())
                                .add(SharesAtDeathCalculator.LifeInsurancePolicy.builder()
                                        .corporationId(owner)
                                        .insuredId(insured)
                                        .cashSurrenderValue(b.cashSurrenderValue())
                                        .adjustedCostBasis(b.adjustedCostBasis())
                                        .lifeInsuranceId(paidThen ? b.policyId() : null)
                                        .insuredDateOfDeath(paidThen && !taxpayers.contains(insured) ? b.death() : null)
                                        .notAtArmsLengthWith(related)
                                        // Worth at least what its surrender pays then (s. 148(9) "value").
                                        .fairMarketValue(policy.findFairMarketValue()
                                                .orElse(b.cashSurrenderValue())
                                                .max(b.cashSurrenderValue()))
                                        .build());
                    });
                case LifeInsuranceProjector.PolicyEvent.Premium _,
                        LifeInsuranceProjector.PolicyEvent.OwnerDisposition _ -> {}
            }
        }
        for (var policy : plan.getLifeInsurance()) {
            var owner = policy.getOwnerId().findCorporation();
            if (owner.isEmpty()) {
                continue;
            }
            var insured = policy.getInsuredId();
            Year insuredDies = Year.from(events.getDeath(insured));
            // Each year's deceased, in order of death: the policy as it stood at the first's.
            var died = new LinkedHashMap<Year, List<PersonId>>();
            deaths.stream()
                    .filter(deceased -> !deceased.equals(insured)
                            && Year.from(events.getDeath(deceased)).isBefore(insuredDies))
                    .forEach(deceased -> died.computeIfAbsent(
                                    Year.from(events.getDeath(deceased)), _ -> new ArrayList<>())
                            .add(deceased));
            died.forEach((year, deceased) -> {
                LocalDate death = events.getDeath(deceased.getFirst());
                // Only a policy in force then is among what the corporation holds (issued by then, not lapsed).
                if (!policy.inForceOn(death, events.getDeath(insured))) {
                    return;
                }
                var kin = deceased.stream()
                        .filter(d -> events.isRelatedOn(d, insured, events.getDeath(d))
                                || events.isRelatedOn(d, insured, policy.getStartDate()))
                        .toList();
                Money value = policy.cashSurrenderValueOn(death);
                // Worth at least what its surrender pays then (s. 148(9) "value").
                Money fairMarketValue =
                        policy.findFairMarketValue().orElse(value).max(value);
                // Each in force, of whatever value: its basis is its cost amount where it passes to a parent in kind
                // (s. 88(1)(a)(iii), (d)(i)).
                values.computeIfAbsent(year, _ -> new ArrayList<>())
                        .add(SharesAtDeathCalculator.LifeInsurancePolicy.builder()
                                .corporationId(owner.get())
                                .insuredId(insured)
                                .cashSurrenderValue(value)
                                .adjustedCostBasis(policy.adjustedCostBaseOn(death))
                                .notAtArmsLengthWith(kin)
                                .fairMarketValue(fairMarketValue)
                                .build());
            });
        }
        return values;
    }
}
