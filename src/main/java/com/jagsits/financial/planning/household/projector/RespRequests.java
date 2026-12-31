package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Every {@link RespRequest} the plan asks of the RESP calculator. What no plan has is given as none: a province's
 * grants (their balance and lifetime total), the Minister's greater limit on an EAP, and the learning bond's
 * administration fee, which is the trustee's. A plan's beneficiaries are resident in Canada, each plan one of siblings
 * or of one beneficiary, and the bond's threshold is that of a family of up to three qualified dependants.
 */
final class RespRequests {

    private RespRequests() {}

    /** A beneficiary's year in a plan as carried in, for the book to add the year's transactions and pools. */
    static RespRequest.RespRequestBuilder forYear(Year year, Carried carried) {
        return RespRequest.builder()
                .year(year)
                .birthDate(carried.birthDate())
                .planOpenedYear(carried.planOpenedYear())
                .specifiedPlan(carried.specifiedPlan())
                .priorLifetimeContributions(carried.priorLifetimeContributions())
                .priorYearEndExcess(carried.priorYearEndExcess())
                .contributionsBeforeYearOf16NotWithdrawn(carried.contributionsBeforeYearOf16NotWithdrawn())
                .priorUnusedCesgRoom(carried.priorUnusedCesgRoom())
                .priorLifetimeCesg(carried.priorLifetimeCesg())
                .priorLifetimeClb(carried.priorLifetimeClb())
                .yearsWithMin100BeforeAge16(carried.yearsWithMin100BeforeAge16())
                .assistedContributionsWithdrawnInTwoPrecedingYears(
                        carried.assistedContributionsWithdrawnInTwoPrecedingYears())
                .otherAssistedContributionsWithdrawalDate(carried.otherAssistedContributionsWithdrawalDate())
                .priorEapCesg(carried.priorEapCesg())
                .clbDesignatedPlan(carried.clbDesignatedPlan())
                .otherEaps(carried.otherEaps())
                .prices(carried.prices())
                .residentInCanada(true)
                .siblingsOnly(carried.siblingsOnly())
                .qualifiedDependants(carried.qualifiedDependants())
                .includeClbAdminFee(false)
                .priorLifetimeProvincialGrants(Money.ZERO)
                .provincialGrantBalance(Money.ZERO)
                .approvedEapLimit(null);
    }

    /**
     * What a beneficiary's year in a plan carries in: the plan's first year and kind, the beneficiary's lifetime
     * figures across their plans, the subscriber's excess for them at the end of the year before, and the EAPs paid
     * them.
     *
     * @param otherAssistedContributionsWithdrawalDate the year's first withdrawal of assisted contributions from
     *     another of their plans; none, null
     */
    @Builder(toBuilder = true)
    record Carried(
            LocalDate birthDate,
            Year planOpenedYear,
            boolean specifiedPlan,
            Money priorLifetimeContributions,
            Money priorYearEndExcess,
            Money contributionsBeforeYearOf16NotWithdrawn,
            Money priorUnusedCesgRoom,
            Money priorLifetimeCesg,
            Money priorLifetimeClb,
            int yearsWithMin100BeforeAge16,
            boolean assistedContributionsWithdrawnInTwoPrecedingYears,
            @Nullable LocalDate otherAssistedContributionsWithdrawalDate,
            Money priorEapCesg,
            boolean clbDesignatedPlan,
            boolean siblingsOnly,
            int qualifiedDependants,
            List<RespRequest.OtherEap> otherEaps,
            InflationIndexRequest prices) {

        public static CarriedBuilder builder() {
            return new CarriedBuilder().siblingsOnly(true).qualifiedDependants(1);
        }

        Carried {
            requireNonNull(birthDate);
            requireNonNull(planOpenedYear);
            requireNonNull(priorLifetimeContributions);
            requireNonNull(priorYearEndExcess);
            requireNonNull(contributionsBeforeYearOf16NotWithdrawn);
            requireNonNull(priorUnusedCesgRoom);
            requireNonNull(priorLifetimeCesg);
            requireNonNull(priorLifetimeClb);
            requireNonNull(priorEapCesg);
            if (qualifiedDependants < 1) {
                qualifiedDependants = 1;
            }
            otherEaps = List.copyOf(otherEaps);
            requireNonNull(prices);
        }
    }
}
