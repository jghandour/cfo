package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.emptyList;
import static java.util.Collections.unmodifiableList;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.ClassPart;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Held;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaimShare;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import java.math.BigDecimal;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * One run's redemptions (s. 84(3)): each redeemed holding's corporation as its year in corporations closed, carrying
 * on, and the price the route-free winding-up of it then gives the holding (ValueAtDeath.onTheRedemptionDay); each class
 * its own redemption on the day, fixed claim classes first, its deemed dividend the price past its paid-up capital in
 * parts as the redemption's elections give them; and what the corporations statute or the pools refuse.
 */
@RequiredArgsConstructor
final class Redemptions {

    /** What the redemptions ask of their run: a holding's classes and gain at death, as a wind-up's are worked. */
    interface Work {

        /** The holding's classes, each with its value, gain and its part of {@code paid}, and the estate's receipts. */
        List<ClassPart> classes(Holding holding, WindUpPaidOut paid, Money value);

        /** The deceased's gain on the holding's shares at {@code value} (s. 70(5)(a), 112(3)). */
        Money gainAtDeath(Holding holding, Money value);
    }

    /**
     * A redeeming corporation as its year in corporations closed, carrying on: what the redemption's day finds.
     *
     * @param tax                 its return for the year, not wound up
     * @param capitalDividendAccount its CDA at the year's end, immediately before the redemption (s. 83(2)(a))
     * @param gripRoom            its general rate income pool at the year's end less the eligible dividends it paid in
     *                            the year less their excessive designations, which s. 89(1) takes off the next year's
     *                            (G): the most a designation on the day keeps within the pool (a convention,
     *                            docs/model/shares-at-death.md)
     * @param netRealizableValue  its assets' realizable value (cash and other assets net of what it owes, investments at
     *                            value, policies at their cash surrender value, shares it holds at value) less the year's
     *                            tax it hasn't paid
     * @param statedCapital       its stated capital of all classes, each class's account where the request gives it,
     *                            else its paid-up capital
     */
    @Builder
    record Closed(
            CorporateTax tax,
            Money capitalDividendAccount,
            Money gripRoom,
            Money netRealizableValue,
            Money statedCapital) {}

    /**
     * A redeemed holding's classes on the day, in the day's order: each one's part at death and of the price, its
     * paid-up capital, and the fixed claim share it is (null for the residual shares or the holding as one).
     */
    @Builder
    record OnTheDay(
            Money value,
            List<ClassPart> classes,
            List<Money> paidUpCapitals,
            List<Money> statedCapitals,
            List<@Nullable FixedClaimShare> claims) {

        OnTheDay {
            requireNonNull(value);
            classes = List.copyOf(classes);
            paidUpCapitals = List.copyOf(paidUpCapitals);
            statedCapitals = List.copyOf(statedCapitals);
            claims = claims.isEmpty() ? emptyList() : unmodifiableList(new ArrayList<>(claims));
        }
    }

    private final RunContext context;
    private final ValueAtDeath values;
    private final CorporateTaxCalculator corporateTaxCalculator;
    private final SharesAtDeathRules rules;
    private final Year windUpYear;
    private final Work work;

    /**
     * The redeemed holding as the ways take it: what the redemption pays it as its wind-up, class by class (each class's
     * deemed dividend its price past its paid-up capital, s. 84(3)(a); its proceeds the rest, s. 54 "proceeds of
     * disposition" (j)), the corporation's return its year closed carrying on.
     */
    Held held(Holding given) {
        var holding = ofTheRun(given);
        var redemption = holding.findRedemption().orElseThrow();
        var closed = closed(holding.getCorporationId());
        var day = onTheDay(holding);
        var deemed = new ArrayList<Money>();
        for (int k = 0; k < day.classes().size(); k++) {
            deemed.add(price(day, k).minus(day.paidUpCapitals().get(k)).atLeastZero());
        }
        boolean elected = redemption.isElected();
        var capital = capitalParts(deemed, elected, closed.capitalDividendAccount());
        var eligible = eligibleParts(
                deemed, elected, redemption.findEligibleDividendDesignated().orElse(Money.ZERO));
        var parts = new ArrayList<ClassPart>();
        var rows = new ArrayList<SharesAtDeath.RedeemedClass>();
        Year acquired = Year.from(context.deathOf(holding.getHolderId()).orElseThrow());
        for (int k = 0; k < day.classes().size(); k++) {
            var at = day.classes().get(k);
            Money price = price(day, k);
            Money dividend = deemed.get(k);
            var paid = paid(price, price.minus(dividend), capital.get(k), eligible.get(k), dividend);
            var part = at.toBuilder().dividends(paid).build();
            var disposition = rules.windUpDisposition(
                    part.value(),
                    part.gain(),
                    paid,
                    part.capitalReceivedByTheEstate(),
                    part.taxableReceivedByTheEstate());
            parts.add(part);
            rows.add(SharesAtDeath.RedeemedClass.builder()
                    .shareClassId(classOf(holding, day, k))
                    .yearOfAcquisition(acquired)
                    .price(price)
                    .paidUpCapital(day.paidUpCapitals().get(k))
                    .deemedDividend(dividend)
                    .fullAmountElected(elected ? dividend : Money.ZERO)
                    .capitalDividend(paid.capitalDividend())
                    .eligibleDividend(paid.eligibleDividend())
                    .nonEligibleDividend(paid.nonEligibleDividend())
                    .proceedsOfDisposition(paid.paidUpCapitalReturned())
                    .adjustedCostBase(part.value())
                    .stopLossReduction(disposition.stopLossReduction())
                    .lossDenied(Money.ZERO)
                    .statedCapital(day.statedCapitals().get(k))
                    .build());
        }
        var whole = paid(
                sum(parts, WindUpPaidOut::fundsDistributed),
                sum(parts, WindUpPaidOut::paidUpCapitalReturned),
                sum(parts, WindUpPaidOut::capitalDividend),
                sum(parts, WindUpPaidOut::eligibleDividend),
                sum(parts, p -> p.capitalDividend().plus(p.eligibleDividend()).plus(p.nonEligibleDividend())));
        var tax = Map.of(holding.getCorporationId(), closed.tax());
        return Held.builder()
                .corporationId(holding.getCorporationId())
                .value(day.value())
                .adjustedCostBase(holding.getSharesAdjustedCostBase())
                .gain(work.gainAtDeath(holding, day.value()))
                .windUp(whole)
                .limitedWindUp(whole)
                .windUpClasses(parts)
                .limitedClasses(parts)
                .wholeTax(closed.tax())
                .limitedGroup(tax)
                .residual(Money.ZERO)
                .limitedResidual(Money.ZERO)
                .residualShare(holding.getPayoutRatio())
                .windUpGiven(true)
                .limitedGiven(true)
                .redemption(SharesAtDeath.Redeemed.of(redemption.getDate(), elected, rows))
                .affiliated(Boolean.TRUE.equals(redemption.getAffiliatedImmediatelyAfter()))
                .build();
    }

    /**
     * Each redeemed holding's taxable dividends together, and its corporation's GRIP room: the most a designation can
     * make eligible where the dividend isn't elected (s. 89(14); docs/model/shares-at-death.md, Conventions, The
     * eligible part).
     */
    Money eligibleRoom(Holding given) {
        var holding = ofTheRun(given);
        return taxable(holding).min(closed(holding.getCorporationId()).gripRoom());
    }

    /** The holding's classes' deemed dividends together: its taxable dividends where s. 83(2) isn't elected. */
    private Money taxable(Holding holding) {
        var day = onTheDay(holding);
        Money taxable = Money.ZERO;
        for (int k = 0; k < day.classes().size(); k++) {
            taxable = taxable.plus(
                    price(day, k).minus(day.paidUpCapitals().get(k)).atLeastZero());
        }
        return taxable;
    }

    /**
     * What the request's redemptions refuse once their figures are worked, together: an eligible designation past the
     * taxable dividends or the GRIP's room, and a price the corporations statute forbids the corporation to pay
     * (its corporations statute's solvency tests for shares purchased or redeemed), the corporation as
     * its year closed.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "89(14)", name = "Eligible dividend designation")
    @StatuteByJurisdiction(by = CorporationsStatute.class)
    void refuse() {
        var errors = new ArrayList<ValidationError>();
        var holdings = context.request().getHoldings();
        for (int i = 0; i < holdings.size(); i++) {
            var holding = holdings.get(i);
            var redemption = holding.findRedemption().orElse(null);
            if (redemption == null) {
                continue;
            }
            String at = "holdings[" + i + "].redemption";
            var designated = redemption.findEligibleDividendDesignated();
            if (designated.isPresent() && !redemption.isElected()) {
                Money taxable = taxable(holding);
                Money room = closed(holding.getCorporationId()).gripRoom();
                if (designated.get().isGreaterThan(taxable)) {
                    errors.add(ValidationError.of(
                            at + ".eligibleDividendDesignated",
                            "must be at most the redemption's taxable dividends: $" + taxable.asWritten()));
                } else if (designated.get().isGreaterThan(room)) {
                    errors.add(ValidationError.of(
                            at + ".eligibleDividendDesignated",
                            "must be at most the corporation's general rate income pool at the end of its year in"
                                    + " corporations less the eligible dividends it paid in that year, their excessive"
                                    + " designations excepted (s. 89(1), 89(14)): $" + room.asWritten()));
                }
            }
            unpayable(holding).ifPresent(message -> errors.add(ValidationError.of(at, message)));
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    /**
     * The corporations statute's refusal of the holding's price, class by class in the day's order, each after the
     * payments before it: a fixed claim's class where the corporation's realizable value net of its liabilities, after
     * the payment, falls short of the claims ranking with or before it left (the estate's redeemed shares' cancelled);
     * the residual shares where it falls short of the stated capital left, the redeemed shares' stated capital
     * deducted ({@link OnTheDay#statedCapitals}, its corporations statute). A class whose price is nil makes no payment, so neither
     * test reaches it.
     */
    private Optional<String> unpayable(Holding holding) {
        var corporation = holding.getCorporationId();
        var closed = closed(corporation);
        var statute = CorporationsStatute.of(year(corporation).getProvince());
        var day = onTheDay(holding);
        Money claims = context.request().getFixedClaims().stream()
                .filter(c -> c.getCorporationId().equals(corporation))
                .map(c -> c.findRedemptionValue().orElse(Money.ZERO))
                .collect(Money.summing());
        Money left = closed.netRealizableValue();
        Money stated = closed.statedCapital();
        boolean residualHeld = holding.getPayoutRatio().isPositive();
        for (int k = 0; k < day.classes().size(); k++) {
            Money price = price(day, k);
            left = left.minus(price);
            stated = stated.minus(day.statedCapitals().get(k));
            var claim = day.claims().get(k);
            boolean fixed = claim != null || (day.classes().size() == 1 && !residualHeld);
            if (fixed) {
                claims = claims.minus(claim != null ? claimed(holding, claim) : claimedWhole(holding));
            }
            // Each test forbids a payment ("shall not make any payment to purchase"): a class redeemed for nothing
            // makes none.
            if (!price.isPositive()) {
                continue;
            }
            if (fixed) {
                if (left.isLessThan(claims)) {
                    return Optional.of("the corporation can't pay the price: after it, its assets would be"
                            + " worth less than its liabilities and the claims ranking with or ahead of the class ("
                            + statute.getRedemptionSolvencyTest() + ")");
                }
            } else if (left.isLessThan(statute.dividendSolvencyFloor(Money.ZERO, stated))) {
                return Optional.of("the corporation can't pay the price: after it, its assets would be worth"
                        + " less than its liabilities and its stated capital left ("
                        + statute.getPurchaseSolvencyTest() + ")");
            }
        }
        return Optional.empty();
    }

    /**
     * The holding's classes on the day: its part of the route-free winding-up of its corporation as its year closed
     * (the price, ValueAtDeath.onTheRedemptionDay) shared among its classes as a wind-up's payout is (fixed claims
     * first), each with its paid-up capital and the stated capital in respect of its shares ({@link
     * #statedCapitalPast}); a class it holds no shares of isn't redeemed, so isn't one of them.
     */
    OnTheDay onTheDay(Holding holding) {
        var paid = values.onTheRedemptionDay(holding);
        Money value = values.holdingValue(holding, Map.of());
        var classes = work.classes(holding, paid, value);
        Money paidUpCapital = paidUpCapital(holding);
        var paidUpCapitals = new ArrayList<Money>();
        var statedCapitals = new ArrayList<Money>();
        var claims = new ArrayList<@Nullable FixedClaimShare>();
        if (classes.size() == 1) {
            paidUpCapitals.add(paidUpCapital);
            statedCapitals.add(holding.getFixedClaimShares().stream()
                    .map(share -> statedCapitalPast(holding, share))
                    .reduce(paidUpCapital.plus(statedCapitalPast(holding, null)), Money::plus));
            claims.add(null);
        } else {
            Money claimsCapital = Money.ZERO;
            for (var share : holding.getFixedClaimShares()) {
                Money capital = share.findSharesPaidUpCapital().orElseThrow();
                paidUpCapitals.add(capital);
                statedCapitals.add(capital.plus(statedCapitalPast(holding, share)));
                claims.add(share);
                claimsCapital = claimsCapital.plus(capital);
            }
            // The rest: the residual shares, or with none (payoutShare 0) its shares of no claim and no part of the
            // remaining property (voting shares, say), as their cost, value, dividends or capital show (a stated
            // capital account past a paid-up capital ground to nil among it); else no shares, so no class redeemed.
            Money restCapital = paidUpCapital.minus(claimsCapital).atLeastZero();
            Money restPast = statedCapitalPast(holding, null);
            if (holding.getPayoutRatio().isPositive() || holds(classes.getLast(), restCapital) || !restPast.isZero()) {
                paidUpCapitals.add(restCapital);
                statedCapitals.add(restCapital.plus(restPast));
                claims.add(null);
            } else {
                classes = classes.subList(0, claims.size());
            }
        }
        return OnTheDay.builder()
                .value(value)
                .classes(classes)
                .paidUpCapitals(paidUpCapitals)
                .statedCapitals(statedCapitals)
                .claims(claims)
                .build();
    }

    /** Whether a holding's rest has any figure of a share: a value, a cost (its gain), a payment, a dividend, capital. */
    private static boolean holds(ClassPart rest, Money paidUpCapital) {
        return !rest.value().isZero()
                || !rest.gain().isZero()
                || !rest.dividends().fundsDistributed().isZero()
                || !rest.capitalReceivedByTheEstate().isZero()
                || !rest.taxableReceivedByTheEstate().isZero()
                || !paidUpCapital.isZero();
    }

    /** The holding's shares' paid-up capital: given (or its classes', classed), else the corporation's by its part. */
    private Money paidUpCapital(Holding holding) {
        return holding.findSharesPaidUpCapital()
                .orElseGet(() -> paidUpCapitalOfEveryClass(year(holding.getCorporationId()))
                        .times(holding.getPayoutRatio()));
    }

    /**
     * What the stated capital in respect of the holding's shares of {@code claim}'s class (null: its other shares) is
     * past their paid-up capital. The corporations statute deducts on a purchase each class's account by the shares
     * purchased over the class's issued shares (its corporations statute), and a class's paid-up capital is its shares' alike
     * (s. 89(1) "paid-up capital" (a)), so the shares' stated capital is their part of the account, at the cent as the
     * statute writes it, and this is that less their part of the paid-up capital (worked as the classed request works
     * it): nil where the account is the paid-up capital. Their part of a class: of a fixed claim's its share of the
     * claim (its holders' shares of the class over its issued, where the claim names it); of every other class, a
     * claim's the holding lists no share of among them, as their paid-up capital is, its holders' shares of it over
     * its issued; of the corporation's own account, with no classes, the holding's payout share.
     */
    private Money statedCapitalPast(Holding holding, @Nullable FixedClaimShare claim) {
        var windUp = year(holding.getCorporationId()).getWindUp();
        if (claim != null) {
            var shareClass = claimedClass(holding, claim);
            return windUp.getShareClasses().stream()
                    .filter(c -> shareClass.isPresent() && c.getId().equals(shareClass.get()))
                    .map(c -> pastPaidUp(c.statedCapitalAccount(), c.getPaidUpCapital(), claim.getShareRatio()))
                    .collect(Money.summing());
        }
        if (windUp.getShareClasses().isEmpty()) {
            return pastPaidUp(windUp.statedCapitalAccount(), windUp.getPaidUpCapital(), holding.getPayoutRatio());
        }
        var claimClasses = holding.getFixedClaimShares().stream()
                .flatMap(share -> claimedClass(holding, share).stream())
                .toList();
        var holders = holding.heldInTheWindUpBy();
        Money past = Money.ZERO;
        for (var k : windUp.getShareClasses()) {
            BigDecimal issued = windUp.issuedShares(k);
            BigDecimal held = ClassedFixedClaims.Validator.held(windUp, k.getId(), holders);
            if (!claimClasses.contains(k.getId()) && issued.signum() > 0 && held.signum() > 0) {
                past = past.plus(pastPaidUp(k.statedCapitalAccount(), k.getPaidUpCapital(), Ratio.of(held, issued)));
            }
        }
        return past;
    }

    /** The class a claim share's claim names, where it names one. */
    private Optional<ShareClassId> claimedClass(Holding holding, FixedClaimShare claim) {
        return context.request().getFixedClaims().stream()
                .filter(c -> c.getCorporationId().equals(holding.getCorporationId())
                        && c.getId().equals(claim.getClaimId()))
                .findFirst()
                .flatMap(SharesAtDeathCalculator.FixedClaim::findShareClassId);
    }

    /** Shares' {@code part} of a stated capital account past their part of the paid-up capital, each at the cent. */
    private static Money pastPaidUp(Money statedCapital, Money paidUpCapital, Ratio part) {
        return statedCapital.times(part).minus(paidUpCapital.times(part));
    }

    /** The corporation's paid-up capital: given as one, or by class. */
    private static Money paidUpCapitalOfEveryClass(CorporateTaxYear year) {
        var windUp = year.getWindUp();
        return windUp.getShareClasses().stream()
                .map(WindUpYear.ClassOfShares::getPaidUpCapital)
                .reduce(windUp.getPaidUpCapital(), Money::plus);
    }

    private static Money price(OnTheDay day, int k) {
        return day.classes().get(k).dividends().fundsDistributed();
    }

    /**
     * Each class's capital dividend: elected, the lesser of its dividend and the CDA the classes before it leave (s.
     * 83(2)(a)), the rest a separate taxable dividend (s. 184(3)); else none.
     */
    private static List<Money> capitalParts(List<Money> deemed, boolean elected, Money account) {
        var parts = new ArrayList<Money>();
        Money left = account.atLeastZero();
        for (Money dividend : deemed) {
            Money capital = elected ? dividend.min(left) : Money.ZERO;
            left = left.minus(capital);
            parts.add(capital);
        }
        return parts;
    }

    /**
     * Each class's eligible dividend: not elected, the designation shared over the classes' taxable dividends by them,
     * at the cent by the largest remainder; elected, none (s. 184(3)(c): the excess non-eligible).
     */
    private static List<Money> eligibleParts(List<Money> deemed, boolean elected, Money designated) {
        if (elected || !designated.isPositive()) {
            return deemed.stream().map(_ -> Money.ZERO).toList();
        }
        var figures = new LinkedHashMap<Integer, WorkingMoney>();
        for (int k = 0; k < deemed.size(); k++) {
            figures.put(k, deemed.get(k).toWorking());
        }
        var shared = designated.sharedAmongByFigures(figures);
        var parts = new ArrayList<Money>();
        for (int k = 0; k < deemed.size(); k++) {
            parts.add(getRequired(shared, k));
        }
        return parts;
    }

    /** What a class's redemption pays: the price, its proceeds, and its dividend's parts, non-eligible the rest. */
    private static WindUpPaidOut paid(Money price, Money proceeds, Money capital, Money eligible, Money dividend) {
        return WindUpPaidOut.builder()
                .capitalGain(Money.ZERO)
                .fundsDistributed(price)
                .paidUpCapitalReturned(proceeds)
                .capitalDividend(capital)
                .eligibleDividend(eligible)
                .nonEligibleDividend(dividend.minus(capital).minus(eligible))
                .dividendRefund(Money.ZERO)
                .build();
    }

    private static Money sum(List<ClassPart> parts, Function<WindUpPaidOut, Money> line) {
        return parts.stream().map(p -> line.apply(p.dividends())).collect(Money.summing());
    }

    /** The class of the holding's {@code k}th class on the day, where the corporation's year names it. */
    private @Nullable ShareClassId classOf(Holding holding, OnTheDay day, int k) {
        var claim = day.claims().get(k);
        if (claim != null) {
            return context.request().getFixedClaims().stream()
                    .filter(c -> c.getCorporationId().equals(holding.getCorporationId())
                            && c.getId().equals(claim.getClaimId()))
                    .findFirst()
                    .flatMap(SharesAtDeathCalculator.FixedClaim::findShareClassId)
                    .orElse(null);
        }
        if (day.classes().size() == 1 && !holding.getFixedClaimShares().isEmpty()) {
            return null;
        }
        var windUp = year(holding.getCorporationId()).getWindUp();
        var covered = restClasses(holding, windUp);
        if (!covered.isEmpty()) {
            return covered.size() == 1 ? covered.getFirst() : null;
        }
        var residual = windUp.getShareClasses().stream()
                .filter(c -> c.findRedemptionValue().isEmpty())
                .toList();
        return residual.size() == 1 ? residual.getFirst().getId() : null;
    }

    /**
     * The classes the holding's rest of its shares are of, where the wind-up lists its holders' shares by class: every
     * class they hold but those of the claims the holding lists a share of (a claim's class it lists none of is in the
     * rest, as its paid-up capital and stated capital are). Empty where the wind-up lists none of theirs.
     */
    private List<ShareClassId> restClasses(Holding holding, WindUpYear windUp) {
        var claimClasses = holding.getFixedClaimShares().stream()
                .flatMap(share -> claimedClass(holding, share).stream())
                .toList();
        var holders = holding.heldInTheWindUpBy();
        return windUp.getShareClasses().stream()
                .filter(k -> !claimClasses.contains(k.getId()))
                .filter(k -> ClassedFixedClaims.Validator.held(windUp, k.getId(), holders)
                                .signum()
                        > 0)
                .map(WindUpYear.ClassOfShares::getId)
                .toList();
    }

    /** The holding's {@code share} of its claim's redemption value. */
    private Money claimed(Holding holding, FixedClaimShare share) {
        return context.request().getFixedClaims().stream()
                .filter(c -> c.getCorporationId().equals(holding.getCorporationId())
                        && c.getId().equals(share.getClaimId()))
                .map(c -> c.findRedemptionValue().orElse(Money.ZERO).times(share.getShareRatio()))
                .findFirst()
                .orElse(Money.ZERO);
    }

    /** Every claim share of the holding's, its classes taken together. */
    private Money claimedWhole(Holding holding) {
        return holding.getFixedClaimShares().stream()
                .map(share -> claimed(holding, share))
                .collect(Money.summing());
    }

    /**
     * The corporation as its year in corporations closed, carrying on (its windUp its balance at the close, not a
     * wind-up), filed once a run: its CDA and GRIP then, its tax for the year, and its assets' realizable value.
     */
    Closed closed(CorporationId corporation) {
        return context.asking().redeemingYears.computeIfAbsent(corporation, this::closedYear);
    }

    /** The holding as the run's request has it, its classes' figures filled (DefaultSharesAtDeathCalculator.classed). */
    private Holding ofTheRun(Holding holding) {
        return context.request().getHoldings().stream()
                .filter(h -> h.getHolderId().equals(holding.getHolderId())
                        && h.getCorporationId().equals(holding.getCorporationId()))
                .findFirst()
                .orElse(holding);
    }

    private Closed closedYear(CorporationId corporation) {
        var year = year(corporation);
        var windUp = year.getWindUp();
        var carryingOn = year.withWindUp(null);
        var response = corporateTaxCalculator.calculate(CorporateTaxRequest.builder()
                .year(windUpYear)
                .corporations(
                        DefaultSharesAtDeathCalculator.withOutsideAssociates(context.request(), List.of(carryingOn)))
                .precedingYears(precedingYearsOf(corporation))
                .lawChanges(context.request().getLawChanges())
                .build());
        context.asking().tables = context.asking().tables.plus(response.engine().tablesUsed());
        var tax = getRequired(response.corporations(), corporation);
        Money policies = windUp.getLifeInsurancePolicies().stream()
                .map(WindUpYear.LifeInsurancePolicy::getCashSurrenderValue)
                .collect(Money.summing());
        Money shares = windUp.getSharesDistributed().stream()
                .map(s -> s.findFairMarketValue().orElse(s.getAdjustedCostBase()))
                .collect(Money.summing());
        Money unpaidTax = tax.netTax().minus(windUp.getTaxPaid());
        return Closed.builder()
                .tax(tax)
                .capitalDividendAccount(tax.cda().closing().atLeastZero())
                .gripRoom(tax.grip()
                        .closing()
                        .minus(tax.eligibleDividendsWithinGrip())
                        .atLeastZero())
                .netRealizableValue(windUp.getCash()
                        .plus(windUp.getInvestments())
                        .plus(policies)
                        .plus(shares)
                        .minus(unpaidTax))
                .statedCapital(year.getWindUp().statedCapitalOfAllClasses())
                .build();
    }

    /** The request's preceding years, each with the corporation's year alone, where it gives one. */
    private List<CorporateTaxRequest> precedingYearsOf(CorporationId corporation) {
        var preceding = new ArrayList<CorporateTaxRequest>();
        for (var request : context.request().getPrecedingYears()) {
            var own = request.getCorporations().stream()
                    .filter(c -> c.getId().equals(corporation))
                    .toList();
            if (!own.isEmpty()) {
                preceding.add(request.withCorporations(own));
            }
        }
        return preceding;
    }

    private CorporateTaxYear year(CorporationId corporation) {
        return context.request().getCorporations().stream()
                .filter(c -> c.getId().equals(corporation))
                .findFirst()
                .orElseThrow();
    }
}
