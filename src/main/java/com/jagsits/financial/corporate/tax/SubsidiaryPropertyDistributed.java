package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** A subsidiary's property distributed to the corporation on its winding-up (Reg. 5301(6)'s particular time). */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class SubsidiaryPropertyDistributed {
    /**
     * The subsidiary: another corporation of the request, its first instalment bases added; or, with transferred,
     * one outside it.
     */
    @NotNull
    CorporationId corporationId;
    /**
     * The day all or substantially all of its property was distributed, in the corporation's year; for a subsidiary
     * outside the request, the day the corporation received its assets on the winding-up (s. 88(1)(e.2)).
     */
    @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(6)", name = "Instalment base on a winding-up")
    @NotNull
    LocalDate distributionDate;

    /**
     * The day its winding-up commenced, on or before the distribution: its losses passed are the corporation's for
     * its years commencing after it (s. 88(1.1), (1.2)). Empty: the distribution's day.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    LocalDate windingUpCommenced;

    /**
     * Whether the corporation elects its losses deemed its own for a taxation year beginning after the winding-up
     * commenced its own for its immediately preceding year instead (s. 88(1.1)(f), (1.2)(d)): given only where the
     * winding-up commenced before the corporation's year. Required there; empty: the electing calculator elects
     * (ELECTED).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Boolean lossesToPrecedingYear;

    /**
     * For a subsidiary outside the request, what its winding-up under s. 88(1) passes to the corporation, as its
     * last return gives it; refused for a corporation of the request, whose return the calculator works.
     */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Valid
    @Nullable
    TransferredFromSubsidiary transferred;

    public Optional<TransferredFromSubsidiary> findTransferred() {
        return Optional.ofNullable(transferred);
    }

    /** The day its winding-up commenced: given, else the distribution's. */
    public LocalDate windingUpCommenced() {
        return windingUpCommenced == null ? distributionDate : windingUpCommenced;
    }

    public Optional<LocalDate> findWindingUpCommenced() {
        return Optional.ofNullable(windingUpCommenced);
    }

    public Optional<Boolean> findLossesToPrecedingYear() {
        return Optional.ofNullable(lossesToPrecedingYear);
    }

    /** Whether the losses passed are elected the preceding year's; not given, they aren't. */
    public boolean lossesToPrecedingYearElected() {
        return Boolean.TRUE.equals(lossesToPrecedingYear);
    }

    /** Whether s. 88(1.1)(f) and (1.2)(d)'s election can arise: the winding-up commenced before {@code year}. */
    public boolean lossesToPrecedingYearArise(TaxYear year) {
        return windingUpCommenced().isBefore(year.start());
    }
}
