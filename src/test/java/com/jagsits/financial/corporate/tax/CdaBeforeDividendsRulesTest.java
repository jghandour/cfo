package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * {@link CorporateTaxRules#cdaBeforeLastDividends}, given a year's dated days through one of them, gives the account
 * immediately before that day's dividends as the calculator's return lists it ({@code CorporateTax.cdaBeforeDividends},
 * the opening's before its first row) on every day before the tax year's end, over the corporate tax scenarios, the
 * subsidiaries wound up into it among them: the year-end rows (what the days don't date) are the return's alone. A corporation with dividends received (whose capital and separate parts
 * the return's Schedule 3 works out from the payers) is left out, and so is a request the calculator refuses.
 */
class CdaBeforeDividendsRulesTest implements WithAssertions {

    private static final Path SCENARIOS = Path.of("src/test/resources/scenarios/corporate-tax");

    private final CorporateTaxCalculator calculator = CorporateTaxTestUtils.calculator();
    private final CorporateTaxNormalizer normalizer = CorporateTaxTestUtils.normalizer();
    private final CorporateTaxRules rules = CorporateTaxTestUtils.rules();

    @TestFactory
    Stream<DynamicTest> theRulesListTheReturnsAccountOnTheDatedDays() throws IOException {
        var tests = new ArrayList<DynamicTest>();
        try (var dirs = Files.list(SCENARIOS)) {
            for (var dir : dirs.sorted().toList()) {
                var file = dir.resolve("request.json");
                if (!Files.exists(file) || dir.getFileName().toString().startsWith("invalid-")) {
                    continue;
                }
                var request = Json.mapper().readValue(Files.readString(file), CorporateTaxRequest.class);
                if (request.getCorporations().stream()
                                .allMatch(c -> c.getCapitalDividendAccountDays().isEmpty()
                                        && c.getLifeInsurance().isEmpty())
                        || request.getCorporations().stream()
                                .anyMatch(c -> c.findWindUp().isPresent())) {
                    continue;
                }
                tests.add(DynamicTest.dynamicTest(dir.getFileName().toString(), () -> check(request)));
            }
        }
        assertThat(tests).isNotEmpty();
        return tests.stream();
    }

    private void check(CorporateTaxRequest given) {
        var request = normalizer.normalize(given);
        var response = calculator.calculate(request);
        for (var c : request.getCorporations()) {
            if (!c.getDividendsReceived().isEmpty()) {
                continue;
            }
            var end = c.taxYear(request.getYear()).end();
            var dated = c.getCapitalDividendAccountDays().stream()
                    .filter(d -> d.getDate().isBefore(end))
                    .toList();
            var policies = c.getLifeInsurance().stream()
                    .filter(p -> p.getDate().isBefore(end))
                    .toList();
            var returned = new TreeMap<LocalDate, Money>();
            response.corporations().get(c.getId()).cdaBeforeDividends().stream()
                    .filter(d -> d.date().isBefore(end))
                    .forEach(d -> returned.put(d.date(), d.balance()));
            var woundUp = c.getReceivedOnWindingUp().stream()
                    .filter(w -> w.day().isBefore(end))
                    .toList();
            var days = new TreeSet<LocalDate>();
            dated.forEach(d -> days.add(d.getDate()));
            policies.forEach(p -> days.add(p.getDate()));
            woundUp.forEach(w -> days.add(w.day()));
            for (var day : days) {
                var through = rules.cdaBeforeLastDividends(
                        c.taxYear(request.getYear()),
                        request.getLawChanges(),
                        c.getOpening(),
                        CorporateTaxRules.CdaEvents.builder()
                                .days(dated.stream()
                                        .filter(d -> !d.getDate().isAfter(day))
                                        .toList())
                                .separateReceived(Collections.emptySortedMap())
                                .lifeInsurance(policies.stream()
                                        .filter(p -> !p.getDate().isAfter(day))
                                        .toList())
                                .woundUp(woundUp.stream()
                                        .filter(w -> !w.day().isAfter(day))
                                        .toList())
                                .build());
                assertThat(through)
                        .as(c.getId() + " " + day)
                        .isEqualTo(returned.getOrDefault(
                                day, c.getOpening().getNotionalAtStart().cda()));
            }
        }
    }
}
