package com.jagsits.financial.common.affiliation;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Identifiable;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.ShareClassId;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@NonVotingWhenSpecified
public class ShareClass implements Identifiable<ShareClassId> {
    @NotNull
    @NotBlank
    ShareClassId id;

    @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.2)", name = "Control, etc.")
    boolean voting;

    /** Common shares, for s. 256(1.2)(c)(ii) and Schedule 9's columns; else preferred. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.2)", name = "Control, etc.")
    boolean common;

    /** A specified class (s. 256(1.1)): its terms meet each of (a) to (e). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.1)", name = "Specified class")
    boolean specifiedClass;

    @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.2)", name = "Control, etc.")
    @NotNull
    @PositiveOrZero
    BigDecimal issuedShares;

    /**
     * Each share's, all the shares taken as non-voting (s. 256(1.2)(g)). Left out is not nil: each calculator says what
     * it means for it, required where a test of its law reads it (a value of nil stands only where it is given).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.2)", name = "Control, etc.")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @PositiveOrZero
    UnitPrice fairMarketValuePerShare;

    public Optional<UnitPrice> findFairMarketValuePerShare() {
        return Optional.ofNullable(fairMarketValuePerShare);
    }

    /** The value, where the calculator's validation has required it for the test that reads it. */
    @JsonIgnore
    public UnitPrice getFairMarketValuePerShare() {
        return findFairMarketValuePerShare()
                .orElseThrow(() -> new IllegalStateException("share class " + id + " has no fair market value given"));
    }
}
