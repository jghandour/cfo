package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import com.jagsits.financial.common.validation.UniqueIds;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@KnownCorporations
@PayoutSharesGiven
@WoundUpIntoItsParent
@DividendsOnTheShares
@NoPayoutOnADistribution
@PartsOfThePayersDividends
@OutsideAssociatesOfAGroup
@AssociatedPayers
@AssignmentsWithinTheirConditions
@TaxYearEndsInTheYear
@LaterYearInTheCalendarYear
@DistributionsInTheirYears
@EarlierYearsRemunerationPaidInTheYear
@DividendsReceivedInTheYear
@ValidPrecedingYears
@CorporateNetCapitalLossYears
@VintagesOfEarlierYears
@TaxationYearEndsGiven
@FromFirstStoredYear(CorporateTaxCalculator.class)
public class CorporateTaxRequest implements YearsRead {

    @Min(2000)
    @Max(2200)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Year year;

    @NotEmpty
    @UniqueIds
    @Builder.Default
    List<@Valid @NotNull CorporateTaxYear> corporations = List.of();

    /**
     * The corporations' preceding taxation years, each entry the years ending in its calendar year as last
     * assessed, for non-capital and net capital losses carried back from this year to reassess (ITA s. 111(1)(a), (b),
     * s. 186(1)(d), s. 152(6)(c)): each corporation's three before this one, each once, counted by its own years, so two
     * entries may share a calendar year where a corporation's short year puts two of them in it.
     */
    @Builder.Default
    List<@Valid @NotNull CorporateTaxRequest> precedingYears = List.of();

    /** How each election the request leaves out is chosen. Empty: each election's default policy. */
    @Valid
    @NotNull
    @Builder.Default
    CorporateTaxPolicy policy = CorporateTaxPolicy.DEFAULT;

    /**
     * Changes to the law the year is worked out under: a stress case's, set by the projection, never read from JSON.
     */
    @JsonIgnore
    @Builder.Default
    LawChanges lawChanges = LawChanges.NONE;

    @Override
    public List<YearRead> yearsRead() {
        return findYear().map(y -> YearRead.of(y, "year")).stream().toList();
    }

    public Optional<Year> findYear() {
        return Optional.ofNullable(year);
    }

    @JsonIgnore
    public Year getYear() {
        return findYear().orElseThrow(() -> new IllegalStateException("No year until the calculator fills it in"));
    }

    /**
     * What corporate tax's request-level rules refuse of {@code corporations} filed together in {@code year} (each on
     * its path from their list, {@code corporations[i]...}): so another request holding corporate years validates each
     * group as corporate tax does.
     */
    public static List<ValidationError> refused(List<CorporateTaxYear> corporations, Year year) {
        return refused(corporations, year, true);
    }

    /**
     * As {@link #refused(List, Year)}, but a subsidiary entry's {@code payoutShare} left out isn't refused: the caller
     * works it (WindUpGroups) before it files the corporations.
     */
    public static List<ValidationError> refusedWithPayoutSharesToBeWorked(
            List<CorporateTaxYear> corporations, Year year) {
        return refused(corporations, year, false);
    }

    /**
     * What corporate tax's preceding-years rule ({@link ValidPrecedingYears}) refuses of the corporations filed for
     * {@code year} with {@code precedingYears}, the year named as {@code yearNamed}: the paths those of a request of
     * them, in their order.
     */
    public static List<ValidationError> refusedPrecedingYears(
            List<CorporateTaxYear> corporations,
            Year year,
            List<CorporateTaxRequest> precedingYears,
            String yearNamed) {
        return ValidPrecedingYears.Validator.refused(
                CorporateTaxRequest.builder()
                        .year(year)
                        .corporations(corporations)
                        .precedingYears(precedingYears)
                        .build(),
                yearNamed);
    }

    private static List<ValidationError> refused(
            List<CorporateTaxYear> corporations, Year year, boolean payoutSharesGiven) {
        var request = CorporateTaxRequest.builder()
                .year(year)
                .corporations(corporations)
                .build();
        var errors = new ArrayList<ValidationError>();
        var violations = Violations.collecting(errors);
        KnownCorporations.Validator.check(request, KnownCorporations.Validator.MESSAGE, violations);
        WoundUpIntoItsParent.Validator.check(request, WoundUpIntoItsParent.Validator.MESSAGE, violations);
        if (payoutSharesGiven) {
            PayoutSharesGiven.Validator.check(request, PayoutSharesGiven.Validator.MESSAGE, violations);
        }
        DividendsOnTheShares.Validator.check(request, violations);
        NoPayoutOnADistribution.Validator.refused(corporations, NoPayoutOnADistribution.Validator.MESSAGE)
                .forEach(violations::at);
        PartsOfThePayersDividends.Validator.check(request, PartsOfThePayersDividends.Validator.MESSAGE, violations);
        OutsideAssociatesOfAGroup.Validator.check(request, OutsideAssociatesOfAGroup.Validator.MESSAGE, violations);
        AssociatedPayers.Validator.check(request, AssociatedPayers.Validator.MESSAGE, violations);
        TaxYearEndsInTheYear.Validator.check(request, TaxYearEndsInTheYear.Validator.MESSAGE, violations);
        LaterYearInTheCalendarYear.Validator.check(request, violations);
        DistributionsInTheirYears.Validator.check(request, DistributionsInTheirYears.Validator.MESSAGE, violations);
        EarlierYearsRemunerationPaidInTheYear.Validator.check(
                request, EarlierYearsRemunerationPaidInTheYear.Validator.MESSAGE, violations);
        DividendsReceivedInTheYear.Validator.check(request, DividendsReceivedInTheYear.Validator.MESSAGE, violations);
        CorporateNetCapitalLossYears.Validator.check(
                request, CorporateNetCapitalLossYears.Validator.MESSAGE, violations);
        VintagesOfEarlierYears.Validator.check(request, VintagesOfEarlierYears.Validator.MESSAGE, violations);
        TaxationYearEndsGiven.Validator.check(request, violations);
        return errors;
    }
}
