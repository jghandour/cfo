package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Fraction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;

/**
 * The dividends it received (Schedule 3) and the Part IV tax on them: portfolio dividends at the Part IV rate (s.
 * 186(1)(a)), a connected corporation's at their share of the payer's refund (s. 186(1)(b)), into the pool the refund
 * came from.
 *
 * @param taxable           every taxable dividend received, deducted from taxable income (s. 112)
 * @param eligibleReceived  the eligible ones, which add to GRIP
 * @param partIV            the Part IV tax on them, each connected payer's apart
 * @param capitalReceived   the capital dividends received, s. 184(3)(d)'s separate taxable dividends not among them
 * @param separateReceived  of the capital dividends the request gives as received, those separate taxable dividends,
 *                          by the day the payer's original dividend became payable, when (d)(ii) has them received
 */
@Builder(toBuilder = true)
record T2Schedule3(
        Money eligiblePortfolio,
        Money nonEligiblePortfolio,
        Money taxable,
        Money eligiblePortfolioPartIV,
        Money nonEligiblePortfolioPartIV,
        Money connectedEligible,
        Money connectedNonEligible,
        PartIVTax partIV,
        Money eligibleReceived,
        Money capitalReceived,
        SortedMap<LocalDate, Money> separateReceived) {

    T2Schedule3 {
        requireNonNull(eligiblePortfolio);
        requireNonNull(nonEligiblePortfolio);
        requireNonNull(taxable);
        requireNonNull(eligiblePortfolioPartIV);
        requireNonNull(nonEligiblePortfolioPartIV);
        requireNonNull(connectedEligible);
        requireNonNull(connectedNonEligible);
        requireNonNull(partIV);
        requireNonNull(eligibleReceived);
        requireNonNull(capitalReceived);
        separateReceived = Collections.unmodifiableSortedMap(new TreeMap<>(separateReceived));
    }

    Money portfolio() {
        return eligiblePortfolio.plus(nonEligiblePortfolio);
    }

    /**
     * Part 1's column 240 totalled over its rows, each written in dollars: the T2's line 320 (the T2 Guide: "the total
     * of columns 235 and 240 of Schedule 3").
     */
    Money taxableDividendsDeductible() {
        Money total = Money.ZERO;
        for (var row : partIV.connected().values()) {
            total = total.plus(row.taxableDividends());
        }
        for (var row : partIV.portfolio().values()) {
            total = total.plus(row.taxableDividends());
        }
        return total;
    }

    /**
     * With the non-capital losses claimed against its Part IV (Schedule 4 line 135, s. 186(1)(c), (d)): 38 1/3% of
     * them comes off.
     */
    T2Schedule3 withLossesClaimed(Money losses, Fraction partIVRate) {
        if (!losses.isPositive()) {
            return this;
        }
        return toBuilder()
                .partIV(partIV.withLossReduction(
                        losses.times(partIVRate).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP)))
                .build();
    }

    /** Its lines, with the taxable dividends the corporation paid. */
    T2Schedule3Lines lines(Dividends paid) {
        return T2Schedule3Lines.builder()
                .partIVBeforeDeductions(partIV.beforeDeductions())
                .lossReduction(partIV.lossReduction())
                .partIVTax(partIV.total())
                .connectedToEligibleRdtoh(connectedEligible)
                .portfolioToEligibleRdtoh(eligiblePortfolioPartIV)
                .taxableDividendsPaid(paid.taxable().roundedToDollar())
                .eligibleDividendsPaid(paid.eligible().roundedToDollar())
                .build();
    }

    /** @param payers the year's tax of each corporation in the request that paid it a dividend, worked out first */
    static T2Schedule3 of(
            Year year,
            CorporateTaxYear c,
            CorporateTaxTables.Federal fed,
            Map<CorporationId, CorporateTax> payers,
            List<CorporateTaxYear> all) {
        Money eligiblePortfolio = Money.ZERO;
        Money nonEligiblePortfolio = Money.ZERO;
        Fraction partIVRate = fed.getPartIVTaxRate();
        Money connectedEligible = Money.ZERO;
        Money connectedNonEligible = Money.ZERO;
        var partIVByPayer = new LinkedHashMap<CorporationId, PartIVTax.Connected>();
        var connectedRows = new LinkedHashMap<PayerRow, Dividends>();
        Money capitalReceived = Money.ZERO;
        Money connectedTaxable = Money.ZERO;
        Money connectedEligibleReceived = Money.ZERO;
        var separateReceived = new TreeMap<LocalDate, Money>();
        var portfolioByPayer = new LinkedHashMap<CorporationId, PartIVTax.Portfolio>();
        Money eligiblePortfolioPartIV = Money.ZERO;
        Money portfolioPartIV = Money.ZERO;
        for (var received : c.getDividendsReceived()) {
            var asReceived = asReceived(year, c, received, payers, all, partIVRate);
            var dividends = asReceived.dividends();
            capitalReceived = capitalReceived.plus(dividends.capital());
            asReceived.separateByDay().forEach((day, amount) -> separateReceived.merge(day, amount, Money::plus));
            if (!Connection.connected(c, received)) {
                eligiblePortfolio = eligiblePortfolio.plus(dividends.eligible());
                nonEligiblePortfolio = nonEligiblePortfolio.plus(dividends.nonEligible());
                portfolioPartIV = portfolioPartIV.plus(partIVOn(dividends.taxable(), partIVRate));
                eligiblePortfolioPartIV = eligiblePortfolioPartIV.plus(partIVOn(dividends.eligible(), partIVRate));
                if (dividends.taxable().isPositive()) {
                    portfolioByPayer.merge(
                            received.getFromCorporationId(),
                            portfolioRow(dividends.taxable(), dividends.eligible(), partIVRate),
                            PartIVTax.Portfolio::plus);
                }
                continue;
            }
            connectedRows.merge(
                    PayerRow.builder()
                            .payerId(received.getFromCorporationId())
                            .payer(payer(received, payers, all))
                            .build(),
                    dividends,
                    Dividends::plus);
            connectedTaxable = connectedTaxable.plus(dividends.taxable());
            connectedEligibleReceived = connectedEligibleReceived.plus(dividends.eligible());
        }
        for (var row : connectedRows.entrySet()) {
            var partIV = partIV(row.getValue(), row.getKey().payer());
            connectedEligible = connectedEligible.plus(partIV.partIVToEligibleRdtoh());
            connectedNonEligible = connectedNonEligible.plus(partIV.partIVToNonEligibleRdtoh());
            partIVByPayer.merge(row.getKey().payerId(), partIV, PartIVTax.Connected::plus);
        }
        Money nonEligiblePortfolioPartIV = portfolioPartIV.minus(eligiblePortfolioPartIV);
        return T2Schedule3.builder()
                .eligiblePortfolio(eligiblePortfolio)
                .nonEligiblePortfolio(nonEligiblePortfolio)
                .taxable(connectedTaxable.plus(eligiblePortfolio).plus(nonEligiblePortfolio))
                .eligiblePortfolioPartIV(eligiblePortfolioPartIV)
                .nonEligiblePortfolioPartIV(nonEligiblePortfolioPartIV)
                .connectedEligible(connectedEligible)
                .connectedNonEligible(connectedNonEligible)
                .partIV(PartIVTax.builder()
                        .portfolioDividends(portfolioPartIV)
                        .connected(partIVByPayer)
                        .portfolio(portfolioByPayer)
                        .lossReduction(Money.ZERO)
                        .build())
                .eligibleReceived(eligiblePortfolio.plus(connectedEligibleReceived))
                .capitalReceived(capitalReceived)
                .separateReceived(separateReceived)
                .build();
    }

    /** A row of Part 1 for dividends from a payer it isn't connected with: columns 240, 242 and 275. */
    private static PartIVTax.Portfolio portfolioRow(Money taxable, Money eligible, Fraction partIVRate) {
        return PartIVTax.Portfolio.builder()
                .taxableDividends(taxable.roundedToDollar())
                .eligibleDividends(eligible.roundedToDollar())
                .partIV(partIVOn(taxable, partIVRate))
                .build();
    }

    /**
     * A portfolio dividend's row of Part 1 (columns F to H, K): the dividend and its Part IV, each written in whole
     * dollars, which Part 2 totals.
     */
    private static Money partIVOn(Money dividends, Fraction partIVRate) {
        return dividends.roundedToDollar().times(partIVRate).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
    }

    /** As the holder receives it, the payer's elections applied ({@link DividendsAsReceived}). */
    private static DividendsAsReceived asReceived(
            Year year,
            CorporateTaxYear holder,
            TaxableDividendReceived received,
            Map<CorporationId, CorporateTax> payers,
            List<CorporateTaxYear> all,
            Fraction partIVRate) {
        var id = received.getFromCorporationId();
        var payer = payers.get(id);
        return DividendsAsReceived.of(
                received, holder, year, payer, payer == null ? null : CorporateTaxYear.get(all, id), partIVRate);
    }

    /**
     * A payer in the request, from its return, its taxable dividends as designated ({@link CorporateTax#asTaxable}): what
     * it elected separate of its eligible ones isn't among those its eligible refund is shared by; one outside it, as
     * the request gives its figures.
     */
    private static PayerYear payer(
            TaxableDividendReceived received, Map<CorporationId, CorporateTax> payers, List<CorporateTaxYear> all) {
        return received.findPayer()
                .orElseGet(() -> payer(
                        getRequired(payers, received.getFromCorporationId()),
                        CorporateTaxYear.get(all, received.getFromCorporationId())));
    }

    /** A payer in the request's figures, from its return: as {@link #payer(TaxableDividendReceived, Map, List)}. */
    static PayerYear payer(CorporateTax tax, CorporateTaxYear payerYear) {
        var paid = tax.asTaxable(payerYear.getDividendsPaid());
        var refund = tax.dividendRefund();
        return PayerYear.builder()
                .taxableDividendsPaid(paid.taxable())
                .eligibleDividendsPaid(paid.eligible())
                .eligibleDividendRefund(refund.eligible())
                .nonEligibleDividendRefund(refund.nonEligible())
                .additionalNonEligibleDividendRefund(refund.additionalNonEligible())
                .build();
    }

    /**
     * A connected payer's row of Part 1: one for each of its taxation years the dividends were received in (column D),
     * as the form has it ("use a separate line ... according to each tax year of the payer corporation"), so all those
     * from one year on one row, whose columns G and H are their totals. A payer the request gives figures for is in the
     * year those figures are; one in the request, in the year of its return.
     */
    @Builder(toBuilder = true)
    private record PayerRow(CorporationId payerId, PayerYear payer) {}

    /**
     * s. 186(1)(b): the payer's dividend refund for its year in which it paid the dividends, times their share of the
     * taxable dividends it paid (Schedule 3's columns G, I, J and L). Of it, the eligible RDTOH takes what the dividends
     * caused the payer to be refunded from its own (s. 129(4) "eligible refundable dividend tax on hand" (a)(ii), "to
     * the extent"): as Schedule 3's note 5 reads it, the eligible part received at the payer's eligible refund (CC) per
     * dollar of its eligible dividends (465), the rest at its additional refund (II) per dollar of its others (470),
     * no more than their Part IV (column M).
     */
    private static PartIVTax.Connected partIV(Dividends received, PayerYear payer) {
        // Each column as the row writes it, in whole dollars: the dividends received (G, H), the payer's taxable
        // dividends paid (I, its line 460), its eligible ones (note 5's line 465) and its refund (J, its line 784).
        // A row never receives past what its payer paid (given by its figures, ReceivedWithinWhatThePayerPaid; in the
        // request, its line 460 with its winding-up's deemed dividend, refused after the year), so no cap.
        Money taxable = received.taxable().roundedToDollar();
        Money eligible = received.eligible().roundedToDollar().min(taxable);
        Money paidOut = payer.getTaxableDividendsPaid().roundedToDollar();
        var row = PartIVTax.Connected.builder().taxableDividends(taxable).eligibleDividends(eligible);
        if (!paidOut.isPositive()) {
            return row.partIV(Money.ZERO).partIVToEligibleRdtoh(Money.ZERO).build();
        }
        Money eligiblePaid = payer.getEligibleDividendsPaid().roundedToDollar();
        Money total = payer.dividendRefund()
                .roundedToDollar()
                .proRata(taxable, paidOut)
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        WorkingMoney onEligible =
                perDollar(payer.getEligibleDividendRefund().roundedToDollar(), eligible, eligiblePaid);
        WorkingMoney onOthers = perDollar(
                payer.getAdditionalNonEligibleDividendRefund().roundedToDollar(),
                taxable.minus(eligible),
                paidOut.minus(eligiblePaid));
        return row.partIV(total)
                .partIVToEligibleRdtoh(onEligible
                        .plus(onOthers)
                        .min(total.toWorking())
                        .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP))
                .build();
    }

    /** {@code refund} × {@code received} ÷ {@code paid}, one product, nil where the payer paid none. */
    private static WorkingMoney perDollar(Money refund, Money received, Money paid) {
        return paid.isPositive() ? refund.proRata(received, paid) : WorkingMoney.ZERO;
    }
}
