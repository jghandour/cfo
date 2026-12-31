package com.jagsits.financial.app;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.personal.attribution.PropertyIncome;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.attribution.SpousalAttributionNormalizer;
import com.jagsits.financial.personal.attribution.SpousalAttributionRequest;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.PlanNormalizer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.trust.Contribution;
import com.jagsits.financial.planning.trust.GiftContribution;
import com.jagsits.financial.planning.trust.LoanContribution;
import com.jagsits.financial.planning.trust.Trust;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.json.JsonMapper;

/**
 * The projection's own spousal attribution requests through a trust (ContributionTerms, ContributedProperty,
 * TrustAttributions) are ones the calculator's endpoint takes, and the plan's facts. Each trust's contributions are
 * asked once, in order, on their terms: a gift's s. 75(2) conditions (its contributor a capital beneficiary,
 * (a)(i); contributorDetermines, (a)(ii) and (b)), a loan's rate, the prescribed rate on its day, its arm's length rate
 * its own where the plan says so, interestPaid and mainReasons, a loan never on s. 75(2)'s conditions; then each
 * transferor of an account's holdings, once, on (a)(i)'s condition alone. A request of
 * s. 75(2)'s income or loss asks of a trust's gifts on those conditions with a contributor in the plan, on the same
 * terms, each part with the same split income and the gifts' shares of it at most the whole; each gift's share, of a
 * payer's shares bought by gifts alone before the year, nil or its amount over them, and the contributor existing and resident on
 * every part of a year they're resident throughout and don't die in. A request of s. 75(2)'s income from an account's
 * holdings given a trust asks of one transferor's on those conditions, a part each kind of the year's income; one of
 * its gains or losses from disposing of them, of one such transferor's alone, one gain or loss.
 */
final class SpousalAttributionRequestsChecks implements WithAssertions {

    @Autowired
    PlanNormalizer plans;

    @Autowired
    SpousalAttributionNormalizer normalizer;

    @Autowired
    Undated<PrescribedRates> prescribedRates;

    final JsonMapper json = Json.mapper();

    @NullMarked
    @TestConfiguration(proxyBeanMethods = false)
    static class Recording {

        @Bean
        static BeanPostProcessor recordingSpousalAttribution() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (!(bean instanceof SpousalAttributionCalculator)) {
                        return bean;
                    }
                    return Proxy.newProxyInstance(
                            bean.getClass().getClassLoader(),
                            new Class<?>[] {SpousalAttributionCalculator.class},
                            (_, m, args) -> {
                                if (m.getName().equals("calculate")) {
                                    RecordedCalls.add(args[0]);
                                }
                                try {
                                    return m.invoke(bean, args);
                                } catch (InvocationTargetException e) {
                                    throw e.getCause();
                                }
                            });
                }
            };
        }
    }

    void theProjectionAsksThePlansFacts(PlanCase plan) {
        var entered = plan.request();
        if (entered.getTrusts().stream()
                .allMatch(
                        t -> t.getContributions().isEmpty() && t.getTransfers().isEmpty())) {
            return;
        }
        var request = plans.normalize(entered).value();
        var differences = new ArrayList<String>();
        var terms = new ArrayList<List<SpousalAttributionRequest.Contributed>>();
        var held = new ArrayList<List<SpousalAttributionRequest.Contributed>>();
        var heldGifts = new ArrayList<HeldGifts>();
        for (var trust : request.getTrusts()) {
            if (trust.getContributions().isEmpty() && trust.getTransfers().isEmpty()) {
                continue;
            }
            terms.add(Stream.concat(
                            trust.getContributions().stream().map(c -> terms(trust, c)), transferred(trust, request))
                    .toList());
            var gifts = trust.getContributions().stream()
                    .filter(c -> c instanceof GiftContribution
                            && c.findContributorId().isPresent()
                            && (terms(trust, c).isMayRevert() || terms(trust, c).isIndividualDetermines()))
                    .toList();
            if (!gifts.isEmpty()) {
                held.add(gifts.stream().map(c -> terms(trust, c)).toList());
                heldGifts.add(new HeldGifts(trust, gifts));
            }
        }
        var askedTerms = new HashSet<List<SpousalAttributionRequest.Contributed>>();
        var lastWithDividends = new LinkedHashMap<Year, List<SpousalAttributionRequest.Contributed>>();
        for (var asked : plan.recorded(SpousalAttributionRequest.class)) {
            try {
                var normalized = normalizer.normalize(asked);
                var sent = normalizer.normalize(
                        json.readValue(json.writeValueAsString(asked), SpousalAttributionRequest.class));
                if (!sent.equals(normalized)) {
                    differences.add("changed across JSON: " + asked + " -> " + sent);
                }
            } catch (RuntimeException e) {
                differences.add("not taken: " + e.getMessage() + " " + asked);
            }
            var trust = asked.findTrust();
            if (trust.isEmpty()) {
                continue;
            }
            // What the property is, not what it's called: the calculator's key for it isn't a term.
            var property = trust.get().getLentOrTransferredProperty().stream()
                    .map(p -> p.withProperty("-"))
                    .toList();
            if (property.stream()
                    .anyMatch(p -> !p.getEligibleDividendsReceived().isEmpty()
                            || !p.getNonEligibleDividendsReceived().isEmpty()
                            || p.getEligibleDividendsNotDesignated().isPositive()
                            || p.getNonEligibleDividendsNotDesignated().isPositive())) {
                lastWithDividends.put(asked.getYear(), property);
            }
            if (isTerms(asked)) {
                askedTerms.add(property);
                if (!terms.contains(property)) {
                    differences.add("terms not the plan's: " + property);
                }
            }
            if (property.stream().anyMatch(p -> p.findHoldingOfIncomesAndGains().isPresent())
                    && property.stream()
                            .allMatch(p -> p.getCapitalGainsOrLosses().isEmpty())) {
                holdingShares(asked.getYear(), trust.get(), request, differences);
            } else if (property.stream()
                    .anyMatch(p -> !p.getCapitalGainsOrLosses().isEmpty())) {
                if (property.size() == 1
                        && heldTransfers(request).contains(property.getFirst().withCapitalGainsOrLosses(List.of()))) {
                    transferredGains(asked.getYear(), property, request, differences);
                } else {
                    giftGains(asked.getYear(), trust.get(), heldGifts, request, differences);
                }
            } else if (property.size() == 1
                    && !property.getFirst().getIncomesOrLosses().isEmpty()
                    && heldTransfers(request).contains(property.getFirst().withIncomesOrLosses(List.of()))
                    && !isHeldGiftsIncome(property.getFirst(), held)) {
                transferredIncomes(asked.getYear(), property.getFirst(), request, differences);
            } else if (property.stream().anyMatch(p -> !p.getIncomesOrLosses().isEmpty())) {
                incomesOrLosses(asked.getYear(), property, held, heldGifts, request, differences);
            }
        }
        lastWithDividends.forEach((year, property) -> keptOfTheTrusts(year, property, plan, differences));
        if (!askedTerms.containsAll(terms)) {
            differences.add("a trust's contributions not asked: " + terms);
        }
        assertThat(differences).isEmpty();
    }

    /**
     * A request's dividends the trust received for s. 82(1)(b) are the plan's trusts' own (kept, or a dividend received
     * neither s. 75(2)'s nor designated, s. 104(19), once): grossed up (38% and 15% after 2018), they come to at most
     * what the year's T3s gross up (dividendGrossUp, every trust's), two cents a property apart for its parts'
     * rounding. Read of each year's last request with dividends: the funding's rounds ask before their payouts settle,
     * the settled round last.
     */
    private static void keptOfTheTrusts(
            Year year, List<SpousalAttributionRequest.Contributed> property, PlanCase plan, List<String> differences) {
        BigDecimal asked = BigDecimal.ZERO;
        var eligible = new HashSet<SpousalAttributionRequest.DividendReceived>();
        var nonEligible = new HashSet<SpousalAttributionRequest.DividendReceived>();
        for (var p : property) {
            asked = asked.add(p.getEligibleDividendsNotDesignated().amount().multiply(new BigDecimal("0.38")))
                    .add(p.getNonEligibleDividendsNotDesignated().amount().multiply(new BigDecimal("0.15")));
            p.getEligibleDividendsReceived().forEach(d -> eligible.add(asOneDividend(d)));
            p.getNonEligibleDividendsReceived().forEach(d -> nonEligible.add(asOneDividend(d)));
        }
        // A dividend received, each property's the same: what the trust didn't designate of it, once.
        for (var d : eligible) {
            asked = asked.add(notDesignated(d).multiply(new BigDecimal("0.38")));
        }
        for (var d : nonEligible) {
            asked = asked.add(notDesignated(d).multiply(new BigDecimal("0.15")));
        }
        if (asked.signum() == 0) {
            return;
        }
        BigDecimal grossedUp = BigDecimal.ZERO;
        for (var y : plan.projectionTree().path("years")) {
            if (y.path("year").asInt() == year.getValue()) {
                for (var t : y.path("trusts")) {
                    grossedUp = grossedUp.add(t.path("nominal")
                            .path("tax")
                            .path("dividendGrossUp")
                            .decimalValue());
                }
            }
        }
        BigDecimal rounding = new BigDecimal("0.02").multiply(BigDecimal.valueOf(property.size()));
        if (asked.subtract(grossedUp).compareTo(rounding) > 0) {
            differences.add("kept dividends past the trusts' (" + year + ", gross-up " + asked + " of " + grossedUp
                    + "): " + property);
        }
    }

    /** The dividend the trust received for s. 82(1)(b): neither s. 75(2)'s nor designated (s. 104(19)). */
    private static BigDecimal notDesignated(SpousalAttributionRequest.DividendReceived dividend) {
        return dividend.getActualAmount()
                .minus(dividend.getAttributedBySubsection75Point2())
                .minus(dividend.getDesignated())
                .amount();
    }

    /** The year's first request a trust: no earnings, every property's incomes left out. */
    private static boolean isTerms(SpousalAttributionRequest asked) {
        return asked.getEarnings().isEmpty()
                && asked.findTrust().orElseThrow().getLentOrTransferredProperty().stream()
                        .allMatch(p -> p.getIncomeFromProperty().equals(PropertyIncome.NONE)
                                && p.getEligibleDividendsReceived().isEmpty()
                                && p.getNonEligibleDividendsReceived().isEmpty()
                                && p.getIncomesOrLosses().isEmpty()
                                && p.getCapitalGainsOrLosses().isEmpty()
                                && p.findLoan()
                                        .map(l -> l.getBeneficiariesIncome().isEmpty())
                                        .orElse(true));
    }

    /**
     * An ask of a gift's income where the same contributor's gift and account holdings have the same terms: the
     * holdings' asks are one part each of their five kinds, so another count is the gift's.
     */
    private static boolean isHeldGiftsIncome(
            SpousalAttributionRequest.Contributed property, List<List<SpousalAttributionRequest.Contributed>> held) {
        return property.getIncomesOrLosses().size() != 5
                && held.stream().anyMatch(gifts -> gifts.contains(property.withIncomesOrLosses(List.of())));
    }

    /** The terms of the account holdings given a trust on s. 75(2)'s conditions, as the plan's transfers have them. */
    private static List<SpousalAttributionRequest.Contributed> heldTransfers(ProjectionRequest plan) {
        return plan.getTrusts().stream()
                .flatMap(t -> transferred(t, plan))
                .filter(SpousalAttributionRequest.Contributed::isMayRevert)
                .distinct()
                .toList();
    }

    /**
     * s. 75(2)'s parts of an account's holdings given a trust: the year's income of each kind (interest, foreign
     * income, eligible and other dividends, capital gains distributed), none split income (no payout), a share of the
     * holdings at most the whole, and the transferor existing and resident wherever every transferor whose holdings s.
     * 75(2) holds is resident all year and doesn't die in it.
     */
    private static void transferredIncomes(
            Year year,
            SpousalAttributionRequest.Contributed property,
            ProjectionRequest plan,
            List<String> differences) {
        var parts = property.getIncomesOrLosses();
        if (parts.size() != 5) {
            differences.add("not one part each kind of the holdings' income: " + property);
        }
        boolean residentAllYear = transferorsResidentAllYear(year, plan);
        boolean absentAllYear = transferors(plan).allMatch(owner -> absentAllYear(owner, year));
        for (var each : parts) {
            if (each.isSplitIncome()) {
                differences.add("a part of the holdings' income split income: " + each);
            }
            if (absentAllYear && each.isPersonExistsAndResident()) {
                differences.add("the transferor away or dead all year, but resident on a part: " + each);
            }
            if (each.findFromPropertyShare().orElseThrow().compareTo(Rate.of("1.000000001")) > 0) {
                differences.add("a share more than the holdings: " + each);
            }
            if (residentAllYear && !each.isPersonExistsAndResident()) {
                differences.add("the transferor resident all year, alive past it, but not so on a part: " + each);
            }
        }
    }

    /**
     * s. 75(2)'s gain or loss from disposing of an account's holdings given a trust (a sale's, a return of capital past
     * the cost base's, the s. 104(4) day's): asked of one transferor's on s. 75(2)'s conditions, alone, one gain, not
     * nil, none split income, a share of the holdings at most the whole, and the transferor existing and resident
     * wherever every transferor whose holdings s. 75(2) holds is resident all year and doesn't die in it.
     */
    private static void transferredGains(
            Year year,
            List<SpousalAttributionRequest.Contributed> property,
            ProjectionRequest plan,
            List<String> differences) {
        if (property.size() != 1
                || !property.getFirst().getIncomesOrLosses().isEmpty()
                || !heldTransfers(plan).contains(property.getFirst().withCapitalGainsOrLosses(List.of()))) {
            differences.add("a gain asked but not of one transferor's holdings s. 75(2) holds: " + property);
            return;
        }
        var parts = property.getFirst().getCapitalGainsOrLosses();
        if (parts.size() != 1 || parts.getFirst().getAmount().equals(Money.ZERO)) {
            differences.add("not one gain or loss: " + parts);
        }
        boolean residentAllYear = transferorsResidentAllYear(year, plan);
        boolean absentAllYear = transferors(plan).allMatch(owner -> absentAllYear(owner, year));
        for (var each : parts) {
            if (each.isSplitIncome()) {
                differences.add("a gain from the holdings split income: " + each);
            }
            if (absentAllYear && each.isPersonExistsAndResident()) {
                differences.add("the transferor away or dead all year, but resident on a gain: " + each);
            }
            if (each.findFromPropertyShare().orElseThrow().compareTo(Rate.of("1.000000001")) > 0) {
                differences.add("a share more than the holdings: " + each);
            }
            if (residentAllYear && !each.isPersonExistsAndResident()) {
                differences.add("the transferor resident all year, alive past it, but not so on a gain: " + each);
            }
        }
    }

    /** A dividend received as every property's is the same: its holding without the property's parts. */
    private static SpousalAttributionRequest.DividendReceived asOneDividend(
            SpousalAttributionRequest.DividendReceived d) {
        return d.withHolding(d.getHolding().withPropertysParts(List.of()));
    }

    /**
     * s. 75(2)'s gain or loss from disposing of a corporation's shares a trust bought with gifts (a rollout's, the s.
     * 104(4) day's): asked of gifts held on its conditions with a contributor, one gain each, the same, not nil, none
     * split income, each gift's share its amount over the payer's contributions made by one of their days, together at
     * most the whole; the contributor existing and resident wherever every such contributor is resident all year and
     * doesn't die in it.
     */
    private void giftGains(
            Year year,
            SpousalAttributionRequest.ThroughTrust asked,
            List<HeldGifts> heldGifts,
            ProjectionRequest plan,
            List<String> differences) {
        var property = asked.getLentOrTransferredProperty();
        var gifts = heldGifts.stream()
                .flatMap(h -> h.gifts().stream().map(g -> Map.entry(h.trust(), g)))
                .toList();
        var first = property.getFirst().getCapitalGainsOrLosses();
        if (first.size() != 1 || first.getFirst().getAmount().equals(Money.ZERO)) {
            differences.add("not one gain or loss: " + first);
            return;
        }
        boolean residentAllYear = gifts.stream()
                .map(g -> plan.getTaxpayer(g.getValue().findContributorId().orElseThrow()))
                .allMatch(c -> !year.isAfter(c.lastYear().minusYears(1))
                        && ResidenceInCanada.of(c).nonResidentPeriodsIn(year).isEmpty());
        boolean absentAllYear = gifts.stream()
                .map(g -> plan.getTaxpayer(g.getValue().findContributorId().orElseThrow()))
                .allMatch(c -> absentAllYear(c, year));
        Rate shares = Rate.ZERO;
        for (var p : property) {
            var asTerms =
                    p.withProperty("-").withCapitalGainsOrLosses(List.of()).withHoldingOfIncomesAndGains(null);
            var holding = p.findHoldingOfIncomesAndGains();
            var parts = p.getCapitalGainsOrLosses();
            if (!p.getIncomesOrLosses().isEmpty()
                    || parts.size() != 1
                    || !parts.getFirst().getAmount().equals(first.getFirst().getAmount())) {
                differences.add("not the one gain of each gift: " + property);
                return;
            }
            var each = parts.getFirst();
            if (each.isSplitIncome()) {
                differences.add("a gain from a gift split income: " + each);
            }
            if (each.findFromPropertyShare().isEmpty() && holding.isEmpty()) {
                differences.add("a gain's share left out with no holding's contributions: " + p);
            }
            // Left out, the calculator's: what the gift gave of what bought the holding.
            Rate share = each.findFromPropertyShare()
                    .orElseGet(() -> holding.map(SpousalAttributionRequestsChecks::propertysShare)
                            .orElse(Rate.ZERO));
            boolean aGiftsShare = gifts.stream()
                    .filter(g -> terms(g.getKey(), g.getValue()).equals(asTerms))
                    .flatMap(g -> possibleShares(g.getKey(), g.getValue()).stream())
                    .anyMatch(r -> r.minus(share).value().abs().compareTo(new BigDecimal("1e-9")) <= 0);
            if (!aGiftsShare) {
                differences.add(
                        "a gain asked of property not a gift held on s. 75(2)'s conditions, or not its share: " + p);
            }
            if (residentAllYear && !each.isPersonExistsAndResident()) {
                differences.add("the contributor resident all year, alive past it, but not so on a gain: " + each);
            }
            if (absentAllYear && each.isPersonExistsAndResident()) {
                differences.add("the contributor away or dead all year, but resident on a gain: " + each);
            }
            shares = shares.plus(share);
        }
        if (shares.compareTo(Rate.of("1.000000001")) > 0) {
            differences.add("a gain more than all from the gifts: " + shares);
        }
    }

    /** Every transferor whose account's holdings s. 75(2) holds is resident all year and doesn't die in it. */
    private static boolean transferorsResidentAllYear(Year year, ProjectionRequest plan) {
        return transferors(plan)
                .allMatch(owner -> !year.isAfter(owner.lastYear().minusYears(1))
                        && ResidenceInCanada.of(owner)
                                .nonResidentPeriodsIn(year)
                                .isEmpty());
    }

    /** Not resident in Canada at any time in the year, or dead before it. */
    private static boolean absentAllYear(Taxpayer person, Year year) {
        return year.isAfter(person.lastYear()) || !ResidenceInCanada.of(person).residentAtAnyTimeIn(year);
    }

    /** The transferors whose account's holdings s. 75(2) holds: owners who are a capital beneficiary. */
    private static Stream<Taxpayer> transferors(ProjectionRequest plan) {
        return plan.getTrusts().stream()
                .flatMap(t -> t.getTransfers().stream()
                        .flatMap(x -> plan.getAccounts().stream()
                                .filter(a -> a.getId().equals(x.getFromAccountId()))
                                .flatMap(a -> ((NonRegisteredAccount) a).holderShares().keySet().stream()))
                        .filter(owner -> t.getBeneficiaries().stream()
                                .anyMatch(b -> b.getBeneficiaryId().equals(owner) && b.isCapital())))
                .map(plan::getTaxpayer);
    }

    /** A trust's gifts held on s. 75(2)'s conditions with a contributor, in their order. */
    private record HeldGifts(Trust trust, List<Contribution> gifts) {}

    /**
     * s. 75(2)'s parts: one part a payout or what's kept, alike for every property, each of its own holding (no share
     * given, at most its dividend's income), the gifts' shares of the holding at most the whole; each gift's share at
     * most one, and, of a payer's shares bought by gifts alone before the year (no interest, no
     * holding changing in it), nil or its amount over the payer's contributions; the contributor existing and resident wherever they're resident all year and don't
     * die in it.
     */
    private static void incomesOrLosses(
            Year year,
            List<SpousalAttributionRequest.Contributed> property,
            List<List<SpousalAttributionRequest.Contributed>> held,
            List<HeldGifts> heldGifts,
            ProjectionRequest plan,
            List<String> differences) {
        var asTerms = property.stream()
                .map(p -> p.withIncomesOrLosses(List.of()).withHoldingOfIncomesAndGains(null))
                .toList();
        int trust = held.indexOf(asTerms);
        if (trust < 0) {
            differences.add("s. 75(2) asked of property not on its conditions: " + asTerms);
            return;
        }
        var gifts = heldGifts.get(trust);
        for (int i = 0; i < property.size(); i++) {
            var gift = gifts.gifts().get(i);
            var shares = possibleShares(gifts.trust(), gift);
            // A loan's interest or a contribution in the year moves the gift's part of the year's income off its share.
            boolean heldAsIs = gifts.trust().getContributions().stream()
                    .filter(c -> c.getCorporationId().equals(gift.getCorporationId()))
                    .allMatch(c -> c instanceof GiftContribution
                            && Year.from(c.getDate()).isBefore(year));
            var contributor = plan.getTaxpayer(gift.findContributorId().orElseThrow());
            boolean residentAllYear = !year.isAfter(contributor.lastYear().minusYears(1))
                    && ResidenceInCanada.of(contributor)
                            .nonResidentPeriodsIn(year)
                            .isEmpty();
            boolean absentAllYear = absentAllYear(contributor, year);
            for (var each : property.get(i).getIncomesOrLosses()) {
                // A share given only as nil: the gift, made after the dividend's day, bought none of its shares.
                boolean noneOfTheShares = each.findFromPropertyShare()
                        .filter(share -> share.compareTo(Rate.ZERO) == 0)
                        .isPresent();
                if (!noneOfTheShares
                        && (each.findFromPropertyShare().isPresent()
                                || each.findHolding().isEmpty()
                                || each.getAmount().isGreaterThan(each.getIncomeFromTheDividend()))) {
                    differences.add("a part not given its own holding, or more than its dividend's income: " + each);
                }
                if (absentAllYear && each.isPersonExistsAndResident()) {
                    differences.add("the contributor away or dead all year, but resident on a part: " + each);
                }
                if (heldAsIs
                        && shares.stream()
                                .noneMatch(r -> r.minus(holdingShare(each))
                                                .value()
                                                .abs()
                                                .compareTo(new BigDecimal("1e-9"))
                                        <= 0)) {
                    differences.add("a share not the gift's of the trust's holding: " + each + " " + gift);
                }
                if (holdingShare(each).compareTo(Rate.of("1.000000001")) > 0) {
                    differences.add("a share more than the whole: " + each);
                }
                if (residentAllYear && !each.isPersonExistsAndResident()) {
                    differences.add("the contributor resident all year, alive past it, but not so on a part: " + each);
                }
            }
        }
        int parts = property.getFirst().getIncomesOrLosses().size();
        if (property.stream().anyMatch(p -> p.getIncomesOrLosses().size() != parts)) {
            differences.add("parts differ between properties: " + property);
            return;
        }
        for (int j = 0; j < parts; j++) {
            int part = j;
            var first = property.getFirst().getIncomesOrLosses().get(part);
            Rate shares = Rate.ZERO;
            for (var p : property) {
                var each = p.getIncomesOrLosses().get(part);
                if (!each.getAmount().equals(first.getAmount()) || each.isSplitIncome() != first.isSplitIncome()) {
                    differences.add("part " + part + " not one part: " + property);
                }
                if (each.getAmount().isNegative()) {
                    differences.add("part " + part + " a loss: a payout or what's kept " + each);
                }
                shares = shares.plus(holdingShare(each));
            }
            if (shares.compareTo(Rate.of("1.000000001")) > 0) {
                differences.add("part " + part + " more than all from the gifts: " + shares);
            }
        }
    }

    /** The property's contributions of a part's own holding, of all its contributions. */
    private static Rate holdingShare(SpousalAttributionRequest.IncomeOrLoss part) {
        return part.findHolding()
                .map(SpousalAttributionRequestsChecks::propertysShare)
                .orElse(Rate.ZERO);
    }

    /** What a holding's property's parts weigh of all its parts. */
    private static Rate propertysShare(SpousalAttributionRequest.Holding holding) {
        Money all = weight(holding, List.copyOf(holding.getParts().keySet()));
        return all.isPositive() ? weight(holding, holding.getPropertysParts()).shareOf(all) : Rate.ZERO;
    }

    /** The parts' weights, each what a contribution gave, summed. */
    private static Money weight(SpousalAttributionRequest.Holding holding, List<String> parts) {
        return Money.sum(parts.stream()
                .map(name -> Money.of(getRequired(holding.getParts(), name)))
                .toList());
    }

    /**
     * The share of a trust's holding s. 75(2) reaches: a plan trust's gifts to one payer on s. 75(2)'s conditions
     * (from a plan contributor or not), each with its own amount, one part of nothing, its share left out (the
     * calculator's, its amount over the holding's contributions), which are the payer's made by a day; the contributor
     * existing and resident nowhere they're away or dead all year.
     */
    private void holdingShares(
            Year year, SpousalAttributionRequest.ThroughTrust asked, ProjectionRequest plan, List<String> differences) {
        var onConditions = plan.getTrusts().stream()
                .flatMap(t -> t.getContributions().stream()
                        .filter(c -> c instanceof GiftContribution
                                && (terms(t, c).isMayRevert() || terms(t, c).isIndividualDetermines()))
                        .map(c -> new HeldGifts(t, List.of(c))))
                .toList();
        var payers = new HashSet<Object>();
        for (var p : asked.getLentOrTransferredProperty()) {
            var asTerms = p.withProperty("-").withIncomesOrLosses(List.of()).withHoldingOfIncomesAndGains(null);
            var ofIncomesAndGains = p.findHoldingOfIncomesAndGains().orElseThrow();
            Money holding = weight(
                    ofIncomesAndGains, List.copyOf(ofIncomesAndGains.getParts().keySet()));
            Money given = weight(ofIncomesAndGains, ofIncomesAndGains.getPropertysParts());
            var gift = onConditions.stream()
                    .filter(g -> terms(g.trust(), g.gifts().getFirst()).equals(asTerms)
                            && g.gifts().getFirst().getAmount().equals(given))
                    .findFirst();
            if (gift.isEmpty()) {
                differences.add("a holding's share asked of property not a gift on s. 75(2)'s conditions: " + p);
                continue;
            }
            var contribution = gift.get().gifts().getFirst();
            payers.add(gift.get().trust().getId() + "/" + contribution.getCorporationId());
            var onPayer = gift.get().trust().getContributions().stream()
                    .filter(c -> c.getCorporationId().equals(contribution.getCorporationId()))
                    .toList();
            boolean aDaysContributions = onPayer.stream()
                    .map(Contribution::getDate)
                    .anyMatch(day -> Money.sum(onPayer.stream()
                                    .filter(c -> !c.getDate().isAfter(day))
                                    .map(Contribution::getAmount)
                                    .toList())
                            .equals(holding));
            if (!aDaysContributions) {
                differences.add("a holding's contributions not the payer's by a day: " + holding + " " + p);
            }
            if (p.getIncomesOrLosses().size() != 1) {
                differences.add("a holding's share asked of more than one part: " + p);
                continue;
            }
            var part = p.getIncomesOrLosses().getFirst();
            if (!part.getAmount().equals(Money.ZERO) || part.isSplitIncome()) {
                differences.add("a holding's share asked with an amount: " + part);
            }
            if (part.findFromPropertyShare().isPresent()) {
                differences.add("a holding's share asked with a share of its own: " + part);
            }
            var contributor = contribution.findContributorId().map(plan::getTaxpayer);
            if (contributor.isPresent() && absentAllYear(contributor.get(), year) && part.isPersonExistsAndResident()) {
                differences.add("the contributor away or dead all year, but resident on a part: " + p);
            }
            if (contributor.isEmpty() && !part.isPersonExistsAndResident()) {
                differences.add("a contributor outside the plan not taken as resident: " + p);
            }
        }
        if (payers.size() > 1) {
            differences.add("a holding's share asked of more than one payer's gifts: " + asked);
        }
    }

    /** Nil, or the gift's amount over the payer's contributions made by each day one was made on or after its own. */
    private static List<Rate> possibleShares(Trust trust, Contribution gift) {
        var onPayer = trust.getContributions().stream()
                .filter(c -> c.getCorporationId().equals(gift.getCorporationId()))
                .toList();
        var shares = new ArrayList<Rate>(List.of(Rate.ZERO));
        onPayer.stream()
                .map(Contribution::getDate)
                .filter(d -> !d.isBefore(gift.getDate()))
                .distinct()
                .forEach(day -> shares.add(gift.getAmount()
                        .shareOf(Money.sum(onPayer.stream()
                                .filter(c -> !c.getDate().isAfter(day))
                                .map(Contribution::getAmount)
                                .toList()))));
        return shares;
    }

    /**
     * Each owner of an account whose holdings were transferred to the trust, once, in the order they first did: s.
     * 75(2)'s condition that they may revert to them where they're a capital beneficiary, no other.
     */
    private static Stream<SpousalAttributionRequest.Contributed> transferred(Trust trust, ProjectionRequest plan) {
        return trust.getTransfers().stream()
                .flatMap(t -> plan.getAccounts().stream()
                        .filter(a -> a.getId().equals(t.getFromAccountId()))
                        .flatMap(a -> ((NonRegisteredAccount) a).holderShares().keySet().stream()))
                .distinct()
                .map(owner -> SpousalAttributionRequest.Contributed.builder()
                        .property("-")
                        .mayRevert(trust.getBeneficiaries().stream()
                                .anyMatch(b -> b.getBeneficiaryId().equals(owner) && b.isCapital()))
                        .build());
    }

    /**
     * The contribution's terms from the plan: a gift's contributor a capital beneficiary may have it revert, (a)(i);
     * a loan's own rate the arm's length one where the plan says it is, the prescribed rate on its day.
     */
    private SpousalAttributionRequest.Contributed terms(Trust trust, Contribution contribution) {
        var builder = SpousalAttributionRequest.Contributed.builder().property("-");
        return switch (contribution) {
            case GiftContribution gift ->
                builder.mayRevert(gift.findContributorId()
                                .filter(c -> trust.getBeneficiaries().stream()
                                        .anyMatch(b -> b.getBeneficiaryId().equals(c) && b.isCapital()))
                                .isPresent())
                        .individualDetermines(gift.isContributorDetermines())
                        .build();
            case LoanContribution loan ->
                builder.loan(SpousalAttributionRequest.Loan.builder()
                                .interestRate(loan.getInterestRate())
                                .prescribedRate(prescribedRates.file().on(loan.getDate()))
                                .armsLengthRate(loan.isInterestAtArmsLength() ? loan.getInterestRate() : null)
                                .interestPaid(loan.isInterestPaid())
                                .mainReasons(loan.isMainReasons())
                                .build())
                        .build();
        };
    }
}
