package com.jagsits.financial.personal.registered;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.Amounts;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.Indexable;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.Indexing;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.common.reference.Unrounded;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import tools.jackson.databind.JsonNode;

final class DefaultRespRules implements RespRules {

    static final String FILE = "registered/resp.json";

    private final TablesUsed tables;
    private final Rules rules;
    private final IndexedByYear<IndexedYear> byYear;

    private DefaultRespRules(Undated<Reference> read) {
        this.tables = read.used();
        this.rules = requireNonNull(read.file().getRules());
        var years = new TreeMap<Year, IndexedYear>();
        read.file()
                .getThresholdsByYear()
                .forEach((y, t) -> years.put(
                        y,
                        IndexedYear.builder()
                                .amounts(t)
                                .indexing(rules.getIndexing())
                                .build()));
        this.byYear = IndexedByYear.of(IndexedByYear.requireRoundsToPublished(FILE, ByYear.of(years)));
    }

    static DefaultRespRules of(Undated<Reference> read) {
        return new DefaultRespRules(read);
    }

    @Override
    public NavigableSet<Year> publishedYears() {
        return new TreeSet<>(byYear.published().years())
                .tailSet(firstStoredThresholds().plusYears(1), true);
    }

    @Override
    public Year firstStoredThresholds() {
        return new TreeSet<>(byYear.published().years()).first();
    }

    @Override
    public Money lifetimeContributionLimit() {
        return rules.getLifetimeContributionLimit();
    }

    @Override
    public Rate basicCesgRate() {
        return rules.getBasicCesgRate();
    }

    @Override
    public Money annualBasicCesgRoom() {
        return rules.getAnnualBasicCesgRoom();
    }

    @Override
    public Money annualBasicCesgMax() {
        return rules.getAnnualBasicCesgMax();
    }

    @Override
    public Money lifetimeCesgMax() {
        return rules.getLifetimeCesgMax();
    }

    @Override
    public int cesgMaxAgeAtPrevYearEnd() {
        return rules.getCesgMaxAgeAtPrevYearEnd();
    }

    @Override
    public List<Integer> age16And17Ages() {
        return rules.getAge16And17Ages();
    }

    @Override
    public Money age16And17MinCumulative() {
        return rules.getAge16And17MinCumulative();
    }

    @Override
    public Money age16And17MinAnnual() {
        return rules.getAge16And17MinAnnual();
    }

    @Override
    public int age16And17MinYears() {
        return rules.getAge16And17MinYears();
    }

    @Override
    public Rate additionalCesgTier1Rate() {
        return rules.getAdditionalCesgTier1Rate();
    }

    @Override
    public Money additionalCesgTier1Max() {
        return rules.getAdditionalCesgTier1Max();
    }

    @Override
    public Rate additionalCesgTier2Rate() {
        return rules.getAdditionalCesgTier2Rate();
    }

    @Override
    public Money additionalCesgTier2Max() {
        return rules.getAdditionalCesgTier2Max();
    }

    @Override
    public Money clbFirstYearAmount() {
        return rules.getClbFirstYearAmount();
    }

    @Override
    public Money clbSubsequentYearAmount() {
        return rules.getClbSubsequentYearAmount();
    }

    @Override
    public Money clbLifetimeMax() {
        return rules.getClbLifetimeMax();
    }

    @Override
    public int clbMaxAgeAtBenefitYearStart() {
        return rules.getClbMaxAgeAtBenefitYearStart();
    }

    @Override
    public int clbMaxApplicationAge() {
        return rules.getClbMaxApplicationAge();
    }

    @Override
    public Year clbFirstEligibleBirthYear() {
        return rules.getClbFirstEligibleBirthYear();
    }

    @Override
    public Money clbAdminFee() {
        return rules.getClbAdminFee();
    }

    @Override
    public Money eapTwelveMonthLimit(LocalDate day) {
        return eapLimits(day).getTwelveMonthLimit();
    }

    @Override
    public Money eapThirteenWeekLimit(LocalDate day) {
        return eapLimits(day).getThirteenWeekLimit();
    }

    /** The limits in force on the day: the last from that day or before, the first before any year a request takes. */
    private EapLimits eapLimits(LocalDate day) {
        EapLimits found = rules.getEapLimits().getFirst();
        for (var limits : rules.getEapLimits()) {
            if (!limits.getFrom().isAfter(day)) {
                found = limits;
            }
        }
        return found;
    }

    @Override
    public int eapSpecifiedProgramMinAge() {
        return rules.getEapSpecifiedProgramMinAge();
    }

    @Override
    public Rate overContributionTaxPerMonthRate() {
        return rules.getOverContributionTaxPerMonthRate();
    }

    @Override
    public Money noGrantRepaymentExcessCap() {
        return rules.getNoGrantRepaymentExcessCap();
    }

    @Override
    public Rate aipAdditionalTaxRate() {
        return rules.getAipAdditionalTaxRate();
    }

    @Override
    public Money aipRrspRolloverLifetimeMax() {
        return rules.getAipRrspRolloverLifetimeMax();
    }

    @Override
    public int aipYearsAfterOpening() {
        return rules.getAipYearsAfterOpening();
    }

    @Override
    public int aipMinAge() {
        return rules.getAipMinAge();
    }

    @Override
    public int contributionPeriodYears(boolean specifiedPlan) {
        return specifiedPlan ? rules.getSpecifiedPlanContributionPeriodYears() : rules.getContributionPeriodYears();
    }

    @Override
    public int terminationYears(boolean specifiedPlan) {
        return specifiedPlan ? rules.getSpecifiedPlanTerminationYears() : rules.getTerminationYears();
    }

    @Override
    public Money firstThreshold(Year year, InflationIndex prices) {
        return byYear.forYear(year, prices).amounts().getFirstThreshold();
    }

    @Override
    public Money secondThreshold(Year year, InflationIndex prices) {
        return byYear.forYear(year, prices).amounts().getSecondThreshold();
    }

    @Override
    public ClbFormula clbFormula(Year year, InflationIndex prices) {
        var amounts = byYear.forYear(year, prices).amounts().getClbFormula();
        return ClbFormula.builder()
                .b(amounts.getB())
                .c(amounts.getC())
                .d(amounts.getD())
                .bDivisor(rules.getClbFormula().getBDivisor())
                .y(rules.getClbFormula().getY())
                .build();
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tables;
    }

    @Builder(toBuilder = true)
    private record IndexedYear(YearAmounts amounts, Indexing indexing) implements Indexable<IndexedYear> {
        IndexedYear {
            requireNonNull(amounts);
            requireNonNull(indexing);
        }

        @Override
        public IndexedYear indexed(Factor factor) {
            return amounts.getUnrounded().indexed(this::map, indexing, factor);
        }

        @Override
        public Factor yearlyFactor(Factor ratio) {
            return indexing.yearlyFactor(ratio);
        }

        private IndexedYear map(Amounts values) {
            var clb = values.in("clbFormula");
            var clbFormula = amounts.getClbFormula();
            return toBuilder()
                    .amounts(amounts.withFirstThreshold(values.at("firstThreshold", amounts.getFirstThreshold()))
                            .withSecondThreshold(values.at("secondThreshold", amounts.getSecondThreshold()))
                            .withClbFormula(ClbAmounts.builder()
                                    .b(clb.at("b", clbFormula.getB()))
                                    .c(clb.at("c", clbFormula.getC()))
                                    .d(clb.at("d", clbFormula.getD()))
                                    .build()))
                    .build();
        }
    }

    @Value
    @Builder(toBuilder = true)
    @SuppressWarnings("ClassCanBeRecord")
    static class Reference implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Rules rules;
        Map<Year, YearAmounts> thresholdsByYear;
    }

    /**
     * A year's amounts that ITA s. 117.1 adjusts: the first and second thresholds (s. 117(2)(a), (b)) and CESA s.
     * 6(2.1)'s B, C and D (s. 6(2.2)), each from the year before's before rounding, rounded to the dollar (s. 117.1(3)).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @SuppressWarnings("ClassCanBeRecord")
    static class YearAmounts {
        Money firstThreshold;
        Money secondThreshold;
        ClbAmounts clbFormula;
        Unrounded unrounded;
    }

    /** CESA s. 6(2.1)'s B, C and D for a year. */
    @Value
    @Builder(toBuilder = true)
    @SuppressWarnings("ClassCanBeRecord")
    static class ClbAmounts {
        Money b;
        Money c;
        Money d;
    }

    /**
     * ITA s. 146.1(2)(g.1)(ii)(A)(II) and (B)'s figures from a day on, as the amending acts' application rules have them
     * apply, in order.
     */
    @Value
    @Builder(toBuilder = true)
    @SuppressWarnings("ClassCanBeRecord")
    static class EapLimits {
        LocalDate from;
        Money twelveMonthLimit;
        Money thirteenWeekLimit;
    }

    /** CESA s. 6(2.1)'s figures the Act doesn't adjust: A's 0.122 and Y's 0.333. */
    @Value
    @Builder(toBuilder = true)
    @SuppressWarnings("ClassCanBeRecord")
    static class ClbRates {
        Rate bDivisor;
        Rate y;
    }

    @Value
    @Builder(toBuilder = true)
    @SuppressWarnings("ClassCanBeRecord")
    static class Rules {
        Money lifetimeContributionLimit;
        Rate basicCesgRate;
        Money annualBasicCesgRoom;
        Money annualBasicCesgMax;
        Money lifetimeCesgMax;
        int cesgMaxAgeAtPrevYearEnd;
        List<Integer> age16And17Ages;
        Money age16And17MinCumulative;
        Money age16And17MinAnnual;
        int age16And17MinYears;
        Rate additionalCesgTier1Rate;
        Money additionalCesgTier1Max;
        Rate additionalCesgTier2Rate;
        Money additionalCesgTier2Max;
        Money clbFirstYearAmount;
        Money clbSubsequentYearAmount;
        Money clbLifetimeMax;
        int clbMaxAgeAtBenefitYearStart;
        int clbMaxApplicationAge;
        Year clbFirstEligibleBirthYear;
        Money clbAdminFee;
        List<EapLimits> eapLimits;
        int eapSpecifiedProgramMinAge;
        Rate overContributionTaxPerMonthRate;
        Money noGrantRepaymentExcessCap;
        Rate aipAdditionalTaxRate;
        Money aipRrspRolloverLifetimeMax;
        int aipYearsAfterOpening;
        int aipMinAge;
        int contributionPeriodYears;
        int terminationYears;
        int specifiedPlanContributionPeriodYears;
        int specifiedPlanTerminationYears;
        ClbRates clbFormula;
        Indexing indexing;
    }
}
