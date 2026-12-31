package com.jagsits.financial.realty;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * Federal rules for real property dispositions, principal residence exemption, rentals, and CCA
 * ({@code tax/realty/federal.json}).
 */
@Value
@Builder
@SuppressWarnings("ClassCanBeRecord")
class RealPropertyRules implements ReferenceFile {

    ReferenceTable.Status status;
    Money personalUseFloor;
    int principalResidencesFrom;
    LocalDate flippedPropertyFrom;
    int flippedPropertyDays;
    Rate class1CcaRate;
    Rate class3CcaRate;
    Rate class6CcaRate;
    Rate riipBonusFactor;
    int riipAcquiredFrom;
    int riipBonusBefore;
    int riipAvailableBefore;
    Rate halfYearFactor;
    List<Source> sources;
    JsonNode notes;

    Rate ccaRateForClass(int classNumber) {
        return switch (classNumber) {
            case 1 -> class1CcaRate;
            case 3 -> class3CcaRate;
            case 6 -> class6CcaRate;
            default -> throw new IllegalArgumentException("Unsupported building CCA class: " + classNumber);
        };
    }
}
