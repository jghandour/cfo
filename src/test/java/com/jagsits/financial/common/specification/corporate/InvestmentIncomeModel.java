package com.jagsits.financial.common.specification.corporate;

import static com.jagsits.financial.common.specification.corporate.Amounts.MC;
import static com.jagsits.financial.common.specification.corporate.Amounts.excess;
import static com.jagsits.financial.common.specification.corporate.Amounts.least;
import static com.jagsits.financial.common.specification.corporate.Amounts.nil;
import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Group (3): a Canadian-controlled private corporation's investment income for a taxation year after 2018, worked from
 * the law independently of the engine: the refundable tax on it (ITA s. 123.3), Part IV on the dividends it receives
 * (s. 186, Schedule 3), its two refundable dividend tax on hand accounts (s. 129(4), (4.1), (4.2)) and its dividend
 * refund (s. 129(1)(a)), as stored in src/test/resources/law (ita-2026-11-29) and src/test/resources/forms (the T2
 * 10/2026's pages 6 and 7, Schedule 3's 25 edition).
 *
 * <p>Taken from groups (1) and (2): taxable income (line 360), the least of lines 400, 405, 410 and 428, aggregate and
 * foreign investment income (Schedule 7 lines 092, 079), the foreign non-business income tax credit (line 632), Part I
 * tax (line 700) and the non-capital losses claimed against Part IV (Schedule 4 line 135). From group (4): the taxable
 * dividends paid, after any s. 184(3) or 185.1(2) election.
 *
 * <p>Facts the case can't express, so the model assumes them: that the corporation was a private corporation at the
 * end of the year before; that no dividend it received bears Part IV.1 (Schedule 43) or was from a foreign affiliate;
 * that no dividend it paid was to a bankrupt controlling corporation (s. 129(1.1)) or on a share bought to obtain the
 * refund (s. 129(1.2)); that no ERDTOH or NERDTOH came on an amalgamation or wind-up (lines 525, 540); no farm losses
 * (lines 340, 345), no foreign business income tax credit (line 636) and no investment tax credit refund (line 780);
 * that this is not its first year after 2018 (s. 129(5); s. 129(4) "eligible refundable dividend tax on hand"
 * (a)(iii)); and that each connected payer's figures are those of its year in which it paid the dividend (Schedule 3's
 * column D).
 */
public final class InvestmentIncomeModel {

    private static final CorporateReferenceData.FederalYear FEDERAL = CorporateReferenceData.federal();

    /** 38 1/3%: s. 186(1)(a). */
    public static final Amounts.Fraction PART_IV_RATE = FEDERAL.partIVTaxRate();

    /** 38 1/3%: s. 129(1)(a). */
    private static final Amounts.Fraction DIVIDEND_REFUND_RATE = FEDERAL.dividendRefundRate();

    /** 30 2/3%: s. 129(4) "non-eligible refundable dividend tax on hand" (a). */
    private static final Amounts.Fraction REFUNDABLE_RATE = FEDERAL.investmentRefundableRate();

    /** 10 2/3%: s. 123.3. */
    private static final Amounts.Fraction ADDITIONAL_RATE = FEDERAL.additionalRefundableTaxRate();

    private static final BigDecimal FOREIGN_INVESTMENT_RATE = FEDERAL.foreignIncomeAllowanceRate();

    /** 100/(38 2/3): s. 129(4) "non-eligible refundable dividend tax on hand" (a)(ii)(B). */
    private static final Amounts.Fraction NON_BUSINESS_CREDIT_GROSS_UP = new Amounts.Fraction(
            /* numerator= */ FEDERAL.foreignTaxCreditDivisorRate().denominator(),
            /* denominator= */ FEDERAL.foreignTaxCreditDivisorRate().numerator());

    /** s. 248(1) "relevant factor" (b): 1/(38% − 13%), the s. 123.4(1) general rate reduction percentage after 2011. */
    private static final BigDecimal RELEVANT_FACTOR =
            BigDecimal.ONE.divide(FEDERAL.partIRate().subtract(FEDERAL.generalReductionRate()), MC);

    private InvestmentIncomeModel() {}

    /**
     * A connected payer's figures for its year in which it paid the dividend (Schedule 3's columns I and J; its own
     * T2's line 465 and page 7's CC, FF and II).
     */
    @Builder(toBuilder = true)
    public record ConnectedPayer(
            BigDecimal taxableDividendsPaid,
            BigDecimal eligibleDividendsPaid,
            BigDecimal eligibleDividendRefund,
            BigDecimal nonEligibleDividendRefund,
            BigDecimal additionalNonEligibleDividendRefund) {
        public ConnectedPayer {
            requireNonNull(taxableDividendsPaid);
            requireNonNull(eligibleDividendsPaid);
            requireNonNull(eligibleDividendRefund);
            requireNonNull(nonEligibleDividendRefund);
            requireNonNull(additionalNonEligibleDividendRefund);
        }

        public BigDecimal dividendRefund() {
            return Amounts.sum(eligibleDividendRefund, nonEligibleDividendRefund, additionalNonEligibleDividendRefund);
        }
    }

    /**
     * Group (3)'s facts in {@link CorporateTaxCase}: the year before's balances and refunds (T2 lines 520, 535, 570,
     * 575), each connected payer's figures, and the taxable dividends paid that qualify for a refund (Schedule 3 lines
     * 460 and 465, eligible as designated under s. 89(14), before any election).
     *
     * @param erdtohTransferred  line 525: a subsidiary's ERDTOH wound up into it in the year (s. 87(2)(aa) through s.
     *                           88(1)(e.2)), the parent's filing's ({@link SubsidiaryWindUp}), nil where none
     * @param nerdtohTransferred line 540, the same of its NERDTOH
     * @param connectedPayers one for each connected dividend in {@link CorporateTaxCase#dividendsReceived}, in order;
     *                        past the list's end, a payer that got no refund
     */
    @Builder(toBuilder = true)
    public record Facts(
            BigDecimal erdtohPrior,
            BigDecimal nerdtohPrior,
            BigDecimal eligibleRefundPrior,
            BigDecimal nonEligibleRefundPrior,
            List<ConnectedPayer> connectedPayers,
            BigDecimal taxableDividendsPaid,
            BigDecimal eligibleDividendsPaid,
            @Nullable BigDecimal erdtohTransferred,
            @Nullable BigDecimal nerdtohTransferred) {
        public Facts {
            requireNonNull(erdtohPrior);
            requireNonNull(nerdtohPrior);
            requireNonNull(eligibleRefundPrior);
            requireNonNull(nonEligibleRefundPrior);
            connectedPayers = List.copyOf(connectedPayers);
            requireNonNull(taxableDividendsPaid);
            requireNonNull(eligibleDividendsPaid);
            // A case's text from before they were drawn reads them as absent.
            erdtohTransferred = erdtohTransferred == null ? BigDecimal.ZERO : erdtohTransferred;
            nerdtohTransferred = nerdtohTransferred == null ? BigDecimal.ZERO : nerdtohTransferred;
        }

        @Override
        public BigDecimal erdtohTransferred() {
            return requireNonNull(erdtohTransferred);
        }

        @Override
        public BigDecimal nerdtohTransferred() {
            return requireNonNull(nerdtohTransferred);
        }

        public static FactsBuilder builder() {
            return new FactsBuilder()
                    .erdtohPrior(BigDecimal.ZERO)
                    .nerdtohPrior(BigDecimal.ZERO)
                    .eligibleRefundPrior(BigDecimal.ZERO)
                    .nonEligibleRefundPrior(BigDecimal.ZERO)
                    .erdtohTransferred(BigDecimal.ZERO)
                    .nerdtohTransferred(BigDecimal.ZERO)
                    .connectedPayers(List.of())
                    .taxableDividendsPaid(BigDecimal.ZERO)
                    .eligibleDividendsPaid(BigDecimal.ZERO);
        }
    }

    /**
     * A taxable dividend deductible under s. 112 (Schedule 3's column G), its eligible part (column H).
     *
     * @param payer           the payer when it is connected with the corporation (s. 186(4), with s. 186(2)'s control
     *                         and s. 251(2)'s relation settled as the case's fact)
     */
    @Builder(toBuilder = true)
    public record Received(
            BigDecimal taxable,
            BigDecimal eligible,
            @Nullable ConnectedPayer payer) {
        public Received {
            requireNonNull(taxable);
            requireNonNull(eligible);
        }
    }

    /**
     * The year's figures the group works on, from the T2's other lines and {@link Facts}.
     *
     * @param smallBusinessIncome the least of lines 400, 405, 410 and 428 (s. 125(1)(a) to (c))
     * @param partITax            line 700 (line 604 in it) less the investment tax credit refund (line 780)
     * @param lossesClaimed       non-capital losses, the year's and others', claimed to reduce Part IV (lines 330, 335)
     * @param eligibleDividendsPaid included in {@code taxableDividendsPaid}, both qualifying for a refund (lines 465,
     *                            460)
     * @param erdtohPrior         line 520, line 530 of the year before
     * @param eligibleRefundPrior the year before's refund from ERDTOH (line 570: its CC and II)
     * @param nonEligibleRefundPrior the year before's refund from NERDTOH (line 575: its FF)
     */
    @Builder(toBuilder = true)
    public record Case(
            BigDecimal taxableIncome,
            BigDecimal smallBusinessIncome,
            BigDecimal aggregateInvestmentIncome,
            BigDecimal foreignInvestmentIncome,
            BigDecimal foreignNonBusinessIncomeTaxCredit,
            BigDecimal foreignBusinessIncomeTaxCredit,
            BigDecimal partITax,
            List<Received> received,
            BigDecimal lossesClaimed,
            BigDecimal taxableDividendsPaid,
            BigDecimal eligibleDividendsPaid,
            BigDecimal erdtohPrior,
            BigDecimal nerdtohPrior,
            BigDecimal eligibleRefundPrior,
            BigDecimal nonEligibleRefundPrior,
            BigDecimal erdtohTransferred,
            BigDecimal nerdtohTransferred) {
        public Case {
            requireNonNull(taxableIncome);
            requireNonNull(smallBusinessIncome);
            requireNonNull(aggregateInvestmentIncome);
            requireNonNull(foreignInvestmentIncome);
            requireNonNull(foreignNonBusinessIncomeTaxCredit);
            requireNonNull(foreignBusinessIncomeTaxCredit);
            requireNonNull(partITax);
            received = List.copyOf(received);
            requireNonNull(lossesClaimed);
            requireNonNull(taxableDividendsPaid);
            requireNonNull(eligibleDividendsPaid);
            requireNonNull(erdtohPrior);
            requireNonNull(nerdtohPrior);
            requireNonNull(eligibleRefundPrior);
            requireNonNull(nonEligibleRefundPrior);
            requireNonNull(erdtohTransferred);
            requireNonNull(nerdtohTransferred);
        }

        public static CaseBuilder builder() {
            return new CaseBuilder()
                    .taxableIncome(BigDecimal.ZERO)
                    .smallBusinessIncome(BigDecimal.ZERO)
                    .aggregateInvestmentIncome(BigDecimal.ZERO)
                    .foreignInvestmentIncome(BigDecimal.ZERO)
                    .foreignNonBusinessIncomeTaxCredit(BigDecimal.ZERO)
                    .foreignBusinessIncomeTaxCredit(BigDecimal.ZERO)
                    .partITax(BigDecimal.ZERO)
                    .received(List.of())
                    .lossesClaimed(BigDecimal.ZERO)
                    .taxableDividendsPaid(BigDecimal.ZERO)
                    .eligibleDividendsPaid(BigDecimal.ZERO)
                    .erdtohPrior(BigDecimal.ZERO)
                    .nerdtohPrior(BigDecimal.ZERO)
                    .eligibleRefundPrior(BigDecimal.ZERO)
                    .nonEligibleRefundPrior(BigDecimal.ZERO)
                    .erdtohTransferred(BigDecimal.ZERO)
                    .nerdtohTransferred(BigDecimal.ZERO);
        }

        /**
         * From the T2's lines before it.
         *
         * @param eligibleDividendsPaid after s. 185.1(2)(a) (Schedule 53's group); its (b)'s separate dividend is the
         *                              elected part of the original, already in the taxable dividends paid (line 460)
         * @param separateTaxableDividends what s. 184(3)(c) makes taxable dividends (not eligible) of capital dividends
         */
        static Case of(
                CorporateTaxCase c,
                TaxableIncome.Lines taxableIncome,
                Schedule4.Lines schedule4,
                Schedule7.Lines schedule7,
                SmallBusinessDeduction.Lines deduction,
                Schedule21.Lines foreignTaxCredit,
                PartITax.Lines partI,
                BigDecimal eligibleDividendsPaid,
                BigDecimal separateTaxableDividends) {
            Facts facts = c.investmentIncome();
            return builder()
                    .taxableIncome(taxableIncome.taxableIncome())
                    .smallBusinessIncome(deduction.least())
                    .aggregateInvestmentIncome(schedule7.aggregateInvestmentIncome())
                    .foreignInvestmentIncome(schedule7.foreignInvestmentIncome())
                    .foreignNonBusinessIncomeTaxCredit(foreignTaxCredit.foreignNonBusinessIncomeTaxCredit())
                    .partITax(partI.partITax())
                    .received(received(c))
                    .lossesClaimed(schedule4
                            .nonCapitalAppliedForPartIV()
                            .add(Amounts.line(c.losses().nonCapitalLossesCarriedBackForPartIV())))
                    .taxableDividendsPaid(facts.taxableDividendsPaid().add(separateTaxableDividends))
                    .eligibleDividendsPaid(eligibleDividendsPaid)
                    .erdtohPrior(facts.erdtohPrior())
                    .nerdtohPrior(facts.nerdtohPrior())
                    .eligibleRefundPrior(facts.eligibleRefundPrior())
                    .nonEligibleRefundPrior(facts.nonEligibleRefundPrior())
                    .erdtohTransferred(facts.erdtohTransferred())
                    .nerdtohTransferred(facts.nerdtohTransferred())
                    .build();
        }

        static List<Received> received(CorporateTaxCase c) {
            Iterator<ConnectedPayer> payers =
                    c.investmentIncome().connectedPayers().iterator();
            List<Received> received = new ArrayList<>();
            for (CorporateTaxCase.DividendReceived d : c.dividendsReceived()) {
                if (d.taxable()) {
                    var r = Received.builder()
                            .taxable(d.amount())
                            .eligible(d.type() == CorporateTaxCase.DividendType.ELIGIBLE ? d.amount() : BigDecimal.ZERO)
                            .payer(d.connected() ? payer(payers, d.amount()) : null)
                            .build();
                    if (d.otherPart()) {
                        // The rest of the dividend before it, one dividend of which part is designated eligible (s.
                        // 89(14)): a wind-up's s. 84(2) dividend, as SubsidiaryWindUp gives it.
                        Received last = received.getLast();
                        received.set(
                                received.size() - 1,
                                new Received(
                                        last.taxable().add(r.taxable()),
                                        last.eligible().add(r.eligible()),
                                        r.payer()));
                    } else {
                        received.add(r);
                    }
                }
            }
            return received;
        }

        private static ConnectedPayer payer(Iterator<ConnectedPayer> payers, BigDecimal received) {
            if (payers.hasNext()) {
                return payers.next();
            }
            return ConnectedPayer.builder()
                    .taxableDividendsPaid(received)
                    .eligibleDividendsPaid(BigDecimal.ZERO)
                    .eligibleDividendRefund(BigDecimal.ZERO)
                    .nonEligibleDividendRefund(BigDecimal.ZERO)
                    .additionalNonEligibleDividendRefund(BigDecimal.ZERO)
                    .build();
        }
    }

    /**
     * Schedule 3's Part 1 columns totalled over its rows (240 the taxable dividends, 242 their eligible part, 275 the
     * Part IV before deductions, 280 a connected payer's part of it for the ERDTOH) and Part 2, each line written in
     * dollars ({@link Amounts#line}).
     */
    @Form("SCHEDULE_3")
    @Builder(toBuilder = true)
    public record Schedule3Lines(
            @Line("240") BigDecimal taxableDividends,
            @Line("242") BigDecimal eligibleDividends,
            @Line("275") BigDecimal partIVByRow,
            @Line("280") BigDecimal connectedPartIVByRow,
            @Line("2A") BigDecimal beforeDeductions,
            @Line("2D") BigDecimal lossReduction,
            @Line("360") BigDecimal payable,
            @Line("2G") BigDecimal connectedForErdtoh,
            @Line("2J") BigDecimal nonConnectedEligible,
            @Line("460") BigDecimal taxableDividendsPaid,
            @Line("465") BigDecimal eligibleDividendsPaid) {}

    /** The T2's pages 6 and 7, each line written in dollars. */
    @Form("T2")
    @Builder(toBuilder = true)
    public record Lines(
            @Line("450") BigDecimal refundablePortion,
            @Line("520") BigDecimal erdtohPrevious,
            @Line("525") BigDecimal erdtohTransferred,
            @Line("570") BigDecimal eligibleRefundPrevious,
            @Line("535") BigDecimal nerdtohPrevious,
            @Line("540") BigDecimal nerdtohTransferred,
            @Line("575") BigDecimal nonEligibleRefundPrevious,
            @Line("530") BigDecimal erdtoh,
            @Line("545") BigDecimal nerdtoh,
            @Line("CC") BigDecimal eligibleDividendRefund,
            @Line("FF") BigDecimal nonEligibleDividendRefund,
            @Line("II") BigDecimal additionalNonEligibleDividendRefund,
            @Line("784") BigDecimal dividendRefund,
            Schedule3Lines schedule3) {}

    public static Lines of(Case c) {
        Schedule3Lines schedule3 = schedule3(c);
        BigDecimal refundablePortion = refundablePortion(c);
        BigDecimal erdtoh = erdtoh(c, schedule3);
        BigDecimal nerdtoh = nerdtoh(c, refundablePortion, schedule3);
        BigDecimal eligibleRefund = eligibleRefund(schedule3, erdtoh);
        BigDecimal nonEligibleShare = nonEligibleShare(schedule3);
        BigDecimal nonEligibleRefund = nonEligibleShare.min(nerdtoh);
        BigDecimal additional = least(excess(nonEligibleShare, nerdtoh), excess(erdtoh, eligibleRefund));
        return Lines.builder()
                .refundablePortion(refundablePortion)
                .erdtohPrevious(Amounts.line(c.erdtohPrior()))
                .erdtohTransferred(Amounts.line(c.erdtohTransferred()))
                .eligibleRefundPrevious(Amounts.line(c.eligibleRefundPrior()))
                .nerdtohPrevious(nil(Amounts.line(c.nerdtohPrior())))
                .nerdtohTransferred(Amounts.line(c.nerdtohTransferred()))
                .nonEligibleRefundPrevious(Amounts.line(c.nonEligibleRefundPrior()))
                .erdtoh(erdtoh)
                .nerdtoh(nerdtoh)
                .eligibleDividendRefund(eligibleRefund)
                .nonEligibleDividendRefund(nonEligibleRefund)
                .additionalNonEligibleDividendRefund(additional)
                .dividendRefund(Amounts.sum(eligibleRefund, nonEligibleRefund, additional))
                .schedule3(schedule3)
                .build();
    }

    /** s. 123.3: line 604, which the T2 puts on page 8 with Part I tax (PartITax's). */
    public static BigDecimal refundableTax(
            BigDecimal taxableIncome, BigDecimal smallBusinessIncome, BigDecimal aggregateInvestmentIncome) {
        return ADDITIONAL_RATE.of(aggregateInvestmentIncome.min(excess(taxableIncome, smallBusinessIncome)));
    }

    /** s. 129(4) "non-eligible refundable dividend tax on hand" (a), the least of (i) to (iii): line 450. */
    public static BigDecimal refundablePortion(Case c) {
        BigDecimal investment = nil(REFUNDABLE_RATE
                .of(c.aggregateInvestmentIncome())
                .subtract(excess(
                        c.foreignNonBusinessIncomeTaxCredit(),
                        FOREIGN_INVESTMENT_RATE.multiply(c.foreignInvestmentIncome()))));
        BigDecimal taxable = REFUNDABLE_RATE.of(excess(
                c.taxableIncome(),
                Amounts.sum(
                        c.smallBusinessIncome(),
                        NON_BUSINESS_CREDIT_GROSS_UP.of(c.foreignNonBusinessIncomeTaxCredit()),
                        RELEVANT_FACTOR.multiply(c.foreignBusinessIncomeTaxCredit()))));
        return Amounts.line(least(investment, taxable, nil(c.partITax())));
    }

    /**
     * s. 186(1). s. 129(4) "eligible refundable dividend tax on hand" (a)(ii) counts a connected payer's dividends "to
     * the extent" they caused it a refund from its ERDTOH: read as Schedule 3's note 5 does, the payer's eligible refund
     * (CC) over its eligible dividends paid (465) times the eligible part received, plus its additional refund (II)
     * over its non-eligible dividends paid (470) times the rest, no more than the Part IV the dividend bears.
     */
    public static Schedule3Lines schedule3(Case c) {
        BigDecimal beforeDeductions = BigDecimal.ZERO;
        BigDecimal connectedForErdtoh = BigDecimal.ZERO;
        BigDecimal nonConnectedEligible = BigDecimal.ZERO;
        BigDecimal taxableDividends = BigDecimal.ZERO;
        BigDecimal eligibleDividends = BigDecimal.ZERO;
        for (Received r : rows(c.received())) {
            ConnectedPayer payer = r.payer();
            // Part 1's columns, each row written in dollars: the dividend (column F or G, its eligible part H) and its
            // Part IV (column K or L), which Part 2 totals.
            BigDecimal taxable = Amounts.line(r.taxable());
            taxableDividends = taxableDividends.add(taxable);
            eligibleDividends = eligibleDividends.add(Amounts.line(r.eligible()));
            if (payer == null) {
                beforeDeductions = beforeDeductions.add(Amounts.line(PART_IV_RATE.of(taxable)));
                nonConnectedEligible =
                        nonConnectedEligible.add(Amounts.line(PART_IV_RATE.of(Amounts.line(r.eligible()))));
            } else {
                // Columns I and J: the payer's taxable dividends paid and its dividend refund, its lines 460 and 784,
                // in dollars; column L (note 4) J ÷ I × G, one product, and M (note 5) the lesser of it and (i) + (ii),
                // a working figure, each written once. No cap: a row past what its payer paid is refused
                // (receivedPastPaid).
                BigDecimal paid = Amounts.line(payer.taxableDividendsPaid());
                BigDecimal onDividend = paid.signum() == 0
                        ? BigDecimal.ZERO
                        : Amounts.line(Amounts.ratio(
                                Amounts.line(payer.dividendRefund()).multiply(taxable), paid));
                beforeDeductions = beforeDeductions.add(onDividend);
                connectedForErdtoh = connectedForErdtoh.add(
                        Amounts.line(fromPayersErdtoh(r, payer).min(onDividend)));
            }
        }
        BigDecimal lossReduction = Amounts.line(PART_IV_RATE.of(c.lossesClaimed()));
        return Schedule3Lines.builder()
                .taxableDividends(taxableDividends)
                .eligibleDividends(eligibleDividends)
                .partIVByRow(beforeDeductions)
                .connectedPartIVByRow(connectedForErdtoh)
                .beforeDeductions(beforeDeductions)
                .lossReduction(lossReduction)
                .payable(excess(beforeDeductions, lossReduction))
                .connectedForErdtoh(connectedForErdtoh)
                .nonConnectedEligible(nonConnectedEligible)
                .taxableDividendsPaid(Amounts.line(c.taxableDividendsPaid()))
                .eligibleDividendsPaid(Amounts.line(c.eligibleDividendsPaid()))
                .build();
    }

    /**
     * Part 1's column 240 totalled over its rows, each written in dollars: the T2's line 320 (the T2 Guide: "the total
     * of columns 235 and 240 of Schedule 3").
     */
    public static BigDecimal taxableDividendsDeductible(CorporateTaxCase c) {
        return Amounts.sum(rows(Case.received(c)).stream()
                .map(r -> Amounts.line(r.taxable()))
                .toList());
    }

    /**
     * Part 1's rows: a payer's dividends received in one of its taxation years on one ("use a separate line ...
     * according to each tax year of the payer corporation", column D), a non-connected payer's each its own, a
     * portfolio dividend's (from a payer it holds none of the shares of) too. The model tells connected payers apart by their figures: a member's dividends all carry its return's, every other
     * payer figures of its own.
     */
    private static List<Received> rows(List<Received> received) {
        var rows = new ArrayList<Received>();
        var byPayer = new LinkedHashMap<ConnectedPayer, Received>();
        for (Received r : received) {
            if (r.payer() == null) {
                rows.add(r);
            } else {
                byPayer.merge(
                        r.payer(),
                        r,
                        (a, b) -> a.toBuilder()
                                .taxable(a.taxable().add(b.taxable()))
                                .eligible(a.eligible().add(b.eligible()))
                                .build());
            }
        }
        rows.addAll(byPayer.values());
        return rows;
    }

    /**
     * Note 5's (i) + (ii), each one product of figures as written: columns G and H as the row writes them, the payer's
     * CC and II (page 7) and its lines 465 and 470 as its return does; (i) CC × H ÷ 465, (ii) II × (G − H) ÷ 470.
     */
    private static BigDecimal fromPayersErdtoh(Received r, ConnectedPayer payer) {
        BigDecimal eligiblePaid = Amounts.line(payer.eligibleDividendsPaid());
        BigDecimal otherPaid = Amounts.line(payer.taxableDividendsPaid()).subtract(eligiblePaid);
        BigDecimal eligible = Amounts.line(r.eligible());
        BigDecimal onEligible = perDollar(Amounts.line(payer.eligibleDividendRefund()), eligible, eligiblePaid);
        BigDecimal onNonEligible = perDollar(
                Amounts.line(payer.additionalNonEligibleDividendRefund()),
                Amounts.line(r.taxable()).subtract(eligible),
                otherPaid);
        return onEligible.add(onNonEligible);
    }

    /** {@code refund} × {@code received} ÷ {@code paid}, one product, nil where the payer paid none. */
    private static BigDecimal perDollar(BigDecimal refund, BigDecimal received, BigDecimal paid) {
        return paid.signum() <= 0 ? BigDecimal.ZERO : Amounts.ratio(refund.multiply(received), paid);
    }

    /**
     * s. 186(1)(b) reaches the recipient's share of what its payer paid ("the proportion of ... that the amount of
     * the dividend is of the total of all taxable dividends paid by the payer corporation"): a row of a payer whose
     * figures the request gives, received past what it paid as taxable dividends that year, is no figure of the law's.
     * Each such row's number in the request's {@code dividendsReceived}, which lists every dividend (a wind-up's
     * dividend by its first part).
     */
    public static List<Integer> receivedPastPaid(CorporateTaxCase c) {
        Iterator<ConnectedPayer> payers = c.investmentIncome().connectedPayers().iterator();
        var rows = new LinkedHashMap<Integer, BigDecimal>();
        var paid = new LinkedHashMap<Integer, BigDecimal>();
        int entry = -1;
        int row = -1;
        for (CorporateTaxCase.DividendReceived d : c.dividendsReceived()) {
            entry++;
            if (!d.taxable() || !d.connected()) {
                continue;
            }
            // Past the case's list, a payer paid what was received (Case.received's payer).
            BigDecimal payerPaid = payers.hasNext() ? payers.next().taxableDividendsPaid() : d.amount();
            if (!d.otherPart()) {
                row = entry;
                paid.put(row, payerPaid);
            }
            rows.merge(row, d.amount(), BigDecimal::add);
        }
        return rows.entrySet().stream()
                .filter(r -> Amounts.line(r.getValue()).compareTo(Amounts.line(paid.get(r.getKey()))) > 0)
                .map(java.util.Map.Entry::getKey)
                .toList();
    }

    /**
     * s. 129(4) "eligible refundable dividend tax on hand", (a) as s. 129(4.2) deems it: line 530, A + F + Q − G (F a
     * subsidiary's wound up into it, s. 87(2)(aa)).
     */
    public static BigDecimal erdtoh(Case c, Schedule3Lines schedule3) {
        return excess(
                Amounts.sum(
                        Amounts.line(c.erdtohPrior()), Amounts.line(c.erdtohTransferred()), partIVForErdtoh(schedule3)),
                Amounts.line(c.eligibleRefundPrior()));
    }

    /**
     * s. 129(4.2)'s A + B − C. C, when negative (the losses absorbed by the non-eligible dividends' Part IV), reduces
     * nothing: the deemed amount counts only Part IV "in respect of" the eligible dividends of (a), never more than A +
     * B. Applied whenever losses are claimed: where s. 129(4.1)(c) fails because the non-eligible part is nil, A + B − C
     * is all the Part IV payable, the same figure.
     */
    public static BigDecimal partIVForErdtoh(Schedule3Lines schedule3) {
        BigDecimal toErdtoh = schedule3.connectedForErdtoh().add(schedule3.nonConnectedEligible());
        BigDecimal rest = schedule3.beforeDeductions().subtract(toErdtoh);
        return Amounts.line(excess(toErdtoh, excess(schedule3.lossReduction(), rest)));
    }

    /**
     * s. 129(4) "non-eligible refundable dividend tax on hand", (b) the Part IV ERDTOH doesn't take: line 545, B + H + M
     * + P − N.
     */
    public static BigDecimal nerdtoh(Case c, BigDecimal refundablePortion, Schedule3Lines schedule3) {
        BigDecimal partIVForNerdtoh = schedule3.payable().subtract(partIVForErdtoh(schedule3));
        return excess(
                Amounts.sum(
                        nil(Amounts.line(c.nerdtohPrior())),
                        refundablePortion,
                        Amounts.line(c.nerdtohTransferred()),
                        partIVForNerdtoh),
                Amounts.line(c.nonEligibleRefundPrior()));
    }

    /**
     * s. 129(1)(a) on {@code taxableDividendsPaid}, its eligible part {@code eligibleDividendsPaid} (lines 460 and 465,
     * written in dollars), against the year's ERDTOH and NERDTOH (lines 530 and 545): CC + FF + II.
     */
    public static BigDecimal refundOn(
            BigDecimal erdtoh, BigDecimal nerdtoh, BigDecimal taxableDividendsPaid, BigDecimal eligibleDividendsPaid) {
        var paid = Schedule3Lines.builder()
                .taxableDividendsPaid(Amounts.line(taxableDividendsPaid))
                .eligibleDividendsPaid(Amounts.line(eligibleDividendsPaid))
                .build();
        BigDecimal eligibleRefund = eligibleRefund(paid, erdtoh);
        BigDecimal nonEligibleShare = nonEligibleShare(paid);
        return Amounts.sum(
                eligibleRefund,
                nonEligibleShare.min(nerdtoh),
                least(excess(nonEligibleShare, nerdtoh), excess(erdtoh, eligibleRefund)));
    }

    /** s. 129(1)(a)(i): CC, from Schedule 3's line 465 as written. */
    private static BigDecimal eligibleRefund(Schedule3Lines schedule3, BigDecimal erdtoh) {
        return Amounts.line(DIVIDEND_REFUND_RATE.of(schedule3.eligibleDividendsPaid()))
                .min(erdtoh);
    }

    /** s. 129(1)(a)(ii)(A)(I): DD, from lines 460 and 465 as written. */
    private static BigDecimal nonEligibleShare(Schedule3Lines schedule3) {
        return Amounts.line(
                DIVIDEND_REFUND_RATE.of(schedule3.taxableDividendsPaid().subtract(schedule3.eligibleDividendsPaid())));
    }
}
