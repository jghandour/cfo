package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Held;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator.EstateIncomeTax;
import com.jagsits.financial.estate.SharesAtDeath.Payout;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A deceased's ways out on {@code held}, each on the household's final returns with the deceased's gain alone,
 * a way's final return filed only where its figures are read: a working outcome whose return no reported figure
 * reads (a holding's own before the co-holders' alignment, a way's before the refund kept settles it, the
 * answered asking's ways not taken) is worked to its gain and never filed (only the reported filings are
 * filed). Each way's outcome worked once, shared by the drafts the joint filing's share makes.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class DeceasedDraft {

    /** What a draft asks of its run: a way's outcome on the holdings, and the estate's T3 the way taken. */
    interface Work {

        /** {@code way}'s outcome of {@code person}'s holdings {@code held}, its final return filed. */
        SharesAtDeath.Outcome outcome(Way way, PersonId person, List<Held> held, PersonalTaxResponse withoutShares);

        /** The estate's T3 {@code way}, its outcome {@code chosen}, beside the deceased's final return. */
        EstateIncomeTax estateReturnTaken(PersonId person, List<Held> held, Way way, SharesAtDeath.Outcome chosen);

        /** Each redeemed class's loss s. 40(3.6) denies with {@code carriedBack} carried back, by holding. */
        List<List<Money>> lossesDenied(List<Held> held, Money carriedBack);
    }

    private static final List<Way> EVERY_WAY = List.of(Way.values());

    /** The ways a deceased whose holdings give no {@code pipeline} can take. */
    private static final List<Way> WAYS_WITHOUT_A_PIPELINE = Arrays.stream(Way.values())
            .filter(w -> w.paidBy() != Payout.PIPELINE)
            .toList();

    /** The ways a deceased with a holding redeemed can take: its dividend elected whole or not, every share bought. */
    private static final List<Way> WAYS_OF_A_REDEMPTION = Arrays.stream(Way.values())
            .filter(w -> w.paidBy() == Payout.WIND_UP)
            .toList();

    private final Work work;
    private final PersonId person;
    private final List<Held> held;
    private final PersonalTaxResponse withoutShares;
    private final @Nullable Way given;
    private final Map<Way, SharesAtDeath.Outcome> outcomes;

    /** The way taken's part of the joint filing's tax, where the deaths' gains were filed together. */
    private final @Nullable Money shared;

    DeceasedDraft(Work work, PersonId person, List<Held> held, PersonalTaxResponse withoutShares, @Nullable Way given) {
        this(work, person, held, withoutShares, given, new EnumMap<>(Way.class), null);
    }

    /** {@code way}'s outcome, its final return filed. */
    SharesAtDeath.Outcome outcome(Way way) {
        var worked = outcomes.get(way);
        if (worked == null) {
            worked = work.outcome(way, person, held, withoutShares);
            outcomes.put(way, worked);
        }
        return worked;
    }

    /** The ways available to this deceased (including {@code PIPELINE} when {@code holding.pipeline} is given). */
    List<Way> ways() {
        if (held.stream().anyMatch(h -> h.redemption() != null)) {
            return WAYS_OF_A_REDEMPTION;
        }
        return held.stream().allMatch(h -> h.pipeline() != null) ? EVERY_WAY : WAYS_WITHOUT_A_PIPELINE;
    }

    /** What the wind-ups pay the estate {@code way}, before tax: no final return filed. */
    Money payout(Way way) {
        return held.stream()
                .map(h -> way == Way.PIPELINE
                        ? Objects.requireNonNull(h.pipeline()).payout()
                        : h.dividendsPaid(way).fundsDistributed())
                .collect(Money.summing());
    }

    /** The way given, else the cheapest (every way's final return filed). */
    Way way() {
        return given == null ? cheapest() : given;
    }

    Way cheapest() {
        return cheapest(all());
    }

    private Map<Way, SharesAtDeath.Outcome> all() {
        var all = new EnumMap<Way, SharesAtDeath.Outcome>(Way.class);
        for (var way : ways()) {
            all.put(way, outcome(way));
        }
        return all;
    }

    /** The tax on the shares on the deceased's final return the way taken: the joint filing's part, else own. */
    Money finalReturnTax() {
        if (shared != null) {
            return shared;
        }
        var chosen = outcome(way());
        return chosen.taxOnShares().minus(chosen.estateTax());
    }

    /** The same, the way taken's part of the joint filing's tax {@code shared}. */
    DeceasedDraft shared(Money shared) {
        return new DeceasedDraft(work, person, held, withoutShares, given, outcomes, shared);
    }

    /** The estate's T3 the way taken, beside its final return. */
    EstateIncomeTax estateReturn() {
        var chosen = outcome(way());
        return work.estateReturnTaken(person, held, way(), chosen);
    }

    /** Each holding as the deceased held it, its corporation's wind-up {@code way}'s. */
    Map<CorporationId, SharesAtDeath.Holding> holdings(Way way) {
        var holdings = new LinkedHashMap<CorporationId, SharesAtDeath.Holding>();
        var denied = held.stream().anyMatch(h -> h.redemption() != null)
                ? work.lossesDenied(held, outcome(way).capitalLossesTransferred())
                : null;
        for (int j = 0; j < held.size(); j++) {
            var h = held.get(j);
            var redemption = h.redemption();
            var distributions =
                    SharesAtDeathCalculator.Distributions.builder().windUp(RefundKeptSettling.distribution(h.windUp()));
            if (redemption == null) {
                distributions.fiftyPercentSolution(RefundKeptSettling.distribution(h.limitedWindUp()));
            } else if (denied != null && !denied.get(j).isEmpty()) {
                redemption = redemption.withLossDenied(denied.get(j));
            }
            var p = h.pipeline();
            SharesAtDeath.Holding.Pipeline pipelineResp = null;
            if (p != null) {
                distributions.pipeline(RefundKeptSettling.distribution(p.purchaserPaid()));
                pipelineResp = SharesAtDeath.Holding.Pipeline.builder()
                        .hardCost(p.hardCost())
                        .adjustedCostBase(p.adjustedCostBase())
                        .note(p.note())
                        .paidUpCapital(p.paidUpCapital())
                        .paidUpCapitalDeducted(p.paidUpCapitalDeducted())
                        .noteRepaid(p.noteRepaid())
                        .purchaserWindUp(p.purchaserWhole())
                        .payoutToEstate(p.payout())
                        .build();
            }
            holdings.put(
                    h.corporationId(),
                    SharesAtDeath.Holding.builder()
                            .proceedsOfDisposition(h.value())
                            .adjustedCostBase(h.adjustedCostBase())
                            .lessDividendsReceived(h.gain().minus(h.value().minus(h.adjustedCostBase())))
                            .capitalGain(h.gain())
                            .distributions(distributions.build())
                            .corporationWindUp(h.corporationWindUp(way))
                            .pipeline(pipelineResp)
                            .redemption(redemption)
                            .build());
        }
        return holdings;
    }

    /** The deceased as reported, taking {@code way} with {@code outcomes}, its tax and T3 as given. */
    SharesAtDeath.Deceased deceased(
            Way way, Map<Way, SharesAtDeath.Outcome> outcomes, Money finalReturnTax, EstateIncomeTax estateReturn) {
        return SharesAtDeath.Deceased.builder()
                .estateReturn(estateReturn)
                .holdings(holdings(way))
                .proceedsOfDisposition(held.stream().map(Held::value).collect(Money.summing()))
                .capitalGain(held.stream().map(Held::gain).collect(Money.summing()))
                .doubleTax(getRequired(outcomes, Way.DOUBLE_TAX))
                .lossCarryBack(getRequired(outcomes, Way.LOSS_CARRY_BACK))
                .fiftyPercentSolution(outcomes.get(Way.FIFTY_PERCENT_SOLUTION))
                .pipeline(outcomes.get(Way.PIPELINE))
                .cheapest(cheapest(outcomes))
                .way(way)
                .finalReturnTax(finalReturnTax)
                .build();
    }

    /** The holdings the ways are worked on. */
    List<Held> held() {
        return held;
    }

    /** The least tax; on a tie, the first in the order of Way. */
    private static Way cheapest(Map<Way, SharesAtDeath.Outcome> outcomes) {
        Money least = outcomes.values().stream()
                .map(SharesAtDeath.Outcome::taxOnShares)
                .min(Comparator.naturalOrder())
                .orElseThrow();
        return Arrays.stream(Way.values())
                .filter(outcomes::containsKey)
                .filter(way ->
                        getRequired(outcomes, way).taxOnShares().minus(least).isZero())
                .findFirst()
                .orElseThrow();
    }
}
