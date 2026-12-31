package com.jagsits.financial.planning.household.income;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import java.time.Year;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A salary's province of employment, which no scenario shows while Ontario is the only province: one a plan
 * corporation pays works where the corporation is, one from outside where its earner lives (none), and one that names
 * its own keeps it.
 */
class DefaultIncomeNormalizerTest implements WithAssertions {

    private static final Map<CorporationId, Province> PAYERS = Map.of(CorporationId.of("opco"), Province.ON);

    private final IncomeNormalizer normalizer = new DefaultIncomeNormalizer();

    private static Income salary(String fields) {
        return Json.mapper().readValue("""
                {"_type": "SALARY", "id": "salary", "personId": "alex", "amount": {"_type": "FIXED", "value": 60000}%s}""".formatted(fields), Income.class);
    }

    private Income normalized(Income income) {
        return normalizer.normalize(income, Year.of(2026), AccountId.of("chequing"), PAYERS, false);
    }

    @Test
    void aPlanCorporationsSalaryWorksWhereTheCorporationIs() {
        assertThat(normalized(salary(", \"payerId\": \"opco\"")).findProvinceOfEmployment())
                .contains(Province.ON);
    }

    @Test
    void anOutsideSalaryWorksWhereItsEarnerLives() {
        assertThat(normalized(salary("")).findProvinceOfEmployment()).isEmpty();
    }

    @Test
    void aSalaryNamingItsProvinceKeepsIt() {
        assertThat(normalized(salary(", \"provinceOfEmployment\": \"ON\"")).findProvinceOfEmployment())
                .contains(Province.ON);
    }
}
