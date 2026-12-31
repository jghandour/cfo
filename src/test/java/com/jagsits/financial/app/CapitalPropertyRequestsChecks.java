package com.jagsits.financial.app;

import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.T2Schedule6Parts;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.projector.FiledSchedule6;
import com.jagsits.financial.planning.projection.ProjectionEngine;
import com.jagsits.financial.planning.projection.ProjectionEngine.ProjectionResponse;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.JsonNode;

/**
 * A corporation's T2 files the capital property calculator's Schedule 6: the year's T2 request as the run kept it
 * (ProjectionEngine.calculatorRequestsOfEachYear) takes the capital property response its year's row records
 * (CorporateYear.schedule6Filed, the filed run's), its parts A, C and D with the rows booked beside them (its closing
 * subsidiaries' shares, its distributions, the rest of its gains, and s. 38(a.1) gifted securities gains on Part 4 and
 * line 895), each written in dollars; the return's line 890, Q, R and line 113 follow from them less line 895.
 */
final class CapitalPropertyRequestsChecks implements WithAssertions {

    record Asked(CapitalPropertyRequest request, CapitalPropertyResponse response) {}

    @NullMarked
    @TestConfiguration(proxyBeanMethods = false)
    static class Recording {

        @Bean
        static BeanPostProcessor recordingCapitalProperty() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (!(bean instanceof CapitalPropertyCalculator)) {
                        return bean;
                    }
                    return Proxy.newProxyInstance(
                            bean.getClass().getClassLoader(),
                            new Class<?>[] {CapitalPropertyCalculator.class},
                            (_, m, args) -> {
                                try {
                                    var result = m.invoke(bean, args);
                                    if (m.getName().equals("calculate")) {
                                        RecordedCalls.add(new Asked(
                                                (CapitalPropertyRequest) args[0], (CapitalPropertyResponse) result));
                                    }
                                    return result;
                                } catch (InvocationTargetException e) {
                                    throw e.getCause();
                                }
                            });
                }
            };
        }
    }

    void eachT2FilesTheCalculatorsSchedule6(PlanCase plan) {
        var projected = plan.projection();
        if (projected.years().stream().anyMatch(y -> !y.corporations().isEmpty())) {
            eachT2FilesTheCalculatorsSchedule6(projected, plan.calculatorRequestsOfEachYear());
            var planned = plan.request().getCorporations().stream()
                    .collect(Collectors.toMap(Corporation::getId, Corporation::findTaxYearEnd));
            var yearEnds = new ArrayList<String>();
            for (var asked : plan.recorded(Asked.class)) {
                for (var c : asked.request().getCorporations()) {
                    var expected = planned.get(c.getId());
                    if (expected != null && !c.findTaxYearEnd().equals(expected)) {
                        yearEnds.add(c.getId() + ": asked taxYearEnd " + c.findTaxYearEnd() + ", plan " + expected);
                    }
                }
            }
            assertThat(yearEnds).isEmpty();
        }
    }

    void eachT2FilesTheCalculatorsSchedule6(
            ProjectionResponse projected, Map<Year, ProjectionEngine.CalculatorRequests> eachYear) {
        var differences = new ArrayList<String>();
        for (var year : projected.years()) {
            year.corporations().forEach((corporation, both) -> {
                var nominal = both.nominal();
                var earlier = nominal.earlierYear();
                var firstRow = earlier != null ? earlier : nominal;
                var where = corporation + " " + year.year() + ": ";
                var requests = eachYear.get(year.year());
                var firstRequest = Optional.ofNullable(requests).map(ProjectionEngine.CalculatorRequests::corporateTax);
                var t2 = firstRequest.flatMap(request -> request.getCorporations().stream()
                        .filter(c -> c.getId().equals(corporation))
                        .findFirst());
                var filed = firstRow.findSchedule6Filed();
                if (t2.isEmpty() || filed.isEmpty()) {
                    differences.add(where + "no T2 request or no Schedule 6 recorded for its row");
                    return;
                }
                differences.addAll(filesIt(where, firstRequest.get(), t2.get(), filed.get(), firstRow.tax()));
                if (earlier != null) {
                    var secondMatch = Optional.ofNullable(requests)
                            .map(ProjectionEngine.CalculatorRequests::secondYearCorporateTax)
                            .stream()
                            .flatMap(List::stream)
                            .flatMap(request -> request.getCorporations().stream()
                                    .filter(c -> c.getId().equals(corporation)
                                            && c.findTaxYearEnd().equals(Optional.of(nominal.taxYearEnd())))
                                    .map(c -> Map.entry(request, c)))
                            .findFirst();
                    var secondFiled = nominal.findSchedule6Filed();
                    if (secondMatch.isEmpty() || secondFiled.isEmpty()) {
                        differences.add(where + "no second-year T2 request or no Schedule 6 recorded for its row");
                    } else {
                        differences.addAll(filesIt(
                                where + "second year ",
                                secondMatch.get().getKey(),
                                secondMatch.get().getValue(),
                                secondFiled.get(),
                                nominal.tax()));
                    }
                }
            });
        }
        assertThat(differences).isEmpty();
    }

    /**
     * The T2 request's parts are capital property's lines with the rows booked beside them written in dollars, and its
     * capital gains at the cent the calculator's with the rows; the return's parts are the request's, line 890 their
     * total (where the calculator books no wind-up rows of its own), Q its loss and R line 113.
     */
    private static List<String> filesIt(
            String where, CorporateTaxRequest request, CorporateTaxYear t2, FiledSchedule6 filed, CorporateTax tax) {
        var differences = new ArrayList<String>();
        var capitalProperty = filed.findCapitalProperty();
        Money giftedLine895 =
                t2.getInvestmentIncome().getGiftedSecuritiesCapitalGains().roundedToDollar();
        var expected = T2Schedule6Parts.builder()
                .shares(capitalProperty
                        .map(CapitalPropertyResponse.Schedule6::sharesGainOrLoss)
                        .orElse(Money.ZERO)
                        .plus(written(filed, FiledSchedule6.Part.SHARES)))
                .realEstate(written(filed, FiledSchedule6.Part.REAL_ESTATE))
                .bonds(capitalProperty
                        .map(CapitalPropertyResponse.Schedule6::bondsGainOrLoss)
                        .orElse(Money.ZERO))
                .otherProperties(capitalProperty
                        .map(CapitalPropertyResponse.Schedule6::otherGainOrLoss)
                        .orElse(Money.ZERO)
                        .plus(written(filed, FiledSchedule6.Part.OTHER_PROPERTIES)))
                .build();
        var parts = t2.getInvestmentIncome().findSchedule6();
        // When a closing payer winds up in the same request, WindingUp adds this holder's share gains onto Schedule 6
        // Part 1 (checked on the return below) rather than taking them on the holder's input investmentIncome.
        boolean windUpHolderInRequest = hasClosingPayerInRequest(request, t2.getId());
        if (windUpHolderInRequest) {
            if (parts.isEmpty()
                    || parts.get().getRealEstate().compareTo(expected.getRealEstate()) != 0
                    || parts.get().getBonds().compareTo(expected.getBonds()) != 0
                    || parts.get().getOtherProperties().compareTo(expected.getOtherProperties()) != 0) {
                differences.add(
                        where + "its T2's Schedule 6 " + parts + ", capital property's with the rows " + expected);
            }
        } else {
            if (!parts.equals(Optional.of(expected))) {
                differences.add(
                        where + "its T2's Schedule 6 " + parts + ", capital property's with the rows " + expected);
            }
            Money gains = capitalProperty
                    .map(CapitalPropertyResponse.Schedule6::capitalGainsOrLosses)
                    .orElse(Money.ZERO)
                    .plus(filed.rows().stream().map(FiledSchedule6.Row::amount).collect(Money.summing()));
            if (t2.getInvestmentIncome().getCapitalGains().compareTo(gains) != 0) {
                differences.add(where + "its T2's capital gains "
                        + t2.getInvestmentIncome().getCapitalGains() + ", capital property's with the rows " + gains);
            }
        }
        var lines = tax.schedule6();
        // The calculator's own s. 55(2) gain is among the other properties (SafeIncome), in dollars.
        var safeIncomeGain = tax.safeIncomeCapitalGain();
        Money expectedOther = expected.getOtherProperties()
                .plus(giftedLine895)
                .plus(safeIncomeGain == null ? Money.ZERO : safeIncomeGain.roundedToDollar());
        if (lines.shares().compareTo(expected.getShares()) != 0
                || lines.realEstate().compareTo(expected.getRealEstate()) != 0
                || lines.bonds().compareTo(expected.getBonds()) != 0
                || lines.otherProperties().compareTo(expectedOther) != 0
                || lines.giftedSecuritiesCapitalGains().compareTo(giftedLine895) != 0) {
            differences.add(where + "its return's parts " + lines + ", asked " + expected);
        }
        boolean ownRows =
                t2.findWindUp().isPresent() || !t2.getSubsidiaryDistributions().isEmpty();
        Money line890 = lines.capitalGainsOrLosses();
        Money total = expected.getShares()
                .plus(expected.getRealEstate())
                .plus(expected.getBonds())
                .plus(expectedOther)
                .plus(lines.capitalGainsDividends());
        if (!ownRows && line890.compareTo(total) != 0) {
            differences.add(where + "line 890 " + line890 + ", its parts " + total);
        }
        Money taxablePool = line890.minus(lines.giftedSecuritiesCapitalGains());
        Money line113 = tax.schedule1().taxableCapitalGains();
        if (lines.totalCapitalLosses().compareTo(taxablePool.negate().atLeastZero()) != 0
                || lines.taxableCapitalGains().compareTo(line113) != 0
                || (!taxablePool.isPositive() && !line113.isZero())) {
            differences.add(
                    where + "Q, R or line 113 don't follow line 890 less line 895: " + lines + ", line 113 " + line113);
        }
        return differences;
    }

    private static boolean hasClosingPayerInRequest(CorporateTaxRequest request, CorporationId holderId) {
        return request.getCorporations().stream()
                .filter(c -> !c.getId().equals(holderId))
                .flatMap(c -> c.findWindUp().stream())
                .anyMatch(w -> w.findParent().filter(holderId::equals).isPresent()
                        || w.getShareholders().stream().anyMatch(h -> holderId.equals(h.getCorporationId())));
    }

    private static Money written(FiledSchedule6 filed, FiledSchedule6.Part part) {
        return filed.rows().stream()
                .filter(r -> r.part() == part)
                .map(FiledSchedule6.Row::written)
                .collect(Money.summing());
    }

    void eachT3FilesTheCalculatorsSchedule1(PlanCase plan) {
        eachT3FilesTheCalculatorsSchedule1(plan.recorded(Asked.class), plan.projectionTree());
    }

    /**
     * A trust's T3 files the calculator's Schedule 1 (TradeRecord.trustSchedule1Gains): each year's line 21, less its
     * information slips' gains (line 1100) and its part of a rollout's loss released (suspendedLossesRealized, asked
     * apart), is the lines 3 and 4 of a Schedule 1 the projection asked of the trust's own trades for that trust and year
     * (nil where its trades gave no row).
     */
    void eachT3FilesTheCalculatorsSchedule1(List<Asked> recorded, JsonNode projected) {
        var differences = new ArrayList<String>();
        for (JsonNode year : projected.path("years")) {
            var y = Year.of(year.path("year").asInt());
            for (var trust : year.path("trusts").properties()) {
                var row = trust.getValue().path("nominal");
                var id = TrustId.of(trust.getKey());
                Money dispositions = money(row.path("schedule1"), "capitalGainsOrLosses")
                        .minus(money(row.path("schedule1"), "informationSlipsCapitalGains"))
                        .plus(money(row, "suspendedLossesRealized"));
                var asked = recorded.stream()
                        .filter(a -> a.request().getAccounts().stream()
                                .anyMatch(account -> account.getOwnerId().equals(id)))
                        .flatMap(a -> a.response().t3Schedule1().stream())
                        .filter(s -> s.trustId().equals(id) && s.year().equals(y))
                        .map(s -> s.sharesGainOrLoss().plus(s.bondsGainOrLoss()))
                        .toList();
                if (!dispositions.isZero() && !asked.contains(dispositions)) {
                    differences.add(id + " " + y + ": its T3's dispositions " + dispositions
                            + ", the Schedule 1s asked " + asked);
                }
            }
        }
        assertThat(differences).isEmpty();
    }

    /** Each Schedule 6 asked for the corporation's year: its gains at the cent. */
    private static Money money(JsonNode node, String field) {
        var value = node.path(field);
        return value.isNumber() ? Money.of(value.decimalValue()) : Money.ZERO;
    }
}
