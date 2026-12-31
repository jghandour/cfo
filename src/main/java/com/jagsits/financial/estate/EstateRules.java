package com.jagsits.financial.estate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/** reference/tax/estate/federal.json. */
@SuppressWarnings("ClassCanBeRecord")
@Value
@Builder
public class EstateRules implements ReferenceFile {

    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    LocalDate lifetimeBenefitTrustsFrom;

    /** s. 104(4)(a)(iv): "a taxpayer who had attained 65 years of age at the time the trust was created". */
    int settlorAge;

    /** s. 46(1): a personal-use property's adjusted cost base and proceeds are each at least this. */
    Money personalUseFloor;

    /** Reg. 1101(1ac): a rental building whose capital cost is not less than this is a class of its own. */
    Money separateClassCost;

    /** The first year a principal residence may have been owned in: s. 40(6)'s years before it aren't covered. */
    Year principalResidencesFrom;

    /** s. 248(1) "graduated rate estate" (a): "no more than 36 months after the death". */
    int graduatedRateEstateMonths;

    /**
     * s. 249(4.1)(a): a testamentary trust's fiscal periods ended "immediately after 2015" at the latest, an estate's
     * then or "the first time after 2015 at which the estate is not a graduated rate estate".
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "249(4.1)", name = "Trust transition from graduated rate estate")
    LocalDate testamentaryTrustFiscalPeriodsUntil;

    /**
     * s. 104(4)(b)(i): a trust's 21 years run from January 1 of this year at the earliest; one created before isn't
     * covered.
     */
    Year trustsFrom;

    Map<Year, FinancialDependency> financialDependency;

    /** s. 146(1.1) preceding-year threshold components for years before personal-tax reference tables start. */
    @Value
    @Builder
    public static class FinancialDependency {
        Money basicPersonalMax;
        Money disability;
    }

    /** Published s. 146(1.1) A and B figures for a preceding year before personal-tax reference tables exist. */
    public Optional<FinancialDependency> findFinancialDependency(Year precedingYear) {
        return Optional.ofNullable(financialDependency.get(precedingYear));
    }

    /** An alter ego or joint trust is one created after 1999 (s. 104(4)(a)(ii.1)). */
    public boolean createdInTime(LocalDate created) {
        return !created.isBefore(lifetimeBenefitTrustsFrom);
    }

    /** The day the estate's months as a graduated rate estate end (s. 248(1) "graduated rate estate" (a)). */
    public LocalDate lastDayAsGraduatedRateEstate(LocalDate death) {
        return death.plusMonths(graduatedRateEstateMonths);
    }

    /**
     * The day an estate's last fiscal period ends at the latest (s. 249(4.1)(a)(i)): its months as a graduated rate
     * estate's last, or the last day testamentary trusts had fiscal periods where the months ended before it.
     */
    public LocalDate lastFiscalPeriodEnds(LocalDate death) {
        LocalDate months = lastDayAsGraduatedRateEstate(death);
        return months.isBefore(testamentaryTrustFiscalPeriodsUntil) ? testamentaryTrustFiscalPeriodsUntil : months;
    }

    /** Whether a trust created on this day is covered: on or after s. 104(4)(b)(i)'s January 1. */
    public boolean covers(LocalDate trustCreated) {
        return !trustCreated.isBefore(trustsFrom.atDay(1));
    }

    /** An alter ego or joint trust's settlor had attained 65 years of age when it was created (s. 104(4)(a)(iv)). */
    public boolean settlorOldEnough(LocalDate settlorBorn, LocalDate created) {
        return !settlorBorn.plusYears(settlorAge).isAfter(created);
    }
}
