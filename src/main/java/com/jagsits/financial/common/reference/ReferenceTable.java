package com.jagsits.financial.common.reference;

import static java.util.Objects.requireNonNull;
import static org.apache.commons.lang3.StringUtils.upperCase;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.jagsits.financial.common.Jurisdiction;
import java.util.Locale;
import lombok.Builder;

@Builder(toBuilder = true)
public record ReferenceTable(Type type, Jurisdiction jurisdiction) {

    public ReferenceTable {
        requireNonNull(type);
        requireNonNull(jurisdiction);
    }

    public static ReferenceTable of(Type type, Jurisdiction jurisdiction) {
        return ReferenceTable.builder().type(type).jurisdiction(jurisdiction).build();
    }

    public enum Type {
        PERSONAL_TAX,
        PERSONAL_TAX_PAYMENTS,
        CORPORATE_TAX,
        CORPORATE_TAX_PAYMENTS,
        HST,
        HST_REPORTING,
        CPP,
        CPP_PENSION,
        YMPE_HISTORY,
        EI,
        PAYROLL_REMITTANCES,
        HOLIDAYS,
        PAYROLL_NON_PERIODIC,
        PAYROLL_REMUNERATION_RANGES,
        PAYROLL_TAX,
        OAS,
        BENEFIT_PAYMENT_DATES,
        LIF_MAXIMUMS,
        LOCKED_IN_RULES,
        RRIF_MINIMUMS,
        TFSA,
        FHSA,
        RESP,
        RRSP,
        LUMP_SUM_WITHHOLDING,
        CHILD_BENEFITS,
        SALES_TAX_CREDITS,
        GIS_SUPPLEMENT,
        CONSUMER_PRICE_INDEX,
        PROBATE,
        LAND_TRANSFER_TAX,
        REAL_PROPERTY_RULES,
        ESTATE_RULES,
        CAPITAL_PROPERTY_RULES,
        CORPORATE_ATTRIBUTION_RULES,
        TOSI_RULES,
        PROJECTION_GUIDELINES,
        STRESS_CASES,
        MARKET_HISTORY,
        PRESCRIBED_RATES,
        PASSENGER_VEHICLE_LIMITS,
        OAS_AGREEMENTS,
        LOSS_RULES
    }

    public enum Status {
        VERIFIED,
        PARTIAL,
        CONFLICT;

        @JsonCreator
        public static Status of(String status) {
            return valueOf(upperCase(status, Locale.ROOT));
        }
    }
}
