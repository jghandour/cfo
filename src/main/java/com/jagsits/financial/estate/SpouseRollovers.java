package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.ShareLoss;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OtherHolding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The holdings passing to the spouse or a spouse trust (s. 70(6), (6.2)): each one's Schedule 3 row of the shares deemed
 * sold at their value and the cost of all of them to the spouse or the trust, and the request the estate's wind-ups are
 * worked on without them.
 */
final class SpouseRollovers {

    private SpouseRollovers() {}

    /**
     * The request's holdings passing to the estate alone, with the other holdings of the corporations they wind up, each
     * deceased's final return with their rows' gains ({@code gains}), and where each came from in the request.
     *
     * @param holdings the request's index of each of the estate's holdings
     * @param others   the request's index of each of its other holdings
     */
    @Builder
    record ToTheEstate(SharesAtDeathRequest request, List<Integer> holdings, List<Integer> others) {

        ToTheEstate {
            requireNonNull(request);
            holdings = List.copyOf(holdings);
            others = List.copyOf(others);
        }

        /** The estate's refusal on the request's own holdings and other holdings. */
        InvalidRequestException onTheRequest(InvalidRequestException refused) {
            var errors = new ArrayList<ValidationError>();
            for (var error : refused.getErrors()) {
                errors.add(error.withField(
                        reindexed(reindexed(error.field(), "holdings", holdings), "otherHoldings", others)));
            }
            return new InvalidRequestException(errors);
        }

        private static String reindexed(String field, String list, List<Integer> indexes) {
            var matcher = Pattern.compile("^" + list + "\\[(\\d+)]").matcher(field);
            if (!matcher.find()) {
                return field;
            }
            int index = Integer.parseInt(matcher.group(1));
            return list + "[" + indexes.get(index) + "]" + field.substring(matcher.end());
        }
    }

    /** Whether any of the request's holdings passes to the spouse or a spouse trust. */
    static boolean anyToTheSpouse(SharesAtDeathRequest request) {
        return !request.getHoldings().stream().allMatch(request::passesToTheEstate);
    }

    /**
     * Each holding passing to the spouse or a spouse trust, its row, by the deceased in the request's order; {@code
     * valueOf} the value immediately before the death of the holding's shares of its class, asked only where some are
     * deemed sold at it.
     */
    static Map<PersonId, List<SharesAtDeath.RolledOver>> rows(
            SharesAtDeathRequest request, Function<Holding, Money> valueOf) {
        var rows = new LinkedHashMap<PersonId, List<SharesAtDeath.RolledOver>>();
        var holdings = request.getHoldings();
        for (int i = 0; i < holdings.size(); i++) {
            var holding = holdings.get(i);
            if (request.passesToTheEstate(holding)) {
                continue;
            }
            rows.computeIfAbsent(holding.getHolderId(), _ -> new ArrayList<>()).add(row(holding, i, valueOf));
        }
        return rows;
    }

    /**
     * The holding's row: where s. 70(6) applies, the elected shares at their value (s. 70(5), (6.2)) and the rest at
     * their cost (s. 70(6)(d)(ii)), each share's cost the class's pooled cost over its shares (s. 47(1)); where it
     * doesn't, every share at its value (s. 70(5)(a), (b)).
     */
    private static SharesAtDeath.RolledOver row(Holding holding, int index, Function<Holding, Money> valueOf) {
        var elected = holding.findSubsection70_5ElectedShares()
                .orElseThrow(() -> new InvalidRequestException(List.of(ValidationError.of(
                        "holdings[" + index + "].subsection70_5ElectedShares",
                        "must be given: the pure calculation chooses nothing"))));
        var row = SharesAtDeath.RolledOver.builder()
                .corporationId(holding.getCorporationId())
                .shareClassId(holding.findShareClassId().orElse(null))
                .passesTo(holding.getPassesTo())
                .shares(holding.findShares().orElse(null))
                .subsection70_5ElectedShares(elected)
                .rollsOver(holding.rollsOver());
        Money cost = holding.getSharesAdjustedCostBase();
        var atValue = sharesAtValue(holding, elected);
        if (atValue == null) {
            return row.recipientCost(cost).build();
        }
        Money value = valueOf.apply(holding);
        Money proceeds = value.times(atValue);
        Money costOfThem = cost.times(atValue);
        Money rolledCost = cost.minus(costOfThem);
        Money gainOrLoss = proceeds.minus(costOfThem);
        Money less = lessDividendsReceived(holding, gainOrLoss, atValue);
        return row.fairMarketValue(value)
                .proceedsOfDisposition(proceeds)
                .adjustedCostBase(costOfThem)
                .lessDividendsReceived(less)
                .capitalGain(gainOrLoss.plus(less))
                .recipientCost(proceeds.plus(rolledCost))
                .build();
    }

    /**
     * What s. 112(3)(a) takes off the deceased's loss on the shares deemed sold at their value ({@code gainOrLoss}, as
     * the row writes it, a loss negative): the dividends the deceased received on them ({@link #receivedOn}) and, on
     * exchanged shares (s. 112(7)), those carried from the old shares, capped at the elected shares' part of
     * {@code oldShareAdjustedCostBase} ((7)(b)). The parts are working figures, kept exact; the reduction is written
     * at the cent, half up (docs/model/conventions.md, A form's precision).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(7)", name = "Rules where shares exchanged")
    private static Money lessDividendsReceived(Holding holding, Money gainOrLoss, Ratio atValue) {
        WorkingMoney written = gainOrLoss.toWorking();
        WorkingMoney after = ShareLoss.ofAnIndividualOnAnExchangedShare(
                written,
                receivedOn(
                        holding.findElectedSharesCapitalDividendsReceived().orElse(null),
                        holding.getCapitalDividendsReceived(),
                        atValue),
                receivedOn(
                        holding.findElectedSharesTaxableDividendsReceived().orElse(null),
                        holding.getTaxableDividendsReceived(),
                        atValue),
                holding.getOldShareCapitalDividendsReceived().toWorking().times(atValue),
                holding.getOldShareTaxableDividendsReceived().toWorking().times(atValue),
                holding.findOldShareAdjustedCostBase()
                        .orElse(Money.ZERO)
                        .toWorking()
                        .times(atValue));
        return after.minus(written).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * The dividends received on the shares deemed sold at their value ({@code atValue} of the class's): the elected
     * shares' as given ({@code elected}: s. 112(3)(a) counts those "on the share", s. 47(1) pooling the cost alone);
     * else their part of the class's {@code received} (a convention, docs/model/shares-at-death.md), all of it where
     * every share is.
     */
    private static WorkingMoney receivedOn(@Nullable Money elected, Money received, Ratio atValue) {
        return elected != null ? elected.toWorking() : received.toWorking().times(atValue);
    }

    /**
     * The part of the class's shares deemed sold at their value: all of them where s. 70(6) doesn't apply, else the
     * elected over the shares; null where none are.
     */
    private static @Nullable Ratio sharesAtValue(Holding holding, BigDecimal elected) {
        if (!holding.rollsOver()) {
            return Ratio.ONE;
        }
        if (elected.signum() == 0) {
            return null;
        }
        return Ratio.of(elected, holding.findShares().orElseThrow());
    }

    /**
     * Each deceased's Schedule 3 Part 3 totals (lines 13199, 13200): their estate holdings' ({@code deceased}, the
     * return as first filed) and their rows passing to the spouse, the deceased with an estate holding first.
     */
    static Map<PersonId, SharesAtDeath.Schedule3> schedule3(
            Map<PersonId, SharesAtDeath.Deceased> deceased, Map<PersonId, List<SharesAtDeath.RolledOver>> rows) {
        var people = new LinkedHashSet<PersonId>(deceased.keySet());
        people.addAll(rows.keySet());
        var totals = new LinkedHashMap<PersonId, SharesAtDeath.Schedule3>();
        for (var person : people) {
            var estate = deceased.get(person);
            var rolled = rows.getOrDefault(person, List.of());
            Money proceeds = rolled.stream()
                    .map(r -> r.proceedsOfDisposition() == null ? Money.ZERO : r.proceedsOfDisposition())
                    .collect(Money.summing());
            Money gain = rolled.stream().map(SharesAtDeath.RolledOver::gain).collect(Money.summing());
            if (estate != null) {
                proceeds = proceeds.plus(estate.proceedsOfDisposition());
                gain = gain.plus(estate.capitalGain());
            }
            totals.put(
                    person,
                    SharesAtDeath.Schedule3.builder()
                            .sharesProceeds(proceeds)
                            .sharesGainOrLoss(gain)
                            .build());
        }
        return totals;
    }

    /** Each deceased's rows' gains, summed: their part of the final return's Schedule 3 line 13200. */
    static Map<PersonId, Money> gains(Map<PersonId, List<SharesAtDeath.RolledOver>> rows) {
        var gains = new LinkedHashMap<PersonId, Money>();
        rows.forEach((person, list) -> gains.put(
                person, list.stream().map(SharesAtDeath.RolledOver::gain).collect(Money.summing())));
        return gains;
    }

    /**
     * The request the estate's wind-ups are worked on: its holdings passing to the estate, the other holdings of the
     * corporations those name (the rest the spouse's own shares, wound up by no one here), and the final returns with
     * the rows' gains, which every filing of the estate's ways takes as the household's own.
     */
    static ToTheEstate toTheEstate(SharesAtDeathRequest request, Map<PersonId, Money> gains) {
        var holdings = new ArrayList<Holding>();
        var holdingIndexes = new ArrayList<Integer>();
        var woundUp = new HashSet<>(
                request.getCorporations().stream().map(c -> c.getId()).toList());
        for (int i = 0; i < request.getHoldings().size(); i++) {
            var holding = request.getHoldings().get(i);
            if (request.passesToTheEstate(holding)) {
                holdings.add(holding);
                holdingIndexes.add(i);
            }
        }
        var others = new ArrayList<OtherHolding>();
        var otherIndexes = new ArrayList<Integer>();
        for (int i = 0; i < request.getOtherHoldings().size(); i++) {
            var other = request.getOtherHoldings().get(i);
            if (woundUp.contains(other.getCorporationId())) {
                others.add(other);
                otherIndexes.add(i);
            }
        }
        var returns = request.getFinalReturns();
        var withGains = returns.withPeople(returns.getPeople().stream()
                .map(p ->
                        p.withSharesGainOrLoss(p.getSharesGainOrLoss().plus(gains.getOrDefault(p.getId(), Money.ZERO))))
                .toList());
        return ToTheEstate.builder()
                .request(request.toBuilder()
                        .holdings(holdings)
                        .otherHoldings(others)
                        .finalReturns(withGains)
                        .build())
                .holdings(holdingIndexes)
                .others(otherIndexes)
                .build();
    }

    /**
     * The estate's other holdings back in the request's order, each of a corporation the request doesn't wind up (the
     * spouse's own shares) paid nothing here.
     */
    static List<SharesAtDeath.OtherHolding> others(
            SharesAtDeathRequest request, ToTheEstate estate, List<SharesAtDeath.OtherHolding> paid) {
        var all = new ArrayList<SharesAtDeath.OtherHolding>();
        for (int i = 0; i < request.getOtherHoldings().size(); i++) {
            int at = estate.others().indexOf(i);
            all.add(
                    at >= 0
                            ? paid.get(at)
                            : SharesAtDeath.OtherHolding.builder()
                                    .corporationId(
                                            request.getOtherHoldings().get(i).getCorporationId())
                                    .paid(SharesAtDeathCalculator.Distribution.builder()
                                            .paidUpCapital(Money.ZERO)
                                            .capital(Money.ZERO)
                                            .eligible(Money.ZERO)
                                            .nonEligible(Money.ZERO)
                                            .build())
                                    .dividendRefundForgone(Money.ZERO)
                                    .partIII1Tax(Money.ZERO)
                                    .build());
        }
        return all;
    }
}
