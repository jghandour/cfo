package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Held;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Ways;
import com.jagsits.financial.estate.PayoutSplit.PayoutHolder;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OtherHolding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The refund kept settled with the deceased's ways out (RefundKept): every holder's dividends as the corporations pay
 * them, the deceased's holdings first, then the request's other holdings and the outside holders; and the deceased
 * reported with each way's outcome as paid after it.
 */
final class RefundKeptSettling {

    private RefundKeptSettling() {}

    /**
     * The refund kept settled (RefundKept), and the request to ask again where it cuts a deceased's dividends: each
     * deceased's way taken, a cut holding's distributions as paid.
     *
     * @param forgone each deceased's holdings' part of the refund kept (none where it cuts nothing)
     * @param partIII1 each deceased's holdings' part of the Part III.1 tax kept with it
     * @param pastMeans each deceased's holdings' part of what they were to be paid past what the corporations can pay
     * @param paid    each deceased's holdings' distributions as paid
     */
    @Builder(toBuilder = true)
    record Settled(
            boolean cut,
            SharesAtDeathRequest request,
            Map<PersonId, List<Money>> forgone,
            Map<PersonId, List<Money>> partIII1,
            Map<PersonId, List<Money>> pastMeans,
            Map<PersonId, List<SharesAtDeathCalculator.Distribution>> paid,
            List<SharesAtDeath.OtherHolding> others,
            List<Warning> warnings) {

        Settled {
            requireNonNull(request);
            forgone = Maps.copyOf(forgone);
            partIII1 = Maps.copyOf(partIII1);
            pastMeans = Maps.copyOf(pastMeans);
            paid = Maps.copyOf(paid);
            others = List.copyOf(others);
            warnings = List.copyOf(warnings);
        }
    }

    /**
     * What each corporation keeps of its refund where its holders' ways out pay fewer taxable dividends than its
     * wind-up (RefundKept): every holder's dividends, the deceased's their way, the others' their part of the
     * corporation's wind-up the way taken (the 50% solution's limits it for every share of the class, s. 84(2)).
     */
    static Settled settled(
            SharesAtDeathRequest request, Map<CorporationId, CorporateTax> wound, Ways asked, int rounds) {
        var settlement = kept(request, wound, asked.paid(), asked.ways(), rounds);
        var paid = settlement.paid();
        int deceasedPayees = asked.paid().values().stream().mapToInt(List::size).sum();
        var byPerson = new HashMap<PersonId, List<Holding>>();
        request.getHoldings()
                .forEach(h -> byPerson.computeIfAbsent(h.getHolderId(), _ -> new ArrayList<>())
                        .add(h));
        var forgone = new LinkedHashMap<PersonId, List<Money>>();
        var partIII1 = new LinkedHashMap<PersonId, List<Money>>();
        var pastMeans = new LinkedHashMap<PersonId, List<Money>>();
        var dividends = new LinkedHashMap<PersonId, List<SharesAtDeathCalculator.Distribution>>();
        var again = new ArrayList<Holding>();
        boolean cut = false;
        int i = 0;
        for (var entry : asked.paid().entrySet()) {
            var person = entry.getKey();
            var way = getRequired(asked.ways(), person);
            var held = entry.getValue();
            var parts = paid.subList(i, i + held.size());
            i += held.size();
            Money total = parts.stream().map(RefundKept.Paid::off).collect(Money.summing());
            boolean redesignated = false;
            for (int j = 0; j < held.size(); j++) {
                redesignated |=
                        !parts.get(j).dividends().equals(held.get(j).payee(way).paid());
            }
            boolean cutHere = !total.equals(Money.ZERO) || redesignated;
            cut |= cutHere;
            forgone.put(
                    person,
                    parts.stream()
                            .map(p -> cutHere ? p.off().minus(p.partIII1()).minus(p.pastMeans()) : Money.ZERO)
                            .toList());
            partIII1.put(
                    person,
                    parts.stream().map(p -> cutHere ? p.partIII1() : Money.ZERO).toList());
            pastMeans.put(
                    person,
                    parts.stream()
                            .map(p -> cutHere ? p.pastMeans() : Money.ZERO)
                            .toList());
            dividends.put(person, parts.stream().map(RefundKept.Paid::dividends).toList());
            var holdings = getRequired(byPerson, person);
            for (int j = 0; j < holdings.size(); j++) {
                var given = holdings.get(j).withWay(way);
                if (cutHere && !given.isRedeemed()) {
                    given = given.withDistributions(distributions(
                            given.findDistributions().orElse(null), parts.get(j).dividends(), way));
                }
                again.add(given);
            }
        }
        var others = new ArrayList<SharesAtDeath.OtherHolding>();
        for (int j = 0; j < request.getOtherHoldings().size(); j++) {
            var part = paid.get(deceasedPayees + j);
            others.add(SharesAtDeath.OtherHolding.builder()
                    .corporationId(request.getOtherHoldings().get(j).getCorporationId())
                    .paid(part.dividends())
                    .dividendRefundForgone(part.off().minus(part.partIII1()).minus(part.pastMeans()))
                    .partIII1Tax(part.partIII1())
                    .build());
        }
        return Settled.builder()
                .cut(cut)
                .request(request.toBuilder().holdings(again).build())
                .forgone(forgone)
                .partIII1(partIII1)
                .pastMeans(pastMeans)
                .paid(dividends)
                .others(others)
                .warnings(settlement.warnings())
                .build();
    }

    /**
     * What every holder is paid once the refund kept settles with the deceased taking their shares out {@code ways}
     * ({@code held} on the wind-ups they make, Run.onTheWindUps): the deceased's holdings first, in held's order, then
     * the request's other holdings, then the outside holders.
     */
    static RefundKept.Settlement kept(
            SharesAtDeathRequest request,
            Map<CorporationId, CorporateTax> wound,
            Map<PersonId, List<Held>> held,
            Map<PersonId, Way> ways,
            int rounds) {
        var taxes = taxesOf(wound, held, ways);
        var limited = new HashSet<CorporationId>();
        held.forEach((person, holdings) -> {
            if (getRequired(ways, person) == Way.FIFTY_PERCENT_SOLUTION) {
                holdings.forEach(h -> limited.add(h.corporationId()));
            }
        });
        var own = new HashMap<CorporationId, SharesAtDeathCalculator.Distribution>();
        taxes.forEach((id, tax) -> own.put(id, distribution(tax.getWindUp())));
        var payees = new ArrayList<RefundKept.Payee>();
        held.forEach((person, holdings) -> {
            var way = getRequired(ways, person);
            holdings.forEach(h -> payees.add(h.payee(way)));
        });
        for (var other : request.getOtherHoldings()) {
            payees.add(
                    request.redeems(other.getCorporationId())
                            ? unpaid(other)
                            : otherPayee(
                                    request,
                                    other,
                                    getRequired(taxes, other.getCorporationId()).getWindUp()));
        }
        payees.addAll(outsideHolders(request, taxes));
        var years = new HashMap<CorporationId, CorporateTaxYear>();
        request.getCorporations().forEach(c -> years.put(c.getId(), c));
        // A redeeming corporation runs on: it keeps no refund off the price, and pays its other holders nothing.
        var order = new ArrayList<>(
                payersFirst(request).stream().filter(id -> !request.redeems(id)).toList());
        held.forEach((person, holdings) -> {
            if (getRequired(ways, person) == Way.PIPELINE) {
                holdings.forEach(h -> {
                    var p = Objects.requireNonNull(h.pipeline());
                    years.put(p.purchaserCorporationId(), p.purchaserYear());
                    order.add(p.purchaserCorporationId());
                });
            }
        });
        return new RefundKept(request.getYear(), taxes, years, rounds).settle(payees, own, order, limited);
    }

    /**
     * Each corporation's return for the wind-up the deceased's ways out make: the 50% solution's group filing (with its
     * own GRIP, RDTOH, CDA and subsidiaries as filed together) where an estate takes the 50% solution on it, the
     * pipeline group's returns where an estate takes the pipeline, else its plain wind-up.
     */
    private static Map<CorporationId, CorporateTax> taxesOf(
            Map<CorporationId, CorporateTax> wound, Map<PersonId, List<Held>> held, Map<PersonId, Way> ways) {
        var taxes = new LinkedHashMap<>(wound);
        held.forEach((person, holdings) -> {
            var way = getRequired(ways, person);
            if (way == Way.FIFTY_PERCENT_SOLUTION) {
                holdings.forEach(h -> taxes.putAll(h.limitedGroup()));
            } else if (way == Way.PIPELINE) {
                holdings.forEach(
                        h -> taxes.putAll(Objects.requireNonNull(h.pipeline()).group()));
            }
        });
        held.forEach((person, holdings) -> {
            if (getRequired(ways, person) == Way.FIFTY_PERCENT_SOLUTION) {
                holdings.forEach(h -> taxes.put(h.corporationId(), h.limitedTax()));
            }
        });
        return taxes;
    }

    /** Another holder of a corporation redeeming the estate's shares: the redemption pays it nothing. */
    private static RefundKept.Payee unpaid(OtherHolding other) {
        return RefundKept.Payee.builder()
                .corporationId(other.getCorporationId())
                .holderCorporationId(other.findHolderCorporationId().orElse(null))
                .paid(SharesAtDeathCalculator.Distribution.builder()
                        .paidUpCapital(Money.ZERO)
                        .capital(Money.ZERO)
                        .eligible(Money.ZERO)
                        .nonEligible(Money.ZERO)
                        .build())
                .residual(Money.ZERO)
                .residualShare(other.getPayoutRatio())
                .build();
    }

    /** Another holder's part of its corporation's wind-up, by its value and paid-up capital (payout). */
    private static RefundKept.Payee otherPayee(SharesAtDeathRequest request, OtherHolding other, WindUpPaidOut windUp) {
        var part = getRequired(
                PayoutSplit.payout(request, other.getCorporationId(), windUp), PayoutHolder.of(request, other));
        return RefundKept.Payee.builder()
                .corporationId(other.getCorporationId())
                .holderCorporationId(other.findHolderCorporationId().orElse(null))
                .paid(distribution(part.windUp()))
                .residual(part.residual())
                .residualShare(other.getPayoutRatio())
                .build();
    }

    /**
     * What neither a holding nor another holding takes of a corporation's payout, an outside holder's: its part of the
     * wind-up the way taken, by value.
     */
    private static List<RefundKept.Payee> outsideHolders(
            SharesAtDeathRequest request, Map<CorporationId, CorporateTax> taxes) {
        var outside = new ArrayList<RefundKept.Payee>();
        for (var corporation : request.getCorporations()) {
            var id = corporation.getId();
            if (request.redeems(id)) {
                continue;
            }
            var windUp = getRequired(taxes, id).getWindUp();
            var parts = PayoutSplit.payout(request, id, windUp);
            var part = getRequired(parts, PayoutHolder.OUTSIDE);
            if (part.value().isGreaterThan(Money.ZERO)) {
                outside.add(RefundKept.Payee.builder()
                        .corporationId(id)
                        .paid(distribution(part.windUp()))
                        .residual(part.residual())
                        .residualShare(PayoutSplit.outsideShare(request, id))
                        .build());
            }
        }
        return outside;
    }

    /** The request's corporations, each before those holding it. */
    private static List<CorporationId> payersFirst(SharesAtDeathRequest request) {
        var ordered = new LinkedHashSet<CorporationId>();
        for (var corporation : request.getCorporations()) {
            addPayersFirst(corporation.getId(), request, ordered, new HashSet<>());
        }
        return List.copyOf(ordered);
    }

    private static void addPayersFirst(
            CorporationId corporation,
            SharesAtDeathRequest request,
            Set<CorporationId> ordered,
            Set<CorporationId> visiting) {
        if (ordered.contains(corporation) || !visiting.add(corporation)) {
            return;
        }
        request.getOtherHoldings().stream()
                .filter(o ->
                        o.findHolderCorporationId().filter(corporation::equals).isPresent())
                .forEach(held -> addPayersFirst(held.getCorporationId(), request, ordered, visiting));
        ordered.add(corporation);
    }

    /**
     * The deceased with each way's outcome as paid after the refund kept: the way taken's tax from the request asked
     * again, its dividend refund forgone what's kept off the holdings; a way not taken's as settled with the others at
     * their ways taken; the least tax among them.
     */
    static Map<PersonId, SharesAtDeath.Deceased> merged(
            Ways asked,
            Map<PersonId, DeceasedDraft> answered,
            Settled settled,
            Map<PersonId, Map<Way, SharesAtDeath.Outcome>> settledEachWay) {
        var merged = new LinkedHashMap<PersonId, SharesAtDeath.Deceased>();
        asked.deceased().forEach((person, first) -> {
            var way = getRequired(asked.ways(), person);
            var last = getRequired(answered, person);
            var forgone = getRequired(settled.forgone(), person);
            var partIII1 = getRequired(settled.partIII1(), person);
            var paid = getRequired(settled.paid(), person);
            Money kept = Money.sum(forgone);
            Money partIII1Tax = Money.sum(partIII1);
            Money notPaid = Money.sum(getRequired(settled.pastMeans(), person));
            var after = last.outcome(way);
            var outcomes = new EnumMap<Way, SharesAtDeath.Outcome>(Way.class);
            for (var each : first.ways()) {
                outcomes.put(
                        each,
                        each == way
                                ? after.toBuilder()
                                        .dividendRefundForgone(kept)
                                        .partIII1Tax(partIII1Tax)
                                        .toHeirs(first.payout(way)
                                                .minus(kept)
                                                .minus(partIII1Tax)
                                                .minus(notPaid)
                                                .minus(after.taxOnShares()))
                                        .build()
                                : getRequired(getRequired(settledEachWay, person), each));
            }
            var holdings = new LinkedHashMap<CorporationId, SharesAtDeath.Holding>();
            var lastHoldings = last.holdings(way);
            int j = 0;
            for (var entry : first.holdings(way).entrySet()) {
                var h = entry.getValue();
                if (way == Way.PIPELINE) {
                    var reported = Objects.requireNonNull(
                            getRequired(lastHoldings, entry.getKey()).pipeline());
                    var held = Objects.requireNonNull(last.held().get(j).pipeline());
                    h = h.toBuilder()
                            .pipeline(reported.toBuilder()
                                    .paidToEstate(held.paidToEstate(paid.get(j).paidOut()))
                                    .build())
                            .build();
                }
                holdings.put(
                        entry.getKey(),
                        h.toBuilder()
                                .redemption(getRequired(lastHoldings, entry.getKey())
                                        .redemption())
                                .paid(paid.get(j))
                                .dividendRefundForgone(forgone.get(j))
                                .partIII1Tax(partIII1.get(j))
                                .build());
                j++;
            }
            merged.put(
                    person,
                    first.deceased(way, outcomes, last.finalReturnTax(), last.estateReturn()).toBuilder()
                            .holdings(holdings)
                            .build());
        });
        return merged;
    }

    /**
     * A way's outcome with {@code kept} the refund the corporations keep off the shares and {@code partIII1Tax} their
     * Part III.1 tax, its tax as it is.
     */
    static SharesAtDeath.Outcome withKept(SharesAtDeath.Outcome outcome, Money kept, Money partIII1Tax) {
        return outcome.toBuilder()
                .dividendRefundForgone(kept)
                .partIII1Tax(partIII1Tax)
                .toHeirs(
                        payout(outcome).minus(outcome.taxOnShares()).minus(kept).minus(partIII1Tax))
                .build();
    }

    /** What the way's wind-ups pay the shares before what the corporations keep and the tax on them. */
    private static Money payout(SharesAtDeath.Outcome outcome) {
        return outcome.toHeirs()
                .plus(outcome.dividendRefundForgone())
                .plus(outcome.partIII1Tax())
                .plus(outcome.taxOnShares());
    }

    /** The distributions with {@code way}'s as {@code paid}: the request asks the way again. */
    private static SharesAtDeathCalculator.Distributions distributions(
            SharesAtDeathCalculator.@Nullable Distributions existing,
            SharesAtDeathCalculator.Distribution paid,
            Way way) {
        var given = existing == null
                ? SharesAtDeathCalculator.Distributions.builder().build()
                : existing;
        return given.with(way.paidBy(), paid);
    }

    static SharesAtDeathCalculator.Distribution distribution(WindUpPaidOut paid) {
        return SharesAtDeathCalculator.Distribution.builder()
                .paidUpCapital(paid.paidUpCapitalReturned())
                .capital(paid.capitalDividend())
                .eligible(paid.eligibleDividend())
                .nonEligible(paid.nonEligibleDividend())
                .build();
    }

    /** The holding's own part, by the kinds as given: its refund and capital gain the corporation's. */
    static WindUpPaidOut paid(WindUpPaidOut own, SharesAtDeathCalculator.Distribution paid) {
        return own.toBuilder()
                .fundsDistributed(paid.paidOut())
                .paidUpCapitalReturned(paid.paidUpCapital())
                .capitalDividend(paid.capital())
                .eligibleDividend(paid.eligible())
                .nonEligibleDividend(paid.nonEligible())
                .build();
    }
}
