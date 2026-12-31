package com.jagsits.financial.common.form;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * An amount on a line is taken as the form has it written, half up, and the amount moved recorded; one on no line at
 * the cent, the same way.
 */
class FormMoneyDeserializerTest implements WithAssertions {

    @Value
    @Jacksonized
    @Builder
    static class Request {
        @FormLine(form = Form.T1, line = "10100", name = "Employment income", precision = Precision.CENTS)
        Money cents;

        @FormLine(form = Form.T2, line = "300", name = "Net income", precision = Precision.DOLLARS)
        Money dollars;

        @FormLine(form = Form.T1, line = "10100", name = "Employment income", precision = Precision.CENTS)
        @FormLine(form = Form.T2, line = "300", name = "Net income", precision = Precision.DOLLARS)
        Money finer;

        @FormLineByJurisdiction(by = Jurisdiction.class, method = "deposit", precision = Precision.DOLLARS)
        Money byJurisdiction;

        Money unlined;
    }

    /** What each jurisdiction's rules would implement, naming their own line. */
    interface Jurisdiction {
        Money deposit();
    }

    /** A record nested in a request class, its component named as one of the class's lined fields. */
    @Value
    @Jacksonized
    @Builder
    static class Outer {
        @FormLine(form = Form.T2, line = "300", name = "Net income", precision = Precision.DOLLARS)
        Money dollars;

        Inner inner;

        record Inner(Money dollars) {}
    }

    /** The paths of amounts in a list, a map keyed by year and a polymorphic type's, its type given after them. */
    @Value
    @Jacksonized
    @Builder
    static class Nested {
        List<Typed> list;

        @FormLine(form = Form.T2_SCHEDULE_2, line = "280", name = "Donations", precision = Precision.DOLLARS)
        Map<Year, Money> byYear;

        List<Kind> kinds;
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes(@JsonSubTypes.Type(value = Kind.One.class, name = "ONE"))
    sealed interface Kind {
        record One(
                @FormLine(form = Form.T2, line = "300", name = "Net income", precision = Precision.DOLLARS)
                Money dollars)
                implements Kind {}
    }

    record Typed(
            @FormLine(form = Form.T2, line = "300", name = "Net income", precision = Precision.DOLLARS)
            Money dollars) {}

    private static String taken(String path, String typed, String taken) {
        return path + " " + typed + " -> " + taken;
    }

    private static List<String> summary(List<Warning> warnings) {
        return warnings.stream()
                .map(w -> taken(
                        w.path(),
                        requireNonNull(w.typed()).toPlainString(),
                        requireNonNull(w.taken()).toPlainString()))
                .toList();
    }

    private static Request read(String json, List<Warning> taken) {
        return AmountsTaken.recording(Json.mapper().readerFor(Request.class), taken)
                .readValue(json);
    }

    @Test
    void aCentsLineIsTakenAtTheCentHalfUp() {
        var taken = new ArrayList<Warning>();
        var request = read("{\"cents\": 1000.004, \"dollars\": 1}", taken);
        assertThat(request.getCents()).isEqualTo(Money.of("1000"));
        assertThat(summary(taken)).containsExactly(taken("cents", "1000.004", "1000"));
        assertThat(read("{\"cents\": 1000.005}", new ArrayList<>()).getCents()).isEqualTo(Money.of("1000.01"));
    }

    @Test
    void aDollarsLineIsTakenAtTheDollarHalfUp() {
        var taken = new ArrayList<Warning>();
        assertThat(read("{\"dollars\": 1234.49}", taken).getDollars()).isEqualTo(Money.of("1234"));
        assertThat(read("{\"dollars\": 1234.50}", taken).getDollars()).isEqualTo(Money.of("1235"));
        assertThat(summary(taken))
                .containsExactly(taken("dollars", "1234.49", "1234"), taken("dollars", "1234.5", "1235"));
    }

    @Test
    void aLineEachJurisdictionHasIsTakenAtThePrecisionTheyShare() {
        var taken = new ArrayList<Warning>();
        assertThat(read("{\"byJurisdiction\": 150.40}", taken).getByJurisdiction())
                .isEqualTo(Money.of("150"));
        assertThat(summary(taken)).containsExactly(taken("byJurisdiction", "150.4", "150"));
    }

    @Test
    void aNegativeHalfCentGoesAwayFromZero() {
        assertThat(read("{\"cents\": -0.005}", new ArrayList<>()).getCents()).isEqualTo(Money.of("-0.01"));
        assertThat(read("{\"dollars\": -0.5}", new ArrayList<>()).getDollars()).isEqualTo(Money.of("-1"));
    }

    @Test
    void aPropertyOnTwoLinesTakesTheFinerOfTheirs() {
        var taken = new ArrayList<Warning>();
        assertThat(read("{\"finer\": 10.123}", taken).getFiner()).isEqualTo(Money.of("10.12"));
        assertThat(taken).hasSize(1);
    }

    @Test
    void anAmountOnNoLineIsTakenAtTheCent() {
        var taken = new ArrayList<Warning>();
        assertThat(read("{\"unlined\": 3.14159}", taken).getUnlined()).isEqualTo(Money.of("3.14"));
        assertThat(summary(taken)).containsExactly(taken("unlined", "3.14159", "3.14"));
    }

    @Test
    void anAmountAlreadyAtItsPrecisionIsNotRecorded() {
        var taken = new ArrayList<Warning>();
        var request = read("{\"cents\": 12.30, \"dollars\": 12.0, \"finer\": 5}", taken);
        assertThat(request.getCents()).isEqualTo(Money.of("12.3"));
        assertThat(taken).isEmpty();
    }

    @Test
    void aRecordComponentsLineIsFound() {
        var taken = new ArrayList<Warning>();
        Typed typed = AmountsTaken.recording(Json.mapper().readerFor(Typed.class), taken)
                .readValue("{\"dollars\": 99.5}");
        assertThat(typed.dollars()).isEqualTo(Money.of(100));
        assertThat(summary(taken)).containsExactly(taken("dollars", "99.5", "100"));
    }

    @Test
    void aNestedRecordsComponentIsNotTakenForItsEnclosingClassField() {
        var taken = new ArrayList<Warning>();
        Outer outer = AmountsTaken.recording(Json.mapper().readerFor(Outer.class), taken)
                .readValue("{\"dollars\": 1.5, \"inner\": {\"dollars\": 1.5}}");
        assertThat(outer.getDollars()).isEqualTo(Money.of(2));
        assertThat(outer.getInner().dollars()).isEqualTo(Money.of("1.5"));
        assertThat(summary(taken)).containsExactly(taken("dollars", "1.5", "2"));
    }

    @Test
    void theAmountsPathIsWhereItStandsInTheRequest() {
        var taken = new ArrayList<Warning>();
        AmountsTaken.recording(Json.mapper().readerFor(Nested.class), taken)
                .readValue("{\"list\": [{\"dollars\": 1}, {\"dollars\": 2.5}],"
                        + " \"byYear\": {\"2025\": 3.5},"
                        + " \"kinds\": [{\"dollars\": 4.5, \"_type\": \"ONE\"}]}");
        assertThat(summary(taken))
                .containsExactly(
                        taken("list[1].dollars", "2.5", "3"),
                        taken("byYear.2025", "3.5", "4"),
                        taken("kinds[0].dollars", "4.5", "5"));
    }

    @Test
    void aBodyThatCantCarryTheAmountsTakenFails() {
        var taken = new ArrayList<Warning>();
        read("{\"cents\": 1.234}", taken);
        assertThat(AmountsTaken.withWarnings("a body", List.of())).isEqualTo("a body");
        assertThatIllegalStateException().isThrownBy(() -> AmountsTaken.withWarnings("a body", taken));
    }

    @Test
    void aReadThatRecordsNothingStillRounds() {
        assertThat(Json.mapper().readValue("{\"cents\": 1.234}", Request.class).getCents())
                .isEqualTo(Money.of("1.23"));
    }

    @Test
    void theWarningIsTypedWithThePathAndBothValues() {
        var taken = new ArrayList<Warning>();
        read("{\"cents\": 1.234}", taken);
        assertThat(taken).singleElement().satisfies(w -> {
            assertThat(w.code()).isEqualTo(AmountsTaken.CODE);
            assertThat(w.year()).isNull();
            assertThat(Json.mapper().writeValueAsString(w))
                    .contains("\"path\":\"cents\"", "\"typed\":1.234", "\"taken\":1.23");
        });
    }
}
