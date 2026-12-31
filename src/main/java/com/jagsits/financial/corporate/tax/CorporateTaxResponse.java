package com.jagsits.financial.corporate.tax;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.Engine;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.With;

/**
 * One taxation year's corporate tax returns and any preceding years reassessed by carry-backs from it.
 *
 * @param corporations   by id, in the request's order
 * @param precedingYears preceding years reassessed by carry-backs from this year (s. 152(6)(c), s. 152(4.3)), latest
 *                       first
 */
@With
@Builder(toBuilder = true)
public record CorporateTaxResponse(
        Engine engine,
        Year year,
        Map<CorporationId, CorporateTax> corporations,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "152(6)(c)",
                name = "Reassessment where certain deductions claimed")
        List<ReassessedYear> precedingYears,

        @JsonIgnore Map<CorporationId, ReassessmentChange> openingChanges,
        List<Warning> warnings)
        implements Warned<CorporateTaxResponse> {

    @Override
    public CorporateTaxResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public static CorporateTaxResponseBuilder builder() {
        return new CorporateTaxResponseBuilder()
                .precedingYears(List.of())
                .openingChanges(Map.of())
                .warnings(List.of());
    }

    public CorporateTaxResponse {
        precedingYears = List.copyOf(precedingYears);
        openingChanges = unmodifiableMap(new LinkedHashMap<>(openingChanges));
        warnings = List.copyOf(warnings);
        requireNonNull(engine);
        requireNonNull(year);
        corporations = unmodifiableMap(new LinkedHashMap<>(corporations));
    }

    /** All corporations: net tax after dividend refunds. */
    @Planner
    @JsonProperty
    public Money netTax() {
        return corporations.values().stream().map(CorporateTax::netTax).collect(Money.summing());
    }

    /** Total net tax change across reassessed preceding years for {@code id} (negative: refunded). */
    public Money precedingTaxChange(CorporationId id) {
        Money total = Money.ZERO;
        for (var ry : precedingYears) {
            var r = ry.corporations().get(id);
            if (r != null) {
                total = total.plus(r.netTax());
            }
        }
        return total;
    }

    /** Opening RDTOH change into this year for {@code id} carried out of the reassessed preceding years. */
    public ReassessmentChange precedingOpeningChange(CorporationId id) {
        return openingChanges.getOrDefault(id, ReassessmentChange.NONE);
    }

    /** Schedule 53 Part 2 prior-year rows worked for {@code id} from its carried-back preceding years. */
    public List<T2Schedule53PriorYear> precedingPriorYears(CorporationId id) {
        var rows = new ArrayList<T2Schedule53PriorYear>();
        for (var ry : precedingYears) {
            var row = ry.priorYears().get(id);
            if (row != null) {
                rows.add(row);
            }
        }
        return rows;
    }

    /**
     * {@code corporation} with this response's reassessed preceding-year effects (opening RDTOH change, Schedule 53
     * Part 2 prior-year rows, and wind-up cash refund change) applied.
     */
    public CorporateTaxYear appliedTo(CorporateTaxYear corporation) {
        if (precedingYears.isEmpty()) {
            return corporation;
        }
        var id = corporation.getId();
        return PrecedingYears.applyToCorporation(
                corporation, precedingOpeningChange(id), precedingPriorYears(id), precedingTaxChange(id));
    }

    /** {@code request} with this response's reassessed preceding-year effects applied to every corporation. */
    CorporateTaxRequest appliedTo(CorporateTaxRequest request) {
        if (precedingYears.isEmpty()) {
            return request;
        }
        return request.withCorporations(
                request.getCorporations().stream().map(this::appliedTo).toList());
    }

    /**
     * One preceding year reassessed by a carry-back from this year (ITA s. 152(6)(c), s. 152(4.3)).
     *
     * @param year           the calendar year the reassessed preceding year's taxation years end in (the request's
     *                       entry's {@code year})
     * @param taxYearEnds    each affected corporation's taxation year reassessed, by its last day (the entry's {@code
     *                       taxYearEnd}): two of a corporation's preceding taxation years may end in one calendar year
     * @param corporations   each affected corporation's notice of reassessment
     * @param priorYears     Schedule 53 Part 2 rows for corporations whose carry-back went to this year
     * @param openingChanges opening RDTOH changes carried into this year from earlier reassessed years
     * @param taxChanges     each affected corporation's tax line deltas (Part I, Part IV, provincial, dividend refund,
     *                       balance) for this year
     */
    @With
    @Builder(toBuilder = true)
    public record ReassessedYear(
            Year year,
            Map<CorporationId, LocalDate> taxYearEnds,
            Map<CorporationId, ReassessmentChange> corporations,
            @JsonIgnore Map<CorporationId, T2Schedule53PriorYear> priorYears,
            @JsonIgnore Map<CorporationId, ReassessmentChange> openingChanges,
            @JsonIgnore Map<CorporationId, TaxChange> taxChanges) {

        public ReassessedYear {
            requireNonNull(year);
            taxYearEnds = unmodifiableMap(new LinkedHashMap<>(taxYearEnds));
            corporations = unmodifiableMap(new LinkedHashMap<>(corporations));
            priorYears = unmodifiableMap(new LinkedHashMap<>(priorYears));
            openingChanges = unmodifiableMap(new LinkedHashMap<>(openingChanges));
            taxChanges = unmodifiableMap(new LinkedHashMap<>(taxChanges));
        }

        public static ReassessedYearBuilder builder() {
            return new ReassessedYearBuilder()
                    .taxYearEnds(Map.of())
                    .priorYears(Map.of())
                    .openingChanges(Map.of())
                    .taxChanges(Map.of());
        }
    }

    /** A corporation's T2 tax line changes on a reassessed year (after less before). */
    @Builder(toBuilder = true)
    public record TaxChange(
            @Planner Money partITax,
            @Planner Money partIVTax,
            @Planner Money provincialTax,
            @Planner Money dividendRefund,
            @Planner Money balance) {

        public TaxChange {
            requireNonNull(partITax);
            requireNonNull(partIVTax);
            requireNonNull(provincialTax);
            requireNonNull(dividendRefund);
            requireNonNull(balance);
        }

        public static TaxChange between(CorporateTax before, CorporateTax after) {
            return builder()
                    .partITax(after.federal().total().minus(before.federal().total()))
                    .partIVTax(after.partIVTax().minus(before.partIVTax()))
                    .provincialTax(
                            after.provincial().total().minus(before.provincial().total()))
                    .dividendRefund(after.dividendRefund()
                            .total()
                            .minus(before.dividendRefund().total()))
                    .balance(after.netTax()
                            .minus(after.partIII1Tax())
                            .minus(before.netTax().minus(before.partIII1Tax())))
                    .build();
        }

        public boolean isAny() {
            return !partITax.isZero()
                    || !partIVTax.isZero()
                    || !provincialTax.isZero()
                    || !dividendRefund.isZero()
                    || !balance.isZero();
        }
    }
}
