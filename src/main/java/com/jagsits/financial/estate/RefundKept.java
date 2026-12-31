package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Fraction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.DividendRefundLines;
import com.jagsits.financial.corporate.tax.DividendsAsReceived;
import com.jagsits.financial.corporate.tax.NotionalAccountYear;
import com.jagsits.financial.corporate.tax.PartIVTax;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Distribution;
import java.math.RoundingMode;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The dividend refund each corporation's wind-up keeps where its holders take their shares out different ways (s.
 * 129(1)(a): the corporation's refund is on all the taxable dividends it pays in the year, at most its RDTOH): the
 * refund its wind-up the way taken would have (the 50% solution's taxable dividends bring more) less what the taxable
 * dividends it does pay bring, those of every holder: each deceased's by its way, and the other holders' wind-up
 * dividends. A fixed claim (a class with a redemption value, a freeze's frozen value) is paid first, so what's kept
 * comes off the residual shares, by value. It's less of the taxable dividends the shares are paid
 * (non-eligible first, the corporation's choice: it designates what's eligible, s. 89(14)), which bring less of the
 * refund. A holder corporation's Part IV tax is its share of the refund on the taxable dividends the corporation does
 * pay (s. 186(1)(b)), not the wind-up's, or, not connected with it (s. 186(4)), 38 1/3% of those it receives (s.
 * 186(1)(a)), into its RDTOH (s. 129(4)), and the eligible dividends it does receive are what
 * its GRIP takes in (s. 89(1) "general rate income pool" E), as the capital dividends it does receive are what its CDA
 * takes in (s. 89(1) "capital dividend account" (b)), so its own eligible dividends are designated within what
 * that leaves (s. 89(14)), the rest non-eligible. What's cut off its dividends and what its Part IV changes come off
 * what it pays its own holders; where they leave it more than its wind-up paid, that goes to its residual shares as
 * more dividends (a capital dividend within its CDA, eligible within its GRIP, else non-eligible), which bring more of
 * its refund. So a corporation is worked out before those holding it. Given eligible dividends past its GRIP, what
 * its s. 185.1(2) election doesn't make a separate taxable dividend, bring it Part III.1 tax (s. 185.1(1)(a)), its own
 * debt, paid before what it distributes, so kept off the shares as the refund is.
 */
@RequiredArgsConstructor
final class RefundKept {

    /**
     * Enough rounds for the refund kept to settle exactly, no holder's part moving a cent; each round closes most of
     * the gap.
     */
    static final int ROUNDS = 100;

    /** The request's year, the one each corporation's taxation year as asked ends in. */
    private final Year year;

    /** Each corporation's year ending with its wind-up. */
    private final Map<CorporationId, CorporateTax> wound;

    /** Each corporation's year as asked: the dividends it paid and received earlier in it, before its wind-up. */
    private final Map<CorporationId, CorporateTaxYear> years;

    /** The rounds it settles in: {@link #ROUNDS}, or fewer where a test stops it short. */
    private final int rounds;

    /**
     * One holder's shares of one corporation, the way they're taken out.
     *
     * @param holderCorporationId the corporation holding them, if one of the request's
     * @param paid                what the wind-up pays them the way taken, before the refund kept
     * @param residual            what of their value is on the residual shares
     * @param residualShare       their part of the residual shares, what's paid more is shared by where those have no
     *                            value
     * @param given               whether paid is as the request gives it, its designations the corporation's made
     */
    @Builder(toBuilder = true)
    record Payee(
            CorporationId corporationId,
            @Nullable CorporationId holderCorporationId,
            Distribution paid,
            Money residual,
            Ratio residualShare,
            boolean given) {

        Payee {
            requireNonNull(corporationId);
            requireNonNull(paid);
            requireNonNull(residual);
            requireNonNull(residualShare);
        }
    }

    /**
     * What a holding is paid once the corporations' refunds and Part IV settle.
     *
     * @param off       what comes off what its wind-up would pay it, the refund kept and its part of the Part III.1
     *                  tax; negative, what's paid more
     * @param partIII1  of off, its part of the corporation's Part III.1 tax (s. 185.1(1)(a)), by its part of off
     * @param pastMeans of off, its part of what the shares were to be paid past what the corporation can pay (its
     *                  assets and the refund on the taxable dividends it does pay, s. 129(1)(a)): not paid, and no
     *                  refund; by its part of off, within what its Part III.1 tax leaves of it, so off less both, its
     *                  refund forgone, is never less than nil
     * @param dividends its dividends the way it's taken out
     */
    @Builder(toBuilder = true)
    record Paid(Money off, Money partIII1, Money pastMeans, Distribution dividends) {

        Paid {
            requireNonNull(off);
            requireNonNull(partIII1);
            requireNonNull(pastMeans);
            requireNonNull(dividends);
        }
    }

    /**
     * Each payee's part, in the order given, and the warnings of a corporation's refund kept that didn't settle.
     *
     * @param paid     each payee's part
     * @param warnings each corporation whose rounds ran out, and the 2-cycle rule left none, its own
     */
    @Builder
    record Settlement(List<Paid> paid, List<Warning> warnings) {

        Settlement {
            paid = List.copyOf(paid);
            warnings = List.copyOf(warnings);
        }
    }

    /**
     * Each payee's part, in the order given.
     *
     * @param own   each corporation's wind-up the way taken, what it would pay its holders before the refund kept
     * @param order the corporations, payers before those holding them
     * @param limited the corporations whose wind-up is the 50% solution's, its capital dividend limited for every
     *                share of the class: none more is paid (docs/model/shares-at-death.md)
     */
    Settlement settle(
            List<Payee> payees,
            Map<CorporationId, Distribution> own,
            List<CorporationId> order,
            Set<CorporationId> limited) {
        var ledger = new RefundKeptLedger(payees);
        for (var corporation : order) {
            var indices = new ArrayList<Integer>();
            for (int i = 0; i < payees.size(); i++) {
                if (payees.get(i).corporationId().equals(corporation)) {
                    indices.add(i);
                }
            }
            if (indices.isEmpty()) {
                continue;
            }
            var settler = CorporationRefundSettler.prepare(
                    CorporationRefundSettler.Target.builder()
                            .year(year)
                            .rounds(rounds)
                            .corporation(corporation)
                            .tax(getRequired(wound, corporation))
                            .corporationYear(getRequired(years, corporation))
                            .ownDistribution(getRequired(own, corporation))
                            .limited(limited.contains(corporation))
                            .build(),
                    CorporationRefundSettler.Changes.builder()
                            .passed(ledger.passed(corporation))
                            .partIV(ledger.partIVChange(corporation))
                            .grip(gripLineChange(corporation, ledger.gripChange(corporation), payees))
                            .capital(ledger.capitalChange(corporation))
                            .build(),
                    indices,
                    payees);
            if (settler.isNoOp()) {
                continue;
            }
            ledger.record(corporation, indices, payees, settler.settle(), this);
        }
        return ledger.toSettlement();
    }

    /** A payer's settled taxable dividends and dividend refund for the year, for Part IV on a connected holder. */
    @Builder(toBuilder = true)
    record PayerSettlement(Money taxable, Money eligiblePaid, DividendRefundLines refund) {

        PayerSettlement {
            requireNonNull(taxable);
            requireNonNull(eligiblePaid);
            requireNonNull(refund);
        }
    }

    /** Part IV change on {@code holder} from its settled wind-up dividends received from {@code corporation}. */
    Pools holderPartIVChange(
            CorporationId corporation, CorporationId holder, Received year, Received charged, PayerSettlement payer) {
        if (connected(corporation, holder)) {
            // s. 186(1)(b): the payer's refund for the year by the holder's part of its taxable dividends,
            // as Schedule 3's one row for the payer's year writes them (columns G, H, I, J, L and note 5,
            // in whole dollars).
            var partIV = connectedPartIV(year, payer.taxable(), payer.eligiblePaid(), payer.refund());
            return partIV.minus(partIVCharged(corporation, holder));
        }
        Fraction rate = getRequired(wound, holder).partIVTaxRate();
        return portfolioPartIV(year, rate).minus(portfolioPartIV(charged, rate));
    }

    /**
     * Whether {@code holder} is connected with {@code payer} (s. 186(4)), as its wind-up takes the payer among its
     * subsidiaries; one that doesn't name it, as connected.
     */
    private boolean connected(CorporationId payer, CorporationId holder) {
        var year = getRequired(years, holder);
        return year.findWindUp().stream()
                .flatMap(windUp -> windUp.getSubsidiaries().stream())
                .filter(s -> s.getCorporationId().equals(payer))
                .findFirst()
                // Listed by class on the payer's wind-up (no payout share), the shares that listing gives.
                .map(s -> connectedWith(s, year, payer))
                .orElse(true);
    }

    /**
     * Whether {@code year} is connected with the payer it winds up with (s. 186(4)): by the shares the payer's own wind-up
     * lists, each worth what it pays out, where it lists the holder by class and the entry gives no payout share; else
     * as the entry gives them.
     */
    private boolean connectedWith(Subsidiary s, CorporateTaxYear year, CorporationId payer) {
        var own = years.get(payer);
        var out = wound.get(payer);
        if (own == null || own.findWindUp().isEmpty() || out == null) {
            return s.connectedWith(year);
        }
        return s.connectedWith(year, own.findWindUp().get(), out.getWindUp().fundsDistributed());
    }

    /**
     * A connected payer's row of the holder's Schedule 3 as written (s. 186(1)(b), Schedule 3 columns G, H, I, J, L
     * and note 5): total Part IV as one whole-dollar product of the payer's whole-dollar refund, and the eligible
     * RDTOH part from the payer's eligible and additional non-eligible refunds by the eligible and other shares.
     */
    private static Pools connectedPartIV(
            Received received, Money taxablePaid, Money eligiblePaid, DividendRefundLines refund) {
        Money paidWritten = taxablePaid.roundedToDollar();
        if (!paidWritten.isPositive()) {
            return Pools.NONE;
        }
        Money taxable = received.taxable().roundedToDollar().min(paidWritten);
        Money eligible = received.eligible().roundedToDollar().min(taxable);
        Money eligiblePaidWritten = eligiblePaid.roundedToDollar().min(paidWritten);
        Money total = refund.total()
                .roundedToDollar()
                .proRata(taxable, paidWritten)
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money toEligible = perDollar(refund.eligible().roundedToDollar(), eligible, eligiblePaidWritten)
                .plus(perDollar(
                        refund.additionalNonEligible().roundedToDollar(),
                        taxable.minus(eligible),
                        paidWritten.minus(eligiblePaidWritten)))
                .min(total.toWorking())
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        return Pools.builder()
                .eligible(toEligible)
                .nonEligible(total.minus(toEligible))
                .build();
    }

    /** {@code refund} × {@code received} ÷ {@code paid}, one product, nil where the payer paid none. */
    private static WorkingMoney perDollar(Money refund, Money received, Money paid) {
        return paid.isPositive() ? refund.proRata(received, paid) : WorkingMoney.ZERO;
    }

    /** The taxable dividends {@code holder}'s wind-up took as received from {@code payer}'s, each payee's as paid. */
    static Received woundUpReceived(List<Payee> payees, CorporationId payer, CorporationId holder) {
        var received = Received.of(Money.ZERO, Money.ZERO);
        for (var payee : payees) {
            if (payee.corporationId().equals(payer) && holder.equals(payee.holderCorporationId())) {
                received = received.plus(Received.of(payee.paid()));
            }
        }
        return received;
    }

    /**
     * s. 186(1)(a): the Part IV tax on taxable dividends from a payer the holder isn't connected with, the eligible
     * ones' to its eligible RDTOH, the rest's to its non-eligible (s. 129(4)).
     */
    private static Pools portfolioPartIV(Received received, Fraction rate) {
        return Pools.builder()
                .eligible(received.eligible().times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .nonEligible(received.taxable()
                        .minus(received.eligible())
                        .times(rate)
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build();
    }

    /** A holder corporation's taxable dividends received from one payer, and the eligible ones among them. */
    @Builder(toBuilder = true)
    record Received(Money taxable, Money eligible) {

        static Received of(Money taxable, Money eligible) {
            return Received.builder().taxable(taxable).eligible(eligible).build();
        }

        static Received of(Distribution paid) {
            return of(paid.eligible().plus(paid.nonEligible()), paid.eligible());
        }

        Received plus(Received other) {
            return of(taxable.plus(other.taxable), eligible.plus(other.eligible));
        }
    }

    /**
     * What {@code change} in the eligible dividends {@code holder} receives adds to its GRIP at the year end, as T2
     * Schedule 53 writes it: the year's eligible dividends received in one total, in dollars (s. 89(1) "general rate
     * income pool" B; line 160 reads that line), so the line with the change less the line without it.
     */
    private Money gripLineChange(CorporationId holder, Money change, List<Payee> payees) {
        if (change.isZero()) {
            return Money.ZERO;
        }
        var holderYear = getRequired(years, holder);
        Money received = Money.ZERO;
        for (var dividend : holderYear.getDividendsReceived()) {
            var payer = dividend.getFromCorporationId();
            received = received.plus(DividendsAsReceived.of(
                            dividend,
                            holderYear,
                            year,
                            wound.get(payer),
                            withItsPayout(payer),
                            getRequired(wound, holder).partIVTaxRate())
                    .dividends()
                    .eligible());
        }
        for (var payer : payees.stream().map(Payee::corporationId).distinct().toList()) {
            received = received.plus(woundUpReceived(payees, payer, holder).eligible());
        }
        return received.plus(change).roundedToDollar().minus(received.roundedToDollar());
    }

    /**
     * The taxable dividends {@code holder} received from {@code payer} earlier in the year, before its wind-up, as its
     * return takes them: the payer's elections applied (s. 185.1(2)(c), s. 184(3)(d)), as in its Schedule 3's row.
     */
    Received receivedBefore(CorporationId payer, CorporationId holder) {
        var received = Dividends.NONE;
        var holderYear = getRequired(years, holder);
        for (var dividend : holderYear.getDividendsReceived()) {
            if (dividend.getFromCorporationId().equals(payer)
                    && dividend.findPayer().isEmpty()) {
                received = received.plus(DividendsAsReceived.of(
                                dividend,
                                holderYear,
                                year,
                                wound.get(payer),
                                withItsPayout(payer),
                                getRequired(wound, holder).partIVTaxRate())
                        .dividends());
            }
        }
        return Received.of(received.taxable(), received.eligible());
    }

    /** The payer's year as asked with what its wind-up pays its holders booked, as its return was worked on it. */
    private @Nullable CorporateTaxYear withItsPayout(CorporationId payer) {
        var asked = years.get(payer);
        var tax = wound.get(payer);
        if (asked == null || tax == null) {
            return asked;
        }
        var out = tax.getWindUp();
        return asked.withPaidOnWindingUp(Dividends.builder()
                .capital(out.capitalDividend())
                .eligible(out.eligibleDividend())
                .nonEligible(out.nonEligibleDividend())
                .build());
    }

    /**
     * What comes off each holder's dividends for {@code kept}: shared by the residual shares' value, up to it, the rest
     * off the fixed claims ({@code claims}, what each is paid past its residual shares), which are paid first only out
     * of what the corporation has (s. 129(1)(a): no refund it doesn't get); where it's negative, as much more to the
     * residual shares, by value, or where they have none by {@code shares}, each holder's part of them.
     */
    static List<Money> next(Money kept, List<Money> residuals, List<Money> claims, List<Ratio> shares) {
        Money residual = Money.sum(residuals);
        if (kept.isLessThan(Money.ZERO)) {
            var next = new ArrayList<Money>();
            (residual.isGreaterThan(Money.ZERO)
                            ? shared(kept.negate(), residuals)
                            : byExactShares(kept.negate(), shares))
                    .forEach(more -> next.add(more.negate()));
            return next;
        }
        Money onResidual = kept.min(residual);
        var next = shared(onResidual, residuals);
        Money onClaims = kept.minus(onResidual).min(Money.sum(claims));
        if (onClaims.isGreaterThan(Money.ZERO)) {
            var fromClaims = shared(onClaims, claims);
            for (int i = 0; i < next.size(); i++) {
                next.set(i, next.get(i).plus(fromClaims.get(i)));
            }
        }
        return next;
    }

    /**
     * s. 83(2): the CDA the wind-up's dividends can take, after what the capital dividends earlier in the year took of
     * it (what was past it never was a capital dividend).
     */
    static Money capitalDividendAccount(CorporateTax tax, Dividends before) {
        Money cdaTaken = before.capital().minus(tax.excessCapitalDividends());
        return tax.cda().opening().plus(tax.cda().additions()).minus(cdaTaken).atLeastZero();
    }

    /**
     * The dividend refund the wind-up year's RDTOH, changed by {@code change}, gives on all the taxable dividends paid
     * in the year (s. 129(1)(a)): non-eligible dividends' from the non-eligible RDTOH first.
     */
    static DividendRefundLines yearRefund(CorporateTax tax, Dividends before, List<Distribution> paid, Pools change) {
        Money eligibleRdtoh =
                available(tax.eligibleRdtoh()).plus(change.eligible()).atLeastZero();
        Money nonEligibleRdtoh =
                available(tax.nonEligibleRdtoh()).plus(change.nonEligible()).atLeastZero();
        Fraction rate = tax.dividendRefundRate();
        return DividendRefundLines.on(
                paid.stream().map(Distribution::eligible).reduce(before.eligible(), Money::plus),
                paid.stream().map(Distribution::nonEligible).reduce(before.nonEligible(), Money::plus),
                eligibleRdtoh,
                nonEligibleRdtoh,
                rate);
    }

    private static Money available(NotionalAccountYear rdtoh) {
        return rdtoh.opening().plus(rdtoh.additions());
    }

    /**
     * The Part IV tax a connected holder corporation's wind-up paid on its dividends from {@code payer} (s. 186(1)(b)), by the
     * RDTOH it went to (s. 129(4)): the payer's row of the holder's Schedule 3.
     */
    private Pools partIVCharged(CorporationId payer, CorporationId holder) {
        var row = receivedFrom(payer, holder);
        if (row == null) {
            return Pools.NONE;
        }
        return Pools.builder()
                .eligible(row.partIVToEligibleRdtoh())
                .nonEligible(row.partIVToNonEligibleRdtoh())
                .build();
    }

    private PartIVTax.@Nullable Connected receivedFrom(CorporationId payer, CorporationId holder) {
        return getRequired(wound, holder).partIV().connected().get(payer);
    }

    /**
     * {@code amount} shared by {@code weights} by the largest remainder (docs/model/conventions.md): none where no
     * weight is more than nil, an amount that nothing takes.
     */
    private static List<Money> shared(Money amount, List<Money> weights) {
        var byHolder = new LinkedHashMap<Integer, WorkingMoney>();
        for (int i = 0; i < weights.size(); i++) {
            byHolder.put(i, weights.get(i).toWorking());
        }
        if (!Money.sum(weights).isPositive()) {
            return new ArrayList<>(Collections.nCopies(weights.size(), Money.ZERO));
        }
        return new ArrayList<>(amount.sharedAmongByFigures(byHolder).values());
    }

    /**
     * {@code amount} shared by the holders' exact {@code shares} of the residual shares by the largest remainder: none
     * where no share is more than nil.
     */
    private static List<Money> byExactShares(Money amount, List<Ratio> shares) {
        var byHolder = new LinkedHashMap<Integer, Ratio>();
        for (int i = 0; i < shares.size(); i++) {
            byHolder.put(i, shares.get(i));
        }
        if (!shares.stream().reduce(Ratio.ZERO, Ratio::plus).isPositive()) {
            return new ArrayList<>(Collections.nCopies(shares.size(), Money.ZERO));
        }
        return new ArrayList<>(amount.sharedAmongByRatios(byHolder).values());
    }

    /** {@code amount} of the {@code allOff} taken off the holders' dividends, each holder's part by what's off its own. */
    static List<Money> sharedByOff(Money amount, Money allOff, List<Money> off) {
        return allOff.isPositive() ? shared(amount, off) : Collections.nCopies(off.size(), Money.ZERO);
    }

    /**
     * {@code amount}, what's past the corporation's means, taken off the holders' dividends by what's off each one's
     * own, at the cent by the largest remainder within what its {@code partIII1} leaves of its {@code off}
     * (docs/model/conventions.md, Splitting an amount at the cent: each part within what the split before it leaves, as
     * a dividend's kinds are), so what's left of each holder's off, its refund forgone, is never less than nil.
     */
    static List<Money> pastMeans(Money amount, Money allOff, List<Money> off, List<Money> partIII1) {
        if (!allOff.isPositive()) {
            return Collections.nCopies(off.size(), Money.ZERO);
        }
        var exact = new LinkedHashMap<Integer, WorkingMoney>();
        var left = new LinkedHashMap<Integer, Money>();
        for (int i = 0; i < off.size(); i++) {
            exact.put(i, amount.proRata(off.get(i), allOff));
            left.put(i, off.get(i).minus(partIII1.get(i)));
        }
        return List.copyOf(Money.atTheCentWithin(exact, left, null).values());
    }

    @Builder(toBuilder = true)
    record Pools(Money eligible, Money nonEligible) {

        static final Pools NONE =
                Pools.builder().eligible(Money.ZERO).nonEligible(Money.ZERO).build();

        Pools {
            requireNonNull(eligible);
            requireNonNull(nonEligible);
        }

        Money total() {
            return eligible.plus(nonEligible);
        }

        Pools plus(Pools other) {
            return toBuilder()
                    .eligible(eligible.plus(other.eligible))
                    .nonEligible(nonEligible.plus(other.nonEligible))
                    .build();
        }

        Pools minus(Pools other) {
            return toBuilder()
                    .eligible(eligible.minus(other.eligible))
                    .nonEligible(nonEligible.minus(other.nonEligible))
                    .build();
        }
    }

    /**
     * The holders' dividends as the corporation designates them, and what the year's s. 185.1(2) claim makes not
     * eligible of its dividends earlier in the year, past what its year without the holders' dividends made already.
     *
     * @param yearEligible the year's eligible dividends designated, the earlier ones' with the holders' (Schedule 55
     *                     line 150, before the claim)
     * @param claimed      the year's s. 185.1(2) claim on them all (line 180)
     */
    @Builder
    record Designated(List<Distribution> paid, Money yearEligible, Money claimed, Money earlierClaimed) {

        Designated {
            paid = List.copyOf(paid);
            requireNonNull(yearEligible);
            requireNonNull(claimed);
            requireNonNull(earlierClaimed);
        }

        /** {@code before}, its earlier dividends as taxable, with the claim on them made not eligible (s. 185.1(2)). */
        Dividends before(Dividends before) {
            return before.toBuilder()
                    .eligible(before.eligible().minus(earlierClaimed))
                    .nonEligible(before.nonEligible().plus(earlierClaimed))
                    .build();
        }
    }

    /**
     * What a corporation's dividends can be beyond those it does pay: capital dividends within the CDA (s. 83(2)) and
     * eligible within its GRIP (s. 89(14)), as the eligible and capital dividends it does receive leave them, each less
     * what its wind-up's dividends as paid take.
     *
     * @param elected         its s. 185.1(2) election for the year (T2 Schedule 55 line 180): of the eligible dividends
     *                        past the GRIP, a separate taxable dividend, not eligible ((b))
     * @param earlierEligible the eligible dividends it designated earlier in the year
     * @param earlierElected  what its year without the holders' dividends elected of those earlier ones, at the cent
     * @param earlierPartIII1Tax its year's Part III.1 tax without them (Schedule 55 line 190)
     * @param artificial      its year's designations made to raise its GRIP artificially (s. 89(1) "excessive eligible
     *                        dividend designation" (c)): every eligible dividend excessive
     */
    @Builder(toBuilder = true)
    record DividendPools(
            Money capital,
            Money grip,
            Money elected,
            Money earlierEligible,
            Money earlierElected,
            Money earlierPartIII1Tax,
            boolean artificial) {

        DividendPools {
            requireNonNull(capital);
            requireNonNull(grip);
            requireNonNull(elected);
            requireNonNull(earlierEligible);
            requireNonNull(earlierElected);
            requireNonNull(earlierPartIII1Tax);
        }

        /**
         * Whether {@code paid}'s eligible dividends pass the GRIP with some {@code given}, their designation the
         * corporation's: an excessive designation, elected separate (s. 185.1(2)) or taxed (s. 185.1(1)(a)); under (c),
         * whether they're other than the wind-up {@code own}'s, every one excessive ({@link #partIII1Tax}).
         */
        boolean givenPast(List<Distribution> paid, List<Boolean> given, Distribution own) {
            if (!given.contains(true)) {
                return false;
            }
            Money eligible = paid.stream().map(Distribution::eligible).collect(Money.summing());
            return artificial ? !eligible.equals(own.eligible()) : eligible.isGreaterThan(grip.atLeastZero());
        }

        /**
         * Each holder's dividends with {@code off} less (non-eligible first) or, where it's negative, as much more: in
         * the kinds the pools leave, shared by what each is paid more; then the eligible past the GRIP: those the
         * calculator designates, past it on their own, non-eligible (the corporation's choice, s. 89(14)); past it with
         * those {@code given}, designated already, an excessive designation of every holder's eligible dividends, what
         * the s. 185.1(2) election makes a separate taxable dividend, not eligible, each holder's part by their eligible
         * ((b), (c)), the rest eligible still (s. 89(1) "eligible dividend"), the corporation's Part III.1 tax on it
         * ({@link #partIII1Tax}).
         */
        Designated designated(List<Distribution> paid, List<Boolean> given, List<Money> off) {
            var parts = new ArrayList<Distribution>();
            Money extra = Money.ZERO;
            for (int i = 0; i < paid.size(); i++) {
                parts.add(less(paid.get(i), off.get(i)));
                extra = extra.plus(off.get(i).negate().atLeastZero());
            }
            if (extra.isGreaterThan(Money.ZERO)) {
                Money eligibleNow = parts.stream().map(Distribution::eligible).collect(Money.summing());
                Money capitalNow = parts.stream().map(Distribution::capital).collect(Money.summing());
                Money moreCapital = extra.min(capital.minus(capitalNow).atLeastZero());
                Money moreEligible =
                        extra.minus(moreCapital).min(grip.minus(eligibleNow).atLeastZero());
                Money moreNonEligible = extra.minus(moreCapital).minus(moreEligible);
                var more =
                        off.stream().map(Money::negate).map(Money::atLeastZero).toList();
                var capitals = shared(moreCapital, more);
                var eligibles = shared(moreEligible, more);
                var nonEligibles = shared(moreNonEligible, more);
                for (int i = 0; i < parts.size(); i++) {
                    if (more.get(i).isPositive()) {
                        var part = parts.get(i);
                        parts.set(
                                i,
                                part.toBuilder()
                                        .capital(part.capital().plus(capitals.get(i)))
                                        .eligible(part.eligible().plus(eligibles.get(i)))
                                        .nonEligible(part.nonEligible().plus(nonEligibles.get(i)))
                                        .build());
                    }
                }
            }
            // The calculator designates its own within the GRIP: past it, non-eligible (s. 89(14)).
            var calculators = new ArrayList<Boolean>();
            given.forEach(g -> calculators.add(!g));
            Money calculatorsEligible = eligibleOf(parts, calculators);
            redesignate(parts, calculators, calculatorsEligible.minus(grip.atLeastZero()));
            // Those given past it make an excessive designation on every eligible dividend of the year, the earlier
            // ones'
            // too: (A - B) × C/A each (s. 89(1) "excessive eligible dividend designation" (a)). Line 180 claims at most
            // their total, spread over them by their part of A, each claim within its own dividend's designation (s.
            // 185.1(2)(a)(ii); the corporate tax calculator's convention where no claim is given by dividend,
            // docs/model/corporate-tax.md), and each holder receives its part of the claim on its dividend as a
            // separate taxable dividend, not eligible ((b), (c)).
            var everyone = Collections.nCopies(parts.size(), true);
            Money eligible = eligibleOf(parts, everyone);
            Money year = earlierEligible.plus(eligible);
            Money excess = year.minus(grip.plus(earlierEligible).atLeastZero());
            Money claimed = excess.min(elected).atLeastZero();
            if (!year.isGreaterThan(Money.ZERO)) {
                return Designated.builder()
                        .paid(parts)
                        .yearEligible(year)
                        .claimed(Money.ZERO)
                        .earlierClaimed(Money.ZERO)
                        .build();
            }
            redesignate(
                    parts, everyone, claimed.proRata(eligible, year).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            return Designated.builder()
                    .paid(parts)
                    .yearEligible(year)
                    .claimed(claimed)
                    .earlierClaimed(claimed.proRata(earlierEligible, year)
                            .minus(earlierElected.toWorking())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .build();
        }

        private static Money eligibleOf(List<Distribution> parts, List<Boolean> which) {
            Money eligible = Money.ZERO;
            for (int i = 0; i < parts.size(); i++) {
                if (which.get(i)) {
                    eligible = eligible.plus(parts.get(i).eligible());
                }
            }
            return eligible;
        }

        /** {@code amount} of {@code which}'s eligible dividends made non-eligible, each's part by its eligible. */
        private static void redesignate(List<Distribution> parts, List<Boolean> which, Money amount) {
            if (!amount.isGreaterThan(Money.ZERO)) {
                return;
            }
            var weights = new ArrayList<Money>();
            for (int i = 0; i < parts.size(); i++) {
                weights.add(which.get(i) ? parts.get(i).eligible() : Money.ZERO);
            }
            var redesignated = shared(amount, weights);
            for (int i = 0; i < parts.size(); i++) {
                if (which.get(i)) {
                    var part = parts.get(i);
                    parts.set(
                            i,
                            part.toBuilder()
                                    .eligible(part.eligible().minus(redesignated.get(i)))
                                    .nonEligible(part.nonEligible().plus(redesignated.get(i)))
                                    .build());
                }
            }
        }

        /**
         * s. 185.1(1)(a): the Part III.1 tax on {@code designated}'s eligible dividends past the GRIP, what the election
         * leaves of the excessive designation (s. 89(1), (a)), those {@link #designated} redesignated already out of
         * them; at {@code rate}, the year's 20%. Line 190 is the year's, one amount on all its excess, as Schedule 55
         * writes it: line 150 the year's eligible dividends in one total, in dollars, less the GRIP (A), less the claim
         * (line 180, B), less what its return without them has. Under (c), every eligible dividend of the year is
         * excessive, at {@code artificialRate} (s. 185.1(1)(a) and (b), 30%), the year's designation taxed apart from
         * line 190, one tax for the year on line 710:
         * the year's with these dividends less the year's with the wind-up {@code own}, whose payout bears it already;
         * less where these are designated less eligible.
         */
        Money partIII1Tax(Designated designated, Distribution own, Rate rate, Rate artificialRate) {
            Money eligible =
                    designated.paid().stream().map(Distribution::eligible).collect(Money.summing());
            if (artificial) {
                return artificialDesignationTax(eligible, artificialRate)
                        .minus(artificialDesignationTax(own.eligible(), artificialRate));
            }
            Money excessive = designated
                    .yearEligible()
                    .roundedToDollar()
                    .minus(grip.plus(earlierEligible).atLeastZero())
                    .atLeastZero();
            return excessive
                    .minus(designated.claimed())
                    .atLeastZero()
                    .times(rate)
                    .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP)
                    .minus(earlierPartIII1Tax)
                    .atLeastZero();
        }

        /** s. 185.1(1)(a) and (b) on the year's eligible dividends, {@code eligible} with those paid earlier. */
        private Money artificialDesignationTax(Money eligible, Rate artificialRate) {
            return earlierEligible
                    .plus(eligible)
                    .times(artificialRate)
                    .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        }

        /**
         * What's paid with {@code off} less: off the taxable dividends (non-eligible first), then the capital dividend
         * (what the CDA keeps), then the paid-up capital returned; never below nil (the residual shares' value bounds
         * it).
         */
        private static Distribution less(Distribution dividends, Money off) {
            if (!off.isGreaterThan(Money.ZERO)) {
                return dividends;
            }
            Money left = off;
            Money fromNonEligible = left.min(dividends.nonEligible()).atLeastZero();
            left = left.minus(fromNonEligible);
            Money fromEligible = left.min(dividends.eligible()).atLeastZero();
            left = left.minus(fromEligible);
            Money fromCapital = left.min(dividends.capital()).atLeastZero();
            left = left.minus(fromCapital);
            Money fromPaidUpCapital = left.min(dividends.paidUpCapital()).atLeastZero();
            return dividends.toBuilder()
                    .nonEligible(dividends.nonEligible().minus(fromNonEligible))
                    .eligible(dividends.eligible().minus(fromEligible))
                    .capital(dividends.capital().minus(fromCapital))
                    .paidUpCapital(dividends.paidUpCapital().minus(fromPaidUpCapital))
                    .build();
        }
    }
}
