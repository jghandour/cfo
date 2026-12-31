package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A corporation winding up at its year's end: it sells its investments and pays out all it has left, its tax paid,
 * worked from the law independently of the engine.
 *
 * <p>Sources (read 2026-11-07, src/test/resources/law): ITA s. 84(2) (what is distributed past the paid-up capital it
 * reduces is a dividend), s. 83(2) (a capital dividend, elected on its full amount, to the extent of the capital
 * dividend account immediately before it), s. 89(14) (an eligible dividend by designation) and s. 89(1) "excessive
 * eligible dividend designation" (against the pool at the year's end), s. 129(1) (the refund on the year's taxable
 * dividends), s. 39(1), 40(1) (the sale's gain or loss), and the capital dividend account's (a). Its shareholders
 * (read 2026-11-16): s. 84(2) class by class (each class's part past its paid-up capital a dividend on its shares),
 * s. 54 "proceeds of disposition" (j) (the paid-up capital returned their proceeds), s. 112(3)(b), (3.01) (a holder's
 * loss less the dividends received on the shares, the wind-up's among them but where excluded), and s. 88(1)(b) and
 * (d.1) where a holder is its parent.
 *
 * <p>The corporation's elections are the case's: the funds distributed (s. 84(2)(a)), the capital dividend elected on
 * (s. 83(2), T2054 line 100) and the part designated eligible (s. 89(14)). The payout returns the paid-up capital
 * first, as far as it goes; the rest is the s. 84(2) dividend, of which the capital dividend elected, then the part
 * designated, then the rest not designated. Winding up, it distributes all it has: what it has less the payout, the
 * year's tax at that payout worked with it, is the amount undistributed ({@link WoundUp#undistributed}), nil at the cent for a
 * valid case. Where the case names none of them (the shares at death calculator's corporation, whose elections that
 * calculator makes), the model takes that calculator's: the payout that pays itself out ({@link #payouts}, {@link
 * #taken}), a capital dividend up to the account, and eligible up to what the pool at the year's end leaves past the
 * year's other eligible dividends; the corporate tax comparisons always name them. With classes of shares, the payout is divided as the request's
 * {@code shareClasses} says (the share terms', which the law leaves to them, followed as written there): first to the
 * classes with a redemption value, as far as it goes (pro rata to the values), the rest to the shares of the classes
 * carrying the right to the remaining property (those given it; none given, the other classes', or every class's where
 * none is left) alike. How the capital and eligible dividends are shared among the holders is
 * the corporation's choice the law leaves open: only each holder's dividends in total are worked. Facts the case
 * can't express: the investments are capital property that is no active asset, sold for their value on the year's
 * last day before any dividend that day; no subsidiary winds up with it; the shareholders in the request each a
 * taxable Canadian corporation for which a taxable dividend is deductible under s. 112(1), holding the shares as
 * capital property; the shares no holder given holds owned at arm's length with each. s. 88(1)'s parent, s. 84(2)'s
 * split by each class's issued shares and s. 112(3.01) dividend by dividend are decided from the facts (read
 * 2026-11-23): {@link Facts#parent}, {@link #classes}, {@link #counted}. A parent's wind-up pays out before the winding-up
 * begins (dividends declared, paid-up capital returned), the winding-up then having nothing left, unless it distributes
 * all it has on the winding-up ({@code distributedOnWindingUp}): which it does is the corporation's fact, the request's.
 */
public final class WindUpModel {

    private WindUpModel() {}

    /** A holder's figure as the comparison names it: its paid-up capital returned, its dividends, its gain. */
    public static String holderKey(int holder, String figure) {
        return "WIND_UP.HOLDER." + holder + "." + figure;
    }

    /** Each holder's figures under {@link #holderKey}. */
    public static Map<String, BigDecimal> holderFigures(Lines lines) {
        var figures = new LinkedHashMap<String, BigDecimal>();
        for (int i = 0; i < lines.holders().size(); i++) {
            var h = lines.holders().get(i);
            figures.put(holderKey(i, "PAID_UP_CAPITAL"), h.paidUpCapitalReturned());
            figures.put(holderKey(i, "DIVIDENDS"), h.dividends());
            BigDecimal gain = h.sharesGainOrLoss();
            if (gain != null) {
                figures.put(holderKey(i, "GAIN"), gain);
                if (h.lessDividendsReceived().signum() != 0) {
                    figures.put(holderKey(i, "LESS_DIVIDENDS_RECEIVED"), h.lessDividendsReceived());
                }
            }
            for (var r : h.sharesReceived()) {
                String at = "SHARES_RECEIVED." + r.corporation() + ".";
                figures.put(holderKey(i, at + "SHARES"), r.shares());
                figures.put(holderKey(i, at + "COST"), r.cost());
            }
        }
        figures.putAll(lines.classes());
        return figures;
    }

    /** A number of shares as the comparison writes it: exactly, no trailing zeros. */
    public static String shares(BigDecimal shares) {
        return shares.signum() == 0 ? "0" : shares.stripTrailingZeros().toPlainString();
    }

    /** A class's figure as the comparison names it: what it distributes, or a listed holder's part of it. */
    public static String classKey(String shareClass, @Nullable String holder) {
        return "WIND_UP.CLASS." + shareClass + (holder == null ? ".FUNDS_DISTRIBUTED" : ".HOLDER." + holder);
    }

    /**
     * The corporation's facts at the wind-up.
     *
     * @param cash               its other assets at their value less what it owes, before the year's tax (negative:
     *                           owing more)
     * @param investments        their value, for which they're sold
     * @param investmentsCostBase their adjusted cost base
     * @param paidUpCapital      its shares' paid-up capital
     * @param taxPaid            the year's tax it has already paid, by instalments
     * @param capitalDividendLimit the capital dividend it elects on (T2054 line 100), its excess past the account
     *                           taxed (s. 184(2)); none: up to the account
     * @param fundsDistributed   s. 84(2)(a)'s "the funds or property distributed", at the cent; none: the payout the
     *                           shares at death calculator takes ({@link WindUpModel})
     * @param eligibleDividendDesignated the part of the s. 84(2) dividend designated eligible (s. 89(14)), at the cent;
     *                           none: up to the pool
     * @param shareClasses       its classes of shares; none: its paid-up capital, returned as one
     * @param shareholders       the corporations holding them, every share among them
     * @param sharesDistributed  shares of other corporations it distributes in kind on the winding-up ({@link InKind})
     * @param policies           its interests in life insurance policies in force immediately before the winding-up
     *                           ({@link Policy}), disposed of by it ({@link #disposed})
     */
    @Builder(toBuilder = true)
    public record Facts(
            BigDecimal cash,
            BigDecimal investments,
            BigDecimal investmentsCostBase,
            BigDecimal paidUpCapital,
            BigDecimal taxPaid,
            @Nullable BigDecimal capitalDividendLimit,
            @Nullable BigDecimal fundsDistributed,
            @Nullable BigDecimal eligibleDividendDesignated,
            List<ShareClass> shareClasses,
            List<Holder> shareholders,
            List<OtherHolder> otherHolders,
            List<BigDecimal> distributedGains,
            boolean distributedOnWindingUp,
            List<InKind> sharesDistributed,
            List<Policy> policies) {
        public Facts {
            requireNonNull(cash);
            requireNonNull(investments);
            requireNonNull(investmentsCostBase);
            requireNonNull(paidUpCapital);
            requireNonNull(taxPaid);
            shareClasses = List.copyOf(shareClasses);
            shareholders = List.copyOf(shareholders);
            otherHolders = List.copyOf(otherHolders);
            distributedGains = List.copyOf(distributedGains);
            sharesDistributed = List.copyOf(sharesDistributed);
            policies = List.copyOf(policies);
        }

        public static FactsBuilder builder() {
            BigDecimal z = BigDecimal.ZERO;
            return new FactsBuilder()
                    .cash(z)
                    .investments(z)
                    .investmentsCostBase(z)
                    .paidUpCapital(z)
                    .taxPaid(z)
                    .shareClasses(List.of())
                    .shareholders(List.of())
                    .otherHolders(List.of())
                    .distributedGains(List.of())
                    .sharesDistributed(List.of())
                    .policies(List.of());
        }

        /**
         * The value of the shares it distributes in kind, each its fair market value, or its cost amount where none is
         * given (only the parent taking all of them, whose part passes at it).
         */
        public BigDecimal inKindValue() {
            return Amounts.sum(sharesDistributed.stream().map(InKind::value).toList());
        }

        /**
         * The whole it distributes from its payout: with no parent the payout counts the shares in kind (s. 84(2)(a)'s
         * "funds or property"); with one the payout is its money alone, the shares beside it.
         */
        BigDecimal whole(BigDecimal payout) {
            return parent().isPresent() ? payout.add(inKindValue()) : payout;
        }

        /**
         * s. 88(1): it has a parent ({@link #parent}), and it distributes all it has on the winding-up, to which s.
         * 84(2) doesn't apply ((d.1)).
         */
        public boolean intoParent() {
            return distributedOnWindingUp && parent().isPresent();
        }

        /**
         * s. 88(1)'s parent, by its place among the shareholders: the one owning "not less than 90% of the issued
         * shares of each class" immediately before the winding-up (a class with none issued asks nothing), "all the
         * shares ... that were not owned by the parent ... owned at that time by persons with whom the parent was
         * dealing at arm's length": no other holder of a share in its persons not at arm's length (shares no holder
         * given holds are taken as owned at arm's length). None with no holdings given.
         */
        public Optional<Integer> parent() {
            for (int i = 0; i < shareholders.size(); i++) {
                var h = shareholders.get(i);
                if (h.holdings().isEmpty()) {
                    continue;
                }
                boolean ninety = shareClasses.stream()
                        .allMatch(k -> h.sharesOf(k.id())
                                        .multiply(BigDecimal.TEN)
                                        .compareTo(issued(k.id()).multiply(BigDecimal.valueOf(9)))
                                >= 0);
                if (!ninety) {
                    continue;
                }
                int parent = i;
                boolean othersAtArmsLength = true;
                for (int j = 0; j < shareholders.size(); j++) {
                    var other = shareholders.get(j);
                    if (j != parent
                            && !other.holdings().isEmpty()
                            && h.notAtArmsLength().contains(other.id())) {
                        othersAtArmsLength = false;
                    }
                }
                for (var other : otherHolders) {
                    if (!other.shares().isEmpty() && h.notAtArmsLength().contains(other.id())) {
                        othersAtArmsLength = false;
                    }
                }
                if (othersAtArmsLength) {
                    return Optional.of(parent);
                }
            }
            return Optional.empty();
        }

        /** The shares of the class its shareholders and other holders hold. */
        public BigDecimal held(String shareClass) {
            BigDecimal theirs = Amounts.sum(
                    otherHolders.stream().map(o -> o.sharesOf(shareClass)).toList());
            return Amounts.sum(shareholders.stream()
                            .map(h -> h.sharesOf(shareClass))
                            .toList())
                    .add(theirs);
        }

        /** The issued shares of the class outstanding (s. 84(2)): as given, else those held. */
        public BigDecimal issued(String shareClass) {
            return shareClasses.stream()
                    .filter(k -> k.id().equals(shareClass))
                    .map(ShareClass::issuedShares)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElseGet(() -> held(shareClass));
        }

        /**
         * s. 112(3.01)(a) at the distribution: the holder and the persons it doesn't deal with at arm's length then
         * own in total 5% or less of the issued shares of each class of the corporation winding up.
         */
        boolean fivePercentOrLessAtTheDistribution(Holder h) {
            var group = new java.util.HashSet<>(h.notAtArmsLengthWhenReceived());
            group.add(h.id());
            return shareClasses.stream().allMatch(k -> {
                BigDecimal owned = Amounts.sum(shareholders.stream()
                                .filter(o -> group.contains(o.id()))
                                .map(o -> o.sharesOf(k.id()))
                                .toList())
                        .add(Amounts.sum(otherHolders.stream()
                                .filter(o -> group.contains(o.id()))
                                .map(o -> o.sharesOf(k.id()))
                                .toList()));
                return within5(owned, issued(k.id()));
            });
        }
    }

    /**
     * The wind-up's facts refused as the law can't take them, the request's own pass: a class's
     * issued shares below those held, or paid-up capital on a class with none issued (shares entered); a dividend
     * received on a holding after the winding-up on {@code day} or before the holding's latest acquisition, its payer's
     * shares another corporation's, or showing the holder fewer shares of a class than it holds though it acquired none
     * of them since ({@link #refusalsReadingTheParent} the rest, once these refuse nothing).
     */
    public static List<String> refusals(Facts f, LocalDate day) {
        var refused = new ArrayList<String>();
        boolean entered = f.shareClasses().stream()
                .anyMatch(k -> k.issuedShares() != null || f.held(k.id()).signum() > 0);
        for (int k = 0; k < f.shareClasses().size(); k++) {
            var c = f.shareClasses().get(k);
            BigDecimal given = c.issuedShares();
            if (given != null && given.compareTo(f.held(c.id())) < 0) {
                refused.add("windUp.shareClasses[" + k + "].issuedShares");
            }
            if (entered && c.paidUpCapital().signum() > 0 && f.issued(c.id()).signum() == 0) {
                refused.add("windUp.shareClasses[" + k + "].paidUpCapital");
            }
        }
        for (int h = 0; h < f.shareholders().size(); h++) {
            var holder = f.shareholders().get(h);
            for (int x = 0; x < holder.holdings().size(); x++) {
                var holding = holder.holdings().get(x);
                LocalDate since = holding.ownedSince();
                for (int d = 0; d < holding.dividends().size(); d++) {
                    var dividend = holding.dividends().get(d);
                    String at = "windUp.shareholders[" + h + "].holdings[" + x + "].dividends[" + d + "].";
                    if (dividend.date().isAfter(day)
                            || (since != null && dividend.date().isBefore(since))) {
                        refused.add(at + "date");
                    }
                    var payer = dividend.payerShares();
                    if (payer == null) {
                        continue;
                    }
                    if (payer.payer() != null) {
                        refused.add(at + "payerShareholdings.corporationId");
                    } else if (holder.holdings().stream()
                            .anyMatch(y -> y.ownedSince() != null
                                    && y.ownedSince().isBefore(dividend.date())
                                    && y.shares()
                                                    .compareTo(payer.held()
                                                            .getOrDefault(holder.id(), Map.of())
                                                            .getOrDefault(y.shareClass(), BigDecimal.ZERO))
                                            > 0)) {
                        // Its shares of each class it has acquired none of since, before the dividend, held then.
                        refused.add(at + "payerShareholdings");
                    }
                }
            }
        }
        if (!remainingPropertyHeld(f)) {
            refused.add("windUp.shareClasses");
        }
        return refused;
    }

    /**
     * Those of {@link #refusals} reading the parent found, made together once the request's own pass refuses nothing
     * (the calculator's order, before it works the year): an outside corporation owning 90% of each class, distributing
     * into a parent the shares don't give, a share in kind without its value, and a bump designated on shares in kind
     * that no parent can make (none, or their figures when it last acquired control not given: s. 88(1)(d)).
     */
    public static List<String> refusalsReadingTheParent(Facts f) {
        var refused = new ArrayList<String>();
        for (int o = 0; o < f.otherHolders().size(); o++) {
            var other = f.otherHolders().get(o);
            if (other.kind() == Kind.CORPORATION
                    && !other.shares().isEmpty()
                    && f.shareClasses().stream()
                            .allMatch(k -> other.sharesOf(k.id())
                                            .multiply(BigDecimal.TEN)
                                            .compareTo(f.issued(k.id()).multiply(BigDecimal.valueOf(9)))
                                    >= 0)) {
                refused.add("windUp.otherShareholders[" + o + "]");
            }
        }
        if (f.distributedOnWindingUp() && f.parent().isEmpty()) {
            refused.add("windUp.distributedOnWindingUp");
        }
        // A share in kind's value is read by every part but the parent's, so may be left out only where it takes all.
        var parent = f.parent();
        boolean allTheParents = parent.isPresent()
                && f.shareClasses().stream()
                        .allMatch(k -> f.shareholders()
                                        .get(parent.get())
                                        .sharesOf(k.id())
                                        .compareTo(f.issued(k.id()))
                                == 0);
        for (int k = 0; k < f.sharesDistributed().size(); k++) {
            var shares = f.sharesDistributed().get(k);
            if (shares.fairMarketValue() == null && !allTheParents) {
                refused.add("windUp.sharesDistributed[" + k + "].fairMarketValue");
            }
            if (shares.bumpDesignated() != null
                    && shares.bumpDesignated().signum() > 0
                    && (parent.isEmpty() || shares.fairMarketValueAtControl() == null)) {
                refused.add("windUp.sharesDistributed[" + k + "].bumpDesignated");
            }
        }
        return refused;
    }

    /**
     * Whether a class with shares issued carries the right to the remaining property on dissolution, or none has shares
     * issued: the corporations statute attaches the right to one class at least (OBCA s. 22(3)(b), (4)(b)), so a
     * wind-up whose classes give it to none can't be taken as the articles have it ({@link #remainingProperty}).
     */
    public static boolean remainingPropertyHeld(Facts f) {
        var issued = f.shareClasses().stream()
                .filter(k -> f.issued(k.id()).signum() > 0)
                .toList();
        return issued.isEmpty()
                || issued.stream().anyMatch(k -> remainingProperty(f, issued).contains(k));
    }

    /**
     * Of {@code issued}, the classes with shares issued, those carrying the right to the remaining property: those
     * given it; given on none, the classes without a fixed claim, or every one where all have one (only one, OBCA s.
     * 22(3)(b), holds it then; more are refused, {@link #remainingPropertyHeld}).
     */
    private static List<ShareClass> remainingProperty(Facts f, List<ShareClass> issued) {
        boolean given = f.shareClasses().stream().anyMatch(k -> k.remainingProperty() != null);
        var others = issued.stream()
                .filter(k -> given ? Boolean.TRUE.equals(k.remainingProperty()) : k.redemptionValue() == null)
                .toList();
        return others.isEmpty() && !given && issued.size() == 1 ? issued : others;
    }

    /** s. 112(3.01)(a)'s "not ... more than 5%": {@code owned} ≤ 5% of {@code issued}, exactly. */
    static boolean within5(BigDecimal owned, BigDecimal issued) {
        return owned.multiply(BigDecimal.valueOf(20)).compareTo(issued) <= 0;
    }

    /** A holder's kind: s. 88(1)'s parent is a corporation. */
    public enum Kind {
        INDIVIDUAL,
        TRUST,
        CORPORATION
    }

    /** A holder of its shares outside the request: its shares by class. */
    @Builder(toBuilder = true)
    public record OtherHolder(String id, Kind kind, Map<String, BigDecimal> shares) {
        public OtherHolder {
            shares = Map.copyOf(shares);
        }

        BigDecimal sharesOf(String shareClass) {
            return shares.getOrDefault(shareClass, BigDecimal.ZERO);
        }
    }

    /**
     * Shares of another corporation it holds, distributed to its holders as they are on the winding-up, shared as its
     * money is (docs/model/corporate-tax.md, Conventions): to s. 88(1)'s parent at their cost amount, their adjusted cost
     * base (s. 88(1)(a)(iii), s. 248(1) "cost amount" (b)), the parent's cost the same plus the amount it designates
     * ((c)(ii), (d)); to every other holder at their fair market value immediately before the winding-up (s. 69(5)(a),
     * (b)).
     *
     * @param corporation             the corporation whose shares they are
     * @param fairMarketValue         their value immediately before the winding-up; none: the parent takes all of
     *                                them, which reads no value
     * @param fairMarketValueAtControl s. 88(1)(d)(ii)'s A, their value when the parent last acquired control of the
     *                                corporation, owned without interruption since (none: no bump)
     * @param costAmountAtControl     B's first, their cost amount to the corporation then
     * @param bumpDesignated          (d)'s amount "as is designated by the parent" on its part of them; none: the most
     */
    @Builder(toBuilder = true)
    public record InKind(
            String corporation,
            BigDecimal shares,
            BigDecimal adjustedCostBase,
            @Nullable BigDecimal fairMarketValue,
            @Nullable BigDecimal fairMarketValueAtControl,
            @Nullable BigDecimal costAmountAtControl,
            @Nullable BigDecimal bumpDesignated) {

        BigDecimal value() {
            return fairMarketValue == null ? adjustedCostBase : fairMarketValue;
        }
    }

    /**
     * An interest in a life insurance policy (ITA s. 148(9)), not capital property (s. 39(1)(a)(iii), so s. 54 "capital
     * property" (b) doesn't reach it): its cost amount the cost "as determined for the purpose of computing the
     * taxpayer's income" (s. 248(1) "cost amount" (f)), its adjusted cost basis.
     *
     * @param cashSurrenderValue its cash surrender value immediately before the winding-up (s. 148(9)), what its
     *                           surrender pays ("proceeds of the disposition" (a), no policy loan) and its "value" (s.
     *                           148(9) "value" (a))
     * @param adjustedCostBasis  its adjusted cost basis then (s. 148(9))
     * @param fairMarketValue    its fair market value then, what it counts for among the property distributed in kind,
     *                           at least its cash surrender value (what its holder would get on surrendering it, s.
     *                           148(9) "value" (a)); none: its cash surrender value
     */
    @Builder(toBuilder = true)
    public record Policy(
            BigDecimal cashSurrenderValue,
            BigDecimal adjustedCostBasis,
            @Nullable BigDecimal fairMarketValue) {
        public Policy {
            requireNonNull(cashSurrenderValue);
            requireNonNull(adjustedCostBasis);
        }

        /**
         * s. 148(1) on its disposition by surrender or by distribution: the proceeds over its adjusted cost basis. A
         * surrender's proceeds are its cash surrender value ("proceeds of the disposition" (a)); a distribution's, s.
         * 148(7)(a)'s greatest of its value (its cash surrender value), the consideration (none) and its adjusted cost
         * basis: either way the cash surrender value's excess over the basis, nil at least.
         */
        public BigDecimal income() {
            return Amounts.excess(cashSurrenderValue, adjustedCostBasis);
        }

        /** What it counts for among the property distributed in kind: its fair market value, else its cash value. */
        public BigDecimal value() {
            return fairMarketValue == null ? cashSurrenderValue : fairMarketValue;
        }
    }

    /**
     * The case with its policies disposed of by the corporation itself (none distributed to a parent under s. 88(1),
     * {@link SubsidiaryWindUp}): s. 148(1)'s income on each in the year, income from property (each policy a source of
     * its own), and what it brings among what it has. With no parent it distributes them in kind on the winding-up (s.
     * 148(7) "by distribution from a corporation"), each its {@link Policy#value} among the property distributed (s.
     * 84(2)(a)); with a parent it pays out before the winding-up or sells its property and distributes the money on
     * it (distributedOnWindingUp), so it surrenders them, each its cash surrender value in its money: which it does is
     * the case's fact, read from its route (a parent's taking a policy at its cost amount is only the property
     * distributed to it, SubsidiaryWindUp's propertyDistributed). The case itself where it has none.
     */
    public static CorporateTaxCase disposed(CorporateTaxCase c) {
        var f = c.windUp();
        return f == null ? c : disposed(c, f.parent().isEmpty());
    }

    /**
     * {@link #disposed(CorporateTaxCase)} by the route given: in kind to its holders ({@code inKind}), else
     * surrendered, its parent's holding saying which where the case lists no holders (SubsidiaryWindUp).
     */
    public static CorporateTaxCase disposed(CorporateTaxCase c, boolean inKind) {
        var f = c.windUp();
        if (f == null || f.policies().isEmpty()) {
            return c;
        }
        BigDecimal brought = Amounts.sum(f.policies().stream()
                .map(p -> inKind ? p.value() : p.cashSurrenderValue())
                .toList());
        var incomes = new ArrayList<>(c.statements().policyIncomes());
        f.policies().forEach(p -> incomes.add(p.income()));
        return c.toBuilder()
                .statements(c.statements().toBuilder().policyIncomes(incomes).build())
                .windUp(f.toBuilder()
                        .cash(f.cash().add(brought))
                        .policies(List.of())
                        .build())
                .build();
    }

    /** A holder's part of shares distributed in kind: how many, and its cost of them. */
    public record Received(String corporation, BigDecimal shares, BigDecimal cost) {}

    /**
     * A class of its shares: its paid-up capital (s. 89(1)), fixed, the value its shares are paid first, its issued
     * shares outstanding (none: those held), and whether its shares carry the right to receive the remaining property
     * upon dissolution (OBCA s. 22(3)(b), (4)(b); none given: as {@link #classes} takes it).
     */
    @Builder(toBuilder = true)
    public record ShareClass(
            String id,
            BigDecimal paidUpCapital,
            @Nullable BigDecimal redemptionValue,
            @Nullable BigDecimal issuedShares,
            @Nullable Boolean remainingProperty) {}

    /**
     * A corporation holding its shares.
     *
     * @param notAtArmsLength                 the persons it doesn't deal with at arm's length immediately before the
     *                                        winding-up (s. 251(1))
     * @param notAtArmsLengthAtTheDistribution those when it receives the winding-up's dividends; none: the same
     */
    @Builder(toBuilder = true)
    public record Holder(
            String id,
            List<Holding> holdings,
            Set<String> notAtArmsLength,
            @Nullable Set<String> notAtArmsLengthAtTheDistribution) {
        public Holder {
            holdings = List.copyOf(holdings);
            notAtArmsLength = Set.copyOf(notAtArmsLength);
            notAtArmsLengthAtTheDistribution =
                    notAtArmsLengthAtTheDistribution == null ? null : Set.copyOf(notAtArmsLengthAtTheDistribution);
        }

        public static HolderBuilder builder() {
            return new HolderBuilder().notAtArmsLength(Set.of());
        }

        Set<String> notAtArmsLengthWhenReceived() {
            return notAtArmsLengthAtTheDistribution == null ? notAtArmsLength : notAtArmsLengthAtTheDistribution;
        }

        BigDecimal sharesOf(String shareClass) {
            return Amounts.sum(holdings.stream()
                    .filter(x -> x.shareClass().equals(shareClass))
                    .map(Holding::shares)
                    .toList());
        }
    }

    /**
     * Its shares of a class.
     *
     * @param dividendsReceived the dividends received on them before given without s. 112(3.01)'s facts: each counts
     * @param ownedSince        the latest day it acquired shares of the class (none: s. 112(3.01)(b) not established)
     * @param dividends         the dividends received on them before with the facts of their day
     */
    @Builder(toBuilder = true)
    public record Holding(
            String shareClass,
            BigDecimal shares,
            BigDecimal adjustedCostBase,
            BigDecimal dividendsReceived,
            @Nullable LocalDate ownedSince,
            List<Dividend> dividends) {
        public Holding {
            dividends = List.copyOf(dividends);
        }

        public static HoldingBuilder builder() {
            return new HoldingBuilder().dividendsReceived(BigDecimal.ZERO).dividends(List.of());
        }

        /** s. 112(3.01)(b): owned throughout the 365 days ending immediately before the disposition on {@code day}. */
        boolean ownedThroughoutTheYearBefore(LocalDate day) {
            return ownedSince != null && !ownedSince.isAfter(day.minusDays(365));
        }
    }

    /**
     * A dividend received on a holding, with what s. 112(3.01)(a) reads of its day.
     *
     * @param payerShares     the payer's classes and holders that day (none: (a) not established)
     * @param notAtArmsLength the persons the holder didn't deal with at arm's length that day
     */
    @Builder(toBuilder = true)
    public record Dividend(
            LocalDate date, BigDecimal amount, @Nullable PayerShares payerShares, Set<String> notAtArmsLength) {
        public Dividend {
            notAtArmsLength = Set.copyOf(notAtArmsLength);
        }
    }

    /**
     * The payer's shares on a day: its classes' issued shares and each holder's shares of each.
     *
     * @param payer none: the corporation winding up itself
     */
    @Builder(toBuilder = true)
    public record PayerShares(
            @Nullable String payer, Map<String, BigDecimal> issued, Map<String, Map<String, BigDecimal>> held) {
        public PayerShares {
            issued = Map.copyOf(issued);
            held = Map.copyOf(held);
        }

        /** s. 112(3.01)(a): {@code holder} and {@code persons} own in total 5% or less of each class. */
        boolean fivePercentOrLess(String holder, Set<String> persons) {
            return issued.entrySet().stream().allMatch(k -> {
                BigDecimal owned = BigDecimal.ZERO;
                for (var h : held.entrySet()) {
                    if (h.getKey().equals(holder) || persons.contains(h.getKey())) {
                        owned = owned.add(h.getValue().getOrDefault(k.getKey(), BigDecimal.ZERO));
                    }
                }
                return within5(owned, k.getValue());
            });
        }
    }

    /**
     * A holder's part: the paid-up capital returned on its shares, its dividends on them, and its gain on them.
     *
     * @param sharesGainOrLoss none where the model follows the engine's departure there and doesn't compare it
     * @param lessDividendsReceived what s. 112(3)(b) took off its loss on the shares, class by class: the gain after
     *     the reduction less the gain before it ({@code sharesGainOrLoss} less this is its gain in full, a loss, as its
     *     financial statements book it)
     * @param sharesReceived   its part of the shares distributed in kind, by their place in the facts
     */
    @Builder(toBuilder = true)
    public record HolderPart(
            BigDecimal paidUpCapitalReturned,
            BigDecimal dividends,
            @Nullable BigDecimal sharesGainOrLoss,
            BigDecimal lessDividendsReceived,
            List<Received> sharesReceived) {
        public HolderPart {
            sharesReceived = List.copyOf(sharesReceived);
        }
    }

    /**
     * The wind-up's lines.
     *
     * @param dividendRefund the payout's part of the year's dividend refund ({@link #payoutsRefund})
     * @param holders        each shareholder's part, in the facts' order: no line of the whole's
     * @param classes        each class with shares issued, the funds or property distributed to its shareholders (s.
     *                       84(2)(a)) and each listed holder's part of it, under {@link #classKey}
     */
    @Form("WIND_UP")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("CAPITAL_GAIN") BigDecimal capitalGain,
            @Line("PAID_OUT") BigDecimal paidOut,
            @Line("PAID_UP_CAPITAL") BigDecimal paidUpCapitalReturned,
            @Line("CAPITAL_DIVIDEND") BigDecimal capitalDividend,
            @Line("ELIGIBLE_DIVIDEND") BigDecimal eligibleDividend,
            @Line("NON_ELIGIBLE_DIVIDEND") BigDecimal nonEligibleDividend,
            @Line("DIVIDEND_REFUND") BigDecimal dividendRefund,
            List<HolderPart> holders,
            Map<String, BigDecimal> classes,
            @Nullable Transferred transferred,
            @Nullable FromSubsidiary received) {

        public static final Lines NONE = new Lines(
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                List.of(),
                Map.of(),
                null,
                null);
    }

    /**
     * What a parent's return takes from its subsidiary wound up into it under s. 88(1) in the year, the subsidiary's
     * {@link Transferred} as the parent's lines: its capital dividend account's components the parent's, deemed the
     * same corporation (s. 87(2)(z.1); Schedule 89 Part 2A's row); its RDTOH, T2 lines 525 and 540, is the parent's
     * {@link InvestmentIncomeModel.Facts}' ({@link SubsidiaryWindUp}). Its GRIP is the parent's only at the end
     * of its year after (s. 89(6)), its losses for its years commencing after the winding-up commenced (s. 88(1.1),
     * (1.2)), on their own lines ({@link CorporateTaxGroup}).
     */
    public record FromSubsidiary(FromSubsidiary.Cda schedule89) {

        @Form("SCHEDULE_89")
        public record Cda(
                @Line("084") BigDecimal capitalGains,
                @Line("086") BigDecimal capitalDividendsReceived,
                @Line("088") BigDecimal lifeInsurance,
                @Line("094") BigDecimal capitalDividendsPayable) {}

        public static FromSubsidiary of(Transferred t) {
            var cda = t.schedule89();
            return new FromSubsidiary(new FromSubsidiary.Cda(
                    cda.capitalGains(),
                    cda.capitalDividendsReceived(),
                    cda.lifeInsurance(),
                    cda.capitalDividendsPayable()));
        }

        List<Record> schedules() {
            return List.of(schedule89);
        }
    }

    /**
     * What its winding-up passes to its parent under s. 88(1), from its own return's year end: on the winding-up its
     * eligible and non-eligible RDTOH "at the end of its last taxation year" past "its dividend refund for its last
     * taxation year" from each (s. 88(1)(e.2), 87(2)(aa)(i); T2 lines 525, 540) and its GRIP A − B, "its general rate
     * income pool at the end of its last taxation year" less "eligible dividend[s] paid ... in its last taxation year"
     * past "excessive eligible dividend designation[s]" (s. 89(6)(a); Schedule 53 line 240), each nil where it pays out
     * before the winding-up, which the parent then doesn't receive "on the winding-up"; its capital dividend account,
     * the parent "deemed to be the same corporation" (s. 87(2)(z.1)), by Schedule 89 Part 2A's components: (a)'s gains
     * part (084) and (d)'s insurance part (088), each signed, (b)'s capital dividends received (086) and the capital
     * dividends that became payable (094); its losses not deducted (s. 88(1.1), (1.2); Schedule 4 lines 105 and 205, the latter
     * in full), its non-capital losses those deductible in a year of it beginning after the winding-up commenced
     * ((1.1)(b)): those of its next year's pool (1 its own year) {@code passes}.
     */
    public record Transferred(Transferred.Rdtoh t2, Transferred.Cda schedule89, Grip schedule53, Losses schedule4) {

        @Form("TRANSFERRED.T2")
        public record Rdtoh(
                @Line("525") BigDecimal eligible,
                @Line("540") BigDecimal nonEligible) {}

        @Form("TRANSFERRED.SCHEDULE_89")
        public record Cda(
                @Line("084") BigDecimal capitalGains,
                @Line("086") BigDecimal capitalDividendsReceived,
                @Line("088") BigDecimal lifeInsurance,
                @Line("094") BigDecimal capitalDividendsPayable) {}

        @Form("TRANSFERRED.SCHEDULE_53")
        public record Grip(@Line("240") BigDecimal addition) {}

        @Form("TRANSFERRED.SCHEDULE_4")
        public record Losses(
                @Line("105") BigDecimal nonCapital,
                @Line("205") BigDecimal capital) {}

        public static Transferred of(T2 t2, boolean onTheWindingUp, java.util.function.IntPredicate passes) {
            var o = t2.opening();
            BigDecimal older = Vintages.total(t2.schedule4().nonCapitalCarriedForward().stream()
                    .filter(v -> !passes.test(v.yearsBefore()))
                    .toList());
            var cda = t2.schedule89().closing();
            return new Transferred(
                    onTheWindingUp
                            ? new Transferred.Rdtoh(
                                    Amounts.excess(o.erdtoh(), o.refundFromErdtoh()),
                                    Amounts.excess(o.nerdtoh(), o.refundFromNerdtoh()))
                            : new Transferred.Rdtoh(BigDecimal.ZERO, BigDecimal.ZERO),
                    new Transferred.Cda(
                            cda.writtenNetGains(),
                            cda.capitalDividendsReceived(),
                            cda.netInsuranceProceeds(),
                            cda.capitalDividendsPaid()),
                    new Grip(onTheWindingUp ? o.grip().subtract(o.eligibleDividendsOffGrip()) : BigDecimal.ZERO),
                    new Losses(
                            o.nonCapitalLosses().subtract(older), t2.schedule4().capitalClosing()));
        }

        List<Record> schedules() {
            return List.of(t2, schedule89, schedule53, schedule4);
        }
    }

    /**
     * The case as wound up, and the return it files.
     *
     * @param undistributed what it has (its cash, investments sold and tax paid) less the year's tax, owed to the cent,
     *                      and the payout: positive, it distributes less than all it has; negative, more
     */
    public record WoundUp(CorporateTaxCase c, T2 t2, Lines lines, BigDecimal undistributed) {}

    /**
     * The wind-up paying out all it has: of the payouts that pay themselves out ({@link #payingItselfOut}), the one
     * taken ({@link #taken}).
     *
     * @param file the return of a case with no wind-up
     */
    public static WoundUp of(CorporateTaxCase asGiven, Function<CorporateTaxCase, T2> file) {
        var c = disposed(asGiven);
        var f = requireNonNull(c.windUp());
        if (f.intoParent()) {
            return intoParent(c, file);
        }
        BigDecimal gain = f.investments().subtract(f.investmentsCostBase());
        BigDecimal given = f.fundsDistributed();
        // Paid out before the winding-up into a parent, the gain on the shares in kind not the parent's reads the
        // money paid out (their parts of the whole): the payout taken again at the one it leaves until it doesn't move.
        BigDecimal at = given == null ? BigDecimal.ZERO : given;
        CorporateTaxCase sold;
        T2 before;
        Split split;
        BigDecimal payout;
        for (int round = 0; ; round++) {
            sold = soldAt(c, gain, at);
            before = file.apply(sold);
            split = split(c, f, before);
            if (given != null) {
                payout = given;
            } else {
                var year = year(c, file, sold, split);
                payout = taken(payingItselfOut(year.left()), year);
            }
            if (!beside(f) || given != null || payout.compareTo(at) == 0 || round >= SETTLING_ROUNDS) {
                break;
            }
            at = payout;
        }
        var woundUp = paid(sold, split, payout);
        T2 t2 = file.apply(woundUp);
        BigDecimal returned = split.returned(payout);
        BigDecimal capital = split.capital(payout);
        BigDecimal eligible = split.eligible(payout);
        return new WoundUp(
                woundUp,
                t2,
                Lines.builder()
                        .capitalGain(gain)
                        .paidOut(payout)
                        .paidUpCapitalReturned(returned)
                        .capitalDividend(capital)
                        .eligibleDividend(eligible)
                        .nonEligibleDividend(split.taxable(payout).subtract(eligible))
                        .dividendRefund(payoutsRefund(c, t2, before))
                        .holders(holders(
                                f,
                                payout,
                                c.taxYearEnd(),
                                Kinds.written(
                                        capital, eligible, split.taxable(payout).subtract(eligible))))
                        .classes(beside(f) ? moneyByClass(f, payout) : classFigures(f, payout))
                        .build(),
                assets(f)
                        .subtract(new BigDecimal(Amounts.cents(CorporateTaxModel.netTax(t2))))
                        .subtract(payout));
    }

    /**
     * s. 129(1)(a) read in the one year: its refund on all its taxable dividends less what the same year's ERDTOH and
     * NERDTOH (lines 530 and 545, the payout's Part IV and pools in them) refund on the dividends other than the
     * payout, as that year pays them: their taxable dividends (line 460 of the year without it, s. 184(3)'s separate
     * dividends on them among them, the payout's coming last on the day) and their eligible part (the case's) less the
     * year's elections at the cent (s. 185.1(2)(a), (b), not line 180's dollars), the line in dollars. The year's s. 185.1(2) elections are on them ("in respect of an eligible
     * dividend ... paid by it at a particular time": the claims are dated, the payout's designation the case's own),
     * each at most its part of the year's excessive designation, so taken as the year has them; nil at least.
     */
    private static BigDecimal payoutsRefund(CorporateTaxCase c, T2 t2, T2 before) {
        var year = t2.refundableDividendTax();
        return Amounts.nil(year.dividendRefund()
                .subtract(InvestmentIncomeModel.refundOn(
                        year.erdtoh(),
                        year.nerdtoh(),
                        before.schedule3().taxableDividendsPaid(),
                        Amounts.line(Amounts.excess(
                                c.investmentIncome().eligibleDividendsPaid(),
                                t2.schedule55().separateDividend())))));
    }

    /** What it has: its cash, its investments' value, the tax it has paid, and, with no parent, its shares in kind. */
    private static BigDecimal assets(Facts f) {
        BigDecimal money = Amounts.sum(f.cash(), f.investments(), f.taxPaid());
        return f.parent().isEmpty() ? money.add(f.inKindValue()) : money;
    }

    /**
     * The s. 84(2) dividend at {@code payout}, and the capital dividend of it at the case's election (each nil under s.
     * 88(1)), from which a designation or an election is drawn.
     */
    public record Dividends(BigDecimal deemed, BigDecimal capital) {}

    public static Dividends dividends(CorporateTaxCase given, BigDecimal payout) {
        var c = disposed(given);
        var f = requireNonNull(c.windUp());
        if (f.intoParent()) {
            return new Dividends(BigDecimal.ZERO, BigDecimal.ZERO);
        }
        var sold = soldAt(c, f.investments().subtract(f.investmentsCostBase()), payout);
        var split = split(c, f, CorporateTaxModel.file(sold));
        return new Dividends(split.dividends(payout), split.capital(payout));
    }

    /**
     * The payouts that pay themselves out, smallest first, all of the case's (none paid: nil alone).
     *
     * @param file the return of a case with no wind-up
     */
    public static List<BigDecimal> payouts(CorporateTaxCase given, Function<CorporateTaxCase, T2> file) {
        var c = disposed(given);
        var f = requireNonNull(c.windUp());
        if (f.intoParent()) {
            return List.of(intoParent(c, file).lines().paidOut());
        }
        var sold = sold(c, f.investments().subtract(f.investmentsCostBase()));
        return payingItselfOut(
                year(c, file, sold, split(c, f, file.apply(sold))).left());
    }

    /**
     * The payout kept where {@code taken} is tried a dollar more ({@link #dollarMore(BigDecimal, Year)}); none: the try
     * fails. A subsidiary distributed to its parent under s. 88(1) pays no dividend and isn't tried.
     *
     * @param file the return of a case with no wind-up
     */
    public static @Nullable BigDecimal dollarMore(
            CorporateTaxCase given, Function<CorporateTaxCase, T2> file, BigDecimal taken) {
        var c = disposed(given);
        var f = requireNonNull(c.windUp());
        if (f.intoParent()) {
            return null;
        }
        var sold = sold(c, f.investments().subtract(f.investmentsCostBase()));
        return dollarMore(taken, year(c, file, sold, split(c, f, file.apply(sold))));
    }

    /**
     * The payout the year settles on from {@code from}: what it leaves paid out again until it doesn't move (none: it
     * doesn't settle).
     *
     * @param file the return of a case with no wind-up
     */
    public static @Nullable BigDecimal settledFrom(
            CorporateTaxCase given, Function<CorporateTaxCase, T2> file, BigDecimal from) {
        var c = disposed(given);
        var f = requireNonNull(c.windUp());
        var sold = sold(c, f.investments().subtract(f.investmentsCostBase()));
        return settled(from, year(c, file, sold, split(c, f, file.apply(sold))));
    }

    private static @Nullable BigDecimal settled(BigDecimal from, Year year) {
        BigDecimal settled = from;
        BigDecimal before = from;
        for (int i = 0; i < SETTLING_ROUNDS; i++) {
            BigDecimal next = settled.add(year.left().apply(settled));
            if (next.subtract(settled).abs().compareTo(HAIR) <= 0) {
                return settled;
            }
            before = settled;
            settled = next;
        }
        // A 2-cycle about a refund line's dollar, no payout leaving exactly nothing: the payable side, the largest cent
        // leaving nothing owed, as payingItselfOut takes it (OBCA s. 38(3): nothing paid past what the corporation
        // has; RefundKept's 2-cycle rule).
        BigDecimal low = settled.min(before);
        BigDecimal high = settled.max(before);
        if (year.left().apply(low).signum() < 0 || year.left().apply(high).signum() >= 0) {
            return null;
        }
        while (high.subtract(low).compareTo(CENT) > 0) {
            BigDecimal mid = Amounts.atTheCent(Amounts.ratio(low.add(high), BigDecimal.TWO));
            if (mid.compareTo(low) <= 0 || mid.compareTo(high) >= 0) {
                break;
            }
            if (year.left().apply(mid).signum() >= 0) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return low;
    }

    private static final BigDecimal CENT = new BigDecimal("0.01");

    /**
     * The payout taken where the case names none, the shares at death calculator's: where more than one pays itself
     * out, from the smallest, a dollar more tried step by step ({@link #dollarMore(BigDecimal, Year)}), up to three
     * kept, the first that fails stopping them.
     */
    private static BigDecimal taken(List<BigDecimal> payouts, Year year) {
        BigDecimal taken = payouts.getFirst();
        for (int i = 0; i < LARGER_TRIED; i++) {
            BigDecimal kept = dollarMore(taken, year);
            if (kept == null) {
                break;
            }
            taken = kept;
        }
        return taken;
    }

    /**
     * {@code taken} tried a dollar more (the engine's convention, the owner, 2026-11-18): kept where the dollar more's
     * refund lines give more refund than the year's as it stands, the year run on it one round pays at least the try,
     * and settled again from that round it still does: the payout it settles on; none: not kept. The corporation's
     * own try: whether the corporations it pays pay less is for whoever tries it to check (SubsidiaryWindUp).
     */
    private static @Nullable BigDecimal dollarMore(BigDecimal taken, Year year) {
        if (year.left().apply(taken).abs().compareTo(HAIR) > 0) {
            return null;
        }
        BigDecimal tried = taken.add(BigDecimal.ONE);
        if (year.refund().apply(tried).subtract(year.refund().apply(taken)).compareTo(BigDecimal.ONE) < 0) {
            return null;
        }
        // The year run on the try, one round, pays at least the try; then settled again from that round.
        BigDecimal round = tried.add(year.left().apply(tried));
        if (round.compareTo(tried) < 0) {
            return null;
        }
        BigDecimal settled = settled(round, year);
        return settled != null && settled.compareTo(tried) >= 0 ? settled : null;
    }

    private static final int SETTLING_ROUNDS = 20;

    /**
     * The year at a payout: what the corporation has left after paying it out and the year's tax at it, and the
     * year's dividend refund.
     */
    private record Year(Function<BigDecimal, BigDecimal> left, Function<BigDecimal, BigDecimal> refund) {}

    private static Year year(
            CorporateTaxCase c, Function<CorporateTaxCase, T2> file, CorporateTaxCase sold, Split split) {
        var f = requireNonNull(c.windUp());
        BigDecimal assets = assets(f);
        return new Year(
                p -> assets.subtract(CorporateTaxModel.netTax(file.apply(paid(sold, split, p))))
                        .subtract(p),
                p -> file.apply(paid(sold, split, p)).refundableDividendTax().dividendRefund());
    }

    private static Split split(CorporateTaxCase c, Facts f, T2 before) {
        return new Split(
                p -> returned(f, p),
                p -> p.subtract(returned(f, p)),
                before.schedule89().closing().written(),
                f.capitalDividendLimit(),
                f.eligibleDividendDesignated(),
                Amounts.excess(before.schedule53().grip(), c.investmentIncome().eligibleDividendsPaid()));
    }

    /**
     * The payout P pays itself out: P = cash + investments + tax paid − the year's tax at P, whose dividend refund
     * grows with P by no more than 38 1/3%. Found by halving its bracket to a hair, then exactly on the bracket's
     * straight line; with the refund's lines in dollars, the year's tax steps where a line turns its dollar, so the
     * bracket can close on a step, and two payouts a dollar or so apart can each pay all they leave. A payout is an
     * amount paid, at the cent (A0), and one that pays itself out is assets less a tax, so the tries are whole dollars
     * either side of what the year leaves where the bracket closed (to the cent; the bracket can close off a cent, on
     * 2,222.4999… where line 465 turns its dollar at 2,222.50): of the payouts each try's tax leaves, those that pay
     * themselves out, smallest first; where none does, the payable cent where it closed (OBCA s. 38(3), a dollar more
     * of an eligible part past the pool turning line 190's Part III.1 and line 465 at once, the refund's FF a dollar
     * less, and line 460 then a dollar more turning FF back).
     */
    private static List<BigDecimal> payingItselfOut(Function<BigDecimal, BigDecimal> left) {
        BigDecimal atNil = left.apply(BigDecimal.ZERO);
        if (atNil.signum() <= 0) {
            return List.of(BigDecimal.ZERO);
        }
        BigDecimal low = BigDecimal.ZERO;
        BigDecimal high = atNil.multiply(BigDecimal.TWO);
        BigDecimal leftAtLow = atNil;
        BigDecimal leftAtHigh = left.apply(high);
        for (int i = 0; i < 90; i++) {
            BigDecimal mid = Amounts.ratio(low.add(high), BigDecimal.TWO);
            BigDecimal atMid = left.apply(mid);
            if (atMid.signum() > 0) {
                low = mid;
                leftAtLow = atMid;
            } else {
                high = mid;
                leftAtHigh = atMid;
            }
        }
        BigDecimal near = Amounts.atTheCent(
                low.add(Amounts.ratio(leftAtLow.multiply(high.subtract(low)), leftAtLow.subtract(leftAtHigh))));
        // What the year leaves at it: assets less a tax, so at the cents a payout that pays itself out has.
        BigDecimal from = near.add(left.apply(near));
        var found = new TreeSet<BigDecimal>();
        for (int dollars = -LARGER_TRIED; dollars <= LARGER_TRIED; dollars++) {
            BigDecimal tried = from.add(BigDecimal.valueOf(dollars));
            if (tried.signum() < 0) {
                continue;
            }
            BigDecimal leaves = tried.add(left.apply(tried));
            if (leaves.signum() >= 0 && left.apply(leaves).abs().compareTo(HAIR) <= 0) {
                found.add(leaves);
            }
        }
        if (!found.isEmpty()) {
            return List.copyOf(found);
        }
        // OBCA s. 38(3): where a 1¢ rounding oscillation leaves no exact zero residual, choose the payable cent
        // (cash remaining >= 0).
        BigDecimal cent = new BigDecimal("0.01");
        BigDecimal payable = near;
        while (payable.compareTo(cent) >= 0 && left.apply(payable).signum() < 0) {
            payable = payable.subtract(cent);
        }
        return List.of(payable);
    }

    private static final int LARGER_TRIED = 3;

    private static final BigDecimal HAIR = new BigDecimal("1e-20");

    /**
     * s. 88(1): wound up into its parent, s. 84(2) doesn't apply to the winding-up ((d.1)), so nothing it pays out is a
     * dividend, brings a refund or returns paid-up capital: the payout is all its money after the year's tax. Its
     * shares in kind go beside it, the parent's part at their cost amount ((a)(iii)), every other part at its value (s.
     * 69(5)(a)), the gain on those the year's: each part reads the whole it's shared from, which reads the year's tax
     * on them, so the payout is the one the year at its own split leaves (the year read again until it does).
     */
    private static WoundUp intoParent(CorporateTaxCase c, Function<CorporateTaxCase, T2> file) {
        var f = requireNonNull(c.windUp());
        BigDecimal gain = f.investments().subtract(f.investmentsCostBase());
        BigDecimal money = Amounts.sum(f.cash(), f.investments(), f.taxPaid());
        var none = f.sharesDistributed().stream().map(k -> BigDecimal.ZERO).toList();
        Function<BigDecimal, BigDecimal> leaves = paid -> Amounts.excess(
                money, CorporateTaxModel.netTax(file.apply(sold(c, gain, inKindGains(f, inKind(f, f.whole(paid)))))));
        BigDecimal payout = Amounts.excess(money, CorporateTaxModel.netTax(file.apply(sold(c, gain, none))));
        for (int i = 0; i < SETTLING_ROUNDS; i++) {
            BigDecimal next = leaves.apply(payout);
            if (next.compareTo(payout) == 0) {
                break;
            }
            payout = next;
        }
        // Two payouts the year alternates between, neither all the year at it leaves (a share's gain turning a cent
        // with the split, line 401 a dollar with it): the smaller, which the year at it leaves (the larger is more
        // than the year at it leaves, so can't be paid).
        BigDecimal other = leaves.apply(payout);
        if (other.compareTo(payout) != 0 && leaves.apply(other).compareTo(payout) == 0) {
            payout = payout.min(other);
        }
        // Of payouts a dollar apart that each pay all they leave (the year's lines in dollars, the shares' gains
        // turning a cent with the split), the smaller: the payout isn't elected (s. 88(1)(d.1)), the rounds rising
        // from nothing paid settle on it (docs/model/corporate-tax.md, Rounding).
        for (int i = 0; i < LARGER_TRIED; i++) {
            BigDecimal lower = payout.subtract(BigDecimal.ONE);
            if (lower.signum() < 0) {
                break;
            }
            var gains = inKindGains(f, inKind(f, f.whole(lower)));
            if (Amounts.excess(money, CorporateTaxModel.netTax(file.apply(sold(c, gain, gains))))
                            .compareTo(lower)
                    != 0) {
                break;
            }
            payout = lower;
        }
        var sold = sold(c, gain, inKindGains(f, inKind(f, f.whole(payout))));
        return new WoundUp(
                sold,
                file.apply(sold),
                Lines.NONE.toBuilder()
                        .capitalGain(gain)
                        .paidOut(payout)
                        .holders(holders(f, payout, c.taxYearEnd(), Kinds.NONE))
                        // The classes' figures add up to the money paid out, as PAID_OUT does.
                        .classes(moneyByClass(f, payout))
                        .build(),
                BigDecimal.ZERO);
    }

    /**
     * Each listed holder's part of {@code whole} as the wind-up shares it (the request's shareholders' then its other
     * holders', by id): what each class is paid at the cent ({@link #classPaid}), by its shares of the class's issued
     * shares outstanding at the cent ({@link #byHolder}).
     */
    private static Map<String, BigDecimal> wholeParts(Facts f, BigDecimal whole) {
        var parts = new LinkedHashMap<String, BigDecimal>();
        f.shareholders().forEach(h -> parts.put(h.id(), BigDecimal.ZERO));
        f.otherHolders().forEach(o -> parts.putIfAbsent(o.id(), BigDecimal.ZERO));
        if (f.shareClasses().isEmpty()) {
            return parts;
        }
        classPaid(f, whole)
                .forEach((k, paid) -> byHolder(f, k, paid).forEach((h, part) -> parts.merge(h, part, BigDecimal::add)));
        return parts;
    }

    /**
     * Each share distributed in kind among the listed holders by their parts of {@code whole} ({@link #wholeParts};
     * the convention, docs/model/corporate-tax.md, Conventions: each holder's part of each distribution its part of the
     * whole, at the cent by the largest remainder, the part no listed holder holds no one's here, all of it where no
     * holder or share is listed): its value and its cost amount at the cent, its shares in the same proportion, to the
     * response's sixteen digits.
     */
    private record InKindSplit(
            List<Map<String, BigDecimal>> values,
            List<Map<String, BigDecimal>> costs,
            List<Map<String, BigDecimal>> shares) {}

    private static InKindSplit inKind(Facts f, BigDecimal whole) {
        var parts = wholeParts(f, whole);
        var ids = new ArrayList<>(parts.keySet());
        var weights = parts.values().toArray(BigDecimal[]::new);
        BigDecimal listed = Amounts.sum(weights);
        BigDecimal rest = whole.subtract(listed).max(BigDecimal.ZERO);
        if (rest.signum() == 0 && listed.signum() == 0) {
            rest = BigDecimal.ONE;
        }
        BigDecimal total = listed.add(rest);
        var values = new ArrayList<Map<String, BigDecimal>>();
        var costs = new ArrayList<Map<String, BigDecimal>>();
        var shares = new ArrayList<Map<String, BigDecimal>>();
        for (InKind k : f.sharesDistributed()) {
            var v = byWeights(k.value(), weights, rest);
            var a = byWeights(k.adjustedCostBase(), weights, rest);
            var byValue = new LinkedHashMap<String, BigDecimal>();
            var byCost = new LinkedHashMap<String, BigDecimal>();
            var byShares = new LinkedHashMap<String, BigDecimal>();
            for (int i = 0; i < ids.size(); i++) {
                byValue.put(ids.get(i), v[i]);
                byCost.put(ids.get(i), a[i]);
                byShares.put(
                        ids.get(i), k.shares().multiply(weights[i]).divide(total, java.math.MathContext.DECIMAL64));
            }
            values.add(byValue);
            costs.add(byCost);
            shares.add(byShares);
        }
        return new InKindSplit(values, costs, shares);
    }

    /**
     * The corporation's gain on each share distributed in kind: with no parent, all of it disposed of for its value (s.
     * 69(5)(a)); with one, the parent's part for its cost amount ((a)(iii)), no gain, the rest for its value.
     */
    private static List<BigDecimal> inKindGains(Facts f, InKindSplit split) {
        var parent = f.parent().map(i -> f.shareholders().get(i).id());
        var gains = new ArrayList<BigDecimal>();
        for (int k = 0; k < f.sharesDistributed().size(); k++) {
            InKind item = f.sharesDistributed().get(k);
            BigDecimal value = item.value();
            BigDecimal cost = item.adjustedCostBase();
            if (parent.isPresent()) {
                value = value.subtract(split.values().get(k).getOrDefault(parent.get(), BigDecimal.ZERO));
                cost = cost.subtract(split.costs().get(k).getOrDefault(parent.get(), BigDecimal.ZERO));
            }
            gains.add(value.subtract(cost));
        }
        return gains;
    }

    /**
     * s. 88(1)(d): the amount the parent designates on its part of each share distributed in kind, given, or else the
     * most, in their order ({@link #bumpLimit}, {@link #bumpRoom}); nil on a holder not the parent. Paid out before
     * the winding-up, {@code paidDividends} are the payout's dividends to the parent.
     */
    private static List<BigDecimal> bumps(Facts f, BigDecimal payout, InKindSplit split, BigDecimal paidDividends) {
        var bumps = new ArrayList<BigDecimal>();
        BigDecimal room = bumpRoom(f, payout, paidDividends);
        for (int k = 0; k < f.sharesDistributed().size(); k++) {
            BigDecimal given = f.sharesDistributed().get(k).bumpDesignated();
            BigDecimal bump = given != null
                    ? given
                    : bumpLimit(f, k, split).min(room).max(BigDecimal.ZERO).setScale(2, RoundingMode.FLOOR);
            room = room.subtract(bump);
            bumps.add(bump);
        }
        return bumps;
    }

    /**
     * (d)(ii): A − (B + C) on the parent's part of the shares, A their value when the parent last acquired control, B
     * the greater of their cost amount then and immediately before the winding-up, C nil (none prescribed), each the
     * whole's by the parent's shares of them; nil where they weren't owned since control was last acquired (c).
     */
    private static BigDecimal bumpLimit(Facts f, int k, InKindSplit split) {
        InKind item = f.sharesDistributed().get(k);
        var parent = f.parent();
        BigDecimal atControl = item.fairMarketValueAtControl();
        if (parent.isEmpty() || atControl == null || item.shares().signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal held = split.shares()
                .get(k)
                .getOrDefault(f.shareholders().get(parent.get()).id(), BigDecimal.ZERO);
        BigDecimal costThen = item.costAmountAtControl() == null ? BigDecimal.ZERO : item.costAmountAtControl();
        return atControl
                .subtract(costThen.max(item.adjustedCostBase()))
                .multiply(held)
                .divide(item.shares(), Amounts.MC)
                .max(BigDecimal.ZERO);
    }

    /**
     * (d)(iii): the parent's adjusted cost base of its shares immediately before the winding-up ((b)(ii)) past (d)(i),
     * its money then and the cost amount of its shares in kind (no other property or debt here), and (i.1), the taxable
     * and capital dividends it received on its shares; nil at least. Distributing on the winding-up, its money is what
     * the year leaves; paid out before it ({@link #beside}), none is left, each class's cost base is less what it
     * returned to the parent, nil at least (s. 53(2)(a)(ii)), and the payout's dividends to it ({@code paidDividends})
     * are among (i.1)'s.
     */
    private static BigDecimal bumpRoom(Facts f, BigDecimal payout, BigDecimal paidDividends) {
        var parent = f.parent();
        if (parent.isEmpty()) {
            return BigDecimal.ZERO;
        }
        boolean beside = beside(f);
        var split = beside ? oneSplit(f, payout) : null;
        Holder h = f.shareholders().get(parent.get());
        BigDecimal costBase = BigDecimal.ZERO;
        BigDecimal dividends = beside ? paidDividends : BigDecimal.ZERO;
        for (Holding x : h.holdings()) {
            dividends = dividends.add(x.dividendsReceived());
            for (Dividend d : x.dividends()) {
                dividends = dividends.add(d.amount());
            }
        }
        if (beside) {
            for (ShareClass k : f.shareClasses()) {
                BigDecimal classCostBase = BigDecimal.ZERO;
                for (Holding x : h.holdings()) {
                    if (x.shareClass().equals(k.id())) {
                        classCostBase = classCostBase.add(x.adjustedCostBase());
                    }
                }
                if (h.sharesOf(k.id()).signum() == 0 || f.issued(k.id()).signum() == 0) {
                    costBase = costBase.add(classCostBase);
                    continue;
                }
                BigDecimal from = requireNonNull(split)
                        .classMoney()
                        .getOrDefault(k.id(), BigDecimal.ZERO)
                        .max(BigDecimal.ZERO);
                BigDecimal classReturned = from.min(capitalOf(f, k.id()));
                BigDecimal back = returnedByHolder(
                                f, k.id(), split.holderMoney().getOrDefault(k.id(), Map.of()), from, classReturned)
                        .getOrDefault(h.id(), BigDecimal.ZERO);
                costBase = costBase.add(classCostBase.subtract(back).max(BigDecimal.ZERO));
            }
        } else {
            for (Holding x : h.holdings()) {
                costBase = costBase.add(x.adjustedCostBase());
            }
        }
        return Amounts.excess(
                costBase, netCostAmount(f, beside ? BigDecimal.ZERO : payout).add(dividends));
    }

    /** (d)(i): its money after the year's tax and the cost amount of its shares in kind, past its debts (none). */
    private static BigDecimal netCostAmount(Facts f, BigDecimal payout) {
        return payout.add(Amounts.sum(f.sharesDistributed().stream()
                        .map(InKind::adjustedCostBase)
                        .toList()))
                .max(BigDecimal.ZERO);
    }

    /**
     * The most (d) lets the parent designate on its part of each share distributed in kind, in their order, those
     * before each at their most (the case's designations aside), from which a designation is drawn; nil each without a
     * parent (the shares are distributed on the winding-up on either path).
     */
    public static List<BigDecimal> mostBumps(CorporateTaxCase given) {
        var c = disposed(given);
        var f = requireNonNull(c.windUp());
        if (f.parent().isEmpty()) {
            return f.sharesDistributed().stream().map(k -> BigDecimal.ZERO).toList();
        }
        var most = c.toBuilder()
                .windUp(f.toBuilder()
                        .sharesDistributed(f.sharesDistributed().stream()
                                .map(k -> k.toBuilder().bumpDesignated(null).build())
                                .toList())
                        .build())
                .build();
        var g = requireNonNull(most.windUp());
        var lines = CorporateTaxModel.file(most).windUp();
        BigDecimal payout = lines.paidOut();
        return bumps(g, payout, inKind(g, g.whole(payout)), parentsDividends(g, lines));
    }

    /** Paid out before the winding-up ({@link #beside}), the payout's dividends to the parent; nil otherwise. */
    private static BigDecimal parentsDividends(Facts f, Lines lines) {
        if (!beside(f)) {
            return BigDecimal.ZERO;
        }
        return lines.holders().get(f.parent().orElseThrow()).dividends();
    }

    /**
     * The bump's designations past the law at {@code payout}: one past (d)(ii)'s limit on its shares, or positive where
     * nothing of them is the parent's to bump; their total past (iii)'s amount.
     */
    public static List<String> bumpRefusals(CorporateTaxCase asGiven) {
        var c = disposed(asGiven);
        var f = requireNonNull(c.windUp());
        var refused = new ArrayList<String>();
        if (f.sharesDistributed().isEmpty()) {
            return refused;
        }
        var lines = f.parent().isPresent() ? CorporateTaxModel.file(c).windUp() : null;
        BigDecimal payout = lines == null ? BigDecimal.ZERO : lines.paidOut();
        var split = inKind(f, f.whole(payout));
        BigDecimal total = BigDecimal.ZERO;
        for (int k = 0; k < f.sharesDistributed().size(); k++) {
            BigDecimal given = f.sharesDistributed().get(k).bumpDesignated();
            if (given == null) {
                continue;
            }
            total = total.add(given);
            boolean bumped = lines != null && f.sharesDistributed().get(k).fairMarketValueAtControl() != null;
            if ((!bumped && given.signum() > 0) || given.compareTo(bumpLimit(f, k, split)) > 0) {
                refused.add("windUp.sharesDistributed[" + k + "].bumpDesignated");
            }
        }
        if (refused.isEmpty()
                && lines != null
                && total.compareTo(bumpRoom(f, payout, parentsDividends(f, lines))) > 0) {
            refused.add("windUp.sharesDistributed");
        }
        return refused;
    }

    /**
     * Each class's part of {@code payout}, divided as the request's convention has it ({@link WindUpModel}) among
     * the classes with shares issued, by their issued shares outstanding (s. 84(2): "the issued shares of that class
     * outstanding"), a class with none issued paid nothing; without classes, the paid-up capital as one; exact.
     */
    private static Map<String, BigDecimal> classes(Facts f, BigDecimal payout) {
        var parts = new LinkedHashMap<String, BigDecimal>();
        if (f.shareClasses().isEmpty()) {
            parts.put("", payout);
            return parts;
        }
        var issued = f.shareClasses().stream()
                .filter(k -> f.issued(k.id()).signum() > 0)
                .toList();
        BigDecimal values = Amounts.sum(issued.stream()
                .map(ShareClass::redemptionValue)
                .filter(Objects::nonNull)
                .toList());
        BigDecimal redeemed = payout.min(values);
        BigDecimal rest = payout.subtract(redeemed);
        // The rest is the remaining property, the classes' that carry the right to it (OBCA s. 22(4)(b)).
        var alike = remainingProperty(f, issued);
        BigDecimal shares =
                Amounts.sum(alike.stream().map(k -> f.issued(k.id())).toList());
        for (ShareClass k : f.shareClasses()) {
            BigDecimal part = BigDecimal.ZERO;
            BigDecimal value = k.redemptionValue();
            if (value != null && values.signum() > 0 && issued.contains(k)) {
                part = Amounts.ratio(redeemed.multiply(value), values);
            }
            if (alike.contains(k) && shares.signum() > 0) {
                part = part.add(Amounts.ratio(rest.multiply(f.issued(k.id())), shares));
            }
            parts.put(k.id(), part);
        }
        return parts;
    }

    /**
     * Under s. 88(1), each class's money and each listed holder's in it, the shares in kind beside it, by the one split
     * (docs/model/corporate-tax.md, Conventions: each holder's part of each distribution its part of the whole, its
     * money that less its shares' value; a class's money the sum of its holders'): the whole, the money and the shares'
     * value, by the classes' rights ({@link #classPaid}) and each listed holder's part of each class ({@link
     * #byHolder}); each holder's value of the shares ({@link #inKind}) spread over its classes by its parts of them at
     * the cent, the shares no one listed holds alike; its money in a class its part less its value there. Without shares
     * in kind, {@link #classFigures}.
     */
    private static Map<String, BigDecimal> moneyByClass(Facts f, BigDecimal payout) {
        if (f.sharesDistributed().isEmpty() || f.shareClasses().isEmpty()) {
            return classFigures(f, payout);
        }
        var split = oneSplit(f, payout);
        var figures = new LinkedHashMap<String, BigDecimal>();
        for (ShareClass k : f.shareClasses()) {
            if (f.issued(k.id()).signum() == 0) {
                continue;
            }
            figures.put(
                    classKey(k.id(), null), requireNonNull(split.classMoney().get(k.id())));
            var held = new LinkedHashMap<String, BigDecimal>();
            f.shareholders().forEach(h -> held.merge(h.id(), h.sharesOf(k.id()), BigDecimal::add));
            f.otherHolders().forEach(h -> held.merge(h.id(), h.sharesOf(k.id()), BigDecimal::add));
            var parts = requireNonNull(split.holderMoney().get(k.id()));
            held.forEach((holder, shares) -> {
                if (shares.signum() > 0) {
                    figures.put(classKey(k.id(), holder), requireNonNull(parts.get(holder)));
                }
            });
        }
        return figures;
    }

    /**
     * The one split of {@code payout}, the money, with the shares in kind beside it ({@link #moneyByClass}).
     *
     * @param classMoney  each class with shares issued, its money, the sum of its holders'
     * @param holderMoney each class's, each listed holder's money in it
     * @param holderInKind each class's, each listed holder's value of the shares in kind spread there
     * @param values      each listed holder's value of the shares in kind
     */
    private record MoneySplit(
            Map<String, BigDecimal> classMoney,
            Map<String, Map<String, BigDecimal>> holderMoney,
            Map<String, Map<String, BigDecimal>> holderInKind,
            Map<String, BigDecimal> values) {}

    private static MoneySplit oneSplit(Facts f, BigDecimal payout) {
        BigDecimal whole = f.whole(payout);
        var split = inKind(f, whole);
        var paid = classPaid(f, whole);
        var ids = f.shareClasses().stream()
                .map(ShareClass::id)
                .filter(id -> f.issued(id).signum() > 0)
                .toList();
        var byClass = new LinkedHashMap<String, Map<String, BigDecimal>>();
        var unlisted = new BigDecimal[ids.size()];
        for (int k = 0; k < ids.size(); k++) {
            var parts = byHolder(f, ids.get(k), requireNonNull(paid.get(ids.get(k))));
            byClass.put(ids.get(k), parts);
            unlisted[k] = requireNonNull(paid.get(ids.get(k)))
                    .subtract(Amounts.sum(parts.values().toArray(BigDecimal[]::new)));
        }
        var value = new LinkedHashMap<String, BigDecimal>();
        for (var values : split.values()) {
            values.forEach((h, v) -> value.merge(h, v, BigDecimal::add));
        }
        BigDecimal outsideValue =
                f.inKindValue().subtract(Amounts.sum(value.values().toArray(BigDecimal[]::new)));
        var money = new LinkedHashMap<String, BigDecimal>();
        ids.forEach(id -> money.put(id, requireNonNull(paid.get(id))));
        var holderMoney = new LinkedHashMap<String, Map<String, BigDecimal>>();
        var holderInKind = new LinkedHashMap<String, Map<String, BigDecimal>>();
        byClass.forEach((id, parts) -> {
            holderMoney.put(id, new LinkedHashMap<>(parts));
            holderInKind.put(id, new LinkedHashMap<>());
        });
        value.forEach((h, v) -> {
            var weights = new BigDecimal[ids.size()];
            for (int k = 0; k < ids.size(); k++) {
                weights[k] = requireNonNull(byClass.get(ids.get(k))).getOrDefault(h, BigDecimal.ZERO);
            }
            var spread = byWeights(v, weights, BigDecimal.ZERO);
            for (int k = 0; k < ids.size(); k++) {
                String id = ids.get(k);
                BigDecimal inKind = spread[k];
                requireNonNull(holderMoney.get(id)).computeIfPresent(h, (key, m) -> m.subtract(inKind));
                requireNonNull(holderInKind.get(id)).put(h, inKind);
                money.merge(id, inKind.negate(), BigDecimal::add);
            }
        });
        var outsideSpread = byWeights(outsideValue, unlisted, BigDecimal.ZERO);
        for (int k = 0; k < ids.size(); k++) {
            money.merge(ids.get(k), outsideSpread[k].negate(), BigDecimal::add);
        }
        return new MoneySplit(money, holderMoney, holderInKind, value);
    }

    /**
     * Each class with shares issued: its part of {@code payout} ({@link #classes}), the funds or property distributed
     * to its shareholders (s. 84(2)(a)), at the cent among the classes, and each listed holder's, the request's
     * shareholders and other holders alike, by its shares of the class's issued shares outstanding (s. 84(2): "the
     * issued shares of that class outstanding"), at the cent among them ({@link #byHolder}). Without classes, none.
     */
    private static Map<String, BigDecimal> classFigures(Facts f, BigDecimal payout) {
        var figures = new LinkedHashMap<String, BigDecimal>();
        if (f.shareClasses().isEmpty()) {
            return figures;
        }
        var paid = classPaid(f, payout);
        for (ShareClass k : f.shareClasses()) {
            if (f.issued(k.id()).signum() == 0) {
                continue;
            }
            BigDecimal part = requireNonNull(paid.get(k.id()));
            figures.put(classKey(k.id(), null), part);
            var held = new LinkedHashMap<String, BigDecimal>();
            f.shareholders().forEach(h -> held.merge(h.id(), h.sharesOf(k.id()), BigDecimal::add));
            f.otherHolders().forEach(h -> held.merge(h.id(), h.sharesOf(k.id()), BigDecimal::add));
            var parts = byHolder(f, k.id(), part);
            held.forEach((holder, shares) -> {
                if (shares.signum() > 0) {
                    figures.put(classKey(k.id(), holder), requireNonNull(parts.get(holder)));
                }
            });
        }
        return figures;
    }

    /**
     * The paid-up capital the payout returns: each class's as far as what it is paid, at the cent among the classes
     * ({@link #classPaid}), goes (s. 84(2): "the paid-up capital in respect of the shares of any class"); under s.
     * 88(1), none.
     */
    private static BigDecimal returned(Facts f, BigDecimal payout) {
        if (f.intoParent()) {
            return BigDecimal.ZERO;
        }
        BigDecimal returned = BigDecimal.ZERO;
        if (beside(f)) {
            for (var e : oneSplit(f, payout).classMoney().entrySet()) {
                returned = returned.add(e.getValue().max(BigDecimal.ZERO).min(capitalOf(f, e.getKey())));
            }
            return returned;
        }
        for (var e : classPaid(f, payout).entrySet()) {
            returned = returned.add(e.getValue().min(capitalOf(f, e.getKey())));
        }
        return returned;
    }

    /** What each class is paid of {@code payout} ({@link #classes}), at the cent among the classes. */
    private static Map<String, BigDecimal> classPaid(Facts f, BigDecimal payout) {
        var parts = classes(f, payout);
        var ids = new ArrayList<>(parts.keySet());
        var exact = new BigDecimal[ids.size() + 1];
        exact[ids.size()] = BigDecimal.ZERO;
        for (int k = 0; k < ids.size(); k++) {
            exact[k] = requireNonNull(parts.get(ids.get(k)));
        }
        var atTheCent = SubsidiaryWindUp.atTheCent(exact);
        var paid = new LinkedHashMap<String, BigDecimal>();
        for (int k = 0; k < ids.size(); k++) {
            paid.put(ids.get(k), atTheCent[k]);
        }
        return paid;
    }

    /** The wind-up's dividends of each kind as its lines write them, which its holders share. */
    private record Kinds(BigDecimal capital, BigDecimal eligible, BigDecimal nonEligible) {

        static final Kinds NONE = new Kinds(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

        static Kinds written(BigDecimal capital, BigDecimal eligible, BigDecimal nonEligible) {
            return new Kinds(Amounts.atTheCent(capital), Amounts.atTheCent(eligible), Amounts.atTheCent(nonEligible));
        }

        BigDecimal total() {
            return capital.add(eligible).add(nonEligible);
        }
    }

    /**
     * Each holder's part of {@code payout}, in the facts' order, the winding-up on {@code day}, as its slips write it
     * (the T5's boxes). The law gives each holder its proportion (s. 84(2)); the cent it leaves open goes by the
     * convention (docs/model/conventions.md, Splitting an amount at the cent): what each class is paid, at the cent
     * among the classes; each holder's part of it and of its s. 84(2) dividend (what it's paid less the paid-up capital
     * it returns), at the cent among the class's issued shares among every holder listed, the shares no one listed holds
     * the rest's ({@link #returnedByHolder}), its capital returned what it's paid less that; each kind of dividend
     * within each holder's dividend ({@link SubsidiaryWindUp#kindsWithin}), the rest's what the dividends are past
     * theirs.
     */
    private static List<HolderPart> holders(Facts f, BigDecimal payout, LocalDate day, Kinds kinds) {
        boolean beside = beside(f);
        BigDecimal whole = f.whole(payout);
        var inKind = inKind(f, whole);
        var bumps = f.intoParent() ? bumps(f, payout, inKind, BigDecimal.ZERO) : List.<BigDecimal>of();
        var paidAtTheCent = classPaid(f, whole);
        var ids = new ArrayList<>(paidAtTheCent.keySet());
        var classPaid = ids.stream().map(paidAtTheCent::get).toArray(BigDecimal[]::new);
        // Paid out before the winding-up with shares in kind beside the money: each class pays from its money.
        var money = beside ? oneSplit(f, payout) : null;
        var classReturned = new BigDecimal[ids.size()];
        var classFrom = new BigDecimal[ids.size()];
        for (int k = 0; k < ids.size(); k++) {
            classFrom[k] = money == null
                    ? classPaid[k]
                    : money.classMoney()
                            .getOrDefault(ids.get(k), BigDecimal.ZERO)
                            .max(BigDecimal.ZERO);
            classReturned[k] = f.intoParent() ? BigDecimal.ZERO : classFrom[k].min(capitalOf(f, ids.get(k)));
        }
        int n = f.shareholders().size();
        var paidByClass = new BigDecimal[n][ids.size()];
        var returnedByClass = new BigDecimal[n][ids.size()];
        var inKindByClass = new BigDecimal[n][ids.size()];
        var holderIds = f.shareholders().stream().map(Holder::id).toList();
        for (int k = 0; k < ids.size(); k++) {
            String id = ids.get(k);
            var paid = money == null
                    ? byHolder(f, id, classPaid[k])
                    : money.holderMoney().getOrDefault(id, Map.of());
            var spread = money == null
                    ? Map.<String, BigDecimal>of()
                    : money.holderInKind().getOrDefault(id, Map.of());
            var returned = returnedByHolder(f, id, paid, classFrom[k], classReturned[k]);
            for (int i = 0; i < n; i++) {
                paidByClass[i][k] = paid.getOrDefault(holderIds.get(i), BigDecimal.ZERO);
                returnedByClass[i][k] = returned.getOrDefault(holderIds.get(i), BigDecimal.ZERO);
                inKindByClass[i][k] = spread.getOrDefault(holderIds.get(i), BigDecimal.ZERO);
            }
        }
        var paid = new BigDecimal[n];
        var back = new BigDecimal[n];
        for (int i = 0; i < n; i++) {
            paid[i] = Amounts.sum(paidByClass[i]);
            back[i] = Amounts.sum(returnedByClass[i]);
        }
        var own = new BigDecimal[n];
        for (int i = 0; i < n; i++) {
            own[i] = paid[i].subtract(back[i]).max(BigDecimal.ZERO);
        }
        BigDecimal ownTotal = Amounts.sum(own);
        BigDecimal outside = kinds.total().subtract(ownTotal).max(BigDecimal.ZERO);
        var kindsByHolder = SubsidiaryWindUp.kindsWithin(kinds.capital(), kinds.eligible(), own, outside);
        var capital = kindsByHolder[0];
        var eligible = kindsByHolder[1];
        var nonEligible = kindsByHolder[2];
        var holders = new ArrayList<HolderPart>();
        int parent = f.parent().orElse(-1);
        if (beside) {
            // Paid out before the winding-up, the shares in kind are still distributed to the parent on it ((c), (d)).
            bumps = bumps(
                    f, payout, inKind, capital[parent].add(eligible[parent]).add(nonEligible[parent]));
        }
        for (int i = 0; i < n; i++) {
            Holder h = f.shareholders().get(i);
            // The parent's part passes at its cost amount ((a)(iii)), distributed on the winding-up either way.
            var received = received(f, h.id(), i == parent, inKind, bumps);
            if (i == parent && f.intoParent()) {
                holders.add(parent(f, h, payout).toBuilder()
                        .sharesReceived(received)
                        .build());
                continue;
            }
            BigDecimal dividends = f.intoParent()
                    ? BigDecimal.ZERO
                    : capital[i].add(eligible[i]).add(nonEligible[i]);
            // Paid out before the winding-up into a parent, another holder's shares in kind are among its proceeds (s.
            // 54 (j)): s. 84(2) doesn't apply to the winding-up ((d.1)).
            BigDecimal value = beside && i != parent
                    ? requireNonNull(money).values().getOrDefault(h.id(), BigDecimal.ZERO)
                    : BigDecimal.ZERO;
            BigDecimal proceeds = f.intoParent() ? paid[i] : back[i].add(value);
            var held = new ArrayList<Integer>();
            for (int k = 0; k < ids.size(); k++) {
                if (f.issued(ids.get(k)).signum() > 0 && h.sharesOf(ids.get(k)).signum() > 0) {
                    held.add(k);
                }
            }
            BigDecimal gain;
            BigDecimal less;
            if (held.size() <= 1) {
                String shareClass = held.isEmpty() ? null : ids.get(held.getFirst());
                gain = gain(f, h, i == parent, shareClass, proceeds, dividends, day);
                less = lessDividendsReceived(h, i == parent, shareClass, proceeds, gain);
            } else {
                gain = BigDecimal.ZERO;
                less = BigDecimal.ZERO;
                for (int k : held) {
                    BigDecimal classProceeds = f.intoParent()
                            ? paidByClass[i][k]
                            : returnedByClass[i][k].add(i == parent ? BigDecimal.ZERO : inKindByClass[i][k]);
                    BigDecimal classDividends =
                            f.intoParent() ? BigDecimal.ZERO : paidByClass[i][k].subtract(returnedByClass[i][k]);
                    BigDecimal classGain = gain(f, h, i == parent, ids.get(k), classProceeds, classDividends, day);
                    gain = gain.add(classGain);
                    less = less.add(lessDividendsReceived(h, i == parent, ids.get(k), classProceeds, classGain));
                }
            }
            if (beside && i == parent) {
                gain = gain.add(heldAtTheWindingUp(f, h, ids, returnedByClass[i]));
            }
            holders.add(new HolderPart(f.intoParent() ? BigDecimal.ZERO : back[i], dividends, gain, less, received));
        }
        return holders;
    }

    /**
     * The holder's part of each share distributed in kind that it receives any of: the parent's cost its cost amount
     * plus its bump ((c)(ii)), every other holder's their value (s. 69(5)(b)).
     */
    private static List<Received> received(
            Facts f, String holder, boolean isParent, InKindSplit split, List<BigDecimal> bumps) {
        var received = new ArrayList<Received>();
        for (int k = 0; k < f.sharesDistributed().size(); k++) {
            BigDecimal shares = split.shares().get(k).getOrDefault(holder, BigDecimal.ZERO);
            if (shares.signum() == 0) {
                continue;
            }
            BigDecimal cost = isParent
                    ? split.costs()
                            .get(k)
                            .getOrDefault(holder, BigDecimal.ZERO)
                            .add(bumps.isEmpty() ? BigDecimal.ZERO : bumps.get(k))
                    : split.values().get(k).getOrDefault(holder, BigDecimal.ZERO);
            received.add(new Received(f.sharesDistributed().get(k).corporation(), shares, cost));
        }
        return received;
    }

    /**
     * Its gain on its shares of the class {@code shareClass} (none: it holds none given): their proceeds (s. 54
     * "proceeds of disposition" (j): what it receives but the s. 84(2) dividend, so the paid-up capital returned; under
     * s. 88(1), no dividend, all it receives) less their adjusted cost base; a loss less the dividends received on them
     * (s. 112(3)(b): the wind-up's own taxable and capital dividends among them), nil at least share by share, but those s. 112(3.01)
     * excludes ({@link #counted}). A parent paid out before the winding-up (s. 88(1), not distributing on it): the
     * paid-up capital returned comes off its cost base (s. 53(2)(a)(ii)), what's past it a gain (s. 40(3)), and the
     * winding-up disposes of the shares, nothing left to distribute, at the cost base left (s. 88(1)(b)(ii)): a gain
     * only.
     */
    private static BigDecimal gain(
            Facts f,
            Holder h,
            boolean isParent,
            @Nullable String shareClass,
            BigDecimal proceeds,
            BigDecimal dividends,
            LocalDate day) {
        var holdings = h.holdings().stream()
                .filter(holding -> holding.shareClass().equals(shareClass))
                .toList();
        if (holdings.isEmpty() || (isParent && !f.intoParent())) {
            BigDecimal gain = proceeds;
            for (Holding holding : holdings) {
                gain = gain.subtract(holding.adjustedCostBase());
            }
            if (isParent && !f.intoParent()) {
                return gain.max(BigDecimal.ZERO);
            }
            BigDecimal counted = shareClass == null ? dividends : BigDecimal.ZERO;
            return gain.signum() < 0 ? gain.add(counted).min(BigDecimal.ZERO) : gain;
        }
        // The class's shares identical properties, their cost averaged (s. 47(1)): each holding's part of the gain by
        // its shares; a loss on each share less the dividends received on it (s. 112(3): "received ... on the share",
        // the wind-up's by the holding's shares), nil at least share by share, so a holding's dividends shelter no
        // other's loss.
        BigDecimal held = Amounts.sum(holdings.stream().map(Holding::shares).toList());
        BigDecimal gain = proceeds;
        for (Holding holding : holdings) {
            gain = gain.subtract(holding.adjustedCostBase());
        }
        if (gain.signum() >= 0) {
            return gain;
        }
        BigDecimal loss = BigDecimal.ZERO;
        for (Holding holding : holdings) {
            BigDecimal part = held.signum() == 0
                    ? BigDecimal.ONE.divide(BigDecimal.valueOf(holdings.size()), Amounts.MC)
                    : holding.shares().divide(held, Amounts.MC);
            loss = loss.add(gain.multiply(part)
                    .add(counted(f, h, holding, dividends.multiply(part), day))
                    .min(BigDecimal.ZERO));
        }
        return holdings.size() == 1 ? loss : loss.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * What s. 112(3)(b) took off its loss on its shares of the class {@code shareClass} ({@link #gain}'s {@code gain}):
     * that gain less the gain before the reduction, their proceeds less their adjusted cost base; none where no loss is
     * reduced (a gain, or a parent paid out before the winding-up, whose shares s. 88(1)(b) disposes of at no loss).
     */
    private static BigDecimal lessDividendsReceived(
            Holder h, boolean isParent, @Nullable String shareClass, BigDecimal proceeds, BigDecimal gain) {
        if (isParent) {
            return BigDecimal.ZERO;
        }
        BigDecimal before = proceeds;
        for (Holding holding : h.holdings()) {
            if (holding.shareClass().equals(shareClass)) {
                before = before.subtract(holding.adjustedCostBase());
            }
        }
        return before.signum() < 0 ? gain.subtract(before) : BigDecimal.ZERO;
    }

    private static BigDecimal capitalOf(Facts f, String shareClass) {
        if (shareClass.isEmpty()) {
            return f.paidUpCapital();
        }
        return f.shareClasses().stream()
                .filter(k -> k.id().equals(shareClass))
                .map(ShareClass::paidUpCapital)
                .findFirst()
                .orElse(BigDecimal.ZERO);
    }

    /**
     * {@code amount}, a class's at the cent, among every holder the request lists of the class {@code shareClass} (its
     * shareholders' then its other holders', by id) by their shares of the class's issued, the shares no one listed
     * holds the rest's, at the cent ({@link #byWeights}).
     */
    private static Map<String, BigDecimal> byHolder(Facts f, String shareClass, BigDecimal amount) {
        var held = new LinkedHashMap<String, BigDecimal>();
        BigDecimal issued = f.issued(shareClass);
        if (issued.signum() == 0) {
            return held;
        }
        f.shareholders().forEach(h -> held.merge(h.id(), h.sharesOf(shareClass), BigDecimal::add));
        f.otherHolders().forEach(h -> held.merge(h.id(), h.sharesOf(shareClass), BigDecimal::add));
        var weights = held.values().toArray(BigDecimal[]::new);
        var parts =
                byWeights(amount, weights, issued.subtract(Amounts.sum(weights)).max(BigDecimal.ZERO));
        int i = 0;
        for (var e : held.entrySet()) {
            e.setValue(parts[i++]);
        }
        return held;
    }

    /**
     * Each listed holder's paid-up capital returned in the class {@code shareClass}: what it's paid there ({@code
     * paid}) less its s. 84(2) dividend, "that proportion of the amount of the excess [{@code from} less {@code
     * returned}] that the number of the shares of that class held by the person ... is of the number of the issued
     * shares of that class", at the cent among every listed holder and the shares no one listed holds (the rest's,
     * losing every tie) by the largest remainder (docs/model/conventions.md), each dividend within what it's paid
     * ({@link SubsidiaryWindUp#atTheCentWithin}), so no holder's capital returned is below nil or past what it's paid.
     */
    private static Map<String, BigDecimal> returnedByHolder(
            Facts f, String shareClass, Map<String, BigDecimal> paid, BigDecimal from, BigDecimal returned) {
        var held = new LinkedHashMap<String, BigDecimal>();
        BigDecimal issued = f.issued(shareClass);
        if (issued.signum() == 0) {
            return held;
        }
        f.shareholders().forEach(h -> held.merge(h.id(), h.sharesOf(shareClass), BigDecimal::add));
        f.otherHolders().forEach(h -> held.merge(h.id(), h.sharesOf(shareClass), BigDecimal::add));
        var ids = new ArrayList<>(held.keySet());
        BigDecimal excess = from.subtract(returned).max(BigDecimal.ZERO);
        BigDecimal rest = issued.subtract(Amounts.sum(held.values().toArray(BigDecimal[]::new)))
                .max(BigDecimal.ZERO);
        BigDecimal total = Amounts.sum(held.values().toArray(BigDecimal[]::new)).add(rest);
        var exact = new BigDecimal[ids.size() + 1];
        var caps = new BigDecimal[ids.size() + 1];
        BigDecimal listedPaid = BigDecimal.ZERO;
        for (int i = 0; i < ids.size(); i++) {
            BigDecimal p = paid.getOrDefault(ids.get(i), BigDecimal.ZERO);
            listedPaid = listedPaid.add(p);
            caps[i] = p.max(BigDecimal.ZERO);
            exact[i] = excess.multiply(requireNonNull(held.get(ids.get(i)))).divide(total, Amounts.MC);
        }
        caps[ids.size()] = from.subtract(listedPaid).max(BigDecimal.ZERO);
        exact[ids.size()] = excess.multiply(rest).divide(total, Amounts.MC);
        var dividends = SubsidiaryWindUp.atTheCentWithin(true, caps, exact);
        var back = new LinkedHashMap<String, BigDecimal>();
        for (int i = 0; i < ids.size(); i++) {
            back.put(ids.get(i), paid.getOrDefault(ids.get(i), BigDecimal.ZERO).subtract(dividends[i]));
        }
        return back;
    }

    /** {@code amount} among {@code weights} and the rest's at the cent ({@link SubsidiaryWindUp#atTheCent}). */
    private static BigDecimal[] byWeights(BigDecimal amount, BigDecimal[] weights, BigDecimal rest) {
        BigDecimal total = Amounts.sum(weights).add(rest);
        var exact = new BigDecimal[weights.length + 1];
        for (int i = 0; i < weights.length; i++) {
            exact[i] = total.signum() == 0
                    ? BigDecimal.ZERO
                    : amount.multiply(weights[i]).divide(total, Amounts.MC);
        }
        exact[weights.length] =
                total.signum() == 0 ? BigDecimal.ZERO : amount.multiply(rest).divide(total, Amounts.MC);
        return java.util.Arrays.copyOf(SubsidiaryWindUp.atTheCent(exact), weights.length);
    }

    /**
     * The dividends received on the holding that s. 112(3)(b) counts against its loss: those given without s.
     * 112(3.01)'s facts, and each other but where the holder establishes (a) on the dividend's own day and (b) for the
     * disposition on {@code day}: the earlier ones' (a) from their day's payer shares and persons, the winding-up's own
     * ({@code windUps}, received at the distribution on the closing day) from its shares immediately before (no change
     * between them given) and the persons at the distribution.
     */
    private static BigDecimal counted(Facts f, Holder h, Holding holding, BigDecimal windUps, LocalDate day) {
        boolean heldTheYear = holding.ownedThroughoutTheYearBefore(day);
        BigDecimal counted = holding.dividendsReceived();
        for (Dividend d : holding.dividends()) {
            var payer = d.payerShares();
            boolean excluded = heldTheYear && payer != null && payer.fivePercentOrLess(h.id(), d.notAtArmsLength());
            if (!excluded) {
                counted = counted.add(d.amount());
            }
        }
        if (!(heldTheYear && f.fivePercentOrLessAtTheDistribution(h))) {
            counted = counted.add(windUps);
        }
        return counted;
    }

    /**
     * s. 88(1)(b): the parent's shares disposed of for the greater of (i) the lesser of their paid-up capital (s. 89(1)
     * "paid-up capital" (a): each class's over its issued shares, for each share; the law's figure for one holder,
     * which no line writes, so unrounded: docs/model/conventions.md, A form's precision) and (d)(i)'s amount
     * ({@link #netCostAmount}) and (ii)
     * their adjusted cost base: never a loss; no paid-up capital returned and no dividend ((d.1)).
     */
    private static HolderPart parent(Facts f, Holder h, BigDecimal payout) {
        BigDecimal paidUpCapital = BigDecimal.ZERO;
        BigDecimal costBase = BigDecimal.ZERO;
        for (Holding holding : h.holdings()) {
            BigDecimal issued = f.issued(holding.shareClass());
            BigDecimal classCapital = f.shareClasses().stream()
                    .filter(k -> k.id().equals(holding.shareClass()))
                    .map(ShareClass::paidUpCapital)
                    .findFirst()
                    .orElse(BigDecimal.ZERO);
            if (issued.signum() > 0) {
                paidUpCapital = paidUpCapital.add(Amounts.ratio(classCapital.multiply(holding.shares()), issued));
            }
            costBase = costBase.add(holding.adjustedCostBase());
        }
        BigDecimal proceeds = SubsidiaryWindUp.sharesProceeds(paidUpCapital, netCostAmount(f, payout), costBase);
        return new HolderPart(
                BigDecimal.ZERO, BigDecimal.ZERO, proceeds.subtract(costBase), BigDecimal.ZERO, List.of());
    }

    /**
     * Paid out before the winding-up, the parent's shares are disposed of on it (s. 88(1)(b)) for the greater of (i) the
     * lesser of their paid-up capital left (s. 89(1) "paid-up capital" (a), each class's over its issued shares, less
     * what was returned on them) and (d)(i)'s net cost amount (the cost amount of the shares in kind it still holds, to
     * be distributed on it: no money left), and (ii) their adjusted cost base left: each class's less what was returned
     * on it (s. 53(2)(a)(ii)), nil at least, what was past it a gain already (s. 40(3)). What that adds to its gain: past
     * the cost base left, never a loss.
     */
    private static BigDecimal heldAtTheWindingUp(Facts f, Holder h, List<String> ids, BigDecimal[] returned) {
        BigDecimal paidUpCapital = BigDecimal.ZERO;
        BigDecimal costBaseLeft = BigDecimal.ZERO;
        BigDecimal back = Amounts.sum(returned);
        for (int k = 0; k < ids.size(); k++) {
            String id = ids.get(k);
            BigDecimal shares = h.sharesOf(id);
            BigDecimal issued = f.issued(id);
            if (shares.signum() == 0 || issued.signum() == 0) {
                continue;
            }
            paidUpCapital = paidUpCapital.add(Amounts.ratio(capitalOf(f, id).multiply(shares), issued));
            BigDecimal costBase = BigDecimal.ZERO;
            for (Holding holding : h.holdings()) {
                if (holding.shareClass().equals(id)) {
                    costBase = costBase.add(holding.adjustedCostBase());
                }
            }
            costBaseLeft = costBaseLeft.add(costBase.subtract(returned[k]).max(BigDecimal.ZERO));
        }
        BigDecimal netCost = Amounts.sum(
                f.sharesDistributed().stream().map(InKind::adjustedCostBase).toList());
        BigDecimal proceeds = SubsidiaryWindUp.sharesProceeds(paidUpCapital.subtract(back), netCost, costBaseLeft);
        return proceeds.subtract(costBaseLeft).max(BigDecimal.ZERO);
    }

    /** How a payout divides: the paid-up capital, the capital dividend, the eligible, and the rest. */
    private record Split(
            Function<BigDecimal, BigDecimal> returnedAt,
            Function<BigDecimal, BigDecimal> dividendsAt,
            BigDecimal account,
            @Nullable BigDecimal capitalLimit,
            @Nullable BigDecimal designated,
            BigDecimal eligibleRoom) {

        BigDecimal returned(BigDecimal payout) {
            return returnedAt.apply(payout);
        }

        /**
         * s. 84(2): class by class, what its part of the funds exceeds the paid-up capital returned on it (each part
         * returning no more than it is), so with no division's remainder between the payout and the classes' parts.
         */
        BigDecimal dividends(BigDecimal payout) {
            return dividendsAt.apply(payout);
        }

        /**
         * s. 83(2): the dividend the corporation elects on (T2054 line 100), an election past the s. 84(2) dividend
         * refused; within it and past the account, its excess taxed by s. 184(2); none elected, the account, a dividend
         * paid in money, so floored to the cent.
         */
        BigDecimal capital(BigDecimal payout) {
            BigDecimal paidable = account.signum() > 0 ? account.setScale(2, RoundingMode.FLOOR) : account;
            return dividends(payout).min(capitalLimit == null ? paidable : capitalLimit);
        }

        /**
         * s. 89(14): the part designated, "a portion of a dividend", so the taxable dividend at most (a designation past
         * it is refused, the year it leaves worked with the whole); none designated, up to the pool's room.
         */
        BigDecimal eligible(BigDecimal payout) {
            BigDecimal taxable = dividends(payout).subtract(capital(payout));
            return (designated == null ? eligibleRoom : designated).min(taxable);
        }

        BigDecimal taxable(BigDecimal payout) {
            return dividends(payout).subtract(capital(payout));
        }
    }

    /**
     * The capital dividend account and the GRIP the wind-up's dividends take: the account immediately before them, the
     * investments sold (s. 83(2)(a)), and the year's GRIP less the eligible dividends paid earlier in it.
     */
    public record Accounts(BigDecimal capitalDividendAccount, BigDecimal grip) {}

    public static Accounts accounts(CorporateTaxCase given) {
        var c = disposed(given);
        var f = requireNonNull(c.windUp());
        T2 before = CorporateTaxModel.file(sold(c, f.investments().subtract(f.investmentsCostBase())));
        return new Accounts(
                before.schedule89().closing().written(),
                Amounts.excess(before.schedule53().grip(), c.investmentIncome().eligibleDividendsPaid()));
    }

    /**
     * The investments sold on the year's last day, the gain (a loss negative) in the year's and the account's: first of
     * the day's events, as a case lists a day's dividends after its other events, so the account immediately before a
     * capital dividend that day counts the sale (s. 83(2)(a); "capital dividend account" (a), the period ending
     * immediately before it).
     */
    static CorporateTaxCase sold(CorporateTaxCase given, BigDecimal gain) {
        var c = disposed(given);
        var f = c.windUp();
        if (f == null || f.sharesDistributed().isEmpty()) {
            return sold(c, gain, List.of());
        }
        if (f.intoParent()) {
            return intoParent(c, CorporateTaxModel::carryingOn).c();
        }
        if (f.parent().isPresent()) {
            return soldAt(c, gain, f.fundsDistributed() == null ? BigDecimal.ZERO : f.fundsDistributed());
        }
        return sold(c, gain, inKindGains(f, inKind(f, BigDecimal.ZERO)));
    }

    /**
     * {@link #sold(CorporateTaxCase, BigDecimal)}, paid out before the winding-up into a parent with shares in kind
     * ({@link #beside}) at {@code payout}: the parts not the parent's disposed of for their value (s. 69(5)(a)), shared
     * from the whole the money paid out and the shares' value make; the parent's at their cost amount ((a)(iii)).
     */
    private static CorporateTaxCase soldAt(CorporateTaxCase c, BigDecimal gain, BigDecimal payout) {
        var f = c.windUp();
        if (f == null || !beside(f)) {
            return sold(c, gain);
        }
        return sold(c, gain, inKindGains(f, inKind(f, f.whole(payout))));
    }

    /**
     * Paid out before the winding-up into its parent (s. 88(1), not distributing on it), with shares in kind beside
     * the money: the s. 84(2) payout is the money alone, each class's and each holder's by the one split ({@link
     * #oneSplit}).
     */
    static boolean beside(Facts f) {
        return !f.sharesDistributed().isEmpty()
                && !f.shareClasses().isEmpty()
                && f.parent().isPresent()
                && !f.intoParent();
    }

    /**
     * With {@code inKind}, the gain on each share distributed in kind (s. 69(5)(a), immediately before the winding-up),
     * each a row of its own beside the investments' and in the account's (a), as the investments' are.
     */
    private static CorporateTaxCase sold(CorporateTaxCase c, BigDecimal gain, List<BigDecimal> inKind) {
        var events = new ArrayList<>(c.capitalDividendAccount().events());
        BigDecimal rate = c.inclusionRateOn(c.taxYearEnd());
        for (BigDecimal g : inKind.reversed()) {
            if (g.signum() != 0) {
                events.addFirst(CapitalDividendAccountModel.Disposition.builder()
                        .date(c.taxYearEnd())
                        .gain(g)
                        .taxablePart(Amounts.times(g, rate))
                        .build());
            }
        }
        if (gain.signum() != 0) {
            events.addFirst(CapitalDividendAccountModel.Disposition.builder()
                    .date(c.taxYearEnd())
                    .gain(gain)
                    .taxablePart(Amounts.times(gain, rate))
                    .build());
        }
        var rows = new ArrayList<>(c.statements().ownDispositions());
        var distributed =
                c.windUp() == null ? List.<BigDecimal>of() : c.windUp().distributedGains();
        rows.addAll(distributed);
        rows.add(gain.subtract(Amounts.sum(distributed)));
        rows.addAll(inKind);
        return c.toBuilder()
                .windUp(null)
                .statements(
                        c
                                .statements()
                                .withGain(gain.add(Amounts.sum(inKind)), gain.add(Amounts.sum(inKind)))
                                .toBuilder()
                                .ownDispositions(rows)
                                .build())
                .capitalDividendAccount(
                        c.capitalDividendAccount().toBuilder().events(events).build())
                .build();
    }

    /** The payout's dividends paid on the year's last day, the capital dividend after the day's other events. */
    private static CorporateTaxCase paid(CorporateTaxCase sold, Split split, BigDecimal payout) {
        var events = new ArrayList<>(sold.capitalDividendAccount().events());
        BigDecimal capital = split.capital(payout);
        if (capital.signum() > 0) {
            events.add(CapitalDividendAccountModel.CapitalDividendPaid.builder()
                    .date(sold.taxYearEnd())
                    .amount(capital)
                    .build());
        }
        var income = sold.investmentIncome();
        return sold.toBuilder()
                .capitalDividendAccount(
                        sold.capitalDividendAccount().toBuilder().events(events).build())
                .investmentIncome(income.toBuilder()
                        .taxableDividendsPaid(income.taxableDividendsPaid().add(split.taxable(payout)))
                        .eligibleDividendsPaid(income.eligibleDividendsPaid().add(split.eligible(payout)))
                        .build())
                .build();
    }
}
