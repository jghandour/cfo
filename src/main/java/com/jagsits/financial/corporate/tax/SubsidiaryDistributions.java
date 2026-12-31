package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The subsidiaries all or substantially all of whose property was distributed to a corporation in its year on their
 * winding-up under s. 88(1), and the day (Income Tax Regulations s. 5301(6)): those its subsidiaryDistributions entries
 * give, and each subsidiary of the request wound up into it (its wind-up's parent) whose property it receives in its
 * year, on the day its last year ends, where at least 90% by value of what the subsidiary distributes goes to it, the
 * payout before the winding-up counted (Folio S4-F8-C1 ¶1.15, a convention: docs/model/corporate-tax.md): all of it on
 * the distribution paths, its payout share on the payout path; given none (the subsidiary's wind-up listing it by
 * class), what the classes pay it of the payout ({@link WindUpYear#partOf}), nil where the payout isn't
 * set or is nothing (the pure calculator writes the part once the subsidiary is paid, WindingUp.withListedParts).
 */
public final class SubsidiaryDistributions {

    private SubsidiaryDistributions() {}

    /**
     * Whether a subsidiary winding up under s. 88(1) distributed all or substantially all of its property to
     * {@code parent} (Income Tax Regulations s. 5301(6)): all of it on the distribution path, else at least
     * {@code substantiallyAll} (90%) of its winding-up payout.
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)", name = "Instalment base on a winding-up")
    public static boolean isSubstantiallyAll(
            boolean distributedOnWindingUp, WindUpPaidOut windUp, CorporationId parent, Ratio substantiallyAll) {
        return distributedOnWindingUp || windUp.partRatioOf(parent).compareTo(substantiallyAll) >= 0;
    }

    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)", name = "Instalment base on a winding-up")
    static List<SubsidiaryPropertyDistributed> to(
            CorporateTaxYear parent,
            List<CorporateTaxYear> all,
            Map<CorporationId, CorporateTax> taxes,
            Year year,
            Ratio substantiallyAll) {
        var distributions = new ArrayList<>(parent.getSubsidiaryDistributions());
        for (var subsidiary : all) {
            if (distributions.stream().anyMatch(d -> d.getCorporationId().equals(subsidiary.getId()))) {
                continue;
            }
            var tax = taxes.get(subsidiary.getId());
            var paidOut = tax == null ? null : tax.findWindUp().orElse(null);
            found(subsidiary, parent, paidOut, year, substantiallyAll).ifPresent(distributions::add);
        }
        return distributions;
    }

    /** The parent's entry for the subsidiary, given or found. */
    static Optional<SubsidiaryPropertyDistributed> of(
            CorporateTaxYear subsidiary, CorporateTaxYear parent, Year year, Ratio substantiallyAll) {
        return parent.getSubsidiaryDistributions().stream()
                .filter(d -> d.getCorporationId().equals(subsidiary.getId()))
                .findFirst()
                .or(() -> found(subsidiary, parent, null, year, substantiallyAll));
    }

    private static Optional<SubsidiaryPropertyDistributed> found(
            CorporateTaxYear subsidiary,
            CorporateTaxYear parent,
            @Nullable WindUpPaidOut paidOut,
            Year year,
            Ratio substantiallyAll) {
        return day(subsidiary, parent, paidOut, year, substantiallyAll)
                .map(day -> SubsidiaryPropertyDistributed.builder()
                        .corporationId(subsidiary.getId())
                        .distributionDate(day)
                        .build());
    }

    /** The day the subsidiary's property is distributed to the parent, where it is substantially all of it. */
    private static Optional<LocalDate> day(
            CorporateTaxYear subsidiary,
            CorporateTaxYear parent,
            @Nullable WindUpPaidOut paidOut,
            Year year,
            Ratio substantiallyAll) {
        var windUp = subsidiary.findWindUp();
        if (!ParentsOfTheWindUps.windsUpInto(subsidiary, parent.getId())) {
            return Optional.empty();
        }
        LocalDate day = subsidiary.taxYear(year).end();
        if (!parent.taxYear(year).contains(day)) {
            return Optional.empty();
        }
        var held = parent.findWindUp().stream()
                .flatMap(w -> w.getSubsidiaries().stream())
                .filter(s -> s.getCorporationId().equals(subsidiary.getId()))
                .findFirst();
        boolean qualifies = windUp.get().isDistributedOnWindingUp()
                || held.map(s -> s.isPropertyDistributed()
                                || s.findPayoutRatio()
                                                .or(() -> listedPart(windUp.get(), parent.getId()))
                                                .orElseThrow()
                                                .compareTo(substantiallyAll)
                                        >= 0)
                        .orElseGet(() -> paidOut != null
                                ? paidOut.partRatioOf(parent.getId()).compareTo(substantiallyAll) >= 0
                                : windUp.get().findFundsDistributed().isPresent()
                                        ? listedPart(windUp.get(), parent.getId())
                                                .map(r -> r.compareTo(substantiallyAll) >= 0)
                                                .orElse(true)
                                        : true);
        return qualifies ? Optional.of(day) : Optional.empty();
    }

    /**
     * Its wind-up listing the parent by class (no payout share given), the parent's part of what it pays out: what the
     * classes pay it of the payout over the payout ({@link WindUpYear#paidTo}); nil where it pays nothing,
     * or no payout is set (the pure calculator writes the part from its split once it's paid, WindingUp.withListedParts).
     */
    private static Optional<Ratio> listedPart(WindUpYear windUp, CorporationId parent) {
        return windUp.listsByClass(parent) ? Optional.of(windUp.partRatioOf(parent)) : Optional.empty();
    }
}
