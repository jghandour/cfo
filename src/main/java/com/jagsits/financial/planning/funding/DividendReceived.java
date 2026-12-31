package com.jagsits.financial.planning.funding;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import java.time.LocalDate;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a person received of a corporation's dividends on its shares on a day, by kind, as typed when paid: the
 * household's funding draws, each person's part (a class's dividend their part of it), which its payer's books keep as
 * the taxpayers' together; what s. 112(3)(a) counts against the person's loss on the shares.
 *
 * @param shareClassId the class it was declared on; none: on no class
 */
@Builder(toBuilder = true)
public record DividendReceived(
        PersonId personId,
        CorporationId payerId,
        LocalDate date,
        @Nullable ShareClassId shareClassId,
        Dividends dividends) {

    public DividendReceived {
        requireNonNull(personId);
        requireNonNull(payerId);
        requireNonNull(date);
        requireNonNull(dividends);
    }

    public Optional<ShareClassId> findShareClassId() {
        return Optional.ofNullable(shareClassId);
    }
}
