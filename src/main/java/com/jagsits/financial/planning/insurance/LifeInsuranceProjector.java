package com.jagsits.financial.planning.insurance;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Timeline;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

public interface LifeInsuranceProjector {
    /**
     * The policy events of the plan's run.
     *
     * @param corporationsWoundUp the day the estate winds the corporations up: a corporation's claim paid past the
     *     plan's end is received in their run to it, the day before at the latest
     *     <p>A corporation an earlier death's estate winds up (LifeEvents.findDissolution): from that day the estate
     *     holds its policies in force, taken in kind (s. 84(2)), so it pays their premiums and takes what's payable to
     *     the corporation (owner and beneficiary {@code TrustId.estateOf}); a claim on a death before it is received
     *     the day before at the latest; a claim on a death after it, on a policy someone else owns payable to it, is
     *     whom the province's insurance law pays with no beneficiary left (ProvincialInsuranceLaw).
     */
    List<PolicyEvent> project(
            List<LifeInsurancePolicy> policies,
            Timeline timeline,
            LifeEvents events,
            LocalDate corporationsWoundUp,
            Function<LifeInsurancePolicy, Province> madeIn,
            BiFunction<CorporationId, LocalDate, Map<PersonId, BigDecimal>> shareholderWeights);

    sealed interface PolicyEvent {

        PolicyId policyId();

        LocalDate date();

        Money amount();

        /**
         * A premium paid by the policy's owner.
         *
         * @param benefits each shareholder's taxable benefit when a corporation pays for a policy payable to a person
         *     (ITA s. 15(1) on a shareholder insured or beneficiary; s. 56(2) across individual shareholders by
         *     holdings when neither is a shareholder); empty: none
         */
        @Builder(toBuilder = true)
        record Premium(PolicyId policyId, LocalDate date, Money amount, PartyId ownerId, Map<PersonId, Money> benefits)
                implements PolicyEvent {

            @SuppressWarnings("ConstantValue") // builder leaving benefits out passes null
            public Premium {
                requireNonNull(policyId);
                requireNonNull(date);
                requireNonNull(amount);
                requireNonNull(ownerId);
                benefits = benefits == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(benefits));
            }
        }

        /**
         * The death benefit, received when the insurer pays the claim (s. 89(1) "capital dividend account" (d)).
         *
         * @param date               the day the insurer pays the claim (its claimPaidDaysAfterDeath): to a person the
         *     plan's last day at the latest, to a corporation the day before it's wound up
         * @param death              the insured's
         * @param beneficiaryId      the owner when the policy names none
         * @param beneficiaryGone    the corporation the policy names, dissolved before the death, the claim paid to
         *     whom the province's insurance law pays instead; null: none
         * @param cashSurrenderValue immediately before the death: its owner's (a corporation's shares are valued with
         *     it, s. 70(5.3))
         * @param adjustedCostBasis  the policy's immediately before the death (s. 89(1) "capital dividend account" (d))
         */
        @Builder(toBuilder = true)
        record DeathBenefit(
                PolicyId policyId,
                LocalDate date,
                LocalDate death,
                Money amount,
                PartyId ownerId,
                PartyId beneficiaryId,
                @Nullable CorporationId beneficiaryGone,
                Money cashSurrenderValue,
                Money adjustedCostBasis)
                implements PolicyEvent {

            public DeathBenefit {
                requireNonNull(policyId);
                requireNonNull(date);
                requireNonNull(death);
                requireNonNull(amount);
                requireNonNull(ownerId);
                requireNonNull(beneficiaryId);
                requireNonNull(cashSurrenderValue);
                requireNonNull(adjustedCostBasis);
            }
        }

        /**
         * A personal policyholder's deemed disposition of a policy on another's life at the owner's death (ITA s.
         * 148(9) "disposition" (d), s. 148(7), s. 148(1)) when s. 148(8.2)'s spousal rollover does not apply: the
         * excess of the policy's cash surrender value over its adjusted cost basis is income on the owner's final
         * return.
         */
        @Builder(toBuilder = true)
        record OwnerDisposition(PolicyId policyId, LocalDate date, Money amount, PersonId ownerId)
                implements PolicyEvent {

            public OwnerDisposition {
                requireNonNull(policyId);
                requireNonNull(date);
                requireNonNull(amount);
                requireNonNull(ownerId);
            }
        }
    }
}
