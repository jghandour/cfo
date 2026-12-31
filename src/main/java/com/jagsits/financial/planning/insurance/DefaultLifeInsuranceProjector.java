package com.jagsits.financial.planning.insurance;

import static java.util.Comparator.comparing;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.ProvincialInsuranceLaw;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.person.Timeline;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultLifeInsuranceProjector implements LifeInsuranceProjector {

    private final ByProvince<ProvincialInsuranceLaw> laws;

    @Override
    public List<PolicyEvent> project(
            List<LifeInsurancePolicy> policies,
            Timeline timeline,
            LifeEvents lifeEvents,
            LocalDate corporationsWoundUp,
            Function<LifeInsurancePolicy, Province> madeIn,
            BiFunction<CorporationId, LocalDate, Map<PersonId, BigDecimal>> shareholderWeights) {
        var events = new ArrayList<PolicyEvent>();
        LocalDate planEnd = Years.lastDay(timeline.getLastYear());
        LocalDate corporationsLast = corporationsWoundUp.minusDays(1);
        for (var policy : policies) {
            LocalDate death = lifeEvents.getDeath(policy.getInsuredId());
            LocalDate coverageEnd = policy.coverageEnd();
            LocalDate premiumEnd = min(min(policy.premiumEnd(), death), planEnd);
            if (policy.getPremium().isPositive()) {
                // A corporation's premiums on a policy payable to a person confer a shareholder benefit (ITA s. 15(1)
                // on a shareholder insured or beneficiary; s. 56(2) across individual shareholders by holdings).
                boolean payableToAPerson =
                        policy.getBeneficiaryId().findCorporation().isEmpty();
                policy.getPremiumFrequency()
                        .paymentDates(policy.getStartDate())
                        .takeWhile(date -> !date.isAfter(premiumEnd))
                        .filter(date -> !date.isBefore(timeline.startDate()))
                        .forEach(date -> {
                            PartyId payer = payer(policy.getOwnerId(), lifeEvents, date);
                            Map<PersonId, Money> benefits = payer.findCorporation()
                                    .filter(_ -> payableToAPerson)
                                    .map(corp -> shareholderBenefits(
                                            policy, policy.getPremium(), shareholderWeights.apply(corp, date)))
                                    .orElse(Map.of());
                            events.add(PolicyEvent.Premium.builder()
                                    .policyId(policy.getId())
                                    .date(date)
                                    .amount(policy.getPremium())
                                    .ownerId(payer)
                                    .benefits(benefits)
                                    .build());
                        });
            }
            policy.getOwnerId().findPerson().ifPresent(owner -> {
                LocalDate ownerDeath = lifeEvents.getDeath(owner);
                if (ownerDeath.isBefore(death)
                        && !ownerDeath.isAfter(planEnd)
                        && !ownerDeath.isBefore(timeline.startDate())
                        && policy.inForceOn(ownerDeath, death)) {
                    boolean spousalRollover = lifeEvents
                            .findHeir(owner)
                            .filter(heir -> ResidenceInCanada.of(timeline.getPerson(owner))
                                            .residentImmediatelyBefore(ownerDeath)
                                    && ResidenceInCanada.of(timeline.getPerson(heir))
                                            .residentImmediatelyBefore(ownerDeath))
                            .isPresent();
                    if (!spousalRollover) {
                        var atOwnerDeath = policy.atDeath(ownerDeath);
                        Money gain = atOwnerDeath
                                .cashSurrenderValue()
                                .minus(atOwnerDeath.adjustedCostBase())
                                .atLeastZero();
                        if (gain.isPositive()) {
                            events.add(PolicyEvent.OwnerDisposition.builder()
                                    .policyId(policy.getId())
                                    .date(ownerDeath)
                                    .amount(gain)
                                    .ownerId(owner)
                                    .build());
                        }
                    }
                }
            });
            boolean covered =
                    (coverageEnd == null || !death.isAfter(coverageEnd)) && !death.isBefore(policy.getStartDate());
            if (covered && !death.isAfter(planEnd) && policy.getDeathBenefit().isPositive()) {
                var atDeath = policy.atDeath(death);
                var gone = beneficiaryGone(policy, lifeEvents, death);
                PartyId ownerAtDeath = ownerOn(policy.getOwnerId(), lifeEvents, death);
                boolean beneficiaryPredeceased = policy.getBeneficiaryId()
                        .findPerson()
                        .filter(b -> lifeEvents.getDeath(b).isBefore(death))
                        .isPresent();
                PartyId payee;
                if (gone != null || beneficiaryPredeceased) {
                    boolean ownerDiedWithoutSuccessor =
                            ownerAtDeath.findTrust().isPresent() && ownerDied(policy, lifeEvents, death);
                    payee = laws.get(madeIn.apply(policy))
                            .withNoBeneficiary(
                                    ownerDiedWithoutSuccessor ? policy.getOwnerId() : ownerAtDeath,
                                    ownerDiedWithoutSuccessor);
                } else {
                    payee = policy.getBeneficiaryId();
                }
                LocalDate paid = min(
                        death.plusDays(policy.getClaimPaidDaysAfterDeath()),
                        payee.findCorporation().isPresent() && corporationsLast.isAfter(planEnd)
                                ? corporationsLast
                                : planEnd);
                // A claim on a death before the corporation's dissolution is its own, received by then; one on the
                // death of the estate whose shares it redeems, by the day before the redemption, its price worked with
                // it.
                LocalDate date = dissolution(payee, lifeEvents)
                        .or(() -> payee.findCorporation()
                                .flatMap(lifeEvents::findRedemption)
                                .filter(r -> r.deceased().equals(policy.getInsuredId())))
                        .filter(d -> death.isBefore(d.day()))
                        .map(d -> min(paid, d.day().minusDays(1)))
                        .orElse(paid);
                events.add(PolicyEvent.DeathBenefit.builder()
                        .policyId(policy.getId())
                        .date(date)
                        .death(death)
                        .amount(policy.getDeathBenefit())
                        .ownerId(ownerAtDeath)
                        .beneficiaryId(on(payee, lifeEvents, death))
                        .beneficiaryGone(gone)
                        .cashSurrenderValue(atDeath.cashSurrenderValue())
                        .adjustedCostBasis(atDeath.adjustedCostBase())
                        .build());
            }
        }
        events.sort(comparing(PolicyEvent::date));
        return events;
    }

    /**
     * The beneficiary, a corporation an earlier death's estate dissolved before the death, where it is: a revocable
     * designation gave it nothing before the money became payable, so nothing of it passed on the wind-up or forfeited
     * on the dissolution, and the province's insurance law says who takes it instead (docs/model/shares-at-death.md);
     * null: none.
     */
    private static @Nullable CorporationId beneficiaryGone(
            LifeInsurancePolicy policy, LifeEvents events, LocalDate death) {
        return policy.getBeneficiaryId()
                .findCorporation()
                .filter(c -> events.dissolvedOn(c, death))
                .orElse(null);
    }

    /**
     * Whether the policy's owner, a person, died before its insured: one dying with them is paid as a person is at
     * their death, into what they leave.
     */
    private static boolean ownerDied(LifeInsurancePolicy policy, LifeEvents events, LocalDate death) {
        return policy.getOwnerId()
                .findPerson()
                .filter(owner -> events.getDeath(owner).isBefore(death))
                .isPresent();
    }

    /** The day an earlier death's estate winds the corporation up (its dissolution), where one does. */
    private static Optional<LifeEvents.Dissolution> dissolution(PartyId party, LifeEvents events) {
        return party.findCorporation().flatMap(events::findDissolution);
    }

    /**
     * A policy's owner or beneficiary on the day: following any closing into a sole corporate parent on an earlier day,
     * and any dissolved corporation's estate from its dissolution on.
     */
    private static PartyId on(PartyId party, LifeEvents events, LocalDate day) {
        return events.policyOwnerOn(party, day);
    }

    /**
     * Who owns the policy on the day: if a personal owner died before the day, their surviving spouse (s. 148(8.2))
     * where one inherits, else their estate ({@code TrustId.estateOf}); otherwise {@link #on}.
     */
    private static PartyId ownerOn(PartyId owner, LifeEvents events, LocalDate day) {
        return owner.findPerson()
                .filter(p -> events.getDeath(p).isBefore(day))
                .<PartyId>map(p -> events.findHeir(p).<PartyId>map(heir -> heir).orElseGet(() -> TrustId.estateOf(p)))
                .orElseGet(() -> on(owner, events, day));
    }

    /** Who pays a premium on the day: the policy's owner on that day. */
    private static PartyId payer(PartyId owner, LifeEvents events, LocalDate day) {
        return ownerOn(owner, events, day);
    }

    private static Map<PersonId, Money> shareholderBenefits(
            LifeInsurancePolicy policy, Money premium, Map<PersonId, BigDecimal> weights) {
        if (weights.isEmpty()) {
            return Map.of();
        }
        if (weights.containsKey(policy.getInsuredId())) {
            return Map.of(policy.getInsuredId(), premium);
        }
        var beneficiary = policy.getBeneficiaryId().findPerson().filter(weights::containsKey);
        if (beneficiary.isPresent()) {
            return Map.of(beneficiary.get(), premium);
        }
        return premium.sharedAmong(weights);
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }
}
