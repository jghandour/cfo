package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRules;
import com.jagsits.financial.capital.ShareLoss;
import com.jagsits.financial.capital.TrustShareLoss;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The year's dispositions of the trust's property, in the order of their days. Each distribution (s. 107(2)) at its
 * cost amount, the beneficiary's cost the same, no gain ((a), (b); the specified percentage's excess nil: a capital
 * interest in a personal trust not bought costs nil, s. 107(1.1)), or at its fair market value where s. 107(4) or (4.1)
 * applies ((2.1)(a), (b)); at the end of the s. 104(4) day, what the trust still holds at its fair market value, reacquired at
 * it, so a distribution after the day costs that value (one on the day comes before its end); a holding's shares
 * cancelled on its corporation's winding-up, for the paid-up capital returned (s. 84(2), s. 54 "proceeds of
 * disposition" (j)), one on or before the day before its end. A loss on a holding's shares is first reduced by the
 * dividends on them (s. 112(3.2), (3.3), TrustShareLoss). The part of a gain on property received on s. 75(2)'s terms
 * is its contributor's; the rest the trust's (s. 3(b)).
 */
final class TrustDispositions {

    private TrustDispositions() {}

    /**
     * @param keptGains the gains the trust keeps of them, among its capital gains
     * @param keptDeemedGains the deemed disposition's of those (Form T1055)
     */
    @Builder
    record Disposed(
            EstateIncomeTaxCalculator.@Nullable DeemedDisposition deemed,
            List<EstateIncomeTaxCalculator.Distribution> distributions,
            List<EstateIncomeTaxCalculator.WindingUp> windingUps,
            List<EstateIncomeTaxCalculator.HeldProperty> holdings,
            Money keptGains,
            Money keptDeemedGains) {

        Disposed {
            distributions = List.copyOf(distributions);
            windingUps = List.copyOf(windingUps);
            holdings = List.copyOf(holdings);
            requireNonNull(keptGains);
            requireNonNull(keptDeemedGains);
        }
    }

    /** A holding as the year's dispositions leave it. */
    private static final class Held {

        private final EstateIncomeTaxRequest.Holding holding;
        /** The whole holding's cost amount: as given, its value at the s. 104(4) day after it. */
        private Money cost;
        /** The share of it the trust still holds. */
        private Rate share = Rate.ONE;
        /**
         * Past the year's s. 104(4) day: the day, the share it held at its end and its gain on that share then (s.
         * 112(3.3)'s for what it disposes of after).
         */
        private @Nullable LocalDate deemedOn;

        private @Nullable Rate heldAtTheDay;
        private Money gainAtTheDay = Money.ZERO;
        /** Disposed of in a graduated rate estate's first three taxation years: s. 112(3.2)(a)(iii) reaches it. */
        private final boolean inEstatesFirstThreeYears;
        /** s. 112(3.2)(a)(iii) and (3.3)(a)(iii)'s share of the lesser of the loss and the gain. */
        private final Rate iiiShare;

        private Held(EstateIncomeTaxRequest.Holding holding, boolean inEstatesFirstThreeYears, Rate iiiShare) {
            this.holding = holding;
            this.cost = holding.getCostAmount();
            this.inEstatesFirstThreeYears = inEstatesFirstThreeYears;
            this.iiiShare = iiiShare;
        }
    }

    /** The year's dispositions, s. 112(3.2) and (3.3) taking the rules' share of the lesser in (a)(iii). */
    static Disposed of(EstateIncomeTaxRequest request, CapitalPropertyRules rules, EstateRules estateRules) {
        var day = request.findDeemedDispositionDay().orElse(null);
        var held = new LinkedHashMap<String, Held>();
        boolean firstThreeYears = request.isInGraduatedRateEstatesFirstYears(rules, estateRules);
        Rate iiiShare = rules.getCapitalDividendStopLossShare();
        request.getHoldings().forEach(h -> held.put(h.getName(), new Held(h, firstThreeYears, iiiShare)));
        var all = request.getDistributions();
        var distributed = new HashMap<Integer, EstateIncomeTaxCalculator.Distribution>();
        IntStream.range(0, all.size())
                .filter(i -> !after(all.get(i), day))
                .forEach(i -> distributed.put(i, distribution(request, all.get(i), held)));
        var windingUps = new LinkedHashMap<String, EstateIncomeTaxCalculator.WindingUp>();
        held.values().stream()
                .filter(h -> h.holding.findWindingUp().isPresent() && !after(h, day))
                .forEach(h -> windingUps.put(h.holding.getName(), windingUp(h)));
        var deemed = Optional.ofNullable(day).map(d -> deemed(d, held));
        IntStream.range(0, all.size())
                .filter(i -> after(all.get(i), day))
                .forEach(i -> distributed.put(i, distribution(request, all.get(i), held)));
        held.values().stream()
                .filter(h -> after(h, day))
                .forEach(h -> windingUps.put(h.holding.getName(), windingUp(h)));
        var distributions = IntStream.range(0, all.size())
                .mapToObj(i -> getRequired(distributed, i))
                .toList();
        var woundUp = request.getHoldings().stream()
                .filter(h -> windingUps.containsKey(h.getName()))
                .map(h -> getRequired(windingUps, h.getName()))
                .toList();
        Money keptDeemed = deemed.map(TrustDispositions::kept).orElse(Money.ZERO);
        return Disposed.builder()
                .deemed(deemed.orElse(null))
                .distributions(distributions)
                .windingUps(woundUp)
                .holdings(held.values().stream()
                        .map(h -> EstateIncomeTaxCalculator.HeldProperty.builder()
                                .name(h.holding.getName())
                                .costAmount(h.cost.times(h.share).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                                .build())
                        .toList())
                .keptGains(keptDeemed
                        .plus(Money.sum(distributions.stream()
                                .map(TrustDispositions::kept)
                                .toList()))
                        .plus(Money.sum(
                                woundUp.stream().map(TrustDispositions::kept).toList())))
                .keptDeemedGains(keptDeemed)
                .build();
    }

    /** A distribution after the s. 104(4) day: one on it comes before the day's end. */
    private static boolean after(EstateIncomeTaxRequest.Distribution distribution, @Nullable LocalDate day) {
        return after(distribution.findDate().orElse(null), day);
    }

    /** A winding-up after the s. 104(4) day: one on it comes before the day's end. */
    private static boolean after(Held holding, @Nullable LocalDate day) {
        return after(
                holding.holding
                        .findWindingUp()
                        .map(EstateIncomeTaxRequest.WindingUp::getDate)
                        .orElse(null),
                day);
    }

    private static boolean after(@Nullable LocalDate date, @Nullable LocalDate day) {
        return day != null && date != null && date.isAfter(day);
    }

    private static EstateIncomeTaxCalculator.Distribution distribution(
            EstateIncomeTaxRequest request, EstateIncomeTaxRequest.Distribution distribution, Map<String, Held> held) {
        boolean toOthers = toOthersBeforeTheDeath(request, distribution);
        boolean anyAtValue = false;
        var properties = new ArrayList<EstateIncomeTaxCalculator.DistributedProperty>();
        var attributed = new LinkedHashMap<String, Ratio>();
        for (var property : distribution.getProperties()) {
            Ratio atValue = toOthers ? Ratio.ONE : whereSection75Applied(distribution, property);
            Money costAmount;
            Money fairMarketValue;
            Money stopLoss = Money.ZERO;
            var share = property.findShare();
            if (share.isPresent()) {
                var holding = getRequired(held, property.getName());
                costAmount = holding.cost.times(share.get()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                fairMarketValue = holding.holding
                        .getValueOn(distribution.getDate())
                        .times(share.get())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                if (atValue.isPositive()) {
                    // The distribution comes first on its day: a dividend that day is received on the shares the
                    // trust still holds after it (docs/model/estate-tax.md).
                    stopLoss = stopLoss(
                            holding,
                            distribution.getDate(),
                            false,
                            distribution.getDate().minusDays(1),
                            Rate.of(Ratio.of(share.get()).times(atValue)),
                            costAmount.times(atValue).minus(fairMarketValue.times(atValue)));
                }
                holding.share = holding.share.minus(share.get());
            } else {
                costAmount = property.getCostAmount();
                fairMarketValue = property.getFairMarketValue();
            }
            // The part at its fair market value (s. 107(2.1)), the rest at its cost amount (s. 107(2)).
            Money proceeds = costAmount.minus(costAmount.times(atValue)).plus(fairMarketValue.times(atValue));
            Money loss = suspendedLoss(distribution, costAmount.minus(proceeds).minus(stopLoss));
            Money gain = proceeds.minus(costAmount).plus(stopLoss).plus(loss);
            properties.add(EstateIncomeTaxCalculator.DistributedProperty.builder()
                    .name(property.getName())
                    .proceeds(proceeds)
                    .cost(proceeds)
                    .gain(gain)
                    .suspendedLoss(loss)
                    .stopLoss(stopLoss)
                    .build());
            if (atValue.isPositive()) {
                anyAtValue = true;
                // The gain is the parts' at their fair market value: each contributor's part of it, of them.
                property.getContributions().stream()
                        .filter(c -> toOthers || !property.atCostAmount(c.getName()))
                        .forEach(c -> attributed.merge(
                                c.getName(),
                                Ratio.inDollars(gain).times(c.exactShare()).dividedBy(atValue),
                                Ratio::plus));
            }
        }
        return EstateIncomeTaxCalculator.Distribution.builder()
                .name(distribution.getName())
                .atFairMarketValue(anyAtValue)
                .properties(properties)
                .attributedGains(attributedGains(attributed))
                .build();
    }

    /**
     * s. 40(3.3), (3.4)(a): a loss on a distribution to a person affiliated with the trust who acquires the property and,
     * they or another affiliated person, owns it at the end of the 30 days after, is nil, the trust's at the later time
     * (b) sets. A distribution is none of the dispositions s. 54 "superficial loss" (c) to (g) set aside.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(a)", name = "Loss on certain properties")
    private static Money suspendedLoss(EstateIncomeTaxRequest.Distribution distribution, Money loss) {
        return distribution.isAffiliated() ? loss.max(Money.ZERO) : Money.ZERO;
    }

    /**
     * What the trust still holds at the end of the day, at its fair market value then, reacquired at it (s. 104(4)): a
     * holding wound up by then is gone.
     */
    private static EstateIncomeTaxCalculator.DeemedDisposition deemed(LocalDate day, Map<String, Held> held) {
        var properties = new ArrayList<EstateIncomeTaxCalculator.DisposedProperty>();
        var attributed = new LinkedHashMap<String, Ratio>();
        for (var holding : held.values()) {
            if (holding.holding.findWindingUp().isPresent() && !after(holding, day)) {
                // Its shares cancelled by the day's end: nothing left of it to dispose of.
                continue;
            }
            Money value = holding.holding.getDeemedValue(day);
            Money proceeds = value.times(holding.share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money cost = holding.cost.times(holding.share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money whole = proceeds.minus(cost);
            // At the day's end: a dividend that day is the period's ending with it.
            Money stopLoss = stopLoss(holding, day, true, day, holding.share, whole.negate());
            Money gain = whole.plus(stopLoss);
            properties.add(EstateIncomeTaxCalculator.DisposedProperty.builder()
                    .name(holding.holding.getName())
                    .proceeds(proceeds)
                    .adjustedCostBase(cost)
                    .gain(gain)
                    .stopLoss(stopLoss)
                    .build());
            holding.holding
                    .getContributions()
                    .forEach(c ->
                            attributed.merge(c.getName(), Ratio.inDollars(gain).times(c.exactShare()), Ratio::plus));
            holding.cost = value;
            holding.heldAtTheDay = holding.share;
            holding.deemedOn = day;
            holding.gainAtTheDay = whole;
        }
        return EstateIncomeTaxCalculator.DeemedDisposition.builder()
                .date(day)
                .properties(properties)
                .attributedGains(attributedGains(attributed))
                .build();
    }

    /**
     * What the trust still holds of a holding, cancelled on its corporation's winding-up for the paid-up capital
     * returned (s. 54 "proceeds of disposition" (j)); no suspended loss: no one owns the shares at the end of the 30 days
     * (s. 40(3.3)(c)).
     */
    private static EstateIncomeTaxCalculator.WindingUp windingUp(Held holding) {
        var windingUp = holding.holding.getWindingUp();
        Money proceeds = windingUp.getProceedsOfDisposition();
        Money costAmount = holding.cost.times(holding.share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        // The winding-up's own s. 84(2) dividend, and any other that day, is received on the shares it cancels.
        Money stopLoss = stopLoss(
                holding, windingUp.getDate(), false, windingUp.getDate(), holding.share, costAmount.minus(proceeds));
        Money gain = proceeds.minus(costAmount).plus(stopLoss);
        holding.share = Rate.ZERO;
        var attributed = new LinkedHashMap<String, Ratio>();
        windingUp
                .getContributions()
                .forEach(
                        c -> attributed.merge(c.getName(), Ratio.inDollars(gain).times(c.exactShare()), Ratio::plus));
        return EstateIncomeTaxCalculator.WindingUp.builder()
                .name(holding.holding.getName())
                .date(windingUp.getDate())
                .proceeds(proceeds)
                .gain(gain)
                .stopLoss(stopLoss)
                .attributedGains(attributedGains(attributed))
                .build();
    }

    /**
     * s. 112(3.2), (3.3) on a loss on {@code disposed} of the holding (a share of all of it) on {@code disposedOn}: each
     * part's share of the loss by its shares, less the dividends received on its shares disposed of, those dated
     * through {@code receivedThrough} (the disposition's day, or the day before it for a distribution, which comes
     * first on its day), each counted where its facts say (TrustShareLoss.Dividend). After the year's s. 104(4) day,
     * (3.3) on those received after it, with the day's gain on them, the holding's shared by shares, nil where it was a
     * loss; before it, (3.3) with an earlier day's gain where the part gives one, else (3.2), with a graduated rate
     * estate's gain at the death where the part gives one ((a)(iii)).
     *
     * @param atTheDaysEnd the disposition is s. 104(4)'s, at the end of {@code disposedOn}, so the 365 days end with it
     */
    private static Money stopLoss(
            Held holding,
            LocalDate disposedOn,
            boolean atTheDaysEnd,
            LocalDate receivedThrough,
            Rate disposed,
            Money loss) {
        var parts = holding.holding.getDividendsOnTheShares();
        if (!loss.isPositive() || parts.isEmpty() || !disposed.isPositive()) {
            return Money.ZERO;
        }
        BigDecimal all = parts.stream()
                .map(EstateIncomeTaxRequest.DividendsOnTheShares::getShares)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        // Each part's share of the loss by its shares, at the cent by the largest remainder, so the parts add up to it
        // (docs/model/conventions.md, Splitting an amount at the cent).
        var byShares = new LinkedHashMap<Integer, BigDecimal>();
        IntStream.range(0, parts.size())
                .forEach(i -> byShares.put(i, parts.get(i).getShares()));
        var lossOfEach = loss.sharedAmong(byShares);
        var disposition = DispositionContext.builder()
                .disposedOn(disposedOn)
                .atTheDaysEnd(atTheDaysEnd)
                .receivedThrough(receivedThrough)
                .disposed(disposed)
                .build();
        // Each part's reduction is a working figure, on no line: the total is written at the cent, once
        // (docs/model/conventions.md, A form's precision).
        Ratio stopLoss = Ratio.ZERO;
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i);
            Ratio weight = Ratio.of(part.getShares(), all);
            BigDecimal shares = part.getShares().multiply(disposed.value());
            stopLoss = stopLoss.plus(TrustShareLoss.exactStopLoss(
                    getRequired(lossOfEach, i),
                    onTheShares(holding, part, disposition, shares, weight),
                    holding.iiiShare));
        }
        return Money.ofDollars(stopLoss);
    }

    @Builder(toBuilder = true)
    private record DispositionContext(
            LocalDate disposedOn, boolean atTheDaysEnd, LocalDate receivedThrough, Rate disposed) {

        private DispositionContext {
            requireNonNull(disposedOn);
            requireNonNull(receivedThrough);
            requireNonNull(disposed);
        }
    }

    /**
     * A part's figures for its {@code shares} disposed of on {@code disposition.disposedOn()}, what it received dated
     * through {@code disposition.receivedThrough()}, each figure of a receipt counted where its facts say: per share,
     * times them, at the cent.
     */
    private static TrustShareLoss.OnTheShares onTheShares(
            Held holding,
            EstateIncomeTaxRequest.DividendsOnTheShares part,
            DispositionContext disposition,
            BigDecimal shares,
            Ratio weight) {
        LocalDate disposedOn = disposition.disposedOn();
        boolean atTheDaysEnd = disposition.atTheDaysEnd();
        LocalDate receivedThrough = disposition.receivedThrough();
        Rate disposed = disposition.disposed();
        Rate atTheDay = holding.heldAtTheDay;
        LocalDate deemedOn = holding.deemedOn;
        var counted = new EnumMap<TrustShareLoss.Counted, BigDecimal>(TrustShareLoss.Counted.class);
        part.getReceived().stream()
                .filter(r -> !r.getDate().isAfter(receivedThrough))
                .filter(r -> deemedOn == null || r.getDate().isAfter(deemedOn))
                .forEach(r -> {
                    // After the year's s. 104(4) day, its shares were reacquired immediately after it.
                    LocalDate ownedSince = deemedOn != null
                            ? deemedOn.plusDays(1)
                            : r.findOwnedSince().orElse(null);
                    boolean ownedThroughout = atTheDaysEnd
                            ? ShareLoss.ownedThroughoutToTheEndOf(ownedSince, disposedOn)
                            : ShareLoss.ownedThroughout(ownedSince, disposedOn);
                    count(
                            counted,
                            r,
                            TrustShareLoss.Kind.CAPITAL,
                            false,
                            ownedThroughout,
                            r.getCapitalDividendsPerShare());
                    count(
                            counted,
                            r,
                            TrustShareLoss.Kind.TAXABLE,
                            false,
                            ownedThroughout,
                            r.getTaxableDividendsPerShare());
                    count(
                            counted,
                            r,
                            TrustShareLoss.Kind.TAXABLE,
                            true,
                            ownedThroughout,
                            r.getDesignatedToCorporationsPartnershipsOrTrustsPerShare());
                    count(
                            counted,
                            r,
                            TrustShareLoss.Kind.LIFE_INSURANCE_CAPITAL,
                            true,
                            ownedThroughout,
                            r.getLifeInsuranceCapitalDividendsDesignatedPerShare());
                });
        Function<TrustShareLoss.Counted, Money> onThem =
                total -> UnitPrice.of(counted.getOrDefault(total, BigDecimal.ZERO))
                        .valueOf(shares)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money gain = atTheDay != null
                ? holding.gainAtTheDay
                        .atLeastZero()
                        .times(weight.times(Ratio.of(disposed)).dividedBy(Ratio.of(atTheDay)))
                : part.findDeemedDispositionGainPerShare()
                        .map(perShare -> perShare.valueOf(shares).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .orElse(null);
        // (3.2)(a)(iii): validation gives it a graduated rate estate's shares alone, which no s. 104(4) day reaches;
        // nil past the estate's first three taxation years.
        Money gainAtDeath = gain != null || !holding.inEstatesFirstThreeYears
                ? null
                : part.findCapitalGainAtDeathPerShare()
                        .map(perShare -> perShare.valueOf(shares).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .orElse(null);
        return TrustShareLoss.OnTheShares.builder()
                .capitalDividends(onThem.apply(TrustShareLoss.Counted.CAPITAL_DIVIDENDS))
                .taxableDividends(onThem.apply(TrustShareLoss.Counted.TAXABLE_DIVIDENDS))
                .designatedToCorporationsPartnershipsOrTrusts(
                        onThem.apply(TrustShareLoss.Counted.DESIGNATED_TO_CORPORATIONS_PARTNERSHIPS_OR_TRUSTS))
                .lifeInsuranceCapitalDividendsDesignated(
                        onThem.apply(TrustShareLoss.Counted.LIFE_INSURANCE_CAPITAL_DIVIDENDS_DESIGNATED))
                .deemedDispositionGain(gain)
                .capitalGainAtDeath(gainAtDeath)
                .build();
    }

    /** A receipt's figure per share added to each total its facts count it in (TrustShareLoss.Dividend). */
    private static void count(
            Map<TrustShareLoss.Counted, BigDecimal> perShare,
            EstateIncomeTaxRequest.Received received,
            TrustShareLoss.Kind kind,
            boolean designated,
            boolean ownedThroughout,
            UnitPrice figure) {
        if (figure.value().signum() == 0) {
            return;
        }
        var dividend = TrustShareLoss.Dividend.builder()
                .kind(kind)
                .designated(designated)
                .receivedUnderSubsection84_3(received.isReceivedUnderSubsection84_3())
                .designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation(
                        received.isDesignatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation())
                .designatedToATrustThatDoesNotDesignateIt(received.isDesignatedToATrustThatDoesNotDesignateIt())
                .designatedToAPartnershipWhoseMembersQualify(received.isDesignatedToAPartnershipWhoseMembersQualify())
                .receivedByAnIndividual(received.isReceivedByAnIndividual())
                .fivePercentOrLessOfEachClassOwned(received.isFivePercentOrLessOfEachClassOwned())
                .lessThanFivePercentOfEachClassOwned(received.isLessThanFivePercentOfEachClassOwned())
                .ownedThroughout(ownedThroughout)
                .build();
        for (var counted : dividend.countedIn()) {
            perShare.merge(counted, figure.value(), BigDecimal::add);
        }
    }

    /**
     * s. 75(2): the gain from the property is deemed the person's, one amount for each person however many of its parts
     * came from them, written at the cent once (docs/model/conventions.md, A form's precision).
     */
    private static List<EstateIncomeTaxCalculator.AttributedGain> attributedGains(Map<String, Ratio> attributed) {
        return attributed.entrySet().stream()
                .map(e -> EstateIncomeTaxCalculator.AttributedGain.builder()
                        .name(e.getKey())
                        .amount(Money.ofDollars(e.getValue()))
                        .build())
                .toList();
    }

    private static Money kept(EstateIncomeTaxCalculator.Distribution distribution) {
        return kept(
                distribution.properties().stream()
                        .map(EstateIncomeTaxCalculator.DistributedProperty::gain)
                        .toList(),
                distribution.attributedGains());
    }

    private static Money kept(EstateIncomeTaxCalculator.WindingUp windingUp) {
        return kept(List.of(windingUp.gain()), windingUp.attributedGains());
    }

    private static Money kept(EstateIncomeTaxCalculator.DeemedDisposition deemed) {
        return kept(
                deemed.properties().stream()
                        .map(EstateIncomeTaxCalculator.DisposedProperty::gain)
                        .toList(),
                deemed.attributedGains());
    }

    private static Money kept(List<Money> gains, List<EstateIncomeTaxCalculator.AttributedGain> attributed) {
        return Money.sum(gains)
                .minus(Money.sum(attributed.stream()
                        .map(EstateIncomeTaxCalculator.AttributedGain::amount)
                        .toList()));
    }

    /**
     * s. 107(4): an alter ego or joint trust's distribution to a beneficiary other than its lifetime beneficiaries ((a)),
     * on or before the reacquisition immediately after the s. 104(4)(a) day ((b)(i)): one without a date, in a year
     * that ends by the death.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "107(4)",
            name = "Trusts in favour of spouse, common-law partner or self")
    private static boolean toOthersBeforeTheDeath(
            EstateIncomeTaxRequest request, EstateIncomeTaxRequest.Distribution distribution) {
        if (!request.getTrustType().isLifetimeBenefit() || distribution.isLifetimeBeneficiary()) {
            return false;
        }
        LocalDate on = distribution.findDate().orElseGet(request::getTaxYearEnd);
        return request.findLifetimeBeneficiaryDateOfDeath().filter(on::isAfter).isEmpty();
    }

    /**
     * s. 107(4.1): the part of a property distributed that goes at its fair market value. s. 75(2) applied to property
     * of the trust ((b)), the beneficiary neither "the person ... from whom the particular trust directly or indirectly
     * received the property, or property for which the property was substituted" nor their spouse or common-law
     * partner ((c)), and that person in existence ((d)): it is the person the distributed property itself came from,
     * whoever s. 75(2) applied to (docs/model/estate-tax.md, Readings).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "107(4.1)", name = "Where subsection 75(2) applicable to trust")
    private static Ratio whereSection75Applied(
            EstateIncomeTaxRequest.Distribution distribution, EstateIncomeTaxRequest.DistributedProperty property) {
        return distribution.isSubsection75Applied() ? Ratio.ONE.minus(property.atCostAmount()) : Ratio.ZERO;
    }
}
