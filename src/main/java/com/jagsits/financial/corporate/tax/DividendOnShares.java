package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PartyId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A dividend received on shares before their disposition that s. 112(3)(b) counts against a loss on them (a taxable
 * dividend deductible under s. 112, or a capital dividend), with what s. 112(3.01)(a) asks of the day it was received:
 * who held the payer's shares then, and the persons the holder didn't deal with at arm's length then.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class DividendOnShares {
    /** The day it was received: on or after the holding's ownedSince, and not after the winding-up. */
    @NotNull
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
    LocalDate date;

    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
    @NotNull
    @PositiveOrZero
    Money amount;

    /**
     * The payer's share classes and who held them when it was received: s. 112(3.01)(a) counts the shares of each
     * class, so no class's fair market value is read, and one left out is never asked. Empty: s. 112(3.01)(a) isn't
     * established, so it counts.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "112(3.01)",
            name = "Loss on share that is capital property — excluded dividends")
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Shareholdings payerShareholdings;

    /** The persons the holder didn't deal with at arm's length when it was received. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "251(1)", name = "Arm's length")
    @Builder.Default
    List<@NotNull PartyId> notAtArmsLengthPersons = List.of();

    public Optional<Shareholdings> findPayerShareholdings() {
        return Optional.ofNullable(payerShareholdings);
    }
}
