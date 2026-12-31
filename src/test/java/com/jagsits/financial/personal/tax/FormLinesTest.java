package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.*;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormAmount;
import com.jagsits.financial.common.form.FormAmounts;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.ForAll;
import com.jagsits.financial.common.specification.property.Property;
import com.jagsits.financial.common.specification.property.Provide;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.personal.tax.specification.PersonalTaxRequestsEngine;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;

/**
 * The form lines a person's tax puts on the T1 and ON428 add up as the forms add them, for each household the unified
 * comparison generates ({@code PersonalTaxComparisonTest}'s). Most of them aren't in the response (only the page's are),
 * so no scenario can reach them.
 */
class FormLinesTest implements WithAssertions {

    private static final List<String> FEDERAL_CREDITS = List.of(
            "30000", "30100", "30300", "30400", "30425", "30450", "30500", "30800", "31000", "31200", "31260", "31400",
            "31600", "31800", "32600", "33200", "31270", "31300", "32300", "32400");

    private static final Set<Form> ONCE = Set.of(T1, ON428, T691, T1_SCHEDULE_9);

    private static final PersonalTaxCalculator CALCULATOR =
            SpecificationContextEngine.context().getBean(PersonalTaxCalculator.class);

    private static final PersonalTaxNormalizer NORMALIZER =
            SpecificationContextEngine.context().getBean(PersonalTaxNormalizer.class);

    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<PersonalTaxRequest> requests() {
        return PersonalTaxRequestsEngine.requests();
    }

    @Property(tries = Tries.NORMAL, edgeCases = false)
    void linesAddUp(@ForAll("requests") PersonalTaxRequest generated) {
        PersonalTaxResponse response;
        try {
            response = CALCULATOR.calculate(NORMALIZER.normalize(generated));
        } catch (InvalidRequestException refused) {
            return;
        }
        response.people().values().forEach(person -> {
            // The separate return for rights or things has the forms' lines of its own, beside the return's.
            if (person.tax().findRightsOrThingsTax().isPresent()) {
                return;
            }
            var lines = lines(FormAmounts.of(person.tax()));
            var t1 = (Function<String, Money>) line -> lines.getOrDefault(key(T1, line), Money.ZERO);
            var on = (Function<String, Money>) line -> lines.getOrDefault(key(ON428, line), Money.ZERO);

            assertThat(t1.apply("26000"))
                    .as("taxable income")
                    .isEqualTo(t1.apply("23600")
                            .minus(t1.apply("25000"))
                            .minus(t1.apply("25200"))
                            .minus(t1.apply("25300"))
                            .minus(t1.apply("25600"))
                            .atLeastZero());
            assertThat(FEDERAL_CREDITS.stream().map(t1).collect(Money.summing()))
                    .as("33500")
                    .isEqualByComparingTo(t1.apply("33500"));
            assertThat(t1.apply("35000"))
                    .isEqualTo(t1.apply("33800").plus(t1.apply("34990")).plus(t1.apply("34900")));
            Money beforeSplit = t1.apply("42900").minus(t1.apply("40424"));
            if (beforeSplit.isPositive()) {
                assertThat(beforeSplit)
                        .as("42900, not floored")
                        .isEqualByComparingTo(t1.apply("76")
                                .minus(t1.apply("35000"))
                                .minus(t1.apply("40425"))
                                .minus(t1.apply("40427")));
            }
            assertThat(t1.apply("41700"))
                    .as("41700")
                    .isEqualByComparingTo(t1.apply("42900")
                            .minus(t1.apply("40500"))
                            .plus(lines.getOrDefault(key(T691, "Part 5 line 11"), Money.ZERO)));
            assertThat(t1.apply("42000"))
                    .as("42000, lines 139 to 141")
                    .isEqualByComparingTo(
                            t1.apply("41700").plus(t1.apply("41500")).plus(t1.apply("41800")));
            assertThat(t1.apply("43500"))
                    .as("43500")
                    .isEqualByComparingTo(t1.apply("42000")
                            .plus(t1.apply("42100"))
                            .plus(t1.apply("42200"))
                            .plus(t1.apply("42800")));
            assertThat(on.apply("61500")).isEqualTo(on.apply("58840").plus(on.apply("58969")));
            var t691 = (Function<String, Money>) line -> lines.getOrDefault(key(T691, line), Money.ZERO);
            assertThat(t691.apply("Part 1 line 103"))
                    .as("T691 line 103")
                    .isEqualByComparingTo(t691.apply("Part 1 line 97")
                            .minus(t691.apply("Part 1 line 98"))
                            .minus(t691.apply("Part 1 line 99"))
                            .atLeastZero());
            assertThat(t691.apply("Part 2 line 7")).isEqualTo(t1.apply("42900"));
            var s9 = (Function<String, Money>) line -> lines.getOrDefault(key(T1_SCHEDULE_9, line), Money.ZERO);
            assertThat(s9.apply("13").plus(s9.apply("14")))
                    .as("Schedule 9 line 12, the gifts claimed")
                    .isEqualByComparingTo(s9.apply("34000"));
            assertThat(s9.apply("F"))
                    .as("Schedule 9 F")
                    .isEqualByComparingTo(s9.apply("14").min(s9.apply("19")));
            assertThat(s9.apply("G"))
                    .as("Schedule 9 G")
                    .isEqualByComparingTo(s9.apply("14").minus(s9.apply("F")));
            assertThat(s9.apply("22").plus(s9.apply("20")).plus(s9.apply("21")))
                    .as("Schedule 9 line 23")
                    .isEqualByComparingTo(t1.apply("34900"));
            assertThat(on.apply("90")).isEqualTo(on.apply("88").plus(on.apply("89")));
            assertThat(t1.apply("42800")).isEqualTo(on.apply("90"));
        });
    }

    /**
     * Each line once: credit amounts, on both forms, give only the lines of the form they're on ({@code OnForm}); a
     * slip's lines once for each slip.
     */
    private Map<String, Money> lines(List<FormAmount> amounts) {
        var lines = new HashMap<String, Money>();
        amounts.forEach(a -> {
            if (!ONCE.contains(a.form())) {
                lines.merge(key(a.form(), a.line()), a.amount(), Money::plus);
            } else {
                assertThat(lines.put(key(a.form(), a.line()), a.amount()))
                        .as("%s line %s once", a.form(), a.line())
                        .isNull();
            }
        });
        return lines;
    }

    private static String key(Form form, String line) {
        return form + " " + line;
    }
}
