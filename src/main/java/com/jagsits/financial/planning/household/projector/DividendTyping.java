package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.funding.PoolUse;
import com.jagsits.financial.planning.funding.Retyped;
import com.jagsits.financial.planning.household.funding.CorporateFunding;
import com.jagsits.financial.planning.household.funding.FreezeRedemptions;
import com.jagsits.financial.planning.household.funding.FundingClass;
import com.jagsits.financial.planning.household.funding.RedemptionSplit;
import java.time.LocalDate;
import java.util.*;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
final class DividendTyping {

    private final CorporateFunding funding;
    /**
     * What the household's year before drew on the taxation years still open at its end, which this year's come after.
     */
    private final EarlierDraws earlier;
    /**
     * corporationId → what its funding dividends have used of its pools in its taxation year holding the latest day
     * typed, each typed when booked: a later year's dividends are typed against its own pools, from none used; those of
     * a year the household's year before paid dividends in, from what they used ({@link #earlier}).
     */
    private final Map<CorporationId, YearsUse> poolUse = new HashMap<>();
    /**
     * corporationId → its dividends but top-ups (the household's and the other holders' parts), each typed when
     * booked, by whom it was paid to and day: every reader reads each holder's own dividend's types.
     */
    private final Map<CorporationId, TypedDividends> othersTyped = new HashMap<>();
    /** The same for its top-ups, typed as each is booked after every dividend before it (the target's pools). */
    private final Map<CorporationId, TypedDividends> topUpsTyped = new HashMap<>();
    /**
     * corporationId → the year's payments on a redeeming freeze with capital in them, each as typed when paid: a retype
     * of the day's capital dividends types them again (retype).
     */
    private final Map<CorporationId, List<PaidOnFreeze>> paidOnFreezes = new HashMap<>();
    /**
     * corporationId → person → what a retype moved of their redemptions' gains or losses (s. 112(3)(a) reading the
     * deemed dividends as retyped): the year's split gives it (split), so the return's reassessment reads it.
     */
    private final Map<CorporationId, Map<PersonId, Money>> gainsRetyped = new HashMap<>();

    /**
     * A payment on a redeeming freeze as booked: where its dividends' kinds are kept ({@code typed}, on {@code onClass}
     * or on none), the split as settled, and its dividends as typed.
     */
    @Builder(toBuilder = true)
    record PaidOnFreeze(
            TypedDividends typed,
            @Nullable FundingClass onClass,
            PersonId personId,
            LocalDate day,
            RedemptionSplit split,
            Dividends paid,
            boolean onTheFrozenShares) {

        boolean in(TypedDividends.Slot slot) {
            return typed == slot.typed()
                    && Objects.equals(onClass, slot.onClass())
                    && day.equals(slot.day())
                    && slot.holder().findPerson().filter(personId::equals).isPresent();
        }
    }

    /** What a corporation's dividends have used of its pools in one of its taxation years. */
    @RequiredArgsConstructor
    private static final class YearsUse {
        private final TaxYear taxYear;
        private final PoolUse use;
    }

    /**
     * What the corporation's dividends have used of the pools of its taxation year holding the day; none where none was
     * typed in it. Its years come in order, as the household's days do: a day of a year before the one typed in throws.
     */
    private @Nullable PoolUse poolUse(CorporationId corporationId, LocalDate date, boolean typing) {
        var years = poolUse.get(corporationId);
        if (years == null && !earlier.isEmpty()) {
            years = openBefore(corporationId);
        }
        if (years != null && years.taxYear.contains(date)) {
            return years.use;
        }
        if (years == null && !typing) {
            return null;
        }
        var taxYear = funding.taxYearOf(corporationId, date);
        if (years != null && taxYear.end().isBefore(years.taxYear.start())) {
            throw new IllegalStateException(corporationId + "'s dividend on " + date
                    + " typed after one of its year from " + years.taxYear.start());
        }
        if (!typing) {
            return null;
        }
        var next = new YearsUse(taxYear, new PoolUse());
        poolUse.put(corporationId, next);
        return next.use;
    }

    /**
     * The corporation's taxation year the household's year before paid dividends in, open past its end, with what they
     * used of its pools (a copy: that year's books keep theirs); none where it paid none in such a year.
     */
    private @Nullable YearsUse openBefore(CorporationId corporationId) {
        var open = earlier.dividends().get(corporationId);
        if (open == null) {
            return null;
        }
        var years = new YearsUse(open.taxYear(), open.use().copy());
        poolUse.put(corporationId, years);
        return years;
    }

    /**
     * What the year drew on the corporations' taxation years open past its last day, for the next year's books: each
     * one's pools as its dividends used them and what it declared in it (the household's dividends from its first day,
     * the other holders' parts with them), and the year's capital returned; its loans' moves are the books' to add
     * (HouseholdBooks.drawnOnOpenYears).
     */
    EarlierDraws openPast(LocalDate lastDay, BookedFlows booked) {
        var open = new LinkedHashMap<CorporationId, EarlierDraws.OnOpenYear>();
        poolUse.forEach((corporationId, years) -> {
            if (years.taxYear.end().isAfter(lastDay)) {
                var start = years.taxYear.start();
                open.put(
                        corporationId,
                        EarlierDraws.OnOpenYear.builder()
                                .taxYear(years.taxYear)
                                .use(years.use.copy())
                                .declared(booked.dividendsPaidFrom(corporationId, start)
                                        .plus(others(corporationId).othersPart(start))
                                        .plus(topUps(corporationId).othersPart(start)))
                                .build());
            }
        });
        return EarlierDraws.builder()
                .dividends(open)
                .capitalReturned(booked.capitalReturned())
                .loans(Map.of())
                .build();
    }

    /** Keeps each holder's part of a payment declared on the frozen shares (paidOnFreeze). */
    void paidOnFreezes(
            CorporationId corporationId,
            TypedDividends typed,
            FundingClass c,
            LocalDate day,
            Map<PersonId, RedemptionSplit> redemptions,
            Map<PersonId, Dividends> paid) {
        redemptions.forEach((holder, split) -> paidOnFreeze(
                corporationId,
                PaidOnFreeze.builder()
                        .typed(typed)
                        .onClass(c)
                        .personId(holder)
                        .day(day)
                        .split(split)
                        .paid(getRequired(paid, holder))
                        .onTheFrozenShares(true)
                        .build()));
    }

    /** Keeps a payment on a redeeming freeze with capital in it, for its year's retype (retype). */
    void paidOnFreeze(CorporationId corporationId, PaidOnFreeze payment) {
        if (!payment.paid().capital().isPositive()
                || (payment.split().redeemed().equals(RedemptionSplit.RedeemedShares.NONE)
                        && !payment.onTheFrozenShares())) {
            return;
        }
        paidOnFreezes.computeIfAbsent(corporationId, _ -> new ArrayList<>()).add(payment);
    }

    /**
     * The payments on a redeeming freeze in the slot, typed again with what moved of its capital ({@code moved}): what
     * moved shared among them and the slot's other dividends by their capital, as the slots were ({@link
     * Retyped#shared}); each one's split as typed, by identity, put in {@code retyped} with its dividends as retyped,
     * for the year's payments to be settled again (FreezeRedemptions.resettled).
     */
    private void retypePaidOnFreezes(
            CorporationId corporationId,
            TypedDividends.Slot slot,
            Dividends moved,
            Map<RedemptionSplit, Dividends> retyped) {
        var paid = paidOnFreezes.getOrDefault(corporationId, List.of());
        var capital = new LinkedHashMap<Integer, Money>();
        Money theirs = Money.ZERO;
        for (int i = 0; i < paid.size(); i++) {
            if (paid.get(i).in(slot)) {
                capital.put(i, paid.get(i).paid().capital());
                theirs = theirs.plus(paid.get(i).paid().capital());
            }
        }
        if (capital.isEmpty() || !moved.total().isPositive()) {
            return;
        }
        Money others = slot.paid().capital().minus(theirs);
        if (others.isPositive()) {
            capital.put(-1, others);
        }
        var shares = Retyped.builder().date(slot.day()).moved(moved).build().shared(capital);
        shares.forEach((i, part) -> {
            if (i < 0) {
                return;
            }
            var was = paid.get(i);
            var now = was.paid().toBuilder()
                    .capital(was.paid().capital().minus(part.total()))
                    .eligible(was.paid().eligible().plus(part.eligible()))
                    .nonEligible(was.paid().nonEligible().plus(part.nonEligible()))
                    .build();
            retyped.put(was.split(), now);
            paid.set(i, was.toBuilder().paid(now).build());
        });
    }

    /**
     * The year's payments on the corporation's redeeming freeze settled again once some were retyped ({@code
     * retyped}): what that moved of each person's gains or losses kept, each record's split as settled now.
     */
    private void resettle(CorporationId corporationId, Map<RedemptionSplit, Dividends> retyped) {
        if (retyped.isEmpty()) {
            return;
        }
        absorb(corporationId, funding.freezeRedemptions().resettled(corporationId, retyped));
    }

    /**
     * The year's payments on the corporation's redeeming freeze settled again from the state a retype of the year
     * before left them (FreezeRedemptionTracker.resettled): none retyped, what that moves of each person's gains or
     * losses on the shares redeemed (s. 112(3)(a)) this year's, as {@link #resettle} keeps them.
     */
    void resettleAfterTheYearBefore(CorporationId corporationId) {
        absorb(corporationId, funding.freezeRedemptions().resettled(corporationId, Map.of()));
    }

    /** What settling the year's payments again moved of each one's split and each person's gains or losses, kept. */
    private void absorb(CorporationId corporationId, FreezeRedemptions.Resettled resettled) {
        resettled
                .gainsMoved()
                .forEach((person, moved) -> gainsRetyped
                        .computeIfAbsent(corporationId, _ -> new LinkedHashMap<>())
                        .merge(person, moved, Money::plus));
        var paid = paidOnFreezes.getOrDefault(corporationId, List.of());
        for (int i = 0; i < paid.size(); i++) {
            var now = resettled.splits().get(paid.get(i).split());
            if (now != null) {
                paid.set(i, paid.get(i).toBuilder().split(now).build());
            }
        }
    }

    /**
     * Pays taxable what of the corporation's capital dividends its year found past the CDA immediately before them (s.
     * 83(2)(a)), as its rounds paid it: each day's part of the taxpayers', or of a dependant's or a plan corporation's
     * (its return reads what it received from the payer's books, in the same rounds), shared among the dividends with
     * capital paid them that day by their capital, each one's eligible share by what it moved. The year's split then
     * reads them so (split), and a redemption's loss on the shares it redeemed, s. 112(3)(a) reading its dividend's
     * kinds, with them (retypePaidOnFreezes). Returns whether any payment on a redeeming freeze was settled again.
     */
    boolean retype(CorporationId corporationId, List<Retyped> parts) {
        var typed = new ArrayList<TypedDividends>();
        Optional.ofNullable(othersTyped.get(corporationId)).ifPresent(typed::add);
        Optional.ofNullable(topUpsTyped.get(corporationId)).ifPresent(typed::add);
        var retyped = new IdentityHashMap<RedemptionSplit, Dividends>();
        for (var part : parts) {
            var slots = new ArrayList<TypedDividends.Slot>();
            typed.forEach(t -> t.capitalOn(part.date(), part.holderId(), slots));
            Money moving = part.moved().total();
            var capital = new LinkedHashMap<TypedDividends.Slot, Money>();
            slots.forEach(slot -> capital.put(slot, slot.paid().capital()));
            if (Money.sum(capital.values()).isLessThan(moving)) {
                throw new IllegalStateException(corporationId + " retyped " + moving + " of " + part.date()
                        + "'s capital dividends, more than the household's books have");
            }
            var moved = part.shared(capital);
            for (var slot : slots) {
                retypePaidOnFreezes(corporationId, slot, getRequired(moved, slot), retyped);
                slot.typed().retype(slot, getRequired(moved, slot));
            }
        }
        resettle(corporationId, retyped);
        return !retyped.isEmpty();
    }

    /** Types a dividend but a top-up declared on the day as it's booked, after every one before it (PoolUse). */
    Dividends typeOthers(CorporationId corporationId, LocalDate date, Money declared) {
        return requireNonNull(poolUse(corporationId, date, true))
                .type(date, declared, funding.capacity(corporationId, date).tranches());
    }

    /**
     * The corporation's dividends but top-ups as typed (othersTyped); with the trial's draws after them, as split when
     * tried (drawsTrial), as though declared, where it's on the corporation.
     */
    TypedDividends others(CorporationId corporationId, @Nullable DividendTrial trial) {
        var typed = othersTyped.getOrDefault(corporationId, TypedDividends.NONE);
        if (trial == null || !trial.corporationId().equals(corporationId)) {
            return typed;
        }
        for (var draw : trial.draws().entrySet()) {
            typed = typed.withOnClass(draw.getKey(), trial.date(), draw.getValue());
        }
        return typed;
    }

    /** Types a top-up declared on the day as it's booked, after every dividend before it (PoolUse). */
    Dividends typeTopUp(CorporationId corporationId, LocalDate date, Money declared) {
        return requireNonNull(poolUse(corporationId, date, true))
                .type(date, declared, funding.capacity(corporationId, date).topUpTranches());
    }

    /** The corporation's top-ups as typed, to add one to. */
    TypedDividends topUpsOf(CorporationId corporationId) {
        return topUpsTyped.computeIfAbsent(corporationId, _ -> TypedDividends.empty());
    }

    /** A trial top-up declared on the day, typed after every dividend before it, as though paid (PoolUse's copy). */
    Dividends trialTopUp(CorporationId corporationId, LocalDate date, Money declared) {
        if (!declared.isPositive()) {
            return Dividends.NONE;
        }
        return trialUse(corporationId, date)
                .type(date, declared, funding.capacity(corporationId, date).topUpTranches());
    }

    /**
     * What the corporation's dividends have used of the pools of its taxation year holding the day so far, to try more
     * on (a copy).
     */
    PoolUse trialUse(CorporationId corporationId, LocalDate date) {
        var use = poolUse(corporationId, date, false);
        return use == null ? new PoolUse() : use.copy();
    }

    /** What the corporation's dividends have used of the pools of its taxation year holding the day so far, to read. */
    PoolUse used(CorporationId corporationId, LocalDate date) {
        var use = poolUse(corporationId, date, false);
        return use == null ? new PoolUse() : use;
    }

    /** What the corporation's dividends typed so far on the day paid in all. */
    Money paidOn(CorporationId corporationId, LocalDate date) {
        var use = poolUse(corporationId, date, false);
        return use == null ? Money.ZERO : use.paidOn(date);
    }

    /** The corporation's dividends but top-ups as typed. */
    TypedDividends others(CorporationId corporationId) {
        return othersTyped.getOrDefault(corporationId, TypedDividends.NONE);
    }

    /** The corporation's dividends but top-ups as typed, to add one to. */
    TypedDividends othersOf(CorporationId corporationId) {
        return othersTyped.computeIfAbsent(corporationId, _ -> TypedDividends.empty());
    }

    /** The corporation's top-ups as typed. */
    TypedDividends topUps(CorporationId corporationId) {
        return topUpsTyped.getOrDefault(corporationId, TypedDividends.NONE);
    }

    /** What retypes moved of each person's redemptions' gains or losses on the corporation's shares. */
    Map<PersonId, Money> gainsRetyped(CorporationId corporationId) {
        return gainsRetyped.getOrDefault(corporationId, Map.of());
    }
}
