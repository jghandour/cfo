package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.ShareLoss;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NonCapitalLossPeriod;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Convergence.Measure;
import com.jagsits.financial.common.solver.FixedPoint;
import com.jagsits.financial.common.solver.Solved;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.common.validation.ValidationError;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Corporations winding up sell their investments (the gain joins the year's capital gains) and pay out what the
 * request elects ({@code windUp.fundsDistributed}, s. 84(2)(a)), which must be all they have left, the dividend refund
 * on what they pay (s. 129(1)(a)) included, on the year's tax unrounded (the T2's {@link CorporateTax#netTax} is to
 * the cent). Its capital dividend (s. 83(2)) and eligible designation (s. 89(14)) are as the request elects too.
 * Choosing a payout that is all it has is {@link ElectingCorporateTaxCalculator}'s, on {@link #undistributed}, and
 * its split on {@link #rooms}. A parent's part of a subsidiary's payout is its cash, the dividends in it received from
 * the subsidiary, connected with it or not (s. 186(4)).
 */
final class WindingUp {

    private static final int ROUNDS = 100;

    private WindingUp() {}

    @Builder(toBuilder = true)
    record Unpaid(CorporateTaxResponse response, Map<CorporationId, List<ReceivedOnWindingUp>> passed) {

        Unpaid {
            requireNonNull(response);
            passed = unmodifiableMap(new LinkedHashMap<>(passed));
        }
    }

    @Builder(toBuilder = true)
    private record SettledPayouts(
            CorporateTaxRequest filed,
            CorporateTaxResponse response,

            @SharedMutable("transient read-once parameter record")
            Map<CorporationId, WindUpPaidOut> paid,

            Convergence convergence) {

        SettledPayouts {
            requireNonNull(filed);
            requireNonNull(response);
            requireNonNull(paid);
            requireNonNull(convergence);
        }
    }

    @Builder(toBuilder = true)
    private record SettleContext(
            CorporateTaxRequest request,
            Function<CorporateTaxRequest, CorporateTaxResponse> yearCore,

            @SharedMutable("transient read-once parameter record")
            List<CorporateTaxYear> all,

            @SharedMutable("transient read-once parameter record")
            List<CorporateTaxYear> sold,

            @SharedMutable("transient read-once parameter record")
            Set<CorporationId> distributed,

            Rate smallHoldingThreshold) {

        SettleContext {
            requireNonNull(request);
            requireNonNull(yearCore);
            requireNonNull(all);
            requireNonNull(sold);
            requireNonNull(distributed);
            requireNonNull(smallHoldingThreshold);
        }
    }

    static CorporateTaxResponse settle(
            CorporateTaxRequest request,
            Function<CorporateTaxRequest, CorporateTaxResponse> yearCore,
            @Nullable BiFunction<CorporateTaxRequest, CorporateTaxResponse, CorporateTaxResponse> finalize,
            @Nullable Map<CorporateTaxRequest, Unpaid> unpaidCache,
            Ratio substantiallyAll,
            Rate smallHoldingThreshold) {
        var all = request.getCorporations();
        var ctx = SettleContext.builder()
                .request(request)
                .yearCore(yearCore)
                .all(all)
                .sold(all.stream().map(c -> investmentsSold(c, all)).toList())
                .distributed(distributed(all))
                .smallHoldingThreshold(smallHoldingThreshold)
                .build();
        var zeroPayout = zeroPayout(ctx, unpaidCache);
        var settled = settlePayouts(ctx, zeroPayout);
        var settledResponse =
                finalize == null ? settled.response() : finalize.apply(settled.filed(), settled.response());
        return withWoundUpResults(ctx, settled, settledResponse, finalize != null, substantiallyAll);
    }

    private static Unpaid zeroPayout(SettleContext ctx, @Nullable Map<CorporateTaxRequest, Unpaid> unpaidCache) {
        var request = ctx.request();
        var unpaidKey = unpaidCache == null ? null : unpaidKey(request);
        var cachedUnpaid = unpaidCache != null && unpaidKey != null ? unpaidCache.get(unpaidKey) : null;
        if (cachedUnpaid != null) {
            return cachedUnpaid;
        }
        Map<CorporationId, List<ReceivedOnWindingUp>> none = Map.of();
        var unpaid = ctx.yearCore()
                .apply(request.withCorporations(ctx.sold().stream()
                        .map(c -> withPayouts(
                                c, Map.of(), ctx.all(), none, request.getYear(), ctx.smallHoldingThreshold()))
                        .toList()));
        // The year with nothing paid out, what the subsidiaries wound up into their parents pass to them carried to
        // them (s. 87(2)(aa), (z.1)): their parents' year-end RDTOH, which refunds every taxable dividend of the
        // year, those paid before the wind-up too (s. 129(1)(a)), and their CDA from the day; a level of subsidiaries
        // each pass.
        for (int level = 0; level < ctx.distributed().size(); level++) {
            var passed = received(ctx.all(), ctx.distributed(), unpaid, request.getYear(), request.getLawChanges());
            unpaid = ctx.yearCore()
                    .apply(request.withCorporations(ctx.sold().stream()
                            .map(c -> withPayouts(
                                    c, Map.of(), ctx.all(), passed, request.getYear(), ctx.smallHoldingThreshold()))
                            .toList()));
        }
        var result = Unpaid.builder()
                .response(unpaid)
                .passed(received(ctx.all(), ctx.distributed(), unpaid, request.getYear(), request.getLawChanges()))
                .build();
        if (unpaidCache != null && unpaidKey != null) {
            unpaidCache.put(unpaidKey, result);
        }
        return result;
    }

    // Every payout and its split given, they're paid out on the year above and the year filed with them, nil ones
    // too: a winding-up that distributes nothing still cancels its holders' shares (s. 248(1) "disposition"
    // (b)(i)) for nil proceeds (s. 54 "proceeds of disposition" (j)), their loss on them. The first round
    // finds nothing changed, and files nothing. A round more is needed only where a subsidiary distributed to its
    // parent (s. 88(1)) has its own subsidiaries winding up: what it distributes is all it has after its tax, which
    // reads what they pay it (Part IV, s. 186(1)(b)) and its gain on their shares, so it moves once they're paid,
    // and its parent's gain on its shares with it (s. 88(1)(b)); a round a level.
    private static SettledPayouts settlePayouts(SettleContext ctx, Unpaid zeroPayout) {
        var passed = zeroPayout.passed();
        var paid = paidOut(ctx.sold(), ctx.distributed(), zeroPayout.response(), ctx.smallHoldingThreshold());
        var startRequest = ctx.request()
                .withCorporations(ctx.sold().stream()
                        .map(c -> withPayouts(
                                c, paid, ctx.all(), passed, ctx.request().getYear(), ctx.smallHoldingThreshold()))
                        .toList());
        var startResponse = ctx.yearCore().apply(startRequest);
        if (isSingleRound(ctx.all(), ctx.distributed())) {
            return SettledPayouts.builder()
                    .filed(startRequest)
                    .response(startResponse)
                    .paid(singleRoundPayouts(ctx.sold(), paid, startResponse))
                    .convergence(Convergence.builder()
                            .measure(Measure.NO_CHANGE)
                            .steps(1)
                            .limit(ROUNDS)
                            .missed(Money.ZERO)
                            .build())
                    .build();
        }
        var start = PaidOut.builder()
                .filed(startRequest)
                .response(startResponse)
                .paid(paid)
                .received(passed)
                .build();
        var settlement = new Settlement(
                ctx.request(), ctx.yearCore(), ctx.sold(), ctx.distributed(), ctx.smallHoldingThreshold());
        Function<PaidOut, FixedPoint.Round<PaidOut>> round = settlement::round;
        var settled = settlement.smallestExact(payableOfTwo(FixedPoint.exactly(start, ROUNDS, round), round));
        return SettledPayouts.builder()
                .filed(settled.value().filed())
                .response(settled.value().response())
                .paid(settled.value().paid())
                .convergence(settled.convergence())
                .build();
    }

    private static Map<CorporationId, WindUpPaidOut> singleRoundPayouts(
            List<CorporateTaxYear> sold, Map<CorporationId, WindUpPaidOut> paid, CorporateTaxResponse startResponse) {
        var updatedPaid = new LinkedHashMap<CorporationId, WindUpPaidOut>(paid.size());
        paid.forEach((id, out) -> {
            var c = CorporateTaxYear.get(sold, id);
            var tax = getRequired(startResponse.corporations(), id);
            Money refund = payoutsRefund(tax, c.getDividendsPaid(), dividends(out));
            updatedPaid.put(
                    id,
                    refund.equals(out.dividendRefund())
                            ? out
                            : out.toBuilder().dividendRefund(refund).build());
        });
        return updatedPaid;
    }

    private static CorporateTaxResponse withWoundUpResults(
            SettleContext ctx,
            SettledPayouts settled,
            CorporateTaxResponse settledResponse,
            boolean withTransfers,
            Ratio substantiallyAll) {
        var taxes = new LinkedHashMap<>(settledResponse.corporations());
        var year = ctx.request().getYear();
        var convergence = settled.convergence();
        if (!withTransfers) {
            settled.paid().forEach((id, out) -> taxes.put(id, withWindUpAndWarning(taxes, id, out, year, convergence)));
            return settledResponse.withCorporations(taxes);
        }
        var transferred = transferredUpTheChain(
                ctx.all(), ctx.distributed(), taxes, year, ctx.request().getLawChanges());
        settled.paid().forEach((id, out) -> {
            var withTransferred = out.parentId() == null
                    ? out
                    : out.toBuilder().transferredToParent(transferred.get(id)).build();
            taxes.put(id, withWindUpAndWarning(taxes, id, withTransferred, year, convergence));
        });
        var into = woundUpInto(
                ctx.all().stream().map(c -> withListedParts(c, settled.paid())).toList(),
                ctx.distributed(),
                transferred,
                taxes,
                year,
                substantiallyAll);
        into.forEach((id, subsidiaries) -> attachWoundUpSubsidiaries(ctx, taxes, id, subsidiaries));
        return settledResponse.withCorporations(taxes);
    }

    private static CorporateTax withWindUpAndWarning(
            Map<CorporationId, CorporateTax> taxes,
            CorporationId id,
            WindUpPaidOut windUp,
            Year year,
            Convergence convergence) {
        var tax = getRequired(taxes, id).withWindUp(windUp);
        if (convergence.settled()) {
            return tax;
        }
        var warnings = new ArrayList<>(tax.warnings());
        warnings.add(Solver.WIND_UP.notSettled(year, List.of(id), convergence));
        return tax.withWarnings(warnings);
    }

    private static void attachWoundUpSubsidiaries(
            SettleContext ctx,
            Map<CorporationId, CorporateTax> taxes,
            CorporationId id,
            Map<CorporationId, Opening.WoundUpSubsidiary> subsidiaries) {
        var parent = getRequired(taxes, id);
        var parentYear = CorporateTaxYear.get(ctx.all(), id);
        var year = ctx.request().getYear();
        var updatedReceived = parent.receivedOnWindingUp().stream()
                .map(r -> r.toBuilder()
                        .carriedForward(subsidiaries.getOrDefault(r.subsidiary(), r.carriedForward()))
                        .build())
                .toList();
        var seen = new HashSet<CorporationId>();
        var rows = new ArrayList<Opening.WoundUpSubsidiary>();
        // Keep receivedOnWindingUp's order (same as T2Return) so a subsidiary wound up earlier in the calendar
        // year stays in the same position as when re-run standalone.
        for (var r : updatedReceived) {
            seen.add(r.subsidiary());
            if (r.carriedForward() != null) {
                rows.add(r.carriedForward());
            }
        }
        subsidiaries.forEach((subId, row) -> {
            if (!seen.contains(subId)) {
                rows.add(row);
            }
        });
        taxes.put(
                id,
                parent.withWoundUpSubsidiaries(rows.stream()
                                .map(row -> withParentsRates(
                                        row,
                                        parentYear,
                                        parentYear.taxYear(year).end(),
                                        parent.capitalGainsInclusionRate(),
                                        inForce(ctx.request().getLawChanges(), parent.lawInclusionRate())))
                                .toList())
                        .withReceivedOnWindingUp(updatedReceived));
    }

    /**
     * Whether {@link #settle} settles in a single {@code yearCore} pass: no subsidiary distributes on the winding-up,
     * no winding-up has a parent, subsidiaries, corporate shareholders, in-kind share distributions, or a s. 184(3)
     * separate-dividend election, so every payout's dividend split is fixed from the request and only its dividend
     * refund reads the year's tax.
     */
    private static boolean isSingleRound(List<CorporateTaxYear> all, Set<CorporationId> distributed) {
        if (!distributed.isEmpty()) {
            return false;
        }
        for (int i = 0; i < all.size(); i++) {
            var windUp = all.get(i).findWindUp().orElse(null);
            if (windUp == null) {
                continue;
            }
            if (windUp.separateDividendElected()
                    || windUp.findParent().isPresent()
                    || !windUp.getSubsidiaries().isEmpty()
                    || !windUp.getShareholders().isEmpty()
                    || !windUp.getSharesDistributed().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Key for {@link Unpaid}: strips only fields {@code zeroPayout} never reads — the wind-up payout, dividend-split,
     * cash, paid-up capital (where no shares are distributed in kind: {@code paid} is empty so {@code
     * distributedSharesGain} and {@code has} are never called), and instalment elections ({@code yearCore} and {@code
     * received} never read instalments).
     */
    private static CorporateTaxRequest unpaidKey(CorporateTaxRequest request) {
        var corps = request.getCorporations();
        var normalized = new ArrayList<CorporateTaxYear>(corps.size());
        for (int i = 0; i < corps.size(); i++) {
            var c = corps.get(i);
            var w = c.findWindUp().orElse(null);
            var builder = c.toBuilder()
                    .instalments(null)
                    .instalmentOption(null)
                    .provincialInstalments(null)
                    .actualInstalments(null);
            if (w != null) {
                var wb = w.toBuilder()
                        .cash(Money.ZERO)
                        .fundsDistributed(null)
                        .capitalDividendElected(null)
                        .eligibleDividendDesignated(null)
                        .separateDividend(null);
                if (w.getSharesDistributed().isEmpty()) {
                    wb.paidUpCapital(Money.ZERO);
                }
                builder.windUp(wb.build());
            }
            normalized.add(builder.build());
        }
        return request.withCorporations(normalized);
    }

    /**
     * What each subsidiary's winding-up passes to its parent ({@link #transferredToParent}), with what its own
     * subsidiaries wound up into it in the year passed it: their losses are its own for its years in which their loss
     * years ended (s. 88(1.1)(c), (d), (1.2)), deductible in a year beginning after its winding-up commenced, so they
     * pass on with its own. A chain is validated to have no cycles.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    private static Map<CorporationId, WindUpPaidOut.TransferredToParent> transferredUpTheChain(
            List<CorporateTaxYear> all,
            Set<CorporationId> distributed,
            Map<CorporationId, CorporateTax> taxes,
            Year year,
            LawChanges law) {
        var chain = new TransferChain(all, distributed, taxes, year, law);
        for (var c : all) {
            chain.transferredOf(c);
        }
        return chain.done;
    }

    @RequiredArgsConstructor
    private static final class TransferChain {
        private final List<CorporateTaxYear> all;
        private final Set<CorporationId> distributed;
        private final Map<CorporationId, CorporateTax> taxes;
        private final Year year;
        private final LawChanges law;
        private final Map<CorporationId, WindUpPaidOut.TransferredToParent> done = new LinkedHashMap<>();

        private WindUpPaidOut.@Nullable TransferredToParent transferredOf(CorporateTaxYear subsidiary) {
            var known = done.get(subsidiary.getId());
            if (known != null
                    || subsidiary
                            .findWindUp()
                            .flatMap(ParentsOfTheWindUps::parent)
                            .isEmpty()) {
                return known;
            }
            var tax = getRequired(taxes, subsidiary.getId());
            var own = transferredToParent(
                    subsidiary, tax, assetsReceivedOnWindingUp(subsidiary, distributed, all), all, year, law);
            var losses = new ArrayList<>(own.nonCapitalLosses());
            WorkingMoney capitalLosses = own.capitalLosses().toWorking();
            var netCapitalLosses = new ArrayList<>(own.netCapitalLosses());
            for (var below : all) {
                if (receiptDay(below, subsidiary, year).isEmpty()) {
                    continue;
                }
                var its = transferredOf(below);
                if (its == null) {
                    continue;
                }
                // Those in its own year's Schedule 4 are in its own losses already (lines 105, 205).
                var inTheYear = inTheYear(below, subsidiary, its, year);
                its.nonCapitalLosses().forEach(loss -> {
                    var end = parentsLossYear(below.getId(), subsidiary, loss.lossYearEnd(), year);
                    if (!inTheYear.nonCapitalLosses().containsKey(vintage(subsidiary, end, year))) {
                        losses.add(loss.toBuilder().lossYearEnd(end).build());
                    }
                });
                var passedOn = notInTheYear(below.getId(), subsidiary, its.netCapitalLosses(), year);
                capitalLosses = capitalLosses.plus(inFull(subsidiary, tax, passedOn, year, law));
                netCapitalLosses.addAll(passedOn);
            }
            for (var e : subsidiary.getReceivedOnWindingUp()) {
                if (windingUpInRequest(e.subsidiary(), all)) {
                    continue;
                }
                // A subsidiary outside the request wound up into it: its losses passed it, less those its year deducts.
                e.transferred().nonCapitalLosses().forEach(loss -> {
                    var end = parentsLossYear(e.subsidiary(), subsidiary, loss.lossYearEnd(), year);
                    if (!e.nonCapitalLosses().containsKey(vintage(subsidiary, end, year))) {
                        losses.add(loss.toBuilder().lossYearEnd(end).build());
                    }
                });
                var passedOn =
                        notInTheYear(e.subsidiary(), subsidiary, e.transferred().netCapitalLosses(), year);
                capitalLosses = capitalLosses.plus(inFull(subsidiary, tax, passedOn, year, law));
                netCapitalLosses.addAll(passedOn);
            }
            var passed = own.toBuilder()
                    .nonCapitalLosses(losses)
                    .capitalLosses(capitalLosses
                            .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP)
                            .atLeastZero())
                    .netCapitalLosses(netCapitalLosses)
                    .build();
            done.put(subsidiary.getId(), passed);
            return passed;
        }
    }

    /**
     * Each parent's subsidiaries received in its year, as its next year opens with them: their GRIP addition (s.
     * 89(6)), their losses by its years in which their loss years ended (s. 88(1.1), (1.2)), on the distribution paths
     * their taxable income and business limit for their years ending in the calendar year its year ends (s.
     * 88(1)(e.9): "received an asset of the subsidiary on the winding-up"), and where all or substantially all of
     * their property is distributed to it in the year ({@link SubsidiaryDistributions}) the day and their first
     * instalment bases (Income Tax Regulations s. 5301(6)(c)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)(e.9)", name = "Winding-up")
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)", name = "Instalment base on a winding-up")
    private static Map<CorporationId, Map<CorporationId, Opening.WoundUpSubsidiary>> woundUpInto(
            List<CorporateTaxYear> all,
            Set<CorporationId> distributed,
            Map<CorporationId, WindUpPaidOut.TransferredToParent> transferred,
            Map<CorporationId, CorporateTax> taxes,
            Year year,
            Ratio substantiallyAll) {
        var into = new LinkedHashMap<CorporationId, Map<CorporationId, Opening.WoundUpSubsidiary>>();
        for (var subsidiary : all) {
            var passed = transferred.get(subsidiary.getId());
            var parentId = subsidiary.findWindUp().flatMap(ParentsOfTheWindUps::parent);
            if (passed == null || parentId.isEmpty()) {
                continue;
            }
            var inRequest =
                    all.stream().filter(c -> c.getId().equals(parentId.get())).findFirst();
            if (inRequest.isEmpty()
                    || receiptDay(subsidiary, inRequest.get(), year).isEmpty()) {
                continue;
            }
            // Itself wound up into its own parent in the year, it still carries them as its own carry-forwards (s.
            // 88(1.2), (1.1): "for any taxation year commencing after the commencement of the winding-up"), and they
            // pass on with its own at the next tier.
            var parent = inRequest.get();
            var its = getRequired(taxes, subsidiary.getId());
            boolean onTheWindingUp = assetsReceivedOnWindingUp(subsidiary, distributed, all)
                    && Year.from(subsidiary.taxYear(year).end())
                            .equals(Year.from(parent.taxYear(year).end()));
            var distribution = SubsidiaryDistributions.of(subsidiary, parent, year, substantiallyAll);
            var inTheYear = inTheYear(subsidiary, parent, passed, year);
            var losses = carriedLosses(subsidiary, parent, passed, inTheYear, year);
            var row = netCapitalLosses(
                    Opening.WoundUpSubsidiary.builder(),
                    notInTheYear(subsidiary.getId(), parent, passed.netCapitalLosses(), year));
            into.computeIfAbsent(parent.getId(), _ -> new LinkedHashMap<>())
                    .put(
                            subsidiary.getId(),
                            row.taxableIncome(onTheWindingUp ? its.taxableIncome() : Money.ZERO)
                                    .businessLimit(
                                            onTheWindingUp
                                                    ? its.smallBusinessDeduction()
                                                            .businessLimit()
                                                            .businessLimitAfterAssignment()
                                                    : Money.ZERO)
                                    .distributionDate(distribution
                                            .map(SubsidiaryPropertyDistributed::getDistributionDate)
                                            .orElse(null))
                                    .firstInstalmentBase(
                                            distribution.isPresent()
                                                    ? its.payments().federalBase()
                                                    : Money.ZERO)
                                    .provincialFirstInstalmentBase(
                                            distribution.isPresent()
                                                    ? its.payments().provincialBase()
                                                    : Money.ZERO)
                                    .province(subsidiary.getProvince())
                                    .gripAddition(passed.gripAddition())
                                    .windingUpCommenced(commenced(subsidiary, parent, year))
                                    .nonCapitalLosses(losses)
                                    .build());
        }
        return into;
    }

    /**
     * The row with the subsidiary's net capital losses the parent's next year opens with, by the last day of the
     * parent's year each is deemed of: the net capital loss itself, the subsidiary's, netted at its own loss year's
     * rate (s. 88(1.2): "any net capital loss of the subsidiary ... shall ... be deemed to be a net capital loss of the
     * parent"), merged by that year's last day. Their C is the parent's fraction for that year (s. 111(1.1)(a)), which
     * the parent's return names on the row ({@link T2Return}).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    private static Opening.WoundUpSubsidiary.WoundUpSubsidiaryBuilder netCapitalLosses(
            Opening.WoundUpSubsidiary.WoundUpSubsidiaryBuilder row,
            List<WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear> losses) {
        var balances = new LinkedHashMap<LocalDate, Money>();
        losses.forEach(loss -> balances.merge(loss.lossYearEnd(), loss.net(), Money::plus));
        return row.netCapitalLosses(balances).netCapitalLossInclusionRates(Map.of());
    }

    /**
     * A subsidiary's row as the parent's next year opens with it, each balance's C (s. 111(1.1)(a): "the fraction
     * required to be used under section 38 in respect of the taxpayer for the loss year", the taxpayer the parent and
     * the loss year its year the balance is deemed of) named where it isn't the one in force for that year: this year's
     * own ({@code yearsRate}), an earlier year's as its opening names it; a later year's is that year's own when it
     * comes ({@link T2Schedule4}'s balances of the year).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1.1)", name = "Net capital losses")
    static Opening.WoundUpSubsidiary withParentsRates(
            Opening.WoundUpSubsidiary row,
            CorporateTaxYear parent,
            LocalDate end,
            Rate yearsRate,
            Function<Year, Rate> inForce) {
        var rates = new LinkedHashMap<LocalDate, Rate>();
        row.getNetCapitalLosses().keySet().forEach(key -> {
            Rate named = key.equals(end)
                    ? yearsRate
                    : parent.getOpening()
                            .getNetCapitalLossInclusionRates()
                            .getOrDefault(
                                    key,
                                    parent.getNetCapitalLossCarriedBackInclusionRates()
                                            .get(key));
            if (named != null && !key.isAfter(end) && !named.equals(inForce.apply(Year.from(key)))) {
                rates.put(key, named);
            }
        });
        return row.withNetCapitalLossInclusionRates(Map.copyOf(rates));
    }

    /** The capital gains inclusion rate in force for a year: the law's, as a stress case changes it. */
    static Function<Year, Rate> inForce(LawChanges law, Rate lawRate) {
        return year -> law.capitalGainsInclusionRate(year, lawRate);
    }

    /**
     * Of the losses the subsidiary passes (with those its own subsidiaries passed it), those in the parent's Schedule 4
     * for its year of receipt: where the winding-up commenced before that year began, s. 88(1.1) and (1.2) make them
     * the parent's "for any taxation year commencing after the commencement of the winding-up", each for its year in
     * which the loss year ended (or, elected, the one before, (1.1)(f), (1.2)(d)), so those of its years before this
     * one are deductible in it (s. 111(1)(a), (b)), and one of this year itself is its loss of the year (transferred,
     * carried forward under the year's last day, and a non-capital one within Part IV's reach, s. 186(1)(c)). Each
     * net capital loss balance the subsidiary carries forward is the parent's for its year in which the balance's loss
     * year ended, keyed by that year's last day.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    private static InTheYear inTheYear(
            CorporateTaxYear subsidiary,
            CorporateTaxYear parent,
            WindUpPaidOut.@Nullable TransferredToParent passed,
            Year year) {
        if (passed == null) {
            return InTheYear.NONE;
        }
        var nonCapital = new LinkedHashMap<LocalDate, Money>();
        boolean elected = lossesToPrecedingYearElected(subsidiary.getId(), parent);
        var current = parent.taxYear(year);
        Money electedFromThisYear = Money.ZERO;
        for (var loss : passed.nonCapitalLosses()) {
            if (inTheYear(subsidiary.getId(), parent, loss.lossYearEnd(), year)) {
                var end = parentsLossYear(subsidiary.getId(), parent, loss.lossYearEnd(), year);
                nonCapital.merge(vintage(parent, end, year), loss.amount(), Money::plus);
                if (elected && current.contains(loss.lossYearEnd())) {
                    electedFromThisYear = electedFromThisYear.plus(loss.amount());
                }
            }
        }
        var capital = passed.netCapitalLosses().stream()
                .filter(loss -> inTheYear(subsidiary.getId(), parent, loss.lossYearEnd(), year))
                .map(loss -> asParents(subsidiary.getId(), parent, loss, year))
                .toList();
        return InTheYear.builder()
                .nonCapitalLosses(nonCapital)
                .electedFromThisYear(electedFromThisYear)
                .netCapitalLosses(capital)
                .build();
    }

    private static boolean lossesToPrecedingYearElected(CorporationId subsidiary, CorporateTaxYear parent) {
        return parent.getSubsidiaryDistributions().stream()
                .filter(d -> d.getCorporationId().equals(subsidiary))
                .anyMatch(SubsidiaryPropertyDistributed::lossesToPrecedingYearElected);
    }

    /**
     * Whether a loss of the subsidiary's loss year ending on {@code lossYearEnd} is in the parent's Schedule 4 for its
     * year: the winding-up commenced before the year began, and the loss year ended in it or before, so the parent's
     * year the loss is deemed its for (s. 88(1.1)(c), (d), (1.2)) is this one or an earlier one. One of a loss year
     * ending after this one, though elected this year's ((1.1)(f), (1.2)(d), "for the purpose of computing the
     * parent's taxable income" alone, never Part IV), goes on the next opening's row.
     */
    private static boolean inTheYear(
            CorporationId subsidiary, CorporateTaxYear parent, LocalDate lossYearEnd, Year year) {
        var taxYear = parent.taxYear(year);
        boolean commencedBefore = parent.getSubsidiaryDistributions().stream()
                .filter(d -> d.getCorporationId().equals(subsidiary))
                .anyMatch(d -> d.windingUpCommenced().isBefore(taxYear.start()));
        return commencedBefore && !lossYearEnd.isAfter(taxYear.end());
    }

    /** Of the subsidiary's net capital losses, those not in the parent's year, each as the parent's. */
    private static List<WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear> notInTheYear(
            CorporationId subsidiary,
            CorporateTaxYear parent,
            List<WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear> losses,
            Year year) {
        return losses.stream()
                .filter(loss -> !inTheYear(subsidiary, parent, loss.lossYearEnd(), year))
                .map(loss -> asParents(subsidiary, parent, loss, year))
                .toList();
    }

    /**
     * Line 205's part from the net capital losses its own subsidiaries passed it that it passes on: each its own net
     * capital loss for its year it is deemed of (s. 88(1.2): "deemed to be a net capital loss of the parent for its
     * taxation year in which the particular taxation year of the subsidiary ended"), so in full at its own fraction for
     * that year (s. 111(1.1)(a) C: "the fraction required to be used under section 38 in respect of the taxpayer for
     * the loss year"), as its own balances are, never the subsidiary's; unrounded, the line written once in dollars.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1.1)", name = "Net capital losses")
    private static WorkingMoney inFull(
            CorporateTaxYear c,
            CorporateTax tax,
            List<WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear> losses,
            Year year,
            LawChanges law) {
        LocalDate end = c.taxYear(year).end();
        return losses.stream()
                .map(loss -> loss.net().dividedBy(fractionOf(c, tax, loss.lossYearEnd(), end, law)))
                .collect(WorkingMoney.summing());
    }

    /**
     * Its fraction under s. 38 for its year ending on {@code key}: this year's own; an earlier year's as its opening,
     * a carry-back or an opening's subsidiary row named it (as its Schedule 4 reads them); else the one in force for
     * that year, as for a later year.
     */
    private static Rate fractionOf(CorporateTaxYear c, CorporateTax tax, LocalDate key, LocalDate end, LawChanges law) {
        if (key.equals(end)) {
            return tax.capitalGainsInclusionRate();
        }
        Rate named = c.getOpening().getNetCapitalLossInclusionRates().get(key);
        if (named == null) {
            named = c.getNetCapitalLossCarriedBackInclusionRates().get(key);
        }
        if (named == null) {
            named = c.getOpening().getWoundUpSubsidiaries().stream()
                    .map(row -> row.getNetCapitalLossInclusionRates().get(key))
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);
        }
        return named != null ? named : law.capitalGainsInclusionRate(Year.from(key), tax.lawInclusionRate());
    }

    /**
     * The subsidiary's net capital loss as the parent's: for its taxation year in which the subsidiary's loss year
     * ended (s. 88(1.2)), or, elected, the one before ((d)), keyed by that year's last day.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    private static WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear asParents(
            CorporationId subsidiary,
            CorporateTaxYear parent,
            WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear loss,
            Year year) {
        return loss.toBuilder()
                .lossYearEnd(vintage(parent, parentsLossYear(subsidiary, parent, loss.lossYearEnd(), year), year))
                .build();
    }

    /**
     * The losses in the parent's Schedule 4 for its year: those of its years before it and of the year itself.
     *
     * @param nonCapitalLosses by the parent's years' last days
     * @param netCapitalLosses each by the parent's year's last day it is the parent's for
     */
    @Builder
    private record InTheYear(
            Map<LocalDate, Money> nonCapitalLosses,
            Money electedFromThisYear,
            List<WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear> netCapitalLosses) {

        InTheYear {
            nonCapitalLosses = Maps.copyOf(nonCapitalLosses);
            requireNonNull(electedFromThisYear);
            netCapitalLosses = List.copyOf(netCapitalLosses);
        }

        static final InTheYear NONE = InTheYear.builder()
                .nonCapitalLosses(Map.of())
                .electedFromThisYear(Money.ZERO)
                .netCapitalLosses(List.of())
                .build();
    }

    /**
     * The day the subsidiary's winding-up commenced, as the next opening's row carries it (s. 88(1.1), (1.2)): its
     * subsidiaryDistributions entry's, else the day the parent receives its assets.
     */
    private static @Nullable LocalDate commenced(CorporateTaxYear subsidiary, CorporateTaxYear parent, Year year) {
        return parent.getSubsidiaryDistributions().stream()
                .filter(d -> d.getCorporationId().equals(subsidiary.getId()))
                .map(SubsidiaryPropertyDistributed::windingUpCommenced)
                .findFirst()
                .or(() -> receiptDay(subsidiary, parent, year))
                .orElse(null);
    }

    /**
     * The day the parent receives the subsidiary's assets on its winding-up under s. 88(1) (the parent's
     * subsidiaryDistributions entry's day where it gives one, else the end of the subsidiary's last year), where that
     * is in the parent's year; empty where the subsidiary doesn't wind up into it, or the day is past its year end.
     */
    private static Optional<LocalDate> receiptDay(CorporateTaxYear subsidiary, CorporateTaxYear parent, Year year) {
        if (!ParentsOfTheWindUps.windsUpInto(subsidiary, parent.getId())) {
            return Optional.empty();
        }
        LocalDate day = parent.getSubsidiaryDistributions().stream()
                .filter(d -> d.getCorporationId().equals(subsidiary.getId()))
                .map(SubsidiaryPropertyDistributed::getDistributionDate)
                .findFirst()
                .orElse(subsidiary.taxYear(year).end());
        return parent.taxYear(year).contains(day) ? Optional.of(day) : Optional.empty();
    }

    /**
     * The end of the parent's taxation year a loss of the subsidiary's loss year ending on the day is deemed its for:
     * the one in which the loss year ended (s. 88(1.1)(c), (d), (1.2)), a later one than this where the loss year ends
     * after this one does, or, where that year begins after the winding-up commenced and the parent so elects (its
     * subsidiaryDistributions entry), its immediately preceding year ((1.1)(f), (1.2)(d)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    private static LocalDate parentsLossYear(
            CorporationId subsidiary, CorporateTaxYear parent, LocalDate lossYearEnd, Year year) {
        var elected = parent.getSubsidiaryDistributions().stream()
                .filter(d -> d.getCorporationId().equals(subsidiary))
                .filter(SubsidiaryPropertyDistributed::lossesToPrecedingYearElected)
                .findFirst();
        var current = parent.taxYear(year);
        if (lossYearEnd.isAfter(current.end())) {
            // Its year in which the loss year ended is a later one; elected, the one immediately before it ((d)
            // applies as the later year begins after the winding-up commenced, in this one or before).
            return elected.isPresent()
                    ? yearBeforeLaterYear(parent, current.end(), lossYearEnd)
                    : laterYearsEnd(parent, current.end(), lossYearEnd);
        }
        var years = TaxationYears.of(parent, year);
        int back = years.back(lossYearEnd);
        LocalDate end = years.end(back);
        if (elected.isEmpty()) {
            return end;
        }
        LocalDate start = years.start(back);
        return start.isAfter(elected.get().windingUpCommenced()) ? start.minusDays(1) : end;
    }

    /**
     * The last day of the parent's taxation year after the one ending on {@code end} in which {@code day} falls: its
     * years after this one full years (s. 249(1)), as nothing the request gives says otherwise.
     */
    private static LocalDate laterYearsEnd(CorporateTaxYear parent, LocalDate end, LocalDate day) {
        LocalDate later = end;
        for (int years = 1; later.isBefore(day); years++) {
            later = parent.taxYearEndIn(Year.from(end).plusYears(years));
        }
        return later;
    }

    /**
     * The last day of the parent's taxation year immediately before its later one in which {@code day} falls ({@link
     * #laterYearsEnd}): this one where that is the next.
     */
    private static LocalDate yearBeforeLaterYear(CorporateTaxYear parent, LocalDate end, LocalDate day) {
        LocalDate before = end;
        LocalDate later = end;
        for (int years = 1; later.isBefore(day); years++) {
            before = later;
            later = parent.taxYearEndIn(Year.from(end).plusYears(years));
        }
        return before;
    }

    /**
     * The last day of its taxation year holding {@code end}: the key its losses of that year are kept under; a day
     * after this year's end, a later year's own (one {@link #parentsLossYear} gives).
     */
    private static LocalDate vintage(CorporateTaxYear c, LocalDate end, Year year) {
        return end.isAfter(c.taxYear(year).end())
                ? end
                : TaxationYears.of(c, year).endOfItsYear(end);
    }

    /**
     * Each wind-up's undistributed amount, signed: what it has after its tax and the dividend refund on what it pays,
     * less what it paid out (nil once its payout is all it has). A corporation distributing to its parent on the
     * winding-up pays out what it has, so has none.
     */
    static Map<CorporationId, Money> undistributed(CorporateTaxRequest request, CorporateTaxResponse response) {
        return undistributedOn(response.appliedTo(request), response);
    }

    private static Map<CorporationId, Money> undistributedOn(
            CorporateTaxRequest applied, CorporateTaxResponse response) {
        var all = applied.getCorporations();
        var distributed = distributed(all);
        var undistributed = new LinkedHashMap<CorporationId, Money>();
        for (var c : all) {
            if (c.findWindUp().isEmpty() || distributed.contains(c.getId())) {
                continue;
            }
            var windUp = c.getWindUp();
            var tax = getRequired(response.corporations(), c.getId());
            Money fromSubsidiaries = windUp.getSubsidiaries().stream()
                    .map(subsidiary -> value(
                            c.getId(),
                            subsidiary,
                            getRequired(response.corporations(), subsidiary.getCorporationId())
                                    .getWindUp(),
                            all))
                    .collect(Money.summing());
            undistributed.put(
                    c.getId(),
                    left(tax, windUp, fromSubsidiaries.plus(PoliciesOnTheWindingUp.distributed(c, all)))
                            .minus(tax.getWindUp().fundsDistributed()));
        }
        return undistributed;
    }

    /**
     * What each paying wind-up has after its tax short of nil: its debts on its winding-up it can't pay, nil where it
     * pays them. A wind-up's only debt is its cash below nil, one net figure with no creditors of its own: the
     * post-mortem pipeline's note, which NewCo repays before distributing anything, put there as NewCo's cash, or a
     * request's cash given below nil.
     */
    static Map<CorporationId, Money> shortOfItsDebts(CorporateTaxRequest request, CorporateTaxResponse response) {
        var applied = response.appliedTo(request);
        var all = applied.getCorporations();
        var distributed = distributed(all);
        var shortfalls = new LinkedHashMap<CorporationId, Money>();
        for (var c : all) {
            if (c.findWindUp().isEmpty() || distributed.contains(c.getId())) {
                continue;
            }
            var windUp = c.getWindUp();
            var tax = getRequired(response.corporations(), c.getId());
            Money fromSubsidiaries = windUp.getSubsidiaries().stream()
                    .map(subsidiary -> value(
                            c.getId(),
                            subsidiary,
                            getRequired(response.corporations(), subsidiary.getCorporationId())
                                    .getWindUp(),
                            all))
                    .collect(Money.summing());
            shortfalls.put(
                    c.getId(),
                    has(tax, windUp, fromSubsidiaries.plus(PoliciesOnTheWindingUp.distributed(c, all)))
                            .negate()
                            .atLeastZero());
        }
        return shortfalls;
    }

    /**
     * The split of each wind-up's deemed dividend the request leaves out where the year shows one: a capital dividend
     * elected (T2054 line 100) and an eligible designation (s. 89(14)) must be given once anything is a dividend.
     */
    static List<ValidationError> missing(CorporateTaxRequest request, CorporateTaxResponse response) {
        var errors = new ArrayList<ValidationError>();
        var all = ParentsOfTheWindUps.withListedHoldings(request.getCorporations());
        var paying = paying(all);
        for (int i = 0; i < all.size(); i++) {
            var c = all.get(i);
            if (!paying.contains(c.getId())) {
                continue;
            }
            var out = getRequired(response.corporations(), c.getId()).getWindUp();
            if (!out.fundsDistributed().minus(out.paidUpCapitalReturned()).isPositive()) {
                continue;
            }
            var windUp = c.getWindUp();
            if (windUp.findCapitalDividendElected().isEmpty()) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].windUp.capitalDividendElected",
                        "must be given where the wind-up pays a deemed dividend: the pure calculator chooses no"
                                + " election"));
            }
            if (windUp.findEligibleDividendDesignated().isEmpty()) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].windUp.eligibleDividendDesignated",
                        "must be given where the wind-up pays a deemed dividend: the pure calculator chooses no"
                                + " election"));
            }
            if (windUp.findCapitalDividendElected().isPresent()
                    && windUp.findSeparateDividend().isEmpty()) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].windUp.separateDividend",
                        "must be given with capitalDividendElected: the pure calculator chooses no election"));
            }
        }
        return errors;
    }

    static Map<CorporationId, WindingUpRooms> rooms(CorporateTaxRequest request, CorporateTaxResponse response) {
        var all = request.getCorporations();
        var rooms = new LinkedHashMap<CorporationId, WindingUpRooms>();
        for (var id : paying(all)) {
            var c = CorporateTaxYear.get(all, id);
            var tax = getRequired(response.corporations(), id);
            var out = tax.getWindUp();
            var before = c.getDividendsPaid();
            Money cdaTaken = before.capital().minus(excessBefore(tax));
            rooms.put(
                    id,
                    WindingUpRooms.builder()
                            .deemedDividend(out.fundsDistributed().minus(out.paidUpCapitalReturned()))
                            .capitalDividendAccount(tax.cda()
                                    .opening()
                                    .plus(tax.cda().additions())
                                    .minus(subsidiariesPaid(tax))
                                    .minus(cdaTaken)
                                    .atLeastZero())
                            .generalRateIncomePool(tax.grip()
                                    .closing()
                                    .minus(before.eligible())
                                    .atLeastZero())
                            .build());
        }
        return rooms;
    }

    /** What {@code fundsDistributed} paid out is past its shares' paid-up capital returned: its deemed dividend. */
    static Money deemedDividend(WindUpYear windUp, Money fundsDistributed) {
        return fundsDistributed.minus(
                fundsDistributed.min(WoundUpClasses.paidUpCapitalReturned(windUp, fundsDistributed)));
    }

    /**
     * A payout given that isn't all the corporation has, a capital dividend elected past the deemed dividend, and an
     * eligible designation given past the deemed dividend less the capital dividend: known only once the year is
     * worked. On a route tried rather than filed ({@link WindUpGroups}' search), the split given of each corporation
     * in {@code tried}, those the ways tried reach, is paid at most what the route's deemed dividend leaves, as {@link
     * #split} pays it, rather than refused past it; every other's is refused as filed.
     */
    static List<ValidationError> refused(
            CorporateTaxRequest request, CorporateTaxResponse response, Set<CorporationId> tried) {
        var applied = ParentsOfTheWindUps.withListedHoldings(response.appliedTo(request));
        var errors = new ArrayList<ValidationError>();
        var all = applied.getCorporations();
        var undistributed = undistributedOn(applied, response);
        for (int i = 0; i < all.size(); i++) {
            var c = all.get(i);
            var windUp = c.findWindUp();
            if (windUp.isEmpty()) {
                continue;
            }
            Money left = undistributed.getOrDefault(c.getId(), Money.ZERO);
            if (windUp.get().findFundsDistributed().isPresent() && !left.isZero()) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].windUp.fundsDistributed",
                        "must be all the corporation has after its tax and the dividend refund on what it pays: $"
                                + left.abs().toString() + (left.isPositive() ? " more" : " less")));
            }
            if (tried.contains(c.getId())) {
                continue;
            }
            var tax = getRequired(response.corporations(), c.getId());
            var out = tax.getWindUp();
            Money deemedDividend = out.fundsDistributed().minus(out.paidUpCapitalReturned());
            if (windUp.get()
                    .findCapitalDividendElected()
                    .filter(elected -> elected.isGreaterThan(deemedDividend))
                    .isPresent()) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].windUp.capitalDividendElected",
                        "must be at most the deemed dividend: $" + deemedDividend.toString()));
            }
            // The capital dividend elected on: s. 184(3)'s separate dividend is of it.
            Money designatable =
                    deemedDividend.minus(out.capitalDividend()).minus(tax.separateCapitalDividendOnWindingUp());
            if (windUp.get()
                    .findEligibleDividendDesignated()
                    .filter(designated -> designated.isGreaterThan(designatable))
                    .isPresent()) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].windUp.eligibleDividendDesignated",
                        "must be at most the deemed dividend less the capital dividend: $" + designatable.toString()));
            }
        }
        errors.addAll(bumpsPastTheMost(applied, response));
        errors.addAll(sharesBumpsPastTheMost(applied, response));
        errors.addAll(lossesAfterControlAcquired(applied, response));
        return errors;
    }

    /**
     * The capital dividends that became payable by the subsidiaries wound up into it in the year, which its account
     * takes off with its own (s. 87(2)(z.1)): its reductions less what its own capital dividends took.
     */
    private static Money subsidiariesPaid(CorporateTax tax) {
        return tax.cda()
                .reductions()
                .minus(tax.capitalDividendElections().stream()
                        .map(e -> e.dividend().minus(e.excess()))
                        .collect(Money.summing()));
    }

    /**
     * A bump designated past s. 88(1)(d)(iii), read on the payouts the year settled on: the excess of the parent's cost
     * base of the shares over the subsidiary's net cost amount and the dividends on them. (ii)'s limit, which the year
     * doesn't move, is {@link #bumpsPastTheirLimit}'s.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    private static List<ValidationError> bumpsPastTheMost(CorporateTaxRequest request, CorporateTaxResponse response) {
        var all = request.getCorporations();
        var paid = new LinkedHashMap<CorporationId, WindUpPaidOut>();
        response.corporations().forEach((id, tax) -> tax.findWindUp().ifPresent(out -> paid.put(id, out)));
        var errors = new ArrayList<ValidationError>();
        for (int i = 0; i < all.size(); i++) {
            var subsidiaries =
                    all.get(i).findWindUp().map(WindUpYear::getSubsidiaries).orElse(List.of());
            for (int k = 0; k < subsidiaries.size(); k++) {
                var subsidiary = subsidiaries.get(k);
                var out = paid.get(subsidiary.getCorporationId());
                var designated = subsidiary.findBumpDesignated();
                if (out == null || designated.isEmpty() || !bumpable(subsidiary)) {
                    continue;
                }
                Money most = bumpAmount(subsidiary, out, paid, all);
                if (designated.get().isGreaterThan(most)) {
                    errors.add(ValidationError.of(
                            "corporations[" + i + "].windUp.subsidiaries[" + k + "].bumpDesignated",
                            "must be at most what s. 88(1)(d)(iii) allows, the cost base of the shares over the"
                                    + " subsidiary's net cost amount and the dividends on them: $"
                                    + most.toString()));
                }
            }
        }
        return errors;
    }

    /**
     * A bump designated past s. 88(1)(d)(ii) on the investments, A − (B + C), which the request gives (refused before
     * the year is worked), or designated where nothing can be bumped: none of the subsidiary's capital property was
     * owned since its parent last acquired control of it, or the cost base of its shares isn't given; and one on shares
     * distributed in kind where nothing can be bumped (no parent, or no figures at control).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    static List<ValidationError> bumpsPastTheirLimit(CorporateTaxRequest request) {
        var all = ParentsOfTheWindUps.withListedHoldings(request.getCorporations());
        var errors = new ArrayList<ValidationError>();
        for (int i = 0; i < all.size(); i++) {
            var subsidiaries =
                    all.get(i).findWindUp().map(WindUpYear::getSubsidiaries).orElse(List.of());
            for (int k = 0; k < subsidiaries.size(); k++) {
                var subsidiary = subsidiaries.get(k);
                var designated = subsidiary.findBumpDesignated();
                var held = all.stream()
                        .filter(c -> c.getId().equals(subsidiary.getCorporationId()))
                        .findFirst();
                if (designated.isEmpty() || !designated.get().isPositive() || held.isEmpty()) {
                    continue;
                }
                String at = "corporations[" + i + "].windUp.subsidiaries[" + k + "].bumpDesignated";
                if (!bumpable(subsidiary)) {
                    errors.add(ValidationError.of(
                            at,
                            "must be nil: s. 88(1)(d) bumps only property distributed to the parent and owned since it"
                                    + " last acquired control (lastAcquiredControl and sharesAdjustedCostBase given)"));
                    continue;
                }
                Money limit = bumpLimit(subsidiary, held.get());
                if (designated.get().isGreaterThan(limit)) {
                    errors.add(ValidationError.of(
                            at,
                            "must be at most what s. 88(1)(d)(ii) allows, the investments' value when control was last"
                                    + " acquired less the greater of their cost amount then and now: $"
                                    + limit.toString()));
                }
            }
            var windUp = all.get(i).findWindUp();
            var distributed = windUp.map(WindUpYear::getSharesDistributed).orElse(List.of());
            boolean valueRead =
                    distributed.stream().anyMatch(d -> d.findFairMarketValue().isEmpty())
                            && !WoundUpClasses.of(windUp.orElseThrow()).parentHoldsAll();
            for (int k = 0; k < distributed.size(); k++) {
                var d = distributed.get(k);
                if (valueRead && d.findFairMarketValue().isEmpty()) {
                    errors.add(ValidationError.of(
                            "corporations[" + i + "].windUp.sharesDistributed[" + k + "].fairMarketValue",
                            "must be given unless the parent holds all the corporation's shares: a part not the"
                                    + " parent's passes at fair market value (s. 69(5)(a)), and with no parent their"
                                    + " value is among the funds distributed (s. 84(2))"));
                }
                if (d.findBumpDesignated().filter(Money::isPositive).isPresent() && !bumpable(windUp.get(), d)) {
                    errors.add(ValidationError.of(
                            "corporations[" + i + "].windUp.sharesDistributed[" + k + "].bumpDesignated",
                            "must be nil: s. 88(1)(d) bumps only property distributed to the parent and owned since it"
                                    + " last acquired control (a parent, and lastAcquiredControl given)"));
                }
            }
        }
        return errors;
    }

    /**
     * A non-capital or net capital loss passed to the parent of a subsidiary whose parent last acquired control of it:
     * s. 88(1.1)(e) and 111(5) restrict non-capital losses to the income of the business they came from, and s.
     * 88(1.2)(c) bars pre-acquisition-of-control net capital losses, neither of which is modelled
     * (docs/model/corporate-tax.md, Scope). Where s. 256(7)(a) deems no acquisition of control for s. 88(1.1) and
     * 88(1.2) even though s. 88(1)(d.3) deems it last acquired for the bump
     * ({@link Subsidiary#isControlNotAcquiredForLosses()}), neither restriction applies.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "111(5)",
            name = "Loss restriction event — certain losses and expenses")
    @Statute(act = Act.INCOME_TAX_ACT, section = "256(7)", name = "Acquiring control")
    private static List<ValidationError> lossesAfterControlAcquired(
            CorporateTaxRequest request, CorporateTaxResponse response) {
        var all = request.getCorporations();
        var errors = new ArrayList<ValidationError>();
        for (int i = 0; i < all.size(); i++) {
            var subsidiaries =
                    all.get(i).findWindUp().map(WindUpYear::getSubsidiaries).orElse(List.of());
            for (int k = 0; k < subsidiaries.size(); k++) {
                var subsidiary = subsidiaries.get(k);
                var passed = Optional.ofNullable(response.corporations().get(subsidiary.getCorporationId()))
                        .flatMap(CorporateTax::findWindUp)
                        .map(WindUpPaidOut::transferredToParent);
                if (subsidiary.findLastAcquiredControl().isPresent()
                        && !subsidiary.isControlNotAcquiredForLosses()
                        && passed.filter(t -> t.nonCapitalLosses().stream()
                                                .anyMatch(loss -> loss.amount().isPositive())
                                        || t.capitalLosses().isPositive()
                                        || t.netCapitalLosses().stream()
                                                .anyMatch(loss -> loss.amount().isPositive()))
                                .isPresent()) {
                    errors.add(ValidationError.of(
                            "corporations[" + i + "].windUp.subsidiaries[" + k + "].lastAcquiredControl",
                            "must be left out where the subsidiary passes non-capital or net capital losses to its"
                                    + " parent: s. 88(1.1)(e), 88(1.2)(c) and 111(5) aren't covered"));
                }
            }
        }
        return errors;
    }

    /**
     * Rounds run out alternating between two payouts, neither all the year at it leaves: the year's lines in dollars,
     * one turns a dollar between them (a share in kind's gain turning a cent with the split of the whole it's shared
     * from, line 401 a dollar with it), so the year at the smaller leaves the larger and the year at the larger the
     * smaller. Only the smaller can be paid (the larger is more than the year at it leaves), so the rounds settle on
     * it, the one where every payout is no more than what its year leaves; where neither is, they're as they ran out.
     */
    private static Solved<PaidOut> payableOfTwo(
            Solved<PaidOut> ranOut, Function<PaidOut, FixedPoint.Round<PaidOut>> round) {
        if (ranOut.convergence().settled()) {
            return ranOut;
        }
        var one = ranOut.value();
        var other = round.apply(one).value();
        var back = round.apply(other);
        if (!Measure.NO_CHANGE.settles(change(back.value().paid(), one.paid()))
                || !back.value().received().equals(one.received())) {
            return ranOut;
        }
        var settled = ranOut.convergence().toBuilder().missed(Money.ZERO).build();
        if (noMoreThanLeft(one.paid(), other.paid())) {
            return Solved.of(one, settled);
        }
        if (noMoreThanLeft(other.paid(), one.paid())) {
            return Solved.of(other, settled);
        }
        return ranOut;
    }

    /**
     * Payouts a dollar apart can each pay exactly what the year at them leaves (a share in kind's gain turning a cent
     * with the split of the whole it's shared from, line 401 a dollar with it); the law takes any of them, and the
     * convention takes the smallest (docs/model/corporate-tax.md, Conventions): each wind-up distributing to its parent
     * on the winding-up, in turn, pays a dollar less, up to {@link ElectingCorporateTaxCalculator#LARGER_TRIED}, while
     * the year at the lowered payouts leaves them exactly, what its subsidiaries pass to their parents unchanged.
     */
    @RequiredArgsConstructor
    private static final class Settlement {
        private final CorporateTaxRequest request;
        private final Function<CorporateTaxRequest, CorporateTaxResponse> year;
        private final List<CorporateTaxYear> sold;
        private final Set<CorporationId> distributed;
        private final Rate smallHoldingThreshold;

        /**
         * The smallest exact payouts from {@code settled}: each subsidiary distributing on the winding-up lowered by a
         * dollar as far as the year at the lowered payouts leaves them exactly, what its subsidiaries pass to their
         * parents unchanged.
         */
        Solved<PaidOut> smallestExact(Solved<PaidOut> settled) {
            if (!settled.convergence().settled()) {
                return settled;
            }
            var smallest = settled.value();
            for (var c : sold) {
                if (!distributed.contains(c.getId())) {
                    continue;
                }
                for (int dollars = 1; dollars <= ElectingCorporateTaxCalculator.LARGER_TRIED; dollars++) {
                    var lowered = lowered(smallest, c);
                    if (lowered == null) {
                        break;
                    }
                    smallest = lowered;
                }
            }
            return Solved.of(smallest, settled.convergence());
        }

        /**
         * {@code c}'s payout in {@code last} a dollar less, and the year filed with it, where the year at it leaves
         * every payout as it is and passes the same to the parents; else null.
         */
        private @Nullable PaidOut lowered(PaidOut last, CorporateTaxYear c) {
            var out = getRequired(last.paid(), c.getId());
            Money less = out.fundsDistributed().minus(Money.DOLLAR);
            if (less.isNegative()) {
                return null;
            }
            var windUp = c.getWindUp();
            var paid = new LinkedHashMap<>(last.paid());
            paid.put(
                    c.getId(),
                    distributedOut(
                            windUp,
                            out.capitalGain(),
                            less,
                            c.taxYear(last.response().year()).end(),
                            smallHoldingThreshold));
            var all = request.getCorporations();
            var filed = request.withCorporations(sold.stream()
                    .map(s -> withPayouts(s, paid, all, last.received(), request.getYear(), smallHoldingThreshold))
                    .toList());
            var response = year.apply(filed);
            var received = received(all, distributed, response, request.getYear(), request.getLawChanges());
            if (!Measure.NO_CHANGE.settles(change(paidOut(sold, distributed, response, smallHoldingThreshold), paid))
                    || !received.equals(last.received())) {
                return null;
            }
            return PaidOut.builder()
                    .filed(filed)
                    .response(response)
                    .paid(paid)
                    .received(received)
                    .build();
        }

        /**
         * A round: what each pays out on the last round's year, and what the subsidiaries wound up pass to their
         * parents on it, and the year again with them where they moved. A subsidiary distributing to its parent pays
         * nothing, but what it passes moves with what its own subsidiaries pay it (Part IV, s. 186(1)(b); its CDA, s.
         * 89(1)(b)).
         */
        FixedPoint.Round<PaidOut> round(PaidOut last) {
            var all = request.getCorporations();
            var paidOut = paidOut(sold, distributed, last.response(), smallHoldingThreshold);
            var received = received(all, distributed, last.response(), request.getYear(), request.getLawChanges());
            Money changed = change(paidOut, last.paid()).max(changeReceived(received, last.received()));
            // An entry received with nothing in it moves no figure, but the parent's return still records it (F45).
            boolean unchanged = Measure.NO_CHANGE.settles(changed) && received.equals(last.received());
            var filed = unchanged
                    ? last.filed()
                    : request.withCorporations(sold.stream()
                            .map(c -> withPayouts(c, paidOut, all, received, request.getYear(), smallHoldingThreshold))
                            .toList());
            var response = unchanged ? last.response() : year.apply(filed);
            return FixedPoint.Round.of(
                    PaidOut.builder()
                            .filed(filed)
                            .response(response)
                            .paid(paidOut)
                            .received(received)
                            .build(),
                    changed);
        }
    }

    /** Whether every payout in {@code paid} is no more than its year leaves, {@code left}. */
    private static boolean noMoreThanLeft(
            Map<CorporationId, WindUpPaidOut> paid, Map<CorporationId, WindUpPaidOut> left) {
        return paid.entrySet().stream()
                .noneMatch(e -> e.getValue()
                        .fundsDistributed()
                        .isGreaterThan(getRequired(left, e.getKey()).fundsDistributed()));
    }

    /**
     * What each parent of the request receives from its subsidiaries wound up into it under s. 88(1), on {@code
     * response}'s year: each one's figures on the day it receives the assets, the parent's subsidiaryDistributions
     * entry's day where it gives one, else the end of the subsidiary's last year; none where the day is past the
     * parent's year end (received in its next year).
     */
    private static Map<CorporationId, List<ReceivedOnWindingUp>> received(
            List<CorporateTaxYear> all,
            Set<CorporationId> distributed,
            CorporateTaxResponse response,
            Year year,
            LawChanges law) {
        boolean anyParent = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).findWindUp().flatMap(ParentsOfTheWindUps::parent).isPresent()) {
                anyParent = true;
                break;
            }
        }
        if (!anyParent) {
            return Map.of();
        }
        var received = new LinkedHashMap<CorporationId, List<ReceivedOnWindingUp>>();
        var chain = transferredUpTheChain(all, distributed, response.corporations(), year, law);
        for (var subsidiary : all) {
            var parentId = subsidiary.findWindUp().flatMap(ParentsOfTheWindUps::parent);
            var parent = parentId.flatMap(
                    id -> all.stream().filter(c -> c.getId().equals(id)).findFirst());
            var day = parent.flatMap(p -> receiptDay(subsidiary, p, year));
            if (day.isEmpty()) {
                continue;
            }
            var inTheYear = inTheYear(subsidiary, parent.get(), chain.get(subsidiary.getId()), year);
            boolean onTheWindingUp = assetsReceivedOnWindingUp(subsidiary, distributed, all);
            received.computeIfAbsent(parent.get().getId(), id -> new ArrayList<>())
                    .add(ReceivedOnWindingUp.builder()
                            .subsidiary(subsidiary.getId())
                            .day(day.get())
                            .transferred(transferredToParent(
                                    subsidiary,
                                    getRequired(response.corporations(), subsidiary.getId()),
                                    onTheWindingUp,
                                    all,
                                    year,
                                    law))
                            .capitalDividendsFromIt(Money.ZERO)
                            .onTheWindingUp(onTheWindingUp)
                            .nonCapitalLosses(inTheYear.nonCapitalLosses())
                            .electedFromThisYear(inTheYear.electedFromThisYear())
                            .netCapitalLosses(inTheYear.netCapitalLosses())
                            .build());
        }
        return received;
    }

    /**
     * The request with what each subsidiary outside it passes its parent (the parent's subsidiaryDistributions entry
     * giving its figures) received on the entry's day, where the parent doesn't have it already (a year as filed): its
     * losses of the parent's years before this one and of this one in its Schedule 4 where the winding-up commenced
     * before this year began (s. 88(1.1), (1.2)), the rest on the next opening's row with its GRIP addition (s. 89(6)),
     * (e.9)'s taxable income and business limit and Reg. 5301(6)'s bases, as {@link #woundUpInto} writes a request's
     * subsidiary's; none where the parent is itself wound up in the year (they pass on with its own).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)(e.2)", name = "Winding-up")
    static CorporateTaxRequest withOutsideReceived(CorporateTaxRequest request, Rate lawRate) {
        var all = request.getCorporations();
        if (all.stream()
                .flatMap(c -> c.getSubsidiaryDistributions().stream())
                .allMatch(d -> d.findTransferred().isEmpty())) {
            return request;
        }
        var corporations = new ArrayList<CorporateTaxYear>();
        for (var c : all) {
            var received = new ArrayList<>(c.getReceivedOnWindingUp());
            for (var d : c.getSubsidiaryDistributions()) {
                if (d.findTransferred().isPresent()
                        && received.stream().noneMatch(r -> r.subsidiary().equals(d.getCorporationId()))) {
                    received.add(outsideReceived(d, c, request.getYear(), inForce(request.getLawChanges(), lawRate)));
                }
            }
            corporations.add(c.withReceivedOnWindingUp(received));
        }
        return request.withCorporations(corporations);
    }

    static ReceivedOnWindingUp outsideReceived(
            SubsidiaryPropertyDistributed d, CorporateTaxYear parent, Year year, Function<Year, Rate> inForce) {
        var figures = d.findTransferred().orElseThrow();
        var inTheYear = new LinkedHashMap<LocalDate, Money>();
        var carried = new LinkedHashMap<LocalDate, Money>();
        var current = parent.taxYear(year);
        Money electedFromThisYear = Money.ZERO;
        for (var loss : figures.getNonCapitalLosses()) {
            var end = parentsLossYear(d.getCorporationId(), parent, loss.lossYearEnd(), year);
            boolean inYear = inTheYear(d.getCorporationId(), parent, loss.lossYearEnd(), year);
            (inYear ? inTheYear : carried).merge(vintage(parent, end, year), loss.amount(), Money::plus);
            if (inYear && d.lossesToPrecedingYearElected() && current.contains(loss.lossYearEnd())) {
                electedFromThisYear = electedFromThisYear.plus(loss.amount());
            }
        }
        // Its net capital losses as given, in full by its loss years, each netted at its own loss year's rate (s.
        // 88(1.2): "any net capital loss of the subsidiary"), the one its return names, else the one in force for it.
        var netCapitalLosses = figures.getCapitalLosses().stream()
                .map(loss -> loss.rated(inForce))
                .toList();
        Money capitalLosses = netCapitalLosses.stream()
                .map(WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear::amount)
                .collect(Money.summing());
        var capitalInTheYear = netCapitalLosses.stream()
                .filter(loss -> inTheYear(d.getCorporationId(), parent, loss.lossYearEnd(), year))
                .map(loss -> asParents(d.getCorporationId(), parent, loss, year))
                .toList();
        boolean onTheWindingUp = figures.isOnTheWindingUp();
        Money capitalDividendsFromIt = parent.getDividendsReceived().stream()
                .filter(div -> d.getCorporationId().equals(div.getFromCorporationId()))
                .map(div -> div.getDividends().capital())
                .collect(Money.summing());
        return ReceivedOnWindingUp.builder()
                .subsidiary(d.getCorporationId())
                .day(d.getDistributionDate())
                .transferred(WindUpPaidOut.TransferredToParent.builder()
                        .eligibleRdtoh(figures.getEligibleRdtoh())
                        .nonEligibleRdtoh(figures.getNonEligibleRdtoh())
                        .capitalGains(figures.getCapitalGains())
                        .capitalDividendsReceived(figures.getCapitalDividendsReceived())
                        .lifeInsurance(figures.getLifeInsurance())
                        .capitalDividendsPayable(figures.getCapitalDividendsPayable())
                        .gripAddition(figures.getGripAddition())
                        .nonCapitalLosses(figures.getNonCapitalLosses())
                        .capitalLosses(capitalLosses)
                        .netCapitalLosses(netCapitalLosses)
                        .build())
                .capitalDividendsFromIt(capitalDividendsFromIt)
                .onTheWindingUp(onTheWindingUp)
                .nonCapitalLosses(inTheYear)
                .electedFromThisYear(electedFromThisYear)
                .netCapitalLosses(capitalInTheYear)
                // Carried as its own though it is itself wound up into its own parent in the year: they pass on with
                // its own (s. 88(1.1), (1.2)).
                .carriedForward(netCapitalLosses(
                                Opening.WoundUpSubsidiary.builder(),
                                notInTheYear(d.getCorporationId(), parent, netCapitalLosses, year))
                        .taxableIncome(figures.getTaxableIncome())
                        .businessLimit(figures.getBusinessLimit())
                        .distributionDate(d.getDistributionDate())
                        .firstInstalmentBase(figures.getFirstInstalmentBase())
                        .provincialFirstInstalmentBase(figures.getProvincialFirstInstalmentBase())
                        .province(figures.findProvince().orElse(null))
                        .gripAddition(figures.getGripAddition())
                        .windingUpCommenced(d.windingUpCommenced())
                        .nonCapitalLosses(carried)
                        .build())
                .build();
    }

    private static boolean windingUpInRequest(CorporationId id, List<CorporateTaxYear> all) {
        return all.stream().anyMatch(c -> c.getId().equals(id) && c.findWindUp().isPresent());
    }

    /**
     * A year as filed (its subsidiaries' wind-ups gone, what they passed given on each parent) with what each passed
     * taken again from its return in this answer, where a subsidiary's return moved since it was filed (a rework of its
     * last year: s. 87(2)(z.1), (aa) pass its accounts as they now stand); empty where none moved.
     */
    static Optional<CorporateTaxRequest> receivedAsReturned(
            CorporateTaxRequest request, CorporateTaxResponse response) {
        var all = request.getCorporations();
        boolean moved = false;
        var corporations = new ArrayList<CorporateTaxYear>();
        for (var c : all) {
            var received = new ArrayList<ReceivedOnWindingUp>();
            for (var r : c.getReceivedOnWindingUp()) {
                var subsidiary = all.stream()
                        .filter(s -> s.getId().equals(r.subsidiary())
                                && s.taxYear(request.getYear()).contains(r.day()))
                        .findFirst();
                var now = subsidiary
                        .map(s -> asReturned(r, s, c, request, response))
                        .orElse(r);
                moved |= !now.equals(r);
                received.add(now);
            }
            corporations.add(c.withReceivedOnWindingUp(received));
        }
        return moved ? Optional.of(request.withCorporations(corporations)) : Optional.empty();
    }

    /**
     * The entry as the subsidiary's return in this answer stands: what it passes, the losses of the parent's years up
     * to this one in its year's Schedule 4, and its next opening's row worked again as {@link #woundUpInto} works it
     * (s. 88(1)(e.9)'s taxable income and business limit, Reg. 5301(6)'s bases, the GRIP addition, the losses less
     * those in the year).
     */
    private static ReceivedOnWindingUp asReturned(
            ReceivedOnWindingUp r,
            CorporateTaxYear subsidiary,
            CorporateTaxYear parent,
            CorporateTaxRequest request,
            CorporateTaxResponse response) {
        var all = request.getCorporations();
        Year year = request.getYear();
        var law = request.getLawChanges();
        var its = getRequired(response.corporations(), subsidiary.getId());
        var chain = passedAsReturned(subsidiary, r.onTheWindingUp(), all, response, year, law);
        var inTheYear = inTheYear(subsidiary, parent, chain, year);
        var was = r.carriedForward();
        Opening.WoundUpSubsidiary carriedForward = null;
        if (was != null) {
            boolean sameCalendarYear = r.onTheWindingUp()
                    && Year.from(subsidiary.taxYear(year).end())
                            .equals(Year.from(parent.taxYear(year).end()));
            boolean distributed = was.findDistributionDate().isPresent();
            boolean sameProvince = subsidiary.getProvince().equals(parent.getProvince());
            carriedForward = netCapitalLosses(
                            was.toBuilder(), notInTheYear(subsidiary.getId(), parent, chain.netCapitalLosses(), year))
                    .taxableIncome(sameCalendarYear ? its.taxableIncome() : Money.ZERO)
                    .businessLimit(
                            sameCalendarYear
                                    ? its.smallBusinessDeduction()
                                            .businessLimit()
                                            .businessLimitAfterAssignment()
                                    : Money.ZERO)
                    .firstInstalmentBase(
                            distributed && its.payments() != null
                                    ? its.payments().federalBase()
                                    : Money.ZERO)
                    .provincialFirstInstalmentBase(
                            distributed && sameProvince && its.payments() != null
                                    ? its.payments().provincialBase()
                                    : Money.ZERO)
                    .province(subsidiary.getProvince())
                    .gripAddition(chain.gripAddition())
                    .nonCapitalLosses(carriedLosses(subsidiary, parent, chain, inTheYear, year))
                    .build();
        }
        return r.toBuilder()
                .transferred(transferredToParent(subsidiary, its, r.onTheWindingUp(), all, year, law))
                .nonCapitalLosses(inTheYear.nonCapitalLosses())
                .electedFromThisYear(inTheYear.electedFromThisYear())
                .netCapitalLosses(inTheYear.netCapitalLosses())
                .carriedForward(carriedForward)
                .build();
    }

    /**
     * What a subsidiary of a year as filed passes as its return in this answer stands ({@link
     * TransferChain#transferredOf}'s): its
     * own, with what its own subsidiaries wound up into it in the year passed it (its received entries), less what of
     * theirs its year deducts, in its own losses already.
     */
    private static WindUpPaidOut.TransferredToParent passedAsReturned(
            CorporateTaxYear subsidiary,
            boolean onTheWindingUp,
            List<CorporateTaxYear> all,
            CorporateTaxResponse response,
            Year year,
            LawChanges law) {
        var tax = getRequired(response.corporations(), subsidiary.getId());
        var own = transferredToParent(subsidiary, tax, onTheWindingUp, all, year, law);
        if (subsidiary.getReceivedOnWindingUp().isEmpty()) {
            return own;
        }
        var losses = new ArrayList<>(own.nonCapitalLosses());
        WorkingMoney capitalLosses = own.capitalLosses().toWorking();
        var netCapitalLosses = new ArrayList<>(own.netCapitalLosses());
        for (var e : subsidiary.getReceivedOnWindingUp()) {
            var below = all.stream()
                    .filter(b ->
                            b.getId().equals(e.subsidiary()) && b.taxYear(year).contains(e.day()))
                    .findFirst();
            var its = below.map(b -> passedAsReturned(b, e.onTheWindingUp(), all, response, year, law))
                    .orElse(e.transferred());
            its.nonCapitalLosses().forEach(loss -> {
                var end = parentsLossYear(e.subsidiary(), subsidiary, loss.lossYearEnd(), year);
                if (!e.nonCapitalLosses().containsKey(vintage(subsidiary, end, year))) {
                    losses.add(loss.toBuilder().lossYearEnd(end).build());
                }
            });
            var passedOn = notInTheYear(e.subsidiary(), subsidiary, its.netCapitalLosses(), year);
            capitalLosses = capitalLosses.plus(inFull(subsidiary, tax, passedOn, year, law));
            netCapitalLosses.addAll(passedOn);
        }
        return own.toBuilder()
                .nonCapitalLosses(losses)
                .capitalLosses(capitalLosses
                        .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP)
                        .atLeastZero())
                .netCapitalLosses(netCapitalLosses)
                .build();
    }

    /** The losses passed by the parent's years in which their loss years ended, less those in its year. */
    private static Map<LocalDate, Money> carriedLosses(
            CorporateTaxYear subsidiary,
            CorporateTaxYear parent,
            WindUpPaidOut.TransferredToParent passed,
            InTheYear inTheYear,
            Year year) {
        var losses = new LinkedHashMap<LocalDate, Money>();
        passed.nonCapitalLosses()
                .forEach(loss -> losses.merge(
                        vintage(parent, parentsLossYear(subsidiary.getId(), parent, loss.lossYearEnd(), year), year),
                        loss.amount(),
                        Money::plus));
        // Those in the year are its own losses in its Schedule 4 already (lines 105, 205).
        losses.keySet().removeAll(inTheYear.nonCapitalLosses().keySet());
        return losses;
    }

    /** How far what the parents receive moved from the last round's: the accounts their year reads. */
    private static Money changeReceived(
            Map<CorporationId, List<ReceivedOnWindingUp>> received,
            Map<CorporationId, List<ReceivedOnWindingUp>> last) {
        Money changed = Money.ZERO;
        for (var e : received.entrySet()) {
            var before = last.getOrDefault(e.getKey(), List.of());
            for (int i = 0; i < e.getValue().size(); i++) {
                var now = e.getValue().get(i);
                var was = i < before.size() ? before.get(i) : null;
                changed = changed.max(changeAccounts(now.transferred(), was == null ? null : was.transferred()))
                        .max(changeLosses(now, was));
            }
        }
        return changed;
    }

    /**
     * How far the losses in the parent's year's Schedule 4 moved (s. 88(1.1), (1.2)): its taxable income reads them.
     */
    private static Money changeLosses(ReceivedOnWindingUp now, @Nullable ReceivedOnWindingUp was) {
        var years = new HashSet<>(now.nonCapitalLosses().keySet());
        Map<LocalDate, Money> before = was == null ? Map.of() : was.nonCapitalLosses();
        years.addAll(before.keySet());
        Money changed = now.capitalLosses()
                .minus(was == null ? Money.ZERO : was.capitalLosses())
                .abs();
        for (var y : years) {
            changed = changed.max(now.nonCapitalLosses()
                    .getOrDefault(y, Money.ZERO)
                    .minus(before.getOrDefault(y, Money.ZERO))
                    .abs());
        }
        return changed;
    }

    private static Money changeAccounts(
            WindUpPaidOut.TransferredToParent now, WindUpPaidOut.@Nullable TransferredToParent was) {
        if (was == null) {
            return Money.sum(List.of(
                    now.eligibleRdtoh().abs(),
                    now.nonEligibleRdtoh().abs(),
                    now.capitalGains().abs(),
                    now.capitalDividendsReceived().abs(),
                    now.lifeInsurance().abs(),
                    now.capitalDividendsPayable().abs()));
        }
        return List.of(
                        now.eligibleRdtoh().minus(was.eligibleRdtoh()),
                        now.nonEligibleRdtoh().minus(was.nonEligibleRdtoh()),
                        now.capitalGains().minus(was.capitalGains()),
                        now.capitalDividendsReceived().minus(was.capitalDividendsReceived()),
                        now.lifeInsurance().minus(was.lifeInsurance()),
                        now.capitalDividendsPayable().minus(was.capitalDividendsPayable()))
                .stream()
                .map(Money::abs)
                .reduce(Money.ZERO, Money::max);
    }

    private static Map<CorporationId, WindUpPaidOut> paidOut(
            List<CorporateTaxYear> sold,
            Set<CorporationId> distributed,
            CorporateTaxResponse response,
            Rate smallHoldingThreshold) {
        var paidOut = new LinkedHashMap<CorporationId, WindUpPaidOut>();
        var paying = Paying.builder()
                .all(sold)
                .response(response)
                .distributed(distributed)
                .smallHoldingThreshold(smallHoldingThreshold)
                .build();
        sold.forEach(c -> payOut(c, paying, paidOut));
        return paidOut;
    }

    /**
     * Whether its refund on {@code tried} paid out is more than the year's, its T2 lines written again on it (lines 460
     * and 465, CC to II, {@link DividendRefundLines#on}): a dollar more pays itself out only then. Nothing else on its
     * return moves with it: its RDTOH at the year end (lines 530 and 545) is worked from its income and the dividends
     * it received, not those it pays, which its subsidiaries' payouts, unchanged, fix; and the dollar more is a capital
     * dividend only within the CDA and an eligible one only within the GRIP (as the split it's given, a rule's within
     * {@link #rooms}), so none of it is a separate dividend that {@link CorporateTax#asTaxable} reads.
     *
     * @param c   with the split of {@code tried} given
     * @param tax its return on the payout {@code tried} is tried against
     */
    static boolean refundsMore(CorporateTaxYear c, CorporateTax tax, Money tried) {
        var windUp = c.getWindUp();
        var split = split(WoundUpClasses.of(windUp), windUp, tried);
        var paid = tax.asTaxable(c.getDividendsPaid().plus(split.dividends()));
        var refund = DividendRefundLines.on(
                paid.eligible(),
                paid.nonEligible(),
                tax.eligibleRdtohBeforeRefund(),
                tax.nonEligibleRdtohBeforeRefund(),
                tax.dividendRefundRate());
        return refund.total().isGreaterThan(tax.dividendRefund().total());
    }

    /**
     * The wind-ups whose payout is the directors' to choose (s. 84(2)(a)), subsidiaries before their parents: every one
     * but those distributing to their parent on the winding-up, which pay out a fixed figure.
     */
    static List<CorporationId> paying(List<CorporateTaxYear> all) {
        boolean anyWindUp = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).findWindUp().isPresent()) {
                anyWindUp = true;
                break;
            }
        }
        if (!anyWindUp) {
            return List.of();
        }
        var distributed = distributed(all);
        var ordered = new ArrayList<CorporationId>();
        for (int i = 0; i < all.size(); i++) {
            paying(all.get(i), all, distributed, ordered);
        }
        return ordered;
    }

    private static void paying(
            CorporateTaxYear c,
            List<CorporateTaxYear> all,
            Set<CorporationId> distributed,
            List<CorporationId> ordered) {
        if (c.findWindUp().isEmpty() || ordered.contains(c.getId())) {
            return;
        }
        c.getWindUp()
                .getSubsidiaries()
                .forEach(s -> paying(CorporateTaxYear.get(all, s.getCorporationId()), all, distributed, ordered));
        if (!distributed.contains(c.getId()) && !ordered.contains(c.getId())) {
            ordered.add(c.getId());
        }
    }

    @Builder(toBuilder = true)
    private record PaidOut(
            CorporateTaxRequest filed,
            CorporateTaxResponse response,
            Map<CorporationId, WindUpPaidOut> paid,
            Map<CorporationId, List<ReceivedOnWindingUp>> received) {

        PaidOut {
            requireNonNull(filed);
            requireNonNull(response);
            paid = unmodifiableMap(new LinkedHashMap<>(paid));
            received = unmodifiableMap(new LinkedHashMap<>(received));
        }
    }

    /**
     * How far a round's payouts moved from the last's: their dividends, and what they pay out and return as paid-up
     * capital, which a parent's gain on the shares reads (s. 54 "proceeds of disposition" (j), s. 88(1)(b)) even where
     * no dividend is paid.
     */
    private static Money change(Map<CorporationId, WindUpPaidOut> paid, Map<CorporationId, WindUpPaidOut> last) {
        return paid.entrySet().stream()
                .map(e -> {
                    var before = last.get(e.getKey());
                    var out = e.getValue();
                    Money dividends = change(dividends(out), before == null ? Dividends.NONE : dividends(before));
                    Money paidOut = out.fundsDistributed()
                            .minus(before == null ? Money.ZERO : before.fundsDistributed())
                            .abs();
                    Money returned = out.paidUpCapitalReturned()
                            .minus(before == null ? Money.ZERO : before.paidUpCapitalReturned())
                            .abs();
                    return dividends.max(paidOut).max(returned);
                })
                .reduce(Money.ZERO, Money::max);
    }

    /**
     * The subsidiaries that distribute to their parent on the winding-up (s. 88(1)), their property or what they sold
     * it for: no dividend (s. 88(1)(d.1)).
     */
    static Set<CorporationId> distributed(List<CorporateTaxYear> all) {
        var distributed = new HashSet<CorporationId>();
        for (var c : all) {
            var windUp = c.findWindUp().orElse(null);
            if (windUp == null) {
                continue;
            }
            if (windUp.isDistributedOnWindingUp()) {
                distributed.add(c.getId());
            }
            for (var subsidiary : windUp.getSubsidiaries()) {
                if (subsidiary.isPropertyDistributed()) {
                    distributed.add(subsidiary.getCorporationId());
                }
            }
        }
        return distributed;
    }

    /**
     * Whether the parent received an asset of {@code subsidiary} on the winding-up (ITA ss. 88(1)(e.2)(iv)-(v) /
     * 87(2)(aa)(i), 89(6)(a), 88(1)(e.9)): true when cash or property is distributed on the winding-up
     * ({@link #distributed}), or when shares ({@code sharesDistributed}) or life insurance policies pass in kind
     * beside a cash payout.
     */
    static boolean assetsReceivedOnWindingUp(
            CorporateTaxYear subsidiary, Set<CorporationId> distributed, List<CorporateTaxYear> all) {
        if (distributed.contains(subsidiary.getId())) {
            return true;
        }
        var windUp = subsidiary.findWindUp().orElse(null);
        if (windUp == null || ParentsOfTheWindUps.parent(windUp).isEmpty()) {
            return false;
        }
        return !windUp.getSharesDistributed().isEmpty()
                || (PoliciesOnTheWindingUp.passesToParent(subsidiary, all)
                        && PoliciesOnTheWindingUp.holdsAny(subsidiary, all));
    }

    /** Whether the subsidiary distributes to it on the winding-up, its property or what it sold it for. */
    private static boolean distributesOnWindingUp(Subsidiary subsidiary, List<CorporateTaxYear> all) {
        return subsidiary.isPropertyDistributed()
                || CorporateTaxYear.get(all, subsidiary.getCorporationId())
                        .getWindUp()
                        .isDistributedOnWindingUp();
    }

    /** Whether it distributes its property to its parent (s. 88(1)(a)), selling none. */
    private static boolean distributesProperty(CorporateTaxYear c, List<CorporateTaxYear> all) {
        var id = c.getId();
        for (var p : all) {
            var windUp = p.findWindUp().orElse(null);
            if (windUp == null) {
                continue;
            }
            for (var s : windUp.getSubsidiaries()) {
                if (s.isPropertyDistributed() && s.getCorporationId().equals(id)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * A parent's part of what its subsidiaries pay out, and what those wound up into it pass to it ({@code received}:
     * their RDTOH, s. 87(2)(aa), and CDA, s. 87(2)(z.1), as s. 88(1)(e.2) reads them; their GRIP is the parent's only
     * at the end of its next year, s. 89(6), and their losses only in its years beginning after the winding-up, s.
     * 88(1.1), (1.2)). Selling what they distribute to it, its gain is less the bumps on its cost of it.
     */
    private static CorporateTaxYear withPayouts(
            CorporateTaxYear sold,
            Map<CorporationId, WindUpPaidOut> paid,
            List<CorporateTaxYear> all,
            Map<CorporationId, List<ReceivedOnWindingUp>> received,
            Year year,
            Rate smallHoldingThreshold) {
        var own = paid.get(sold.getId());
        var c = withInKindSold(withListedParts(sold, paid), own, all);
        var withOwn = own == null
                ? c
                : c.withDividendsPaid(c.getDividendsPaid().plus(asElected(c, own)))
                        .withPaidOnWindingUp(asElected(c, own));
        var withPaid = withOwn.withDividendsReceived(withHoldersParts(c, paid, all))
                .withReceivedOnWindingUp(Stream.concat(
                                c.getReceivedOnWindingUp().stream()
                                        .filter(r -> !windingUpInRequest(r.subsidiary(), all)),
                                received.getOrDefault(c.getId(), List.of()).stream())
                        .toList());
        var windingUpWith = c.findWindUp().stream()
                .flatMap(w -> w.getSubsidiaries().stream())
                .map(Subsidiary::getCorporationId)
                .collect(Collectors.toSet());
        var cdaDays = new ArrayList<>(withPaid.getCapitalDividendAccountDays());
        var holderRows = new ArrayList<Money>();
        Money holderGains = Money.ZERO;
        Money holderOnTheStatements = Money.ZERO;
        for (var entry : paid.entrySet()) {
            var payer = entry.getKey();
            if (windingUpWith.contains(payer)) {
                continue;
            }
            for (var h : entry.getValue().shareholders()) {
                if (!h.corporationId().equals(c.getId())) {
                    continue;
                }
                Money gain = h.sharesGainOrLoss();
                Money inFull = gain.minus(h.findLessDividendsReceived().orElse(Money.ZERO));
                if (!gain.isZero() || !inFull.isZero()) {
                    holderGains = holderGains.plus(gain);
                    holderOnTheStatements = holderOnTheStatements.plus(inFull);
                    holderRows.add(gain);
                }
                if (h.capitalDividend().isPositive()) {
                    LocalDate payerEnd =
                            CorporateTaxYear.get(all, payer).taxYear(year).end();
                    if (c.taxYear(year).contains(payerEnd)) {
                        cdaDays.add(CdaDay.builder()
                                .date(payerEnd)
                                .capitalDividendsReceived(h.capitalDividend())
                                .build());
                    }
                }
            }
        }
        var windUp = c.findWindUp();
        if (windUp.isEmpty()) {
            var withReceived = withPaid.withCapitalDividendAccountDays(cdaDays)
                    .withReceivedOnWindingUp(
                            fromEach(withPaid.getReceivedOnWindingUp(), withPaid.getDividendsReceived()))
                    .withWindUpShareGains(List.copyOf(holderRows));
            return holderGains.isZero() && holderOnTheStatements.isZero()
                    ? withReceived
                    : withReceived.withCapitalGainsAdded(holderGains, holderOnTheStatements);
        }
        var rows = new ArrayList<>(investmentsSoldGains(c, paid, all));
        rows.addAll(holderRows);
        if (windUp.get().getSubsidiaries().isEmpty()) {
            var withReceived = withPaid.withCapitalDividendAccountDays(cdaDays)
                    .withReceivedOnWindingUp(
                            fromEach(withPaid.getReceivedOnWindingUp(), withPaid.getDividendsReceived()))
                    .withWindUpGains(List.copyOf(rows));
            return holderGains.isZero() && holderOnTheStatements.isZero()
                    ? withReceived
                    : withReceived.withCapitalGainsAdded(holderGains, holderOnTheStatements);
        }
        var dividendsReceived = new ArrayList<>(withPaid.getDividendsReceived());
        Money sharesGains =
                (distributesProperty(c, all) ? Money.ZERO : bumped(c, paid, all).negate()).plus(holderGains);
        // Its statements' gains on them: a loss in full, before s. 112(3)(b) took the dividends on the shares off it.
        Money onTheStatements =
                (distributesProperty(c, all) ? Money.ZERO : bumped(c, paid, all).negate()).plus(holderOnTheStatements);
        for (var subsidiary : windUp.get().getSubsidiaries()) {
            var out = paid.get(subsidiary.getCorporationId());
            if (distributesOnWindingUp(subsidiary, all)) {
                if (out != null) {
                    Money gain = distributedSharesGain(c.getId(), subsidiary, out, paid, all);
                    sharesGains = sharesGains.plus(gain);
                    onTheStatements = onTheStatements.plus(gain);
                    rows.add(gain);
                }
            } else if (out != null) {
                Money gain = sharesGain(c.getId(), subsidiary, out, all, year, smallHoldingThreshold);
                sharesGains = sharesGains.plus(gain);
                onTheStatements = onTheStatements.plus(sharesGainInFull(c.getId(), subsidiary, out, all, gain));
                rows.add(gain);
                var itsPart = part(c.getId(), subsidiary, out, all);
                var day = receivedOnItsWindingUp(c, subsidiary, itsPart, all, year);
                // Its dividends the winding-up's, none of them a separate taxable dividend another of the
                // subsidiary's dividends elected (s. 184(3)(d)(ii), s. 185.1(2)(c)).
                dividendsReceived.add(TaxableDividendReceived.builder()
                        .fromCorporationId(subsidiary.getCorporationId())
                        .payerShareholdings(subsidiary.sharesHeldBy(
                                c.getId(),
                                CorporateTaxYear.get(all, subsidiary.getCorporationId())
                                        .getWindUp(),
                                out.fundsDistributed()))
                        .dividends(dividends(itsPart))
                        .onWindingUp(true)
                        .build());
                day.ifPresent(cdaDays::add);
            }
        }
        var withReceived = withPaid.withDividendsReceived(dividendsReceived)
                .withCapitalDividendAccountDays(cdaDays)
                .withReceivedOnWindingUp(fromEach(withPaid.getReceivedOnWindingUp(), dividendsReceived))
                .withWindUpGains(List.copyOf(rows));
        if (sharesGains.isZero() && onTheStatements.isZero()) {
            return withReceived;
        }
        return withReceived.withCapitalGainsAdded(sharesGains, onTheStatements);
    }

    /**
     * The capital dividend it receives as a holder on its subsidiary's winding-up, on the day the subsidiary pays it
     * out, the end of its last year, where the holder's year has that day: in its account from then (s. 89(1) "capital
     * dividend account" (b), "received by the corporation in the period ... ending immediately before" the time), not
     * at its own year end.
     */
    private static Optional<CdaDay> receivedOnItsWindingUp(
            CorporateTaxYear holder,
            Subsidiary subsidiary,
            WindUpPaidOut itsPart,
            List<CorporateTaxYear> all,
            Year year) {
        if (!itsPart.capitalDividend().isPositive()) {
            return Optional.empty();
        }
        return all.stream()
                .filter(x -> x.getId().equals(subsidiary.getCorporationId()))
                .findFirst()
                .map(x -> x.taxYear(year).end())
                .filter(holder.taxYear(year)::contains)
                .map(day -> CdaDay.builder()
                        .date(day)
                        .capitalDividendsReceived(itsPart.capitalDividend())
                        .build());
    }

    /**
     * Its dividends received with its part of each payout it's deemed to receive as a holder of the payer's shares (s.
     * 84(2): "each person who held any of the issued shares at that time") where it doesn't wind up with the payer (a
     * parent winding up with it takes its part as its subsidiary's): a row of its own, with the payer's shareholdings
     * of its last row from the payer, the winding-up its last dividend (s. 186(4): connected "at that time"); none
     * given, a row without them.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    @Statute(act = Act.INCOME_TAX_ACT, section = "186(4)", name = "Connected corporations")
    private static List<TaxableDividendReceived> withHoldersParts(
            CorporateTaxYear c, Map<CorporationId, WindUpPaidOut> paid, List<CorporateTaxYear> all) {
        var own = c.getDividendsReceived();
        if (paid.isEmpty()) {
            return own;
        }
        Set<CorporationId> windingUpWith = Set.of();
        var windUp = c.findWindUp().orElse(null);
        if (windUp != null && !windUp.getSubsidiaries().isEmpty()) {
            var subs = windUp.getSubsidiaries();
            var ids = HashSet.<CorporationId>newHashSet(subs.size());
            for (int i = 0; i < subs.size(); i++) {
                ids.add(subs.get(i).getCorporationId());
            }
            windingUpWith = ids;
        }
        var rows = new ArrayList<TaxableDividendReceived>();
        var subsSet = windingUpWith;
        paid.forEach((payer, out) -> {
            if (subsSet.contains(payer)) {
                return;
            }
            out.shareholders().stream()
                    .filter(h -> h.corporationId().equals(c.getId()))
                    .map(h -> Dividends.builder()
                            .capital(h.capitalDividend())
                            .eligible(h.eligibleDividend())
                            .nonEligible(h.nonEligibleDividend())
                            .build())
                    .filter(d -> d.total().isPositive())
                    .forEach(d -> rows.add(TaxableDividendReceived.builder()
                            .fromCorporationId(payer)
                            .onWindingUp(true)
                            .payerShareholdings(own.stream()
                                    .filter(r -> r.getFromCorporationId().equals(payer))
                                    .reduce((first, second) -> second)
                                    .flatMap(TaxableDividendReceived::findPayerShareholdings)
                                    .orElseGet(() -> {
                                        var payerWindUp =
                                                CorporateTaxYear.get(all, payer).getWindUp();
                                        if (payerWindUp.listsByClass(c.getId())) {
                                            return WoundUpClasses.of(payerWindUp)
                                                    .forConnection(out.fundsDistributed());
                                        }
                                        if (payerWindUp.getShareClasses().isEmpty()
                                                && payerWindUp
                                                        .getOtherShareholders()
                                                        .isEmpty()
                                                && payerWindUp.getShareholders().stream()
                                                        .anyMatch(h -> h.getCorporationId()
                                                                .equals(c.getId()))) {
                                            return WoundUpClasses.equalShareholdings(payer, payerWindUp);
                                        }
                                        return null;
                                    }))
                            .dividends(d)
                            .build()));
        });
        if (rows.isEmpty()) {
            return own;
        }
        return Stream.concat(own.stream(), rows.stream()).toList();
    }

    /** Each with the capital dividends the parent received from that subsidiary in the year. */
    private static List<ReceivedOnWindingUp> fromEach(
            List<ReceivedOnWindingUp> received, List<TaxableDividendReceived> dividends) {
        if (received.isEmpty()) {
            return received;
        }
        var result = new ArrayList<ReceivedOnWindingUp>(received.size());
        for (int i = 0; i < received.size(); i++) {
            var r = received.get(i);
            Money capital = Money.ZERO;
            for (int j = 0; j < dividends.size(); j++) {
                var d = dividends.get(j);
                if (r.subsidiary().equals(d.getFromCorporationId())) {
                    capital = capital.plus(d.getDividends().capital());
                }
            }
            result.add(r.toBuilder().capitalDividendsFromIt(capital).build());
        }
        return result;
    }

    /**
     * How many of its taxation years before this one its oldest non-capital loss that passes may be (s. 88(1.1)(b)):
     * one "deductible in computing the taxable income of the subsidiary for any taxation year beginning after the
     * commencement of the winding-up", so of the 20 taxation years before such a year (s. 111(1)(a)). Where this year
     * began after the winding-up commenced, it is such a year; otherwise the first is the next one, this year among its
     * 20. A winding-up with no distribution to its parent ({@link SubsidiaryPropertyDistributed}) commences in its
     * year, by its payout.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
    @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
    private static int oldestDeductibleAfterCommencement(
            CorporateTaxYear subsidiary, List<CorporateTaxYear> all, Year year) {
        var start = subsidiary.taxYear(year).start();
        boolean beganAfter = all.stream()
                .flatMap(p -> p.getSubsidiaryDistributions().stream())
                .filter(d -> d.getCorporationId().equals(subsidiary.getId()))
                .anyMatch(d -> start.isAfter(d.windingUpCommenced()));
        return NonCapitalLossPeriod.YEARS - (beganAfter ? 0 : 1);
    }

    /**
     * What the subsidiary's winding-up passes to its parent, from its year: on the distribution paths everything, on
     * the payout path its CDA and losses alone ({@link WindUpPaidOut.TransferredToParent}).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "87(2)(aa)", name = "Refundable dividend tax on hand")
    @Statute(act = Act.INCOME_TAX_ACT, section = "87(2)(z.1)", name = "Capital dividend account")
    @Statute(act = Act.INCOME_TAX_ACT, section = "89(6)", name = "GRIP addition — post-winding-up")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    static WindUpPaidOut.TransferredToParent transferredToParent(
            CorporateTaxYear subsidiary,
            CorporateTax tax,
            boolean onTheWindingUp,
            List<CorporateTaxYear> all,
            Year year,
            LawChanges law) {
        var losses = new ArrayList<WindUpPaidOut.TransferredToParent.LossOfAYear>();
        int oldest = oldestDeductibleAfterCommencement(subsidiary, all, year);
        var years = TaxationYears.of(subsidiary, year);
        tax.nonCapitalLossesByYear().forEach((arose, loss) -> {
            int back = years.back(arose);
            if (back <= oldest) {
                losses.add(WindUpPaidOut.TransferredToParent.LossOfAYear.builder()
                        .lossYearEnd(years.end(back))
                        .amount(loss)
                        .build());
            }
        });
        return WindUpPaidOut.TransferredToParent.builder()
                .eligibleRdtoh(onTheWindingUp ? tax.eligibleRdtoh().closing().atLeastZero() : Money.ZERO)
                .nonEligibleRdtoh(
                        onTheWindingUp ? tax.nonEligibleRdtoh().closing().atLeastZero() : Money.ZERO)
                .capitalGains(tax.cdaNetGains())
                .capitalDividendsReceived(tax.cdaCapitalDividendsReceived())
                .lifeInsurance(tax.cdaLifeInsurance())
                .capitalDividendsPayable(tax.cdaCapitalDividendsPaid())
                .gripAddition(
                        onTheWindingUp
                                ? tax.grip()
                                        .closing()
                                        .roundedToDollar()
                                        .minus(tax.eligibleDividendsWithinGrip().roundedToDollar())
                                : Money.ZERO)
                .nonCapitalLosses(losses)
                .capitalLosses(tax.schedule4().capital().closing())
                .netCapitalLosses(netCapitalLossesPassed(tax, law))
                .build();
    }

    /**
     * Each net capital loss balance its return carries forward, "to the extent that it was not deducted" (s.
     * 88(1.2)(a)), by its loss year, in full at that year's rate (s. 111(1.1)(a) C: the one its return names, else the
     * one in force for it), to the cent: the balance as its return holds it, line 205 written from it in dollars.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    private static List<WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear> netCapitalLossesPassed(
            CorporateTax tax, LawChanges law) {
        var passed = new ArrayList<WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear>();
        tax.netCapitalLosses().forEach((lossYearEnd, balance) -> {
            Rate named = tax.netCapitalLossInclusionRates().get(lossYearEnd);
            Rate rate = named != null
                    ? named
                    : law.capitalGainsInclusionRate(Year.from(lossYearEnd), tax.lawInclusionRate());
            passed.add(WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear.builder()
                    .lossYearEnd(lossYearEnd)
                    .amount(balance.dividedBy(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .inclusionRate(rate)
                    .build());
        });
        return passed;
    }

    /**
     * Its gain on the shares of a subsidiary distributed to it: they're disposed of for the greater of the lesser of
     * their paid-up capital and the subsidiary's net cost amount ((d)(i)) and their cost base (s. 88(1)(b)), so a gain
     * over the cost base only.
     */
    private static Money distributedSharesGain(
            CorporationId parent,
            Subsidiary subsidiary,
            WindUpPaidOut out,
            Map<CorporationId, WindUpPaidOut> paid,
            List<CorporateTaxYear> all) {
        // Distributing on the winding-up (not its property) and listing it by class, its wind-up works the parent's
        // gain from those holdings (s. 88(1)(b), each class's paid-up capital by its shares).
        if (!subsidiary.isPropertyDistributed()
                && CorporateTaxYear.get(all, subsidiary.getCorporationId())
                        .getWindUp()
                        .listsByClass(parent)) {
            return out.shareholders().stream()
                    .filter(h -> h.corporationId().equals(parent))
                    .findFirst()
                    .map(WindUpPaidOut.Shareholder::sharesGainOrLoss)
                    .orElse(Money.ZERO);
        }
        var costBase = subsidiary.findSharesAdjustedCostBase();
        if (costBase.isEmpty()) {
            return Money.ZERO;
        }
        var held = CorporateTaxYear.get(all, subsidiary.getCorporationId());
        if (held.getWindUp().listsByClass(parent)) {
            // Listed by class, its shares' paid-up capital is theirs of each class's (s. 89(1) "paid-up capital" (a)).
            return WoundUpClasses.paidUpCapitalOf(held.getWindUp(), parent)
                    .min(netCostAmount(subsidiary, out, paid, all).toWorking())
                    .minus(costBase.get().toWorking())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .atLeastZero();
        }
        Money paidUpCapital = subsidiary
                .findSharesPaidUpCapital()
                .orElseGet(() -> held.getWindUp().paidUpCapitalOfEveryClass().times(subsidiary.getPayoutRatio()));
        return paidUpCapital
                .min(netCostAmount(subsidiary, out, paid, all))
                .minus(costBase.get())
                .atLeastZero();
    }

    /**
     * The subsidiary's net cost amount ((d)(i)), the whole subsidiary's: "the amount, if any, by which" its
     * property's cost amount and money exceed its debts (never negative, s. 88(1)(d)(i), s. 257), here what it
     * distributes, its property less the gain the parent's sale realizes and its life insurance policies' value over
     * their basis (PoliciesOnTheWindingUp.excessHeld), its cost of what its own subsidiaries distributed to it bumped;
     * all money where it sold its property. The shares it distributes in kind count at their cost amount.
     */
    private static Money netCostAmount(
            Subsidiary subsidiary,
            WindUpPaidOut out,
            Map<CorporationId, WindUpPaidOut> paid,
            List<CorporateTaxYear> all) {
        var held = CorporateTaxYear.get(all, subsidiary.getCorporationId());
        Money inKind = held.getWindUp().sharesDistributedCostAmount();
        if (!subsidiary.isPropertyDistributed()) {
            return out.fundsDistributed().plus(inKind);
        }
        return out.fundsDistributed()
                .minus(heldGain(held, all))
                .minus(PoliciesOnTheWindingUp.excessHeld(held, all))
                .plus(bumped(held, paid, all))
                .plus(inKind)
                .atLeastZero();
    }

    /**
     * What the bumps add to its cost of the property its subsidiaries distribute to it, and to theirs of what theirs
     * distribute to them, which passes to it at their cost amount (s. 88(1)(a)(iii), (c)).
     */
    private static Money bumped(
            CorporateTaxYear c, Map<CorporationId, WindUpPaidOut> paid, List<CorporateTaxYear> all) {
        var windUp = c.findWindUp();
        if (windUp.isEmpty()) {
            return Money.ZERO;
        }
        Money bumped = Money.ZERO;
        for (var subsidiary : windUp.get().getSubsidiaries()) {
            var out = paid.get(subsidiary.getCorporationId());
            if (subsidiary.isPropertyDistributed() && out != null) {
                var held = CorporateTaxYear.get(all, subsidiary.getCorporationId());
                bumped = bumped.plus(bump(subsidiary))
                        .plus(bumped(held, paid, all).times(subsidiary.getPayoutRatio()));
            }
        }
        return bumped;
    }

    /**
     * The s. 88(1)(d) amount added to the parent's cost of the subsidiary's investments, capital property it owned
     * when the parent last acquired control of it (s. 88(1)(c)), as designated: nil where none is (nothing to bump).
     */
    private static Money bump(Subsidiary subsidiary) {
        return subsidiary.findBumpDesignated().orElse(Money.ZERO);
    }

    /**
     * Whether the parent can designate a s. 88(1)(d) amount on what the subsidiary distributes to it: its property,
     * with the cost base of its shares and the investments' figures when control was last acquired given.
     */
    static boolean bumpable(Subsidiary subsidiary) {
        return subsidiary.isPropertyDistributed()
                && subsidiary.findLastAcquiredControl().isPresent()
                && subsidiary.findSharesAdjustedCostBase().isPresent();
    }

    /**
     * Whether its parent can designate a s. 88(1)(d) amount on its part of shares the wind-up distributes in kind: it
     * winds up into a parent, and the shares' figures when the parent last acquired control are given.
     */
    static boolean bumpable(WindUpYear windUp, WindUpYear.SharesDistributed shares) {
        return shares.findLastAcquiredControl().isPresent()
                && windUp.findParent().isPresent();
    }

    /**
     * The most s. 88(1)(d) allows on each distribution of shares in {@code left}, read on the year worked, each in its
     * wind-up's order: the least of (ii)'s limit on the parent's part and what (iii)'s room leaves after the parent's
     * bumps on the wind-up's investments and on the distributions before it (each designated, or the most found).
     */
    static Map<WindingUpDistributionOf, Money> mostSharesBumps(
            CorporateTaxRequest request, CorporateTaxResponse response, List<WindingUpDistributionOf> left) {
        var all = request.getCorporations();
        var most = new LinkedHashMap<WindingUpDistributionOf, Money>();
        for (var c : all) {
            var out =
                    Optional.ofNullable(response.corporations().get(c.getId())).flatMap(CorporateTax::findWindUp);
            if (c.findWindUp().isEmpty() || out.isEmpty()) {
                continue;
            }
            var windUp = c.getWindUp();
            var distributed = windUp.getSharesDistributed();
            Money room = Money.ZERO;
            boolean roomRead = false;
            for (int k = 0; k < distributed.size(); k++) {
                var d = distributed.get(k);
                if (!bumpable(windUp, d)) {
                    continue;
                }
                if (!roomRead) {
                    room = sharesBumpRoom(c, out.get(), response, all);
                    roomRead = true;
                }
                var of = WindingUpDistributionOf.builder()
                        .corporation(c.getId())
                        .distribution(k)
                        .build();
                Money bump = left.contains(of)
                        ? room.min(sharesBumpLimit(windUp, d, out.get()))
                        : d.findBumpDesignated().orElse(Money.ZERO);
                if (left.contains(of)) {
                    most.put(of, bump);
                }
                room = room.minus(bump).atLeastZero();
            }
        }
        return most;
    }

    /**
     * Bumps designated on shares distributed in kind past s. 88(1)(d), read on the year worked: one past (ii)'s limit
     * on the parent's part, or the wind-up's past (iii)'s room once the parent's bumps on its investments are taken.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    private static List<ValidationError> sharesBumpsPastTheMost(
            CorporateTaxRequest request, CorporateTaxResponse response) {
        var all = request.getCorporations();
        var errors = new ArrayList<ValidationError>();
        for (int i = 0; i < all.size(); i++) {
            var c = all.get(i);
            var out =
                    Optional.ofNullable(response.corporations().get(c.getId())).flatMap(CorporateTax::findWindUp);
            if (c.findWindUp().isEmpty() || out.isEmpty()) {
                continue;
            }
            var windUp = c.getWindUp();
            var distributed = windUp.getSharesDistributed();
            Money designated = Money.ZERO;
            for (int k = 0; k < distributed.size(); k++) {
                var d = distributed.get(k);
                var bump = d.findBumpDesignated();
                if (bump.isEmpty() || !bump.get().isPositive() || !bumpable(windUp, d)) {
                    continue;
                }
                designated = designated.plus(bump.get());
                Money limit = sharesBumpLimit(windUp, d, out.get());
                if (bump.get().isGreaterThan(limit)) {
                    errors.add(ValidationError.of(
                            "corporations[" + i + "].windUp.sharesDistributed[" + k + "].bumpDesignated",
                            "must be at most what s. 88(1)(d)(ii) allows on the parent's part of the shares, their"
                                    + " value when control was last acquired less the greater of their cost amount"
                                    + " then and now: $"
                                    + limit.toString()));
                }
            }
            if (!designated.isPositive()) {
                continue;
            }
            Money room = sharesBumpRoom(c, out.get(), response, all);
            if (designated.isGreaterThan(room)) {
                errors.add(ValidationError.of(
                        "corporations[" + i + "].windUp.sharesDistributed",
                        "must have bumpDesignated totalling at most what s. 88(1)(d)(iii) leaves after the parent's"
                                + " bumps on the corporation's investments, the cost base of the parent's shares over"
                                + " the corporation's net cost amount and the dividends on them: $"
                                + room.toString()));
            }
        }
        return errors;
    }

    /**
     * s. 88(1)(d)(ii) on the parent's part of shares distributed in kind, A − (B + C): their value when control was
     * last acquired less the greater of their cost amount then and immediately before the winding-up (no amount is
     * prescribed for C), the figures given for all of them, by the parent's part of them (of all the wind-up
     * distributes of that corporation).
     */
    private static Money sharesBumpLimit(WindUpYear windUp, WindUpYear.SharesDistributed d, WindUpPaidOut out) {
        var atControl = d.findLastAcquiredControl().orElseThrow();
        Money whole = atControl
                .getFairMarketValue()
                .minus(atControl.getCostAmount().max(d.getAdjustedCostBase()))
                .atLeastZero();
        var parents = out.shareholders().stream()
                .filter(WindUpPaidOut.Shareholder::parent)
                .flatMap(h -> h.sharesReceived().stream())
                .filter(r -> r.corporationId().equals(d.getCorporationId()))
                .map(WindUpPaidOut.SharesReceived::shares)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        var distributed = windUp.getSharesDistributed().stream()
                .filter(other -> other.getCorporationId().equals(d.getCorporationId()))
                .map(WindUpYear.SharesDistributed::getShares)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return parents.compareTo(distributed) >= 0
                ? whole
                : whole.times(Ratio.of(parents, distributed), RoundingMode.FLOOR);
    }

    /**
     * s. 88(1)(d)(iii)'s room for the bumps on the shares the wind-up distributes in kind: the excess of its parent's
     * cost base of its shares immediately before the winding-up ((b)(ii)) over its net cost amount then ((d)(i): its
     * money and the shares' cost amount) and the dividends on them ((d)(i.1)), less the parent's bump on its
     * investments, designated first. Paid out before the winding-up, the shares are still distributed on it ((c)): the
     * cost base is each class's less what it returned, no money is left on hand, and the payout's dividends to the
     * parent count. Where the parent winds up with it, as that bump's (iii) reads them.
     */
    private static Money sharesBumpRoom(
            CorporateTaxYear c, WindUpPaidOut out, CorporateTaxResponse response, List<CorporateTaxYear> all) {
        var windUp = c.getWindUp();
        var parent = windUp.findParent().orElseThrow();
        var asSubsidiary = all.stream()
                .filter(p -> p.getId().equals(parent))
                .flatMap(p -> p.findWindUp().stream())
                .flatMap(w -> w.getSubsidiaries().stream())
                .filter(s -> s.getCorporationId().equals(c.getId()) && bumpable(s))
                .findFirst();
        if (asSubsidiary.isPresent()) {
            var paid = new LinkedHashMap<CorporationId, WindUpPaidOut>();
            response.corporations().forEach((id, tax) -> tax.findWindUp().ifPresent(o -> paid.put(id, o)));
            return bumpAmount(asSubsidiary.get(), out, paid, all)
                    .minus(bump(asSubsidiary.get()))
                    .atLeastZero();
        }
        Money dividends = Money.ZERO;
        for (var h : windUp.getShareholders()) {
            if (h.getCorporationId().equals(parent)) {
                for (var holding : h.getHoldings()) {
                    dividends = dividends.plus(
                            ExcludedDividends.all(holding.getDividendsReceived(), holding.getDividends()));
                }
            }
        }
        Money costBase = WoundUpClasses.of(windUp).parentsCostBaseLeft(parent, out.fundsDistributed());
        // Policies only remain immediately before the winding-up if distributed in kind to the parent; otherwise they
        // are surrendered into cash before it (PoliciesOnTheWindingUp).
        Money policiesCost = PoliciesOnTheWindingUp.passesToParent(c, all)
                ? PoliciesOnTheWindingUp.costAmountHeld(c, all)
                : Money.ZERO;
        Money inKindCost = windUp.sharesDistributedCostAmount().plus(policiesCost);
        if (windUp.isDistributedOnWindingUp()) {
            return costBase.minus(out.fundsDistributed())
                    .minus(inKindCost)
                    .minus(dividends)
                    .atLeastZero();
        }
        // Paid out before the winding-up: no money left on hand ((d)(i)), the payout's dividends to the parent among
        // (i.1)'s, its paid-up capital returned already off its cost base ((b)(ii)).
        for (var h : out.shareholders()) {
            if (h.corporationId().equals(parent)) {
                dividends = dividends
                        .plus(h.capitalDividend())
                        .plus(h.eligibleDividend())
                        .plus(h.nonEligibleDividend());
            }
        }
        return costBase.minus(inKindCost).minus(dividends).atLeastZero();
    }

    /**
     * The most s. 88(1)(d) allows on each bumpable subsidiary, read on the year worked (its payouts) with the request's
     * designations below it: never refused, for the choice of a designation.
     */
    static Map<WindingUpSubsidiaryOf, Money> mostBumps(CorporateTaxRequest request, CorporateTaxResponse response) {
        var all = ParentsOfTheWindUps.withListedHoldings(request.getCorporations());
        var paid = new LinkedHashMap<CorporationId, WindUpPaidOut>();
        response.corporations().forEach((id, tax) -> tax.findWindUp().ifPresent(out -> paid.put(id, out)));
        var most = new LinkedHashMap<WindingUpSubsidiaryOf, Money>();
        for (var c : all) {
            var subsidiaries = c.findWindUp().map(WindUpYear::getSubsidiaries).orElse(List.of());
            for (int k = 0; k < subsidiaries.size(); k++) {
                var subsidiary = subsidiaries.get(k);
                var out = paid.get(subsidiary.getCorporationId());
                if (bumpable(subsidiary) && out != null) {
                    most.put(
                            WindingUpSubsidiaryOf.builder()
                                    .parent(c.getId())
                                    .subsidiary(k)
                                    .build(),
                            mostBump(subsidiary, out, paid, all));
                }
            }
        }
        return most;
    }

    /** The most s. 88(1)(d) allows designated: the least of (iii)'s amount and (ii)'s limit. */
    private static Money mostBump(
            Subsidiary subsidiary,
            WindUpPaidOut out,
            Map<CorporationId, WindUpPaidOut> paid,
            List<CorporateTaxYear> all) {
        if (!bumpable(subsidiary)) {
            return Money.ZERO;
        }
        return bumpAmount(subsidiary, out, paid, all)
                .min(bumpLimit(subsidiary, CorporateTaxYear.get(all, subsidiary.getCorporationId())));
    }

    /**
     * s. 88(1)(d)(iii): the excess of the parent's cost base of its shares ((b)(ii)) over the subsidiary's net cost
     * amount ((d)(i)) and the dividends on the shares ((d)(i.1)).
     */
    private static Money bumpAmount(
            Subsidiary subsidiary,
            WindUpPaidOut out,
            Map<CorporationId, WindUpPaidOut> paid,
            List<CorporateTaxYear> all) {
        return subsidiary
                .findSharesAdjustedCostBase()
                .orElse(Money.ZERO)
                .minus(netCostAmount(subsidiary, out, paid, all))
                .minus(ExcludedDividends.all(subsidiary.getDividendsReceived(), subsidiary.dividends()))
                .atLeastZero();
    }

    /**
     * s. 88(1)(d)(ii), A − (B + C): the investments' value when control was last acquired less the greater of their
     * cost amount then and immediately before the winding-up (no amount is prescribed for C). The investments are one
     * property, their cost amount now all the subsidiary's.
     */
    private static Money bumpLimit(Subsidiary subsidiary, CorporateTaxYear held) {
        return subsidiary
                .findLastAcquiredControl()
                .map(atControl -> atControl
                        .getInvestmentsFairMarketValue()
                        .minus(atControl
                                .getInvestmentsCostAmount()
                                .max(held.getWindUp().getInvestmentsCostBase()))
                        .atLeastZero())
                .orElse(Money.ZERO);
    }

    /**
     * The parent's part of what the subsidiary pays out. Where the subsidiary's wind-up lists it among its shareholders
     * by class, its lines as the subsidiary's split gives them (s. 84(2), class by class: what each class pays among
     * its issued shares, its dividend its shares' part of the class's excess, its paid-up capital returned the rest of
     * what it's paid; {@link WoundUpClasses}), the capital gain and dividend refund by that value. Else worth its
     * payout share, the payout one class's: its dividend its shares' part of the excess (s. 84(2)), at the cent within
     * what it's paid, its paid-up capital returned the rest; its shares' own paid-up capital given, that as far as the
     * part goes (the subsidiary's wind-up giving its classes, the split above). Every parent in the request holding the
     * subsidiary takes its part of one split (WindUpPaidOut.parts), their values the payout by their payout shares at the cent
     * by the largest remainder (docs/model/conventions.md), the rest an outside holder's, a tie to the larger part,
     * between equal parts the first in the request.
     */
    private static WindUpPaidOut part(
            CorporationId parent, Subsidiary subsidiary, WindUpPaidOut out, List<CorporateTaxYear> all) {
        var listed = listedPart(parent, out);
        if (listed != null) {
            Money value = listed.paid();
            var byValue = getRequired(
                    out.parts(Map.of(
                            parent,
                            WindUpPaidOut.Holder.builder()
                                    .value(value)
                                    .split(WindUpPaidOut.Split.ByValue.builder().build())
                                    .build())),
                    parent);
            return byValue.toBuilder()
                    .fundsDistributed(value)
                    .paidUpCapitalReturned(listed.paidUpCapitalReturned())
                    .capitalDividend(listed.capitalDividend())
                    .eligibleDividend(listed.eligibleDividend())
                    .nonEligibleDividend(listed.nonEligibleDividend())
                    .build();
        }
        var holders = holdersOf(subsidiary.getCorporationId(), all);
        var values = values(subsidiary, out, holders, all);
        var parts = new LinkedHashMap<CorporationId, WindUpPaidOut.Holder>();
        holders.forEach((id, s) -> parts.put(
                id,
                WindUpPaidOut.Holder.builder()
                        .value(getRequired(values, id))
                        .split(s.findSharesPaidUpCapital()
                                .<WindUpPaidOut.Split>map(p -> WindUpPaidOut.Split.OwnPaidUpCapital.builder()
                                        .paidUpCapital(p)
                                        .build())
                                .orElseGet(() -> WindUpPaidOut.Split.OneClass.builder()
                                        // Listed by class (no payout share), its value's part of the payout.
                                        .share(s.findPayoutRatio()
                                                .orElseGet(() -> out.fundsDistributed()
                                                                .isPositive()
                                                        ? Ratio.of(getRequired(values, id), out.fundsDistributed())
                                                        : Ratio.ZERO))
                                        .build()))
                        .build()));
        return getRequired(out.parts(parts), parent);
    }

    /**
     * The parent's entry among the shareholders of the subsidiary's wind-up, where it lists them by class (its {@code
     * shareClasses}) and pays its s. 84(2) lines; else none.
     */
    private static WindUpPaidOut.@Nullable Shareholder listedPart(CorporationId parent, WindUpPaidOut out) {
        // Its property distributed under s. 88(1) (no s. 84(2) lines, (d.1)): its value the payout share's.
        boolean anyLine = out.paidUpCapitalReturned()
                .plus(out.capitalDividend())
                .plus(out.eligibleDividend())
                .plus(out.nonEligibleDividend())
                .isPositive();
        if (out.shareClasses().isEmpty() || !anyLine) {
            return null;
        }
        return out.shareholders().stream()
                .filter(h -> h.corporationId().equals(parent))
                .findFirst()
                .orElse(null);
    }

    /**
     * The year with each subsidiary entry its subsidiary's wind-up lists it in by class, paid out (no payout share
     * given), taking its part of what that pays out as {@code paid} splits it: what the classes pay it over the payout,
     * nil where it pays nothing (so no day of distribution, Reg. 5301(6)); as it is where the subsidiary isn't paid
     * yet.
     */
    private static CorporateTaxYear withListedParts(CorporateTaxYear c, Map<CorporationId, WindUpPaidOut> paid) {
        var windUp = c.findWindUp();
        if (windUp.isEmpty()
                || windUp.get().getSubsidiaries().stream()
                        .allMatch(s -> s.hasPayoutShare()
                                || s.isPropertyDistributed()
                                || !paid.containsKey(s.getCorporationId()))) {
            return c;
        }
        var subsidiaries = new ArrayList<Subsidiary>();
        for (var s : windUp.get().getSubsidiaries()) {
            var out = paid.get(s.getCorporationId());
            if (s.hasPayoutShare() || s.isPropertyDistributed() || out == null) {
                subsidiaries.add(s);
                continue;
            }
            subsidiaries.add(s.withExactPayoutShare(out.partRatioOf(c.getId())));
        }
        return c.withWindUp(windUp.get().withSubsidiaries(subsidiaries));
    }

    /** The parent's value of what the subsidiary pays out, as {@link #part} shares it. */
    private static Money value(
            CorporationId parent, Subsidiary subsidiary, WindUpPaidOut paidOut, List<CorporateTaxYear> all) {
        var listed = listedPart(parent, paidOut);
        if (listed != null) {
            return listed.paid();
        }
        return getRequired(values(subsidiary, paidOut, holdersOf(subsidiary.getCorporationId(), all), all), parent);
    }

    /**
     * What the subsidiary pays out to each of its holders in the request. Where its wind-up lists them all among its
     * shareholders by class, what's distributed on each one's shares of each class (s. 88(1): the parent's money its
     * part of each class by the class's rights and its shares; {@link WindUpYear#paidTo}); else the payout
     * by their payout shares at the cent.
     */
    private static Map<CorporationId, Money> values(
            Subsidiary subsidiary,
            WindUpPaidOut out,
            Map<CorporationId, Subsidiary> holders,
            List<CorporateTaxYear> all) {
        var own = all.stream()
                .filter(c -> c.getId().equals(subsidiary.getCorporationId()))
                .findFirst()
                .flatMap(CorporateTaxYear::findWindUp)
                .filter(w -> !w.getShareClasses().isEmpty());
        if (own.isPresent()) {
            var paid = own.get().paidTo(out.fundsDistributed());
            var values = new LinkedHashMap<CorporationId, Money>();
            holders.keySet().forEach(h -> {
                var part = paid.entrySet().stream()
                        .filter(e -> e.getKey().value().equals(h.value()))
                        .map(Map.Entry::getValue)
                        .findFirst();
                part.ifPresent(m -> values.put(h, m));
            });
            if (values.size() == holders.size()) {
                return values;
            }
        }
        return out.fundsDistributed().sharedByExactShares(shares(holders));
    }

    /** The request's corporations holding the subsidiary, as each one's wind-up names it. */
    private static Map<CorporationId, Subsidiary> holdersOf(CorporationId subsidiary, List<CorporateTaxYear> all) {
        var holders = new LinkedHashMap<CorporationId, Subsidiary>();
        for (var c : all) {
            c.findWindUp()
                    .ifPresent(w -> w.getSubsidiaries().stream()
                            .filter(s -> s.getCorporationId().equals(subsidiary))
                            .findFirst()
                            .ifPresent(s -> holders.put(c.getId(), s)));
        }
        return holders;
    }

    private static Map<CorporationId, Ratio> shares(Map<CorporationId, Subsidiary> holders) {
        var shares = new LinkedHashMap<CorporationId, Ratio>();
        holders.forEach((id, s) -> shares.put(id, s.getPayoutRatio()));
        return shares;
    }

    /**
     * Its gain (negative: its loss) on the subsidiary's shares, where their cost base is given: a loss less the
     * dividends received on them that count, the wind-up's own among them unless s. 112(3.01) leaves them out
     * ({@link #windUpDividendsExcluded}).
     */
    private static Money sharesGain(
            CorporationId parent,
            Subsidiary subsidiary,
            WindUpPaidOut out,
            List<CorporateTaxYear> all,
            Year year,
            Rate smallHoldingThreshold) {
        var costBase = subsidiary.findSharesAdjustedCostBase();
        if (costBase.isEmpty()) {
            return Money.ZERO;
        }
        // Listed by class on the subsidiary's own wind-up: each class its own property (s. 54 "proceeds of
        // disposition" (j), s. 112(3)), its gain or loss worked there from those holdings, whatever it pays (nothing
        // included: each class's loss less the dividends on its own shares); its property distributed to the parent,
        // s. 88(1)(b)'s below.
        var listed = subsidiary.isPropertyDistributed() || out.shareClasses().isEmpty()
                ? null
                : out.shareholders().stream()
                        .filter(h -> h.corporationId().equals(parent))
                        .findFirst()
                        .orElse(null);
        if (listed != null) {
            return listed.sharesGainOrLoss();
        }
        var part = part(parent, subsidiary, out, all);
        var held = CorporateTaxYear.get(all, subsidiary.getCorporationId());
        LocalDate windingUp = held.taxYear(year).end();
        Money gain = part.paidUpCapitalReturned().minus(costBase.get());
        if (gain.isLessThan(Money.ZERO)
                && subsidiary.getHoldings().size() > 1
                && !ParentsOfTheWindUps.parentOf(parent, subsidiary, all)) {
            return lossByShare(LossByShareInputs.builder()
                    .parent(parent)
                    .subsidiary(subsidiary)
                    .held(held)
                    .windingUp(windingUp)
                    .gain(gain)
                    .windUps(dividends(part).total())
                    .smallHoldingThreshold(smallHoldingThreshold)
                    .build());
        }
        return WoundUpShares.gainOrLoss(
                part.paidUpCapitalReturned(),
                costBase.get(),
                ParentsOfTheWindUps.parentOf(parent, subsidiary, all),
                () -> {
                    Money before = subsidiary.getDividendsReceived();
                    for (var holding : subsidiary.getHoldings()) {
                        before = before.plus(ExcludedDividends.counted(
                                Money.ZERO,
                                holding.getDividends(),
                                parent,
                                holding.findOwnedSince().orElse(null),
                                windingUp,
                                smallHoldingThreshold));
                    }
                    Money windUps = dividends(part).total();
                    return windUps.minus(windUpDividendsExcluded(
                                    parent, subsidiary, held, windingUp, windUps, smallHoldingThreshold))
                            .plus(before);
                });
    }

    /**
     * Its {@link #sharesGain} on the subsidiary's shares before s. 112(3)(b) took the dividends received on them off a
     * loss: as the subsidiary's wind-up lists it, its own; else, not its parent (s. 88(1)(b) gives that no loss), the
     * paid-up capital returned less their cost base.
     */
    private static Money sharesGainInFull(
            CorporationId parent, Subsidiary subsidiary, WindUpPaidOut out, List<CorporateTaxYear> all, Money gain) {
        var costBase = subsidiary.findSharesAdjustedCostBase();
        if (costBase.isEmpty()) {
            return gain;
        }
        var listed = subsidiary.isPropertyDistributed() || out.shareClasses().isEmpty()
                ? null
                : out.shareholders().stream()
                        .filter(h -> h.corporationId().equals(parent))
                        .findFirst()
                        .orElse(null);
        if (listed != null) {
            return gain.minus(listed.findLessDividendsReceived().orElse(Money.ZERO));
        }
        if (ParentsOfTheWindUps.parentOf(parent, subsidiary, all)) {
            return gain;
        }
        Money inFull =
                part(parent, subsidiary, out, all).paidUpCapitalReturned().minus(costBase.get());
        return inFull.isLessThan(Money.ZERO) ? inFull : gain;
    }

    /**
     * What s. 112(3.01) leaves out of the parent's loss on the subsidiary's shares of the subsidiary's wind-up
     * dividends: none unless the parent and its persons not at arm's length when it receives them (its entry among the
     * subsidiary's own wind-up's shareholders) own 5% or less of each class (its wind-up's shares where it enters any,
     * else the shares the parent's entry gives); then the part on its holdings acquired 365 days or more before, by
     * their shares (paid alike by share, s. 84(2)), at the cent.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "112(3.01)",
            name = "Loss on share that is capital property — excluded dividends")
    private static Money windUpDividendsExcluded(
            CorporationId parent,
            Subsidiary subsidiary,
            CorporateTaxYear held,
            LocalDate windingUp,
            Money dividends,
            Rate smallHoldingThreshold) {
        BigDecimal all = BigDecimal.ZERO;
        BigDecimal owned = BigDecimal.ZERO;
        for (var holding : subsidiary.getHoldings()) {
            all = all.add(holding.getShares());
            if (ShareLoss.ownedThroughout(holding.findOwnedSince().orElse(null), windingUp)) {
                owned = owned.add(holding.getShares());
            }
        }
        if (owned.signum() == 0 || !smallHolding(parent, subsidiary, held, smallHoldingThreshold)) {
            return Money.ZERO;
        }
        return owned.compareTo(all) == 0 ? dividends : dividends.times(Ratio.of(owned, all));
    }

    @Builder(toBuilder = true)
    private record LossByShareInputs(
            CorporationId parent,
            Subsidiary subsidiary,
            CorporateTaxYear held,
            LocalDate windingUp,
            Money gain,
            Money windUps,
            Rate smallHoldingThreshold) {
        LossByShareInputs {
            requireNonNull(parent);
            requireNonNull(subsidiary);
            requireNonNull(held);
            requireNonNull(windingUp);
            requireNonNull(gain);
            requireNonNull(windUps);
            requireNonNull(smallHoldingThreshold);
        }
    }

    /**
     * The parent's loss on the subsidiary's shares held in more than one holding: the shares identical, their cost
     * averaged (s. 47(1)), so each holding's part of the {@code gain} by its shares; a loss on a share less the
     * dividends received on it (s. 112(3)(b): "on the share"): the holding's own, its part by its shares of those given
     * for the shares together and of the winding-up's {@code windUps}, but those s. 112(3.01) leaves out; nil at least
     * share by share, so no holding's dividends shelter another's loss; the total at the cent, half up.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
    private static Money lossByShare(LossByShareInputs inputs) {
        var parent = inputs.parent();
        var subsidiary = inputs.subsidiary();
        var held = inputs.held();
        var windingUp = inputs.windingUp();
        Money gain = inputs.gain();
        Money windUps = inputs.windUps();
        var smallHoldingThreshold = inputs.smallHoldingThreshold();
        var holdings = subsidiary.getHoldings();
        BigDecimal all = holdings.stream().map(Subsidiary.Holding::getShares).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean small = smallHolding(parent, subsidiary, held, smallHoldingThreshold);
        // Each holding's part exact (its shares over all, the amounts in dollars), so a loss exactly half a cent from
        // the cent is written up, as the law's unrounded figure would be.
        Ratio loss = Ratio.ZERO;
        for (var holding : holdings) {
            var since = holding.findOwnedSince().orElse(null);
            Ratio part = Ratio.of(holding.getShares(), all);
            Ratio own = Ratio.inDollars(gain.plus(subsidiary.getDividendsReceived()))
                    .times(part)
                    .plus(Ratio.inDollars(ExcludedDividends.counted(
                            Money.ZERO, holding.getDividends(), parent, since, windingUp, smallHoldingThreshold)));
            if (!(small && ShareLoss.ownedThroughout(since, windingUp))) {
                own = own.plus(Ratio.inDollars(windUps).times(part));
            }
            loss = loss.plus(own.min(Ratio.ZERO));
        }
        return Money.ofDollars(loss);
    }

    /**
     * s. 112(3.01)(a) for the parent's loss on the subsidiary's shares: it and its persons not at arm's length when it
     * receives the wind-up's dividends (its entry among the subsidiary's own wind-up's shareholders) own 5% or less of
     * each class (its wind-up's shares where it enters any, else the shares the parent's entry gives).
     */
    private static boolean smallHolding(
            CorporationId parent, Subsidiary subsidiary, CorporateTaxYear held, Rate smallHoldingThreshold) {
        var windUp = held.getWindUp();
        var persons = windUp.getShareholders().stream()
                .filter(h -> h.getCorporationId().equals(parent))
                .findFirst()
                .map(WindUpYear.Shareholder::notAtArmsLengthPersonsWhenReceived)
                .orElse(List.of());
        boolean entered =
                windUp.getShareholders().stream().anyMatch(h -> !h.getHoldings().isEmpty())
                        || windUp.getOtherShareholders().stream()
                                .anyMatch(h -> !h.getHoldings().isEmpty());
        var shares = entered ? ParentsOfTheWindUps.sharesImmediatelyBefore(windUp) : subsidiary.sharesHeldBy(parent);
        return ShareLoss.smallHolding(shares, parent, persons, smallHoldingThreshold);
    }

    /** A round's paying out: the year's corporations as sold and the last round's response. */
    @Builder(toBuilder = true)
    private record Paying(
            List<CorporateTaxYear> all,
            CorporateTaxResponse response,
            Set<CorporationId> distributed,
            Rate smallHoldingThreshold) {

        Paying {
            all = List.copyOf(all);
            requireNonNull(response);
            distributed = Set.copyOf(distributed);
            requireNonNull(smallHoldingThreshold);
        }
    }

    private static void payOut(CorporateTaxYear c, Paying paying, Map<CorporationId, WindUpPaidOut> paidOut) {
        var windingUp = c.findWindUp();
        if (windingUp.isEmpty() || paidOut.containsKey(c.getId())) {
            return;
        }
        var all = paying.all();
        Money fromSubsidiaries = Money.ZERO;
        for (var subsidiary : windingUp.get().getSubsidiaries()) {
            payOut(CorporateTaxYear.get(all, subsidiary.getCorporationId()), paying, paidOut);
            fromSubsidiaries = fromSubsidiaries.plus(
                    value(c.getId(), subsidiary, getRequired(paidOut, subsidiary.getCorporationId()), all));
        }
        var tax = getRequired(paying.response().corporations(), c.getId());
        if (paying.distributed().contains(c.getId())) {
            Money gain = windingUp.get().isDistributedOnWindingUp()
                    ? heldGain(c, all).minus(bumped(c, paidOut, all))
                    : Money.ZERO;
            paidOut.put(
                    c.getId(),
                    distributedOut(
                            tax,
                            windingUp.get(),
                            gain,
                            fromSubsidiaries.plus(PoliciesOnTheWindingUp.distributed(c, all)),
                            c.taxYear(paying.response().year()).end(),
                            paying.smallHoldingThreshold()));
            return;
        }
        paidOut.put(c.getId(), payOut(c, paying, tax, heldGain(c, all).minus(bumped(c, paidOut, all))));
    }

    /** The excess capital dividends of those paid before the wind-up's (entries with {@code !onWindingUp}). */
    private static Money excessBefore(CorporateTax tax) {
        return tax.excessCapitalDividendsByDay().stream()
                .filter(excess -> !excess.onWindingUp())
                .map(ExcessCapitalDividend::amount)
                .collect(Money.summing());
    }

    /**
     * A subsidiary distributing to its parent on the winding-up (s. 88(1)): all it has after its tax, at its market
     * value, no capital returned and no dividend (s. 84(2) doesn't apply, s. 88(1)(d.1)); its property distributed (s.
     * 88(1)(a)), its investments pass at their cost amount, so their gain is the parent's when its wind-up sells them,
     * or it sold them, the gain its own ({@code gain}), and each holder's part is {@link WoundUpClasses#distributed}'s.
     */
    private static WindUpPaidOut distributedOut(
            CorporateTax tax,
            WindUpYear windUp,
            Money gain,
            Money fromSubsidiaries,
            LocalDate windingUp,
            Rate smallHoldingThreshold) {
        return distributedOut(windUp, gain, left(tax, windUp, fromSubsidiaries), windingUp, smallHoldingThreshold);
    }

    /** {@code left} distributed to its parent on the winding-up, each holder's part of it. */
    private static WindUpPaidOut distributedOut(
            WindUpYear windUp, Money gain, Money left, LocalDate windingUp, Rate smallHoldingThreshold) {
        var classes = WoundUpClasses.of(windUp);
        return WindUpPaidOut.builder()
                .parentId(ParentsOfTheWindUps.parent(windUp).orElse(null))
                .capitalGain(gain)
                .fundsDistributed(left)
                .shareholders(
                        windUp.isDistributedOnWindingUp()
                                ? classes.distributed(left, windingUp, smallHoldingThreshold)
                                : List.of())
                .shareClasses(classes.shareClasses(left))
                .paidUpCapitalReturned(Money.ZERO)
                .capitalDividend(Money.ZERO)
                .eligibleDividend(Money.ZERO)
                .nonEligibleDividend(Money.ZERO)
                .dividendRefund(Money.ZERO)
                .build();
    }

    /**
     * All it has after its tax: with no parent, the shares it distributes in kind at their value among it (s.
     * 84(2)(a)); with one, s. 84(2) doesn't apply (s. 88(1)(d.1)) and they pass as they are, out of it. Nil at least:
     * what it owes past it ({@link #has}) isn't paid.
     */
    private static Money left(CorporateTax tax, WindUpYear windUp, Money fromSubsidiaries) {
        return has(tax, windUp, fromSubsidiaries).atLeastZero();
    }

    /** {@link #left}, signed: below nil by what it owes on its winding-up (its cash below nil) past its means. */
    private static Money has(CorporateTax tax, WindUpYear windUp, Money fromSubsidiaries) {
        Money inKind =
                windUp.getSharesDistributed().isEmpty() || windUp.findParent().isPresent()
                        ? Money.ZERO
                        : windUp.sharesDistributedValue();
        return windUp.getCash()
                .plus(fromSubsidiaries)
                .plus(windUp.getInvestments())
                .plus(inKind)
                .minus(tax.unroundedNetTax().minus(windUp.getTaxPaid()));
    }

    private static Money gain(WindUpYear windUp) {
        return windUp.getInvestments().minus(windUp.getInvestmentsCostBase());
    }

    /**
     * Its investments sold, and those its subsidiaries distribute to it at their cost amount (s. 88(1)(a), (c)); a
     * subsidiary distributing them sells none.
     */
    private static CorporateTaxYear investmentsSold(CorporateTaxYear c, List<CorporateTaxYear> all) {
        if (c.findWindUp().isEmpty() || distributesProperty(c, all)) {
            return c;
        }
        Money gain = heldGain(c, all);
        return c.withCapitalGainsAdded(gain, gain);
    }

    /** Its gain on the shares it distributes in kind not its parent's (s. 69(5)(a)), at the payout {@code out}. */
    private static CorporateTaxYear withInKindSold(
            CorporateTaxYear c, @Nullable WindUpPaidOut out, List<CorporateTaxYear> all) {
        if (c.findWindUp().isEmpty() || distributesProperty(c, all)) {
            return c;
        }
        Money gain = inKind(c.getWindUp(), out).gain();
        if (gain.isZero()) {
            return c;
        }
        return c.withCapitalGainsAdded(gain, gain);
    }

    /**
     * The shares it distributes in kind, shared as the cash is ({@link WoundUpClasses#inKind}), at the payout
     * {@code out} the year leaves ({@link #withPayouts}' rounds settle it), before any: the payout given, none given
     * nil. Under s. 88(1) none is given and none named: the parts not the parent's, their gain the year's, are shared
     * from the money the year leaves after its tax on them.
     */
    private static WoundUpClasses.InKind inKind(WindUpYear windUp, @Nullable WindUpPaidOut out) {
        if (windUp.getSharesDistributed().isEmpty()) {
            return WoundUpClasses.InKind.NONE;
        }
        var classes = WoundUpClasses.of(windUp);
        Money payout = out == null ? windUp.findFundsDistributed().orElse(Money.ZERO) : out.fundsDistributed();
        return classes.inKind(classes.cashOf(payout));
    }

    /**
     * Its Schedule 6 rows of the investments it sells ({@link #investmentsSold}, less the bumps on its cost of those
     * distributed to it): its own, and each subsidiary's distributed to it.
     */
    private static List<Money> investmentsSoldGains(
            CorporateTaxYear c, Map<CorporationId, WindUpPaidOut> paid, List<CorporateTaxYear> all) {
        var rows = new ArrayList<Money>();
        if (distributesProperty(c, all)) {
            return rows;
        }
        var windUp = c.getWindUp();
        rows.add(gain(windUp));
        rows.addAll(inKind(windUp, paid.get(c.getId())).gains());
        for (var subsidiary : windUp.getSubsidiaries()) {
            if (subsidiary.isPropertyDistributed()) {
                var held = CorporateTaxYear.get(all, subsidiary.getCorporationId());
                Money gain = heldGain(held, all).times(subsidiary.getPayoutRatio());
                if (paid.get(subsidiary.getCorporationId()) != null) {
                    gain = gain.minus(bump(subsidiary))
                            .minus(bumped(held, paid, all).times(subsidiary.getPayoutRatio()));
                }
                rows.add(gain);
            }
        }
        return rows;
    }

    /** Its investments' gain, and its part of what those distributed to it hold. */
    private static Money heldGain(CorporateTaxYear c, List<CorporateTaxYear> all) {
        var windUp = c.getWindUp();
        Money gain = gain(windUp);
        for (var subsidiary : windUp.getSubsidiaries()) {
            if (subsidiary.isPropertyDistributed()) {
                gain = gain.plus(heldGain(CorporateTaxYear.get(all, subsidiary.getCorporationId()), all)
                        .times(subsidiary.getPayoutRatio()));
            }
        }
        return gain;
    }

    /**
     * What's left after the year's tax still owing: paid-up capital first, then capital (up to its limit), eligible and
     * non-eligible dividends; {@code gain} its sale's, of its investments and those distributed to it.
     */
    private static WindUpPaidOut payOut(CorporateTaxYear c, Paying paying, CorporateTax tax, Money gain) {
        var all = paying.all();
        var windUp = c.getWindUp();
        var windingUp = c.taxYear(paying.response().year()).end();
        var smallHoldingThreshold = paying.smallHoldingThreshold();
        Money left = windUp.findFundsDistributed()
                .orElseThrow(() -> new IllegalArgumentException("The payout of " + c.getId() + " isn't elected"));
        var classes = WoundUpClasses.of(windUp);
        var split = split(classes, windUp, left);
        Money capitalReturned = split.capitalReturned();
        Money separate = separateDividend(windUp, tax, split.dividends().capital());
        Money capital = split.dividends().capital().minus(separate);
        Money eligible = split.dividends().eligible();
        Money nonEligible = split.dividends().nonEligible().plus(separate);
        var paid = Dividends.builder()
                .capital(capital)
                .eligible(eligible)
                .nonEligible(nonEligible)
                .build();
        Money policiesCost = PoliciesOnTheWindingUp.passesToParent(c, all)
                ? PoliciesOnTheWindingUp.costAmountHeld(c, all)
                : Money.ZERO;
        return WindUpPaidOut.builder()
                .parentId(classes.parent())
                .capitalGain(gain)
                .fundsDistributed(left)
                .paidUpCapitalReturned(capitalReturned)
                .capitalDividend(capital)
                .eligibleDividend(eligible)
                .nonEligibleDividend(nonEligible)
                .dividendRefund(payoutsRefund(tax, c.getDividendsPaid(), paid))
                .shareholders(classes.shareholders(
                        left, capitalReturned, paid, windingUp, smallHoldingThreshold, policiesCost))
                .shareClasses(classes.shareClasses(left))
                .build();
    }

    /**
     * s. 184(3)(c): what of the capital dividend it elected on was past the CDA immediately before it (its T2054 on the
     * year worked; none before the year has one), where it elects that a separate taxable dividend, which its holders
     * receive by their shares of the class ((d)(ii)) as they do the rest; else none, the excess bearing Part III tax.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "184(3)", name = "Election to treat excess as separate dividend")
    private static Money separateDividend(WindUpYear windUp, CorporateTax tax, Money elected) {
        if (!windUp.separateDividendElected()) {
            return Money.ZERO;
        }
        return tax.capitalDividendElections().stream()
                .filter(T2054::onWindingUp)
                .findFirst()
                .map(election -> elected.minus(elected.min(election.cdaImmediatelyBefore())))
                .orElse(Money.ZERO);
    }

    /**
     * What it pays on the winding-up as elected, the capital dividend in full: its return applies s. 184(3) itself
     * (Schedule 89's day of the winding-up), which its payout shows applied.
     */
    private static Dividends asElected(CorporateTaxYear c, WindUpPaidOut out) {
        var windUp = c.getWindUp();
        if (!windUp.separateDividendElected()) {
            return dividends(out);
        }
        return split(WoundUpClasses.of(windUp), windUp, out.fundsDistributed()).dividends();
    }

    /**
     * s. 129(1)(a): the payout's part of the year's dividend refund, the year's refund on all its taxable dividends
     * less what the same year's RDTOH refunds on those paid before the payout (its s. 184(3) dividend the payout's, not
     * theirs, though the return counts it among the year's separate ones), one year's figures. Not the difference of
     * two years' refunds, whose RDTOH at the year end can differ (a subsidiary's payout brings Part IV and a gain or
     * loss on its shares). Nil at least: the Act's refund never falls as dividends are added, but each refund is worked
     * from lines 460 and 465 written in dollars, the non-eligible part their difference, so an eligible payout that
     * turns line 465's dollar without turning line 460's (on $92.74 paid earlier, a payout of $2,205.50: 93 and 0, then
     * 2,298 and 2,206) leaves the non-eligible part a dollar less and the year's refund a dollar under the other
     * dividends' alone; the payout brings none of the refund then, not less than none.
     */
    private static Money payoutsRefund(CorporateTax tax, Dividends before, Dividends payout) {
        var taxable = tax.asTaxable(before);
        var taxableBefore = taxable.toBuilder()
                .nonEligible(taxable.nonEligible().minus(tax.separateCapitalDividendOnWindingUp()))
                .build();
        return refundOn(tax, taxableBefore.plus(payout))
                .minus(refundOn(tax, taxableBefore))
                .atLeastZero();
    }

    private static Money refundOn(CorporateTax tax, Dividends taxable) {
        return DividendRefundLines.on(
                        taxable.eligible(),
                        taxable.nonEligible(),
                        tax.eligibleRdtohBeforeRefund(),
                        tax.nonEligibleRdtohBeforeRefund(),
                        tax.dividendRefundRate())
                .total();
    }

    /**
     * What {@code left} paid out is: paid-up capital first, then the capital dividend elected and the eligible
     * designation, the rest non-eligible. Either left out is nil, and refused once the year shows a deemed dividend
     * ({@link #missing}).
     */
    private static Split split(WoundUpClasses classes, WindUpYear windUp, Money left) {
        Money capitalReturned = left.min(classes.paidUpCapital(left));
        Money dividends = left.minus(capitalReturned);
        // The s. 83(2) election (T2054 line 100) is paid as elected, its excess past the CDA bearing Part III tax
        // (s. 184(2), Schedule 89 on the wind-up's day).
        Money capital = windUp.findCapitalDividendElected().map(dividends::min).orElse(Money.ZERO);
        // A designation past the dividend less capital is refused once the year is worked (refused()).
        Money eligible = dividends
                .minus(capital)
                .min(windUp.findEligibleDividendDesignated().orElse(Money.ZERO));
        return Split.builder()
                .capitalReturned(capitalReturned)
                .dividends(Dividends.builder()
                        .capital(capital)
                        .eligible(eligible)
                        .nonEligible(dividends.minus(capital).minus(eligible))
                        .build())
                .build();
    }

    @Builder(toBuilder = true)
    private record Split(Money capitalReturned, Dividends dividends) {

        Split {
            requireNonNull(capitalReturned);
            requireNonNull(dividends);
        }
    }

    private static Dividends dividends(WindUpPaidOut out) {
        return Dividends.builder()
                .capital(out.capitalDividend())
                .eligible(out.eligibleDividend())
                .nonEligible(out.nonEligibleDividend())
                .build();
    }

    private static Money change(Dividends a, Dividends b) {
        return a.capital()
                .minus(b.capital())
                .abs()
                .max(a.eligible().minus(b.eligible()).abs())
                .max(a.nonEligible().minus(b.nonEligible()).abs());
    }
}
