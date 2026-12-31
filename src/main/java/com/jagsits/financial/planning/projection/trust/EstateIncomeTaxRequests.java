package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.EstateIncomeTaxRequest;
import com.jagsits.financial.planning.household.income.IncomeProjector;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.trust.Trust;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

public final class EstateIncomeTaxRequests {

    private EstateIncomeTaxRequests() {}

    /**
     * A trust's T3 figures for a taxation year.
     *
     * @param dividends by type, actual amounts (a capital dividend is no income, s. 83(2))
     * @param holdings its shares and investments, for the s. 104(4) day, the T3 working out their gains
     * @param distributions its rollout's (s. 107(2)), the T3 working out their gains
     * @param invested what its investments earned and realized (TrustInvestments)
     * @param dispositions its gains and losses on them as the capital property calculator gives its T3 Schedule 1,
     *     lines 3 and 4 (TradeRecord.trustSchedule1Gains)
     * @param interest its loans' (carrying charges, T3 line 15)
     * @param carried what the T3 before carried forward
     * @param instalmentsPaid the instalments the trust paid in the year
     * @param allocations the beneficiaries' T3 slip allocations
     */
    @Builder(toBuilder = true)
    record TrustReturn(
            @SharedMutable("transient read-once parameter record")
            Map<DividendType, Money> dividends,

            @SharedMutable("transient read-once parameter record")
            List<EstateIncomeTaxRequest.Holding> holdings,

            @SharedMutable("transient read-once parameter record")
            List<EstateIncomeTaxRequest.Distribution> distributions,

            TrustInvestments.Earned invested,
            Money dispositions,
            Money interest,
            TrustYears.Carryforwards carried,
            Money instalmentsPaid,

            @SharedMutable("transient read-once parameter record")
            List<EstateIncomeTaxRequest.Allocation> allocations) {

        TrustReturn {
            requireNonNull(dividends);
            requireNonNull(holdings);
            requireNonNull(distributions);
            requireNonNull(invested);
            requireNonNull(dispositions);
            requireNonNull(interest);
            requireNonNull(carried);
            requireNonNull(instalmentsPaid);
            requireNonNull(allocations);
        }
    }

    /**
     * A trust's T3 for a taxation year, as the projection asks it: of its type, created when it was (its s. 104(4)
     * days count from it; an alter ego or joint trust's with its settlor's birth and the lifetime beneficiary's death
     * once it has come: the plan's deaths fall on December 31, so the year s. 104(13.4)(a) ends on the death is the
     * calendar year, and every taxation year ends December 31), in the province of the household's first taxpayer (its
     * trustees', the plan's people: docs/model/trusts.md, Conventions), indexed as the plan's indexed amounts are (a
     * stress path's prices year by year), on the dividends the corporations paid it, what its investments earned and
     * realized, and its shares and investments for the s. 104(4) day and its rollout, with what the T3 before carried
     * forward and the two T3s before (its instalments' facts) and the instalments it paid in the year.
     */
    static EstateIncomeTaxRequest trustIncomeTax(
            DatedPlan dated,
            Trust trust,
            Year year,
            @Nullable LocalDate lifetimeBeneficiaryDateOfDeath,
            TrustReturn yearReturn,
            TrustYears.TaxBefore before) {
        var distributed = yearReturn.invested().distributions();
        // What s. 75(2) makes a contributor's of the foreign income, with its tax, isn't the trust's
        // (TrustInvestments).
        var contributors = yearReturn.invested().attributed();
        var carried = yearReturn.carried();
        return trust(dated, trust, year, lifetimeBeneficiaryDateOfDeath, before)
                .eligibleDividends(yearReturn
                        .dividends()
                        .getOrDefault(DividendType.ELIGIBLE, Money.ZERO)
                        .plus(distributed.eligibleDividends()))
                .nonEligibleDividends(yearReturn
                        .dividends()
                        .getOrDefault(DividendType.NON_ELIGIBLE, Money.ZERO)
                        .plus(distributed.nonEligibleDividends()))
                .investmentIncome(distributed.interest())
                .foreignIncome(distributed.foreignIncome().minus(contributors.foreignIncome()))
                .foreignTaxPaid(distributed.foreignTax().minus(contributors.foreignTax()))
                // Its funds' distributed (Schedule 1 line 10) and its dispositions' (lines 3 and 4): a loss s. 75(2)
                // makes a contributor's among them, as the T3 reports it (T4013), its slip taking it off.
                .capitalGains(distributed.capitalGains().plus(yearReturn.dispositions()))
                .informationSlipsCapitalGains(distributed.capitalGains())
                .instalmentsPaid(yearReturn.instalmentsPaid())
                .carryingCharges(yearReturn.interest())
                .netCapitalLosses(carried.netCapitalLosses())
                .nonCapitalLosses(carried.nonCapitalLosses())
                .donations(carried.donations())
                .minimumTaxCarriedForward(carried.minimumTaxCarryover())
                .allocations(yearReturn.allocations())
                .distributions(yearReturn.distributions())
                .holdings(yearReturn.holdings())
                .build();
    }

    /**
     * A trust's T3 as its instalments are asked before the year's return (trustIncomeTax's, without the year's own
     * figures).
     */
    static EstateIncomeTaxRequest trustInstalments(
            DatedPlan dated,
            Trust trust,
            Year year,
            @Nullable LocalDate lifetimeBeneficiaryDateOfDeath,
            TrustYears.TaxBefore before) {
        return trust(dated, trust, year, lifetimeBeneficiaryDateOfDeath, before).build();
    }

    private static EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder trust(
            DatedPlan dated,
            Trust trust,
            Year year,
            @Nullable LocalDate lifetimeBeneficiaryDateOfDeath,
            TrustYears.TaxBefore before) {
        var plan = dated.request();
        var indexation = dated.market().indexation();
        return EstateIncomeTaxRequest.builder()
                .year(year)
                .inflationRate(indexation.rate())
                .prices(indexation.findRate().isPresent() ? null : InflationIndexRequest.of(indexation))
                .province(plan.getTaxpayers().getFirst().provinceIn(year))
                .trustType(trustType(trust))
                .trustCreated(trust.getCreated())
                .settlorDateOfBirth(trust.findSettlorId()
                        .map(id -> plan.getTaxpayer(id).getBirthDate())
                        .orElse(null))
                .lifetimeBeneficiaryDateOfDeath(lifetimeBeneficiaryDateOfDeath)
                .instalmentBasesLastYear(before.lastYear())
                .instalmentBasesYearBefore(before.yearBefore());
    }

    private static EstateIncomeTaxRequest.TrustType trustType(Trust trust) {
        return switch (trust.getTrustType()) {
            case INTER_VIVOS_TRUST -> EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST;
            case ALTER_EGO_TRUST -> EstateIncomeTaxRequest.TrustType.ALTER_EGO_TRUST;
            case JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST ->
                EstateIncomeTaxRequest.TrustType.JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST;
        };
    }

    /**
     * A deceased's graduated rate estate's T3 for its first taxation year: from the death, made up for twelve months,
     * the longest s. 249(5) allows (a convention, docs/model/estates.md), so ending the day before the death's
     * anniversary; the CPP death benefit, paid the month after the death, its other income (ITA s. 56(1)(a.1); T3 line
     * 12), and what it pays on of it to each heir in its year, their allocation's other income (s. 104(6)(b), (13)(a);
     * the slip's box 26); the will's gifts to charities its donations (a gift by will is the estate's, s. 118.1(5)),
     * of which the deceased's final return and the year before deducted {@code claimedByTheDeceased} (s. 118.1(1)
     * "total charitable gifts" (c)(i)(C)). It resides where the deceased did at the death (a convention: its trustees',
     * taken as in the deceased's province).
     */
    public static EstateIncomeTaxRequest graduatedRateEstate(
            DatedPlan dated,
            PersonId deceased,
            IncomeProjector.EstateDeathBenefit cppDeathBenefit,
            Money fhsaToEstate,
            Money giftsByWill,
            Money claimedByTheDeceased) {
        var plan = dated.request();
        LocalDate death = dated.events().getDeath(deceased);
        LocalDate yearEnd = death.plusYears(1).minusDays(1);
        var person = plan.getTaxpayers().stream()
                .filter(p -> p.getId().equals(deceased))
                .findFirst()
                .orElseThrow();
        var indexation = dated.market().indexation();
        return EstateIncomeTaxRequest.builder()
                .year(Year.from(yearEnd))
                .inflationRate(indexation.rate())
                .prices(indexation.findRate().isPresent() ? null : InflationIndexRequest.of(indexation))
                .province(person.provinceIn(Year.from(death)))
                .trustType(EstateIncomeTaxRequest.TrustType.GRADUATED_RATE_ESTATE)
                .dateOfDeath(death)
                .taxYearEnd(yearEnd)
                .otherIncome(cppDeathBenefit.amount().plus(fhsaToEstate))
                .donations(giftsByWill)
                .donationsClaimedByTheDeceased(claimedByTheDeceased)
                .allocations(cppDeathBenefit.paidTo().entrySet().stream()
                        .map(heir -> EstateIncomeTaxRequest.Allocation.builder()
                                .name(plan.getTaxpayer(heir.getKey()).getName())
                                .otherIncome(heir.getValue())
                                .build())
                        .toList())
                .build();
    }
}
