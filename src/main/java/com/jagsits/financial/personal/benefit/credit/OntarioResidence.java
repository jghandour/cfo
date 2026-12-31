package com.jagsits.financial.personal.benefit.credit;

import static com.jagsits.financial.common.form.Form.ON_BEN;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.ProvincialResidence;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * What the Ontario trillium benefit's energy and property tax credit and Northern Ontario energy credit ask of a
 * residence beyond its rent and property tax (Taxation Act, 2007 ss. 98, 103.9 to 103.13), for the base year.
 */
@JsonTypeName("ON")
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class OntarioResidence implements ProvincialResidence {

    /**
     * Lived in a designated student residence: s. 98(2) para. 5's prescribed $25 of occupancy cost, which the energy
     * component leaves out (s. 103.9(3) F) and the northern credit excludes (s. 103.12(4)).
     */
    @FormLine(form = ON_BEN, line = "61140", name = "Designated student residence")
    @Builder.Default
    boolean studentResidence = false;

    /**
     * Paid, by them or their spouse, for their own accommodation in a public or non-profit long-term care home, a fifth
     * of which counts toward their energy component (s. 103.9(3) F (b)(iii): "for accommodation for the individual");
     * no occupancy cost (s. 98(5) para. 4).
     */
    @FormLine(
            form = ON_BEN,
            line = "61230",
            name = "Accommodation in a public or non-profit long-term care home",
            precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money longTermCare = Money.ZERO;

    /**
     * Home energy costs paid for a principal residence on a reserve (s. 103.9(3) F (b)(ii)).
     */
    @FormLine(form = ON_BEN, line = "61210", name = "Home energy costs on a reserve", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money reserveEnergyCosts = Money.ZERO;

    /**
     * The principal residence was in Northern Ontario, where they lived (s. 103.12(2), (4)).
     */
    @FormLine(form = ON_BEN, line = "61040", name = "Northern Ontario energy credit")
    @Builder.Default
    boolean northern = false;

    /**
     * The day they moved out of Northern Ontario: no longer resident there at the beginning of each month after it
     * (s. 103.12(2) para. 1). Left out: they didn't.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate leftNorth;

    /**
     * Received the senior homeowners' property tax grant (s. 104.1) for the base year (s. 103.10(6), 103.13(1)).
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "104.1(3)", name = "Senior homeowners' property tax grant")
    @Builder.Default
    boolean seniorHomeownersGrantForBaseYear = false;

    /**
     * The senior homeowners' property tax grant received for the year after the base year (s. 103.10(6) T).
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "104.1(3)", name = "Senior homeowners' property tax grant")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money seniorHomeownersGrant = Money.ZERO;

    @Override
    public Province province() {
        return Province.ON;
    }

    public Optional<LocalDate> findLeftNorth() {
        return Optional.ofNullable(leftNorth);
    }

    boolean isNorthernAtTheBeginningOf(YearMonth month) {
        return northern && findLeftNorth().filter(month.atDay(1)::isAfter).isEmpty();
    }
}
