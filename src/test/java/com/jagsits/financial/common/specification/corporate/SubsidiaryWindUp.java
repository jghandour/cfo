package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A parent winding up with a subsidiary it holds part of, the subsidiary wound up first the same day, worked from the
 * law independently of the engine: ITA s. 84(2) (the subsidiary's payout past its paid-up capital a dividend on its
 * shares, each holder's by its shares), s. 112(1) (the taxable dividends deducted from the parent's income), s.
 * 186(1)(b) and (4) (Part IV on a connected payer's dividends: the parent's share of the payer's dividend refund), s.
 * 89(1) "capital dividend account" (b) (the capital dividend received joins its account) and "general rate income
 * pool" (the eligible dividends received join its pool), s. 54 "proceeds of disposition" (j) and s. 112(3), (3.01)
 * and (6.1) (the parent's gain or loss on the shares), and s. 88(1) where it applies, as stored in
 * src/test/resources/law (ita-2026-11-29), read 2026-11-12 to 2026-11-14.
 *
 * <p>Under 90% of the subsidiary's shares s. 88(1) doesn't apply (its opening words), so s. 84(2) deems the dividend
 * ((d.1) doesn't lift it). The parent is connected with the subsidiary (s. 186(4)(b)) where its share, of the votes and
 * the value alike (one class), is more than 10%. Facts the case can't express: the subsidiary's other holders outside
 * the parent, at arm's length with it (none of them controlling it with the parent, s. 186(2)); the subsidiary's
 * property other than its money and investments, and its debts other than the year's tax (s. 88(1)(d)(i)); the
 * prescribed amount of s. 88(1)(d)(ii)'s C (nil); ineligible property (s. 88(1)(c)(iii) to (vi)); the shares' own
 * paid-up capital (the parent's share of the subsidiary's taken).
 *
 * <p>Where the subsidiary's facts list its shareholders by class, the parent the one among them, its part is its own
 * holder's line of the subsidiary's wind-up, class by class (s. 84(2), WindUpModel), its gain under 90% on shares of
 * several classes class by class too, and its connection still read from its {@code share}, the same part of each
 * class.
 */
public final class SubsidiaryWindUp {

    private SubsidiaryWindUp() {}

    /** The subsidiary's issued shares where its holders' are drawn: a share to the ten-thousandth a whole number. */
    public static final BigDecimal ISSUED = BigDecimal.valueOf(10_000);

    /**
     * How the parent holds the subsidiary and how the subsidiary winds up (the request's Subsidiary).
     *
     * @param share                    the parent's part of the subsidiary's shares and payout
     * @param parent                   wound up into the parent under s. 88(1): 90% or more of each class the
     *                                 parent's, the rest held at arm's length
     * @param propertyDistributed      under s. 88(1), every share the parent's, its property distributed to it rather
     *                                 than sold and paid out
     * @param paidOutBefore            under s. 88(1), not in kind: its investments sold and all it has paid out before
     *                                 the winding-up begins (dividends declared, paid-up capital returned), the
     *                                 winding-up then distributing nothing; else all it has distributed on the
     *                                 winding-up (the request's distributedOnWindingUp)
     * @param sharesAdjustedCostBase   the parent's adjusted cost base of its shares (none: not given, no gain worked
     *                                 out and no bump)
     * @param dividendsReceived        the taxable dividends deductible under s. 112 and the capital dividends the
     *                                 parent received on the shares before the wind-up, but those s. 112(3.01) leaves
     *                                 out
     * @param windUpDividendsExcluded  under 90%, the parent establishing s. 112(3.01)'s facts for the wind-up's own
     *                                 dividends (5% or less of each class, the shares owned the 365 days before)
     * @param connected                connected with the subsidiary, whatever its share (none: where its share is more
     *                                 than 10%, s. 186(4)(b))
     * @param fairMarketValueAtControl the investments' value when the parent last acquired control of the subsidiary,
     *                                 owned without interruption since (none: no bump)
     * @param costAmountAtControl      their cost amount to the subsidiary then
     * @param bumpDesignated           s. 88(1)(d): the amount "as is designated by the parent" added to the cost of the
     *                                 investments distributed to it, within what (d) allows ({@link #mostBump}); none:
     *                                 the most (the shares at death calculator's own, where its request names none)
     * @param lots                     under 90%, its shares by when it last acquired them (the request's holdings),
     *                                 each with its cost base and the dividends received on it before the wind-up;
     *                                 given, they take the place of the cost base, the dividends and the exclusion
     *                                 above, and every share is in one
     */
    @Builder(toBuilder = true)
    public record Holding(
            BigDecimal share,
            boolean parent,
            boolean propertyDistributed,
            boolean paidOutBefore,
            @Nullable BigDecimal sharesAdjustedCostBase,
            BigDecimal dividendsReceived,
            boolean windUpDividendsExcluded,
            @Nullable Boolean connected,
            @Nullable BigDecimal fairMarketValueAtControl,
            @Nullable BigDecimal costAmountAtControl,
            @Nullable BigDecimal bumpDesignated,
            List<Lot> lots) {
        public Holding {
            requireNonNull(share);
            requireNonNull(dividendsReceived);
            lots = lots == null ? List.of() : List.copyOf(lots);
        }

        public static HoldingBuilder builder() {
            return new HoldingBuilder().dividendsReceived(BigDecimal.ZERO).lots(List.of());
        }
    }

    /**
     * Shares of the subsidiary last acquired on one day (s. 112(3.01)(b), share by share).
     *
     * @param part             its part of the holder's shares
     * @param adjustedCostBase their adjusted cost base
     * @param dividendsReceived the dividends deductible under s. 112 and the capital dividends received on them before
     *                         the wind-up
     * @param ownedSince       the latest day it acquired them (none: not established)
     */
    @Builder(toBuilder = true)
    public record Lot(
            BigDecimal part,
            BigDecimal adjustedCostBase,
            BigDecimal dividendsReceived,
            @Nullable LocalDate ownedSince) {
        public Lot {
            requireNonNull(part);
            requireNonNull(adjustedCostBase);
            requireNonNull(dividendsReceived);
        }
    }

    /**
     * The parent's year with the subsidiary's wind-up in it, as {@code holding} has it, its property received on
     * {@code received} (none given, the subsidiary's account's components in the parent's opening).
     */
    public static CorporateTaxCase with(
            CorporateTaxCase parent, CorporateTaxCase given, Holding holding, @Nullable LocalDate received) {
        var subsidiary = distributesItsProperty(holding) ? given : disposed(given, holding);
        UnaryOperator<CorporateTaxCase> filed;
        if (!holding.parent()) {
            filed = s -> withSubsidiary(parent, s, holding);
        } else if (holding.paidOutBefore() && !holding.propertyDistributed()) {
            filed = s -> paidOutBefore(parent, s, holding, received);
        } else {
            return woundUpInto(parent, subsidiary, holding, received);
        }
        return filed.apply(taken(subsidiary, filed));
    }

    /**
     * Under s. 88(1), the subsidiary paying out all it has before the winding-up begins: the parent's year with its
     * share of the payout as {@link #withSubsidiary} has it (the dividends declared taxable dividends deductible under
     * s. 112(1), Part IV on the connected payer's refund, s. 186(1)(b), the capital dividend into its account), its
     * gain on the shares {@link #sharesGainPaidOutBefore}'s, and the subsidiary's capital dividend account's components
     * left after it joining the parent's (s. 88(1)(e.2), 87(2)(z.1): the same corporation). Its RDTOH doesn't join: s.
     * 87(2)(aa) adds what it had at the end of "its taxation year during which its assets were distributed to the
     * parent on the winding-up" ((e.2)(v)), and none were, all paid out before (a reading of (v)'s words); nor its GRIP,
     * whose s. 89(6) reaches the parent only at the end of its year after.
     */
    private static CorporateTaxCase paidOutBefore(
            CorporateTaxCase parent, CorporateTaxCase subsidiary, Holding h, @Nullable LocalDate received) {
        var withDividends = withSubsidiary(parent, subsidiary, h);
        T2 sub = CorporateTaxModel.file(subsidiary);
        var facts = requireNonNull(subsidiary.windUp());
        var sold = WindUpModel.sold(subsidiary, facts.investments().subtract(facts.investmentsCostBase()));
        var closing = CapitalDividendAccountModel.of(
                        SafeIncomeModel.applied(sold).capitalDividendAccount())
                .closing();
        // What it paid as capital dividends before the winding-up comes off the components it leaves.
        var theirs = closing.toBuilder()
                .capitalDividendsPaid(
                        closing.capitalDividendsPaid().add(sub.windUp().capitalDividend()))
                .build();
        var cda = withDividends.capitalDividendAccount();
        var joined = new CapitalDividendAccountModel.FromWoundUpSubsidiary(
                received == null ? parent.taxYearStart() : received, theirs);
        var withJoined = received == null
                ? cda.toBuilder().opening(joined.after(cda.opening())).build()
                : cda.toBuilder()
                        .events(Stream.<CapitalDividendAccountModel.Event>concat(
                                        Stream.of(joined), cda.events().stream())
                                .toList())
                        .build();
        var updated = withDividends.toBuilder().capitalDividendAccount(withJoined);
        if (!facts.sharesDistributed().isEmpty()) {
            var rdtoh = sub.refundableDividendTax();
            BigDecimal erdtoh = rdtoh.erdtoh()
                    .subtract(rdtoh.eligibleDividendRefund())
                    .subtract(rdtoh.additionalNonEligibleDividendRefund())
                    .max(BigDecimal.ZERO);
            BigDecimal nerdtoh =
                    rdtoh.nerdtoh().subtract(rdtoh.nonEligibleDividendRefund()).max(BigDecimal.ZERO);
            var income = withDividends.investmentIncome();
            updated.investmentIncome(income.toBuilder()
                    .erdtohTransferred(income.erdtohTransferred().add(erdtoh))
                    .nerdtohTransferred(income.nerdtohTransferred().add(nerdtoh))
                    .build());
        }
        return updated.build();
    }

    /**
     * The parent's gain on its shares of a subsidiary paying out before the winding-up under s. 88(1): the paid-up
     * capital returned to it comes off their adjusted cost base (s. 53(2)(a)(ii)), what's past it a gain then (s.
     * 40(3)); the winding-up disposes of them for (b)'s greater of (i) the lesser of the paid-up capital left (none:
     * all returned) and (d)(i)'s amount (no money or property left) and (ii) the cost base left: no further gain or
     * loss. Nil where the cost base isn't given.
     */
    private static BigDecimal sharesGainPaidOutBefore(WindUpModel.Lines parts, Holding h) {
        BigDecimal costBase = h.sharesAdjustedCostBase();
        if (costBase == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal returned = parts.paidUpCapitalReturned();
        BigDecimal pastCostBase = returned.subtract(costBase).max(BigDecimal.ZERO);
        BigDecimal left = costBase.subtract(returned).max(BigDecimal.ZERO);
        BigDecimal proceeds = sharesProceeds(BigDecimal.ZERO, BigDecimal.ZERO, left);
        return pastCostBase.add(proceeds.subtract(left));
    }

    /**
     * The subsidiary with its policies disposed of by its route: wound up into its parent under s. 88(1) and not
     * distributing its property to it, surrendered for their cash surrender value; under 90% its holders take them in
     * kind (WindUpModel.disposed), the parent's part among its payout.
     */
    private static CorporateTaxCase disposed(CorporateTaxCase subsidiary, Holding h) {
        return WindUpModel.disposed(subsidiary, !h.parent());
    }

    /** Under s. 88(1), its property distributed to the parent, its policies with it at their cost amount. */
    private static boolean distributesItsProperty(Holding h) {
        return h.parent() && h.propertyDistributed();
    }

    /** The cost amount of its policies, their adjusted cost basis (s. 248(1) "cost amount" (f)). */
    private static BigDecimal policiesCostAmount(WindUpModel.Facts facts) {
        return Amounts.sum(facts.policies().stream()
                .map(WindUpModel.Policy::adjustedCostBasis)
                .toList());
    }

    /** Their value among the property distributed (s. 84(2)(a)'s words; {@link WindUpModel.Policy#value}). */
    public static BigDecimal policiesValue(WindUpModel.Facts facts) {
        return Amounts.sum(
                facts.policies().stream().map(WindUpModel.Policy::value).toList());
    }

    /** Whether the subsidiary's payout is named already (WindUpModel.Facts.fundsDistributed). */
    private static boolean named(CorporateTaxCase subsidiary) {
        return requireNonNull(subsidiary.windUp()).fundsDistributed() != null;
    }

    /**
     * The subsidiary's payout where more than one pays itself out (its refund's lines in dollars): the filer's choice,
     * the engine's convention (docs/model/corporate-tax.md, Rounding), the subsidiary tried before its parent: from
     * its smallest, a dollar more tried step by step (CorporateTaxModel.dollarMore), kept only where the parent,
     * settled again from where it was (CorporateTaxModel.settledFrom; the parent's tries come after), pays no less than
     * before the try, up to three kept, the first that fails stopping them. "Settled again from where it was" is a
     * reading of the engine's convention (docs/model/corporate-tax.md, Rounding), not the law's. The parent judged is
     * the one {@code filed} files from the subsidiary tried (paid out before, its account's components joined).
     */
    private static CorporateTaxCase taken(CorporateTaxCase subsidiary, UnaryOperator<CorporateTaxCase> filed) {
        var payouts = CorporateTaxModel.payouts(subsidiary);
        if (named(subsidiary) || payouts.size() <= 1) {
            return subsidiary;
        }
        CorporateTaxCase taken = taking(subsidiary, payouts.getFirst());
        BigDecimal parentPays = CorporateTaxModel.payouts(filed.apply(taken)).getFirst();
        for (int i = 0; i < 3; i++) {
            BigDecimal kept = CorporateTaxModel.dollarMore(
                    subsidiary, requireNonNull(requireNonNull(taken.windUp()).fundsDistributed()));
            if (kept == null) {
                break;
            }
            var tried = taking(subsidiary, kept);
            BigDecimal pays = CorporateTaxModel.settledFrom(filed.apply(tried), parentPays);
            if (pays == null || pays.compareTo(parentPays) < 0) {
                break;
            }
            taken = tried;
            parentPays = pays;
        }
        return taken;
    }

    private static CorporateTaxCase taking(CorporateTaxCase subsidiary, BigDecimal payout) {
        var facts = requireNonNull(subsidiary.windUp());
        return subsidiary.toBuilder()
                .windUp(facts.toBuilder().fundsDistributed(payout).build())
                .build();
    }

    /**
     * The parent's year with the subsidiary wound up into it under s. 88(1) (read 2026-11-13). Its property
     * distributed to it: each property disposed of by the subsidiary at its cost amount ((a)(iii)), the parent's cost
     * of it the same ((c)(ii)) plus what (d) adds ({@link #bump}); sold and paid out instead: the investments sold in
     * the subsidiary's last year, their gain its own, its money paid out by each holder's share. Either way no dividend
     * ((d.1): s. 84(2) doesn't apply to the winding-up), so no refund on the payout; its RDTOH at the end of its last
     * year, less that year's refund from each, added to the parent's for the year it receives the assets (s.
     * 87(2)(aa), through (e.2)), the whole whatever the parent's share; its capital dividend account's components the
     * parent's, the parent deemed the same corporation as it (s. 87(2)(z.1)). Its GRIP joins the parent's only at the
     * end of the year after (s. 89(6)) and its losses only for years beginning after the winding-up began (s. 88(1.1)):
     * neither reaches a parent winding up in the same year. The parent's shares of the subsidiary are disposed of for
     * (b)'s proceeds ({@link #sharesProceeds}), their gain the parent's in its year.
     */
    private static CorporateTaxCase woundUpInto(
            CorporateTaxCase parent, CorporateTaxCase subsidiary, Holding h, @Nullable LocalDate received) {
        var facts = requireNonNull(subsidiary.windUp());
        boolean distributed = h.propertyDistributed();
        var last = distributed
                ? subsidiary.toBuilder().windUp(null).build()
                : WindUpModel.sold(subsidiary, facts.investments().subtract(facts.investmentsCostBase()));
        T2 sub = CorporateTaxModel.file(last);
        var rdtoh = sub.refundableDividendTax();
        BigDecimal erdtoh = rdtoh.erdtoh()
                .subtract(rdtoh.eligibleDividendRefund())
                .subtract(rdtoh.additionalNonEligibleDividendRefund())
                .max(BigDecimal.ZERO);
        BigDecimal nerdtoh =
                rdtoh.nerdtoh().subtract(rdtoh.nonEligibleDividendRefund()).max(BigDecimal.ZERO);
        BigDecimal money = money(subsidiary, h, sub);
        BigDecimal property = distributed ? facts.investmentsCostBase() : BigDecimal.ZERO;
        // Its policies distributed with it at their cost amount ((a)(iii)), the parent's cost of them the same
        // ((c)(ii);
        // not capital property, no bump), disposed of where the parent's own wind-up disposes of them.
        BigDecimal policies = distributed ? policiesCostAmount(facts) : BigDecimal.ZERO;
        // s. 88(1)(d)(i): the cost amounts of its property and its money, less what it owes.
        BigDecimal netCost = property.add(policies).add(money).max(BigDecimal.ZERO);
        // Its account's components join the parent's, each (a) and (d) netted with the parent's own: one account. Its
        // last return's account is written at the cent, half up, its gains part with it (A12), s. 55(2)(c)'s gain's
        // non-taxable half in (a) as its return has it.
        var theirs = CapitalDividendAccountModel.of(
                        SafeIncomeModel.applied(last).capitalDividendAccount())
                .closing();
        var cda = parent.capitalDividendAccount();
        var joined = new CapitalDividendAccountModel.FromWoundUpSubsidiary(
                received == null ? parent.taxYearStart() : received, theirs);
        var withJoined = received == null
                ? cda.toBuilder().opening(joined.after(cda.opening())).build()
                : cda.toBuilder()
                        .events(Stream.<CapitalDividendAccountModel.Event>concat(
                                        Stream.of(joined), cda.events().stream())
                                .toList())
                        .build();
        BigDecimal sharesGain = sharesGain(facts, netCost, h);
        var withShares =
                withGain(parent.toBuilder().capitalDividendAccount(withJoined).build(), sharesGain, sharesGain);
        var windUp = requireNonNull(parent.windUp());
        var income = parent.investmentIncome();
        return withShares.toBuilder()
                .investmentIncome(income.toBuilder()
                        .erdtohTransferred(income.erdtohTransferred().add(erdtoh))
                        .nerdtohTransferred(income.nerdtohTransferred().add(nerdtoh))
                        .build())
                .windUp(windUp.toBuilder()
                        .distributedGains(
                                distributed
                                        ? withRow(
                                                windUp.distributedGains(),
                                                facts.investments()
                                                        .subtract(property)
                                                        .subtract(bump(facts, netCost, h)))
                                        : windUp.distributedGains())
                        .cash(windUp.cash().add(parentsMoney(subsidiary, money, h)))
                        .investments(windUp.investments().add(distributed ? facts.investments() : BigDecimal.ZERO))
                        .investmentsCostBase(
                                windUp.investmentsCostBase().add(property).add(bump(facts, netCost, h)))
                        .policies(
                                distributed
                                        ? Stream.concat(windUp.policies().stream(), facts.policies().stream())
                                                .toList()
                                        : windUp.policies())
                        .build())
                .build();
    }

    /**
     * Under s. 88(1), sold and distributed on the winding-up, the parent's part of the subsidiary's {@code money}: where
     * it lists its shareholders by several classes ({@link #parentListed}), each class's part by its rights and the
     * parent's of each by its shares, as the subsidiary's own wind-up writes them (WindUpModel's classes, at the cent
     * among the holders); else its {@code share} of it at the cent.
     */
    private static BigDecimal parentsMoney(CorporateTaxCase subsidiary, BigDecimal money, Holding h) {
        var facts = requireNonNull(subsidiary.windUp());
        if (h.propertyDistributed()
                || !parentListed(facts)
                || facts.shareClasses().size() < 2) {
            return part(money, h.share());
        }
        // Distributed on the winding-up: no dividend ((d.1)), so no refund in what's distributed.
        var distributing = subsidiary.toBuilder()
                .windUp(facts.toBuilder().distributedOnWindingUp(true).build())
                .build();
        var classes = CorporateTaxModel.file(distributing).windUp().classes();
        String parent = facts.shareholders().getFirst().id();
        BigDecimal own = BigDecimal.ZERO;
        for (var k : facts.shareClasses()) {
            own = own.add(classes.getOrDefault(WindUpModel.classKey(k.id(), parent), BigDecimal.ZERO));
        }
        return own;
    }

    /**
     * Whether the subsidiary owes more than all it has, its investments' value with its money: insolvent, it has
     * nothing to distribute on the winding-up, a fact the case can't express (the parent assumes none of its debts).
     */
    public static boolean owesMoreThanItHas(CorporateTaxCase given, Holding h) {
        var subsidiary = distributesItsProperty(h) ? given : disposed(given, h);
        var facts = requireNonNull(subsidiary.windUp());
        var last = h.propertyDistributed()
                ? subsidiary.toBuilder().windUp(null).build()
                : WindUpModel.sold(subsidiary, facts.investments().subtract(facts.investmentsCostBase()));
        BigDecimal money = money(subsidiary, h, CorporateTaxModel.file(last));
        return (h.propertyDistributed() ? money.add(facts.investments()).add(policiesValue(facts)) : money).signum()
                < 0;
    }

    /** Its money immediately before the winding-up less the year's tax it owes, the proceeds in it where it sold. */
    static BigDecimal money(CorporateTaxCase subsidiary, Holding h, T2 last) {
        var facts = requireNonNull(subsidiary.windUp());
        BigDecimal money = facts.cash().add(facts.taxPaid()).subtract(CorporateTaxModel.netTax(last));
        return h.propertyDistributed() ? money : money.add(facts.investments());
    }

    /** The most s. 88(1)(d) lets the parent designate ({@link #bump}'s), from which a designation is drawn. */
    public static BigDecimal mostBump(CorporateTaxCase subsidiary, Holding h) {
        var facts = requireNonNull(subsidiary.windUp());
        if (!h.propertyDistributed()) {
            return BigDecimal.ZERO;
        }
        T2 last = CorporateTaxModel.file(subsidiary.toBuilder().windUp(null).build());
        BigDecimal netCost = facts.investmentsCostBase()
                .add(policiesCostAmount(facts))
                .add(money(subsidiary, h, last))
                .max(BigDecimal.ZERO);
        return most(facts, netCost, h);
    }

    /** The parent's gain on its shares of the subsidiary under s. 88(1)(b): nil where their cost base isn't given. */
    private static BigDecimal sharesGain(WindUpModel.Facts facts, BigDecimal netCost, Holding h) {
        BigDecimal costBase = costBase(facts, h);
        if (costBase == null) {
            return BigDecimal.ZERO;
        }
        // Their paid-up capital: with classes of shares, the classes' (one class drawn), else the facts' own.
        BigDecimal paidUpCapital = facts.shareClasses().isEmpty()
                ? facts.paidUpCapital()
                : Amounts.sum(facts.shareClasses().stream()
                        .map(WindUpModel.ShareClass::paidUpCapital)
                        .toList());
        BigDecimal own = parentListed(facts) ? parentsPaidUpCapital(facts) : part(paidUpCapital, h.share());
        return sharesProceeds(own, netCost, costBase).subtract(costBase);
    }

    /**
     * s. 88(1)(b): the parent's proceeds for its shares of the subsidiary, the greater of (i) the lesser of their
     * paid-up capital and (d)(i)'s amount ({@code netCost}, the subsidiary's whole) and (ii) their adjusted cost base:
     * never a loss.
     */
    static BigDecimal sharesProceeds(BigDecimal paidUpCapital, BigDecimal netCost, BigDecimal costBase) {
        return paidUpCapital.min(netCost).max(costBase);
    }

    /**
     * s. 88(1)(c)(ii), (d): what's added to the parent's cost of the investments distributed to it, "as is designated
     * by the parent": the holding's designation; none, the most ({@link #most}).
     */
    private static BigDecimal bump(WindUpModel.Facts facts, BigDecimal netCost, Holding h) {
        BigDecimal designated = h.bumpDesignated();
        return designated != null && h.propertyDistributed() ? designated : most(facts, netCost, h);
    }

    /**
     * The most (d) allows: (d)(ii)'s A - (B + C) on the investments taken as one property, within (iii), the parent's
     * adjusted cost base of the shares less (d)(i)'s and (i.1)'s amounts.
     */
    private static BigDecimal most(WindUpModel.Facts facts, BigDecimal netCost, Holding h) {
        BigDecimal costBase = costBase(facts, h);
        BigDecimal value = h.fairMarketValueAtControl();
        if (!h.propertyDistributed() || costBase == null || value == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal atControl = h.costAmountAtControl() == null ? BigDecimal.ZERO : h.costAmountAtControl();
        BigDecimal room = value.subtract(atControl.max(facts.investmentsCostBase()));
        BigDecimal most = costBase.subtract(netCost).subtract(dividendsReceived(facts, h));
        return room.min(most).max(BigDecimal.ZERO);
    }

    /**
     * The parent's year with a gain (negative: a loss) on the subsidiary's shares on the winding-up's day, before its
     * own wind-up's dividends that day: in its capital gains and its account's (a).
     */
    private static List<BigDecimal> withRow(List<BigDecimal> rows, BigDecimal gain) {
        var all = new ArrayList<>(rows);
        all.add(gain);
        return all;
    }

    private static CorporateTaxCase withGain(CorporateTaxCase parent, BigDecimal gain, BigDecimal booked) {
        if (gain.signum() == 0) {
            return booked.signum() == 0
                    ? parent
                    : parent.toBuilder()
                            .statements(parent.statements().withGain(gain, booked))
                            .build();
        }
        var cda = parent.capitalDividendAccount();
        var events = new ArrayList<>(cda.events());
        events.add(new CapitalDividendAccountModel.Disposition(
                parent.taxYearEnd(), gain, Amounts.times(gain, parent.inclusionRateOn(parent.taxYearEnd()))));
        return parent.toBuilder()
                .statements(parent.statements().withGain(gain, booked).toBuilder()
                        .ownDispositions(withRow(parent.statements().ownDispositions(), gain))
                        .build())
                .capitalDividendAccount(cda.toBuilder().events(events).build())
                .build();
    }

    /**
     * The parent's year with its share of the subsidiary's wind-up: its cash more by that share of the payout, the
     * dividends in it received from the payer, connected where the share is more than 10%, the capital dividend into
     * its account on the wind-up's day and among its dividends received, and its gain or loss on the shares ({@link
     * #sharesGainUnder90}).
     */
    private static CorporateTaxCase withSubsidiary(CorporateTaxCase parent, CorporateTaxCase subsidiary, Holding h) {
        BigDecimal share = h.share();
        T2 sub = CorporateTaxModel.file(subsidiary);
        WindUpModel.Lines lines = sub.windUp();
        var refunds = sub.refundableDividendTax();
        // Schedule 3's column I, the payer's taxable dividends paid, and note 5's line 465: its own return's lines 460
        // and 465, as written (whole dollars), as CorporateTaxGroup's payer reads them.
        var payer = new InvestmentIncomeModel.ConnectedPayer(
                sub.schedule3().taxableDividendsPaid(),
                sub.schedule3().eligibleDividendsPaid(),
                refunds.eligibleDividendRefund(),
                refunds.nonEligibleDividendRefund(),
                refunds.additionalNonEligibleDividendRefund());
        var received = new ArrayList<>(parent.dividendsReceived());
        var payers = new ArrayList<>(parent.investmentIncome().connectedPayers());
        var connectedBefore = parent.dividendsReceived().stream()
                .filter(d -> d.taxable() && d.connected())
                .toList();
        // Those given without their payer's figures: payers that got no refund, as CorporateTaxGroup's payer reads
        // them.
        while (payers.size() < connectedBefore.size()) {
            payers.add(CorporateTaxGroup.noRefund(
                    connectedBefore.get(payers.size()).amount()));
        }
        // One s. 84(2) dividend, part of it designated eligible: the other part marked as the same dividend.
        var parts = parentsPart(lines, requireNonNull(subsidiary.windUp()), h);
        // The parent's cash is what it's paid, its dividends and capital returned the kinds of it.
        BigDecimal paid = parentsPaid(lines, requireNonNull(subsidiary.windUp()), h);
        BigDecimal capital = parts.capitalDividend();
        BigDecimal eligible = parts.eligibleDividend();
        BigDecimal nonEligible = parts.nonEligibleDividend();
        var shares = payerShares(Boolean.TRUE.equals(h.connected()) ? BigDecimal.ONE : share);
        boolean connected = shares.connected();
        if (eligible.signum() > 0) {
            received.add(new CorporateTaxCase.DividendReceived(
                    eligible, CorporateTaxCase.DividendType.ELIGIBLE, shares, false));
            if (connected) {
                payers.add(payer);
            }
        }
        if (nonEligible.signum() > 0) {
            received.add(new CorporateTaxCase.DividendReceived(
                    nonEligible, CorporateTaxCase.DividendType.NON_ELIGIBLE, shares, eligible.signum() > 0));
            if (connected) {
                payers.add(payer);
            }
        }
        boolean listed = listedGain(lines, requireNonNull(subsidiary.windUp()));
        BigDecimal sharesGain = listed
                ? classByClassGain(lines)
                : h.parent() ? sharesGainPaidOutBefore(parts, h) : sharesGainUnder90(parts, h, subsidiary.taxYearEnd());
        // Its statements book the loss in full, before s. 112(3)(b) (Schedule 1 lines 111 and 401).
        BigDecimal booked = listed
                ? sharesGain.subtract(lines.holders().getFirst().lessDividendsReceived())
                : h.parent() ? sharesGain : sharesGainBeforeTheDividends(parts, h);
        var withShares = withGain(parent, sharesGain, booked);
        var events = new ArrayList<>(withShares.capitalDividendAccount().events());
        if (capital.signum() > 0) {
            // Income on its statements and Schedule 1's line 402 (s. 83(2)(b)), each line written on its own.
            received.add(
                    new CorporateTaxCase.DividendReceived(capital, CorporateTaxCase.DividendType.CAPITAL, null, false));
            events.add(new CapitalDividendAccountModel.CapitalDividendReceived(subsidiary.taxYearEnd(), capital));
        }
        var windUp = requireNonNull(parent.windUp());
        return withShares.toBuilder()
                .dividendsReceived(received)
                .investmentIncome(withShares.investmentIncome().toBuilder()
                        .connectedPayers(payers)
                        .build())
                .capitalDividendAccount(withShares.capitalDividendAccount().toBuilder()
                        .events(events)
                        .build())
                .windUp(windUp.toBuilder().cash(windUp.cash().add(paid)).build())
                .build();
    }

    /**
     * A test-only switch ({@code -Dspecification.subsidiaryWholeShareGain}): the parent's gain under 90% on shares of
     * several classes worked as one property, its whole cost base against its whole capital returned (not the law,
     * s. 54 and s. 112(3) being share by share), to tell a difference that comes from it from one that doesn't.
     */
    private static final boolean WHOLE_SHARE_GAIN = Boolean.getBoolean("specification.subsidiaryWholeShareGain");

    /**
     * Whether the parent's gain is its holder's line's: the subsidiary lists it by class ({@link #parentListed}), so its
     * cost base and the dividends received on its shares are those holdings' alone (one fact, one place), its gain
     * class by class from them (WindUpModel); but under the test-only {@link #WHOLE_SHARE_GAIN} on several classes
     * under 90%.
     */
    private static boolean listedGain(WindUpModel.Lines lines, WindUpModel.Facts facts) {
        return parentListed(facts) && !lines.holders().isEmpty() && !(WHOLE_SHARE_GAIN && severalClasses(lines, facts));
    }

    /**
     * The parent's adjusted cost base of its shares of the subsidiary: where the subsidiary lists it by class, its
     * holdings' there (nil where none is given); else the holding's (none: not given).
     */
    private static @Nullable BigDecimal costBase(WindUpModel.Facts facts, Holding h) {
        if (!parentListed(facts)) {
            return h.sharesAdjustedCostBase();
        }
        return Amounts.sum(facts.shareholders().getFirst().holdings().stream()
                .map(WindUpModel.Holding::adjustedCostBase)
                .toList());
    }

    /**
     * The dividends received on the parent's shares before the wind-up: where the subsidiary lists it by class, its
     * holdings' there (each's dividends received and its dividends given with s. 112(3.01)'s facts); else the
     * holding's.
     */
    private static BigDecimal dividendsReceived(WindUpModel.Facts facts, Holding h) {
        if (!parentListed(facts)) {
            return h.dividendsReceived();
        }
        BigDecimal received = BigDecimal.ZERO;
        for (var x : facts.shareholders().getFirst().holdings()) {
            received = received.add(x.dividendsReceived());
            for (var d : x.dividends()) {
                received = received.add(d.amount());
            }
        }
        return received;
    }

    /**
     * The subsidiary's facts listing the parent by class, where they don't already: one class of 100 issued shares,
     * its paid-up capital the subsidiary's, the parent {@code holderId} holding its share of them with its cost base
     * (nil where none is given), its dividends received, and held long where it establishes s. 112(3.01)(b) for the
     * wind-up's dividends; the rest unlisted, held at arm's length; distributing on the winding-up where it's wound up
     * into the parent and neither distributes in kind nor pays out before. The shares at death request lists a parent
     * so (its subsidiary's wind-up giving its classes).
     */
    public static CorporateTaxCase listed(CorporateTaxCase subsidiary, Holding h, String holderId) {
        var facts = requireNonNull(subsidiary.windUp());
        if (!facts.shareClasses().isEmpty()) {
            return subsidiary;
        }
        BigDecimal costBase = h.sharesAdjustedCostBase();
        return subsidiary.toBuilder()
                .windUp(facts.toBuilder()
                        .paidUpCapital(BigDecimal.ZERO)
                        .shareClasses(List.of(WindUpModel.ShareClass.builder()
                                .id("common")
                                .paidUpCapital(facts.paidUpCapital())
                                .issuedShares(BigDecimal.valueOf(100))
                                .build()))
                        .shareholders(List.of(WindUpModel.Holder.builder()
                                .id(holderId)
                                .holdings(List.of(WindUpModel.Holding.builder()
                                        .shareClass("common")
                                        .shares(h.share().movePointRight(2))
                                        .adjustedCostBase(costBase == null ? BigDecimal.ZERO : costBase)
                                        .dividendsReceived(h.dividendsReceived())
                                        .ownedSince(h.windUpDividendsExcluded() ? LONG_HELD : null)
                                        .build()))
                                .build()))
                        .otherHolders(List.of())
                        .distributedOnWindingUp(h.parent() && !h.propertyDistributed() && !h.paidOutBefore())
                        .build())
                .build();
    }

    /** The day a holding's shares were acquired where it establishes they were held long (s. 112(3.01)(b)). */
    public static final LocalDate LONG_HELD = LocalDate.parse("1990-01-01");

    /** Whether the parent holds shares of more than one class of the subsidiary, listed ({@link #parentListed}). */
    private static boolean severalClasses(WindUpModel.Lines lines, WindUpModel.Facts facts) {
        return parentListed(facts)
                && !lines.holders().isEmpty()
                && facts.shareholders().getFirst().holdings().stream()
                                .map(WindUpModel.Holding::shareClass)
                                .distinct()
                                .count()
                        > 1;
    }

    /**
     * The parent's gain on shares of several classes, its holder's line's, class by class from its holdings of each
     * (WindUpModel), their cost bases and dividends received given there: each class's shares a property of their own.
     * Under 90%, s. 54 "proceeds of disposition" (j) and s. 112(3) share by share. Paid out before the winding-up under s.
     * 88(1), the paid-up capital returned on each class comes off that class's own cost base ("in respect of the
     * share", s. 53(2)(a)(ii)), what's past it a gain on that class (s. 40(3)), never netted against another class's
     * cost base, and the winding-up disposes of what's left at the cost left (s. 88(1)(b)): no further gain or loss.
     */
    private static BigDecimal classByClassGain(WindUpModel.Lines lines) {
        BigDecimal gain = lines.holders().getFirst().sharesGainOrLoss();
        return gain == null ? BigDecimal.ZERO : gain;
    }

    /**
     * Whether the subsidiary's facts list its shareholders by class, the parent the one among them (the others its
     * other holders, outside the request).
     */
    private static boolean parentListed(WindUpModel.Facts facts) {
        return !facts.shareClasses().isEmpty() && facts.shareholders().size() == 1;
    }

    /**
     * The parent's part of the subsidiary's wind-up {@code lines}: where the subsidiary lists its shareholders by class
     * ({@link #parentListed}), its own holder's line, class by class (s. 84(2): what it's paid in each class less its
     * shares' proportion of the class's excess its capital returned, WindUpModel), each kind of dividend the whole's by
     * its dividends ({@link #byDividends}, the rest an outside holder's); else its {@code share} of the one class
     * ({@link #holdersPart}).
     */
    private static WindUpModel.Lines parentsPart(WindUpModel.Lines lines, WindUpModel.Facts facts, Holding h) {
        if (!parentListed(facts) || lines.holders().isEmpty()) {
            return holdersPart(lines, h.share());
        }
        var own = lines.holders().getFirst();
        return byDividends(lines, parentsPaid(lines, facts, h), own.dividends(), false, false)[0];
    }

    /** What the parent is paid: its holder's line's capital returned and dividends, else its share at the cent. */
    private static BigDecimal parentsPaid(WindUpModel.Lines lines, WindUpModel.Facts facts, Holding h) {
        if (!parentListed(facts) || lines.holders().isEmpty()) {
            return part(lines.paidOut(), h.share());
        }
        var own = lines.holders().getFirst();
        return own.paidUpCapitalReturned().add(own.dividends());
    }

    /**
     * The paid-up capital of the parent's shares of the subsidiary (s. 88(1)(b)(i)): each class's, a share's the
     * class's divided among its issued shares (s. 89(1) "paid-up capital", "in respect of a share of any class"), by
     * the parent's shares of it, at the cent, half up (as its share of one class).
     */
    private static BigDecimal parentsPaidUpCapital(WindUpModel.Facts facts) {
        var parent = facts.shareholders().getFirst();
        BigDecimal own = BigDecimal.ZERO;
        for (var k : facts.shareClasses()) {
            BigDecimal issued = facts.issued(k.id());
            if (issued.signum() > 0) {
                own = own.add(
                        k.paidUpCapital().multiply(parent.sharesOf(k.id())).divide(issued, Amounts.MC));
            }
        }
        return own.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * {@link #sharesGainUnder90} before s. 112(3)(b): the paid-up capital returned less the shares' (or their lots')
     * adjusted cost base, nil where it isn't given; the loss its statements book.
     */
    private static BigDecimal sharesGainBeforeTheDividends(WindUpModel.Lines parts, Holding h) {
        BigDecimal costBase = h.lots().isEmpty()
                ? h.sharesAdjustedCostBase()
                : Amounts.sum(h.lots().stream().map(Lot::adjustedCostBase).toList());
        return costBase == null
                ? BigDecimal.ZERO
                : parts.paidUpCapitalReturned().subtract(costBase);
    }

    /**
     * The parent's gain (negative: a loss) on its shares of a subsidiary under 90%, nil where their cost base isn't
     * given: its proceeds the paid-up capital returned (s. 54 "proceeds of disposition" (j): the s. 84(2) dividend
     * isn't), a loss less (s. 112(3)(b)) the taxable dividends received on the shares deductible under s. 112 and the
     * capital dividends, the wind-up's with the earlier ones, but not the wind-up's where the parent establishes s.
     * 112(3.01)'s facts (an s. 84(2) dividend is a qualified dividend, s. 112(6.1)(a)); the loss no less than nil.
     */
    private static BigDecimal sharesGainUnder90(WindUpModel.Lines parts, Holding h, LocalDate day) {
        if (!h.lots().isEmpty()) {
            return lotsGain(parts, h, day);
        }
        BigDecimal costBase = h.sharesAdjustedCostBase();
        if (costBase == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal gain = parts.paidUpCapitalReturned().subtract(costBase);
        if (gain.signum() >= 0) {
            return gain;
        }
        BigDecimal received = h.dividendsReceived();
        if (!h.windUpDividendsExcluded()) {
            received = received.add(parts.paidOut().subtract(parts.paidUpCapitalReturned()));
        }
        return gain.negate().subtract(received).max(BigDecimal.ZERO).negate();
    }

    /**
     * The same by lot (s. 112(3), (3.01)): the loss less each lot's dividends received and its part of the wind-up's
     * dividends, those left out where the holder, with its persons not at arm's length, owned 5% or less of each class
     * when it received them ((a): its share, not connected) and owned the lot throughout the 365 days ending
     * immediately before the winding-up disposed of it ((b): acquired on {@code day} less 365 days or earlier); the loss
     * no less than nil share by share, at the cent, half up.
     */
    private static BigDecimal lotsGain(WindUpModel.Lines parts, Holding h, LocalDate day) {
        boolean fivePercent = h.share().compareTo(new BigDecimal("0.05")) <= 0 && !Boolean.TRUE.equals(h.connected());
        BigDecimal windUpDividends = parts.paidOut().subtract(parts.paidUpCapitalReturned());
        BigDecimal gain = parts.paidUpCapitalReturned();
        for (var lot : h.lots()) {
            gain = gain.subtract(lot.adjustedCostBase());
        }
        if (gain.signum() >= 0 || h.lots().size() == 1) {
            BigDecimal received = BigDecimal.ZERO;
            for (var lot : h.lots()) {
                received = received.add(lotDividends(lot, windUpDividends, fivePercent, day));
            }
            gain = gain.signum() < 0 ? gain.add(received).min(BigDecimal.ZERO) : gain;
            return gain.setScale(2, RoundingMode.HALF_UP);
        }
        // The shares identical, their cost averaged (s. 47(1)): each lot's part of the loss by its shares, less the
        // dividends on its shares, nil at least share by share.
        BigDecimal loss = BigDecimal.ZERO;
        for (var lot : h.lots()) {
            loss = loss.add(gain.multiply(lot.part())
                    .add(lotDividends(lot, windUpDividends, fivePercent, day))
                    .min(BigDecimal.ZERO));
        }
        return loss.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal lotDividends(Lot lot, BigDecimal windUpDividends, boolean fivePercent, LocalDate day) {
        LocalDate since = lot.ownedSince();
        boolean excluded = fivePercent && since != null && !since.isAfter(day.minusDays(365));
        return lot.dividendsReceived().add(excluded ? BigDecimal.ZERO : windUpDividends.multiply(lot.part()));
    }

    /**
     * A holder's {@code share} of an amount a wind-up pays, at the cent, the rest an outside holder's: the two shared at
     * once by the largest remainder ({@link #atTheCent}), the outside holder losing a tie, so the holder's is its share at
     * the cent, half up.
     */
    public static BigDecimal part(BigDecimal amount, BigDecimal share) {
        return part(amount, Quotient.of(share));
    }

    /** The same by an exact {@code share} (shares of the issued shares): exactly half a cent is the half. */
    public static BigDecimal part(BigDecimal amount, Quotient share) {
        return share.times(amount).atTheCent();
    }

    /**
     * A holder's {@code share} of a wind-up's {@code lines}, the rest an outside holder's: its value its share of the
     * payout at the cent ({@link #holdersParts}).
     */
    public static WindUpModel.Lines holdersPart(WindUpModel.Lines lines, BigDecimal share) {
        return holdersParts(lines, part(lines.paidOut(), share), share, false, false)[0];
    }

    /**
     * A holder's part of a one-class wind-up's {@code lines} worth {@code value} (its share of the payout at the cent),
     * and the other holder's, worth the rest, as their slips write them ({@link #byDividends}): each one's s. 84(2)
     * dividend its {@code share} of the class's excess ({@link #classDividend}), its paid-up capital returned what it's
     * paid less that.
     *
     * @param listedOther whether the rest belongs to a listed co-holder rather than an outside holder (ties then go to
     *                    the larger part, then the first in request order, rather than away from the outside holder)
     * @param otherFirst  whether that co-holder comes ahead of this holding in the request's order
     * @return the holder's lines, then the other holder's
     */
    public static WindUpModel.Lines[] holdersParts(
            WindUpModel.Lines lines, BigDecimal value, BigDecimal share, boolean listedOther, boolean otherFirst) {
        return holdersParts(lines, value, Quotient.of(share), listedOther, otherFirst);
    }

    /** The same by an exact {@code share} (shares of the issued shares). */
    public static WindUpModel.Lines[] holdersParts(
            WindUpModel.Lines lines, BigDecimal value, Quotient share, boolean listedOther, boolean otherFirst) {
        BigDecimal payout = lines.paidOut();
        if (payout.signum() <= 0) {
            return new WindUpModel.Lines[] {lines, lines};
        }
        BigDecimal excess = payout.subtract(lines.paidUpCapitalReturned()).max(BigDecimal.ZERO);
        BigDecimal other = payout.subtract(value).max(BigDecimal.ZERO);
        BigDecimal dividend = classDividend(excess, share, value, other, listedOther, otherFirst);
        return byDividends(lines, value, dividend, listedOther, otherFirst);
    }

    /**
     * The holder's part of a class's s. 84(2) dividend ({@code excess}, what's distributed on the class less the
     * paid-up capital it reduces): "that proportion of the amount of the excess that the number of the shares of that
     * class held by the person ... is of the number of the issued shares of that class", its {@code share}, the other
     * holder the rest; at the cent by the largest remainder (docs/model/conventions.md, Splitting an amount at the cent),
     * each within what it's paid in the class ({@code paid}, {@code otherPaid}; {@link #atTheCentWithin}).
     */
    public static BigDecimal classDividend(
            BigDecimal excess,
            BigDecimal share,
            BigDecimal paid,
            BigDecimal otherPaid,
            boolean listedOther,
            boolean otherFirst) {
        return classDividend(excess, Quotient.of(share), paid, otherPaid, listedOther, otherFirst);
    }

    /**
     * The same by an exact {@code share} (shares of the issued shares): each part exact, ranked exactly (an exact half
     * cent a tie).
     */
    public static BigDecimal classDividend(
            BigDecimal excess,
            Quotient share,
            BigDecimal paid,
            BigDecimal otherPaid,
            boolean listedOther,
            boolean otherFirst) {
        Quotient own = share.times(excess);
        Quotient rest = share.rest().times(excess);
        if (listedOther && otherFirst) {
            return atTheCentWithin(false, new BigDecimal[] {otherPaid, paid}, rest, own)[1];
        }
        return atTheCentWithin(!listedOther, new BigDecimal[] {paid, otherPaid}, own, rest)[0];
    }

    /**
     * A holder's part of a wind-up's {@code lines} worth {@code value}, its s. 84(2) dividends {@code dividend}
     * (worked class by class by the caller), and the other holder's, the rest of the payout and of the dividends: the
     * paid-up capital returned each one's value less its dividends; each kind of dividend (capital, eligible,
     * non-eligible, each its own dividend) the whole's by each one's dividends, at the cent at once by the largest
     * remainder ({@link #atTheCent}; docs/model/conventions.md), all non-eligible where the whole has none; what it's
     * paid their sum, a cent or so from the value where the kinds' cents fall apart; the capital gain and dividend refund
     * in the ratio of the value to the payout.
     *
     * @return the holder's lines, then the other holder's
     */
    public static WindUpModel.Lines[] byDividends(
            WindUpModel.Lines lines, BigDecimal value, BigDecimal dividend, boolean listedOther, boolean otherFirst) {
        BigDecimal payout = lines.paidOut();
        if (payout.signum() <= 0) {
            return new WindUpModel.Lines[] {lines, lines};
        }
        BigDecimal other = payout.subtract(value).max(BigDecimal.ZERO);
        BigDecimal excess = payout.subtract(lines.paidUpCapitalReturned()).max(BigDecimal.ZERO);
        boolean hasOutside = !listedOther;
        int self = listedOther && otherFirst ? 1 : 0;
        BigDecimal[] values = self == 0 ? new BigDecimal[] {value, other} : new BigDecimal[] {other, value};
        BigDecimal otherDividend = excess.subtract(dividend).max(BigDecimal.ZERO);
        BigDecimal[] dividends =
                self == 0 ? new BigDecimal[] {dividend, otherDividend} : new BigDecimal[] {otherDividend, dividend};
        var r = new BigDecimal[2];
        for (int i = 0; i < 2; i++) {
            r[i] = values[i].subtract(dividends[i]).max(BigDecimal.ZERO);
        }
        BigDecimal[] capital;
        BigDecimal[] eligible;
        BigDecimal[] nonEligible;
        BigDecimal whole = lines.capitalDividend().add(lines.eligibleDividend()).add(lines.nonEligibleDividend());
        if (hasOutside) {
            var kinds = kindsWithin(
                    lines.capitalDividend(),
                    lines.eligibleDividend(),
                    new BigDecimal[] {dividends[0]},
                    whole.subtract(dividends[0]).max(BigDecimal.ZERO));
            capital = new BigDecimal[] {kinds[0][0], lines.capitalDividend().subtract(kinds[0][0])};
            eligible = new BigDecimal[] {kinds[1][0], lines.eligibleDividend().subtract(kinds[1][0])};
            nonEligible = new BigDecimal[] {
                kinds[2][0], dividends[1].subtract(capital[1]).subtract(eligible[1])
            };
        } else {
            var kinds = kindsWithin(lines.capitalDividend(), lines.eligibleDividend(), dividends, BigDecimal.ZERO);
            capital = kinds[0];
            eligible = kinds[1];
            nonEligible = kinds[2];
        }
        BigDecimal[] gain = atTheCent(
                hasOutside,
                exact(lines.capitalGain(), values[0], payout),
                exact(lines.capitalGain(), values[1], payout));
        BigDecimal[] refund = atTheCent(
                hasOutside,
                exact(lines.dividendRefund(), values[0], payout),
                exact(lines.dividendRefund(), values[1], payout));
        var parts = new WindUpModel.Lines[2];
        for (int i = 0; i < 2; i++) {
            parts[i] = lines.toBuilder()
                    .capitalGain(gain[i])
                    .paidOut(r[i].add(capital[i]).add(eligible[i]).add(nonEligible[i]))
                    .paidUpCapitalReturned(r[i])
                    .capitalDividend(capital[i])
                    .eligibleDividend(eligible[i])
                    .nonEligibleDividend(nonEligible[i])
                    .dividendRefund(refund[i])
                    .build();
        }
        return new WindUpModel.Lines[] {parts[self], parts[1 - self]};
    }

    /**
     * The kinds of a wind-up's dividends within each holder's s. 84(2) dividend ({@code dividends}, the rest's {@code
     * rest}, losing every tie): the s. 83(2) election and the s. 89(14) designation are parts of the dividend each holder
     * is deemed to receive ("a portion of a dividend ... notifying ... each person ... to whom the dividend is paid"), so
     * they add up to it. The capital dividend first, each holder's its dividends' part of it; the eligible within what's
     * left (an eligible dividend is a portion of a taxable dividend, s. 89(1), and a capital dividend is none), its
     * dividends' part too; the non-eligible the rest. Each at the cent by the largest remainder within what's left to
     * the holder ({@link #atTheCentWithin}; docs/model/conventions.md).
     *
     * @return each holder's capital, eligible and non-eligible dividends, in that order
     */
    public static BigDecimal[][] kindsWithin(
            BigDecimal capital, BigDecimal eligible, BigDecimal[] dividends, BigDecimal rest) {
        int n = dividends.length;
        BigDecimal total = Amounts.sum(dividends).add(rest);
        var capitalExact = new BigDecimal[n + 1];
        var eligibleExact = new BigDecimal[n + 1];
        var caps = new BigDecimal[n + 1];
        for (int i = 0; i <= n; i++) {
            BigDecimal weight = i < n ? dividends[i] : rest;
            capitalExact[i] = total.signum() == 0 ? BigDecimal.ZERO : exact(capital, weight, total);
            eligibleExact[i] = total.signum() == 0 ? BigDecimal.ZERO : exact(eligible, weight, total);
            caps[i] = weight.max(BigDecimal.ZERO);
        }
        var capitals = atTheCentWithin(true, caps, capitalExact);
        var left = new BigDecimal[n + 1];
        for (int i = 0; i <= n; i++) {
            left[i] = caps[i].subtract(capitals[i]).max(BigDecimal.ZERO);
        }
        var eligibles = atTheCentWithin(true, left, eligibleExact);
        var kinds = new BigDecimal[3][n];
        for (int i = 0; i < n; i++) {
            kinds[0][i] = capitals[i];
            kinds[1][i] = eligibles[i];
            kinds[2][i] =
                    dividends[i].max(BigDecimal.ZERO).subtract(capitals[i]).subtract(eligibles[i]);
        }
        return kinds;
    }

    /**
     * Exact parts at the cent at once by the largest remainder (the owner, 2026-11-19, docs/model/conventions.md): each
     * floored to the cent, then the cents their sum at the cent (half up) leaves one each to the parts the floor cut
     * most (to ten decimals), a tie to the larger part (by magnitude), between equal parts to the earlier, the last part, the rest that's
     * no holder's, losing every tie. They add up to their sum at the cent.
     */
    public static BigDecimal[] atTheCent(BigDecimal... exact) {
        return atTheCent(true, exact);
    }

    /**
     * The same where {@code lastIsOutside} says whether the last part is an outside holder losing every tie, or a
     * listed holder competing by size and order.
     */
    public static BigDecimal[] atTheCent(boolean lastIsOutside, BigDecimal... exact) {
        var floors = new BigDecimal[exact.length];
        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal floored = BigDecimal.ZERO;
        for (int i = 0; i < exact.length; i++) {
            floors[i] = exact[i].setScale(2, RoundingMode.FLOOR);
            sum = sum.add(exact[i]);
            floored = floored.add(floors[i]);
        }
        var order = order(lastIsOutside, exact, floors);
        long left = sum.setScale(2, RoundingMode.HALF_UP)
                .subtract(floored)
                .movePointRight(2)
                .longValueExact();
        for (int k = 0; k < left; k++) {
            int i = order.get(k);
            floors[i] = floors[i].add(CENT);
        }
        return floors;
    }

    /**
     * The same, non-negative parts, each within its {@code caps} (what the holder is paid, which its dividend can't
     * pass: s. 84(2)'s excess is part of what's distributed to it): each floored to the cent and to its cap, then the
     * cents their sum at the cent leaves one each in the same order to the parts with room, again in that order while
     * cents are left. They add up to their sum at the cent where the caps do.
     */
    public static BigDecimal[] atTheCentWithin(boolean lastIsOutside, BigDecimal[] caps, BigDecimal... exact) {
        var floors = new BigDecimal[exact.length];
        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal floored = BigDecimal.ZERO;
        for (int i = 0; i < exact.length; i++) {
            floors[i] = exact[i].setScale(2, RoundingMode.FLOOR).min(caps[i]).max(BigDecimal.ZERO);
            sum = sum.add(exact[i]);
            floored = floored.add(floors[i]);
        }
        // The order by what the floor to the cent cut (the caps aside), as atTheCent's.
        var cents = new BigDecimal[exact.length];
        for (int i = 0; i < exact.length; i++) {
            cents[i] = exact[i].setScale(2, RoundingMode.FLOOR);
        }
        var order = order(lastIsOutside, exact, cents);
        long left = sum.setScale(2, RoundingMode.HALF_UP)
                .subtract(floored)
                .movePointRight(2)
                .longValueExact();
        boolean given = true;
        while (left > 0 && given) {
            given = false;
            for (int k = 0; k < order.size() && left > 0; k++) {
                int i = order.get(k);
                if (floors[i].add(CENT).compareTo(caps[i]) <= 0) {
                    floors[i] = floors[i].add(CENT);
                    left--;
                    given = true;
                }
            }
        }
        return floors;
    }

    /**
     * {@link #atTheCent(boolean, BigDecimal...)} on exact parts (shares of the issued shares, which needn't terminate):
     * each floored to the cent, cut and ranked exactly, so parts exactly half a cent from the cent tie.
     */
    public static BigDecimal[] atTheCent(boolean lastIsOutside, Quotient... exact) {
        return atTheCentWithin(lastIsOutside, null, exact);
    }

    /** {@link #atTheCentWithin(boolean, BigDecimal[], BigDecimal...)} on exact parts; no caps where none are given. */
    public static BigDecimal[] atTheCentWithin(boolean lastIsOutside, BigDecimal @Nullable [] caps, Quotient... exact) {
        var floors = new BigDecimal[exact.length];
        var cents = new BigDecimal[exact.length];
        Quotient sum = Quotient.of(BigDecimal.ZERO);
        BigDecimal floored = BigDecimal.ZERO;
        for (int i = 0; i < exact.length; i++) {
            cents[i] = exact[i].floorToTheCent();
            floors[i] = caps == null ? cents[i] : cents[i].min(caps[i]).max(BigDecimal.ZERO);
            sum = sum.plus(exact[i]);
            floored = floored.add(floors[i]);
        }
        var order = new ArrayList<Integer>();
        for (int i = 0; i < exact.length; i++) {
            order.add(i);
        }
        order.sort((i, j) -> {
            int byCut = exact[j].minus(cents[j]).compareTo(exact[i].minus(cents[i]));
            if (byCut != 0) {
                return byCut;
            }
            if (lastIsOutside) {
                int last = exact.length - 1;
                if (i == last || j == last) {
                    return Boolean.compare(i == last, j == last);
                }
            }
            int bySize = exact[j].abs().compareTo(exact[i].abs());
            return bySize != 0 ? bySize : Integer.compare(i, j);
        });
        long left = sum.atTheCent().subtract(floored).movePointRight(2).longValueExact();
        boolean given = true;
        while (left > 0 && given) {
            given = false;
            for (int k = 0; k < order.size() && left > 0; k++) {
                int i = order.get(k);
                if (caps == null || floors[i].add(CENT).compareTo(caps[i]) <= 0) {
                    floors[i] = floors[i].add(CENT);
                    left--;
                    given = true;
                }
            }
        }
        return floors;
    }

    private static final BigDecimal CENT = new BigDecimal("0.01");

    /**
     * The parts in the order they take the cents: the floor's cut, the largest first (to ten decimals), a tie to the
     * larger part (by magnitude), between equal parts to the earlier; the last part losing every tie where it's no
     * holder's ({@code lastIsOutside}).
     */
    private static List<Integer> order(boolean lastIsOutside, BigDecimal[] exact, BigDecimal[] floors) {
        var order = new ArrayList<Integer>();
        for (int i = 0; i < exact.length; i++) {
            order.add(i);
        }
        order.sort((i, j) -> {
            int byCut = cut(exact[j], floors[j]).compareTo(cut(exact[i], floors[i]));
            if (byCut != 0) {
                return byCut;
            }
            if (lastIsOutside) {
                int last = exact.length - 1;
                if (i == last || j == last) {
                    return Boolean.compare(i == last, j == last);
                }
            }
            int bySize = exact[j].abs().compareTo(exact[i].abs());
            return bySize != 0 ? bySize : Integer.compare(i, j);
        });
        return order;
    }

    /** What the floor cut from a part, to ten decimals: parts equal to ten decimals tie (docs/model/conventions.md). */
    private static BigDecimal cut(BigDecimal exact, BigDecimal floor) {
        return exact.subtract(floor).setScale(10, RoundingMode.HALF_EVEN);
    }

    /** {@code amount} × {@code part} / {@code whole}, exact; nil where the whole is. */
    private static BigDecimal exact(BigDecimal amount, BigDecimal part, BigDecimal whole) {
        if (whole.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return amount.multiply(part).divide(whole, Amounts.MC);
    }

    /** The subsidiary's shares as one class, the parent's {@code share} of them, none of the rest related to it. */
    private static CorporateTaxCase.PayerShares payerShares(BigDecimal share) {
        return CorporateTaxCase.PayerShares.WHOLLY_HELD.toBuilder()
                .votingOwned(share)
                .build();
    }
}
