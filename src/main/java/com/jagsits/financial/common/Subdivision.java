package com.jagsits.financial.common;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;
import java.util.Optional;

/**
 * A province or territory of Canada, or a state of the United States (the District of Columbia with them), by its ISO
 * 3166-2 code ({@code CA-BC}, {@code US-FL}): where something is situated. Naming one applies none of its rules; a
 * province's are the engine's only where it's a {@link Province}.
 */
public enum Subdivision {
    CA_AB,
    CA_BC,
    CA_MB,
    CA_NB,
    CA_NL,
    CA_NS,
    CA_NT,
    CA_NU,
    CA_ON,
    CA_PE,
    CA_QC,
    CA_SK,
    CA_YT,
    US_AL,
    US_AK,
    US_AZ,
    US_AR,
    US_CA,
    US_CO,
    US_CT,
    US_DE,
    US_DC,
    US_FL,
    US_GA,
    US_HI,
    US_ID,
    US_IL,
    US_IN,
    US_IA,
    US_KS,
    US_KY,
    US_LA,
    US_ME,
    US_MD,
    US_MA,
    US_MI,
    US_MN,
    US_MS,
    US_MO,
    US_MT,
    US_NE,
    US_NV,
    US_NH,
    US_NJ,
    US_NM,
    US_NY,
    US_NC,
    US_ND,
    US_OH,
    US_OK,
    US_OR,
    US_PA,
    US_RI,
    US_SC,
    US_SD,
    US_TN,
    US_TX,
    US_UT,
    US_VT,
    US_VA,
    US_WA,
    US_WV,
    US_WI,
    US_WY;

    @JsonValue
    public String code() {
        return name().replace('_', '-');
    }

    /** Whether this subdivision is a Canadian province or territory. */
    public boolean isCanada() {
        return name().startsWith("CA_");
    }

    /** The province it is, where its rules are in. */
    public Optional<Province> findProvince() {
        return Arrays.stream(Province.values())
                .filter(p -> p.getSubdivision() == this)
                .findFirst();
    }
}
