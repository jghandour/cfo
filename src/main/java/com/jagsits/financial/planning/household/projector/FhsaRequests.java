package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** Builds {@link FhsaRequest} instances for the household projection. */
final class FhsaRequests {

    private FhsaRequests() {}

    @Builder(toBuilder = true)
    record Activity(
            Money deposited,
            Money qualifyingWithdrawn,
            Money taxableWithdrawn,
            Money transferredToRrsp,
            @Nullable Money deductionClaimed) {

        Activity {
            requireNonNull(deposited);
            requireNonNull(qualifyingWithdrawn);
            requireNonNull(taxableWithdrawn);
            requireNonNull(transferredToRrsp);
        }
    }

    /**
     * Builds one person's FHSA request for a projection year. A household plan does not transfer RRSP funds into an
     * FHSA or designate excess withdrawals/transfers, so those fields are explicitly zeroed/empty.
     */
    static FhsaRequest forYear(
            Year year,
            Province province,
            LocalDate birthDate,
            FhsaRoomBook.State state,
            @Nullable LocalDate dateOfDeath,
            Activity activity) {
        boolean firstOpenedThisYear = year.equals(state.firstOpenedYear);
        var builder = FhsaRequest.builder()
                .year(year)
                .province(province)
                .birthDate(birthDate)
                .firstOpenedYear(state.firstOpenedYear)
                .firstQualifyingWithdrawalYear(state.firstQualifyingWithdrawalYear)
                .dateOfDeath(dateOfDeath)
                .deductionClaimed(activity.deductionClaimed())
                .priorContributions(null)
                .priorDesignatedTransfersOut(Money.ZERO)
                .priorDesignatedWithdrawals(Money.ZERO)
                .priorRrspTransferOffsetF(Money.ZERO)
                .priorRrspTransfersIn(Money.ZERO)
                .priorYearCarryforward(Money.ZERO)
                .transfersFromRrsp(List.of());
        if (!firstOpenedThisYear) {
            builder.fhsaCarryforward(state.fhsaCarryforward)
                    .participationRoomCarryforward(state.participationRoomCarryforward)
                    .unusedReParticipationRoom(state.unusedReParticipationRoom)
                    .priorYearEndExcess(state.priorYearEndExcess)
                    .priorAnnualLimitCarryoverB(state.priorAnnualLimitCarryoverB)
                    .priorTotalAnnualLimits(state.priorTotalAnnualLimits)
                    .priorTotalDeductions(state.priorTotalDeductions)
                    .unusedContributions(state.unusedContributions)
                    .priorLifetimeUsed(state.priorLifetimeUsed)
                    .priorPostQualifyingContributions(state.priorPostQualifyingContributions);
        }
        if (activity.deposited().isPositive()) {
            builder.contributions(List.of(FhsaRequest.Contribution.builder()
                    .date(year.atDay(1))
                    .amount(activity.deposited())
                    .build()));
        }
        var withdrawals = new ArrayList<FhsaRequest.Withdrawal>();
        if (activity.qualifyingWithdrawn().isPositive()) {
            withdrawals.add(FhsaRequest.Withdrawal.builder()
                    .date(year.atMonth(12).atEndOfMonth())
                    .amount(activity.qualifyingWithdrawn())
                    .type(FhsaRequest.Withdrawal.Type.QUALIFYING)
                    .build());
        }
        if (activity.taxableWithdrawn().isPositive()) {
            withdrawals.add(FhsaRequest.Withdrawal.builder()
                    .date(year.atMonth(12).atEndOfMonth())
                    .amount(activity.taxableWithdrawn())
                    .type(FhsaRequest.Withdrawal.Type.TAXABLE)
                    .build());
        }
        if (activity.transferredToRrsp().isPositive()) {
            withdrawals.add(FhsaRequest.Withdrawal.builder()
                    .date(year.atMonth(12).atEndOfMonth())
                    .amount(activity.transferredToRrsp())
                    .type(FhsaRequest.Withdrawal.Type.TRANSFER_TO_RRSP_OR_RRIF)
                    .build());
        }
        if (!withdrawals.isEmpty()) {
            builder.withdrawals(withdrawals);
        }
        return builder.build();
    }
}
