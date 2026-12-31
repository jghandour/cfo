package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.Money.MC;
import static java.util.stream.Collectors.toUnmodifiableMap;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * Reg. 7308(3), (4): the table's rates, 1 / (formulaAge − age) below it; a qualifying fund (Reg. 7308(2)) starts at
 * qualifyingFirstTableAge (s. 7308(3)). The factors are those of firstYear and later years, and a year the Act adjusts
 * (s. 146.3(1.4): 2020's is 75%) pays its share of them.
 */
final class DefaultRrifMinimumRules implements RrifMinimumRules {

    private final NavigableMap<Integer, Rate> rates;
    private final Rate tableEndRate;
    private final int formulaAge;

    private final int qualifyingFirstTableAge;
    private final Year firstYear;
    private final Map<Year, Rate> adjustedYears;
    private final TablesUsed used;

    private DefaultRrifMinimumRules(Reference reference, TablesUsed used) {
        var byAge = new TreeMap<Integer, Rate>();
        reference.getRates().forEach((age, rate) -> byAge.put(Integer.parseInt(age), rate));
        this.rates = Collections.unmodifiableNavigableMap(byAge);
        this.tableEndRate = reference.getAge95AndOverRate();
        this.formulaAge = reference.getFormulaAge();
        this.qualifyingFirstTableAge = reference.getQualifyingFirstTableAge();
        this.firstYear = reference.getFirstYear();
        this.adjustedYears = reference.getAdjustedYears().entrySet().stream()
                .collect(toUnmodifiableMap(year -> Year.parse(year.getKey()), Map.Entry::getValue));
        this.used = used;
    }

    static DefaultRrifMinimumRules of(Undated<Reference> read) {
        return new DefaultRrifMinimumRules(read.file(), read.used());
    }

    @Override
    public Year firstYear() {
        return firstYear;
    }

    @Override
    public TablesUsed used() {
        return used;
    }

    @Override
    public Rate rate(int ageAtJanuary1, boolean qualifying) {
        if (ageAtJanuary1 < firstTableAge(qualifying)) {
            return Rate.of(BigDecimal.ONE.divide(BigDecimal.valueOf((long) formulaAge - ageAtJanuary1), MC));
        }
        return rates.getOrDefault(ageAtJanuary1, tableEndRate);
    }

    @Override
    public Money minimum(Year year, Money balance, int ageAtJanuary1, boolean qualifying) {
        WorkingMoney whole = ageAtJanuary1 < firstTableAge(qualifying)
                ? balance.dividedBy((long) formulaAge - ageAtJanuary1)
                : balance.times(rate(ageAtJanuary1, qualifying));
        Rate share = adjustedYears.get(year);
        return (share == null ? whole : whole.times(share)).toMoney(Precision.CENTS, RoundingMode.CEILING);
    }

    private int firstTableAge(boolean qualifying) {
        return qualifying ? Math.max(rates.firstKey(), qualifyingFirstTableAge) : rates.firstKey();
    }

    @Value
    @Builder
    static class Reference implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Map<String, Rate> rates;
        Rate age95AndOverRate;
        int formulaAge;
        int qualifyingFirstTableAge;
        Year firstYear;
        Map<String, Rate> adjustedYears;
    }
}
