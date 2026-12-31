package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SpousalLoanId;
import com.jagsits.financial.planning.household.projector.HouseholdFlow.Funder;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * Attribution rules: ITA s. 74.1(1), 74.2(1), 74.5(2), 74.5(3). Each owner holds their ownerShare of everything in the
 * account (its value and cost base, what goes in and comes out); within each owner's part, who funded what share of
 * its units (directly as a person or through a named direct spousal loan). An owner's identical units share one cost
 * base (s. 47(1)), so each funder's part of a gain or loss is their share of the units, never their own cost's. The
 * opening balance is each owner's own unless seeded by pre-start spousal loans; a deposit is funded as its money was (a
 * person's income, the funders of the account it came from, or a spousal loan); income reinvested is the owner's own, so
 * income on attributed income isn't attributed. The year is cut where the law cuts it (a death, an absence from Canada,
 * a separation): each piece's income is kept apart, to be dated at its last day, and each sale on its own day.
 */
final class Funders {

    private Map<PersonId, Rate> owners;
    private Map<PersonId, Ratio> ownerRatios;
    private Map<PersonId, Shares> values;
    /** Each piece's last day, in order, the last the year's. */
    private List<LocalDate> ends = List.of(LocalDate.MAX);
    /** This year's sales, realizations in place and deemed dispositions, in order. */
    private final List<Sale> sales = new ArrayList<>();
    /** This year's in-kind charitable donations with positive capital gains (ITA s. 38(a.1)). */
    private final List<GiftedSale> giftedSales = new ArrayList<>();
    /**
     * The year's income while every part was its owner's own (before a spouse's money came in).
     */
    private WorkingMoney earnedOwn = WorkingMoney.ZERO;

    private boolean own;
    /**
     * How many times it's changed: what the year's income read of it moves with it.
     */
    private int version;

    Funders(Map<PersonId, Rate> owners, Money value) {
        own(owners, value.toWorking());
    }

    private void own(Map<PersonId, Rate> owners, WorkingMoney value) {
        own = true;
        this.owners = new LinkedHashMap<>(owners);
        ownerRatios = new LinkedHashMap<>();
        values = new LinkedHashMap<>();
        owners.forEach((owner, share) -> {
            ownerRatios.put(owner, Ratio.of(share));
            values.put(owner, new Shares(Funder.of(owner), value.times(share)));
        });
    }

    /** Seeds a solely-owned account at plan start with opening pre-start loan funding shares. */
    void seed(PersonId owner, Map<Funder, WorkingMoney> opening) {
        if (opening.isEmpty() || (opening.size() == 1 && opening.containsKey(Funder.of(owner)))) {
            return;
        }
        own = false;
        version++;
        values.put(owner, new Shares(opening));
    }

    static Map<Funder, Ratio> by(PersonId person) {
        return Map.of(Funder.of(person), Ratio.ONE);
    }

    static Map<Funder, Ratio> byLoan(PersonId lender, SpousalLoanId loanId) {
        return Map.of(Funder.loan(lender, loanId), Ratio.ONE);
    }

    static Map<Funder, Ratio> byShares(Map<PersonId, Rate> shares) {
        var exact = new LinkedHashMap<Funder, Ratio>();
        shares.forEach((person, share) -> exact.put(Funder.of(person), Ratio.of(share)));
        return exact;
    }

    static Map<Funder, Ratio> byAmounts(Map<PersonId, Money> amounts) {
        Money total = amounts.values().stream().collect(Money.summing());
        if (!total.isPositive()) {
            return Map.of();
        }
        var shares = new LinkedHashMap<Funder, Ratio>();
        amounts.forEach((person, amount) -> {
            if (amount.isPositive()) {
                shares.put(Funder.of(person), Ratio.of(amount, total));
            }
        });
        return shares;
    }

    /** @param ends each piece's last day, in order, the last December 31 */
    void startYear(List<LocalDate> ends) {
        this.ends = ends;
        sales.clear();
        giftedSales.clear();
        earnedOwn = WorkingMoney.ZERO;
        values.values().forEach(Shares::startYear);
        version++;
    }

    List<LocalDate> ends() {
        return ends;
    }

    private int piece(LocalDate date) {
        int i = 0;
        while (i < ends.size() - 1 && date.isAfter(ends.get(i))) {
            i++;
        }
        return i;
    }

    boolean isOwn() {
        return own;
    }

    int version() {
        return version;
    }

    Map<Funder, Ratio> composition() {
        if (own) {
            var owned = new LinkedHashMap<Funder, Ratio>();
            ownerRatios.forEach((owner, share) -> owned.put(Funder.of(owner), share));
            return owned;
        }
        var shares = new LinkedHashMap<Funder, Ratio>();
        ownerRatios.forEach((owner, share) -> getRequired(values, owner)
                .raw
                .keySet()
                .forEach(funder -> shares.merge(
                        funder, share.times(getRequired(values, owner).share(funder)), Ratio::plus)));
        return shares;
    }

    /** Each owner's part, who funded it by share. */
    Map<PersonId, Map<Funder, Ratio>> compositionByOwner() {
        var byOwner = new LinkedHashMap<PersonId, Map<Funder, Ratio>>();
        owners.keySet().forEach(owner -> {
            var shares = new LinkedHashMap<Funder, Ratio>();
            if (own) {
                shares.put(Funder.of(owner), Ratio.ONE);
            } else {
                var part = getRequired(values, owner);
                part.raw.keySet().forEach(funder -> shares.put(funder, part.share(funder)));
            }
            byOwner.put(owner, shares);
        });
        return byOwner;
    }

    /** `earnedSoFar` is the year's income, read when it's the first money in that isn't its owners' own. */
    void deposited(Money value, Money amount, Map<Funder, Ratio> by, Supplier<Money> earnedSoFar) {
        if (!amount.isPositive()
                || (own
                        && owners.size() == 1
                        && by.size() == 1
                        && by.containsKey(Funder.of(owners.keySet().iterator().next())))) {
            return;
        }
        version++;
        if (own) {
            earnedOwn = earnedSoFar.get().toWorking();
            own = false;
        }
        owners.forEach((owner, share) -> getRequired(values, owner).add(value.times(share), amount.times(share), by));
    }

    /** Earned over the days from {@code from} to before {@code to}, shared among the pieces by their days in it. */
    void earned(Money earnedAmount, LocalDate from, LocalDate to) {
        if (own) {
            return;
        }
        version++;
        int first = piece(from);
        int last = piece(to.minusDays(1));
        long days = ChronoUnit.DAYS.between(from, to);
        WorkingMoney amount = earnedAmount.toWorking();
        WorkingMoney left = amount;
        for (int i = first; i <= last; i++) {
            WorkingMoney part = left;
            if (i < last) {
                LocalDate start = i == first ? from : ends.get(i - 1).plusDays(1);
                long in = ChronoUnit.DAYS.between(start, ends.get(i).plusDays(1));
                part = amount.proRata(BigDecimal.valueOf(in), BigDecimal.valueOf(days));
                left = left.minus(part);
            }
            WorkingMoney theirs = part;
            int at = i;
            owners.forEach((owner, share) -> getRequired(values, owner).earn(at, theirs.times(share)));
        }
    }

    /**
     * Income reinvested, each owner's part's their own: {@code value} is the account's after it.
     */
    void reinvested(Money value, Money amount) {
        if (own) {
            return;
        }
        version++;
        owners.forEach((owner, share) ->
                getRequired(values, owner).add(value.minus(amount).times(share), amount.times(share), by(owner)));
    }

    /**
     * @param bondsProceeds of {@code amount}, what came from bonds
     * @param bondsCost     the bonds' cost base it took off, shared among the owners as their cost removed is
     */
    void sold(Money amount, Map<PersonId, Money> costRemoved, Money bondsProceeds, Money bondsCost, LocalDate date) {
        Money allRemoved = Money.sum(costRemoved.values());
        var byOwner = new LinkedHashMap<PersonId, Sold>();
        owners.forEach((owner, share) -> {
            Money cost = costRemoved.getOrDefault(owner, Money.ZERO);
            WorkingMoney ownBondsCost =
                    allRemoved.isPositive() ? bondsCost.proRata(cost, allRemoved) : WorkingMoney.ZERO;
            byOwner.put(
                    owner,
                    sold(
                            owner,
                            amount.times(share).minus(cost.toWorking()),
                            bondsProceeds.times(share).minus(ownBondsCost)));
        });
        sold(date, byOwner, true);
    }

    /** One owner's units sold (their share of a sale, or alone): their gain, shared among their funders. */
    void soldBy(PersonId owner, Money proceeds, Money cost, Money bondsProceeds, Money bondsCost, LocalDate date) {
        sold(
                date,
                Map.of(
                        owner,
                        sold(
                                owner,
                                proceeds.minus(cost).toWorking(),
                                bondsProceeds.minus(bondsCost).toWorking())),
                false);
    }

    /**
     * Gains and losses per owner from an in-kind gift's s. 38(b) dispositions, already evaluated at each owner's cost
     * base and split by asset class.
     */
    void soldGains(LocalDate date, Map<PersonId, Money> gains, Map<PersonId, Money> onBonds) {
        if (gains.isEmpty() && onBonds.isEmpty()) {
            return;
        }
        var byOwner = new LinkedHashMap<PersonId, Sold>();
        owners.keySet().forEach(owner -> {
            Money gain = gains.getOrDefault(owner, Money.ZERO);
            Money bonds = onBonds.getOrDefault(owner, Money.ZERO);
            if (!gain.isZero() || !bonds.isZero()) {
                byOwner.put(owner, sold(owner, gain.toWorking(), bonds.toWorking()));
            }
        });
        if (!byOwner.isEmpty()) {
            sold(date, byOwner, true);
        }
    }

    /** Positive gains from an in-kind gift of securities under s. 38(a.1), attributed on their sale date. */
    void soldGifted(LocalDate date, Map<PersonId, Money> gains) {
        if (gains.isEmpty()) {
            return;
        }
        var byOwner = new LinkedHashMap<PersonId, GiftedSold>();
        gains.forEach((owner, gain) -> {
            if (gain.isPositive()) {
                byOwner.put(
                        owner,
                        GiftedSold.builder().gain(gain).funders(unitsOf(owner)).build());
            }
        });
        if (!byOwner.isEmpty()) {
            version++;
            giftedSales.add(GiftedSale.builder().date(date).byOwner(byOwner).build());
        }
    }

    private Sold sold(PersonId owner, WorkingMoney gain, WorkingMoney onBonds) {
        return Sold.builder()
                .gain(gain)
                .onBonds(onBonds)
                .funders(unitsOf(owner))
                .build();
    }

    private void sold(LocalDate date, Map<PersonId, Sold> byOwner, boolean inEarnings) {
        version++;
        sales.add(Sale.builder()
                .date(date)
                .byOwner(byOwner)
                .inEarnings(inEarnings)
                .build());
    }

    /**
     * Each funder's share of the owner's units: those a sale takes, all at the owner's one cost base (s. 47(1)). A part
     * worth nothing is the owner's own.
     */
    private Map<Funder, Ratio> unitsOf(PersonId owner) {
        var value = getRequired(values, owner);
        var shares = new LinkedHashMap<Funder, Ratio>();
        value.raw.keySet().forEach(funder -> {
            Ratio share = value.share(funder);
            if (share.isPositive()) {
                shares.put(funder, share);
            }
        });
        return shares.isEmpty() ? by(owner) : shares;
    }

    void passedTo(PersonId heir, Money value) {
        version++;
        own(Map.of(heir, Rate.ONE), value.toWorking());
    }

    Snapshot snapshot() {
        var valuesCopy = new LinkedHashMap<PersonId, Shares.SharesSnapshot>(values.size());
        values.forEach((owner, shares) -> valuesCopy.put(owner, shares.snapshot()));
        return new Snapshot(new LinkedHashMap<>(owners), new LinkedHashMap<>(ownerRatios), valuesCopy, own, version);
    }

    void restore(Snapshot snapshot) {
        owners = new LinkedHashMap<>(snapshot.owners);
        ownerRatios = new LinkedHashMap<>(snapshot.ownerRatios);
        values = new LinkedHashMap<>(snapshot.values.size());
        snapshot.values.forEach((owner, saved) -> values.put(owner, Shares.fromSnapshot(saved)));
        ends = List.of(LocalDate.MAX);
        sales.clear();
        giftedSales.clear();
        earnedOwn = WorkingMoney.ZERO;
        own = snapshot.own;
        version = snapshot.version;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private final Map<PersonId, Rate> owners;
        private final Map<PersonId, Ratio> ownerRatios;
        private final Map<PersonId, Shares.SharesSnapshot> values;
        private final boolean own;
        private final int version;
    }

    /**
     * A gain or loss realized by selling and buying back: each owner's their ownerShare of it (each holds that share of
     * what was sold), shared among their funders by each one's share of the units (all of one owner's units at one
     * cost base, s. 47(1)).
     */
    void realized(Money gain, Money onBonds, LocalDate date) {
        if (gain.isZero() && onBonds.isZero()) {
            return;
        }
        var byOwner = new LinkedHashMap<PersonId, Sold>();
        owners.forEach((owner, share) -> byOwner.put(owner, sold(owner, gain.times(share), onBonds.times(share))));
        sold(date, byOwner, true);
    }

    /**
     * Each piece's (by {@link #ends}) part of its income by owner, then who funded it: the year's income as it was
     * earned, or before any, as the account stands (all in the last piece). Whose return each goes on is the spousal
     * attribution calculator's to say.
     */
    List<Map<PersonId, Map<Funder, Ratio>>> incomeParts() {
        var parts = new ArrayList<Map<PersonId, Map<Funder, Ratio>>>();
        ends.forEach(_ -> parts.add(new LinkedHashMap<>()));
        var lastPart = parts.getLast();
        if (own) {
            ownerRatios.forEach((owner, share) -> lastPart.put(owner, Map.of(Funder.of(owner), share)));
            return parts;
        }
        var amounts = new ArrayList<Map<PersonId, Map<Funder, WorkingMoney>>>();
        for (int i = 0; i < ends.size(); i++) {
            int at = i;
            var piece = new LinkedHashMap<PersonId, Map<Funder, WorkingMoney>>();
            owners.forEach((owner, share) -> {
                var theirs = piece.computeIfAbsent(owner, _ -> new LinkedHashMap<>());
                if (at == 0) {
                    theirs.merge(Funder.of(owner), earnedOwn.times(share), WorkingMoney::plus);
                }
                getRequired(values, owner)
                        .earned(at)
                        .forEach((funder, amount) -> theirs.merge(funder, amount, WorkingMoney::plus));
            });
            amounts.add(piece);
        }
        WorkingMoney total = WorkingMoney.ZERO;
        for (var piece : amounts) {
            for (var byFunder : piece.values()) {
                total = total.plus(WorkingMoney.sum(byFunder.values()));
            }
        }
        if (total.isPositive()) {
            WorkingMoney all = total;
            for (int i = 0; i < ends.size(); i++) {
                var part = parts.get(i);
                amounts.get(i).forEach((owner, byFunder) -> {
                    var theirs = new LinkedHashMap<Funder, Ratio>();
                    byFunder.forEach((funder, amount) -> theirs.put(funder, Ratio.of(amount, all)));
                    part.put(owner, theirs);
                });
            }
            return parts;
        }
        ownerRatios.forEach((owner, share) -> {
            var theirs = new LinkedHashMap<Funder, Ratio>();
            getRequired(values, owner)
                    .raw
                    .keySet()
                    .forEach(funder -> theirs.put(
                            funder, share.times(getRequired(values, owner).share(funder))));
            lastPart.put(owner, theirs);
        });
        return parts;
    }

    /** This year's sales, realizations in place and deemed dispositions, in order. */
    List<Sale> sales() {
        return sales;
    }

    /** This year's in-kind charitable donations with positive capital gains (s. 38(a.1)), in order. */
    List<GiftedSale> giftedSales() {
        return giftedSales;
    }

    /** Of {@link #earningsSaleGains}, bonds'. */
    Money earningsSaleGainsOnBonds() {
        return Money.sum(
                sales.stream().filter(Sale::inEarnings).map(Sale::onBonds).toList());
    }

    /** This year's sales and realizations included in account earnings, each at the cent. */
    Money earningsSaleGains() {
        return Money.sum(sales.stream().filter(Sale::inEarnings).map(Sale::gain).toList());
    }

    /**
     * A sale (of an owner's units, or of the account's, each owner their share), a realization in place or a deemed
     * disposition, on its day: each owner's part of it; {@code inEarnings} when its gain was booked into account
     * earnings rather than taxed to one owner alone.
     */
    @Builder
    record Sale(LocalDate date, Map<PersonId, Sold> byOwner, boolean inEarnings) {

        Sale {
            byOwner = Collections.unmodifiableMap(new LinkedHashMap<>(byOwner));
        }

        /** Its gain or loss at the cent: its owners' parts added. */
        Money gain() {
            return WorkingMoney.sum(byOwner.values().stream().map(Sold::gain).toList())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }

        /** Of its gain, bonds' (Schedule 3 line 15300). */
        Money onBonds() {
            return WorkingMoney.sum(byOwner.values().stream().map(Sold::onBonds).toList())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
    }

    /**
     * One owner's part of a sale: their gain or loss at their own cost base, of it bonds' (each funder taken to hold a
     * slice of every holding), and each funder's share of the units it took.
     */
    @Builder
    record Sold(WorkingMoney gain, WorkingMoney onBonds, Map<Funder, Ratio> funders) {

        Sold {
            funders = Collections.unmodifiableMap(new LinkedHashMap<>(funders));
        }
    }

    /** An in-kind donation's positive s. 38(a.1) gains on its day, by owner. */
    @Builder
    record GiftedSale(LocalDate date, Map<PersonId, GiftedSold> byOwner) {

        GiftedSale {
            byOwner = Collections.unmodifiableMap(new LinkedHashMap<>(byOwner));
        }
    }

    /** One owner's positive s. 38(a.1) gain on an in-kind donation, with each funder's share of the units it took. */
    @Builder
    record GiftedSold(Money gain, Map<Funder, Ratio> funders) {

        GiftedSold {
            funders = Collections.unmodifiableMap(new LinkedHashMap<>(funders));
        }
    }

    /**
     * Who funded one owner's part, as amounts in proportion to their shares (only their ratios mean anything: a
     * deposit adds at the part's current value's scale, so growth costs nothing), and the income each funder's share
     * earned this year: an amount per unit added up over the year, each funder's taken as their amount changes (so a
     * period's income costs one division, however many funders).
     */
    private static final class Shares {

        /**
         * How far the amounts may drift from the part's value before they're restated at its scale: a part drawn down
         * and filled again would otherwise grow them past what a long holds (and their ratio to it past a rate's).
         */
        private static final Rate MOST = Rate.of("100");

        private static final Rate LEAST = Rate.of("0.01");

        private final Map<Funder, WorkingMoney> raw = new LinkedHashMap<>();
        private WorkingMoney total;
        private Rate earnedPerUnit = Rate.ZERO;
        private final Map<Funder, Rate> earnedPerUnitAt = new HashMap<>();
        /** By piece of the year: what's settled of each funder's. */
        private final List<Map<Funder, WorkingMoney>> earned = new ArrayList<>();
        /** The piece earnings now go to, the next only after it. */
        private int piece;

        Shares(Funder owner, WorkingMoney value) {
            raw.put(owner, value.atLeastZero());
            total = value.atLeastZero();
        }

        Shares(Map<Funder, WorkingMoney> opening) {
            WorkingMoney sum = WorkingMoney.ZERO;
            for (var entry : opening.entrySet()) {
                WorkingMoney nonNegative = entry.getValue().atLeastZero();
                if (nonNegative.isPositive()) {
                    raw.put(entry.getKey(), nonNegative);
                    sum = sum.plus(nonNegative);
                }
            }
            total = sum;
        }

        Ratio share(Funder funder) {
            WorkingMoney theirs = raw.getOrDefault(funder, WorkingMoney.ZERO);
            return total.isPositive() ? Ratio.of(theirs, total) : Ratio.ZERO;
        }

        void add(WorkingMoney value, WorkingMoney amount, Map<Funder, Ratio> by) {
            if (!amount.isPositive()) {
                return;
            }
            if (!total.isPositive() || !value.isPositive()) {
                raw.keySet().forEach(this::settle);
                raw.clear();
                total = WorkingMoney.ZERO;
                by.forEach((funder, share) -> credit(funder, amount.times(share)));
                return;
            }
            Rate scale = total.shareOf(value);
            if (scale.compareTo(MOST) > 0 || scale.compareTo(LEAST) < 0) {
                rebase(value);
                scale = Rate.ONE;
            }
            WorkingMoney scaled = amount.times(scale);
            by.forEach((funder, share) -> credit(funder, scaled.times(share)));
        }

        private void rebase(WorkingMoney value) {
            raw.keySet().forEach(this::settle);
            WorkingMoney was = total;
            total = WorkingMoney.ZERO;
            raw.replaceAll((_, theirs) -> theirs.proRata(value, was));
            raw.values().forEach(theirs -> total = total.plus(theirs));
            earnedPerUnit = Rate.ZERO;
            earnedPerUnitAt.clear();
        }

        private void credit(Funder funder, WorkingMoney amount) {
            settle(funder);
            raw.merge(funder, amount, WorkingMoney::plus);
            total = total.plus(amount);
        }

        private void settle(Funder funder) {
            Rate since = earnedPerUnit.minus(earnedPerUnitAt.getOrDefault(funder, Rate.ZERO));
            WorkingMoney theirs = raw.getOrDefault(funder, WorkingMoney.ZERO);
            if (!since.isZero() && theirs.isPositive()) {
                inPiece(piece).merge(funder, theirs.times(since), WorkingMoney::plus);
            }
            earnedPerUnitAt.put(funder, earnedPerUnit);
        }

        private Map<Funder, WorkingMoney> inPiece(int at) {
            while (earned.size() <= at) {
                earned.add(new HashMap<>());
            }
            return earned.get(at);
        }

        void earn(int at, WorkingMoney amount) {
            if (at != piece) {
                raw.keySet().forEach(this::settle);
                piece = at;
            }
            if (total.isPositive()) {
                earnedPerUnit = earnedPerUnit.plus(amount.shareOf(total));
            }
        }

        Map<Funder, WorkingMoney> earned(int at) {
            Map<Funder, WorkingMoney> all = new LinkedHashMap<>(at < earned.size() ? earned.get(at) : Map.of());
            if (at != piece) {
                return all;
            }
            raw.forEach((funder, theirs) -> {
                Rate since = earnedPerUnit.minus(earnedPerUnitAt.getOrDefault(funder, Rate.ZERO));
                if (!since.isZero()) {
                    all.merge(funder, theirs.times(since), WorkingMoney::plus);
                }
            });
            return all;
        }

        void startYear() {
            earnedPerUnit = Rate.ZERO;
            earnedPerUnitAt.clear();
            earned.clear();
            piece = 0;
        }

        private Shares(SharesSnapshot snapshot) {
            raw.putAll(snapshot.raw);
            total = snapshot.total;
        }

        SharesSnapshot snapshot() {
            return new SharesSnapshot(new LinkedHashMap<>(raw), total);
        }

        static Shares fromSnapshot(SharesSnapshot snapshot) {
            return new Shares(snapshot);
        }

        @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
        private static final class SharesSnapshot {
            private final Map<Funder, WorkingMoney> raw;
            private final WorkingMoney total;
        }
    }
}
