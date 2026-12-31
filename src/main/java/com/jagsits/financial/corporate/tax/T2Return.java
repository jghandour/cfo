package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's return for the year, the T2 and the province's form, each step its schedule's class: capital gains
 * ({@link T2Schedule6}) and dividends received with their Part IV tax ({@link T2Schedule3}); net income
 * ({@link T2Schedule1}); taxable income ({@link T2TaxableIncome}, with the losses of {@link T2Schedule4} and the gifts
 * of {@link T2Schedule2}); the income the small business deduction reads ({@link T2Schedule7}); federal Part I tax
 * ({@link T2PartI}) and the province's ({@link ProvincialCorporateTax}); the refundable tax and the RDTOH
 * ({@link RefundableDividendTaxOnHand}) and the dividend refund ({@link DividendRefund}); GRIP ({@link T2Schedule53})
 * and the CDA ({@link T2Schedule89}). Each line is to the cent, half up, and the lines after it are from it, as the T2
 * and its schedules are filed. What the associated group's totals give (the business limit's share, next year's limit,
 * the payments) the calculator adds once every return in the group is done.
 */
@RequiredArgsConstructor
final class T2Return {

    private final ByYear<CorporateTaxTables> tablesByYear;
    private final ByProvince<ProvincialCorporateTax> provinces;
    private final TimeLimits timeLimits;

    /**
     * Pre-dividend-payout return state (Schedules 1, 2, 3-received, 4, 6, 7, Part I, provincial tax, RDTOH additions):
     * unchanged across wind-up payout rounds, line 100 trials, and pipeline note trials that vary only dividends paid.
     */
    private final Cache<PreDividendsKey, PreDividends> preDividendsCache =
            Caffeine.newBuilder().maximumSize(512).build();

    /** Full return cache: hits for unchanged corporations in multi-corporation wind-up / pipeline rounds (e.g. OpCo). */
    private final Cache<FullReturnKey, CorporateTax> fullReturnCache =
            Caffeine.newBuilder().maximumSize(512).build();

    /**
     * @param limits the corporation's share of its group's federal and provincial business limits
     * @param payers the year's tax of the corporations that paid it dividends, worked out before its own
     */
    @Builder(toBuilder = true)
    record Basis(
            Year year,
            LawChanges law,
            CorporateTaxYear corporation,
            BusinessLimits.Assigned limits,
            Map<CorporationId, CorporateTax> payers,
            List<CorporateTaxYear> all) {

        Basis {
            requireNonNull(year);
            requireNonNull(law);
            requireNonNull(corporation);
            requireNonNull(limits);
            payers = Maps.copyOf(payers);
            all = List.copyOf(all);
        }
    }

    /**
     * Filed with the s. 20(12) deduction the request gives (nil where it has none to give): only the rest of the foreign
     * tax is non-business-income tax to credit (s. 126(7)). The deduction changes its income and what follows from it,
     * not its gains or the dividends it received.
     */
    CorporateTax tax(Basis basis) {
        var c = basis.corporation();
        boolean anyWindUp = c.findWindUp().isPresent();
        if (!anyWindUp) {
            for (var other : basis.all()) {
                if (other.findWindUp().isPresent()) {
                    anyWindUp = true;
                    break;
                }
            }
        }
        if (!anyWindUp) {
            return finishWithDividends(basis, computePreDividends(basis));
        }
        var preKey = preDividendsKey(basis, c);
        boolean separateWindUp =
                c.findWindUp().filter(WindUpYear::separateDividendElected).isPresent();
        var fullKey = FullReturnKey.builder()
                .pre(preKey)
                .dividendsPaid(c.getDividendsPaid())
                .paidOnWindingUp(c.getPaidOnWindingUp())
                .artificialEligibleDesignation(c.isArtificialEligibleDesignation())
                .separateWindUp(separateWindUp)
                .build();
        var cachedFull = fullReturnCache.getIfPresent(fullKey);
        if (cachedFull != null) {
            return cachedFull;
        }
        var pre = preDividendsCache.get(preKey, _ -> computePreDividends(basis));
        var result = finishWithDividends(basis, pre);
        fullReturnCache.put(fullKey, result);
        return result;
    }

    private static PreDividendsKey preDividendsKey(Basis basis, CorporateTaxYear c) {
        var baseCorp = c.toBuilder()
                .dividendsPaid(Dividends.NONE)
                .paidOnWindingUp(Dividends.NONE)
                .artificialEligibleDesignation(false)
                .windUp(null)
                .instalments(null)
                .instalmentOption(null)
                .provincialInstalments(null)
                .actualInstalments(null)
                .build();
        Money assignedToIt = c.incomeFromPrivateCorporationsTotal().isPositive()
                ? c.businessLimitAssignedToIt(basis.all())
                : Money.ZERO;
        List<PayerSnapshot> relevantPayers;
        var divsReceived = c.getDividendsReceived();
        if (divsReceived.isEmpty()) {
            relevantPayers = List.of();
        } else {
            var seen = new HashSet<CorporationId>(divsReceived.size() * 2);
            var list = new ArrayList<PayerSnapshot>(divsReceived.size());
            var all = basis.all();
            var payers = basis.payers();
            for (int i = 0; i < divsReceived.size(); i++) {
                var payerId = divsReceived.get(i).getFromCorporationId();
                if (payerId != null && seen.add(payerId)) {
                    CorporateTaxYear payerYear = null;
                    for (int j = 0; j < all.size(); j++) {
                        var candidate = all.get(j);
                        if (candidate.getId().equals(payerId)) {
                            payerYear = candidate;
                            break;
                        }
                    }
                    list.add(PayerSnapshot.builder()
                            .id(payerId)
                            .tax(payers.get(payerId))
                            .year(payerYear)
                            .build());
                }
            }
            relevantPayers = List.copyOf(list);
        }
        return PreDividendsKey.builder()
                .year(basis.year())
                .law(basis.law())
                .corporation(baseCorp)
                .limits(basis.limits())
                .businessLimitAssignedToIt(assignedToIt)
                .payers(relevantPayers)
                .build();
    }

    private PreDividends computePreDividends(Basis basis) {
        var fed = tablesByYear.forYear(basis.year()).federal();
        var safeIncome = SafeIncome.apply(
                basis.year(), basis.corporation(), basis.payers(), basis.all(), fed.getPartIVTaxRate());
        var c = safeIncome.corporation();
        var gains = T2Schedule6.of(c.taxYear(basis.year()), basis.law(), c, fed, safeIncome.dated());
        var received = T2Schedule3.of(basis.year(), c, fed, basis.payers(), basis.all());
        Money foreignTaxDeducted =
                c.getClaims().findForeignNonBusinessIncomeTaxDeducted().orElse(Money.ZERO);
        Money safeIncomeCapitalGain = safeIncome.capitalGain();
        Year year = basis.year();
        var net = T2Schedule1.of(T2Schedule1.Inputs.builder()
                .year(year)
                .corporation(c)
                .fed(fed)
                .gains(gains)
                .received(received)
                .foreignTaxDeducted(foreignTaxDeducted)
                .dividendsDeemedGains(safeIncomeCapitalGain)
                .build());
        var taxableInputs = T2TaxableIncome.Inputs.builder()
                .year(year)
                .law(basis.law())
                .fed(fed)
                .net(net)
                .gains(gains)
                .received(received)
                .build();
        var taxable = T2TaxableIncome.of(taxableInputs, c);
        var income = T2Schedule7.of(c, basis.all(), net, gains, taxable, received);
        var partI = T2PartI.of(T2PartI.Inputs.builder()
                .corporation(c)
                .rates(fed.getPartI())
                .net(net)
                .income(income)
                .taxable(taxable)
                .limits(basis.limits())
                .foreignTaxDeducted(foreignTaxDeducted)
                .build());
        var provincial = provincialTax(year, c, basis.limits(), income, taxable, partI);
        var claimed = received.withLossesClaimed(
                taxable.nonCapitalLosses()
                        .lines()
                        .appliedForPartIV()
                        .plus(c.getNonCapitalLossesCarriedBackForPartIV().roundedToDollar()),
                fed.getPartIVTaxRate());
        var rdtoh = RefundableDividendTaxOnHand.of(fed.getInvestmentIncome(), income, taxable, partI, claimed, c);
        T2Schedule53.Taxed gripTaxed;
        if (c.getNonCapitalLossesCarriedBack().isPositive() || c.hasNetCapitalLossesCarriedBack()) {
            var before = c.toBuilder()
                    .nonCapitalLossesCarriedBack(Money.ZERO)
                    .netCapitalLossesCarriedBack(Map.of())
                    .claims(c.findClaimsBeforeFutureTaxConsequences()
                            .map(claims -> claims.applied(c.getClaims()))
                            .orElse(c.getClaims()))
                    .build();
            var taxableBefore = T2TaxableIncome.of(taxableInputs, before);
            var incomeBefore = T2Schedule7.of(before, basis.all(), net, gains, taxableBefore, received);
            var partIBefore = T2PartI.of(T2PartI.Inputs.builder()
                    .corporation(before)
                    .rates(fed.getPartI())
                    .net(net)
                    .income(incomeBefore)
                    .taxable(taxableBefore)
                    .limits(basis.limits())
                    .foreignTaxDeducted(foreignTaxDeducted)
                    .build());
            gripTaxed = T2Schedule53.Taxed.builder()
                    .taxable(taxableBefore)
                    .income(incomeBefore)
                    .partI(partIBefore)
                    .build();
        } else {
            gripTaxed = T2Schedule53.Taxed.builder()
                    .taxable(taxable)
                    .income(income)
                    .partI(partI)
                    .build();
        }
        var cdaContext = T2Schedule89.Context.builder()
                .year(year)
                .law(basis.law())
                .fed(fed)
                .gains(gains)
                .received(received)
                .safeIncomeGains(safeIncome.dated())
                .build();
        var taxYear = c.taxYear(year);
        var woundUpSubsidiaries = c.getReceivedOnWindingUp().stream()
                .map(ReceivedOnWindingUp::carriedForward)
                .filter(Objects::nonNull)
                .map(row -> WindingUp.withParentsRates(
                        row,
                        c,
                        taxYear.end(),
                        gains.inclusionRate(),
                        WindingUp.inForce(basis.law(), gains.lawInclusionRate())))
                .toList();
        var tables = tablesByYear
                .used(year)
                .plus(provinces.get(c.getProvince()).tablesUsed(year))
                .plus(timeLimits.tablesUsed(Jurisdiction.FEDERAL));
        var baseWarnings = warnings(
                partI.warnings(year, c),
                taxable.gifts().warnings(),
                taxable.nonCapitalLosses().warnings(c, year),
                taxable.netCapitalLosses().warnings(c, year));
        return PreDividends.builder()
                .fed(fed)
                .safeIncome(safeIncome)
                .gains(gains)
                .received(received)
                .foreignTaxDeducted(foreignTaxDeducted)
                .net(net)
                .taxable(taxable)
                .income(income)
                .partI(partI)
                .provincial(provincial)
                .claimed(claimed)
                .rdtoh(rdtoh)
                .gripTaxed(gripTaxed)
                .cdaContext(cdaContext)
                .schedule33(c.findBalanceSheet().map(T2Schedule33::of).orElse(null))
                .woundUpSubsidiaries(woundUpSubsidiaries)
                .tables(tables)
                .baseWarnings(baseWarnings)
                .taxYearStart(taxYear.start())
                .nextLastYearOfMoreThan182Days(
                        c.getOpening().nextLastYearOfMoreThan182Days(taxYear).orElse(null))
                .build();
    }

    private CorporateTax finishWithDividends(Basis basis, PreDividends pre) {
        Year year = basis.year();
        // Use basis.corporation() for the live dividend/wind-up fields stripped from PreDividendsKey;
        // SafeIncome.apply only adjusts gains/investment income, already captured in pre.
        var c = basis.corporation();
        var fed = pre.fed();
        var safeIncome = pre.safeIncome();
        var gains = pre.gains();
        var received = pre.received();
        var taxable = pre.taxable();
        var income = pre.income();
        var partI = pre.partI();
        var claimed = pre.claimed();
        var rdtoh = pre.rdtoh();
        var grip = T2Schedule53.of(year, c, fed, pre.gripTaxed(), received);
        var cda = T2Schedule89.of(pre.cdaContext(), c);
        var paid = refundable(c.getDividendsPaid(), grip, cda);
        var refund = DividendRefund.of(fed.getDividendRefundRate(), paid, rdtoh);
        var allWarnings = grip.warnings().isEmpty() && cda.warnings().isEmpty()
                ? pre.baseWarnings()
                : warnings(pre.baseWarnings(), grip.warnings(), cda.warnings());
        Money safeIncomeCapitalGain = safeIncome.capitalGain();
        return CorporateTax.builder()
                .id(c.getId())
                .name(c.getName())
                .receivedOnWindingUp(c.getReceivedOnWindingUp())
                .nonCapitalCarryBackRoom(taxable.nonCapitalLosses().carryBackRoom())
                .capitalCarryBackRoom(taxable.netCapitalLosses().carryBackRoom())
                .woundUpSubsidiaries(pre.woundUpSubsidiaries())
                .tables(pre.tables())
                .foreignTaxDeduction(pre.foreignTaxDeducted())
                .netCapitalLossDeduction(taxable.netCapitalLosses().deduction())
                .netCapitalLossesClaimed(taxable.netCapitalLosses().claimed())
                .netCapitalLosses(taxable.netCapitalLosses().closing())
                .netCapitalLossInclusionRates(taxable.netCapitalLosses().closingRates())
                .netCapitalLossesDeductible(taxable.netCapitalLosses().deductible())
                .capitalGainsInclusionRate(gains.inclusionRate())
                .lawInclusionRate(gains.lawInclusionRate())
                .donationsDeducted(taxable.gifts().deducted())
                .donationsCarriedForward(taxable.gifts().carried())
                .nonCapitalLoss(taxable.nonCapitalLosses().loss())
                .netCapitalLoss(taxable.netCapitalLosses().loss())
                .nonCapitalLossDeduction(taxable.nonCapitalLosses().deduction())
                .nonCapitalLosses(taxable.nonCapitalLosses().closing())
                .nonCapitalLossesByYear(taxable.nonCapitalLosses().closingByYear())
                .taxableIncome(taxable.taxableIncome())
                .netIncome(taxable.netIncome())
                .taxableDividendsDeductible(taxable.dividends())
                .safeIncomeCapitalGain(safeIncomeCapitalGain.isPositive() ? safeIncomeCapitalGain : null)
                .schedule1(pre.net().lines())
                .schedule2(taxable.gifts().lines())
                .schedule4(taxable.schedule4())
                .schedule6(gains.lines())
                .schedule7(income.lines())
                .smallBusinessDeduction(partI.smallBusinessDeduction())
                .schedule33(pre.schedule33())
                .aggregateInvestmentIncome(income.aggregateInvestmentIncome())
                .adjustedAggregateInvestmentIncome(income.adjustedAii())
                .fullRateTaxableIncome(partI.fullRateTaxableIncome())
                .federal(partI.federal())
                .provincial(pre.provincial())
                .partIV(claimed.partIV())
                .schedule3(claimed.lines(paid))
                .dividendRefund(refund.refund())
                .dividendRefundRate(fed.getDividendRefundRate())
                .dividendsToRecoverRdtoh(refund.recovery())
                .eligibleRdtoh(refund.eligibleRdtoh())
                .nonEligibleRdtoh(refund.nonEligibleRdtoh())
                .refundableDividendTaxOnHand(RefundableDividendTaxOnHandLines.of(c.getOpening(), rdtoh))
                .grip(grip.grip())
                .excessEligibleDividends(grip.excessEligible())
                .eligibleDividendsWithinGrip(grip.eligibleWithinGrip())
                .separateDividend(grip.separateDividend())
                .partIII1TaxRate(grip.partIII1TaxRate())
                .artificialDesignationTaxRate(fed.getPartIII1TaxRate().plus(fed.getPartIII1ArtificialTaxRate()))
                .partIVTaxRate(fed.getPartIVTaxRate())
                .artificialEligibleDesignation(c.isArtificialEligibleDesignation())
                .partIII1Tax(grip.partIII1Tax())
                .artificialDesignation(grip.artificialDesignation())
                .artificialDesignationTax(grip.artificialDesignationTax())
                .cda(cda.cda())
                .schedule53(grip.lines())
                .schedule55(grip.schedule55())
                .schedule89(cda.lines())
                .cdaNetGains(cda.netGains())
                .cdaLifeInsurance(cda.lifeInsurancePart())
                .cdaCapitalDividendsReceived(cda.capitalDividendsReceived())
                .cdaCapitalDividendsPaid(cda.capitalDividendsPaid())
                .excessCapitalDividends(cda.excessCapital())
                .partIIITaxRate(cda.partIIITaxRate())
                .partIIITax(cda.partIIITax())
                .excessCapitalDividendsByDay(cda.excessByDay())
                .capitalDividendElections(cda.elections())
                .cdaBeforeDividends(cda.beforeDividends())
                .additions(NotionalAccountAdditions.builder()
                        .grip(grip.additions())
                        .eligibleRdtoh(rdtoh.eligibleAdditions())
                        .nonEligibleRdtoh(rdtoh.nonEligibleAdditions())
                        .cda(cda.additions())
                        .build())
                .warnings(allWarnings)
                .taxYearStart(pre.taxYearStart())
                .nextLastYearOfMoreThan182Days(pre.nextLastYearOfMoreThan182Days())
                .build();
    }

    @Builder
    private record PayerSnapshot(
            CorporationId id,
            @Nullable CorporateTax tax,
            @Nullable CorporateTaxYear year) {}

    @Builder
    private record PreDividendsKey(
            Year year,
            LawChanges law,
            CorporateTaxYear corporation,
            BusinessLimits.Assigned limits,
            Money businessLimitAssignedToIt,
            List<PayerSnapshot> payers) {

        PreDividendsKey {
            requireNonNull(year);
            requireNonNull(law);
            requireNonNull(corporation);
            requireNonNull(limits);
            requireNonNull(businessLimitAssignedToIt);
            payers = List.copyOf(payers);
        }
    }

    @Builder
    private record FullReturnKey(
            PreDividendsKey pre,
            Dividends dividendsPaid,
            Dividends paidOnWindingUp,
            boolean artificialEligibleDesignation,
            boolean separateWindUp) {}

    @Builder
    private record PreDividends(
            CorporateTaxTables.Federal fed,
            SafeIncome.Applied safeIncome,
            T2Schedule6 gains,
            T2Schedule3 received,
            Money foreignTaxDeducted,
            T2Schedule1 net,
            T2TaxableIncome taxable,
            T2Schedule7 income,
            T2PartI partI,
            ProvincialPartI provincial,
            T2Schedule3 claimed,
            RefundableDividendTaxOnHand rdtoh,
            T2Schedule53.Taxed gripTaxed,
            T2Schedule89.Context cdaContext,
            @Nullable T2Schedule33 schedule33,
            List<Opening.WoundUpSubsidiary> woundUpSubsidiaries,
            TablesUsed tables,
            List<Warning> baseWarnings,
            LocalDate taxYearStart,
            Opening.@Nullable LastYearOfMoreThan182Days nextLastYearOfMoreThan182Days) {

        PreDividends {
            requireNonNull(fed);
            requireNonNull(safeIncome);
            requireNonNull(gains);
            requireNonNull(received);
            requireNonNull(foreignTaxDeducted);
            requireNonNull(net);
            requireNonNull(taxable);
            requireNonNull(income);
            requireNonNull(partI);
            requireNonNull(provincial);
            requireNonNull(claimed);
            requireNonNull(rdtoh);
            requireNonNull(gripTaxed);
            requireNonNull(cdaContext);
            woundUpSubsidiaries = List.copyOf(woundUpSubsidiaries);
            requireNonNull(tables);
            baseWarnings = List.copyOf(baseWarnings);
            requireNonNull(taxYearStart);
        }
    }

    private ProvincialPartI provincialTax(
            Year year,
            CorporateTaxYear c,
            BusinessLimits.Assigned limits,
            T2Schedule7 income,
            T2TaxableIncome taxable,
            T2PartI partI) {
        return provinces
                .get(c.getProvince())
                .tax(
                        year,
                        ProvincialCorporateTax.Basis.builder()
                                .taxYear(c.taxYear(year))
                                .businessLimit(limits.provincial())
                                .businessLimitShare(limits.provincialShare())
                                .activeBusinessIncome(income.activeBusinessIncome())
                                .investmentIncome(income.aggregateInvestmentIncome())
                                .taxableIncome(taxable.taxableIncome())
                                .smallBusinessTaxable(partI.smallBusinessTaxable())
                                .foreignIncome(partI.foreignIncome())
                                .foreignTaxLeft(partI.foreignTaxLeft())
                                .build());
    }

    /**
     * The taxable dividends paid that qualify for a refund (Schedule 3's lines 460 and 465): the eligible less what s.
     * 185.1(2) elects a separate dividend, at the cent ((a), (b)), which with what s. 184(3) elects of the capital dividends past the CDA is
     * among the others.
     */
    private static Dividends refundable(Dividends paid, T2Schedule53 grip, T2Schedule89 cda) {
        Money separate = grip.separateDividend().plus(cda.separate());
        if (!separate.isPositive()) {
            return paid;
        }
        return paid.toBuilder()
                .eligible(paid.eligible().minus(grip.separateDividend()))
                .nonEligible(paid.nonEligible().plus(separate))
                .build();
    }

    @SafeVarargs
    private static List<Warning> warnings(List<Warning>... bySchedule) {
        var warnings = new ArrayList<Warning>();
        for (var schedule : bySchedule) {
            warnings.addAll(schedule);
        }
        return warnings;
    }
}
