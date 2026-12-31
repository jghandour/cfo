package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.insurance.LifeInsuranceProjector.PolicyEvent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Builder;

@Builder(toBuilder = true)
record LifeInsuranceFlows(List<PolicyEvent> events, AccountId cashFlowAccountId, LocalDate lastDay)
        implements FlowContributor {

    LifeInsuranceFlows {
        events = List.copyOf(events);
        requireNonNull(cashFlowAccountId);
        requireNonNull(lastDay);
    }

    /**
     * The plan's years': a corporation's claim paid past its last day is the corporations' run's past it. An earlier
     * estate's (a policy it took in kind from a corporation it wound up: its premiums, a claim payable to it) are
     * outside the run.
     */
    @Override
    public void addTo(PlanFlows flows) {
        for (var event : events) {
            if (event.date().isAfter(lastDay) || theEstates(event)) {
                continue;
            }
            switch (event) {
                case PolicyEvent.Premium p ->
                    p.ownerId()
                            .findCorporation()
                            .ifPresentOrElse(
                                    corporation -> {
                                        flows.add(CorporateFlow.Premium.builder()
                                                .date(p.date())
                                                .amount(p.amount())
                                                .corporationId(corporation)
                                                .policyId(p.policyId())
                                                .build());
                                        p.benefits().forEach((shareholder, benefit) -> {
                                            if (benefit.isPositive()) {
                                                flows.add(HouseholdFlow.TaxableBenefit.builder()
                                                        .date(p.date())
                                                        .amount(benefit)
                                                        .personId(shareholder)
                                                        .employee(false)
                                                        .payerId(corporation)
                                                        .build());
                                            }
                                        });
                                    },
                                    () -> flows.add(HouseholdFlow.Premium.builder()
                                            .date(p.date())
                                            .amount(p.amount())
                                            .fromAccountId(cashFlowAccountId)
                                            .policyId(p.policyId())
                                            .build()));
                case PolicyEvent.DeathBenefit b ->
                    b.beneficiaryId()
                            .findCorporation()
                            .ifPresentOrElse(
                                    corporation -> flows.add(claim(b, corporation)),
                                    () -> flows.add(HouseholdFlow.DeathBenefit.builder()
                                            .date(b.date())
                                            .amount(b.amount())
                                            .toAccountId(cashFlowAccountId)
                                            .policyId(b.policyId())
                                            .beneficiaryId(b.beneficiaryId()
                                                    .findPerson()
                                                    .orElseThrow())
                                            .build()));
                case PolicyEvent.OwnerDisposition d ->
                    flows.add(HouseholdFlow.DeemedIncome.builder()
                            .date(d.date())
                            .amount(d.amount())
                            .personId(d.ownerId())
                            .character(TaxCharacter.INTEREST)
                            .build());
            }
        }
    }

    /** The corporations' claims paid past the plan's last day, received in their run on to the wind-up. */
    List<CorporateFlow.Scheduled> corporateClaimsAfterThePlan() {
        var claims = new ArrayList<CorporateFlow.Scheduled>();
        for (var event : events) {
            if (event instanceof PolicyEvent.DeathBenefit b && b.date().isAfter(lastDay)) {
                b.beneficiaryId().findCorporation().ifPresent(corporation -> claims.add(claim(b, corporation)));
            }
        }
        return claims;
    }

    /** An earlier estate's: the premium's payer or the claim's payee an estate (TrustId.estateOf). */
    static boolean theEstates(PolicyEvent event) {
        return switch (event) {
            case PolicyEvent.Premium p -> p.ownerId().findTrust().isPresent();
            case PolicyEvent.DeathBenefit b -> b.beneficiaryId().findTrust().isPresent();
            case PolicyEvent.OwnerDisposition _ -> false;
        };
    }

    private static CorporateFlow.DeathBenefit claim(PolicyEvent.DeathBenefit b, CorporationId corporation) {
        return CorporateFlow.DeathBenefit.builder()
                .date(b.date())
                .amount(b.amount())
                .corporationId(corporation)
                .policyId(b.policyId())
                .adjustedCostBasis(b.adjustedCostBasis())
                .build();
    }
}
