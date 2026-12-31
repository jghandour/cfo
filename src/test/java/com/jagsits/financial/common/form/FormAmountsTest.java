package com.jagsits.financial.common.form;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class FormAmountsTest implements WithAssertions {

    private record Holder(
            @FormLine(form = Form.T1, line = "15000", name = "Total income", precision = Precision.DOLLARS)
            Money dollarsLine,

            @FormLine(form = Form.T1, line = "23600", name = "Net income", precision = Precision.CENTS)
            Money centsLine,

            Rate rate,
            List<Money> list,
            Map<String, Rate> rates) {}

    private record ContainerHolder(
            @FormLine(form = Form.T2_SCHEDULE_2, line = "280", name = "Donations", precision = Precision.DOLLARS)
            List<Money> dollarList,

            @FormLine(form = Form.T2, line = "311", name = "Charitable donations", precision = Precision.DOLLARS)
            Map<String, Money> dollarMap,

            @FormLine(form = Form.T1, line = "32300", name = "Tuition", precision = Precision.CENTS)
            Map<String, Map<String, Money>> nestedCentsMap,

            List<Money> unannotatedList,
            Map<String, Money> unannotatedMap) {}

    @Test
    void handlesTransientCyclicFieldsLikeRateComplementWithoutOverflow() {
        Rate zero = Rate.ZERO;
        assertThat(zero.complement()).isEqualTo(Rate.ONE);
        assertThat(Rate.ONE.complement()).isEqualTo(Rate.ZERO);
        var clean = new Holder(
                Money.of(1_000),
                Money.of(new BigDecimal("500.25")),
                zero,
                List.of(Money.of(new BigDecimal("10.50"))),
                Map.of("a", Rate.ONE));

        assertThat(FormAmounts.offPrecision(clean)).isEmpty();
    }

    @Test
    void reportsOffPrecisionDollarFormLine() {
        var dirty = new Holder(
                Money.of(new BigDecimal("1000.01")),
                Money.of(new BigDecimal("500.25")),
                Rate.of(new BigDecimal("0.15")),
                List.of(),
                Map.of());

        assertThat(FormAmounts.offPrecision(dirty))
                .containsExactly(FormAmount.builder()
                        .form(Form.T1)
                        .line("15000")
                        .precision(Precision.DOLLARS)
                        .amount(Money.of(new BigDecimal("1000.01")))
                        .build());
    }

    @Test
    void emitsFormAmountsForAnnotatedCollectionsAndMapsOfMoney() {
        var map = new LinkedHashMap<String, Money>();
        map.put("2025", Money.of(300));
        map.put("2026", Money.of(new BigDecimal("400.50")));
        var holder = new ContainerHolder(
                List.of(Money.of(100), Money.of(new BigDecimal("200.25"))),
                map,
                Map.of("p1", Map.of("2026", Money.of(new BigDecimal("50.75")))),
                List.of(Money.of(new BigDecimal("9.99"))),
                Map.of("x", Money.of(new BigDecimal("8.88"))));

        assertThat(FormAmounts.of(holder))
                .containsExactly(
                        FormAmount.builder()
                                .form(Form.T2_SCHEDULE_2)
                                .line("280")
                                .precision(Precision.DOLLARS)
                                .amount(Money.of(100))
                                .build(),
                        FormAmount.builder()
                                .form(Form.T2_SCHEDULE_2)
                                .line("280")
                                .precision(Precision.DOLLARS)
                                .amount(Money.of(new BigDecimal("200.25")))
                                .build(),
                        FormAmount.builder()
                                .form(Form.T2)
                                .line("311")
                                .precision(Precision.DOLLARS)
                                .amount(Money.of(300))
                                .build(),
                        FormAmount.builder()
                                .form(Form.T2)
                                .line("311")
                                .precision(Precision.DOLLARS)
                                .amount(Money.of(new BigDecimal("400.50")))
                                .build(),
                        FormAmount.builder()
                                .form(Form.T1)
                                .line("32300")
                                .precision(Precision.CENTS)
                                .amount(Money.of(new BigDecimal("50.75")))
                                .build());

        assertThat(FormAmounts.offPrecision(holder))
                .containsExactly(
                        FormAmount.builder()
                                .form(Form.T2_SCHEDULE_2)
                                .line("280")
                                .precision(Precision.DOLLARS)
                                .amount(Money.of(new BigDecimal("200.25")))
                                .build(),
                        FormAmount.builder()
                                .form(Form.T2)
                                .line("311")
                                .precision(Precision.DOLLARS)
                                .amount(Money.of(new BigDecimal("400.50")))
                                .build());
    }
}
