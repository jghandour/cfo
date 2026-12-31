package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.funding.CorporateFunding;
import com.jagsits.financial.planning.household.funding.CorporateSource;
import com.jagsits.financial.planning.household.funding.FundingClass;
import com.jagsits.financial.planning.trust.TrustPayout;
import com.jagsits.financial.planning.trust.TrustReceipt;
import com.jagsits.financial.planning.trust.TrustSlip;
import com.jagsits.financial.planning.trust.TrustSlipPart;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * What the trusts holding the corporations' classes pay the household of the funding dividends (TrustPaying), as
 * booked and as a trial's dividends would move it; the dependants' own slips and the split income through the
 * trusts with them.
 */
@RequiredArgsConstructor
final class TrustPayoutBook {

    private final Year year;
    /** The year's last day, which the trusts' receipts ask a corporation's capacity on: its taxation year holding it. */
    private final LocalDate lastDay;

    private final CorporateFunding funding;
    private final BookedFlows booked;
    /** Where what the trusts pay on is paid (the household's cash-flow account). */
    private final AccountId cashFlowAccountId;
    /** The household's tax, told what the trusts pay on that's split income. */
    private final YearEndTax tax;
    /** The pools' typing: each dividend typed when it's paid, and retyped. */
    private final DividendTyping typing;
    /**
     * corporationId → class → day → what the taxpayers received of the dividends declared on it that day, other than
     * top-ups (FundingClass: only where the taxpayers don't each hold their class alone).
     */
    private final Map<CorporationId, Map<FundingClass, SortedMap<LocalDate, Money>>> onClasses = new HashMap<>();
    /** The same for top-ups. */
    private final Map<CorporationId, Map<FundingClass, SortedMap<LocalDate, Money>>> topUpsOnClasses = new HashMap<>();
    /**
     * corporationId → person → the slip it's on → what the trusts paid them of its funding dividends that's split
     * income, as paid: a taxpayer's not free of TOSI, a dependant's (s. 74.4(2)(g) reads what the slip designates of it).
     */
    private final Map<CorporationId, Map<PersonId, Map<TrustSlip, Dividends>>> splitThroughTrusts = new HashMap<>();
    /**
     * What the trusts paid each dependant on each slip: their own, on no return of the household's, designated as the
     * trust's return designates it (YearIncome.SlipPaid).
     */
    private final Map<TrustSlip, YearIncome.SlipPaid> dependantsSlips = new HashMap<>();
    /**
     * What's booked of each trust's payouts to the household (TrustPaying): each row's income, and each payment's cash,
     * the only record of them, each updated with exactly what's posted.
     */
    private final Map<TrustId, Map<RowKey, Money>> incomeBooked = new HashMap<>();

    private final Map<TrustId, Map<PaidTo, Money>> paidBooked = new HashMap<>();
    /** What rebook found moving that a dividend typed when it's paid can't move: checkTrustsPaid's to report. */
    private final List<String> fallen = new ArrayList<>();

    /**
     * A row of a trust's payouts, as the household books its income: the payer, day and type of the dividend it's paid
     * out of, the beneficiary paid it (or whose income what's kept is), whose income it is (the beneficiary's, or a
     * contributor's a rule attributes it to), whether it's paid, kept or paid to a dependant, and the slip it's on and
     * whether it's split income (TrustSlipPart).
     */
    @Builder
    private record RowKey(
            CorporationId payerId,
            LocalDate date,
            DividendType type,
            PersonId personId,
            PersonId taxpayerId,
            TrustPayout.Kind kind,
            TrustSlipPart slipPart) {

        static RowKey of(TrustPayout p) {
            return RowKey.builder()
                    .payerId(p.payerId())
                    .date(p.date())
                    .type(p.type())
                    .personId(p.personId().requirePerson())
                    .taxpayerId(p.taxpayerId().requirePerson())
                    .kind(p.kind())
                    .slipPart(p.slipPart())
                    .build();
        }

        boolean split() {
            return slipPart.split();
        }

        /** The trust's slip to the taxpayer this row is on (YearIncome's tally groups the year's by it). */
        TrustSlip slip(TrustId trustId) {
            return TrustSlip.builder()
                    .personId(taxpayerId)
                    .trustId(PayerId.of(trustId.value()))
                    .part(slipPart.slip())
                    .build();
        }

        /** The payment this row is a part of: the beneficiary's of the payer's dividends that day. */
        PaidTo payment() {
            return PaidTo.builder()
                    .payerId(payerId)
                    .date(date)
                    .personId(personId)
                    .build();
        }

        /** The beneficiary's own payout to a dependant: it leaves the plan, the household books none of it. */
        boolean dependantsOwn() {
            return kind == TrustPayout.Kind.TO_DEPENDANT && taxpayerId.equals(personId);
        }
    }

    /**
     * A payment a trust makes a beneficiary out of a payer's dividends on a day: one payment whatever its types (each a
     * designation, s. 104(19)) and whoever's income its parts are (an attribution moves income, not money).
     */
    @Builder
    private record PaidTo(CorporationId payerId, LocalDate date, PersonId personId) {}

    /** What the trust pays through a day past what's booked: each row's income moved, each payment's cash. */
    @Builder
    private record Changes(Map<RowKey, Money> income, Map<PaidTo, Money> paid) {

        Changes {
            income = Maps.copyOf(income);
            paid = Maps.copyOf(paid);
        }

        boolean isEmpty() {
            return income.isEmpty() && paid.isEmpty();
        }
    }

    /**
     * Books what the trust pays the household through the day (TrustPaying: as its T3 decides it, on what it received
     * of the funding so far), past what's booked of it, dated the day: each payment's cash into the cash-flow account,
     * credited to the beneficiary paid it; each row's income the income of whom it is, taxed with the payment's cash;
     * the cash past the payment's income a payment of capital; what it keeps that's a contributor's, and what's
     * attributed of a dependant's, income no money comes with; split income to the household's tax, and for s.
     * 74.4(2)(g). Each dividend is typed when it's paid (PoolUse), so a draw or a top-up only adds to what the trust
     * received: no payment's cash falls, and no row's income moves past the cash it's paid with (checkTrustsPaid).
     * Returns the cash booked, by beneficiary.
     */
    Map<PersonId, Money> rebook(TrustId trustId, LocalDate date) {
        var changes = changes(trustId, date, trustReceipts(null));
        changes.paid().forEach((payment, moved) -> {
            if (moved.isLessThan(Money.ZERO)) {
                fallen.add("%s's payment %s fell by %s on %s".formatted(trustId, payment, moved, date));
            }
        });
        var left = new HashMap<>(changes.paid());
        changes.income().forEach((key, moved) -> {
            if (key.kind() == TrustPayout.Kind.PAID) {
                Money rest = left.getOrDefault(key.payment(), Money.ZERO);
                Money withCash = moved.isGreaterThan(Money.ZERO) ? moved.min(rest) : Money.ZERO;
                left.put(key.payment(), rest.minus(withCash));
                if (withCash.isGreaterThan(Money.ZERO)) {
                    booked.book(paidOut(trustId, key, withCash, date, TaxCharacter.fromTrust(key.type())));
                }
                if (!moved.equals(withCash)) {
                    fallen.add("%s's row %s moved by %s on %s with %s of cash"
                            .formatted(trustId, key, moved, date, withCash));
                }
                countIncome(trustId, key, moved);
            } else {
                postWithoutCash(trustId, key, moved, date);
            }
            incomeBooked.computeIfAbsent(trustId, _ -> new HashMap<>()).merge(key, moved, Money::plus);
        });
        // The payment's cash past its income: a payment of capital (past the trust's income, s. 104(13)(a)).
        left.forEach((payment, rest) -> {
            if (rest.isGreaterThan(Money.ZERO)) {
                booked.book(capitalPaid(trustId, payment, rest, date));
            }
        });
        var cash = new LinkedHashMap<PersonId, Money>();
        changes.paid().forEach((payment, moved) -> {
            paidBooked.computeIfAbsent(trustId, _ -> new HashMap<>()).merge(payment, moved, Money::plus);
            cash.merge(payment.personId(), moved, Money::plus);
        });
        return cash;
    }

    /** What the trust pays through the day on these receipts, past what's booked of it. */
    private Changes changes(TrustId trustId, LocalDate date, List<TrustReceipt> receipts) {
        var income = new LinkedHashMap<RowKey, Money>();
        var paid = new LinkedHashMap<PaidTo, Money>();
        for (var p : funding.trustPaying().paid(trustId, date, receipts)) {
            // A corporation's payout is its own year's (CorporateFlow.FromTrust), booked in step with these draws on
            // the corporations' side (LockstepFunding).
            if (p.toCorporation()) {
                continue;
            }
            var key = RowKey.of(p);
            income.merge(key, p.income(), Money::plus);
            if (key.kind() == TrustPayout.Kind.PAID) {
                paid.merge(key.payment(), p.amount(), Money::plus);
            }
        }
        var rowsBooked = incomeBooked.getOrDefault(trustId, Map.of());
        var paymentsBooked = paidBooked.getOrDefault(trustId, Map.of());
        var incomeMoved = new LinkedHashMap<RowKey, Money>();
        var keys = new LinkedHashSet<>(income.keySet());
        keys.addAll(rowsBooked.keySet());
        for (var key : keys) {
            if (!key.date().isAfter(date)) {
                Money moved = income.getOrDefault(key, Money.ZERO).minus(rowsBooked.getOrDefault(key, Money.ZERO));
                if (!moved.equals(Money.ZERO)) {
                    incomeMoved.put(key, moved);
                }
            }
        }
        var paidMoved = new LinkedHashMap<PaidTo, Money>();
        var payments = new LinkedHashSet<>(paid.keySet());
        payments.addAll(paymentsBooked.keySet());
        for (var payment : payments) {
            if (!payment.date().isAfter(date)) {
                Money moved =
                        paid.getOrDefault(payment, Money.ZERO).minus(paymentsBooked.getOrDefault(payment, Money.ZERO));
                if (!moved.equals(Money.ZERO)) {
                    paidMoved.put(payment, moved);
                }
            }
        }
        return Changes.builder().income(incomeMoved).paid(paidMoved).build();
    }

    /** Whether any trust holds a class of the corporation already drawn on, topped up, or among {@code classes}. */
    boolean hasTrusts(CorporationId corporationId, Collection<FundingClass> classes) {
        if (hasTrustHolder(onClasses.get(corporationId)) || hasTrustHolder(topUpsOnClasses.get(corporationId))) {
            return true;
        }
        for (var c : classes) {
            if (c.heldByTrusts()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasTrustHolder(@Nullable Map<FundingClass, ?> byClass) {
        if (byClass == null || byClass.isEmpty()) {
            return false;
        }
        for (var c : byClass.keySet()) {
            if (c.heldByTrusts()) {
                return true;
            }
        }
        return false;
    }

    /**
     * What the trusts holding the corporation's classes would pay each beneficiary, with the trial, past what's booked:
     * the cash rebook would book.
     */
    Map<PersonId, Money> trialCash(DividendTrial trial) {
        var target = trusts(trial.corporationId(), trial);
        if (target.isEmpty()) {
            return Map.of();
        }
        var receipts = trustReceipts(trial);
        var cash = new LinkedHashMap<PersonId, Money>();
        for (var trust : target) {
            changes(trust, trial.date(), receipts)
                    .paid()
                    .forEach((payment, moved) -> cash.merge(payment.personId(), moved, Money::plus));
        }
        cash.values().removeIf(Money::isZero);
        return cash;
    }

    /**
     * What the trusts holding the corporation's classes would pay each taxpayer, or keep as theirs, with the trial,
     * past what's booked, as income by type: trustId → personId → the slip part it's on → what (a fill's trial,
     * DividendSplit.throughTrustsWith; the return designates it with what's booked on the slip).
     */
    Map<TrustId, Map<PersonId, Map<TrustSlipPart, Dividends>>> trialIncome(DividendTrial trial) {
        return trialPayouts(trial).income();
    }

    /**
     * What the trusts would pay with the trial, past what's booked: the taxpayers' income (trialIncome), and the
     * corporation's split income through the trusts with the trial's rows counted as booked ones are (countSplit), a
     * dependant's own too.
     */
    TrialPayouts trialPayouts(DividendTrial trial) {
        var target = trusts(trial.corporationId(), trial);
        var split = new LinkedHashMap<PersonId, Map<TrustSlip, Dividends>>();
        splitThroughTrusts
                .getOrDefault(trial.corporationId(), Map.of())
                .forEach((personId, bySlip) -> split.put(personId, new LinkedHashMap<>(bySlip)));
        if (target.isEmpty()) {
            return TrialPayouts.builder().income(Map.of()).split(split).build();
        }
        var receipts = trustReceipts(trial);
        var income = new LinkedHashMap<TrustId, Map<PersonId, Map<TrustSlipPart, Dividends>>>();
        for (var trust : target) {
            changes(trust, trial.date(), receipts).income().forEach((key, moved) -> {
                if (!key.dependantsOwn()) {
                    income.computeIfAbsent(trust, _ -> new LinkedHashMap<>())
                            .computeIfAbsent(key.taxpayerId(), _ -> new LinkedHashMap<>())
                            .merge(key.slipPart(), Dividends.of(key.type(), moved), Dividends::plus);
                }
                if (key.split() && !moved.equals(Money.ZERO)) {
                    countSplit(split, trust, key, Dividends.of(key.type(), moved));
                }
            });
        }
        return TrialPayouts.builder().income(income).split(split).build();
    }

    /**
     * @param income trustId → taxpayer → slip part → what the trial's payouts make theirs (trialIncome)
     * @param split  personId → slip → the corporation's split income through the trusts, booked and the trial's
     */
    @Builder
    record TrialPayouts(
            Map<TrustId, Map<PersonId, Map<TrustSlipPart, Dividends>>> income,
            Map<PersonId, Map<TrustSlip, Dividends>> split) {

        TrialPayouts {
            income = Maps.copyOf(income);
            split = Maps.copyOf(split);
        }
    }

    /** What the trust keeps that's a contributor's, or pays a dependant: income no money comes with, if anyone's here. */
    private void postWithoutCash(TrustId trustId, RowKey key, Money income, LocalDate date) {
        if (!key.dependantsOwn()) {
            booked.book(deemed(trustId, key, income, date));
            countIncome(trustId, key, income);
            return;
        }
        var dividend = Dividends.of(key.type(), income);
        dependantsSlips.merge(
                key.slip(trustId), YearIncome.SlipPaid.of(key.slipPart(), dividend), YearIncome.SlipPaid::plus);
        if (key.split()) {
            countSplit(trustId, key, dividend);
        }
    }

    /**
     * The slip a dependant's own payouts are on, their totals as paid (s. 74.4(2)(g) reads what it designates of their
     * split income), if any.
     */
    Optional<YearIncome.SlipPaid> findDependantsSlip(TrustSlip slip) {
        return Optional.ofNullable(dependantsSlips.get(slip));
    }

    private void countSplit(TrustId trustId, RowKey key, Dividends income) {
        countSplit(splitThroughTrusts.computeIfAbsent(key.payerId(), _ -> new LinkedHashMap<>()), trustId, key, income);
    }

    /** The row's split income in its payer's split income through the trusts: its beneficiary's, on its slip. */
    private static void countSplit(
            Map<PersonId, Map<TrustSlip, Dividends>> split, TrustId trustId, RowKey key, Dividends income) {
        split.computeIfAbsent(key.personId(), _ -> new LinkedHashMap<>())
                .merge(key.slip(trustId), income, Dividends::plus);
    }

    /** The row's income in the taxpayer's income so far, and their split income where it's that. */
    private void countIncome(TrustId trustId, RowKey key, Money income) {
        if (income.equals(Money.ZERO)) {
            return;
        }
        booked.receivedThroughTrust(key.taxpayerId(), income);
        if (key.split()) {
            tax.addSplit(year, key.personId(), SplitDividends.of(key.type(), income));
            countSplit(trustId, key, Dividends.of(key.type(), income));
        }
    }

    private HouseholdFlow.Income paidOut(
            TrustId trustId, RowKey key, Money amount, LocalDate date, TaxCharacter character) {
        return HouseholdFlow.Income.builder()
                .date(date)
                .amount(amount)
                .toAccountId(cashFlowAccountId)
                .personId(key.taxpayerId())
                .gross(amount)
                .withheld(Money.ZERO)
                .deductions(TaxableAmounts.NONE)
                .origin(FlowOrigin.STRATEGY)
                .character(character)
                .trustId(trustId)
                .trustSlipPart(key.slipPart())
                .build();
    }

    /** A payment's cash past its income: no one's income, credited to the beneficiary. */
    private HouseholdFlow.Income capitalPaid(TrustId trustId, PaidTo payment, Money amount, LocalDate date) {
        return HouseholdFlow.Income.builder()
                .date(date)
                .amount(amount)
                .toAccountId(cashFlowAccountId)
                .personId(payment.personId())
                .gross(amount)
                .withheld(Money.ZERO)
                .deductions(TaxableAmounts.NONE)
                .origin(FlowOrigin.STRATEGY)
                .character(TaxCharacter.NON_TAXABLE)
                .trustId(trustId)
                .build();
    }

    private static HouseholdFlow.DeemedIncome deemed(TrustId trustId, RowKey key, Money amount, LocalDate date) {
        return HouseholdFlow.DeemedIncome.builder()
                .date(date)
                .amount(amount)
                .personId(key.taxpayerId())
                .character(TaxCharacter.fromTrust(key.type()))
                .trustId(trustId)
                .trustSlipPart(key.slipPart())
                .build();
    }

    /**
     * Books what every trust the ledger books for pays out through the day (rebook): those holding a class drawn on and
     * those it booked a known dividend's payouts for. Returns the cash booked, by whose income it is.
     */
    Map<PersonId, Money> rebookAll(LocalDate date) {
        var cash = new LinkedHashMap<PersonId, Money>();
        booksFor()
                .forEach(trust -> rebook(trust, date).forEach((person, paid) -> cash.merge(person, paid, Money::plus)));
        return cash;
    }

    /** The trusts the ledger books for: those holding a class drawn on or topped up, and those it booked payouts of. */
    private Set<TrustId> booksFor() {
        var trusts = new LinkedHashSet<>(incomeBooked.keySet());
        trusts.addAll(paidBooked.keySet());
        for (var byClass : List.of(onClasses, topUpsOnClasses)) {
            byClass.values()
                    .forEach(classes -> classes.keySet()
                            .forEach(c -> c.others()
                                    .keySet()
                                    .forEach(holder -> holder.findTrust().ifPresent(trusts::add))));
        }
        return trusts;
    }

    /**
     * That what's booked of each trust's payouts is what its T3 pays through the day, each row's income and each
     * payment's cash exactly, and that no payment's cash fell, nor a row's income moved past its cash: the year's last
     * check, once its draws are in. Throws where it isn't.
     */
    void checkTrustsPaid(LocalDate date) {
        if (!fallen.isEmpty()) {
            throw new IllegalStateException("A trust's payout moved after it was paid: " + fallen);
        }
        for (var trust : booksFor()) {
            var changes = changes(trust, date, trustReceipts(null));
            if (!changes.isEmpty()) {
                throw new IllegalStateException(
                        "What's booked of %s's payouts isn't its T3's on %s: %s".formatted(trust, date, changes));
            }
        }
    }

    /** Books what the trusts holding some of the corporation's classes drawn on pay out so far (rebook). */
    Map<PersonId, Money> rebookTrusts(CorporationId corporationId, LocalDate date) {
        var cash = new LinkedHashMap<PersonId, Money>();
        trusts(corporationId, null)
                .forEach(trust -> rebook(trust, date).forEach((person, paid) -> cash.merge(person, paid, Money::plus)));
        return cash;
    }

    /** The trusts holding some of the corporation's classes drawn on or topped up, the trial's among them. */
    private Set<TrustId> trusts(CorporationId corporationId, @Nullable DividendTrial trial) {
        var classes = new LinkedHashSet<FundingClass>();
        classes.addAll(onClasses.getOrDefault(corporationId, Map.of()).keySet());
        classes.addAll(topUpsOnClasses.getOrDefault(corporationId, Map.of()).keySet());
        if (trial != null) {
            classes.addAll(trial.draws().keySet());
            classes.addAll(trial.topUps().keySet());
        }
        var trusts = new LinkedHashSet<TrustId>();
        classes.forEach(
                c -> c.others().keySet().forEach(holder -> holder.findTrust().ifPresent(trusts::add)));
        return trusts;
    }

    /**
     * What the trusts received of the funding's dividends on the classes so far, by payer, day and type: each one's
     * part of each class's draws and top-ups, as the corporation books it (the split's toOthers, the same iteration);
     * with the trial's too, as though declared.
     */
    private List<TrustReceipt> trustReceipts(@Nullable DividendTrial trial) {
        var amounts = new LinkedHashMap<TrustReceipt, Money>();
        var corporations = new LinkedHashSet<>(onClasses.keySet());
        corporations.addAll(topUpsOnClasses.keySet());
        if (trial != null) {
            corporations.add(trial.corporationId());
        }
        for (var corporationId : corporations) {
            var tried = trial != null && trial.corporationId().equals(corporationId) ? trial : null;
            var capacity = funding.capacity(corporationId, lastDay);
            var typed = typing.others(corporationId, tried);
            var topUpsTyped = typing.topUps(corporationId);
            if (tried != null) {
                var on = tried.topUpOn();
                if (on != null) {
                    topUpsTyped = topUpsTyped.withOnClass(on, tried.date(), tried.topUp());
                }
            }
            for (var toHolder : TypedDividends.toOthers(capacity, typed, topUpsTyped)) {
                var trust = toHolder.holderId().findTrust();
                if (trust.isPresent()) {
                    receive(amounts, trust.get(), corporationId, toHolder.date(), toHolder.dividends());
                }
            }
        }
        var receipts = new ArrayList<TrustReceipt>();
        amounts.forEach(
                (key, amount) -> receipts.add(key.toBuilder().amount(amount).build()));
        return receipts;
    }

    private static void receive(
            Map<TrustReceipt, Money> amounts, TrustId trust, CorporationId payer, LocalDate day, Dividends received) {
        for (var type : DividendType.values()) {
            Money ofType = received.amountOf(type);
            if (ofType.isPositive()) {
                var key = TrustReceipt.builder()
                        .trustId(trust)
                        .payerId(payer)
                        .date(day)
                        .type(type)
                        .amount(Money.ZERO)
                        .build();
                amounts.merge(key, ofType, Money::plus);
            }
        }
    }

    /** The taxpayers received this of a dividend declared on the class on the day, other than a top-up. */
    void drawnOn(CorporateSource source, FundingClass c, LocalDate date, Money toTaxpayers) {
        onClass(onClasses, source, c, date, toTaxpayers);
    }

    /** The taxpayers received this of a top-up declared on the class on the day. */
    void toppedUpOn(CorporateSource source, FundingClass c, LocalDate date, Money toTaxpayers) {
        onClass(topUpsOnClasses, source, c, date, toTaxpayers);
    }

    private static void onClass(
            Map<CorporationId, Map<FundingClass, SortedMap<LocalDate, Money>>> paid,
            CorporateSource source,
            FundingClass c,
            LocalDate date,
            Money toTaxpayers) {
        paid.computeIfAbsent(source.corporationId(), _ -> new LinkedHashMap<>())
                .computeIfAbsent(c, _ -> new TreeMap<>())
                .merge(date, toTaxpayers, Money::plus);
    }

    /** The corporation's split income through the trusts, as paid (splitThroughTrusts). */
    Map<PersonId, Map<TrustSlip, Dividends>> splitThroughTrusts(CorporationId corporationId) {
        return splitThroughTrusts.getOrDefault(corporationId, Map.of());
    }
}
