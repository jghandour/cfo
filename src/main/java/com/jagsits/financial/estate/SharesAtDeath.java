package com.jagsits.financial.estate;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.personal.tax.PersonalTax;
import com.jagsits.financial.personal.tax.PersonalTaxElections;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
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
 * Private corporations' shares at their holders' deaths, four ways. Each deceased's shares are taxed as sold at their
 * value on the final return (s. 70(5)); the corporations then wind up, paying the estate. With nothing done the
 * wind-ups' taxable dividends are taxed again in the estate (double tax). The loss carry-back has the estate wind the
 * corporations up within its first three taxation years: their dividends are taxed in the estate, and its loss on the
 * shares (their value less the paid-up capital returned), less what the stop-loss rule takes off, is the deceased's (s.
 * 164(6)), off the final return's gain. The 50% solution is the loss carry-back with the capital dividends kept within
 * what the stop-loss rule allows (a separate dividend; the rest of the CDA goes unpaid), so all the loss carries back
 * and the rest of the payout is taxed in the estate. Where a holding gives its {@code pipeline} facts, a post-mortem
 * pipeline sells the deceased's shares to a new corporation (NewCo) under s. 84.1 for a note up to the hard cost and
 * NewCo shares, bumps or distributes OpCo's assets into NewCo (s. 88(1)), and winds NewCo up on the closing day.
 *
 * @param corporations  each corporation's year ending with its wind-up (and NewCo's where a deceased takes
 *                      {@code PIPELINE})
 * @param withoutShares the household's returns without the shares
 * @param finalReturns  the household's returns with every deceased's gain at death on their shares and the estate's
 *                      capital losses elected theirs the way taken (each one's {@code capitalGain} and {@code
 *                      capitalLossesTransferred}, filed apart), filed together whatever the deaths' shares of their
 *                      tax, with the elections chosen for each return
 * @param deceased      each holder's shares passing to the estate, by the deceased
 * @param rolledOver    each holder's shares passing to the spouse or a spouse trust, by the deceased, in the request's
 *                      order: their Schedule 3 rows on the final return (with the estate holdings' in finalReturns)
 * @param otherHoldings each of the request's other holdings, in its order: what it's paid once the refund kept settles
 * @param schedule3     each deceased's shares at death on their final return as first filed, its Schedule 3 Part 3
 *                      totals over their holdings passing to the estate and those passing to the spouse
 */
@Builder(toBuilder = true)
public record SharesAtDeath(
        Engine engine,
        Year year,
        Map<CorporationId, CorporateTax> corporations,
        Map<PersonId, PersonalTax> withoutShares,
        PersonalTaxResponse finalReturns,
        Map<PersonId, Deceased> deceased,
        Map<PersonId, List<RolledOver>> rolledOver,
        List<OtherHolding> otherHoldings,
        Map<PersonId, Schedule3> schedule3,
        List<Warning> warnings)
        implements Warned<SharesAtDeath> {

    @Override
    public SharesAtDeath withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public static SharesAtDeathBuilder builder() {
        return new SharesAtDeathBuilder()
                .warnings(List.of())
                .rolledOver(Map.of())
                .schedule3(Map.of());
    }

    public SharesAtDeath {
        warnings = List.copyOf(warnings);
        requireNonNull(engine);
        requireNonNull(year);
        corporations = unmodifiableMap(new LinkedHashMap<>(corporations));
        withoutShares = unmodifiableMap(new LinkedHashMap<>(withoutShares));
        requireNonNull(finalReturns);
        deceased = unmodifiableMap(new LinkedHashMap<>(deceased));
        var rows = new LinkedHashMap<PersonId, List<RolledOver>>();
        rolledOver.forEach((person, list) -> rows.put(person, List.copyOf(list)));
        rolledOver = unmodifiableMap(rows);
        otherHoldings = List.copyOf(otherHoldings);
        schedule3 = unmodifiableMap(new LinkedHashMap<>(schedule3));
    }

    /**
     * Ordered by fewest elections on a tie (docs/model/conventions.md): none, s. 164(6), s. 164(6) + s. 83(2), then
     * the post-mortem pipeline (new corporation, sale under s. 84.1, and wind-up).
     */
    @RequiredArgsConstructor
    public enum Way {
        DOUBLE_TAX(Payout.WIND_UP, false),
        LOSS_CARRY_BACK(Payout.WIND_UP, true),
        FIFTY_PERCENT_SOLUTION(Payout.FIFTY_PERCENT_SOLUTION, true),
        PIPELINE(Payout.PIPELINE, true);

        private final Payout paidBy;
        private final boolean carriesTheLossBack;

        /** The wind-up that pays the deceased's shares this way. */
        public Payout paidBy() {
            return paidBy;
        }

        /** Whether the legal representative elects the estate's loss on the shares the deceased's (s. 164(6)). */
        public boolean carriesTheLossBack() {
            return carriesTheLossBack;
        }
    }

    /**
     * The wind-up a way's shares are paid by, as a holding's distributions name it: the corporation's own (the double
     * tax's and the loss carry-back's), the same with its capital dividend within the holder's stop-loss limit (the 50%
     * solution's), or NewCo's under the post-mortem pipeline.
     */
    public enum Payout {
        WIND_UP,
        FIFTY_PERCENT_SOLUTION,
        PIPELINE
    }

    /**
     * One deceased's shares, all their holdings taken out the same way, the estate's dividends taxed together.
     *
     * @param holdings       each corporation's shares
     * @param fiftyPercentSolution the 50% solution's outcome; null where a holding of theirs is redeemed (its
     *                       dividend elected whole or not, docs/model/README.md, Scope)
     * @param pipeline       the post-mortem pipeline's outcome where the holder's holdings give {@code pipeline}; else
     *                       null
     * @param cheapest       the way with the least tax on the shares
     * @param way            the way taken: the holdings' way, else the request's policy.wayOut's
     * @param elections      the way out where the holdings name none, and the policy that chose it
     * @param finalReturnTax their part of the household's tax on every deceased's gain the way taken: the household's
     *                       tax with those gains less without, shared by each one's own (one's gain changes what the
     *                       other's return claims, the spouse amount); with one deceased, the way taken's
     * @param estateReturn   the estate's T3 for its taxation year with the wind-ups the way taken: its other income,
     *                       the wind-ups' taxable dividends and its capital gain or loss on the shares (Schedule 1)
     */
    @Builder(toBuilder = true)
    public record Deceased(
            Map<CorporationId, Holding> holdings,

            // The estate holdings' part of Schedule 3 Part 3, summed over them; lines 13199 and 13200, with the rows
            // passing to the spouse, are schedule3's.
            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 2",
                    name = "Proceeds of disposition",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
            Money proceedsOfDisposition,

            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 5",
                    name = "Gain or loss",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            Money capitalGain,

            Outcome doubleTax,
            Outcome lossCarryBack,
            @Nullable Outcome fiftyPercentSolution,
            @Nullable Outcome pipeline,
            Way cheapest,
            Way way,
            @Planner Money finalReturnTax,
            EstateIncomeTaxCalculator.EstateIncomeTax estateReturn,
            List<ElectionMade> elections) {

        public Deceased {
            elections = elections == null ? List.of() : List.copyOf(elections);
            holdings = unmodifiableMap(new LinkedHashMap<>(holdings));
            requireNonNull(proceedsOfDisposition);
            requireNonNull(capitalGain);
            requireNonNull(doubleTax);
            requireNonNull(lossCarryBack);
            requireNonNull(cheapest);
            requireNonNull(way);
            requireNonNull(finalReturnTax);
            requireNonNull(estateReturn);
        }

        /** The same with {@code way}'s outcome {@code outcome}. */
        Deceased withOutcome(Way way, Outcome outcome) {
            return switch (way) {
                case DOUBLE_TAX -> toBuilder().doubleTax(outcome).build();
                case LOSS_CARRY_BACK -> toBuilder().lossCarryBack(outcome).build();
                case FIFTY_PERCENT_SOLUTION ->
                    toBuilder().fiftyPercentSolution(outcome).build();
                case PIPELINE -> toBuilder().pipeline(outcome).build();
            };
        }

        public Optional<Outcome> findOutcome(Way way) {
            return Optional.ofNullable(
                    switch (way) {
                        case DOUBLE_TAX -> doubleTax;
                        case LOSS_CARRY_BACK -> lossCarryBack;
                        case FIFTY_PERCENT_SOLUTION -> fiftyPercentSolution;
                        case PIPELINE -> pipeline;
                    });
        }

        public Outcome outcome(Way way) {
            return findOutcome(way).orElseThrow(() -> new IllegalStateException("No outcome for way " + way));
        }
    }

    /**
     * A deceased's shares of one corporation, their row of the final return's Schedule 3 (Part 3, other shares).
     *
     * @param lessDividendsReceived what s. 112(3)(a) takes off their loss on the shares, the dividends received on them
     *                          (positive, share by share); {@code capitalGain} is after it
     * @param distributions    what the wind-ups pay them each way (the request's, where given)
     * @param corporationWindUp the corporation's whole wind-up the way taken: the 50% solution's limits the capital
     *                          dividend on every share of the class (s. 84(2), 83(2), 88(2)(b)(i)), so its other holders
     *                          are paid their part of it; under {@code PIPELINE}, the corporation's wind-up into NewCo;
     *                          else the corporation's own; null where it redeems the shares and runs on
     * @param paid              what the wind-ups pay them the way taken once the refund kept settles: less where the
     *                          corporation keeps some of its refund (s. 129(1)(a)), non-eligible first; a redemption's
     *                          price whole
     * @param dividendRefundForgone what comes off what their wind-up the way taken would pay them, the refund the
     *                          corporations keep (negative, what's paid more)
     * @param partIII1Tax       what also comes off it, their part of the corporations' Part III.1 tax on given eligible
     *                          dividends past the GRIP (s. 185.1(1)(a))
     * @param elections         the 50% solution's T2054 line 100 where the holding names none, and the policy that
     *                          chose it
     * @param pipeline          the post-mortem pipeline's figures where {@code pipeline} is given on the holding; else
     *                          null
     * @param redemption        the corporation's redemption of the estate's shares where the holding gives one; else
     *                          null
     */
    @Builder(toBuilder = true)
    public record Holding(
            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 2",
                    name = "Proceeds of disposition",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
            Money proceedsOfDisposition,

            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 3",
                    name = "Adjusted cost base",
                    precision = Precision.CENTS)
            Money adjustedCostBase,

            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
            Money lessDividendsReceived,

            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 5",
                    name = "Gain or loss",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
            Money capitalGain,

            SharesAtDeathCalculator.Distributions distributions,
            @Nullable WindUpPaidOut corporationWindUp,
            SharesAtDeathCalculator.@Nullable Distribution paid,
            @Planner @Nullable Money dividendRefundForgone,
            @Planner @Nullable Money partIII1Tax,
            List<ElectionMade> elections,
            @Nullable Pipeline pipeline,
            @Nullable Redeemed redemption) {

        public Holding {
            requireNonNull(proceedsOfDisposition);
            requireNonNull(adjustedCostBase);
            requireNonNull(lessDividendsReceived);
            requireNonNull(capitalGain);
            requireNonNull(distributions);
            elections = elections == null ? List.of() : List.copyOf(elections);
        }

        /**
         * What the wind-ups pay the holding {@code way}, before the refund kept: the 50% solution's own wind-up, whose
         * taxable dividends bring more of the refund (s. 129(1)(a)); the pipeline's payout to the estate; else the
         * wind-up's payout.
         */
        public Money payout(Way way) {
            if (way.paidBy() == Payout.PIPELINE) {
                return requireNonNull(pipeline).payoutToEstate();
            }
            return distributions.get(way.paidBy()).paidOut();
        }

        /** What the holding leaves the estate {@code way} once the refund kept settles, before the tax on the shares. */
        public Money paidToEstate(Way way) {
            return way.paidBy() == Payout.PIPELINE
                    ? requireNonNull(requireNonNull(pipeline).paidToEstate())
                    : requireNonNull(paid).paidOut();
        }

        /**
         * A holding's post-mortem pipeline under s. 84.1, s. 88(1), and s. 84(2).
         *
         * @param hardCost              E (s. 84.1(1)(b)): greater of paid-up capital and ground adjusted cost base
         * @param adjustedCostBase      the estate's adjusted cost base after the s. 84.1(2)(a.1) grind, floored at nil
         *                              (s. 257)
         * @param note                  D (s. 84.1(1)(b)): fair market value of NewCo's promissory note
         * @param paidUpCapital         A (s. 84.1(1)): paid-up capital increase on NewCo's issued shares
         * @param paidUpCapitalDeducted F (s. 84.1(1)(a)): paid-up capital reduction on NewCo's shares
         * @param noteRepaid            what NewCo repays on the note (any shortfall is nil capital loss under s.
         *                              40(2)(g)(ii))
         * @param purchaserWindUp       NewCo's whole wind-up (including its T2 Schedule 89 and T2054)
         * @param elections             the note and route where omitted from the request, and the policy that chose
         *                              each
         * @param payoutToEstate        what the pipeline pays the estate before the refund NewCo keeps and the tax on the
         *                              shares: the note repaid as principal (none where s. 84(2) makes its repayment
         *                              part of NewCo's dividends), what NewCo's winding-up pays its shares
         *                              (distributions.pipeline), less the sale's outlays and expenses
         * @param paidToEstate          the same once the refund kept settles, NewCo's winding-up as paid (the holding's
         *                              paid), where the deceased takes {@code PIPELINE}; else null
         */
        @Builder(toBuilder = true)
        public record Pipeline(
                @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(1)", name = "Non-arm's length sale of shares")
                Money hardCost,

                @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(2)(a.1)", name = "Adjusted cost base grind")
                @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(2.01)(c)", name = "Deemed non-arm's length")
                @Statute(act = Act.INCOME_TAX_ACT, section = "257", name = "Negative amounts")
                Money adjustedCostBase,

                @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(1)", name = "Non-arm's length sale of shares")
                Money note,

                @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(1)", name = "Non-arm's length sale of shares")
                Money paidUpCapital,

                @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(1)", name = "Non-arm's length sale of shares")
                Money paidUpCapitalDeducted,

                @Statute(act = Act.INCOME_TAX_ACT, section = "40(2)(g)(ii)", name = "Debt loss denied")
                Money noteRepaid,

                WindUpPaidOut purchaserWindUp,
                List<ElectionMade> elections,
                @Planner Money payoutToEstate,
                @Planner @Nullable Money paidToEstate) {

            public Pipeline {
                requireNonNull(hardCost);
                requireNonNull(adjustedCostBase);
                requireNonNull(note);
                requireNonNull(paidUpCapital);
                requireNonNull(paidUpCapitalDeducted);
                requireNonNull(noteRepaid);
                requireNonNull(purchaserWindUp);
                requireNonNull(payoutToEstate);
                elections = elections == null ? List.of() : List.copyOf(elections);
            }
        }
    }

    /**
     * The corporation's redemption of the estate's shares of a holding (s. 84(3)), as the way taken files it: the totals
     * of its classes, each class redeemed at a moment of its own on the day.
     *
     * @param subsection83_2Elected whether s. 83(2) is elected on each class's dividend in full, as filed
     * @param classes           each class redeemed, in the day's order: fixed claim classes first
     * @param statedCapital     the stated capital the redemption deducts, its classes' together: not written, the
     *                          corporation's own bookkeeping, which the projection keeps
     * @param elections         the s. 83(2) election and the s. 89(14) designation where the holding leaves them out,
     *                          and the policy that chose each
     */
    @Builder(toBuilder = true)
    public record Redeemed(
            LocalDate date,
            boolean subsection83_2Elected,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            Money price,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            Money paidUpCapital,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            Money deemedDividend,

            @FormLine(
                    form = Form.T2054,
                    line = "100",
                    name = "The full amount of the dividend for which this election is made",
                    precision = Precision.CENTS)
            Money fullAmountElected,

            @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "184(3)",
                    name = "Election to treat excess as separate dividend")
            Money capitalDividend,

            @Statute(act = Act.INCOME_TAX_ACT, section = "89(14)", name = "Eligible dividend designation")
            Money eligibleDividend,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "184(3)",
                    name = "Election to treat excess as separate dividend")
            Money nonEligibleDividend,

            @FormLine(
                    form = Form.T3_SCHEDULE_1,
                    line = "line 3 column 2",
                    name = "Proceeds of disposition",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "54 \"proceeds of disposition\"",
                    name = "Proceeds of disposition")
            @Statute(act = Act.INCOME_TAX_ACT, section = "84(9)", name = "Shares disposed of on redemptions, etc.")
            Money proceedsOfDisposition,

            @FormLine(
                    form = Form.T3_SCHEDULE_1,
                    line = "line 3 column 3",
                    name = "Adjusted cost base",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "70(5)(b)",
                    name = "Person who acquires the property as a consequence of the death")
            Money adjustedCostBase,

            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
            Money stopLossReduction,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.6)", name = "Loss on shares")
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.61)", name = "Exception — estate loss carried back")
            Money lossDenied,

            List<RedeemedClass> classes,

            @StatuteByJurisdiction(by = CorporationsStatute.class) @JsonIgnore
            Money statedCapital,

            List<ElectionMade> elections) {

        public Redeemed {
            requireNonNull(date);
            requireNonNull(statedCapital);
            classes = List.copyOf(classes);
            elections = elections == null ? List.of() : List.copyOf(elections);
        }

        /** Column 2 less column 3 (column 4, the outlays, nil: the redemption has none); negative for a loss. */
        @JsonProperty
        @FormLine(
                form = Form.T3_SCHEDULE_1,
                line = "line 3 column 5",
                name = "Gain (or loss) (column 2 minus columns 3 and 4)",
                precision = Precision.CENTS)
        public Money gainOrLoss() {
            return proceedsOfDisposition.minus(adjustedCostBase);
        }

        /** The redemption of {@code classes} on {@code date}, their totals. */
        static Redeemed of(LocalDate date, boolean elected, List<RedeemedClass> classes) {
            return Redeemed.builder()
                    .date(date)
                    .subsection83_2Elected(elected)
                    .price(sum(classes, RedeemedClass::price))
                    .paidUpCapital(sum(classes, RedeemedClass::paidUpCapital))
                    .deemedDividend(sum(classes, RedeemedClass::deemedDividend))
                    .fullAmountElected(sum(classes, RedeemedClass::fullAmountElected))
                    .capitalDividend(sum(classes, RedeemedClass::capitalDividend))
                    .eligibleDividend(sum(classes, RedeemedClass::eligibleDividend))
                    .nonEligibleDividend(sum(classes, RedeemedClass::nonEligibleDividend))
                    .proceedsOfDisposition(sum(classes, RedeemedClass::proceedsOfDisposition))
                    .adjustedCostBase(sum(classes, RedeemedClass::adjustedCostBase))
                    .stopLossReduction(sum(classes, RedeemedClass::stopLossReduction))
                    .lossDenied(sum(classes, RedeemedClass::lossDenied))
                    .classes(classes)
                    .statedCapital(sum(classes, RedeemedClass::statedCapital))
                    .build();
        }

        private static Money sum(List<RedeemedClass> classes, Function<RedeemedClass, Money> figure) {
            return classes.stream().map(figure).collect(Money.summing());
        }

        /** The same with each class's loss denied {@code denied}, in the classes' order. */
        Redeemed withLossDenied(List<Money> denied) {
            var denying = new ArrayList<RedeemedClass>();
            for (int k = 0; k < classes.size(); k++) {
                denying.add(classes.get(k).toBuilder().lossDenied(denied.get(k)).build());
            }
            return of(date, subsection83_2Elected, denying).toBuilder()
                    .elections(elections)
                    .build();
        }
    }

    /**
     * One class's redemption, its own s. 84(3) dividend: the price, its paid-up capital, the deemed dividend past it
     * and its parts, and the estate's disposition of the shares on its T3 Schedule 1 (line 3).
     *
     * @param shareClassId      the class, where the corporation's year gives its classes
     * @param yearOfAcquisition the year of the death: the estate acquired the shares immediately after it (s. 70(5)(b))
     * @param fullAmountElected the dividend, where s. 83(2) is elected on it (T2054 line 100); else nil
     * @param proceedsOfDisposition the price less the deemed dividend (s. 54 "proceeds of disposition" (j))
     * @param adjustedCostBase  their value immediately before the death (s. 70(5)(b))
     * @param stopLossReduction what s. 112(3.2) takes off the estate's loss on them, at the cent
     * @param lossDenied        where the estate is affiliated with the corporation immediately after, the loss past
     *                          the part elected under s. 164(6) (s. 40(3.6)(a), (3.61)); else nil
     * @param statedCapital     the stated capital the redemption deducts from the class's account (its corporations
     *                          statute): its paid-up capital and its part of the account past it; not
     *                          written, the corporation's own bookkeeping, which the projection keeps
     */
    @Builder(toBuilder = true)
    public record RedeemedClass(
            @Nullable ShareClassId shareClassId,

            @FormLine(form = Form.T3_SCHEDULE_1, line = "line 3 column 1", name = "Year of acquisition")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "70(5)(b)",
                    name = "Person who acquires the property as a consequence of the death")
            Year yearOfAcquisition,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            Money price,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            Money paidUpCapital,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            Money deemedDividend,

            @FormLine(
                    form = Form.T2054,
                    line = "100",
                    name = "The full amount of the dividend for which this election is made",
                    precision = Precision.CENTS)
            Money fullAmountElected,

            @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "184(3)",
                    name = "Election to treat excess as separate dividend")
            Money capitalDividend,

            @Statute(act = Act.INCOME_TAX_ACT, section = "89(14)", name = "Eligible dividend designation")
            Money eligibleDividend,

            @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "184(3)",
                    name = "Election to treat excess as separate dividend")
            Money nonEligibleDividend,

            @FormLine(
                    form = Form.T3_SCHEDULE_1,
                    line = "line 3 column 2",
                    name = "Proceeds of disposition",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "54 \"proceeds of disposition\"",
                    name = "Proceeds of disposition")
            @Statute(act = Act.INCOME_TAX_ACT, section = "84(9)", name = "Shares disposed of on redemptions, etc.")
            Money proceedsOfDisposition,

            @FormLine(
                    form = Form.T3_SCHEDULE_1,
                    line = "line 3 column 3",
                    name = "Adjusted cost base",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "70(5)(b)",
                    name = "Person who acquires the property as a consequence of the death")
            Money adjustedCostBase,

            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
            Money stopLossReduction,

            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.6)", name = "Loss on shares")
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.61)", name = "Exception — estate loss carried back")
            Money lossDenied,

            @StatuteByJurisdiction(by = CorporationsStatute.class) @JsonIgnore
            Money statedCapital) {

        public RedeemedClass {
            requireNonNull(statedCapital);
            requireNonNull(price);
            requireNonNull(paidUpCapital);
            requireNonNull(deemedDividend);
            requireNonNull(fullAmountElected);
            requireNonNull(capitalDividend);
            requireNonNull(eligibleDividend);
            requireNonNull(nonEligibleDividend);
            requireNonNull(proceedsOfDisposition);
            requireNonNull(adjustedCostBase);
            requireNonNull(stopLossReduction);
            requireNonNull(lossDenied);
            requireNonNull(yearOfAcquisition);
        }

        /** Column 2 less column 3 (column 4, the outlays, nil: the redemption has none); negative for a loss. */
        @JsonProperty
        @FormLine(
                form = Form.T3_SCHEDULE_1,
                line = "line 3 column 5",
                name = "Gain (or loss) (column 2 minus columns 3 and 4)",
                precision = Precision.CENTS)
        public Money gainOrLoss() {
            return proceedsOfDisposition.minus(adjustedCostBase);
        }
    }

    /**
     * A deceased's shares of one class passing to the spouse or a spouse trust, not wound up: the shares s. 70(5) deems
     * sold at their value (elected under s. 70(6.2), or all of them where s. 70(6) doesn't apply) on the final return's
     * Schedule 3 (Part 3, other shares), the rest rolled over at their cost (s. 70(6)(d)).
     *
     * @param subsection70_5ElectedShares the number elected, as filed: given, or the policy's
     * @param elections         the s. 70(6.2) number where the holding leaves it out, and the policy that chose it
     * @param rollsOver         whether s. 70(6)'s conditions are met (both resident, vested indefeasibly)
     * @param fairMarketValue   the class's shares' value immediately before the death, where some are deemed sold at
     *                          it; else null
     * @param proceedsOfDisposition the shares deemed sold at their value: their part of fairMarketValue; null where
     *                          there are none
     * @param adjustedCostBase  their part of the class's pooled cost (s. 47(1)); null where there are none
     * @param lessDividendsReceived what s. 112(3)(a) takes off their loss, their part of the dividends the deceased
     *                          received on the class's shares (positive); null where there are none
     * @param capitalGain       their gain or loss, after lessDividendsReceived; null where there are none
     * @param recipientCost     what all the class's shares cost the spouse or the trust: those deemed sold at their
     *                          value, the rest at the deceased's cost
     */
    @Builder(toBuilder = true)
    public record RolledOver(
            CorporationId corporationId,
            @Nullable ShareClassId shareClassId,
            PassesTo passesTo,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "70(6)",
                    name = "Where transfer or distribution to spouse or spouse trust")
            @Nullable
            BigDecimal shares,

            @Statute(act = Act.INCOME_TAX_ACT, section = "70(6.2)", name = "Election")
            BigDecimal subsection70_5ElectedShares,

            List<ElectionMade> elections,
            boolean rollsOver,

            @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death") @Nullable
            Money fairMarketValue,

            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 2",
                    name = "Proceeds of disposition",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
            @Nullable
            Money proceedsOfDisposition,

            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 3",
                    name = "Adjusted cost base",
                    precision = Precision.CENTS)
            @Nullable
            Money adjustedCostBase,

            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
            @Nullable
            Money lessDividendsReceived,

            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 5",
                    name = "Gain or loss",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
            @Nullable
            Money capitalGain,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "70(5)(b)",
                    name = "Person who acquires the property as a consequence of the death")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "70(6)",
                    name = "Where transfer or distribution to spouse or spouse trust")
            Money recipientCost) {

        public RolledOver {
            requireNonNull(corporationId);
            requireNonNull(passesTo);
            requireNonNull(subsection70_5ElectedShares);
            elections = elections == null ? List.of() : List.copyOf(elections);
            requireNonNull(recipientCost);
        }

        /** The gain on the final return: nil where no share is deemed sold at its value. */
        public Money gain() {
            return capitalGain == null ? Money.ZERO : capitalGain;
        }
    }

    /**
     * A deceased's private corporations' shares deemed sold at the death, the totals of T1 Schedule 3 Part 3 (other
     * shares) on their final return as first filed: their holdings passing to the estate (each one's row, its gain
     * before s. 164(6) carries a loss back to it) and their rows passing to the spouse or a spouse trust. Unlike the
     * capital property calculator's Schedule 3, the shares at death's alone: the return's other dispositions are
     * finalReturns' own, given in its sharesGainOrLoss.
     */
    @Builder(toBuilder = true)
    public record Schedule3(
            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "13199",
                    name = "Total proceeds of disposition",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
            Money sharesProceeds,

            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "13200",
                    name = "Total gain or loss",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            Money sharesGainOrLoss) {

        public Schedule3 {
            requireNonNull(sharesProceeds);
            requireNonNull(sharesGainOrLoss);
        }
    }

    /**
     * Another holder's shares, as paid once the refund kept settles.
     *
     * @param paid                  what the wind-up pays them: their part of it the way the deceased take theirs out,
     *                              less what's kept
     * @param dividendRefundForgone what comes off their part of the wind-up, the refund the corporation keeps (negative,
     *                              what's paid more)
     * @param partIII1Tax           what also comes off it, their part of the corporation's Part III.1 tax on given
     *                              eligible dividends past the GRIP (s. 185.1(1)(a))
     */
    @Builder(toBuilder = true)
    public record OtherHolding(
            CorporationId corporationId,
            SharesAtDeathCalculator.Distribution paid,
            @Planner Money dividendRefundForgone,
            @Planner Money partIII1Tax) {

        public OtherHolding {
            requireNonNull(corporationId);
            requireNonNull(paid);
            requireNonNull(dividendRefundForgone);
            requireNonNull(partIII1Tax);
        }
    }

    /**
     * A way's tax.
     *
     * @param finalReturn           the deceased's final return with the way's gain
     * @param estate                the estate's return for its taxation year with the wind-ups: their taxable
     *                              dividends, its capital gain or loss on the shares (Schedule 1) and its other
     *                              income
     * @param estateTax             the estate's tax on the wind-ups' dividends and its gain on the shares: its
     *                              return's less with its other income alone
     * @param estateDisposition     the estate's disposition of the shares on its Schedule 1, its loss cut by the
     *                              stop-loss rule (s. 112(3.2): with the 50% carve-out for shares acquired on death, and
     *                              without it for NewCo shares issued on a post-mortem pipeline)
     * @param capitalDividend       the estate's capital dividends on the shares, every corporation's: the sum of each
     *                              holding's T2054 line 340
     * @param capitalLossesTransferred the part of the estate's loss from dispositions of capital property of the estate
     *                              the legal representative elects the deceased's (s. 164(6)(c)): up to the excess of its
     *                              capital losses in the year over its capital gains (s. 164(6)(a)), each year's where
     *                              the pipeline's sale is in an earlier one than the closing (capitalLossesTransferable)
     * @param saleDisposition       the pipeline's sale of the shares to NewCo on the estate's Schedule 1 for its first
     *                              taxation year, where the closing is in a later one (else it is in estateDisposition):
     *                              a loss of its outlays, deemed nil (s. 40(3.4)(a)) but for saleCapitalLossesTransferred
     *                              (s. 40(3.61)), the rest released in estateDisposition at the closing (s. 40(3.4)(b))
     * @param saleCapitalLossesTransferred the part of capitalLossesTransferred elected from that first year: the sale's
     *                              loss first (a convention: the split moves no tax); null where saleDisposition is null
     * @param capitalGain           the shares' gain at death on the final return, the deceased's capitalGain (the
     *                              same whatever the way): with capitalLossesTransferred filed apart (s. 164(6)(c)
     *                              deems them the deceased's own losses, in Schedule 3's line 19700, not a change to
     *                              the shares' rows), what Schedule 3 Part 3 holds of these shares on the return the
     *                              way files; given for the filings that read an outcome alone, written once, on the
     *                              deceased
     * @param dividendRefundForgone the refund the corporations keep off the deceased's shares the way taken (s.
     *                              129(1)(a): a refund only on the taxable dividends they do pay), settled with the
     *                              others at their ways taken and the distributions given; negative, what's paid
     *                              more; none where the way pays the wind-up's taxable dividends
     * @param partIII1Tax           the corporations' Part III.1 tax the deceased's shares bear (s. 185.1(1)(a): 20% of
     *                              an excessive eligible dividend designation not elected under s. 185.1(2)), where
     *                              given distributions' eligible dividends pass the GRIP: a debt the corporation pays
     *                              before what it distributes, kept off the shares as the refund is
     * @param finalReturnElections  the elections the way's final return filing took (its finalReturnElections entry),
     *                              the household's returns', as chosen where the request left them out
     */
    @Builder(toBuilder = true)
    public record Outcome(
            PersonalTax finalReturn,
            GraduatedRateEstateTax estate,
            SharesAtDeathRules.WindUpDisposition estateDisposition,

            @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
            Money capitalDividend,

            @Statute(act = Act.INCOME_TAX_ACT, section = "164(6)", name = "Graduated rate estate's loss carried back")
            Money capitalLossesTransferred,

            SharesAtDeathRules.@Nullable WindUpDisposition saleDisposition,

            @Statute(act = Act.INCOME_TAX_ACT, section = "164(6)", name = "Graduated rate estate's loss carried back")
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.61)", name = "Exception — estate loss carried back")
            @Nullable
            Money saleCapitalLossesTransferred,

            @FormLine(
                    form = Form.T1_SCHEDULE_3,
                    line = "Part 3 column 5",
                    name = "Gain or loss",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            @JsonIgnore
            Money capitalGain,

            @Planner Money estateTax,
            @Planner Money taxOnShares,
            @Planner Money toHeirs,
            @Planner Money dividendRefundForgone,
            @Planner Money partIII1Tax,
            PersonalTaxElections finalReturnElections) {

        public Outcome {
            requireNonNull(finalReturnElections);
            requireNonNull(finalReturn);
            requireNonNull(estate);
            requireNonNull(capitalDividend);
            requireNonNull(estateDisposition);
            requireNonNull(capitalLossesTransferred);
            requireNonNull(capitalGain);
            requireNonNull(estateTax);
            requireNonNull(taxOnShares);
            requireNonNull(toHeirs);
            requireNonNull(dividendRefundForgone);
            requireNonNull(partIII1Tax);
        }

        /**
         * The most of the estate's capital losses the legal representative may elect the deceased's (s. 164(6)(a),
         * (c)): the excess of its capital losses over its capital gains in its taxation year with the shares'
         * dispositions; where the pipeline's sale is in an earlier one than the closing, that year's (the sale's loss,
         * s. 40(3.61)) and the closing's had all of it been elected there.
         */
        public Money capitalLossesTransferable() {
            if (saleDisposition == null || saleCapitalLossesTransferred == null) {
                return estateDisposition.carriedBack();
            }
            Money saleLoss = saleDisposition.carriedBack();
            Money released = saleLoss.minus(saleCapitalLossesTransferred);
            return saleLoss.plus(
                    estateDisposition.capitalGain().plus(released).negate().atLeastZero());
        }
    }
}
