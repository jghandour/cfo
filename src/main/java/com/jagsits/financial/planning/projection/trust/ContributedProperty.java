package com.jagsits.financial.planning.projection.trust;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.ReadsTheAmount;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.attribution.SpousalAttributionRequest;
import com.jagsits.financial.personal.attribution.SpousalAttributionResponse.AttributedUnder;
import com.jagsits.financial.planning.household.projector.SpousalAttributionRequests;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.trust.Contribution;
import com.jagsits.financial.planning.trust.Trust;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** What the property contributed to a trust makes whose income: the contributions' shares of what it holds. */
public final class ContributedProperty {

    private ContributedProperty() {}

    /**
     * A part of the trust's income from a dividend it receives: what it pays a beneficiary or keeps.
     *
     * @param payee the beneficiary it's paid to; none where the trust keeps it
     * @param splitIncome in the beneficiary's split income (TOSI's), which s. 75(2) doesn't reach (s. 74.5(13))
     * @param retyped what its payer retyped of a capital dividend since the trust's payouts were decided, kept whole
     *     (TrustPayouts.asDecided): a dividend of its own beside the day's as decided
     */
    @Builder
    record Part(TrustReceipt dividend, @Nullable PartyId payee, Money amount, boolean splitIncome, boolean retyped) {}

    /**
     * What identifies a part in the calculator's requests: its dividend (payer, day, type) and who it goes to ("paid"
     * and their id, which no id can make "kept" or "retyped kept").
     */
    private static String name(Part part) {
        var dividend = part.dividend();
        return dividend.payerId().value() + " " + dividend.date() + " " + dividend.type() + " "
                + (part.payee() != null ? "paid " + part.payee().value() : part.retyped() ? "retyped kept" : "kept");
    }

    /**
     * What names each of the contributions in the calculator's requests: its id among the trust's, after "contribution"
     * (so none is another property's name, a transfer's or the holdings').
     */
    static List<String> names(List<Contribution> contributions) {
        return contributions.stream()
                .map(c -> "contribution " + c.getId().value())
                .toList();
    }

    /**
     * What s. 75(2) deems each contributor's of each part of the year's income, as the spousal attribution calculator
     * answers, in the parts' order, contributors in their contributions' order: asked of each gift with a contributor
     * in the plan the calculator has answered s. 75(2) holds (none asked where there's none), each part with its
     * dividend, the trust's income from it and the holding's contributions, the gift's among them, and whether the
     * contributor then exists and is resident in Canada on the dividend's day.
     */
    static List<Map<PersonId, Money>> deemedIncomeOfThePerson(
            Trust trust, List<Part> parts, DatedPlan plan, SpousalAttributionCalculator calculator) {
        var held = trust.getContributions().stream()
                .filter(c -> c.findContributorId().isPresent() && heldOnConditions(trust, c, plan))
                .toList();
        if (held.isEmpty() || parts.isEmpty()) {
            return parts.stream().map(_ -> Map.<PersonId, Money>of()).toList();
        }
        var names = names(held);
        var asked = new ArrayList<SpousalAttributionRequest.Contributed>();
        for (int i = 0; i < held.size(); i++) {
            var c = held.get(i);
            asked.add(plan.contributionTerms()
                    .asked(trust, c, incomesOrLosses(trust, c, parts, plan))
                    .withProperty(names.get(i)));
        }
        var answered = calculator
                .calculate(SpousalAttributionRequests.forTrust(
                        Year.from(parts.getFirst().dividend().date()), asked))
                .lentOrTransferredProperty();
        var deemed = new ArrayList<Map<PersonId, Money>>();
        for (int j = 0; j < parts.size(); j++) {
            var ofPart = new LinkedHashMap<PersonId, Money>();
            for (int i = 0; i < held.size(); i++) {
                ofPart.merge(
                        held.get(i).findContributorId().orElseThrow(),
                        getRequired(getRequired(answered, names.get(i)).deemedIncomeOfThePerson(), name(parts.get(j))),
                        Money::plus);
            }
            deemed.add(ofPart);
        }
        return deemed;
    }

    /**
     * A trust's gain or loss on disposing of a corporation's shares, for s. 75(2) attribution.
     *
     * @param contributedBy contributions made by this day bought the shares
     * @param realizedOn    the day the gain or loss is realized (when residence and existence are tested)
     * @param endOfDay      at the end of the day: a contributor who dies that day no longer exists then
     */
    @Builder(toBuilder = true)
    record ShareGain(
            CorporationId corporation, Money gain, LocalDate contributedBy, LocalDate realizedOn, boolean endOfDay) {

        ShareGain {
            requireNonNull(corporation);
            requireNonNull(gain);
            requireNonNull(contributedBy);
            requireNonNull(realizedOn);
        }
    }

    /**
     * What s. 75(2) deems each contributor's of a gain or loss on shares bought by contributions made by
     * {@code shareGain.contributedBy()}, realized on {@code shareGain.realizedOn()} (a rollout's distribution, at the
     * end of the day s. 104(4)'s deemed disposition, or a rollout's suspended loss released under s. 40(3.4)(b), where
     * contributions are fixed on the rollout date while residence is tested on the release day): asked of each gift
     * with a contributor in the plan the calculator has answered s. 75(2) holds, with what it gave of what bought the
     * shares by the day (the calculator's share of the gain from it) and whether the contributor then exists and is
     * resident in Canada; none asked of a nil gain.
     */
    static Map<PersonId, Money> deemedCapitalGainOrLossOfThePerson(
            Trust trust, ShareGain shareGain, DatedPlan plan, SpousalAttributionCalculator calculator) {
        CorporationId corporation = shareGain.corporation();
        Money gain = shareGain.gain();
        LocalDate contributedBy = shareGain.contributedBy();
        LocalDate realizedOn = shareGain.realizedOn();
        boolean endOfDay = shareGain.endOfDay();
        var contributed = contributedBy(trust, corporation, contributedBy);
        var held = contributed.stream()
                .filter(c -> c.findContributorId().isPresent() && heldOnConditions(trust, c, plan))
                .toList();
        if (held.isEmpty() || gain.equals(Money.ZERO)) {
            return Map.of();
        }
        var names = names(held);
        var asked = IntStream.range(0, held.size())
                .mapToObj(i -> {
                    var c = held.get(i);
                    PersonId contributor = c.findContributorId().orElseThrow();
                    return plan.contributionTerms()
                            .askedGains(
                                    trust,
                                    c,
                                    List.of(SpousalAttributionRequest.IncomeOrLoss.builder()
                                            .name(corporation.value())
                                            .amount(gain)
                                            .personExistsAndResident(
                                                    endOfDay
                                                            ? existsResidentAtEndOf(contributor, realizedOn, plan)
                                                            : existsResident(contributor, realizedOn, plan))
                                            .build()))
                            .withHoldingOfIncomesAndGains(holding(contributed, List.of(c)))
                            .withProperty(names.get(i));
                })
                .toList();
        var answered = calculator
                .calculate(SpousalAttributionRequests.forTrust(Year.from(realizedOn), asked))
                .lentOrTransferredProperty();
        var deemed = new LinkedHashMap<PersonId, Money>();
        for (int i = 0; i < held.size(); i++) {
            deemed.merge(
                    held.get(i).findContributorId().orElseThrow(),
                    getRequired(
                            getRequired(answered, names.get(i)).deemedCapitalGainOrLossOfThePerson(),
                            corporation.value()),
                    Money::plus);
        }
        return deemed;
    }

    private static List<SpousalAttributionRequest.IncomeOrLoss> incomesOrLosses(
            Trust trust, Contribution contribution, List<Part> parts, DatedPlan plan) {
        PersonId contributor = contribution.findContributorId().orElseThrow();
        var ofDividend = new IdentityHashMap<TrustReceipt, SpousalAttributionRequest.IncomeOrLoss>();
        var incomesOrLosses = new ArrayList<SpousalAttributionRequest.IncomeOrLoss>();
        for (int j = 0; j < parts.size(); j++) {
            var p = parts.get(j);
            incomesOrLosses.add(ofDividend
                    .computeIfAbsent(p.dividend(), d -> {
                        var holding = contributedBy(trust, d.payerId(), d.date());
                        var part = SpousalAttributionRequest.IncomeOrLoss.builder()
                                .amount(Money.ZERO)
                                .personExistsAndResident(existsResident(contributor, d.date(), plan));
                        // Made after the dividend's day, the gift bought none of the shares it was paid on.
                        if (!holding.contains(contribution)) {
                            return part.fromPropertyShare(Rate.ZERO).build();
                        }
                        return part.actualAmountOfDividend(d.amount())
                                .incomeFromTheDividend(incomeFromTheDividend(d, parts))
                                .holding(holding(holding, List.of(contribution)))
                                .build();
                    })
                    .withName(name(p))
                    .withAmount(p.amount())
                    .withSplitIncome(p.splitIncome()));
        }
        return incomesOrLosses;
    }

    /** The trust's income from the dividend: its parts' whole, the dividend net of the interest kept back out of it. */
    // This very dividend: two alike in every field are still two.
    @SuppressWarnings("ReferenceEquality")
    private static Money incomeFromTheDividend(TrustReceipt dividend, List<Part> parts) {
        return Money.sum(parts.stream()
                .filter(p -> p.dividend() == dividend)
                .map(Part::amount)
                .toList());
    }

    /**
     * A dividend the trust received, as the calculator takes it of the property: its actual amount, what each
     * contribution that bought the payer's shares by its day gave, and which of them are the property's. None where the
     * property bought none of them.
     */
    static Optional<SpousalAttributionRequest.DividendReceived> received(
            Trust trust, List<Contribution> property, TrustReceipt dividend) {
        var holding = contributedBy(trust, dividend.payerId(), dividend.date());
        if (holding.stream().noneMatch(property::contains)) {
            return Optional.empty();
        }
        return Optional.of(SpousalAttributionRequest.DividendReceived.builder()
                .actualAmount(dividend.amount())
                .holding(holding(holding, property))
                .build());
    }

    /**
     * The holding the contributions bought, as the calculator takes it: each contribution's part by its name, in the
     * trust's order, weighed by what it gave; the property's own its propertysParts.
     */
    @ReadsTheAmount("the attribution request's part, a plain weight its calculator shares by")
    private static SpousalAttributionRequest.Holding holding(List<Contribution> holding, List<Contribution> property) {
        var names = names(holding);
        var parts = new LinkedHashMap<String, BigDecimal>();
        var propertysParts = new ArrayList<String>();
        for (int i = 0; i < holding.size(); i++) {
            parts.put(names.get(i), holding.get(i).getAmount().amount());
            if (property.contains(holding.get(i))) {
                propertysParts.add(names.get(i));
            }
        }
        return SpousalAttributionRequest.Holding.builder()
                .parts(parts)
                .propertysParts(propertysParts)
                .build();
    }

    /**
     * The part of the trust's holding of the payer's shares on the dividend's day whose income s. 75(2) makes a plan
     * contributor's, as the spousal attribution calculator answers (holdingShareReached): asked of the gifts from plan
     * contributors held on its conditions that bought them by then, each with whether its contributor then exists and
     * is resident in Canada, of all the contributions that did.
     */
    static Ratio reached(Trust trust, TrustReceipt dividend, DatedPlan plan) {
        var all = contributedBy(trust, dividend.payerId(), dividend.date());
        var held = all.stream()
                .filter(c -> c.findContributorId().isPresent() && heldOnConditions(trust, c, plan))
                .toList();
        return holdingShareReached(
                trust,
                all,
                held,
                c -> existsResident(c.findContributorId().orElseThrow(), dividend.date(), plan),
                dividend.date(),
                plan);
    }

    /**
     * Each contributor's share of the trust's shares of the corporation on the day that s. 75(2) deems theirs: gifts
     * on condition that they may revert to the contributor, a capital beneficiary ((a)(i)), or that the contributor
     * determines who receives them or must consent to their disposition ((a)(ii), (b)), while the contributor exists
     * and is resident in Canada.
     */
    static Map<PersonId, Ratio> reversionary(Trust trust, CorporationId corporation, LocalDate date, DatedPlan plan) {
        return reversionary(trust, corporation, date, false, plan);
    }

    /**
     * The same at the end of the day, s. 104(4)'s deemed disposition's time: a contributor who dies that day no longer
     * exists then.
     */
    static Map<PersonId, Ratio> reversionaryAtEndOf(
            Trust trust, CorporationId corporation, LocalDate day, DatedPlan plan) {
        return reversionary(trust, corporation, day, true, plan);
    }

    /**
     * Asked of the calculator a contributor at a time (holdingShareReached), their gifts held on s. 75(2)'s conditions
     * of all the contributions that bought the shares by the day: the contributors who then exist and are resident in
     * Canada, each with what it answers.
     */
    private static Map<PersonId, Ratio> reversionary(
            Trust trust, CorporationId corporation, LocalDate date, boolean endOfDay, DatedPlan plan) {
        var contributed = contributedBy(trust, corporation, date);
        var byContributor = new LinkedHashMap<PersonId, List<Contribution>>();
        for (var contribution : contributed) {
            var contributor = contribution.findContributorId();
            if (contributor.isPresent() && heldOnConditions(trust, contribution, plan)) {
                byContributor
                        .computeIfAbsent(contributor.get(), _ -> new ArrayList<>())
                        .add(contribution);
            }
        }
        var rates = new LinkedHashMap<PersonId, Ratio>();
        byContributor.forEach((person, gifts) -> {
            boolean existsResident =
                    endOfDay ? existsResidentAtEndOf(person, date, plan) : existsResident(person, date, plan);
            if (existsResident) {
                rates.put(person, holdingShareReached(trust, contributed, gifts, _ -> true, date, plan));
            }
        });
        return rates;
    }

    /**
     * The share of the trust's shares of the corporation on the day held on s. 75(2)'s conditions from someone outside
     * the plan, taken as existing and resident in Canada (docs/model/trusts.md), as the calculator answers
     * (holdingShareReached): what s. 75(2) makes theirs, on a return the plan doesn't have.
     */
    static Ratio reversionaryOutside(Trust trust, CorporationId corporation, LocalDate date, DatedPlan plan) {
        var contributed = contributedBy(trust, corporation, date);
        var held = contributed.stream()
                .filter(c -> c.findContributorId().isEmpty() && heldOnConditions(trust, c, plan))
                .toList();
        return holdingShareReached(trust, contributed, held, _ -> true, date, plan);
    }

    /**
     * The share of the holding bought by {@code all} that s. 75(2) reaches, as the calculator answers: asked of the
     * gifts {@code held} on its conditions, each with what it gave and whether its person then exists and is resident in
     * Canada, of what all gave; none asked where none is held.
     */
    private static Ratio holdingShareReached(
            Trust trust,
            List<Contribution> all,
            List<Contribution> held,
            Predicate<Contribution> existsResident,
            LocalDate date,
            DatedPlan plan) {
        if (held.isEmpty()) {
            return Ratio.ZERO;
        }
        var names = names(held);
        var corporation = held.getFirst().getCorporationId().value();
        return plan.contributionTerms()
                .holdingShareReached(
                        SpousalAttributionRequests.forTrust(
                                Year.from(date),
                                IntStream.range(0, held.size())
                                        .mapToObj(i -> plan.contributionTerms()
                                                .asked(
                                                        trust,
                                                        held.get(i),
                                                        List.of(SpousalAttributionRequest.IncomeOrLoss.builder()
                                                                .name(corporation)
                                                                .amount(Money.ZERO)
                                                                .personExistsAndResident(
                                                                        existsResident.test(held.get(i)))
                                                                .build()))
                                                .withHoldingOfIncomesAndGains(holding(all, List.of(held.get(i))))
                                                .withProperty(names.get(i)))
                                        .toList()),
                        corporation);
    }

    /**
     * s. 107(4.1)(c)(i): the parts of the trust's shares of the corporation by the plan's person whose contributions
     * bought them (the shares "property for which the property was substituted"), each what they gave of all that the
     * contributions made by the day did; the rest came from outside the plan.
     */
    static Map<PersonId, Ratio> receivedFrom(Trust trust, CorporationId corporation, LocalDate date) {
        var contributed = contributedBy(trust, corporation, date);
        Money all = contributed.stream().map(Contribution::getAmount).collect(Money.summing());
        var given = new LinkedHashMap<PersonId, Money>();
        for (var contribution : contributed) {
            contribution
                    .findContributorId()
                    .ifPresent(person -> given.merge(person, contribution.getAmount(), Money::plus));
        }
        var parts = new LinkedHashMap<PersonId, Ratio>();
        if (all.isPositive()) {
            given.forEach((person, amount) -> parts.put(person, Ratio.of(amount, all)));
        }
        return parts;
    }

    /** The contributions that bought the corporation's shares, made by the day. */
    private static List<Contribution> contributedBy(Trust trust, CorporationId corporation, LocalDate date) {
        return trust.getContributions().stream()
                .filter(c ->
                        c.getCorporationId().equals(corporation) && !c.getDate().isAfter(date))
                .toList();
    }

    /**
     * Each contributor s. 75(2) reaches at a time in the year: a gift made by the year's end, held on its conditions,
     * while they exist and are resident in Canada (from the gift's day, a gift made in the year).
     */
    public static Set<PersonId> reachedIn(Trust trust, Year year, DatedPlan plan) {
        var contributors = new LinkedHashSet<PersonId>();
        for (var contribution : trust.getContributions()) {
            var contributor = contribution.findContributorId();
            if (contributor.isEmpty() || Year.from(contribution.getDate()).isAfter(year)) {
                continue;
            }
            LocalDate from = Year.from(contribution.getDate()).equals(year) ? contribution.getDate() : year.atDay(1);
            if (heldOnConditions(trust, contribution, plan) && existsResident(contributor.get(), from, plan)) {
                contributors.add(contributor.get());
            }
        }
        return contributors;
    }

    /** Held on s. 75(2)'s conditions, as the spousal attribution calculator answers from the contribution's terms. */
    static boolean heldOnConditions(Trust trust, Contribution contribution, DatedPlan plan) {
        return plan.contributionTerms().is(trust, contribution, AttributedUnder.SUBSECTION_75_2);
    }

    static boolean capitalBeneficiary(Trust trust, PersonId person) {
        return trust.getBeneficiaries().stream()
                .anyMatch(b -> b.getBeneficiaryId().equals(person) && b.isCapital());
    }

    /** At the end of the day: alive past it (a death that day comes before its end), resident in Canada on it. */
    static boolean existsResidentAtEndOf(PersonId person, LocalDate day, DatedPlan plan) {
        return plan.events().getDeath(person).isAfter(day) && existsResident(person, day, plan);
    }

    static boolean existsResident(PersonId person, LocalDate date, DatedPlan plan) {
        return !date.isAfter(plan.events().getDeath(person))
                && ResidenceInCanada.of(plan.request().getTaxpayer(person))
                        .nonResidentPeriodsIn(Year.from(date))
                        .stream()
                        .noneMatch(p -> !date.isBefore(p.getFrom()) && date.isBefore(p.getTo()));
    }
}
