package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a corporation winding up pays out: everything left after its investments are sold and its tax for the year
 * is paid, the dividend refund on what it pays included. Its shares' paid-up capital comes back first, tax-free;
 * the rest is a deemed dividend (s. 84(2)), capital up to the CDA (elected, s. 83(2)), then eligible up to the
 * GRIP (designated, s. 89(14)), then non-eligible. A subsidiary distributing its property to its parent (s.
 * 88(1)(a)) pays it out with no capital returned and no dividend (s. 88(1)(d.1)).
 *
 * @param capitalGain    the investments' market value less their cost base, in the year's capital gains
 * @param fundsDistributed what the shareholders receive (s. 84(2)(a)), before their own tax
 * @param capitalDividend  the deemed dividend's part elected a capital dividend: its T2054 is the year's
 *                         {@code capitalDividendElections} row of the year's last day, line 100 there alone
 * @param dividendRefund the dividend refund the payout's taxable dividends bring (s. 129(1)), in fundsDistributed: the
 *                       year's refund less what its RDTOH refunds on the dividends paid before the payout
 * @param shareholders   with the request's shareClasses, each of its shareholders' part, in the request's order
 * @param shareClasses   with the request's shareClasses, each class with shares issued, in the request's order
 * @param parentId       the corporation it winds up into under s. 88(1), as its shares immediately before the
 *                       winding-up give it; none: s. 84(2) applies
 * @param transferredToParent what its winding-up passes to that parent, with one
 */
@Builder(toBuilder = true)
public record WindUpPaidOut(
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
        Money capitalGain,

        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        Money fundsDistributed,

        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        Money paidUpCapitalReturned,

        @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
        Money capitalDividend,

        @Statute(act = Act.INCOME_TAX_ACT, section = "89(14)", name = "Eligible dividend designation")
        Money eligibleDividend,

        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        Money nonEligibleDividend,

        @JsonIgnore @Planner Money dividendRefund,

        List<Shareholder> shareholders,

        List<ShareClass> shareClasses,

        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up") @Nullable
        CorporationId parentId,

        @Nullable TransferredToParent transferredToParent)
        implements Deflatable<WindUpPaidOut> {

    public static WindUpPaidOutBuilder builder() {
        return new WindUpPaidOutBuilder().shareholders(List.of()).shareClasses(List.of());
    }

    public WindUpPaidOut {
        shareholders = List.copyOf(shareholders);
        shareClasses = List.copyOf(shareClasses);
        requireNonNull(capitalGain);
        requireNonNull(fundsDistributed);
        requireNonNull(paidUpCapitalReturned);
        requireNonNull(capitalDividend);
        requireNonNull(eligibleDividend);
        requireNonNull(nonEligibleDividend);
        requireNonNull(dividendRefund);
    }

    /**
     * A holder's part of the payout on its shares of one class (WindUpYear#classPartsOf): its proceeds
     * of their disposition (s. 54 "proceeds of disposition" (j)) and the dividends received on them, for its gain or
     * loss on them share by share (s. 112(3)).
     */
    @Builder
    public record ClassPart(
            ShareClassId shareClassId,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
            Money paidUpCapitalReturned,

            Dividends dividends) {

        public ClassPart {
            requireNonNull(shareClassId);
            requireNonNull(paidUpCapitalReturned);
            requireNonNull(dividends);
        }
    }

    /** A holder's part of the payout as {@link #parts} takes it: its value and how its dividend is known. */
    @Builder
    public record Holder(Money value, Split split) {

        public Holder {
            requireNonNull(value);
            requireNonNull(split);
        }
    }

    /** How {@link #parts} finds a holder's deemed dividend (s. 84(2)) in its value. */
    public sealed interface Split {

        /**
         * Its {@code share} of the issued shares of the one class the payout is on: its dividend "that proportion
         * of the amount of the excess that the number of the shares of that class held by the person ... is of the
         * number of the issued shares of that class" (s. 84(2)).
         */
        @Builder
        record OneClass(Ratio share) implements Split {}

        /** Its dividend as its classes' split gives it (each class's excess by its shares, s. 84(2)). */
        @Builder
        record OfItsClasses(Money dividend) implements Split {}

        /**
         * Its shares' own paid-up capital, returned as far as its value goes, the rest its dividend: a class whose
         * shares the request doesn't give (a fixed claim on a wind-up without share classes).
         */
        @Builder
        record OwnPaidUpCapital(Money paidUpCapital) implements Split {}

        /** Nothing of its shares given: its dividend its value's share of the excess (docs/roadmap.md). */
        @Builder
        record ByValue() implements Split {}
    }

    /**
     * Every holder's part of it at once (docs/model/conventions.md, Splitting an amount at the cent). Where every
     * holder's dividend is known by its shares ({@link Split.OneClass}, {@link Split.OfItsClasses}): s. 84(2) deems
     * the excess of what the class is paid over the paid-up capital it returns a dividend on the class, each
     * holder receiving "that proportion of the amount of the excess that the number of the shares of that class
     * held by the person ... is of the number of the issued shares of that class"; so its dividend is its shares'
     * part of the excess, at the cent by the largest remainder and never past what it's paid (the two splits kept
     * one within the other, {@link Money#atTheCentWithin}), and its paid-up capital returned what it's paid less
     * that; each kind of dividend (each its own dividend, s. 83(2), 88(2)(b)(i), 89(14)) then among the holders by
     * their dividends, capital first, then eligible, each within what the holder's dividend leaves, non-eligible
     * the rest ({@link #kindsWithin}). Otherwise each holder's dividend what it's paid less its own paid-up capital
     * given, else its value's share of the excess, at the cent by the largest remainder, its paid-up capital
     * returned the rest ({@link #byValue}), each kind as above. The capital gain and
     * dividend refund by value. What the holders' values leave of the payout is an outside holder's, no one's
     * here, taking its cents as a holder would, a tie after every holder. A holder's paid out is the sum of its
     * lines.
     */
    public <K> Map<K, WindUpPaidOut> parts(Map<K, WindUpPaidOut.Holder> holders) {
        return parts(holders, null);
    }

    /**
     * {@code holder}'s part of what it pays out, as its split gives it: what its lines pay the shareholder over the
     * payout; nil where it pays out nothing or doesn't list the holder among its shareholders.
     */
    public Rate partOf(CorporationId holder) {
        return Rate.of(partRatioOf(holder));
    }

    /** {@link #partOf(CorporationId)}, exact. */
    public Ratio partRatioOf(CorporationId holder) {
        if (!fundsDistributed.isPositive()) {
            return Ratio.ZERO;
        }
        return shareholders.stream()
                .filter(h -> h.corporationId().equals(holder))
                .findFirst()
                .map(h -> Ratio.of(h.paid(), fundsDistributed))
                .orElse(Ratio.ZERO);
    }

    /**
     * The same, also returning the outside holder's part under {@code outsideKey} when given (still losing every
     * tie to the listed holders).
     */
    public <K> Map<K, WindUpPaidOut> parts(Map<K, WindUpPaidOut.Holder> holders, @Nullable K outsideKey) {
        if (outsideKey != null && holders.containsKey(outsideKey)) {
            throw new IllegalArgumentException("outsideKey must not already be in holders: " + outsideKey);
        }
        if (!fundsDistributed.isPositive()) {
            var same = new LinkedHashMap<K, WindUpPaidOut>();
            holders.keySet().forEach(k -> same.put(k, this));
            if (outsideKey != null) {
                same.put(outsideKey, this);
            }
            return same;
        }
        // Indices: the holders in order, then the outside holder (what their values leave of the payout).
        var keys = List.copyOf(holders.keySet());
        int outside = keys.size();
        var values = new LinkedHashMap<Integer, Money>();
        for (int i = 0; i < outside; i++) {
            values.put(i, getRequired(holders, keys.get(i)).value());
        }
        values.put(outside, fundsDistributed.minus(Money.sum(values.values())).atLeastZero());
        var gain = new LinkedHashMap<Integer, WorkingMoney>();
        var refund = new LinkedHashMap<Integer, WorkingMoney>();
        values.forEach((i, value) -> {
            gain.put(i, capitalGain.toWorking().times(Ratio.of(value, fundsDistributed)));
            refund.put(i, dividendRefund.toWorking().times(Ratio.of(value, fundsDistributed)));
        });
        var gains = Money.atTheCent(gain, outside);
        var refunds = Money.atTheCent(refund, outside);
        Map<Integer, Dividends> kinds;
        Map<Integer, Money> returned;
        if (isPropertyDistributed()) {
            kinds = new LinkedHashMap<>();
            returned = new LinkedHashMap<>();
            for (int i = 0; i <= outside; i++) {
                kinds.put(i, Dividends.NONE);
                returned.put(i, Money.ZERO);
            }
        } else {
            var dividends = dividendsByShares(keys, holders, values);
            if (dividends != null) {
                kinds = kindsWithin(deemed(), dividends, outside);
                returned = new LinkedHashMap<>();
                for (int i = 0; i <= outside; i++) {
                    returned.put(i, getRequired(values, i).minus(getRequired(dividends, i)));
                }
            } else {
                var byValue = byValue(keys, holders, values);
                kinds = byValue.kinds();
                returned = byValue.returned();
            }
        }
        var parts = new LinkedHashMap<K, WindUpPaidOut>();
        int count = outsideKey == null ? outside : outside + 1;
        for (int i = 0; i < count; i++) {
            K key = i == outside ? requireNonNull(outsideKey) : keys.get(i);
            Money ret = getRequired(returned, i);
            var kind = getRequired(kinds, i);
            parts.put(
                    key,
                    builder()
                            .capitalGain(getRequired(gains, i))
                            .dividendRefund(getRequired(refunds, i))
                            .fundsDistributed(isPropertyDistributed() ? getRequired(values, i) : ret.plus(kind.total()))
                            .paidUpCapitalReturned(ret)
                            .capitalDividend(kind.capital())
                            .eligibleDividend(kind.eligible())
                            .nonEligibleDividend(kind.nonEligible())
                            .build());
        }
        return parts;
    }

    /** The kinds of its deemed dividend (s. 84(2)): what's paid past the paid-up capital returned. */
    private Dividends deemed() {
        return Dividends.builder()
                .capital(capitalDividend)
                .eligible(eligibleDividend)
                .nonEligible(nonEligibleDividend)
                .build();
    }

    /**
     * Each holder's dividend by its shares, the outside holder's the rest of the whole's, where every holder's is
     * known by its shares (all {@link Split.OneClass}, or all {@link Split.OfItsClasses}); else none. One class: the
     * excess by each holder's shares, the shares no holder here holds the outside's, at the cent within what each
     * is paid.
     */
    private <K> @Nullable Map<Integer, Money> dividendsByShares(
            List<K> keys, Map<K, WindUpPaidOut.Holder> holders, Map<Integer, Money> values) {
        if (keys.isEmpty()) {
            return null;
        }
        Money excess = deemed().total();
        int outside = keys.size();
        var splits = keys.stream().map(k -> getRequired(holders, k).split()).toList();
        if (splits.stream().allMatch(Split.OfItsClasses.class::isInstance)) {
            var dividends = new LinkedHashMap<Integer, Money>();
            for (int i = 0; i < outside; i++) {
                dividends.put(i, ((Split.OfItsClasses) splits.get(i)).dividend());
            }
            dividends.put(outside, excess.minus(Money.sum(dividends.values())).atLeastZero());
            return dividends;
        }
        if (!splits.stream().allMatch(Split.OneClass.class::isInstance)) {
            return null;
        }
        var exact = new LinkedHashMap<Integer, WorkingMoney>();
        for (int i = 0; i < outside; i++) {
            exact.put(i, excess.toWorking().times(((Split.OneClass) splits.get(i)).share()));
        }
        exact.put(
                outside,
                excess.toWorking().minus(WorkingMoney.sum(exact.values())).atLeastZero());
        return Money.atTheCentWithin(exact, values, outside);
    }

    /**
     * The kinds of {@code whole} among holders by their {@code dividends} (each the dividend on its shares, s.
     * 84(2)), at the cent by the largest remainder (docs/model/conventions.md): the capital dividend first, each
     * holder's part within its dividend, then the eligible within what that leaves, the non-eligible the rest, so
     * each holder's kinds add up to its dividend and each kind to the whole's; {@code rest} the holders outside the
     * request, losing every tie.
     */
    public static <K> Map<K, Dividends> kindsWithin(Dividends whole, Map<K, Money> dividends, @Nullable K rest) {
        Money total = Money.sum(dividends.values());
        var left = new LinkedHashMap<K, Money>(dividends);
        var capital = within(whole.capital(), dividends, total, left, rest);
        capital.forEach((k, part) -> left.put(k, getRequired(left, k).minus(part)));
        var eligible = within(whole.eligible(), dividends, total, left, rest);
        var kinds = new LinkedHashMap<K, Dividends>();
        dividends
                .keySet()
                .forEach(k -> kinds.put(
                        k,
                        Dividends.builder()
                                .capital(getRequired(capital, k))
                                .eligible(getRequired(eligible, k))
                                .nonEligible(getRequired(left, k).minus(getRequired(eligible, k)))
                                .build()));
        return kinds;
    }

    /** {@code kind} among the holders by their dividends, each within what it has {@code left}. */
    private static <K> Map<K, Money> within(
            Money kind, Map<K, Money> dividends, Money total, Map<K, Money> left, @Nullable K rest) {
        var exact = new LinkedHashMap<K, WorkingMoney>();
        dividends.forEach((k, d) -> exact.put(k, total.isPositive() ? kind.proRata(d, total) : WorkingMoney.ZERO));
        return Money.atTheCentWithin(exact, left, rest);
    }

    /** Each line by value where shares aren't known: each holder's paid-up capital returned and its kinds. */
    @Builder
    private record ByValueParts(Map<Integer, Money> returned, Map<Integer, Dividends> kinds) {

        ByValueParts {
            returned = Maps.copyOf(returned);
            kinds = Maps.copyOf(kinds);
        }
    }

    /**
     * Where a holder's shares aren't known (a fixed claim's class on a wind-up without share classes): its dividend
     * the payout less its own paid-up capital given, as far as its value goes, else its value's share of the
     * excess (s. 84(2) deems each holder's dividend, "that proportion of the amount of the excess"; no holder's
     * paid-up capital is a figure of its own), at the cent within its value by the largest remainder, as {@link
     * #dividendsByShares} takes its shares'; its paid-up capital returned the rest of its value (s. 54 "proceeds of
     * disposition" (j)); each kind within its dividend (kindsWithin), so its lines add up to its value
     * (docs/model/conventions.md).
     */
    private <K> ByValueParts byValue(List<K> keys, Map<K, WindUpPaidOut.Holder> holders, Map<Integer, Money> values) {
        int outside = keys.size();
        Money excess = deemed().total();
        var exact = new LinkedHashMap<Integer, WorkingMoney>();
        for (int i = 0; i < outside; i++) {
            Money value = getRequired(values, i);
            exact.put(
                    i,
                    getRequired(holders, keys.get(i)).split() instanceof Split.OwnPaidUpCapital own
                            ? value.minus(own.paidUpCapital().min(value).atLeastZero())
                                    .toWorking()
                            : excess.toWorking().times(Ratio.of(value, fundsDistributed)));
        }
        exact.put(
                outside,
                excess.toWorking().minus(WorkingMoney.sum(exact.values())).atLeastZero());
        // The outside holders' is the rest of the whole's, past their value where a holder's own paid-up capital
        // given is past its value's share (their capital returned then below nil), so the dividends add up to the
        // whole's and each kind fits within each one's (kindsWithin).
        var caps = new LinkedHashMap<>(values);
        caps.put(outside, excess.max(getRequired(values, outside)));
        var dividends = Money.atTheCentWithin(exact, caps, outside);
        var returned = new LinkedHashMap<Integer, Money>();
        for (int i = 0; i <= outside; i++) {
            returned.put(i, getRequired(values, i).minus(getRequired(dividends, i)));
        }
        return ByValueParts.builder()
                .returned(returned)
                .kinds(kindsWithin(deemed(), dividends, outside))
                .build();
    }

    /** What it pays out is its property, distributed to its parent at its cost amount (s. 88(1)(a)): no kind. */
    private boolean isPropertyDistributed() {
        return fundsDistributed.isPositive()
                && !paidUpCapitalReturned
                        .plus(capitalDividend)
                        .plus(eligibleDividend)
                        .plus(nonEligibleDividend)
                        .isPositive();
    }

    @Override
    public WindUpPaidOut deflate(Factor inflationFactor) {
        return toBuilder()
                .capitalGain(capitalGain.deflate(inflationFactor))
                .fundsDistributed(fundsDistributed.deflate(inflationFactor))
                .paidUpCapitalReturned(paidUpCapitalReturned.deflate(inflationFactor))
                .capitalDividend(capitalDividend.deflate(inflationFactor))
                .eligibleDividend(eligibleDividend.deflate(inflationFactor))
                .nonEligibleDividend(nonEligibleDividend.deflate(inflationFactor))
                .dividendRefund(dividendRefund.deflate(inflationFactor))
                .shareholders(shareholders.stream()
                        .map(s -> s.deflate(inflationFactor))
                        .toList())
                .shareClasses(shareClasses.stream()
                        .map(k -> k.deflate(inflationFactor))
                        .toList())
                .transferredToParent(transferredToParent == null ? null : transferredToParent.deflate(inflationFactor))
                .build();
    }

    /**
     * A class of its shares with shares issued: the funds or property it distributes to the class's shareholders
     * (s. 84(2)(a)), its redemption value first as far as the payout goes, the rest the classes' with the right to
     * the remaining property on dissolution by their issued shares; and each holder the request lists' part of it
     * (its shareholders and other shareholders alike), by its shares of the class's issued at the cent by the
     * largest remainder, the shares no one listed holds losing every tie.
     *
     * @param shareholders each listed holder of the class's shares, its shareholders' then its other shareholders'
     *     in the request's order
     */
    @Builder(toBuilder = true)
    public record ShareClass(
            ShareClassId id,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
            Money fundsDistributed,

            List<ShareClass.Holder> shareholders)
            implements Deflatable<ShareClass> {

        public static ShareClassBuilder builder() {
            return new ShareClassBuilder().shareholders(List.of());
        }

        public ShareClass {
            requireNonNull(id);
            requireNonNull(fundsDistributed);
            shareholders = List.copyOf(shareholders);
        }

        /** A listed holder's part of what the class distributes. */
        @Builder(toBuilder = true)
        public record Holder(
                PartyId holderId,

                @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
                Money fundsDistributed)
                implements Deflatable<Holder> {

            public Holder {
                requireNonNull(holderId);
                requireNonNull(fundsDistributed);
            }

            @Override
            public Holder deflate(Factor inflationFactor) {
                return toBuilder()
                        .fundsDistributed(fundsDistributed.deflate(inflationFactor))
                        .build();
            }
        }

        @Override
        public ShareClass deflate(Factor inflationFactor) {
            return toBuilder()
                    .fundsDistributed(fundsDistributed.deflate(inflationFactor))
                    .shareholders(shareholders.stream()
                            .map(h -> h.deflate(inflationFactor))
                            .toList())
                    .build();
        }
    }

    /**
     * What a s. 88(1) winding-up passes to its parent, each figure as the parent's return takes it. Distributing to
     * the parent on the winding-up: its RDTOH left after its last year's refund (s. 88(1)(e.2), 87(2)(aa)(i)), its
     * CDA's components (87(2)(z.1)) and its GRIP less its last year's eligible dividends within it (s. 89(6)(a)).
     * Paid out before the winding-up, its RDTOH and GRIP aren't received by the parent "on the winding-up", so
     * pass nil, and its CDA after the payout passes. Its losses pass on either path (s. 88(1.1), (1.2)).
     *
     * @param capitalGains             its CDA's gains part ((a)), negative while its losses are larger
     * @param capitalDividendsReceived its CDA's capital dividends received ((b))
     * @param lifeInsurance            its CDA's life insurance part ((d)), negative while the policies' cost bases
     *                                 pass their proceeds
     * @param capitalDividendsPayable  the capital dividends that became payable by it, as its account took them off
     * @param nonCapitalLosses         its non-capital losses carried forward, by the end of the year each arose in
     * @param capitalLosses            its net capital losses carried forward, in full (line 205): its line 280 and
     *                                 those its own subsidiaries passed it that it passes on, each its own for its
     *                                 year it is deemed of at its fraction for that year (s. 88(1.2), s. 111(1.1)(a)
     *                                 C), written once in dollars
     * @param netCapitalLosses         the same as it carries them forward, each balance by the last day of its taxation
     *                                 year it arose in (s. 88(1.2)(a): "to the extent that it was not deducted"), the
     *                                 parent's for its year in which that day falls
     */
    @Builder(toBuilder = true)
    public record TransferredToParent(
            @FormLine(
                    form = Form.T2,
                    line = "525",
                    name = "Net ERDTOH transferred on an amalgamation or the wind-up of a subsidiary",
                    precision = Precision.DOLLARS)
            Money eligibleRdtoh,

            @FormLine(
                    form = Form.T2,
                    line = "540",
                    name = "Net NERDTOH transferred on an amalgamation or the wind-up of a subsidiary",
                    precision = Precision.DOLLARS)
            Money nonEligibleRdtoh,

            @FormLine(
                    form = Form.T2_SCHEDULE_89,
                    line = "084",
                    name = "Non-taxable portion of capital gains and non-deductible portion of capital losses per"
                            + " paragraph 89(1)(a)",
                    precision = Precision.CENTS)
            Money capitalGains,

            @FormLine(
                    form = Form.T2_SCHEDULE_89,
                    line = "086",
                    name = "Capital dividends received per paragraph 89(1)(b)",
                    precision = Precision.CENTS)
            Money capitalDividendsReceived,

            @FormLine(
                    form = Form.T2_SCHEDULE_89,
                    line = "088",
                    name = "Net proceeds of a life insurance policy per paragraph 89(1)(d)",
                    precision = Precision.CENTS)
            Money lifeInsurance,

            @FormLine(
                    form = Form.T2_SCHEDULE_89,
                    line = "094",
                    name = "Capital dividends payable per subsection 83(2)",
                    precision = Precision.CENTS)
            Money capitalDividendsPayable,

            @FormLine(form = Form.T2_SCHEDULE_53, line = "240", name = "Post-wind-up", precision = Precision.DOLLARS)
            Money gripAddition,

            List<LossOfAYear> nonCapitalLosses,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "205",
                    name = "Capital losses transferred on an amalgamation or on the wind-up of a subsidiary"
                            + " corporation",
                    precision = Precision.DOLLARS)
            Money capitalLosses,

            @JsonIgnore List<NetCapitalLossOfAYear> netCapitalLosses)
            implements Deflatable<TransferredToParent> {

        public static TransferredToParentBuilder builder() {
            return new TransferredToParentBuilder().nonCapitalLosses(List.of()).netCapitalLosses(List.of());
        }

        // Jackson leaves the field it ignores null, which this takes as none.
        @SuppressWarnings("ConstantValue")
        public TransferredToParent {
            requireNonNull(eligibleRdtoh);
            requireNonNull(nonEligibleRdtoh);
            requireNonNull(capitalGains);
            requireNonNull(capitalDividendsReceived);
            requireNonNull(lifeInsurance);
            requireNonNull(capitalDividendsPayable);
            requireNonNull(gripAddition);
            nonCapitalLosses = List.copyOf(nonCapitalLosses);
            requireNonNull(capitalLosses);
            netCapitalLosses = netCapitalLosses == null ? List.of() : List.copyOf(netCapitalLosses);
        }

        @Override
        public TransferredToParent deflate(Factor inflationFactor) {
            return toBuilder()
                    .eligibleRdtoh(eligibleRdtoh.deflate(inflationFactor))
                    .nonEligibleRdtoh(nonEligibleRdtoh.deflate(inflationFactor))
                    .capitalGains(capitalGains.deflate(inflationFactor))
                    .capitalDividendsReceived(capitalDividendsReceived.deflate(inflationFactor))
                    .lifeInsurance(lifeInsurance.deflate(inflationFactor))
                    .capitalDividendsPayable(capitalDividendsPayable.deflate(inflationFactor))
                    .gripAddition(gripAddition.deflate(inflationFactor))
                    .nonCapitalLosses(nonCapitalLosses.stream()
                            .map(l -> l.deflate(inflationFactor))
                            .toList())
                    .capitalLosses(capitalLosses.deflate(inflationFactor))
                    .netCapitalLosses(netCapitalLosses.stream()
                            .map(l -> l.deflate(inflationFactor))
                            .toList())
                    .build();
        }

        /**
         * A net capital loss of the subsidiary's that passes (s. 88(1.2)), by the last day of the taxation year it is
         * the net capital loss of (its own, or, passed on, the parent's year it is deemed of), with the rate it was
         * netted at: its own loss year's. It is held in full (at 100%, as line 205 has it) to the cent, from which the
         * loss at its rate comes back to the cent exactly (the rounding in full, at most half a cent, is less than half
         * a cent at any rate below one); line 205 itself is written in dollars, the balance carried at the cent as the
         * subsidiary's return holds it.
         *
         * @param lossYearEnd   the last day of the subsidiary's taxation year it arose in
         * @param inclusionRate the subsidiary's fraction under s. 38 for that year (a stress case's blended rate where
         *                      its return names one); left out on a request, the one in force for that year. Never the
         *                      parent's C (s. 111(1.1)(a): the parent's fraction for the year the loss is deemed of)
         */
        @Builder(toBuilder = true)
        public record NetCapitalLossOfAYear(
                @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
                @NotNull
                LocalDate lossYearEnd,

                @FormLine(
                        form = Form.T2_SCHEDULE_4,
                        line = "205",
                        name = "Capital losses transferred on an amalgamation or on the wind-up of a subsidiary"
                                + " corporation",
                        precision = Precision.CENTS)
                @NotNull
                @PositiveOrZero
                Money amount,

                @Statute(
                        act = Act.INCOME_TAX_ACT,
                        section = "38",
                        name = "Taxable capital gain and allowable capital loss")
                @Nullable
                Rate inclusionRate)
                implements Deflatable<NetCapitalLossOfAYear> {

            public NetCapitalLossOfAYear {
                requireNonNull(lossYearEnd);
                requireNonNull(amount);
            }

            /** The row with its rate: the one named, else {@code inForce}'s for its own loss year. */
            NetCapitalLossOfAYear rated(Function<Year, Rate> inForce) {
                return inclusionRate != null
                        ? this
                        : toBuilder()
                                .inclusionRate(inForce.apply(Year.from(lossYearEnd)))
                                .build();
            }

            /**
             * The net capital loss itself, the subsidiary's: the balance in full at the subsidiary's own rate, to the
             * cent. s. 88(1.2) deems that amount the parent's, whatever the parent's rate for its year.
             */
            public Money net() {
                return amount.times(findInclusionRate()
                                .orElseThrow(() -> new IllegalStateException("rated on receipt: WindingUp")))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            }

            public Optional<Rate> findInclusionRate() {
                return Optional.ofNullable(inclusionRate);
            }

            @Override
            public NetCapitalLossOfAYear deflate(Factor inflationFactor) {
                return toBuilder().amount(amount.deflate(inflationFactor)).build();
            }
        }

        /**
         * A loss of the subsidiary's that passes, by the last day of its year it arose in: the parent's for its
         * year in which that day falls (s. 88(1.1)(c), (d)).
         */
        @Builder(toBuilder = true)
        public record LossOfAYear(
                @Statute(
                        act = Act.INCOME_TAX_ACT,
                        section = "88(1.1)",
                        name = "Non-capital losses, etc., of subsidiary")
                @NotNull
                LocalDate lossYearEnd,

                @FormLine(
                        form = Form.T2_SCHEDULE_4,
                        line = "105",
                        name = "Non-capital losses transferred on an amalgamation or on the wind-up of a subsidiary"
                                + " corporation",
                        precision = Precision.DOLLARS)
                @NotNull
                @PositiveOrZero
                Money amount)
                implements Deflatable<LossOfAYear> {

            public LossOfAYear {
                requireNonNull(lossYearEnd);
                requireNonNull(amount);
            }

            @Override
            public LossOfAYear deflate(Factor inflationFactor) {
                return toBuilder().amount(amount.deflate(inflationFactor)).build();
            }
        }
    }

    /**
     * A shareholder's part of what it pays out: the paid-up capital of its shares returned, class by class, and the
     * rest its dividend on them (s. 84(2)), in the whole's kinds as its part of the whole's dividends: a capital
     * dividend (elected, s. 83(2)), an eligible one (designated, s. 89(14)), the rest non-eligible. Its gain on
     * the shares (negative: its loss), class by class: their paid-up capital returned less their adjusted cost base,
     * a loss less the dividends received on them, nil at least (s. 54 "proceeds of disposition" (j), s. 112(3)(b)).
     *
     * @param lessDividendsReceived what s. 112(3)(b) took off its loss on the shares for the dividends received on
     *     them, which {@code sharesGainOrLoss} is after (its loss in full, as its financial statements book it, that
     *     less this); none when nil
     * @param parent whether it is the wind-up's parent under s. 88(1), as the shares give it
     * @param windUpDividendsExcluded whether s. 112(3.01) leaves the winding-up's dividends out of those that
     *     reduce its loss on the shares: it and its persons not at arm's length owned 5% or less of each class
     *     immediately before it, and it acquired each holding 365 days or more before it
     */
    @Builder(toBuilder = true)
    public record Shareholder(
            CorporationId corporationId,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
            Money paidUpCapitalReturned,

            @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
            Money capitalDividend,

            @Statute(act = Act.INCOME_TAX_ACT, section = "89(14)", name = "Eligible dividend designation")
            Money eligibleDividend,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
            Money nonEligibleDividend,

            @Statute(act = Act.INCOME_TAX_ACT, section = "54", name = "Proceeds of disposition")
            Money sharesGainOrLoss,

            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
            @Nullable
            Money lessDividendsReceived,

            @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
            boolean parent,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "112(3.01)",
                    name = "Loss on share that is capital property — excluded dividends")
            boolean windUpDividendsExcluded,

            @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
            @Statute(act = Act.INCOME_TAX_ACT, section = "69(5)", name = "Property appropriated on winding-up")
            List<SharesReceived> sharesReceived)
            implements Deflatable<Shareholder> {

        public Shareholder {
            sharesReceived = sharesReceived == null ? List.of() : List.copyOf(sharesReceived);
            requireNonNull(corporationId);
            requireNonNull(paidUpCapitalReturned);
            requireNonNull(capitalDividend);
            requireNonNull(eligibleDividend);
            requireNonNull(nonEligibleDividend);
            requireNonNull(sharesGainOrLoss);
        }

        /** What s. 112(3)(b) took off its loss on the shares ({@code lessDividendsReceived}); none when nil. */
        public Optional<Money> findLessDividendsReceived() {
            return Optional.ofNullable(lessDividendsReceived);
        }

        /** What it's paid: its paid-up capital returned and its dividends (s. 84(2)). */
        public Money paid() {
            return paidUpCapitalReturned
                    .plus(capitalDividend)
                    .plus(eligibleDividend)
                    .plus(nonEligibleDividend);
        }

        @Override
        public Shareholder deflate(Factor inflationFactor) {
            return toBuilder()
                    .paidUpCapitalReturned(paidUpCapitalReturned.deflate(inflationFactor))
                    .capitalDividend(capitalDividend.deflate(inflationFactor))
                    .eligibleDividend(eligibleDividend.deflate(inflationFactor))
                    .nonEligibleDividend(nonEligibleDividend.deflate(inflationFactor))
                    .sharesGainOrLoss(sharesGainOrLoss.deflate(inflationFactor))
                    .lessDividendsReceived(Deflatable.deflateNullable(lessDividendsReceived, inflationFactor))
                    .sharesReceived(sharesReceived.stream()
                            .map(r -> r.deflate(inflationFactor))
                            .toList())
                    .build();
        }
    }

    /**
     * Its part of the shares of another corporation the wind-up distributes in kind ({@code
     * windUp.sharesDistributed}), and its cost of them: as the parent, their cost amount to the wind-up (s.
     * 88(1)(c)); else their fair market value (s. 69(5)(b)). Its adjusted cost base of them from then.
     */
    @Builder(toBuilder = true)
    public record SharesReceived(
            CorporationId corporationId,
            BigDecimal shares,

            @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
            @Statute(act = Act.INCOME_TAX_ACT, section = "69(5)", name = "Property appropriated on winding-up")
            Money cost)
            implements Deflatable<SharesReceived> {

        public SharesReceived {
            requireNonNull(corporationId);
            requireNonNull(shares);
            requireNonNull(cost);
        }

        @Override
        public SharesReceived deflate(Factor inflationFactor) {
            return toBuilder().cost(cost.deflate(inflationFactor)).build();
        }
    }
}
