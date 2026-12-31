package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathCalculator.WindUpElections;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A post-mortem pipeline's rules, which the calculators and the validators both read (a rules type: it reaches no
 * calculator): its corporations as the calculators work them: the route the request's windUpElections fix, the
 * holding a purchaser corporation is for, and NewCo's group (OpCo's subsidiaries, OpCo wholly held by NewCo, then NewCo)
 * with its year's dates, the bump's pro-ration and the association.
 */
final class PipelineRules {

    private static final ShareClassId COMMON = ShareClassId.of("common");

    private PipelineRules() {}

    static Optional<Boolean> findRouteFixed(SharesAtDeathRequest request, Holding holding) {
        var pipeline = holding.findPipeline().orElse(null);
        if (pipeline == null) {
            return Optional.empty();
        }
        boolean inKind = false;
        boolean notInKind = false;
        for (var entry : request.getWindUpElections()) {
            if (!pipeline.getPurchaserCorporationId().equals(entry.getCorporationId())) {
                continue;
            }
            inKind |= bumpElected(entry, pipeline.getPurchaserCorporationId(), holding.getCorporationId());
            notInKind |= opCoPayoutElected(entry, holding.getCorporationId());
        }
        return inKind == notInKind ? Optional.empty() : Optional.of(inKind);
    }

    static boolean bumpElected(WindUpElections entry, CorporationId purchaserId, CorporationId opCoId) {
        return entry.getCorporations().stream()
                .filter(c -> purchaserId.equals(c.getId()))
                .flatMap(c -> c.findWindUp().stream())
                .flatMap(w -> w.getSubsidiaries().stream())
                .anyMatch(b -> opCoId.equals(b.getCorporationId())
                        && b.findBumpDesignated().filter(Money::isPositive).isPresent());
    }

    static boolean opCoPayoutElected(WindUpElections entry, CorporationId opCoId) {
        return entry.getCorporations().stream()
                .filter(c -> opCoId.equals(c.getId()))
                .flatMap(c -> c.findWindUp().stream())
                .anyMatch(w ->
                        SharesAtDeathRequest.ROUTE_NOT_IN_KIND.values().stream().anyMatch(given -> given.test(w)));
    }

    /** Finds the request's pipeline holding whose {@code purchaserCorporationId} is {@code purchaserId}. */
    static Optional<Holding> findHolding(SharesAtDeathRequest request, CorporationId purchaserId) {
        return request.getHoldings().stream()
                .filter(h -> h.findPipeline()
                        .filter(p -> purchaserId.equals(p.getPurchaserCorporationId()))
                        .isPresent())
                .findFirst();
    }

    /** Per-pipeline inputs for {@link #group}: basis, note, route, and optional closing-year details. */
    @Builder(toBuilder = true)
    record GroupSpec(
            @Nullable LocalDate death,
            @Nullable CorporateTaxYear opCoAtDeath,
            Money valueAtDeath,
            Money note,
            Money newCoPuc,
            boolean route,
            boolean includeControlAndClosing) {

        GroupSpec {
            requireNonNull(valueAtDeath);
            requireNonNull(note);
            requireNonNull(newCoPuc);
        }

        static GroupSpecBuilder builder() {
            return new GroupSpecBuilder()
                    .valueAtDeath(Money.ZERO)
                    .note(Money.ZERO)
                    .newCoPuc(Money.ZERO);
        }
    }

    /**
     * Builds the post-mortem pipeline corporate tax group for {@code holding} (its OpCo's subsidiaries in order,
     * OpCo wholly held by NewCo, then NewCo), used by the calculators to wind up NewCo + OpCo and by the
     * validation of {@code windUpElections} against NewCo's group.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)(c.3)", name = "Substituted property")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)(c.4)", name = "Specified property")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)(d.2)", name = "Control acquired from non-arm's length vendor")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)(d.3)", name = "Control acquired on death")
    static Map<CorporationId, CorporateTaxYear> group(
            SharesAtDeathRequest request, Holding holding, Year windUpYear, GroupSpec spec) {
        var death = spec.death();
        var opCoAtDeath = spec.opCoAtDeath();
        Money valueAtDeath = spec.valueAtDeath();
        Money note = spec.note();
        Money newCoPuc = spec.newCoPuc();
        boolean route = spec.route();
        boolean includeControlAndClosing = spec.includeControlAndClosing();
        var pipeline = holding.findPipeline().orElse(null);
        if (pipeline == null) {
            return Map.of();
        }
        var corporations = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        request.getCorporations().forEach(c -> corporations.putIfAbsent(c.getId(), c));
        var baseGroup = WindUpElectionsOfTheRequest.Validator.group(holding.getCorporationId(), corporations);
        var opCo = baseGroup.get(holding.getCorporationId());
        if (opCo == null || opCo.findWindUp().isEmpty()) {
            return Map.of();
        }
        var opCoWindUp = opCo.getWindUp();
        var classedOpCo = opCoWindUp.toBuilder()
                .fundsDistributed(null)
                .capitalDividendElected(null)
                .eligibleDividendDesignated(null)
                .separateDividend(null)
                .distributedOnWindingUp(!route && opCoWindUp.isDistributedOnWindingUp());
        var purchaserId = pipeline.getPurchaserCorporationId();
        if (opCoWindUp.getShareClasses().isEmpty()) {
            Money opCoPuc = holding.findSharesPaidUpCapital().orElse(opCoWindUp.getPaidUpCapital());
            classedOpCo
                    .paidUpCapital(Money.ZERO)
                    .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                            .id(COMMON)
                            .issuedShares(BigDecimal.ONE)
                            .paidUpCapital(opCoPuc)
                            .remainingProperty(true)
                            .build()))
                    .otherShareholders(List.of())
                    .shareholders(List.of(WindUpYear.Shareholder.builder()
                            .corporationId(purchaserId)
                            .holdings(List.of(WindUpYear.Holding.builder()
                                    .shareClassId(COMMON)
                                    .shares(BigDecimal.ONE)
                                    .adjustedCostBase(valueAtDeath)
                                    .build()))
                            .build()));
        } else {
            var shareHoldings = shareHoldingsForPurchaser(opCoWindUp, valueAtDeath);
            classedOpCo
                    .paidUpCapital(Money.ZERO)
                    .otherShareholders(List.of())
                    .shareholders(List.of(WindUpYear.Shareholder.builder()
                            .corporationId(purchaserId)
                            .holdings(shareHoldings)
                            .build()));
        }
        var result = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        baseGroup.forEach((id, year) -> {
            if (!id.equals(holding.getCorporationId())) {
                result.put(id, year);
            }
        });
        result.put(holding.getCorporationId(), opCo.withWindUp(classedOpCo.build()));
        var subBuilder = Subsidiary.builder()
                .corporationId(opCo.getId())
                .payoutShare(route ? Rate.ONE : null)
                .propertyDistributed(route)
                .controlNotAcquiredForLosses(true);
        if (includeControlAndClosing
                && route
                && opCoAtDeath != null
                && opCoAtDeath.findWindUp().isPresent()) {
            var atDeathWindUp = opCoAtDeath.getWindUp();
            var atControl = Subsidiary.LastAcquiredControl.builder()
                    .investmentsFairMarketValue(atDeathWindUp.getInvestments())
                    .investmentsCostAmount(atDeathWindUp.getInvestmentsCostBase())
                    .build();
            Money closingCost = opCoWindUp.getInvestmentsCostBase();
            Money atControlCost = atControl.getInvestmentsCostAmount();
            if (atControlCost.isPositive() && closingCost.isLessThan(atControlCost)) {
                atControl = atControl.toBuilder()
                        .investmentsFairMarketValue(atControl
                                .getInvestmentsFairMarketValue()
                                .proRata(closingCost, atControlCost)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .investmentsCostAmount(closingCost)
                        .build();
            }
            subBuilder.lastAcquiredControl(atControl);
        }
        boolean distributed = pipeline.getDistributedOnWindingUp();
        var newCoWindUp = WindUpYear.builder()
                .cash(distributed ? Money.ZERO : note.negate())
                .paidUpCapital(newCoPuc)
                .distributedOnWindingUp(false)
                .subsidiaries(List.of(subBuilder.build()))
                .build();
        var newCoBuilder = CorporateTaxYear.builder()
                .id(purchaserId)
                .name(opCo.getName() + " Pipeline")
                .province(opCo.getProvince())
                .associatedGroup(opCo.getAssociatedGroup())
                .windUp(newCoWindUp);
        if (opCo.getAssociatedGroup() != null
                && result.values().stream()
                        .anyMatch(c -> opCo.getAssociatedGroup().equals(c.getAssociatedGroup())
                                && c.findBusinessLimitShare().isPresent())) {
            newCoBuilder.businessLimitShare(Rate.ZERO);
        }
        if (includeControlAndClosing) {
            LocalDate closingDay = closingDayOf(opCo, windUpYear);
            LocalDate openingDay = openingDayOf(opCo, windUpYear, closingDay);
            LocalDate afterDeath = death != null && death.plusDays(1).isBefore(closingDay)
                    ? death.plusDays(1)
                    : closingDay.minusDays(1);
            LocalDate start = afterDeath.isAfter(openingDay) ? afterDeath : openingDay;
            newCoBuilder.taxYearEnd(closingDay).taxYearStart(start);
        }
        result.put(purchaserId, newCoBuilder.build());
        return result;
    }

    static LocalDate closingDayOf(CorporateTaxYear corp, Year windUpYear) {
        LocalDate fiscal =
                corp.findTaxYearEnd().orElseGet(() -> windUpYear.atMonth(12).atEndOfMonth());
        return TaxYear.sameDayIn(windUpYear, fiscal);
    }

    private static LocalDate openingDayOf(CorporateTaxYear corp, Year windUpYear, LocalDate closingDay) {
        return corp.findTaxYearStart()
                .orElseGet(
                        () -> TaxYear.fullYearEndingIn(windUpYear, closingDay).start());
    }

    private static List<WindUpYear.Holding> shareHoldingsForPurchaser(WindUpYear windUp, Money valueAtDeath) {
        var classes = windUp.getShareClasses();
        var issued = new HashMap<ShareClassId, BigDecimal>();
        windUp.getShareholders()
                .forEach(s -> s.getHoldings()
                        .forEach(h -> issued.merge(h.getShareClassId(), h.getShares(), BigDecimal::add)));
        windUp.getOtherShareholders()
                .forEach(s -> s.getHoldings()
                        .forEach(h -> issued.merge(h.getShareClassId(), h.getShares(), BigDecimal::add)));
        var fixedIndices = new ArrayList<Integer>();
        var fixedClaims = new ArrayList<Money>();
        var residualIndices = new ArrayList<Integer>();
        boolean anyRemainingGiven =
                classes.stream().anyMatch(c -> c.findRemainingProperty().isPresent());
        for (int k = 0; k < classes.size(); k++) {
            var c = classes.get(k);
            var redemption = c.findRedemptionValue();
            if (redemption.isPresent()) {
                fixedIndices.add(k);
                fixedClaims.add(redemption.get());
            }
            boolean remaining = anyRemainingGiven
                    ? c.findRemainingProperty().orElse(false)
                    : classes.size() == 1 || redemption.isEmpty();
            if (remaining) {
                residualIndices.add(k);
            }
        }
        var acbs = new ArrayList<Money>(java.util.Collections.nCopies(classes.size(), Money.ZERO));
        var paidFixed = PayoutSplit.paidFirst(fixedClaims, valueAtDeath);
        Money allocated = Money.ZERO;
        for (int j = 0; j < fixedIndices.size(); j++) {
            acbs.set(fixedIndices.get(j), paidFixed.get(j));
            allocated = allocated.plus(paidFixed.get(j));
        }
        Money residualValue = valueAtDeath.minus(allocated).atLeastZero();
        if (!residualIndices.isEmpty() && residualValue.isPositive()) {
            var weights = new LinkedHashMap<Integer, WorkingMoney>();
            for (int idx : residualIndices) {
                var c = classes.get(idx);
                BigDecimal n = c.findIssuedShares().orElseGet(() -> issued.getOrDefault(c.getId(), BigDecimal.ONE));
                weights.put(idx, WorkingMoney.of(n.max(BigDecimal.ONE)));
            }
            residualValue
                    .sharedAmongByFigures(weights)
                    .forEach((idx, amt) -> acbs.set(idx, acbs.get(idx).plus(amt)));
        }
        var holdings = new ArrayList<WindUpYear.Holding>();
        for (int k = 0; k < classes.size(); k++) {
            var c = classes.get(k);
            BigDecimal n = c.findIssuedShares().orElseGet(() -> issued.getOrDefault(c.getId(), BigDecimal.ONE));
            if (n.signum() <= 0) {
                n = BigDecimal.ONE;
            }
            holdings.add(WindUpYear.Holding.builder()
                    .shareClassId(c.getId())
                    .shares(n)
                    .adjustedCostBase(acbs.get(k))
                    .build());
        }
        return holdings;
    }
}
