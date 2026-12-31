package com.jagsits.financial.estate;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.testing.FormPrecision;
import com.jagsits.financial.estate.PropertyAtDeath.Disposition;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.IncomeFrom;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.PropertyAtDeathRequest;
import java.io.IOException;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The lines the property at death response gives add up as the forms add them, for each of the calculator's valid
 * scenarios: deemed proceeds and cost base to Schedule 3, CCA classes' recaptures and terminal losses to T776 and T2125,
 * T4RSP and T4RIF slips to the deceased's final return, and what passes to the surviving spouse and financially
 * dependent children or grandchildren.
 */
class PropertyAtDeathFormLinesTest implements WithAssertions {

    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios/property-at-death");

    static Stream<String> scenarios() throws IOException {
        try (var dirs = Files.list(SCENARIOS)) {
            return dirs
                    .map(dir -> dir.getFileName().toString())
                    .filter(name -> !name.startsWith("invalid-"))
                    .sorted()
                    .toList()
                    .stream();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("scenarios")
    void linesAddUp(String name) {
        var request = Json.mapper()
                .readValue(SCENARIOS.resolve(name).resolve("request.json").toFile(), PropertyAtDeathRequest.class);
        var normalized = PropertyAtDeathTestUtils.NORMALIZER.normalize(request);
        assertThat(FormPrecision.offPrecision(normalized)).isEmpty();
        var response = PropertyAtDeathTestUtils.CALCULATOR.calculate(normalized);
        assertThat(FormPrecision.offPrecision(response)).isEmpty();

        Money capitalGains = Money.sum(
                response.properties().stream().map(Disposition::capitalGain).toList());
        assertThat(response.finalReturn().totalCapitalGains()).isEqualByComparingTo(capitalGains);
        assertThat(response.finalReturn().taxableCapitalGains())
                .isEqualByComparingTo(
                        capitalGains.dividedBy(2).atLeastZero().toMoney(Precision.CENTS, RoundingMode.HALF_UP));

        response.depreciableClasses()
                .values()
                .forEach(cca -> assertThat(cca.recapturedCapitalCostAllowance().minus(cca.terminalLoss()))
                        .isEqualByComparingTo(
                                cca.undepreciatedCapitalCostAfter().negate()));
        assertThat(response.finalReturn().rentalIncome())
                .isEqualByComparingTo(netCcaIncome(response, IncomeFrom.RENTAL));
        assertThat(response.finalReturn().businessIncome())
                .isEqualByComparingTo(netCcaIncome(response, IncomeFrom.BUSINESS));
        assertThat(response.finalReturn().professionalIncome())
                .isEqualByComparingTo(netCcaIncome(response, IncomeFrom.PROFESSION));
        assertThat(response.finalReturn().commissionIncome())
                .isEqualByComparingTo(netCcaIncome(response, IncomeFrom.COMMISSION));

        Money rrspDeemed = Money.sum(response.properties().stream()
                .map(Disposition::rrspDeemedReceived)
                .toList());
        Money refunds = Money.sum(response.properties().stream()
                .map(Disposition::refundOfPremiums)
                .toList());
        assertThat(response.finalReturn().rrspIncome()).isEqualByComparingTo(rrspDeemed.minus(refunds));

        Money rrifDeemed = Money.sum(response.properties().stream()
                .map(Disposition::rrifDeemedReceived)
                .toList());
        Money designated = Money.sum(response.properties().stream()
                .map(Disposition::designatedBenefit)
                .toList());
        assertThat(response.finalReturn().otherIncome()).isEqualByComparingTo(rrifDeemed.minus(designated));

        Money spouseAndChildRefunds = response.spouse()
                .rrspIncome()
                .plus(Money.sum(response.childrenOrGrandchildren().values().stream()
                        .map(PropertyAtDeath.Income::rrspIncome)
                        .toList()));
        assertThat(spouseAndChildRefunds).isEqualByComparingTo(refunds);

        Money spouseAndChildDesignated = response.spouse()
                .pensionIncome()
                .plus(Money.sum(response.childrenOrGrandchildren().values().stream()
                        .map(PropertyAtDeath.Income::otherIncome)
                        .toList()));
        assertThat(spouseAndChildDesignated).isEqualByComparingTo(designated);

        assertThat(response.spouse().rrspDeduction().plus(response.spouse().otherDeductions()))
                .isLessThanOrEqualTo(
                        response.spouse().rrspIncome().plus(response.spouse().pensionIncome()));
        response.childrenOrGrandchildren()
                .forEach((id, child) -> assertThat(child.rrspDeduction().plus(child.otherDeductions()))
                        .as("child %s deductions", id)
                        .isLessThanOrEqualTo(child.rrspIncome().plus(child.otherIncome())));
    }

    private static Money netCcaIncome(PropertyAtDeath response, IncomeFrom source) {
        return Money.sum(response.depreciableClasses().values().stream()
                .filter(c -> c.incomeFrom() == source)
                .map(c -> c.recapturedCapitalCostAllowance().minus(c.terminalLoss()))
                .toList());
    }
}
