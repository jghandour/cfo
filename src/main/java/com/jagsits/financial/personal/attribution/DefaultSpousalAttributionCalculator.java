package com.jagsits.financial.personal.attribution;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.attribution.SpousalAttributionResponse.AttributedUnder;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.util.function.SingletonSupplier;

/**
 * Each earning is the individual's when its day is in an attribution period and, without a trust, it is not from
 * property lent directly to the recipient for value (s. 74.5(2)): its income from the property unless the two then live
 * apart (s. 74.5(3)(a)) or it is split income (s. 74.5(13)), its gain or loss unless they then live apart and have
 * elected (s. 74.5(3)(b)). The rest stays the recipient's (s. 74.1(1) "and not of that person", 74.2(1)(e)). Through a
 * trust, the income from the property is each earning's part of what s. 74.3(1)(a) deems it, and its gains from
 * disposing of the property each designated gain's part of what s. 74.3(1)(b) deems them; of the property lent or
 * transferred to the trust, what s. 75(2) holds or s. 74.5(2) lends for value isn't (a)(ii)'s, and each is answered
 * with the provisions that attribute it, of what s. 75(2) holds, what of the trust's income or loss, and capital gains
 * or losses, from it s. 75(2) deems the individual's, and of a loan made to split income, what of each beneficiary's
 * income from it s. 56(4.1) deems the lender's. The individual's lines are written to the cent, half up, each the
 * year's total; the recipient's are what was earned less them.
 */
@RequiredArgsConstructor
class DefaultSpousalAttributionCalculator implements SpousalAttributionCalculator {

    private final String engineVersion;
    private final PersonalTaxRules taxRules;

    @Override
    public TablesUsed tablesUsed(Year year) {
        return taxRules.tablesUsed(year);
    }

    @Override
    public SpousalAttributionResponse calculate(SpousalAttributionRequest request) {
        var transferor = PropertyIncome.NONE;
        var recipient = PropertyIncome.NONE;
        var fromProperty = incomeFromProperty(request, taxRules);
        var designatedFromProperty = designatedFromProperty(request);
        boolean throughTrust = request.findTrust().isPresent();
        Map<String, PropertyIncome> earningParts = null;
        var earnings = request.getEarnings();
        for (int e = 0; e < earnings.size(); e++) {
            var earned = earnings.get(e);
            LocalDate day = earned.getDate();
            boolean attributed = within(day, request.getAttributionPeriods());
            boolean apart = within(day, request.getLivingApartPeriods());
            PropertyIncome propertys;
            var holdingOpt = earned.findHolding();
            if (holdingOpt.isPresent()) {
                var holding = holdingOpt.get();
                var shared = holding.shared(earned.getAmounts());
                propertys = PropertyIncome.NONE;
                var propertysParts = holding.getPropertysParts();
                for (int p = 0; p < propertysParts.size(); p++) {
                    propertys = propertys.plus(getRequired(shared, propertysParts.get(p)));
                }
                if (earningParts == null) {
                    earningParts = LinkedHashMap.newLinkedHashMap(shared.size());
                }
                for (var entry : shared.entrySet()) {
                    earningParts.merge(entry.getKey(), entry.getValue(), PropertyIncome::plus);
                }
            } else {
                propertys = earned.getAmounts();
            }
            var income = propertys.income();
            var gains = propertys.gains();
            if (throughTrust) {
                var designated = propertys.designated();
                var deemed = earned.isSplitIncome() ? PropertyIncome.NONE : designatedFromProperty.apply(designated);
                income = income.minus(designated);
                gains = deemed.plus(gains);
            }
            var moved = PropertyIncome.NONE;
            boolean lentForValue = !throughTrust
                    && earned.findLoan()
                            .filter(DefaultSpousalAttributionCalculator::forValue)
                            .isPresent();
            if (!lentForValue && attributed && !apart && !earned.isSplitIncome()) {
                moved = fromProperty.get(e).apply(income);
            }
            if (!lentForValue && attributed && !(apart && request.isLivingApartElection())) {
                moved = moved.plus(gains);
            }
            moved = moved.atMostTheRestOf(propertys, earned.getDeemedAnothersIncome());
            transferor = transferor.plus(moved);
            recipient = recipient.plus(propertys.minus(moved));
        }
        Money net = throughTrust
                ? transferor.gainOrLoss().plus(transferor.getTrustCapitalGains())
                : transferor.gainOrLoss();
        return SpousalAttributionResponse.builder()
                .engine(Engine.of(
                        engineVersion, readsFederalTables(request) ? tablesUsed(request.getYear()) : TablesUsed.NONE))
                .year(request.getYear())
                .transferor(transferor)
                .recipient(recipient)
                .gainOverLosses(net.atLeastZero())
                .lossesOverGains(net.negate().atLeastZero())
                .lentOrTransferredProperty(lentOrTransferredProperty(request, taxRules))
                .holdingShareReached(holdingShareReached(request))
                .partsOfTheHolding(partsOfTheHolding(request, earningParts))
                .build();
    }

    /**
     * Every holding's every part, by its name: its share of each earning's lines (without a trust), of each property's
     * income from the property, and of the trust's gains and losses from it, each figure shared as its holding says.
     */
    private static Map<String, SpousalAttributionResponse.HoldingPart> partsOfTheHolding(
            SpousalAttributionRequest request, @Nullable Map<String, PropertyIncome> earningParts) {
        var trustOpt = request.findTrust();
        if (earningParts == null && trustOpt.isEmpty()) {
            return Map.of();
        }
        var parts = earningParts == null
                ? new LinkedHashMap<String, SpousalAttributionResponse.HoldingPart>()
                : LinkedHashMap.<String, SpousalAttributionResponse.HoldingPart>newLinkedHashMap(earningParts.size());
        if (earningParts != null) {
            for (var entry : earningParts.entrySet()) {
                parts.put(
                        entry.getKey(),
                        SpousalAttributionResponse.HoldingPart.NONE.toBuilder()
                                .earned(entry.getValue())
                                .build());
            }
        }
        trustOpt.ifPresent(trust -> {
            for (var p : trust.getLentOrTransferredProperty()) {
                p.findHolding()
                        .ifPresent(holding -> holding.shared(p.getIncomeFromProperty())
                                .forEach((name, share) -> parts.merge(
                                        name,
                                        SpousalAttributionResponse.HoldingPart.NONE.toBuilder()
                                                .incomeFromProperty(Map.of(p.getProperty(), share))
                                                .build(),
                                        DefaultSpousalAttributionCalculator::plus)));
            }
            trust.findHoldingOfGainsAndLosses().ifPresent(holding -> {
                var gains = holding.shared(trust.getGainsFromProperty());
                var losses = holding.shared(trust.getLossesFromProperty());
                holding.getParts()
                        .keySet()
                        .forEach(name -> parts.merge(
                                name,
                                SpousalAttributionResponse.HoldingPart.NONE.toBuilder()
                                        .gainsFromProperty(getRequired(gains, name))
                                        .lossesFromProperty(getRequired(losses, name))
                                        .build(),
                                DefaultSpousalAttributionCalculator::plus));
            });
        });
        return parts;
    }

    /** One part's figures with another's of the same name: each figure, and each property's income, added. */
    private static SpousalAttributionResponse.HoldingPart plus(
            SpousalAttributionResponse.HoldingPart a, SpousalAttributionResponse.HoldingPart b) {
        var income = new LinkedHashMap<>(a.incomeFromProperty());
        b.incomeFromProperty().forEach((property, share) -> income.merge(property, share, PropertyIncome::plus));
        return SpousalAttributionResponse.HoldingPart.builder()
                .earned(a.earned().plus(b.earned()))
                .incomeFromProperty(income)
                .gainsFromProperty(a.gainsFromProperty().plus(b.gainsFromProperty()))
                .lossesFromProperty(a.lossesFromProperty().plus(b.lossesFromProperty()))
                .build();
    }

    /**
     * s. 75(2) reaches the income from the property held on its conditions "during the existence of the person while the
     * person is resident in Canada": of the trust's one holding (each property's holdingOfIncomesAndGains, the same
     * parts: validation), at each part (by its name, across the properties), what the properties so held whose person
     * then exists and is resident gave of it, their propertysParts' weights summed over the holding's whole, one
     * division. None where no property gives the holding.
     */
    private static Map<String, Ratio> holdingShareReached(SpousalAttributionRequest request) {
        var trust = request.findTrust();
        if (trust.isEmpty()) {
            return Map.of();
        }
        var holding = trust.get().getLentOrTransferredProperty().stream()
                .flatMap(p -> p.findHoldingOfIncomesAndGains().stream())
                .findFirst();
        if (holding.isEmpty()) {
            return Map.of();
        }
        var given = new LinkedHashMap<String, BigDecimal>();
        for (var p : trust.get().getLentOrTransferredProperty()) {
            boolean held = attributedUnder(p).contains(AttributedUnder.SUBSECTION_75_2);
            var own = p.findHoldingOfIncomesAndGains();
            for (var part : p.getIncomesOrLosses()) {
                given.merge(
                        part.getName(),
                        held && part.isPersonExistsAndResident() && own.isPresent()
                                ? own.get().propertysWeight()
                                : BigDecimal.ZERO,
                        BigDecimal::add);
            }
        }
        BigDecimal whole = holding.get().weight();
        var shares = new LinkedHashMap<String, Ratio>();
        given.forEach((part, weight) -> shares.put(part, Ratio.of(weight, whole)));
        return shares;
    }

    /**
     * Through a trust, the recipient's income from the property is the lesser of what s. 12(1)(m) included from the trust
     * (its amount outside split income, which s. 74.3(1) doesn't reach: s. 74.5(13)) and their share of the trust's
     * income from it (s. 74.3(1)(a)): D, which each earning's income lines carry their part of. Without payers, each
     * earning takes D in proportion to its amount; with them, as their income from the property ({@link #shares}), an
     * earning with no income of its own at its payer's ({@link #shares}).
     */
    private static List<UnaryOperator<PropertyIncome>> incomeFromProperty(
            SpousalAttributionRequest request, PersonalTaxRules taxRules) {
        var earnings = request.getEarnings();
        var trust = request.findTrust();
        if (trust.isEmpty()) {
            return earnings.stream()
                    .map(_ -> UnaryOperator.<PropertyIncome>identity())
                    .toList();
        }
        var amounts = earnings.stream()
                .map(e -> e.isSplitIncome() ? Money.ZERO : e.getAmounts().included())
                .toList();
        Money included = Money.sum(amounts);
        if (!included.isPositive()) {
            return earnings.stream()
                    .map(_ -> (UnaryOperator<PropertyIncome>) _ -> PropertyIncome.NONE)
                    .toList();
        }
        Money all = included.plus(trust.get().getOtherDesignatedPersonsIncome());
        Rates rates = Rates.of(request.getYear(), taxRules);
        Money deemed =
                included.min(Money.ofDollars(trustsIncome(trust.get(), rates).times(Ratio.of(included, all))));
        UnaryOperator<PropertyIncome> overall = income -> income.proRata(deemed, included);
        if (trust.get().getPayers().isEmpty()) {
            return earnings.stream().map(_ -> overall).toList();
        }
        return shares(trust.get(), earnings, amounts, deemed, rates).stream()
                .map(share -> (UnaryOperator<PropertyIncome>) income -> income.times(share))
                .toList();
    }

    /**
     * s. 74.3(1)(a) deems "the income of the designated person ... from the lent or transferred property", so D falls
     * on the earnings by each one's own income from that property: its amount at what the trust's income from the
     * property s. 74.3 reaches on its payer is of the payer's whole ({@link #shareOfThePool}). None takes more than its
     * amount (no part of a payout is more of their income than the payout): what passes one goes to the others by
     * their parts, then, those all taken, by their amounts; where every part is nil, D still is their income from the
     * property and falls on their income from the trust by amounts, the only income it can be part of (a reading).
     * Each earning's share is the D placed on it over its amount. An earning with no income of its own (its carrying
     * charges or foreign tax alone) follows the income from the trust it belongs to, out of its payer: s. 74.1(1) deems
     * the income "from the property", a charge being a deduction in computing it, so the charge on a payer's payouts is
     * from the property at the part of them that is (a reading): the D placed on its payer's earnings over their
     * amounts, none for a payer with none. Every share is exact, the amounts and the D placed on them held as shares of
     * D, so each line's part is rounded once, at the cent.
     */
    private static List<Ratio> shares(
            SpousalAttributionRequest.ThroughTrust trust,
            List<SpousalAttributionRequest.Earned> earnings,
            List<Money> amounts,
            Money deemed,
            Rates rates) {
        if (!deemed.isPositive()) {
            return amounts.stream().map(_ -> Ratio.ZERO).toList();
        }
        var reached = reached(trust);
        var ofD = amounts.stream().map(amount -> Ratio.of(amount, deemed)).toList();
        var parts = new ArrayList<Ratio>();
        for (int e = 0; e < earnings.size(); e++) {
            parts.add(ofD.get(e)
                    .times(earnings.get(e)
                            .findPayer()
                            .map(payer -> shareOfThePool(trust, payer, reached, rates))
                            .orElse(Ratio.ZERO)));
        }
        var placed = new ArrayList<Ratio>();
        amounts.forEach(_ -> placed.add(Ratio.ZERO));
        Ratio left = fill(Ratio.ONE, parts, ofD, placed);
        fill(left, ofD, ofD, placed);
        var paid = new LinkedHashMap<String, Ratio>();
        var placedOnPayers = new LinkedHashMap<String, Ratio>();
        for (int e = 0; e < earnings.size(); e++) {
            var payer = earnings.get(e).findPayer();
            if (payer.isPresent() && amounts.get(e).isPositive()) {
                paid.merge(payer.get(), ofD.get(e), Ratio::plus);
                placedOnPayers.merge(payer.get(), placed.get(e), Ratio::plus);
            }
        }
        var shares = new ArrayList<Ratio>();
        for (int e = 0; e < earnings.size(); e++) {
            if (amounts.get(e).isPositive()) {
                shares.add(placed.get(e).dividedBy(ofD.get(e)));
            } else {
                shares.add(earnings.get(e)
                        .findPayer()
                        .filter(paid::containsKey)
                        .map(payer -> getRequired(placedOnPayers, payer).dividedBy(getRequired(paid, payer)))
                        .orElse(Ratio.ZERO));
            }
        }
        return shares;
    }

    /**
     * Places {@code deemed} on the earnings by {@code weights}, none past its amount, the excess to the others by their
     * weights; returns what no weight takes.
     */
    private static Ratio fill(Ratio deemed, List<Ratio> weights, List<Ratio> amounts, List<Ratio> placed) {
        Ratio left = deemed;
        var open = new ArrayList<Integer>();
        for (int e = 0; e < weights.size(); e++) {
            if (weights.get(e).isPositive() && placed.get(e).compareTo(amounts.get(e)) < 0) {
                open.add(e);
            }
        }
        while (left.isPositive() && !open.isEmpty()) {
            Ratio total = open.stream().map(weights::get).reduce(Ratio.ZERO, Ratio::plus);
            Ratio share = left.dividedBy(total);
            var full = open.stream()
                    .filter(e ->
                            share.times(weights.get(e)).compareTo(amounts.get(e).minus(placed.get(e))) >= 0)
                    .toList();
            if (full.isEmpty()) {
                for (int e : open) {
                    placed.set(e, placed.get(e).plus(share.times(weights.get(e))));
                }
                return Ratio.ZERO;
            }
            for (int e : full) {
                left = left.minus(amounts.get(e).minus(placed.get(e)));
                placed.set(e, amounts.get(e));
            }
            open.removeAll(full);
        }
        return left.isPositive() ? left : Ratio.ZERO;
    }

    /**
     * Of the payer's whole (its trustsIncomeFromTheHolding), the share that is the trust's income from {@code properties}
     * on it, each one's floored at nil (no payout is out of a loss), at most all of it; none where the whole is nil.
     */
    private static Ratio shareOfThePool(
            SpousalAttributionRequest.ThroughTrust trust,
            String payer,
            List<SpousalAttributionRequest.Contributed> properties,
            Rates rates) {
        Money pool = trust.getPayers().stream()
                .filter(p -> p.getPayer().equals(payer))
                .map(SpousalAttributionRequest.Payer::getTrustsIncomeFromTheHolding)
                .findFirst()
                .orElse(Money.ZERO);
        if (!pool.isPositive()) {
            return Ratio.ZERO;
        }
        WorkingMoney paidOut = properties.stream()
                .filter(p -> p.findPayer().filter(payer::equals).isPresent())
                .map(p -> paidOutOf(p, rates).atLeastZero())
                .collect(WorkingMoney.summing());
        return Ratio.ONE.min(Ratio.of(paidOut, pool));
    }

    /**
     * (a)(ii)'s trust's income from the property: from what s. 74.3 reaches of it, the rest being the individual's
     * under s. 75(2) (none of the trust's) or lent for value (s. 74.5(2)); each property's dividends the trust didn't
     * designate grossed up (s. 82(1)(b), the portion it designated deemed not received by it, s. 104(19)). One figure the Act
     * defines and no line writes, exact in dollars until it is the amount s. 74.3(1)(a) deems.
     */
    private static Ratio trustsIncome(SpousalAttributionRequest.ThroughTrust trust, Rates rates) {
        Ratio income =
                reached(trust).stream().map(p -> trustsIncomeFrom(p, rates)).reduce(Ratio.ZERO, Ratio::plus);
        return income.isPositive() ? income : Ratio.ZERO;
    }

    /**
     * The year's rates (a)(ii)'s income takes, each read from the tables only where an amount takes it, as the request's
     * yearsRead has it: a year before the first tables answers where none does.
     */
    @Builder
    private record Rates(
            SingletonSupplier<Rate> inclusion,
            SingletonSupplier<Rate> foreignLimit,
            SingletonSupplier<Rate> eligible,
            SingletonSupplier<Rate> nonEligible) {

        static Rates of(Year year, PersonalTaxRules rules) {
            return Rates.builder()
                    .inclusion(SingletonSupplier.of(() -> rules.capitalGainsInclusionRate(year)))
                    .foreignLimit(SingletonSupplier.of(() -> rules.foreignPropertyIncomeLimitRate(year)))
                    .eligible(SingletonSupplier.of(() -> rules.eligibleDividendGrossUpRate(year)))
                    .nonEligible(SingletonSupplier.of(() -> rules.nonEligibleDividendGrossUpRate(year)))
                    .build();
        }
    }

    /**
     * (a)(ii)'s income of the trust from one property: what it can pay out of it ({@link #paidOutOf}), with the
     * dividends it didn't designate grossed up (s. 82(1)(b), s. 104(19)).
     */
    private static Ratio trustsIncomeFrom(SpousalAttributionRequest.Contributed property, Rates rates) {
        return Ratio.inDollars(paidOutOf(property, rates))
                .plus(grossUp(eligibleDividendsNotDesignated(property), rates.eligible()))
                .plus(grossUp(nonEligibleDividendsNotDesignated(property), rates.nonEligible()));
    }

    private static Ratio grossUp(Ratio dividends, SingletonSupplier<Rate> rate) {
        return dividends.signum() == 0 ? Ratio.ZERO : dividends.times(Ratio.of(rate.obtain()));
    }

    /**
     * The trust's income from one property before any gross-up: its lines and its parts of the dividends received at
     * their actual amount, less its carrying charges and the foreign tax s. 20(11) deducts, with the taxable part of a
     * fund's designated gains. A gross-up is in the trust's taxable income but is no amount it receives or pays out.
     */
    private static WorkingMoney paidOutOf(SpousalAttributionRequest.Contributed property, Rates rates) {
        return incomeFromProperty(property).trustsIncome(rates.inclusion(), rates.foreignLimit());
    }

    /** The trust's income from the property by line, its dividends of each kind with its part of those received. */
    private static PropertyIncome incomeFromProperty(SpousalAttributionRequest.Contributed property) {
        var income = property.propertysIncome();
        return income.withEligibleDividends(
                        income.getEligibleDividends().plus(partsOf(property.getEligibleDividendsReceived())))
                .withNonEligibleDividends(
                        income.getNonEligibleDividends().plus(partsOf(property.getNonEligibleDividendsReceived())));
    }

    private static Ratio eligibleDividendsNotDesignated(SpousalAttributionRequest.Contributed property) {
        return Ratio.inDollars(property.getEligibleDividendsNotDesignated())
                .plus(notDesignatedOf(property.getEligibleDividendsReceived()));
    }

    private static Ratio nonEligibleDividendsNotDesignated(SpousalAttributionRequest.Contributed property) {
        return Ratio.inDollars(property.getNonEligibleDividendsNotDesignated())
                .plus(notDesignatedOf(property.getNonEligibleDividendsReceived()));
    }

    private static Money partsOf(List<SpousalAttributionRequest.DividendReceived> received) {
        return Money.sum(received.stream()
                .map(SpousalAttributionRequest.DividendReceived::propertysPart)
                .toList());
    }

    /**
     * Of each dividend, the property's part received by the trust for s. 82(1)(b): s. 104(19) deems the portion it
     * designated not received by it, so of the dividend that's its own (none of s. 75(2)'s parts), the property's part
     * (of the trust's own: validation) at the share not designated; exact in dollars, as no line writes it.
     */
    private static Ratio notDesignatedOf(List<SpousalAttributionRequest.DividendReceived> received) {
        return received.stream()
                .map(d -> d.trustsOwn().isPositive()
                        ? Ratio.inDollars(d.propertysPart()).times(Ratio.of(d.notDesignated(), d.trustsOwn()))
                        : Ratio.ZERO)
                .reduce(Ratio.ZERO, Ratio::plus);
    }

    private static List<SpousalAttributionRequest.Contributed> reached(SpousalAttributionRequest.ThroughTrust trust) {
        return trust.getLentOrTransferredProperty().stream()
                .filter(p -> attributedUnder(p).contains(AttributedUnder.SECTION_74_3))
                .toList();
    }

    /** The federal tables are read only for what s. 74.3 reaches of the trust's income that takes them. */
    private static boolean readsFederalTables(SpousalAttributionRequest request) {
        return request.findTrust().stream()
                .flatMap(t -> reached(t).stream())
                .anyMatch(SpousalAttributionRequest.Contributed::readsTables);
    }

    /**
     * A transfer held on s. 75(2)'s conditions is s. 75(2)'s; any other transfer, s. 74.3's. A loan is lent for value
     * where its interest is at the prescribed rate or more (or an arm's length rate where that's less) and paid within
     * 30 days of each year's end (s. 74.5(2), s. 56(4.2)), so neither reaches it; otherwise s. 74.3 does, and s.
     * 56(4.1) where one of the main reasons for it was to have its income taxed in a beneficiary's hands. A loan isn't
     * held on s. 75(2)'s conditions: what the trust owes is a debt, not the property reverting.
     */
    private static List<AttributedUnder> attributedUnder(SpousalAttributionRequest.Contributed property) {
        var loan = property.findLoan();
        if (loan.isEmpty()) {
            return List.of(
                    property.heldOnSubsection75Point2Conditions()
                            ? AttributedUnder.SUBSECTION_75_2
                            : AttributedUnder.SECTION_74_3);
        }
        if (forValue(loan.get())) {
            return List.of();
        }
        return loan.get().isMainReasons()
                ? List.of(AttributedUnder.SECTION_74_3, AttributedUnder.SUBSECTION_56_4_1)
                : List.of(AttributedUnder.SECTION_74_3);
    }

    /**
     * s. 74.5(2), s. 56(4.2): interest at the lesser of the prescribed rate ((a)(i)) and an arm's length one ((a)(ii)) or
     * more, and paid within 30 days of each year's end ((b), (c)).
     */
    private static boolean forValue(SpousalAttributionRequest.Loan loan) {
        return forValue(
                loan.getInterestRate(),
                loan.getPrescribedRate(),
                loan.findArmsLengthRate().orElse(null),
                loan.isInterestPaid());
    }

    @Override
    public boolean excepted(SpousalAttributionRequest.DirectLoan loan) {
        return forValue(loan);
    }

    @Override
    public Money deductibleInterest(Money paid, Money payable, Money payableOnMoneyUsed) {
        if (!paid.isPositive()) {
            return Money.ZERO;
        }
        return paid.compareTo(payable) >= 0
                ? payableOnMoneyUsed.min(paid)
                : paid.proRata(payableOnMoneyUsed, payable)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                        .min(paid);
    }

    private static boolean forValue(SpousalAttributionRequest.DirectLoan loan) {
        return forValue(
                loan.getInterestRate(),
                loan.getPrescribedRate(),
                loan.findArmsLengthRate().orElse(null),
                loan.isInterestPaid());
    }

    private static boolean forValue(
            Rate interestRate, Rate prescribedRate, @Nullable Rate armsLengthRate, boolean interestPaid) {
        Rate least = armsLengthRate == null ? prescribedRate : armsLengthRate.min(prescribedRate);
        return interestPaid && interestRate.compareTo(least) >= 0;
    }

    private static Map<String, SpousalAttributionResponse.Contributed> lentOrTransferredProperty(
            SpousalAttributionRequest request, PersonalTaxRules rules) {
        var answered = new LinkedHashMap<String, SpousalAttributionResponse.Contributed>();
        request.findTrust().ifPresent(t -> {
            var rates = Rates.of(request.getYear(), rules);
            t.getLentOrTransferredProperty().forEach(p -> {
                var provisions = attributedUnder(p);
                boolean held = provisions.contains(AttributedUnder.SUBSECTION_75_2);
                answered.put(
                        p.getProperty(),
                        SpousalAttributionResponse.Contributed.builder()
                                .attributedUnder(provisions)
                                .creditorsIncome(creditorsIncome(
                                        t, p, provisions.contains(AttributedUnder.SUBSECTION_56_4_1), rates))
                                .deemedIncomeOfThePerson(deemedOfThePerson(p, p.getIncomesOrLosses(), held))
                                .deemedCapitalGainOrLossOfThePerson(
                                        deemedOfThePerson(p, p.getCapitalGainsOrLosses(), held))
                                .build());
            });
        });
        return answered;
    }

    /**
     * s. 56(4.1)(c)(i), for each beneficiary: each payout's part from the property the loan enabled the trust to acquire
     * is the lender's where it's outside split income (s. 56(5)) and on its day the lender is resident in Canada and the
     * beneficiary not dealing at arm's length with them, except to the extent s. 74.1 applies to it (or would but for
     * s. 74.5(3)): of a payout s. 74.1 reaches, its share of s. 74.1's part. s. 75(2) never reaches a loan's property.
     * Each beneficiary's parts at the cent by the largest remainder, a tie to the larger part from the loan's property,
     * then the first.
     */
    private static Map<String, SpousalAttributionResponse.Beneficiary> creditorsIncome(
            SpousalAttributionRequest.ThroughTrust trust,
            SpousalAttributionRequest.Contributed property,
            boolean lentToSplit,
            Rates rates) {
        var beneficiaries = property.findLoan().stream()
                .flatMap(loan -> loan.getBeneficiariesIncome().stream())
                .toList();
        Ratio ofTheLoan = property.findPayer()
                .map(payer -> shareOfThePool(trust, payer, List.of(property), rates))
                .orElse(Ratio.ZERO);
        var reached = reached(trust);
        var byBeneficiary = new LinkedHashMap<String, SpousalAttributionResponse.Beneficiary>();
        for (var b : beneficiaries) {
            byBeneficiary.put(
                    b.getBeneficiary(),
                    creditorsIncome(
                            b,
                            lentToSplit,
                            payout -> fromTheLoansProperty(payout, property, ofTheLoan),
                            payout -> fromTheReachedProperty(payout, trust, reached, rates)));
        }
        return byBeneficiary;
    }

    /**
     * Each payout's part as its share of the payout, exact: from the loan's property ({@code fromTheLoan}), less, in the
     * periods, the share of it s. 74.1 applies to ({@link #section74Point1}), each part then written at the cent by the
     * largest remainder from the exact figures.
     */
    private static SpousalAttributionResponse.Beneficiary creditorsIncome(
            SpousalAttributionRequest.BeneficiaryIncome beneficiary,
            boolean lentToSplit,
            Function<SpousalAttributionRequest.Payout, Ratio> fromTheLoan,
            Function<SpousalAttributionRequest.Payout, Ratio> fromTheReached) {
        var payouts = beneficiary.getPayouts();
        Ratio section74Point1 = section74Point1(beneficiary, fromTheLoan, fromTheReached);
        // Keyed by each payout's place in the beneficiary's list (Money.atTheCent shares a map): the tie order reads
        // it.
        var amounts = new LinkedHashMap<Integer, Money>();
        var shares = new LinkedHashMap<Integer, Ratio>();
        for (int k = 0; k < payouts.size(); k++) {
            var payout = payouts.get(k);
            Ratio share = Ratio.ZERO;
            if (lentToSplit
                    && !payout.isSplitIncome()
                    && payout.isLenderResident()
                    && payout.isNotDealingAtArmsLength()) {
                share = fromTheLoan.apply(payout);
                if (beneficiary.inThePeriods(payout)) {
                    share = share.times(Ratio.ONE.minus(section74Point1));
                }
            }
            amounts.put(k, payout.getAmount());
            shares.put(k, share);
        }
        var written = Money.atTheCent(amounts, shares);
        var payoutParts = new LinkedHashMap<String, SpousalAttributionResponse.PayoutPart>();
        for (int k = 0; k < payouts.size(); k++) {
            var payout = payouts.get(k);
            payoutParts.put(
                    payout.getPayout(),
                    SpousalAttributionResponse.PayoutPart.builder()
                            .creditorsIncome(getRequired(written, k))
                            .build());
        }
        return SpousalAttributionResponse.Beneficiary.builder()
                .payouts(payoutParts)
                .build();
    }

    /**
     * s. 56(4.1)(c)(i)(A): of the beneficiary's income from the loan's property in the periods s. 74.1 reaches (I_L),
     * the share s. 74.1 applies to (or would but for s. 74.5(3)): given, at most I_L ("to the extent": no more than the
     * income), so the given amount over I_L, at most all; or of D, what s. 74.3(1)(a) deemed their income from all the
     * property it reaches (I_R), the loan's property's part, in proportion to the beneficiary's own income from each (a
     * reading: the Act doesn't say how the one amount falls on the several properties), at most I_L: D over I_R, at most
     * all. Each a quotient of the payouts' shares, worked exactly.
     */
    private static Ratio section74Point1(
            SpousalAttributionRequest.BeneficiaryIncome beneficiary,
            Function<SpousalAttributionRequest.Payout, Ratio> fromTheLoan,
            Function<SpousalAttributionRequest.Payout, Ratio> fromTheReached) {
        Money deemed = beneficiary.getDeemedIncomeFromTheProperty();
        Money of = deemed.isPositive() ? deemed : beneficiary.getAttributedBySection74Point1();
        if (!of.isPositive()) {
            return Ratio.ZERO;
        }
        // The income in the periods over the amount s. 74.1 applies to: the inverse of the share it takes.
        Ratio over = Ratio.ZERO;
        for (var payout : beneficiary.getPayouts()) {
            if (beneficiary.inThePeriods(payout)) {
                Ratio share = deemed.isPositive() ? fromTheReached.apply(payout) : fromTheLoan.apply(payout);
                over = over.plus(Ratio.of(payout.getAmount(), of).times(share));
            }
        }
        return over.isPositive() ? Ratio.ONE.min(Ratio.ONE.dividedBy(over)) : Ratio.ZERO;
    }

    /**
     * s. 56(4.1)(b)(ii), (c): a payout's share that is income from the property the loan enabled the trust to acquire:
     * its share given; else, out of the loan's payer, what the trust's income from the property (at least nil) is of
     * the payer's whole, at most all of it; out of another payer, none.
     */
    private static Ratio fromTheLoansProperty(
            SpousalAttributionRequest.Payout payout, SpousalAttributionRequest.Contributed property, Ratio ofTheLoan) {
        var share = payout.findFromPropertyShare();
        if (share.isPresent()) {
            return Ratio.of(share.get());
        }
        boolean loansPayer = payout.findPayer().equals(property.findPayer());
        return loansPayer ? ofTheLoan : Ratio.ZERO;
    }

    /**
     * s. 74.3(1)(a): a payout's share that is the beneficiary's income from all the property s. 74.3 reaches: its share
     * given; else as {@link #fromTheLoansProperty}, of every such property on its payer.
     */
    private static Ratio fromTheReachedProperty(
            SpousalAttributionRequest.Payout payout,
            SpousalAttributionRequest.ThroughTrust trust,
            List<SpousalAttributionRequest.Contributed> reached,
            Rates rates) {
        return payout.findFromTheLentOrTransferredPropertyShare()
                .map(Ratio::of)
                .orElseGet(() -> payout.findPayer()
                        .map(payer -> shareOfThePool(trust, payer, reached, rates))
                        .orElse(Ratio.ZERO));
    }

    /**
     * s. 75(2): of property held on its conditions, the income or loss from it or property substituted for it, and the
     * taxable capital gain or allowable capital loss from disposing of them, is the individual's during their existence
     * while they're resident in Canada; none of a part in split income (s. 74.5(13)). One inclusion rate (s. 38), so a
     * gain's part is deemed before inclusion as after. A part's share from the property left out, nor its own holding
     * given, is the property's part of it as a figure of its holdingOfIncomesAndGains (validation: given).
     */
    private static Map<String, Money> deemedOfThePerson(
            SpousalAttributionRequest.Contributed property,
            List<SpousalAttributionRequest.IncomeOrLoss> parts,
            boolean held) {
        var deemed = new LinkedHashMap<String, Money>();
        for (var i : parts) {
            deemed.put(
                    i.getName(),
                    held && !i.isSplitIncome() && i.isPersonExistsAndResident()
                            ? fromTheHeldProperty(property, i)
                            : Money.ZERO);
        }
        return deemed;
    }

    /**
     * A part's income or loss from the property: at its share given; or, of its own holding, the property's part of
     * its dividend of the trust's income from the dividend, at most all of it; or its property's part of it as a
     * figure of the property's holdingOfIncomesAndGains. Written at the cent, half up, from the exact figure.
     */
    private static Money fromTheHeldProperty(
            SpousalAttributionRequest.Contributed property, SpousalAttributionRequest.IncomeOrLoss part) {
        var share = part.findFromPropertyShare();
        if (share.isPresent()) {
            return part.getAmount().times(share.get()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
        var holding = part.findHolding();
        if (holding.isEmpty()) {
            return property.findHoldingOfIncomesAndGains()
                    .orElseThrow(() -> new IllegalStateException("a part's share left out without its holding"))
                    .propertysPart(part.getAmount());
        }
        if (!part.getIncomeFromTheDividend().isPositive()) {
            return Money.ZERO;
        }
        Money fromProperty = holding.get().propertysPart(part.getActualAmountOfDividend());
        return fromProperty.isLessThan(part.getIncomeFromTheDividend())
                ? part.getAmount().times(Ratio.of(fromProperty, part.getIncomeFromTheDividend()))
                : part.getAmount();
    }

    /**
     * Through a trust, the part of the gains designated to the recipient (s. 104(21)) deemed their gain from disposing of
     * the property (s. 74.3(1)(b)): the lesser of what's designated outside split income (s. 74.5(13)) and the trust's
     * gains over its losses from the property (one inclusion rate, s. 38, so before inclusion as after); each
     * designation carries that part of it. s. 12(1)(m)(i) keeps them out of (a)'s income.
     */
    private static UnaryOperator<PropertyIncome> designatedFromProperty(SpousalAttributionRequest request) {
        var trust = request.findTrust();
        if (trust.isEmpty()) {
            return _ -> PropertyIncome.NONE;
        }
        Money designated = Money.sum(request.getEarnings().stream()
                .filter(e -> !e.isSplitIncome())
                .map(e -> e.getAmounts().getTrustCapitalGains())
                .toList());
        if (!designated.isPositive()) {
            return _ -> PropertyIncome.NONE;
        }
        Money net = trust.get()
                .propertysGains()
                .minus(trust.get().propertysLosses())
                .atLeastZero();
        Money deemed = designated.min(net);
        return d -> d.proRata(deemed, designated);
    }

    private static boolean within(LocalDate day, List<SpousalAttributionRequest.Period> periods) {
        return periods.stream().anyMatch(p -> !day.isBefore(p.getStartDate()) && !day.isAfter(p.getEndDate()));
    }
}
