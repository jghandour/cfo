package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.ValidationError;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's elections in a year, those the electing calculator chooses where the year leaves them out
 * (docs/architecture.md): each named, typed and nested as the {@link CorporateTaxYear} field it mirrors, so another
 * calculator can pass a filing's elections in without the year's facts. Each absent where left out.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class CorporateTaxElections {

    private static final Set<String> EXACT_FIELDS = Set.of(
            "claims.capitalLosses",
            "claims.nonCapitalLosses",
            "claims.donations",
            "claims.foreignNonBusinessIncomeTaxDeducted",
            "claims.foreignTaxCredit",
            "claims.carryBack",
            "claims.carryBack.nonCapitalLossToFirstYear",
            "claims.carryBack.nonCapitalLossToSecondYear",
            "claims.carryBack.nonCapitalLossToThirdYear",
            "claims.carryBack.capitalLossToFirstYear",
            "claims.carryBack.capitalLossToSecondYear",
            "claims.carryBack.capitalLossToThirdYear",
            "claims.carryBack.netCapitalLossToFirstYear",
            "claims.carryBack.netCapitalLossToSecondYear",
            "claims.carryBack.netCapitalLossToThirdYear",
            "businessLimitShare",
            "instalments",
            "instalmentOption",
            "provincialInstalments",
            "windUp.capitalDividendElected",
            "windUp.eligibleDividendDesignated",
            "windUp.separateDividend",
            "windUp.fundsDistributed");

    /** Whether {@code field} (a path from a {@link CorporateTaxYear}) names an election carried on this type. */
    public static boolean isElectionField(String field) {
        if (EXACT_FIELDS.contains(field) || field.startsWith("provincialInstalments.")) {
            return true;
        }
        String normalized = field.replaceAll("\\[\\d+]", "[]");
        return normalized.equals("subsidiaryDistributions[].lossesToPrecedingYear")
                || normalized.equals("windUp.subsidiaries[].bumpDesignated")
                || normalized.equals("windUp.sharesDistributed[].bumpDesignated");
    }

    @NotNull
    CorporationId id;

    @NotNull
    @Valid
    @Builder.Default
    Claimed claims = Claimed.NONE;

    @FormLine(form = Form.T2_SCHEDULE_23, line = "5", name = "Percentage of the business limit")
    @DecimalMin("0")
    @DecimalMax("1")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Rate businessLimitShare;

    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1.1)", name = "Small-CCPC quarterly instalments")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    InstalmentFrequency instalments;

    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
    @Statute(act = Act.INCOME_TAX_ACT, section = "157(1.1)", name = "Small-CCPC quarterly instalments")
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    InstalmentOption instalmentOption;

    /** The province's own election, with the estimate its option reads. */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    ProvincialInstalments provincialInstalments;

    /** The year's subsidiary distributions', in its order. */
    @Builder.Default
    List<@Valid @NotNull SubsidiaryDistribution> subsidiaryDistributions = List.of();

    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    WindUp windUp;

    /** The elections {@code year} gives, a complete one's every election it needs. */
    @SuppressWarnings("ConstantValue")
    public static CorporateTaxElections of(CorporateTaxYear year) {
        var claims = year.getClaims();
        var distributions = year.getSubsidiaryDistributions();
        return CorporateTaxElections.builder()
                .id(year.getId())
                .claims(
                        claims == null
                                ? Claimed.NONE
                                : Claimed.builder()
                                        .capitalLosses(
                                                claims.findCapitalLosses().orElse(null))
                                        .nonCapitalLosses(
                                                claims.findNonCapitalLosses().orElse(null))
                                        .donations(claims.findDonations().orElse(null))
                                        .foreignNonBusinessIncomeTaxDeducted(
                                                claims.findForeignNonBusinessIncomeTaxDeducted()
                                                        .orElse(null))
                                        .foreignTaxCredit(
                                                claims.findForeignTaxCredit().orElse(null))
                                        .carryBack(CarryBackElections.of(claims.getCarryBack()))
                                        .build())
                .businessLimitShare(year.findBusinessLimitShare().orElse(null))
                .instalments(year.findInstalments().orElse(null))
                .instalmentOption(year.findInstalmentOption().orElse(null))
                .provincialInstalments(year.findProvincialInstalments().orElse(null))
                .subsidiaryDistributions(
                        distributions == null
                                ? List.of()
                                : distributions.stream()
                                        .filter(java.util.Objects::nonNull)
                                        .map(d -> SubsidiaryDistribution.builder()
                                                .corporationId(d.getCorporationId())
                                                .lossesToPrecedingYear(d.findLossesToPrecedingYear()
                                                        .orElse(null))
                                                .build())
                                        .toList())
                .windUp(year.findWindUp().map(WindUp::of).orElse(null))
                .build();
    }

    /**
     * {@code year} with each election given here set, the rest as it has them; the lists are the year's own, in order
     * (validated so where a request gives them).
     */
    public CorporateTaxYear applyTo(CorporateTaxYear year) {
        var set = year.withClaims(claims.applyTo(year.getClaims()));
        if (businessLimitShare != null) {
            set = set.withBusinessLimitShare(businessLimitShare);
        }
        if (instalments != null) {
            set = set.withInstalments(instalments);
        }
        if (instalmentOption != null) {
            set = set.withInstalmentOption(instalmentOption);
        }
        if (provincialInstalments != null) {
            var given = provincialInstalments;
            set = set.withProvincialInstalments(
                    set.findProvincialInstalments().map(given::applyTo).orElse(given));
        }
        if (!subsidiaryDistributions.isEmpty()) {
            var distributions = new ArrayList<>(year.getSubsidiaryDistributions());
            for (int k = 0; k < distributions.size() && k < subsidiaryDistributions.size(); k++) {
                var elected = subsidiaryDistributions.get(k).findLossesToPrecedingYear();
                if (elected.isPresent()) {
                    distributions.set(k, distributions.get(k).withLossesToPrecedingYear(elected.get()));
                }
            }
            set = set.withSubsidiaryDistributions(distributions);
        }
        var given = windUp;
        if (given != null) {
            set = set.findWindUp()
                    .map(w -> given.applyTo(w))
                    .map(set::withWindUp)
                    .orElse(set);
        }
        return set;
    }

    /**
     * What corporate tax's cross-field rules on the elections refuse of corporations filed together in {@code year}
     * (each on its path from their list, {@code corporations[i]...}): their validators' own checks, so another
     * request carrying a filing's elections validates them as corporate tax does.
     */
    public static List<ValidationError> refused(List<CorporateTaxYear> corporations, Year year) {
        var errors = new ArrayList<>(
                NoPayoutOnADistribution.Validator.refused(corporations, NoPayoutOnADistribution.Validator.MESSAGE));
        for (int i = 0; i < corporations.size(); i++) {
            var c = corporations.get(i);
            var at = "corporations[" + i + "].";
            ForeignTaxDeductionWithinTaxPaid.Validator.refused(c, ForeignTaxDeductionWithinTaxPaid.Validator.MESSAGE)
                    .forEach(e -> errors.add(e.withField(at + e.field())));
            InstalmentOptionInputs.Validator.refused(c).forEach(e -> errors.add(e.withField(at + e.field())));
            errors.addAll(DistributionsInTheirYears.Validator.lossesToPrecedingYearRefused(c, i, year));
            if (!c.getClaims().getCarryBack().isCapitalLossGivenOnce()) {
                errors.add(ValidationError.of(
                        at + "claims.carryBack",
                        "must give either the capital loss in full or the net capital loss for a year, not both"));
            }
        }
        return errors;
    }

    public Optional<Rate> findBusinessLimitShare() {
        return Optional.ofNullable(businessLimitShare);
    }

    public Optional<InstalmentFrequency> findInstalments() {
        return Optional.ofNullable(instalments);
    }

    public Optional<InstalmentOption> findInstalmentOption() {
        return Optional.ofNullable(instalmentOption);
    }

    public Optional<ProvincialInstalments> findProvincialInstalments() {
        return Optional.ofNullable(provincialInstalments);
    }

    public Optional<WindUp> findWindUp() {
        return Optional.ofNullable(windUp);
    }

    /** The year's claims that are elections ("such part as the corporation claims", ss. 110.1(1), 111(1)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Claimed {

        static final Claimed NONE = Claimed.builder().build();

        @FormLine(
                form = Form.T2_SCHEDULE_4,
                line = "225",
                name = "Capital losses from previous tax years applied against the current-year net capital gain",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money capitalLosses;

        @FormLine(
                form = Form.T2_SCHEDULE_4,
                line = "130",
                name = "Non-capital losses of previous tax years applied in the current tax year",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money nonCapitalLosses;

        @FormLine(
                form = Form.T2_SCHEDULE_2,
                line = "260",
                name = "Amount applied in the current year against taxable income",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money donations;

        @FormLine(
                form = Form.T2_SCHEDULE_1,
                line = "407",
                name = "Foreign non-business tax deduction under subsection 20(12)",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money foreignNonBusinessIncomeTaxDeducted;

        @FormLine(
                form = Form.T2,
                line = "632",
                name = "Federal foreign non-business income tax credit",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money foreignTaxCredit;

        /** Schedule 4 lines 901 to 903 and 951 to 953 (or net equivalents): the loss carry-back election. */
        @Valid
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        CarryBackElections carryBack;

        Claims applyTo(Claims claims) {
            var set = claims;
            if (capitalLosses != null) {
                set = set.withCapitalLosses(capitalLosses);
            }
            if (nonCapitalLosses != null) {
                set = set.withNonCapitalLosses(nonCapitalLosses);
            }
            if (donations != null) {
                set = set.withDonations(donations);
            }
            if (foreignNonBusinessIncomeTaxDeducted != null) {
                set = set.withForeignNonBusinessIncomeTaxDeducted(foreignNonBusinessIncomeTaxDeducted);
            }
            if (foreignTaxCredit != null) {
                set = set.withForeignTaxCredit(foreignTaxCredit);
            }
            if (carryBack != null) {
                set = set.withCarryBack(carryBack.applyTo(set.getCarryBack()));
            }
            return set;
        }

        public Optional<Money> findCapitalLosses() {
            return Optional.ofNullable(capitalLosses);
        }

        public Optional<Money> findNonCapitalLosses() {
            return Optional.ofNullable(nonCapitalLosses);
        }

        public Optional<Money> findDonations() {
            return Optional.ofNullable(donations);
        }

        public Optional<Money> findForeignNonBusinessIncomeTaxDeducted() {
            return Optional.ofNullable(foreignNonBusinessIncomeTaxDeducted);
        }

        public Optional<Money> findForeignTaxCredit() {
            return Optional.ofNullable(foreignTaxCredit);
        }

        public Optional<CarryBackElections> findCarryBack() {
            return Optional.ofNullable(carryBack);
        }
    }

    /**
     * Schedule 4's loss carry-back election: the non-capital loss's (lines 901 to 903, s. 111(1)(a)) and the capital
     * loss's (lines 951 to 953 or net equivalents, s. 111(1)(b)).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class CarryBackElections {

        @FormLine(
                form = Form.T2_SCHEDULE_4,
                line = "901",
                name = "First previous tax year to reduce taxable income",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money nonCapitalLossToFirstYear;

        @FormLine(
                form = Form.T2_SCHEDULE_4,
                line = "902",
                name = "Second previous tax year to reduce taxable income",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money nonCapitalLossToSecondYear;

        @FormLine(
                form = Form.T2_SCHEDULE_4,
                line = "903",
                name = "Third previous tax year to reduce taxable income",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money nonCapitalLossToThirdYear;

        @FormLine(
                form = Form.T2_SCHEDULE_4,
                line = "951",
                name = "First previous tax year",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money capitalLossToFirstYear;

        @FormLine(
                form = Form.T2_SCHEDULE_4,
                line = "952",
                name = "Second previous tax year",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money capitalLossToSecondYear;

        @FormLine(
                form = Form.T2_SCHEDULE_4,
                line = "953",
                name = "Third previous tax year",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money capitalLossToThirdYear;

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money netCapitalLossToFirstYear;

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money netCapitalLossToSecondYear;

        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money netCapitalLossToThirdYear;

        @SuppressWarnings("ConstantValue")
        static @Nullable CarryBackElections of(@Nullable CarryBack cb) {
            if (cb == null || (!cb.isCapitalGiven() && !cb.isNonCapitalGiven())) {
                return null;
            }
            return CarryBackElections.builder()
                    .nonCapitalLossToFirstYear(
                            cb.findNonCapitalLossToFirstYear().orElse(null))
                    .nonCapitalLossToSecondYear(
                            cb.findNonCapitalLossToSecondYear().orElse(null))
                    .nonCapitalLossToThirdYear(
                            cb.findNonCapitalLossToThirdYear().orElse(null))
                    .capitalLossToFirstYear(cb.findCapitalLossToFirstYear().orElse(null))
                    .capitalLossToSecondYear(cb.findCapitalLossToSecondYear().orElse(null))
                    .capitalLossToThirdYear(cb.findCapitalLossToThirdYear().orElse(null))
                    .netCapitalLossToFirstYear(
                            cb.findNetCapitalLossToFirstYear().orElse(null))
                    .netCapitalLossToSecondYear(
                            cb.findNetCapitalLossToSecondYear().orElse(null))
                    .netCapitalLossToThirdYear(
                            cb.findNetCapitalLossToThirdYear().orElse(null))
                    .build();
        }

        CarryBack applyTo(CarryBack carryBack) {
            var b = carryBack.toBuilder();
            if (nonCapitalLossToFirstYear != null) {
                b.nonCapitalLossToFirstYear(nonCapitalLossToFirstYear);
            }
            if (nonCapitalLossToSecondYear != null) {
                b.nonCapitalLossToSecondYear(nonCapitalLossToSecondYear);
            }
            if (nonCapitalLossToThirdYear != null) {
                b.nonCapitalLossToThirdYear(nonCapitalLossToThirdYear);
            }
            if (capitalLossToFirstYear != null) {
                b.capitalLossToFirstYear(capitalLossToFirstYear);
            }
            if (capitalLossToSecondYear != null) {
                b.capitalLossToSecondYear(capitalLossToSecondYear);
            }
            if (capitalLossToThirdYear != null) {
                b.capitalLossToThirdYear(capitalLossToThirdYear);
            }
            if (netCapitalLossToFirstYear != null) {
                b.netCapitalLossToFirstYear(netCapitalLossToFirstYear);
            }
            if (netCapitalLossToSecondYear != null) {
                b.netCapitalLossToSecondYear(netCapitalLossToSecondYear);
            }
            if (netCapitalLossToThirdYear != null) {
                b.netCapitalLossToThirdYear(netCapitalLossToThirdYear);
            }
            return b.build();
        }

        public Optional<Money> findNonCapitalLossToFirstYear() {
            return Optional.ofNullable(nonCapitalLossToFirstYear);
        }

        public Optional<Money> findNonCapitalLossToSecondYear() {
            return Optional.ofNullable(nonCapitalLossToSecondYear);
        }

        public Optional<Money> findNonCapitalLossToThirdYear() {
            return Optional.ofNullable(nonCapitalLossToThirdYear);
        }

        public Optional<Money> findCapitalLossToFirstYear() {
            return Optional.ofNullable(capitalLossToFirstYear);
        }

        public Optional<Money> findCapitalLossToSecondYear() {
            return Optional.ofNullable(capitalLossToSecondYear);
        }

        public Optional<Money> findCapitalLossToThirdYear() {
            return Optional.ofNullable(capitalLossToThirdYear);
        }

        public Optional<Money> findNetCapitalLossToFirstYear() {
            return Optional.ofNullable(netCapitalLossToFirstYear);
        }

        public Optional<Money> findNetCapitalLossToSecondYear() {
            return Optional.ofNullable(netCapitalLossToSecondYear);
        }

        public Optional<Money> findNetCapitalLossToThirdYear() {
            return Optional.ofNullable(netCapitalLossToThirdYear);
        }

        @JsonIgnore
        @AssertTrue(message = "must give either the capital loss in full or the net capital loss for a year, not both")
        public boolean isCapitalLossGivenOnce() {
            return !bothPositive(capitalLossToFirstYear, netCapitalLossToFirstYear)
                    && !bothPositive(capitalLossToSecondYear, netCapitalLossToSecondYear)
                    && !bothPositive(capitalLossToThirdYear, netCapitalLossToThirdYear);
        }

        private static boolean bothPositive(@Nullable Money a, @Nullable Money b) {
            return a != null && a.isPositive() && b != null && b.isPositive();
        }
    }

    /** A subsidiary distribution's election. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class SubsidiaryDistribution {

        @NotNull
        CorporationId corporationId;

        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Boolean lossesToPrecedingYear;

        public Optional<Boolean> findLossesToPrecedingYear() {
            return Optional.ofNullable(lossesToPrecedingYear);
        }
    }

    /** The wind-up's elections: its split, its payout and its bumps. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class WindUp {

        // At the cent: the dividend paid (s. 83(2) elects on its full amount); T2054 writes it in dollars.
        @FormLine(
                form = Form.T2054,
                line = "100",
                name = "The full amount of the dividend for which this election is made",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money capitalDividendElected;

        @Statute(act = Act.INCOME_TAX_ACT, section = "89(14)", name = "Eligible dividend designation")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money eligibleDividendDesignated;

        @Statute(act = Act.INCOME_TAX_ACT, section = "184(3)", name = "Election to treat excess as separate dividend")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Boolean separateDividend;

        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money fundsDistributed;

        /** The wind-up's subsidiaries', in its order. */
        @Builder.Default
        List<@Valid @NotNull Bump> subsidiaries = List.of();

        /** The wind-up's shares distributed in kind, in its order. */
        @Builder.Default
        List<@Valid @NotNull Bump> sharesDistributed = List.of();

        @SuppressWarnings("ConstantValue")
        static WindUp of(WindUpYear windUp) {
            var subsidiaries = windUp.getSubsidiaries();
            var sharesDistributed = windUp.getSharesDistributed();
            return WindUp.builder()
                    .capitalDividendElected(windUp.findCapitalDividendElected().orElse(null))
                    .eligibleDividendDesignated(
                            windUp.findEligibleDividendDesignated().orElse(null))
                    .separateDividend(windUp.findSeparateDividend().orElse(null))
                    .fundsDistributed(windUp.findFundsDistributed().orElse(null))
                    .subsidiaries(
                            subsidiaries == null
                                    ? List.of()
                                    : subsidiaries.stream()
                                            .filter(java.util.Objects::nonNull)
                                            .map(s -> Bump.builder()
                                                    .corporationId(s.getCorporationId())
                                                    .bumpDesignated(s.findBumpDesignated()
                                                            .orElse(null))
                                                    .build())
                                            .toList())
                    .sharesDistributed(
                            sharesDistributed == null
                                    ? List.of()
                                    : sharesDistributed.stream()
                                            .filter(java.util.Objects::nonNull)
                                            .map(d -> Bump.builder()
                                                    .corporationId(d.getCorporationId())
                                                    .bumpDesignated(d.findBumpDesignated()
                                                            .orElse(null))
                                                    .build())
                                            .toList())
                    .build();
        }

        WindUpYear applyTo(WindUpYear windUp) {
            var set = windUp;
            if (capitalDividendElected != null) {
                set = set.withCapitalDividendElected(capitalDividendElected);
            }
            if (eligibleDividendDesignated != null) {
                set = set.withEligibleDividendDesignated(eligibleDividendDesignated);
            }
            if (separateDividend != null) {
                set = set.withSeparateDividend(separateDividend);
            }
            if (fundsDistributed != null) {
                set = set.withFundsDistributed(fundsDistributed);
            }
            if (!subsidiaries.isEmpty()) {
                var bumped = new ArrayList<>(set.getSubsidiaries());
                for (int k = 0; k < bumped.size() && k < subsidiaries.size(); k++) {
                    var bump = subsidiaries.get(k).findBumpDesignated();
                    if (bump.isPresent()) {
                        bumped.set(k, bumped.get(k).withBumpDesignated(bump.get()));
                    }
                }
                set = set.withSubsidiaries(bumped);
            }
            if (!sharesDistributed.isEmpty()) {
                var bumped = new ArrayList<>(set.getSharesDistributed());
                for (int k = 0; k < bumped.size() && k < sharesDistributed.size(); k++) {
                    var bump = sharesDistributed.get(k).findBumpDesignated();
                    if (bump.isPresent()) {
                        bumped.set(k, bumped.get(k).withBumpDesignated(bump.get()));
                    }
                }
                set = set.withSharesDistributed(bumped);
            }
            return set;
        }

        public Optional<Money> findCapitalDividendElected() {
            return Optional.ofNullable(capitalDividendElected);
        }

        public Optional<Money> findEligibleDividendDesignated() {
            return Optional.ofNullable(eligibleDividendDesignated);
        }

        public Optional<Boolean> findSeparateDividend() {
            return Optional.ofNullable(separateDividend);
        }

        public Optional<Money> findFundsDistributed() {
            return Optional.ofNullable(fundsDistributed);
        }
    }

    /** A subsidiary's, or shares distributed in kind's, s. 88(1)(d) designation, by the corporation they're of. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Bump {

        @NotNull
        CorporationId corporationId;

        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @PositiveOrZero
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Money bumpDesignated;

        public Optional<Money> findBumpDesignated() {
            return Optional.ofNullable(bumpDesignated);
        }
    }
}
