package com.jagsits.financial.estate;

import static com.jagsits.financial.estate.SharesAtDeathTestUtils.corporation;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.holding;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.pipelineNoteLimit;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.plainWindUpOf;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.stored;
import static com.jagsits.financial.estate.SharesAtDeathTestUtils.withHolding;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.specification.Generators;
import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.*;
import com.jagsits.financial.corporate.tax.CorporateInvestmentIncome;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.NotionalAccounts;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Estate;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaim;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaimShare;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.LifeInsurancePolicy;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Engine properties of shares at death: monotonicity, continuity, and post-mortem pipeline bounds. */
class SharesAtDeathPropertiesTest implements WithAssertions {

    private static final PersonId PERSON = PersonId.of("person");
    private static final PersonId SPOUSE = PersonId.of("spouse");
    private static final CorporationId CORP = CorporationId.of("corporation");
    private static final CorporationId PIPELINE_CORP = CorporationId.of("pipeline");
    private static final PolicyId POLICY = PolicyId.of("policy");

    /**
     * More cash in the corporation is more value at death (s. 70(5)(a)) and more paid out: the double tax never leaves
     * less tax on the shares (a larger gain on the final return, more dividends in the estate, taxed at rates that only
     * rise). But for a cliff the law makes: an eligible dividend's credit is more than the tax on it in the lowest
     * brackets (s. 82(1)(b)(ii)'s 38% gross-up and s. 121(b)'s 6/11 of it, 15.0198% of the grossed-up amount against s.
     * 117(2)'s 14%; Ontario's 10% against 5.05%), and being non-refundable it absorbs the tax on the estate's other
     * income (an estate with $0.08 of other income, its T3 $0.0152, and $27.28 of eligible dividends more, nil). And a
     * capital dividend is no one's income (s. 83(2)): the estate's cost is the shares' value immediately before the
     * death, without the proceeds a policy on the deceased brings (s. 70(5)(b), (5.3)), so a payout within the paid-up
     * capital returns those proceeds to the estate as a capital gain, while more cash pays past the paid-up capital a
     * deemed dividend (s. 84(2)) the capital dividend account (the proceeds' credit, s. 89(1) "capital dividend
     * account" (d)) makes a capital dividend, the estate's gain a loss the dividend then grinds (s. 112(3.2)): less tax
     * ({@link #aCapitalDividendCanLeaveLessTax}; seeds -9175355229612247754 and 5601517565331019661 found it). Not
     * only the proceeds the death brings put the estate's cost under the paid-up capital returned: a wind-up years
     * after the death returns what the corporation earned and its policies gained since, the same gain the richer
     * payout's capital dividend turns to a ground loss ({@link #aLaterWindUpCanLeaveLessTax}; seed
     * -7146276080866748203 found it). Where the cost is at least the paid-up capital returned, the estate has no gain
     * to lose, and more capital dividends are more of what the shares are worth. So the double tax is held to it only
     * where the richer wind-up pays no more eligible dividends (s. 89(14)) and the paid-up capital the wind-up returns
     * the estate is at most its cost. Where a co-holder dying too takes the 50% solution, its s. 83(2) election sets
     * the corporation's capital dividend, and the rest of a richer payout is designated eligible within the GRIP (s.
     * 89(14)) though the plain wind-up the guard reads pays none: the same cliff, out of the guard's sight, so where
     * the wind-up the co-holder's 50% solution takes designates more eligible dividend, those are left out too
     * ({@link #aCoHoldersFiftyPercentSolutionCanPayEligibleDividends}; seed 6598130149946579446 found it).
     *
     * <p>The Acts' tax is held to it, the returns' written tax only past their cents: the T1, ON428 and T3 are filed at
     * the cent, line by line, and the Acts don't round, so a cent more income can leave the written tax a cent lower
     * ({@link #aCentMoreCanBeACentLess}). So more is ten dollars or more, whole: where any tax is payable it rises by
     * more than the lines' cents can take off, at the least about seven cents a dollar (the final return's lowest rate
     * on half the gain, s. 117(2)(a)'s 14% under s. 38(a); the estate's on a non-eligible dividend, 14% and Ontario's
     * 5.05% on s. 82(1)(b)(i)'s 115% less s. 121(a)'s 9.0301% and Ontario's 2.9863% of it, 8.09 cents), seventy at ten
     * dollars; where the credits absorb it, nil for both.
     */
    @Property(tries = Tries.NORMAL)
    void moreValueNeverLessTax(@ForAll("cases") SharesAtDeathRequest drawn, @ForAll("amounts") BigDecimal more) {
        var c = withHolding(
                drawn,
                h -> h.toBuilder()
                        .way(SharesAtDeath.Way.DOUBLE_TAX)
                        .fiftyPercentSolutionCapitalDividend(
                                h.findFiftyPercentSolutionCapitalDividend().isPresent() ? Money.ZERO : null)
                        .pipeline(null)
                        .build());
        var richer = withMoreCash(c, Money.of(more));
        if (richer.getHoldings()
                        .getFirst()
                        .findFiftyPercentSolutionCapitalDividend()
                        .isEmpty()
                && plainWindUpOf(richer.getYear(), richer.getCorporations().getFirst())
                        .capitalDividend()
                        .isPositive()) {
            richer = withHolding(richer, h -> h.withFiftyPercentSolutionCapitalDividend(Money.ZERO));
        }
        var calculatedC = SharesAtDeathTestUtils.calculate(c);
        var calculatedRicher = SharesAtDeathTestUtils.calculate(richer);
        var windUp = plainWindUp(calculatedC);
        var richerWindUp = plainWindUp(calculatedRicher);
        Assume.that(richerWindUp.eligibleDividend().compareTo(windUp.eligibleDividend()) <= 0);
        // No gain for a capital dividend to turn into a ground loss: the estate's cost (the value at death, s.
        // 70(5)(b)) at least the paid-up capital the wind-up returns it.
        var holdingC = holding(calculatedC);
        Assume.that(holdingC.distributions()
                        .get(SharesAtDeath.Payout.WIND_UP)
                        .paidUpCapital()
                        .compareTo(holdingC.proceedsOfDisposition())
                <= 0);
        var way = SharesAtDeath.Way.DOUBLE_TAX;
        assertThat(outcome(calculatedRicher, way).taxOnShares())
                .isGreaterThanOrEqualTo(outcome(calculatedC, way).taxOnShares());
    }

    /**
     * No jump: a dollar more cash moves each way's tax on the shares by less than that dollar. No threshold of these
     * Acts puts a step in the tax (the loss carry-back's stop-loss limit is a kink, not a step), and no rate of them,
     * nor the final return's on the gain and the estate's on the dividends together, reaches 100% (Ontario's top rates
     * in 2026: 26.76% of a capital gain, 47.74% of a non-eligible dividend). But for the step the T2 makes: its
     * dividend refund (s. 129(1), T2 line 784) is written in whole dollars, so more cash can bring a dollar more refund
     * than it earns, and a dollar more paid out ({@link #aDollarOfRefundIsAStep}); where distributions are given, the
     * refund the corporation keeps off them steps with the same line, and the value at death's own wind-up and a
     * pipeline's NewCo have their own. A wind-up pays out what its year leaves, its lines in dollars, so NewCo's payout
     * steps by whole dollars too: a dollar more of value can pay out two (and its gain a dollar less, the capital
     * dividend half a dollar less, so the estate's dividends $2.50 more). So each way's tax is held to it only where its
     * wind-up's refund, the refund kept and the value's refund are the same dollar for both, and a pipeline's to less
     * than what more NewCo pays out, where that's past the dollar (no rate reaches 100% of what's paid out).
     */
    @Property(tries = Tries.NORMAL)
    void noJump(@ForAll("cases") SharesAtDeathRequest c) {
        var richer = withMoreCash(c, Money.DOLLAR);
        var calculatedC = SharesAtDeathTestUtils.calculate(c);
        var calculatedRicher = SharesAtDeathTestUtils.calculate(richer);
        var holdingC = holding(calculatedC);
        var holdingRicher = holding(calculatedRicher);
        // The value at death's own wind-up (s. 70(5)(a), (5.3): its policies at their cash surrender value) refunds on
        // its own line: where it steps, the value rises by more than the dollar.
        Assume.that(holdingRicher
                        .proceedsOfDisposition()
                        .minus(holdingC.proceedsOfDisposition())
                        .compareTo(Money.DOLLAR)
                <= 0);
        boolean unelected = c.getHoldings()
                .getFirst()
                .findFiftyPercentSolutionCapitalDividend()
                .isEmpty();
        var plainC = plainWindUp(calculatedC);
        var plainRicher = plainWindUp(calculatedRicher);
        for (var way : SharesAtDeath.Way.values()) {
            if (way == SharesAtDeath.Way.FIFTY_PERCENT_SOLUTION && unelected) {
                continue;
            }
            if (way == SharesAtDeath.Way.PIPELINE && holdingC.pipeline() == null) {
                continue;
            }
            if (!sameRefundForWay(way, plainC, plainRicher, holdingC, holdingRicher)) {
                continue;
            }
            var before = outcome(calculatedC, way);
            var after = outcome(calculatedRicher, way);
            if (!after.dividendRefundForgone().equals(before.dividendRefundForgone())) {
                continue;
            }
            var bound = way == SharesAtDeath.Way.PIPELINE
                    ? Money.DOLLAR.max(purchaserPaidOutMore(holdingC, holdingRicher))
                    : Money.DOLLAR;
            assertThat(after.taxOnShares().minus(before.taxOnShares()).abs())
                    .as("%s", way)
                    .isLessThan(bound);
        }
    }

    /**
     * The step {@link #noJump} leaves out: $10,000.49 of cash and $10,000 of non-eligible RDTOH, $100 of paid-up
     * capital, a cent more cash takes the refund's line from $6,154 to $6,155 (38 1/3% of the non-eligible dividends,
     * s. 129(1)(a)(ii)(A)(I), written to the dollar, half up), a dollar and a cent more paid out, and the tax on the
     * shares up $0.19.
     */
    @Test
    void aDollarOfRefundIsAStep() {
        var c = refunding(Money.of("10000.49"));
        var richer = withMoreCash(c, Money.CENT);
        var respC = SharesAtDeathTestUtils.calculate(c);
        var respRicher = SharesAtDeathTestUtils.calculate(richer);
        assertThat(plainWindUp(respC).dividendRefund()).isEqualTo(Money.of("6154"));
        assertThat(plainWindUp(respRicher).dividendRefund()).isEqualTo(Money.of("6155"));
        var way = SharesAtDeath.Way.DOUBLE_TAX;
        assertThat(outcome(respC, way).taxOnShares()).isEqualTo(Money.of("2542.11"));
        assertThat(outcome(respRicher, way).taxOnShares()).isEqualTo(Money.of("2542.30"));
    }

    /**
     * The cents {@link #moreValueNeverLessTax} steps past: $20,000.16 of cash and $100 of paid-up capital, the estate
     * paid $19,900.16 of non-eligible dividends, its T3's tax $1,609.66; a cent more cash, its written tax $1,609.65,
     * the Acts' up 0.08 of a cent; ten dollars more, $1,610.47. The final return's tax nil (T1 line 42000 and ON428
     * line 90: its credits absorb the gain's).
     */
    @Test
    void aCentMoreCanBeACentLess() {
        var way = SharesAtDeath.Way.DOUBLE_TAX;
        var c = paying(Money.of("20000.16"));
        var respC = SharesAtDeathTestUtils.calculate(c);
        var respCent = SharesAtDeathTestUtils.calculate(withMoreCash(c, Money.CENT));
        var respTen = SharesAtDeathTestUtils.calculate(withMoreCash(c, Money.of("10")));
        assertThat(outcome(respC, way).taxOnShares()).isEqualTo(Money.of("1609.66"));
        assertThat(outcome(respCent, way).taxOnShares()).isEqualTo(Money.of("1609.65"));
        assertThat(outcome(respTen, way).taxOnShares()).isEqualTo(Money.of("1610.47"));
        assertThat(outcome(respC, way).finalReturn().netFederalTax()).isEqualTo(Money.ZERO);
        assertThat(outcome(respC, way).finalReturn().provincial().total()).isEqualTo(Money.ZERO);
    }

    /**
     * The fall {@link #moreValueNeverLessTax} leaves out (seed -9175355229612247754 found it), worked by hand before
     * the engine ran. Alex dies June 30, 2026, holding all of a corporation (his cost $1,000, paid-up capital $20,000,
     * a $50,000 capital dividend account) that owns a policy on his life: its cash surrender value $100, its $10,000 of
     * proceeds received on the death, $9,800 over its $200 basis credited to the account. With $2,000 of cash besides,
     * the shares are worth $2,100 immediately before the death (s. 70(5.3): the policy at its cash surrender value, not
     * the proceeds), the final return's $1,100 gain under its credits; the wind-up returns its $12,000 as paid-up
     * capital, no dividend (s. 84(2)), so the estate, its cost $2,100 (s. 70(5)(b)), has a $9,900 gain, $4,950 taxable:
     * 14% federal and 5.05% Ontario, $942.98. With $20,000 more cash, the shares are worth $22,100 (the final return's
     * $21,100 gain, $10,550 taxable, still under its credits), and the wind-up pays $32,000: $20,000 of paid-up capital
     * and a $12,000 deemed dividend, all a capital dividend (s. 83(2), within the account); the estate's $2,100 loss
     * (its $20,000 of proceeds, s. 84(2) taking the dividend off, against its $22,100 cost) is reduced by s.
     * 112(3.2)(a): the lesser of the $12,000 capital dividend and the $2,100 loss, less, the estate a graduated rate
     * estate in its first year, (iii)'s half the lesser of the $2,100 loss and the final return's $21,100 gain on the
     * shares, $1,050; so reduced by $1,050 to $1,050, which the estate has no gain to use. The dividend is no one's
     * income: nil.
     */
    @Test
    void aCapitalDividendCanLeaveLessTax() {
        var way = SharesAtDeath.Way.DOUBLE_TAX;
        var c = insured(Money.of("2000"));
        var richer = insured(Money.of("22000"));
        var respC = SharesAtDeathTestUtils.calculate(c);
        var respRicher = SharesAtDeathTestUtils.calculate(richer);
        assertThat(plainWindUp(respC).capitalDividend()).isEqualTo(Money.ZERO);
        assertThat(plainWindUp(respRicher).capitalDividend()).isEqualTo(Money.of("12000"));
        assertThat(outcome(respC, way).taxOnShares()).isEqualTo(Money.of("942.98"));
        assertThat(outcome(respRicher, way).taxOnShares()).isEqualTo(Money.ZERO);
        assertThat(outcome(respRicher, way).estateDisposition().stopLossReduction())
                .isEqualTo(Money.of("1050"));
        assertThat(outcome(respRicher, way).estate().netCapitalLoss()).isEqualTo(Money.of("525"));
    }

    /**
     * The fall a later wind-up brings (seed -7146276080866748203 found it; the fixture {@code
     * more-value-less-tax.json}). Alex dies October 10, 2034, the corporation wound up three years later, grown since:
     * its subsidiary's policy, on a life not at arm's length with Alex, at its $2,475.23 cash surrender value at the
     * death (s. 70(5.3)), distributed at its $12,950.10 value, and three years' income. The shares are worth $49,372.93
     * at the death, the estate's cost (s. 70(5)(b)); the wind-up returns $59,289.53, all paid-up capital (no dividend,
     * s. 84(2)), so the estate has a $9,916.60 gain, half of it taxable: $944.55 of tax on its T3 over the tax on its
     * other income. With $108,938 more cash, the shares are worth $158,310.93 and the wind-up pays $168,227.53: its
     * $100,979.15 of paid-up capital and a $67,248.38 deemed dividend, all a capital dividend (s. 83(2), within the
     * account the subsidiary's gains fill). The estate's $57,331.78 loss is ground whole by that dividend (s.
     * 112(3.2)(a); (iii)'s carve-out nil, the final return's a loss on the shares, not a gain), and the dividend is no
     * one's income: the estate's tax on the shares nil, the final return's unchanged, the tax on the shares down
     * $944.55.
     *
     * <p>The final return (2034, inflation nil: 2027's tables, worked again when they were published, 2026-12-16), the double tax's filing claiming $0.01 of 2024's $0.02
     * net capital loss and none of the year's own. Alex's $115,605.29 of other income and a $200,000 gain on other
     * property, beside the shares' $1,723,864.42 loss ($1,773,237.35 cost less the $49,372.93 value at death), so
     * Schedule 3's net -$1,523,864.42 (the $200,000 the other property's): s. 3(b)'s taxable capital gains nil, net
     * income $115,605.29. The year's own $761,932.21 net capital loss deducts nothing: s. 111(3)(b)(ii) bars it until
     * the deductible net capital losses of preceding years have been deducted, and $0.01 of 2024's is left (s. 111(2)
     * reads (1)(b) as "all taxation years", 2024's deductible against any income); the filing gives it nil. Taxable
     * income $115,605.28: federal $8,406.16 + 20.5% of $55,561.28, $19,796.22, less 14% of the $16,879 basic personal
     * amount, $17,433.16; Ontario $2,778.66 + $5,034.88 + 11.16% of $5,556.28, $8,433.62, less 5.05% of $13,261, basic
     * tax $7,763.94, surtax $364.79 + $57.94, health premium $750: $8,936.67; $26,369.83. Without the shares (the
     * household's filing, $0.02 claimed): net income $215,605.29, taxable $215,605.27; federal $46,433.12 less 14% of
     * the basic personal amount phased out to $16,258.71 ($1,665 × $29,448.29 / $79,046 off), $44,156.90; Ontario
     * $20,249.67 less $669.68, $19,579.99, surtax $2,728.00 + $4,311.72, health premium $900: $27,519.71; $71,676.61.
     * The final return's change -$45,306.78, the same with $108,938 more cash (the shares' $1,614,926.42 loss still
     * past the gain): the tax on the shares -$44,362.23, and -$45,306.78 richer, $944.55 less.
     */
    @Test
    void aLaterWindUpCanLeaveLessTax() throws IOException {
        var c = stored("more-value-less-tax.json");
        var richer = withMoreCash(c, Money.of("108938"));
        var way = SharesAtDeath.Way.DOUBLE_TAX;
        var respC = SharesAtDeathTestUtils.calculate(c);
        var respRicher = SharesAtDeathTestUtils.calculate(richer);
        var holdingC = holding(respC);
        var holdingRicher = holding(respRicher);
        assertThat(holdingC.proceedsOfDisposition()).isEqualTo(Money.of("49372.93"));
        assertThat(holdingC.distributions().get(SharesAtDeath.Payout.WIND_UP).paidUpCapital())
                .isEqualTo(Money.of("59289.53"));
        assertThat(holdingRicher
                        .distributions()
                        .get(SharesAtDeath.Payout.WIND_UP)
                        .capital())
                .isEqualTo(Money.of("67248.38"));
        var outC = outcome(respC, way);
        var outRicher = outcome(respRicher, way);
        assertThat(outC.estateTax()).isEqualTo(Money.of("944.55"));
        assertThat(outRicher.estateTax()).isEqualTo(Money.ZERO);
        assertThat(outRicher.estateDisposition().stopLossReduction()).isEqualTo(Money.of("57331.78"));
        assertThat(outC.capitalGain()).isEqualTo(Money.of("-1723864.42"));
        assertThat(outC.taxOnShares()).isEqualTo(Money.of("-44362.23"));
        assertThat(outRicher.taxOnShares()).isEqualTo(Money.of("-45306.78"));
    }

    /**
     * The fall a co-holder's 50% solution brings (the shares-at-death design's F43, in the history: seed
     * 6598130149946579446, shrunk; the fixture {@code f43.json}), its consequence worked by hand before the engine ran.
     * Alex and Sam die the same day holding 16% and 84% of a corporation, Sam's estate taking the 50% solution, its s.
     * 83(2) election (T2054 line 100) $113,678.21 given where it pays out; the corporation winds up in a later year.
     * Alex's estate has $509.04 of other income, its T3 at the graduated rates: 14% federal ($71.27) and 5.05% Ontario
     * ($25.71), $96.98. With no cash the wind-up pays nothing, Alex's estate keeps that tax. With $161,562 more, it
     * pays out $145,478.00: $151.15 of paid-up capital, the $113,678.21 capital dividend Sam's election sets, the
     * $31,648.64 rest an eligible dividend (within the GRIP, s. 89(14)). Alex's estate is paid $5,063.78 of it,
     * grossed up 38% (s. 82(1)(b)(ii)) to $6,988.02: its taxable income $7,497.06, federal tax $1,049.59 against a
     * dividend tax credit of 6/11 of the gross-up (s. 121(b)), 15.0198% of $6,988.02, $1,049.60, so nil; Ontario's
     * $378.60 against its 10% credit, $698.80, nil. The credit is non-refundable but absorbs the tax on the other
     * income too, so the estate's tax falls by $96.98, and Alex's tax on the shares with it: $28,455.55 to $28,358.57
     * (the final return's gain unchanged, its value at death the corporation as it stood then; on 2027's tables, a
     * cent more each than on 2026's).
     */
    @Test
    void aCoHoldersFiftyPercentSolutionCanPayEligibleDividends() throws IOException {
        var c = stored("f43.json");
        // Sam's election is given where the wind-up pays out (none is where it distributes nothing).
        var richer = withMoreCash(c, Money.of("161562"));
        var holdings = richer.getHoldings().stream()
                .map(h -> SPOUSE.equals(h.getHolderId())
                        ? h.withFiftyPercentSolutionCapitalDividend(Money.of("113678.21"))
                        : h)
                .toList();
        richer = richer.withHoldings(holdings);
        var way = SharesAtDeath.Way.DOUBLE_TAX;
        var outC = outcome(SharesAtDeathTestUtils.calculate(c), way);
        var outRicher = outcome(SharesAtDeathTestUtils.calculate(richer), way);
        assertThat(outC.estate().totalTax()).isEqualTo(Money.of("96.98"));
        assertThat(outRicher.estate().totalTax()).isEqualTo(Money.ZERO);
        assertThat(outC.taxOnShares()).isEqualTo(Money.of("28455.55"));
        assertThat(outRicher.taxOnShares()).isEqualTo(Money.of("28358.57"));
    }

    /**
     * Under a pipeline, searching the promissory note for {@code MOST_TO_ESTATE} never leaves heirs less than issuing
     * the full note limit ({@code UP_TO_THE_HARD_COST}), half of it, or none at all. A tenth of the usual tries: each
     * runs the note search, its derivations checked against filing, and three notes given.
     */
    @Property(tries = Tries.NORMAL / 10)
    void mostToEstatePipelineNoteNeverLeavesLessThanEndpoints(@ForAll("noteSearchCases") SharesAtDeathRequest c) {
        var response = SharesAtDeathTestUtils.derivedWindUpsChecked()
                .calculate(SharesAtDeathTestUtils.normalizer().normalize(c));
        assertThat(response.warnings().stream().map(Warning::code).toList())
                .doesNotContain("CAPITAL_DIVIDEND_NOT_SETTLED");
        var pipeline = SharesAtDeath.Way.PIPELINE;
        Money best = outcome(response, pipeline).toHeirs();
        Money limit = pipelineNoteLimit(response);
        for (Money candidate : List.of(
                Money.ZERO,
                Money.of(limit.amount().multiply(new BigDecimal("0.5")).setScale(2, RoundingMode.FLOOR)),
                limit)) {
            var fixed = withHolding(
                    c, h -> h.withPipeline(h.findPipeline().orElseThrow().withNote(candidate)));
            assertThat(outcome(SharesAtDeathTestUtils.calculate(fixed), pipeline)
                            .toHeirs())
                    .as("note %s vs searched", candidate)
                    .isLessThanOrEqualTo(best);
        }
    }

    /**
     * With no NewCo dividend refund, no capital dividends, and no DTC absorption, repaying the note outside winding up
     * ({@code distributedOnWindingUp: false}) never pays more tax or leaves less to heirs than distributing it on the
     * winding up under s. 84(2) ({@code distributedOnWindingUp: true}), past what the returns' lines written to the
     * cent move them.
     */
    @Property(tries = Tries.NORMAL)
    void payingNoteOutsideWindingUpNeverCostsHeirsMoreWithoutRefunds(
            @ForAll("withoutRefundPipelineCases") SharesAtDeathRequest c) {
        var pipeline = SharesAtDeath.Way.PIPELINE;
        var distributed = withHolding(
                c,
                h -> h.toBuilder()
                        .way(pipeline)
                        .fiftyPercentSolutionCapitalDividend(null)
                        .pipeline(h.findPipeline().orElseThrow().withDistributedOnWindingUp(true))
                        .build());
        var distResp = SharesAtDeathTestUtils.calculate(distributed);
        var distWindUp = requireNonNull(holding(distResp).pipeline()).purchaserWindUp();
        Assume.that(distWindUp.dividendRefund().isZero()
                && distWindUp.capitalDividend().isZero()
                && distWindUp.eligibleDividend().isZero());
        var outside = withHolding(
                distributed, h -> h.withPipeline(h.findPipeline().orElseThrow().withDistributedOnWindingUp(false)));
        var outResp = SharesAtDeathTestUtils.calculate(outside);
        var distOut = outcome(distResp, pipeline);
        var outOut = outcome(outResp, pipeline);
        // Each estate's return writes its federal and its provincial tax to the cent, so the two ways' taxes are
        // compared within a cent of each (the 20,000-case run's seed 6374506022534433415, try 62: a note of two cents,
        // the T3's tax $8,928.08 outside the winding-up and $8,928.07 on it).
        Money written = Money.of("0.02");
        assertThat(outOut.taxOnShares())
                .isLessThanOrEqualTo(distOut.taxOnShares().plus(written));
        assertThat(outOut.toHeirs()).isGreaterThanOrEqualTo(distOut.toHeirs().minus(written));
    }

    /** The corporation of {@link #aCapitalDividendCanLeaveLessTax} with {@code cash} besides the policy's proceeds. */
    private static SharesAtDeathRequest insured(Money cash) {
        LocalDate death = LocalDate.parse("2026-06-30");
        Money proceeds = Money.of("10000");
        Money basis = Money.of("200");
        var corporation = CorporateTaxYear.builder()
                .id(CORP)
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(death.plusDays(1))
                .opening(Opening.builder()
                        .notional(NotionalAccounts.builder()
                                .grip(Money.ZERO)
                                .eligibleRdtoh(Money.ZERO)
                                .nonEligibleRdtoh(Money.ZERO)
                                .cda(Money.of("50000"))
                                .cdaNetGains(Money.of("50000"))
                                .cdaLifeInsurance(Money.ZERO)
                                .cdaCapitalDividendsReceived(Money.ZERO)
                                .cdaCapitalDividendsPaid(Money.ZERO)
                                .build())
                        .build())
                .lifeInsurance(List.of(CorporateLifeInsurance.builder()
                        .id(POLICY)
                        .date(death)
                        .proceeds(proceeds)
                        .adjustedCostBasis(basis)
                        .build()))
                .windUp(WindUpYear.builder()
                        .cash(cash.plus(proceeds))
                        .paidUpCapital(Money.of("20000"))
                        .build())
                .build();
        return SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .couple(false)
                        .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                .id(PERSON)
                                .age(70)
                                .otherIncome(Money.ZERO)
                                .dateOfDeath(death)
                                .build()))
                        .build())
                .corporations(List.of(corporation))
                .holdings(List.of(Holding.builder()
                        .holderId(PERSON)
                        .corporationId(CORP)
                        .way(SharesAtDeath.Way.DOUBLE_TAX)
                        .sharesAdjustedCostBase(Money.of("1000"))
                        .build()))
                .estates(List.of(Estate.builder()
                        .deceasedId(PERSON)
                        .otherIncome(Money.ZERO)
                        .build()))
                .lifeInsurancePolicies(List.of(LifeInsurancePolicy.builder()
                        .corporationId(CORP)
                        .insuredId(PERSON)
                        .cashSurrenderValue(Money.of("100"))
                        .adjustedCostBasis(basis)
                        .lifeInsuranceId(POLICY)
                        .build()))
                .build();
    }

    private static SharesAtDeathRequest paying(Money cash) {
        LocalDate death = LocalDate.parse("2026-02-28");
        return SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .couple(false)
                        .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                .id(PERSON)
                                .age(60)
                                .otherIncome(Money.ZERO)
                                .dateOfDeath(death)
                                .build()))
                        .build())
                .corporations(List.of(corporation(
                        death.plusDays(1),
                        List.of(
                                cash.amount(),
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                new BigDecimal("1000"),
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                BigDecimal.ZERO))))
                .holdings(List.of(Holding.builder()
                        .holderId(PERSON)
                        .corporationId(CORP)
                        .way(SharesAtDeath.Way.DOUBLE_TAX)
                        .sharesAdjustedCostBase(Money.of("100.00"))
                        .build()))
                // The estate's year to December 31, holding the closing: its T3 under 2026's tables, the figures'.
                .estates(List.of(Estate.builder()
                        .deceasedId(PERSON)
                        .otherIncome(Money.ZERO)
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .build()))
                .build();
    }

    private static SharesAtDeathRequest refunding(Money cash) {
        LocalDate death = LocalDate.parse("2026-02-28");
        return SharesAtDeathRequest.builder()
                .year(Year.of(2026))
                .windUpYear(Year.of(2026))
                .finalReturns(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .couple(false)
                        .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                .id(PERSON)
                                .age(60)
                                .otherIncome(Money.ZERO)
                                .dateOfDeath(death)
                                .build()))
                        .build())
                .corporations(List.of(corporation(
                        death.plusDays(1),
                        List.of(
                                cash.amount(),
                                BigDecimal.ZERO,
                                BigDecimal.ZERO,
                                new BigDecimal("1000"),
                                BigDecimal.ZERO,
                                new BigDecimal("100000"),
                                BigDecimal.ZERO,
                                BigDecimal.ZERO))))
                .holdings(List.of(Holding.builder()
                        .holderId(PERSON)
                        .corporationId(CORP)
                        .way(SharesAtDeath.Way.DOUBLE_TAX)
                        .sharesAdjustedCostBase(Money.of("100.00"))
                        .build()))
                // The estate's year to December 31, holding the closing: its T3 under 2026's tables, the figures'.
                .estates(List.of(Estate.builder()
                        .deceasedId(PERSON)
                        .otherIncome(Money.of("50000.00"))
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .build()))
                .build();
    }

    private static SharesAtDeath.Outcome outcome(SharesAtDeath response, SharesAtDeath.Way way) {
        return requireNonNull(response.deceased().get(PERSON)).outcome(way);
    }

    private static WindUpPaidOut plainWindUp(SharesAtDeath response) {
        return requireNonNull(response.corporations().get(CORP)).getWindUp();
    }

    /** How much more NewCo's wind-up pays out: past the dollar more where its lines in dollars step. */
    private static Money purchaserPaidOutMore(SharesAtDeath.Holding c, SharesAtDeath.Holding richer) {
        return requireNonNull(richer.pipeline())
                .purchaserWindUp()
                .fundsDistributed()
                .minus(requireNonNull(c.pipeline()).purchaserWindUp().fundsDistributed());
    }

    private static boolean sameRefundForWay(
            SharesAtDeath.Way way,
            WindUpPaidOut plainC,
            WindUpPaidOut plainRicher,
            SharesAtDeath.Holding holdingC,
            SharesAtDeath.Holding holdingRicher) {
        return switch (way) {
            case DOUBLE_TAX, LOSS_CARRY_BACK -> plainRicher.dividendRefund().equals(plainC.dividendRefund());
            case FIFTY_PERCENT_SOLUTION ->
                requireNonNull(holdingRicher.corporationWindUp())
                        .dividendRefund()
                        .equals(requireNonNull(holdingC.corporationWindUp()).dividendRefund());
            case PIPELINE ->
                plainRicher.dividendRefund().equals(plainC.dividendRefund())
                        && requireNonNull(holdingRicher.pipeline())
                                .purchaserWindUp()
                                .dividendRefund()
                                .equals(requireNonNull(holdingC.pipeline())
                                        .purchaserWindUp()
                                        .dividendRefund());
        };
    }

    /** Adds {@code more} to {@code corporation}'s wind-up cash (leaving any subsidiaries and {@code atDeath} as is). */
    private static SharesAtDeathRequest withMoreCash(SharesAtDeathRequest c, Money more) {
        var corporations = c.getCorporations().stream()
                .map(corp -> CORP.equals(corp.getId())
                        ? corp.withWindUp(corp.getWindUp()
                                .withCash(corp.getWindUp().getCash().plus(more)))
                        : corp)
                .toList();
        return c.withCorporations(corporations);
    }

    @SuppressWarnings("unused") // the runner calls it by name (@ForAll("cases"))
    @Provide
    Arbitrary<SharesAtDeathRequest> cases() {
        var years = Generators.between(2026, 2035).map(Year::of);
        var ages = Generators.between(18, 90);
        var corpAmounts = Generators.all(List.of(
                Generators.amounts(new BigDecimal("200000"), new BigDecimal("10000"), new BigDecimal("500000")),
                Generators.amounts(new BigDecimal("300000"), new BigDecimal("10000"), new BigDecimal("1000000")),
                Generators.amounts(new BigDecimal("200000"), new BigDecimal("10000"), new BigDecimal("500000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("150000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("150000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("150000")),
                Generators.amounts(new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("300000")),
                Generators.sometimes(
                        3,
                        Generators.amounts(
                                new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("300000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(
                                new BigDecimal("30000"), new BigDecimal("5000"), new BigDecimal("100000")))));
        var holderAmounts = Generators.all(List.of(
                Generators.amounts(new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("400000")),
                Generators.amounts(new BigDecimal("150000"), new BigDecimal("10000"), new BigDecimal("400000")),
                Generators.sometimes(
                        3,
                        Generators.signed(Generators.amounts(
                                new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("300000")))),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000")),
                Generators.sometimes(
                        3,
                        Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(new BigDecimal("10000"), new BigDecimal("1000"), new BigDecimal("50000")))));
        var payoutShares = Arbitraries.frequencyOf(
                Tuple.of(2, Arbitraries.just(Rate.ONE)),
                Tuple.of(1, Generators.between(10, 95).map(p -> Rate.of(BigDecimal.valueOf(p, 2)))));
        var fixedClaimChoices = Arbitraries.frequencyOf(
                Tuple.of(3, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(1, Generators.centsUpTo(new BigDecimal("100000")).map(v -> v.max(new BigDecimal("1.00")))));
        var fiftyFractions = Arbitraries.frequencyOf(
                Tuple.of(1, Arbitraries.just(BigDecimal.ZERO)),
                Tuple.of(2, Generators.between(0, 100).map(p -> BigDecimal.valueOf(p, 2))));
        return years.flatMap(year -> Generators.days(year, year.length() - 1)
                .flatMap(death -> Combinators.combine(
                                ages,
                                corpAmounts,
                                holderAmounts,
                                payoutShares,
                                fixedClaimChoices,
                                fiftyFractions,
                                Generators.chance(1, 1),
                                Generators.chance(1, 1))
                        .as((age, corp, holder, share, claimValue, fiftyFraction, withPipeline, route) -> {
                            Money cash = Money.of(corp.get(0));
                            Money investments = Money.of(corp.get(1));
                            Money acb = Money.of(corp.get(2));
                            Money puc = Money.of(corp.get(3));
                            Money erdtoh = Money.of(corp.get(4).setScale(0, RoundingMode.DOWN));
                            Money nerdtoh = Money.of(corp.get(5).setScale(0, RoundingMode.DOWN));
                            Money grip = Money.of(corp.get(6).setScale(0, RoundingMode.DOWN));
                            Money cda = Money.of(corp.get(7));
                            Money abi = Money.of(corp.get(8));
                            Money interest = Money.of(corp.get(9));
                            Money sharesAcb = Money.of(holder.get(0));
                            Money personIncome = Money.of(holder.get(1));
                            Money personGains = Money.of(holder.get(2));
                            Money estateIncome = Money.of(holder.get(3));
                            Money vday = Money.of(holder.get(4));
                            Money outlays = Money.of(holder.get(5));

                            var corpYear = CorporateTaxYear.builder()
                                    .id(CORP)
                                    .taxYearStart(LocalDate.of(year.getValue(), 1, 1))
                                    .taxYearEnd(death.plusDays(1))
                                    .activeBusinessIncome(abi)
                                    .investmentIncome(CorporateInvestmentIncome.builder()
                                            .interest(interest)
                                            .build())
                                    .opening(Opening.builder()
                                            .notional(NotionalAccounts.builder()
                                                    .grip(grip)
                                                    .eligibleRdtoh(erdtoh)
                                                    .nonEligibleRdtoh(nerdtoh)
                                                    .cda(cda)
                                                    .cdaNetGains(cda)
                                                    .cdaLifeInsurance(Money.ZERO)
                                                    .cdaCapitalDividendsReceived(Money.ZERO)
                                                    .cdaCapitalDividendsPaid(Money.ZERO)
                                                    .build())
                                            .build())
                                    .windUp(WindUpYear.builder()
                                            .cash(cash)
                                            .investments(investments)
                                            .investmentsCostBase(acb)
                                            .paidUpCapital(puc)
                                            .build())
                                    .build();
                            var plain = plainWindUpOf(year, corpYear);
                            Money fiftyLine100 = plain.capitalDividend().isPositive()
                                    ? Money.of(plain.capitalDividend()
                                            .amount()
                                            .multiply(fiftyFraction)
                                            .setScale(2, RoundingMode.FLOOR))
                                    : null;

                            boolean soleHolder = share.equals(Rate.ONE);
                            var holdingBuilder = Holding.builder()
                                    .holderId(PERSON)
                                    .corporationId(CORP)
                                    .payoutShare(share)
                                    .way(SharesAtDeath.Way.FIFTY_PERCENT_SOLUTION)
                                    .fiftyPercentSolutionCapitalDividend(fiftyLine100)
                                    .sharesAdjustedCostBase(sharesAcb);
                            var requestBuilder = SharesAtDeathRequest.builder()
                                    .year(year)
                                    .windUpYear(year)
                                    .finalReturns(PersonalTaxRequest.builder()
                                            .year(year)
                                            .couple(false)
                                            .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PERSON)
                                                    .age(age)
                                                    .otherIncome(personIncome)
                                                    .sharesGainOrLoss(personGains)
                                                    .dateOfDeath(death)
                                                    .build()))
                                            .build())
                                    .corporations(List.of(corpYear))
                                    .estates(List.of(Estate.builder()
                                            .deceasedId(PERSON)
                                            .otherIncome(estateIncome)
                                            .build()));
                            if (soleHolder && withPipeline) {
                                holdingBuilder.pipeline(Holding.Pipeline.builder()
                                        .purchaserCorporationId(PIPELINE_CORP)
                                        .distributedOnWindingUp(!route)
                                        .propertyDistributed(route)
                                        .note(Money.ZERO)
                                        .paidUpCapital(Money.ZERO)
                                        .valuationDayExcess(vday)
                                        .capitalGainsDeductionClaimed(Money.ZERO)
                                        .outlaysAndExpenses(outlays)
                                        .build());
                            } else if (claimValue.signum() > 0) {
                                requestBuilder.fixedClaims(List.of(FixedClaim.builder()
                                        .id("claim")
                                        .corporationId(CORP)
                                        .redemptionValue(Money.of(claimValue))
                                        .build()));
                                holdingBuilder.fixedClaimShares(List.of(FixedClaimShare.builder()
                                        .claimId("claim")
                                        .share(Rate.ONE)
                                        .build()));
                            }
                            return requestBuilder
                                    .holdings(List.of(holdingBuilder.build()))
                                    .build();
                        })));
    }

    @SuppressWarnings("unused") // the runner calls it by name (@ForAll("noteSearchCases"))
    @Provide
    Arbitrary<SharesAtDeathRequest> noteSearchCases() {
        var years = Generators.between(2026, 2035).map(Year::of);
        var ages = Generators.between(18, 90);
        var corpAmounts = Generators.all(List.of(
                Generators.amounts(new BigDecimal("200000"), new BigDecimal("10000"), new BigDecimal("500000")),
                Generators.amounts(new BigDecimal("300000"), new BigDecimal("10000"), new BigDecimal("1000000")),
                Generators.amounts(new BigDecimal("200000"), new BigDecimal("10000"), new BigDecimal("500000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("150000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("150000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("150000")),
                Generators.amounts(new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("300000")),
                Generators.sometimes(
                        3,
                        Generators.amounts(
                                new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("300000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(
                                new BigDecimal("30000"), new BigDecimal("5000"), new BigDecimal("100000")))));
        var holderAndPipeline = Generators.all(List.of(
                Generators.amounts(new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("400000")),
                Generators.amounts(new BigDecimal("150000"), new BigDecimal("10000"), new BigDecimal("400000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000")),
                Generators.sometimes(
                        2,
                        Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("100000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(new BigDecimal("10000"), new BigDecimal("1000"), new BigDecimal("50000")))));
        return years.flatMap(year -> Generators.days(year, year.length() - 1)
                .flatMap(death -> Combinators.combine(
                                ages, corpAmounts, holderAndPipeline, Generators.chance(1, 1), Generators.chance(1, 1))
                        .as((age, corp, hp, distributedOnWindingUp, propertyDistributed) -> {
                            Money puc = Money.of(corp.get(3));
                            var corpYear = CorporateTaxYear.builder()
                                    .id(CORP)
                                    .taxYearStart(LocalDate.of(year.getValue(), 1, 1))
                                    .taxYearEnd(death.plusDays(1))
                                    .activeBusinessIncome(Money.of(corp.get(8)))
                                    .investmentIncome(CorporateInvestmentIncome.builder()
                                            .interest(Money.of(corp.get(9)))
                                            .build())
                                    .opening(Opening.builder()
                                            .notional(NotionalAccounts.builder()
                                                    .grip(Money.of(corp.get(6).setScale(0, RoundingMode.DOWN)))
                                                    .eligibleRdtoh(
                                                            Money.of(corp.get(4).setScale(0, RoundingMode.DOWN)))
                                                    .nonEligibleRdtoh(
                                                            Money.of(corp.get(5).setScale(0, RoundingMode.DOWN)))
                                                    .cda(Money.of(corp.get(7)))
                                                    .cdaNetGains(Money.of(corp.get(7)))
                                                    .cdaLifeInsurance(Money.ZERO)
                                                    .cdaCapitalDividendsReceived(Money.ZERO)
                                                    .cdaCapitalDividendsPaid(Money.ZERO)
                                                    .build())
                                            .build())
                                    .windUp(WindUpYear.builder()
                                            .cash(Money.of(corp.get(0)))
                                            .investments(Money.of(corp.get(1)))
                                            .investmentsCostBase(Money.of(corp.get(2)))
                                            .paidUpCapital(puc)
                                            .build())
                                    .build();
                            var plain = plainWindUpOf(year, corpYear);
                            Money value = plain.fundsDistributed();
                            Money vday = Money.of(hp.get(4));
                            Money cgd = Money.of(hp.get(5));
                            Money groundAcb = value.minus(vday).minus(cgd).atLeastZero();
                            Money hardCost = puc.max(groundAcb);
                            Money limit = hardCost.min(value).atLeastZero();
                            Money newCoPuc =
                                    Money.of(hp.get(3)).min(value.minus(limit).atLeastZero());
                            Money fixFifty = plain.capitalDividend().isPositive() ? Money.ZERO : null;
                            return SharesAtDeathRequest.builder()
                                    .year(year)
                                    .windUpYear(year)
                                    .finalReturns(PersonalTaxRequest.builder()
                                            .year(year)
                                            .couple(false)
                                            .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PERSON)
                                                    .age(age)
                                                    .otherIncome(Money.of(hp.get(1)))
                                                    .dateOfDeath(death)
                                                    .build()))
                                            .build())
                                    .corporations(List.of(corpYear))
                                    .holdings(List.of(Holding.builder()
                                            .holderId(PERSON)
                                            .corporationId(CORP)
                                            .way(SharesAtDeath.Way.PIPELINE)
                                            .fiftyPercentSolutionCapitalDividend(fixFifty)
                                            .sharesAdjustedCostBase(Money.of(hp.get(0)))
                                            .pipeline(Holding.Pipeline.builder()
                                                    .purchaserCorporationId(PIPELINE_CORP)
                                                    .distributedOnWindingUp(distributedOnWindingUp)
                                                    .propertyDistributed(propertyDistributed)
                                                    .note(null)
                                                    .paidUpCapital(newCoPuc)
                                                    .valuationDayExcess(vday)
                                                    .capitalGainsDeductionClaimed(cgd)
                                                    .outlaysAndExpenses(Money.of(hp.get(6)))
                                                    .build())
                                            .build()))
                                    .estates(List.of(Estate.builder()
                                            .deceasedId(PERSON)
                                            .otherIncome(Money.of(hp.get(2)))
                                            .build()))
                                    .build();
                        })));
    }

    @SuppressWarnings("unused") // the runner calls it by name (@ForAll("withoutRefundPipelineCases"))
    @Provide
    Arbitrary<SharesAtDeathRequest> withoutRefundPipelineCases() {
        var years = Generators.between(2026, 2035).map(Year::of);
        var ages = Generators.between(18, 90);
        var amounts = Generators.all(List.of(
                Generators.amounts(new BigDecimal("300000"), new BigDecimal("10000"), new BigDecimal("1000000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000")),
                Generators.amounts(new BigDecimal("100000"), new BigDecimal("10000"), new BigDecimal("400000")),
                Generators.amounts(new BigDecimal("150000"), new BigDecimal("10000"), new BigDecimal("400000")),
                Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000")),
                Generators.amounts(new BigDecimal("200000"), new BigDecimal("10000"), new BigDecimal("600000")),
                Generators.sometimes(
                        2,
                        Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(new BigDecimal("50000"), new BigDecimal("5000"), new BigDecimal("200000"))),
                Generators.sometimes(
                        3,
                        Generators.amounts(new BigDecimal("10000"), new BigDecimal("1000"), new BigDecimal("50000")))));
        return years.flatMap(year -> Generators.days(year, year.length() - 1)
                .flatMap(death -> Combinators.combine(ages, amounts, Generators.chance(1, 1))
                        .as((age, a, propertyDistributed) -> {
                            Money cash = Money.of(a.get(0));
                            Money puc = Money.of(a.get(1));
                            Money sharesAcb = Money.of(a.get(2));
                            Money personIncome = Money.of(a.get(3));
                            Money estateIncome = Money.of(a.get(4));
                            Money drawnNote = Money.of(a.get(5));
                            Money drawnPuc = Money.of(a.get(6));
                            Money vday = Money.of(a.get(7));
                            Money cgd = Money.of(a.get(8));
                            Money outlays = Money.of(a.get(9));
                            // Cash-only corporation with no income or investments: value at death equals cash.
                            Money groundAcb = cash.minus(vday).minus(cgd).atLeastZero();
                            Money hardCost = puc.max(groundAcb);
                            Money limit = hardCost.min(cash);
                            Money note = drawnNote.min(limit);
                            Money newCoPuc = drawnPuc.min(cash.minus(note).atLeastZero());
                            return SharesAtDeathRequest.builder()
                                    .year(year)
                                    .windUpYear(year)
                                    .finalReturns(PersonalTaxRequest.builder()
                                            .year(year)
                                            .couple(false)
                                            .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                                    .id(PERSON)
                                                    .age(age)
                                                    .otherIncome(personIncome)
                                                    .dateOfDeath(death)
                                                    .build()))
                                            .build())
                                    .corporations(List.of(CorporateTaxYear.builder()
                                            .id(CORP)
                                            .taxYearStart(LocalDate.of(year.getValue(), 1, 1))
                                            .taxYearEnd(death.plusDays(1))
                                            .windUp(WindUpYear.builder()
                                                    .cash(cash)
                                                    .paidUpCapital(puc)
                                                    .build())
                                            .build()))
                                    .holdings(List.of(Holding.builder()
                                            .holderId(PERSON)
                                            .corporationId(CORP)
                                            .way(SharesAtDeath.Way.PIPELINE)
                                            .sharesAdjustedCostBase(sharesAcb)
                                            .pipeline(Holding.Pipeline.builder()
                                                    .purchaserCorporationId(PIPELINE_CORP)
                                                    .distributedOnWindingUp(false)
                                                    .propertyDistributed(propertyDistributed)
                                                    .note(note)
                                                    .paidUpCapital(newCoPuc)
                                                    .valuationDayExcess(vday)
                                                    .capitalGainsDeductionClaimed(cgd)
                                                    .outlaysAndExpenses(outlays)
                                                    .build())
                                            .build()))
                                    .estates(List.of(Estate.builder()
                                            .deceasedId(PERSON)
                                            .otherIncome(estateIncome)
                                            .build()))
                                    .build();
                        })));
    }

    @SuppressWarnings("unused") // the runner calls it by name (@ForAll("amounts"))
    @Provide
    Arbitrary<BigDecimal> amounts() {
        return Generators.longsBetween(10, 1_000_000L).map(dollars -> BigDecimal.valueOf(dollars * 100, 2));
    }
}
