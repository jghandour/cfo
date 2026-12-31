package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_9;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormAmounts;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.ForAll;
import com.jagsits.financial.common.specification.property.Property;
import com.jagsits.financial.common.specification.property.Provide;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.personal.tax.specification.PersonalTaxRequestsEngine;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;

/**
 * Schedule 9's working lines on each generated household's federal return that claims gifts ({@code PersonalTaxComparisonTest}'s
 * households), line by line as the form works them: line 13 the gifts up to the first tier, line 19 taxable income over the top bracket's threshold, and lines 22, 20 and 21 their
 * amounts at the year's rates, read from its tables.
 */
class Schedule9FormLinesTest implements WithAssertions {

    private static final PersonalTaxCalculator CALCULATOR =
            SpecificationContextEngine.context().getBean(PersonalTaxCalculator.class);

    private static final PersonalTaxNormalizer NORMALIZER =
            SpecificationContextEngine.context().getBean(PersonalTaxNormalizer.class);

    private static final IndexedByYear<TaxTables.Federal> FEDERAL_TAX_TABLES = SpecificationContextEngine.context()
            .<IndexedByYear<TaxTables.Federal>>getBeanProvider(
                    org.springframework.core.ResolvableType.forClassWithGenerics(
                            IndexedByYear.class, TaxTables.Federal.class))
            .getObject();

    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<PersonalTaxRequest> requests() {
        return PersonalTaxRequestsEngine.requests();
    }

    @Property(tries = Tries.NORMAL, edgeCases = false)
    void linesAsTheFormWorksThem(@ForAll("requests") PersonalTaxRequest generated) {
        PersonalTaxRequest request;
        PersonalTaxResponse response;
        try {
            request = NORMALIZER.normalize(generated);
            response = CALCULATOR.calculate(request);
        } catch (InvalidRequestException refused) {
            return;
        }
        var prices = request.findPrices();
        var index = prices.isPresent()
                ? prices.get().index()
                : InflationIndex.of(request.getYear(), request.getInflationRate());
        var federal = FEDERAL_TAX_TABLES.forYear(request.getYear(), index);
        var donations = federal.getCredits().getDonations();
        var highIncomeRate = donations.getHighIncomeRate();
        assertThat(highIncomeRate).as("the federal top rate").isNotNull();
        response.people().values().forEach(person -> {
            var lines = new HashMap<String, Money>();
            FormAmounts.of(person.tax()).forEach(a -> lines.merge(a.form() + " " + a.line(), a.amount(), Money::plus));
            BiFunction<Form, String, Money> line = (form, l) -> lines.getOrDefault(form + " " + l, Money.ZERO);
            var s9 = (Function<String, Money>) l -> line.apply(T1_SCHEDULE_9, l);

            assertThat(s9.apply("13"))
                    .as("13")
                    .isEqualByComparingTo(s9.apply("34000").min(donations.getFirstTier()));
            if (!s9.apply("34000").isPositive()) {
                return;
            }
            assertThat(s9.apply("19"))
                    .as("19")
                    .isEqualByComparingTo(line.apply(T1, "26000")
                            .minus(federal.getBrackets().getLast().getFrom())
                            .atLeastZero());
            assertThat(s9.apply("22"))
                    .as("22")
                    .isEqualByComparingTo(s9.apply("13")
                            .times(federal.getCreditRate())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            assertThat(s9.apply("20"))
                    .as("20")
                    .isEqualByComparingTo(
                            s9.apply("F").times(highIncomeRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            assertThat(s9.apply("21"))
                    .as("21")
                    .isEqualByComparingTo(s9.apply("G")
                            .times(donations.getAboveFirstTierRate())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        });
    }
}
