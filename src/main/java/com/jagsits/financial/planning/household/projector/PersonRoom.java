package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Deflatable.deflateNullable;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.household.projector.RoomBook.FhsaStatement;
import com.jagsits.financial.planning.household.projector.RoomBook.RrspStatement;
import com.jagsits.financial.planning.household.projector.RoomBook.TfsaStatement;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

@With
@Builder(toBuilder = true)
public record PersonRoom(
        TfsaStatement tfsa,
        RrspStatement rrsp,
        @Nullable FhsaStatement fhsa,
        @JsonIgnore TablesUsed tables) implements Deflatable<PersonRoom> {

    public PersonRoom {
        requireNonNull(tfsa);
        requireNonNull(rrsp);
        requireNonNull(tables);
    }

    @Override
    public PersonRoom deflate(Factor inflationFactor) {
        return toBuilder()
                .tfsa(tfsa.deflate(inflationFactor))
                .rrsp(rrsp.deflate(inflationFactor))
                .fhsa(deflateNullable(fhsa, inflationFactor))
                .build();
    }
}
