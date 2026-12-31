package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import java.time.YearMonth;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A half's filing: the request with the statements filed, its response, the events of the applicant's own statement
 * and the spouse's with the province, if any, what it pays in the months it reaches where it was weighed against another
 * (GisStatements.Weighing), and what a statement filed in the period's later half pays back for its earlier half's
 * months. Where a later event's statement supersedes one from its month in the half (GisStatements.withLater), the
 * filing from then ({@code later}, from {@code laterFrom}), the response its months'.
 */
@Builder(toBuilder = true)
record GisFiling(
        GisRequest request,
        GisCalculator.GisResponse response,
        EstimatedIncomes.@Nullable ProvincialEvent own,
        EstimatedIncomes.@Nullable ProvincialEvent theirs,
        @Nullable Money reached,
        @Nullable GisArrears arrears,
        @Nullable YearMonth laterFrom,
        @Nullable GisFiling later) {
    GisFiling {
        requireNonNull(request);
        requireNonNull(response);
    }

    Money paidInReach() {
        return requireNonNull(reached, "not weighed");
    }

    /** The filing the month is paid on. */
    GisFiling inEffect(YearMonth month) {
        return later != null && laterFrom != null && !month.isBefore(laterFrom) ? later : this;
    }

    /** The statements it files, as the period keeps them. */
    StatementsFiled.Statements statements() {
        return StatementsFiled.Statements.builder()
                .own(request.findEstimatedIncome().orElse(null))
                .theirs(request.findSpouseEstimatedIncome().orElse(null))
                .ownEvent(own)
                .theirEvent(theirs)
                .build();
    }
}
