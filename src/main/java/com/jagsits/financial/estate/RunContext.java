package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Asking;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What one request's run shares with the parts of its work (DefaultSharesAtDeathCalculator.Run): the request as routed,
 * the asking whose work it shares, whether a wind-up or filing left out is chosen (the rules) or refused (the pure
 * calculation), and each deceased's holdings.
 *
 * @param holdings each deceased's holdings, in the given request's order (before routing classes them)
 */
@Builder(toBuilder = true)
record RunContext(
        SharesAtDeathRequest request, Asking asking, boolean choosing, Map<PersonId, List<Holding>> holdings) {

    RunContext {
        requireNonNull(request);
        requireNonNull(asking);
        holdings = Collections.unmodifiableMap(new LinkedHashMap<>(holdings));
    }

    /** {@code person}'s date of death, as the request's final returns give it. */
    Optional<LocalDate> deathOf(PersonId person) {
        return request.getFinalReturns().getPeople().stream()
                .filter(p -> p.getId().equals(person))
                .flatMap(p -> p.findDateOfDeath().stream())
                .findFirst();
    }

    /** The loss carried back the request's estate of {@code person} gives (estates[].lossCarriedBack). */
    @Nullable
    Money givenLossCarriedBack(PersonId person) {
        return request.getEstates().stream()
                .filter(e -> e.getDeceasedId().equals(person))
                .flatMap(e -> e.findLossCarriedBack().stream())
                .findFirst()
                .orElse(null);
    }

    /** {@code person}'s province, as the request's final returns give it. */
    Province province(PersonId person) {
        return request.getFinalReturns().getPeople().stream()
                .filter(p -> p.getId().equals(person))
                .findFirst()
                .orElseThrow()
                .getProvince();
    }
}
