package com.jagsits.financial.capital;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/** reference/tax/capital/federal.json. */
@SuppressWarnings("ClassCanBeRecord")
@Value
@Builder
public class CapitalPropertyRules implements ReferenceFile {

    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    /** s. 112(3.2)(a)(iii), (3.3)(a)(iii): the share of the lesser of the loss and (B)'s gain (TrustShareLoss). */
    Rate capitalDividendStopLossShare;

    /**
     * s. 112(3.2)(a)(iii)'s "first three taxation years" for a graduated rate estate of an individual who died on or
     * after this day; its first taxation year for one who died before (S.C. 2026, c. 3, s. 40(2), (4)).
     */
    LocalDate estatesFirstThreeYearsFrom;

    /** s. 54 "superficial loss" (a), (b), s. 40(3.4)(a), (b)(i): the days before and after a disposition. */
    int superficialLossPeriodDays;

    /** s. 112(3.01)(a): total issued-share ownership of each class at or below which a qualified dividend is excluded. */
    Rate smallHoldingThreshold;

    /** How many of a graduated rate estate's first taxation years s. 112(3.2)(a)(iii) reaches, by its death. */
    public int estatesFirstTaxationYears(LocalDate death) {
        return death.isBefore(estatesFirstThreeYearsFrom) ? 1 : 3;
    }

    /**
     * The last day of a disposition's 30-day period after it (s. 54 "superficial loss" (a), (b)): what a superficial
     * loss on it adds to a cost base is added at its end (s. 53(1)(f)).
     */
    public LocalDate superficialLossPeriodEnd(LocalDate disposedOn) {
        return disposedOn.plusDays(superficialLossPeriodDays);
    }
}
