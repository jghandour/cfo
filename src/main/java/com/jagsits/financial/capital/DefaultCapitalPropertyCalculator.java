package com.jagsits.financial.capital;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest.Disposition;
import com.jagsits.financial.capital.CapitalPropertyRequest.Trade;
import com.jagsits.financial.capital.CapitalPropertyResponse.CostAddition;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultCapitalPropertyCalculator implements CapitalPropertyCalculator {

    private final CapitalPropertyRules rules;
    /** The capital property rules' table, read where a trust's loss is cut by the dividends on its shares. */
    private final TablesUsed rulesUsed;

    private final String engineVersion;

    @Override
    public TablesUsed tablesUsed(Year year) {
        return rulesUsed;
    }

    /**
     * Each taxed disposition's gain or loss (s. 40(1)); a loss with substituted property is a person's superficial
     * loss, nil (s. 40(2)(g)(i)) and added to the substitutes' cost (s. 53(1)(f)), or a corporation's or a trust's, nil
     * and suspended (s. 40(3.3)(a), (3.4)(a)) until realized (s. 40(3.4)(b)); then each owner's year on its schedule.
     */
    @Override
    public CapitalPropertyResponse calculate(CapitalPropertyRequest request) {
        if (nothingToTest(request)) {
            return gainsOnly(request);
        }
        var property = new HeldProperty(request);
        var affiliated = new YearlyAffiliations(request.getAffiliations(), request.getPeople());
        var substitutes = new SubstitutedProperty(property, affiliated, rules.getSuperficialLossPeriodDays());
        var people = new HashSet<PartyId>();
        request.getPeople().forEach(p -> people.add(p.getId()));
        var types = new HashMap<String, CapitalPropertyRequest.Property.Type>();
        request.getProperties().forEach(p -> types.put(p.getSecurity(), p.getType()));
        var dispositions = new ArrayList<CapitalPropertyResponse.Disposition>();
        var onT3Schedule1 = new ArrayList<CapitalPropertyResponse.Disposition>();
        var additions = new ArrayList<CostAddition>();
        var suspended = new ArrayList<SuspendedLosses.Suspension>();
        request.getSuspendedLosses().forEach(s -> suspended.add(SuspendedLosses.Suspension.carriedIn(s)));
        LocalDate workedOut = request.findLossesWorkedOutThrough().orElse(LocalDate.MIN);
        TablesUsed tables = rulesUsed;
        for (HeldProperty.Event event : property.events()) {
            Trade trade = event.trade();
            Disposition disposition = trade == null ? null : dispositionOf(trade);
            if (disposition == null || !disposition.getDate().isAfter(workedOut)) {
                continue;
            }
            Holder seller = property.holderOf(disposition.getAccountId(), event.position());
            if (!seller.taxed()) {
                continue;
            }
            boolean person = people.contains(seller.party());
            Money gainOrLoss = shareLoss(disposition, seller.party(), person);
            Money heldBack = Money.ZERO;
            Matched matched = Matched.NONE;
            if (gainOrLoss.isNegative()) {
                matched = matched(substitutes.of(seller, disposition), disposition, gainOrLoss);
                heldBack = matched.heldBack();
            }
            // s. 54 (c): a disposition deemed at a death (s. 70) or by s. 104(4) is neither.
            Money superficial = person && !disposition.isAtDeath() ? heldBack : Money.ZERO;
            Money suspendedLoss = person || disposition.isAtDeath() ? Money.ZERO : heldBack;
            if (superficial.isPositive()) {
                additions.addAll(costAdditions(disposition, superficial, matched.substitutes()));
            }
            if (suspendedLoss.isPositive()) {
                suspended.add(
                        SuspendedLosses.Suspension.of(seller.party(), disposition, suspendedLoss, matched.units()));
            }
            var taxed = CapitalPropertyResponse.Disposition.builder()
                    .date(disposition.getDate())
                    .accountId(disposition.getAccountId())
                    .ownerId(seller.party())
                    .security(disposition.getSecurity())
                    .type(types.getOrDefault(disposition.getSecurity(), CapitalPropertyRequest.Property.Type.SHARE))
                    .units(disposition.getUnits())
                    .proceeds(disposition.getProceeds())
                    .adjustedCostBase(disposition.getAdjustedCostBase())
                    .outlays(disposition.getOutlays())
                    .lessDividendsReceived(gainOrLoss.minus(gainOrLoss(disposition)))
                    .superficialLoss(superficial)
                    .suspendedLoss(suspendedLoss)
                    .gainOrLoss(gainOrLoss.plus(superficial).plus(suspendedLoss))
                    .build();
            dispositions.add(taxed);
            if (!disposition.isAtDeath()) {
                onT3Schedule1.add(taxed);
            }
        }
        var deemed = deemedGains(request, types);
        dispositions.addAll(deemed);
        onT3Schedule1.addAll(deemed);
        var losses = new SuspendedLosses(property, affiliated, types, rules.getSuperficialLossPeriodDays())
                .realize(
                        suspended,
                        request.getAffiliations(),
                        request.getStatesOn(),
                        request.getAffiliatedOwnersOn(),
                        request.findThirtyDayPeriodsEndingBy().orElse(LocalDate.MAX));
        return CapitalPropertyResponse.builder()
                .dispositions(dispositions)
                .costAdditions(additions)
                .suspendedLosses(losses)
                .schedule3(Schedules.schedule3(dispositions, people))
                .schedule6(Schedules.schedule6(dispositions, losses, request))
                .t3Schedule1(Schedules.t3Schedule1(onT3Schedule1, losses, request))
                .engine(Engine.of(engineVersion, tables))
                .build();
    }

    private static @Nullable Disposition dispositionOf(Trade trade) {
        return switch (trade) {
            case Disposition d -> d;
            case CapitalPropertyRequest.Acquisition _ -> null;
        };
    }

    /**
     * No disposition at a loss, nothing suspended carried in and no winding-up: the superficial loss and suspended
     * loss rules only touch losses (s. 40(2)(g)(i), (3.4)), so each disposition's gain is its own.
     */
    private static boolean nothingToTest(CapitalPropertyRequest request) {
        if (!request.getSuspendedLosses().isEmpty() || !request.getWindingUps().isEmpty()) {
            return false;
        }
        for (Trade trade : request.getTrades()) {
            if (trade instanceof Disposition d && gainOrLoss(d).isNegative()) {
                return false;
            }
        }
        return true;
    }

    /** Each taxed disposition's gain (s. 40(1)), its owner's schedules; nothing denied or suspended. */
    private CapitalPropertyResponse gainsOnly(CapitalPropertyRequest request) {
        var accounts = new HashMap<AccountId, CapitalPropertyRequest.Account>();
        request.getAccounts().forEach(a -> accounts.put(a.getId(), a));
        var people = new HashSet<PartyId>();
        request.getPeople().forEach(p -> people.add(p.getId()));
        var types = new HashMap<String, CapitalPropertyRequest.Property.Type>();
        request.getProperties().forEach(p -> types.put(p.getSecurity(), p.getType()));
        LocalDate workedOut = request.findLossesWorkedOutThrough().orElse(LocalDate.MIN);
        var deaths = new HashMap<PersonId, LocalDate>();
        request.getPeople().forEach(p -> p.findDateOfDeath().ifPresent(d -> deaths.put(p.getId(), d)));
        var deemed = HeldProperty.deemedAt(request, deaths);
        var dispositions = new ArrayList<CapitalPropertyResponse.Disposition>();
        var onT3Schedule1 = new ArrayList<CapitalPropertyResponse.Disposition>();
        for (Trade trade : request.getTrades()) {
            if (!(trade instanceof Disposition disposition)
                    || !disposition.getDate().isAfter(workedOut)) {
                continue;
            }
            var account = accounts.get(disposition.getAccountId());
            if (account == null || account.isRegistered()) {
                continue;
            }
            var taxed = CapitalPropertyResponse.Disposition.builder()
                    .date(disposition.getDate())
                    .accountId(disposition.getAccountId())
                    .ownerId(Optional.<PartyId>ofNullable(deemed.get(disposition))
                            .orElseGet(() -> ownerOn(request, account, disposition.getDate())))
                    .security(disposition.getSecurity())
                    .type(types.getOrDefault(disposition.getSecurity(), CapitalPropertyRequest.Property.Type.SHARE))
                    .units(disposition.getUnits())
                    .proceeds(disposition.getProceeds())
                    .adjustedCostBase(disposition.getAdjustedCostBase())
                    .outlays(disposition.getOutlays())
                    .lessDividendsReceived(Money.ZERO)
                    .superficialLoss(Money.ZERO)
                    .suspendedLoss(Money.ZERO)
                    .gainOrLoss(gainOrLoss(disposition))
                    .build();
            dispositions.add(taxed);
            if (!disposition.isAtDeath()) {
                onT3Schedule1.add(taxed);
            }
        }
        var gains = deemedGains(request, types);
        dispositions.addAll(gains);
        onT3Schedule1.addAll(gains);
        return CapitalPropertyResponse.builder()
                .dispositions(dispositions)
                .costAdditions(List.of())
                .suspendedLosses(List.of())
                .schedule3(Schedules.schedule3(dispositions, people))
                .schedule6(Schedules.schedule6(dispositions, List.of(), request))
                .t3Schedule1(Schedules.t3Schedule1(onT3Schedule1, List.of(), request))
                .engine(Engine.of(engineVersion, TablesUsed.NONE))
                .build();
    }

    /** Each taxed account's gains s. 40(3) deems: a disposition of no units, at a nil cost base. */
    private static List<CapitalPropertyResponse.Disposition> deemedGains(
            CapitalPropertyRequest request, Map<String, CapitalPropertyRequest.Property.Type> types) {
        var accounts = new HashMap<AccountId, CapitalPropertyRequest.Account>();
        request.getAccounts().forEach(a -> accounts.put(a.getId(), a));
        var gains = new ArrayList<CapitalPropertyResponse.Disposition>();
        for (var gain : request.getDeemedGains()) {
            var account = accounts.get(gain.getAccountId());
            if (account == null || account.isRegistered() || !gain.getAmount().isPositive()) {
                continue;
            }
            gains.add(CapitalPropertyResponse.Disposition.builder()
                    .date(gain.getDate())
                    .accountId(gain.getAccountId())
                    .ownerId(ownerOn(request, account, gain.getDate()))
                    .security(gain.getSecurity())
                    .type(types.getOrDefault(gain.getSecurity(), CapitalPropertyRequest.Property.Type.SHARE))
                    .units(BigDecimal.ZERO)
                    .proceeds(gain.getAmount())
                    .adjustedCostBase(Money.ZERO)
                    .outlays(Money.ZERO)
                    .lessDividendsReceived(Money.ZERO)
                    .superficialLoss(Money.ZERO)
                    .suspendedLoss(Money.ZERO)
                    .gainOrLoss(gain.getAmount())
                    .build());
        }
        return gains;
    }

    /**
     * Whose an account's disposition on a day is, but one deemed at a death (the deceased's): its owner's, whoever
     * takes it at its owner's death after it, and so on at each later death it passes at.
     */
    private static PartyId ownerOn(
            CapitalPropertyRequest request, CapitalPropertyRequest.Account account, LocalDate date) {
        PartyId owner = account.getOwnerId();
        for (var passing : account.passings()) {
            boolean diedBefore = request.getPeople().stream()
                    .anyMatch(p -> p.getId().equals(passing.getDeceasedId())
                            && p.findDateOfDeath().filter(date::isAfter).isPresent());
            if (diedBefore) {
                owner = passing.getAcquiredById();
            }
        }
        return owner;
    }

    /**
     * s. 40(1)(a)(i): proceeds less the adjusted cost base and the outlays, each as Schedule 3's columns write it, at
     * the cent (the cost of a part of a holding, exact in the owner's records, written to the cent at its line).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
    private static Money gainOrLoss(Disposition disposition) {
        return disposition
                .getProceeds()
                .minus(disposition.getAdjustedCostBase())
                .minus(disposition.getOutlays());
    }

    /**
     * s. 112(3): the gain or loss (s. 40(1)), a share's loss as the subsection deems it, less the dividends received on
     * the shares ((a) a person's, (b) a corporation's), those s. 112(3.01) leaves out not counted; before s.
     * 40(2)(g)(i) and (3.4), whose loss is the loss so deemed (s. 54 "superficial loss", s. 40(3.4)(b)). A personal
     * trust's takes s. 112(3.2) or (3.3) instead (trustShareLoss).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
    private Money shareLoss(Disposition disposition, PartyId owner, boolean person) {
        Money gainOrLoss = gainOrLoss(disposition);
        if (!gainOrLoss.isNegative() || disposition.getDividendsReceived().isEmpty()) {
            return gainOrLoss;
        }
        if (person) {
            Money capital = Money.ZERO;
            Money taxable = Money.ZERO;
            for (var dividend : disposition.getDividendsReceived()) {
                switch (dividend.getKind()) {
                    case TAXABLE -> taxable = taxable.plus(dividend.getAmount());
                    // s. 112(6.1)(b)(i): a person's s. 84(3) dividend is qualified too.
                    case CAPITAL -> {
                        if (!excluded(dividend, disposition)) {
                            capital = capital.plus(dividend.getAmount());
                        }
                    }
                    case LIFE_INSURANCE_CAPITAL -> {}
                }
            }
            return ShareLoss.ofAnIndividual(gainOrLoss, capital, taxable);
        }
        if (trustStopLoss(disposition, owner)) {
            return trustShareLoss(gainOrLoss, disposition);
        }
        Money counted = Money.ZERO;
        for (var dividend : disposition.getDividendsReceived()) {
            // s. 112(6.1)(b)(ii): a corporation's s. 84(3) dividend is qualified only from another private corporation
            // (the request's corporations being private).
            boolean qualified = !dividend.isReceivedUnderSubsection84_3() || dividend.isPaidByAPrivateCorporation();
            if (qualified && excluded(dividend, disposition)) {
                continue;
            }
            counted = counted.plus(
                    switch (dividend.getKind()) {
                        case TAXABLE -> dividend.findDeductibleUnderSection112().orElse(dividend.getAmount());
                        case CAPITAL, LIFE_INSURANCE_CAPITAL -> dividend.getAmount();
                    });
        }
        return ShareLoss.ofACorporation(gainOrLoss, counted);
    }

    /**
     * s. 112(3.2), or (3.3) for shares acquired because of s. 104(4) (deemedDispositionGain): a trust's loss less (a)
     * its capital dividends past its taxable dividends kept, designated to individuals, or qualified and designated to
     * a corporation, partnership or trust with (C)'s tests, and (b) those designated to a corporation, partnership or
     * trust; (3.31) and (3.32) leaving out the qualified dividends it establishes their tests of
     * (TrustShareLoss.Dividend).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.3)", name = "Loss on share held by trust — special cases")
    private Money trustShareLoss(Money gainOrLoss, Disposition disposition) {
        var totals = new EnumMap<TrustShareLoss.Counted, Money>(TrustShareLoss.Counted.class);
        for (var dividend : disposition.getDividendsReceived()) {
            for (var counted : trustsDividend(dividend, disposition).countedIn()) {
                totals.merge(counted, dividend.getAmount(), Money::plus);
            }
        }
        Money stopLoss = TrustShareLoss.stopLoss(
                gainOrLoss.negate(),
                TrustShareLoss.OnTheShares.builder()
                        .capitalDividends(totals.getOrDefault(TrustShareLoss.Counted.CAPITAL_DIVIDENDS, Money.ZERO))
                        .taxableDividends(totals.getOrDefault(TrustShareLoss.Counted.TAXABLE_DIVIDENDS, Money.ZERO))
                        .designatedToCorporationsPartnershipsOrTrusts(totals.getOrDefault(
                                TrustShareLoss.Counted.DESIGNATED_TO_CORPORATIONS_PARTNERSHIPS_OR_TRUSTS, Money.ZERO))
                        .lifeInsuranceCapitalDividendsDesignated(totals.getOrDefault(
                                TrustShareLoss.Counted.LIFE_INSURANCE_CAPITAL_DIVIDENDS_DESIGNATED, Money.ZERO))
                        .deemedDispositionGain(
                                disposition.findDeemedDispositionGain().orElse(null))
                        .capitalGainAtDeath(disposition.findCapitalGainAtDeath().orElse(null))
                        .build(),
                rules.getCapitalDividendStopLossShare());
        return gainOrLoss.plus(stopLoss);
    }

    /**
     * A trust's dividend with its facts, the 365 days counted back from the disposition: one s. 104(4) deems (atDeath, a
     * trust's) is at the end of its day, so they end with it.
     */
    private static TrustShareLoss.Dividend trustsDividend(
            CapitalPropertyRequest.DividendReceived dividend, Disposition disposition) {
        return TrustShareLoss.Dividend.builder()
                .kind(
                        switch (dividend.getKind()) {
                            case TAXABLE -> TrustShareLoss.Kind.TAXABLE;
                            case CAPITAL -> TrustShareLoss.Kind.CAPITAL;
                            case LIFE_INSURANCE_CAPITAL -> TrustShareLoss.Kind.LIFE_INSURANCE_CAPITAL;
                        })
                .designated(dividend.isDesignatedToACorporationPartnershipOrTrust())
                .receivedUnderSubsection84_3(dividend.isReceivedUnderSubsection84_3())
                .designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation(
                        dividend.isDesignatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation())
                .designatedToATrustThatDoesNotDesignateIt(dividend.isDesignatedToATrustThatDoesNotDesignateIt())
                .designatedToAPartnershipWhoseMembersQualify(dividend.isDesignatedToAPartnershipWhoseMembersQualify())
                .receivedByAnIndividual(dividend.isReceivedByAnIndividual())
                .fivePercentOrLessOfEachClassOwned(dividend.isFivePercentOrLessOfEachClassOwned())
                .lessThanFivePercentOfEachClassOwned(dividend.isLessThanFivePercentOfEachClassOwned())
                .ownedThroughout(
                        disposition.isAtDeath()
                                ? ShareLoss.ownedThroughoutToTheEndOf(
                                        dividend.findOwnedSince().orElse(null), disposition.getDate())
                                : ShareLoss.ownedThroughout(
                                        dividend.findOwnedSince().orElse(null), disposition.getDate()))
                .build();
    }

    /** A trust's loss on a share it received dividends on: s. 112(3.2) or (3.3), the rules' table read. */
    private static boolean trustStopLoss(Disposition disposition, PartyId owner) {
        return owner.findTrust().isPresent()
                && gainOrLoss(disposition).isNegative()
                && !disposition.getDividendsReceived().isEmpty();
    }

    /** s. 112(3.01): a qualified dividend the taxpayer establishes (a) and (b) of, left out. */
    private static boolean excluded(CapitalPropertyRequest.DividendReceived dividend, Disposition disposition) {
        return dividend.isFivePercentOrLessOfEachClassOwned()
                && ShareLoss.ownedThroughout(dividend.findOwnedSince().orElse(null), disposition.getDate());
    }

    /**
     * What a loss's substitutes hold back: the loss in the share of the units disposed of that have a substitute (s.
     * 40(2)(g)'s "to the extent"; one acquired unit substitutes for one disposed of).
     */
    @Builder(toBuilder = true)
    private record Matched(
            Money heldBack, BigDecimal units, Map<AccountId, SubstitutedProperty.Substitute> substitutes) {
        static final Matched NONE = Matched.builder()
                .heldBack(Money.ZERO)
                .units(BigDecimal.ZERO)
                .substitutes(Map.of())
                .build();

        Matched {
            requireNonNull(heldBack);
            substitutes = Collections.unmodifiableMap(new LinkedHashMap<>(substitutes));
        }
    }

    private static Matched matched(
            Map<AccountId, SubstitutedProperty.Substitute> substitutes, Disposition disposition, Money gainOrLoss) {
        BigDecimal total = SubstitutedProperty.total(substitutes);
        BigDecimal units = total.min(disposition.getUnits());
        return Matched.builder()
                .heldBack(gainOrLoss.negate().times(Ratio.of(units, disposition.getUnits())))
                .units(units)
                .substitutes(substitutes)
                .build();
    }

    /**
     * s. 53(1)(f): each substitute holder's part of the superficial loss by its substituted units, the loss being
     * superficial because of each one's acquisition alike; a taxpayer's part, its identical properties' cost one pool
     * across its accounts (s. 47(1)), recorded on those accounts by their units; each split at the cent by the largest
     * remainder (docs/model/conventions.md). A registered plan's part adds to no taxed cost (T4037).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "53(1)(f)", name = "Adjustments to cost base")
    @Statute(act = Act.INCOME_TAX_ACT, section = "47(1)", name = "Identical properties")
    private List<CostAddition> costAdditions(
            Disposition disposition, Money superficial, Map<AccountId, SubstitutedProperty.Substitute> substitutes) {
        var byHolder = new LinkedHashMap<Holder, Map<AccountId, BigDecimal>>();
        substitutes.forEach(
                (account, substitute) -> byHolder.computeIfAbsent(substitute.holder(), _ -> new LinkedHashMap<>())
                        .put(account, substitute.units()));
        var units = new LinkedHashMap<Holder, BigDecimal>();
        byHolder.forEach((holder, accounts) ->
                units.put(holder, accounts.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)));
        var additions = new ArrayList<CostAddition>();
        LocalDate end = rules.superficialLossPeriodEnd(disposition.getDate());
        superficial.sharedAmong(units).forEach((holder, part) -> {
            if (!holder.taxed()) {
                return;
            }
            part.sharedAmong(getRequired(byHolder, holder))
                    .forEach((account, amount) -> additions.add(CostAddition.builder()
                            .ownerId(holder.party())
                            .accountId(account)
                            .security(disposition.getSecurity())
                            .date(end)
                            .disposedOn(disposition.getDate())
                            .disposedFrom(disposition.getAccountId())
                            .amount(amount)
                            .build()));
        });
        additions.sort(comparing((CostAddition a) -> a.ownerId().value())
                .thenComparing(a -> a.accountId().value()));
        return additions;
    }
}
