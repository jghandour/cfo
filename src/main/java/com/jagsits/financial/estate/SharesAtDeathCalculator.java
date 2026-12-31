package com.jagsits.financial.estate;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import com.jagsits.financial.common.validation.UniqueIds;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTaxElections;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.personal.tax.PersonalTaxElections;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonSerialize;

public interface SharesAtDeathCalculator extends Calculator {

    /**
     * The election naming each s. 88(1) subsidiary's route on its corporations year (an option of {@code true}: its
     * property distributed to its parent in kind).
     */
    String ROUTE_ELECTION = "ITA s. 88(1)(a)";

    /** The promissory note D (s. 84.1(1)(b)) of a post-mortem pipeline where pipeline.note is left out. */
    String PIPELINE_NOTE_ELECTION = "ITA s. 84.1(1)(b) D";

    SharesAtDeath calculate(SharesAtDeathRequest request);

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @FromFirstStoredYear(SharesAtDeathCalculator.class)
    @HoldersDieInTheYear
    @WindsUpInTheFirstThreeYears
    @EstateYearHoldsTheWindUp
    @KnownFixedClaims
    @ClassedFixedClaims
    @PaidUpCapitalOfItsClasses
    @ClassesOfAHolding
    @DividendsOfAHolding
    @KnownOtherHoldings
    @WindUpsListEveryHolding
    @ValidShareRatio
    @CapitalDividendElectedOnce
    @ValidPipeline
    @ValidRedemptions
    @ValidCorporations
    @RoutesOfTheWindUps
    @WindUpElectionsOfTheRequest
    @FinalReturnElectionsOfTheRequest
    @PoliciesAtDeath
    @EstateGiftsWithinDonations
    @SharesToTheSpouse
    @CorporationsToWindUp
    class SharesAtDeathRequest implements YearsRead {

        @Min(2000)
        @Max(2200)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Year year;

        /**
         * The year the corporations wind up and the estate receives what they pay, within its first three taxation
         * years (each at most twelve months, s. 249(5)), where the loss on the shares carries back (s. 164(6)): the
         * year of death to three years on. Defaults to the year of death.
         */
        @Min(2000)
        @Max(2201)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "164(6)", name = "Graduated rate estate's loss carried back")
        Year windUpYear;

        /** Indexes brackets for years after the latest reference data. Defaults to 0. */
        @NotNull
        @DecimalMin("-0.1")
        @DecimalMax("0.2")
        @Builder.Default
        @Given
        Rate inflationRate = Rate.ZERO;

        /**
         * The prices brackets are indexed with, a rate of their own in some years (a path's); left out: inflationRate
         * from the year.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        InflationIndexRequest prices;

        public Optional<InflationIndexRequest> findPrices() {
            return Optional.ofNullable(prices);
        }

        /**
         * Changes to the law the wind-ups and final returns are worked out under: a stress case's, set by the
         * projection, never read from JSON.
         */
        @JsonIgnore
        @Builder.Default
        LawChanges lawChanges = LawChanges.NONE;

        /**
         * The household's returns for the year of death without the shares (the personal tax calculator's request, its
         * year, inflationRate and prices this request's): each holder among its people, their day of death in the year.
         */
        @NotNull
        @Valid
        PersonalTaxRequest finalReturns;

        /**
         * Each wound up the day after the death, together (a parent with its subsidiaries): none where every holding
         * passes to the spouse or a spouse trust.
         */
        @UniqueIds
        @Builder.Default
        List<@Valid @NotNull @WindsUp CorporateTaxYear> corporations = List.of();

        /**
         * What a corporation's wind-up pays before the rest is shared per share: each class with a redemption value
         * (its shares' whole value) and a freeze's frozen value, ranking equally (short of their total, the payout
         * shared pro rata to them).
         */
        @Builder.Default
        List<@Valid @NotNull FixedClaim> fixedClaims = List.of();

        /** The deceased's shares of each corporation, deemed sold immediately before the death (s. 70(5)). */
        @NotEmpty
        @Builder.Default
        List<@Valid @NotNull Holding> holdings = List.of();

        /**
         * The corporations' other shareholders (not the deceased), whose dividends bring the corporation its refund
         * too (s. 129(1)(a): on all the taxable dividends it pays in the year). What no holding takes of a payout is
         * an outside holder's.
         */
        @Builder.Default
        List<@Valid @NotNull OtherHolding> otherHoldings = List.of();

        /** Each deceased's estate's income in its first taxation year besides what the shares pay it. */
        @Builder.Default
        List<@Valid @NotNull Estate> estates = List.of();

        /**
         * Each wind-up's elections as filed: each group's whole wind-up, and each 50% solution's at its T2054 line 100.
         * A corporation's elections differ between them (a subsidiary alone and in its parent's group; the payout and
         * split at each line 100), so they're per filing. Left out, chosen by the policy's windUps
         * (docs/model/shares-at-death.md).
         */
        @Builder.Default
        List<@Valid @NotNull WindUpElections> windUpElections = List.of();

        /**
         * Each reported final return filing's elections as filed: each deceased's in each way, the joint filing of two
         * deaths, and the household's without the shares; where no holding passes to the estate, the deceased's with
         * their shares passing to the spouse instead of the ways. A filing's elections differ from another's (a gain moves the
         * split and the claims), so they're per filing; an election finalReturns gives is every filing's. Given, every
         * reported filing takes its entry, filed choosing none; left out, chosen as the personal tax calculator chooses
         * them (docs/model/shares-at-death.md).
         */
        @Builder.Default
        List<@Valid @NotNull FinalReturnElections> finalReturnElections = List.of();

        /**
         * Each s. 88(1) subsidiary of the request's corporations, how it winds up into its parent (s. 88(1)(a)). Given
         * (or {@code precedingYears} or {@code outsideAssociates}, or a subsidiary entry leaving its {@code
         * payoutShare} out), the {@code corporations} must be route-free: every subsidiary entry leaves its {@code
         * payoutShare} out and its {@code propertyDistributed} false, refused otherwise, the route going here and the
         * calculator working the share from it; one not listed here, or paying nothing out, winds up not in kind. Left
         * out here, with no {@code precedingYears} or {@code outsideAssociates} either, the {@code corporations} are
         * filed as they stand.
         */
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @Builder.Default
        List<@Valid @NotNull SubsidiaryWoundUp> subsidiariesWoundUp = List.of();

        /**
         * Up to three preceding taxation years of the wind-ups' corporations, each as last assessed, before the year
         * the corporations wind up in ({@code windUpYear}): each wind-up's non-capital loss and net capital loss is
         * carried back to them (ITA s. 111(1)(a), (b)), reassessing them (s. 152(6)(c)).
         */
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        @Builder.Default
        List<@Valid @NotNull CorporateTaxRequest> precedingYears = List.of();

        /**
         * The corporations the request's are associated with that it doesn't hold (s. 125(3), (5.1)), each with the
         * figures the wind-ups' business limits and grinds add.
         */
        @Builder.Default
        List<@Valid @NotNull OutsideAssociate> outsideAssociates = List.of();

        /**
         * The corporations as they stood immediately before the death, where they wind up later than the day after it:
         * what a holding's value immediately before the death (s. 70(5)(a)) is worked from. Empty: the {@code
         * corporations}, {@code precedingYears} and {@code outsideAssociates} as given.
         */
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        AtDeath atDeath;

        /**
         * The life insurance policies the corporations hold on a person's life immediately before the death, each
         * corporation's its own: a holding's value then takes each one s. 70(5.3) reaches at its cash surrender value,
         * not the proceeds the death brings.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        @Builder.Default
        List<@Valid @NotNull LifeInsurancePolicy> lifeInsurancePolicies = List.of();

        /**
         * The corporations as they stood immediately before a particular deceased's death, where the deaths fall on
         * different days and they stood differently (s. 70(5)(a), "immediately before the taxpayer's death"; one closed
         * between that death and the wind-up among them), each of the request's people who died once, as {@code
         * atDeath} is. Left out for a deceased: {@code atDeath}, else the
         * {@code corporations}, {@code precedingYears} and {@code outsideAssociates} as given.
         */
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        @Builder.Default
        List<@Valid @NotNull AtDeath> atDeaths = List.of();

        public Optional<AtDeath> findAtDeath() {
            return Optional.ofNullable(atDeath);
        }

        /**
         * Whether the request gives what its own readings (atDeathOf, deceasedValuing, closingsOf, findRouteFixed, …)
         * and PipelineRules read, which the bean constraints hold non-null: a validator calling them checks this first
         * (or the narrower givesItsCorporations, givesItsElections, givesItsDeaths, where it reads no more) and, where
         * it's false, passes, the missing field reported by its own constraint (docs/code.md, Model: validators return
         * true for nulls they depend on). The calculator reads the request validated, so it never asks.
         */
        @SuppressWarnings("ConstantValue")
        public boolean givesWhatItsReadingsRead() {
            return givesItsCorporations()
                    && givesItsElections()
                    && givesItsDeaths()
                    && holdings.stream()
                            .allMatch(h -> h != null
                                    && h.getHolderId() != null
                                    && h.getCorporationId() != null
                                    && h.findPipeline()
                                            .map(p -> p.getPurchaserCorporationId() != null
                                                    && p.getDistributedOnWindingUp() != null)
                                            .orElse(true))
                    && precedingYears.stream()
                            // receiptAsStood reads a preceding year's year only with the request's; with it, the
                            // preceding years' own rule refuses one left out (RoutesOfTheWindUps).
                            .allMatch(p -> p != null
                                    && (year == null || p.findYear().isPresent())
                                    && p.getCorporations().stream()
                                            .allMatch(y -> y != null
                                                    && y.getLifeInsurance().stream()
                                                            .allMatch(row -> row != null && row.getProceeds() != null)))
                    && lifeInsurancePolicies.stream()
                            .allMatch(p -> p != null
                                    && p.getCorporationId() != null
                                    && p.getInsuredId() != null
                                    && p.getAtDeaths().stream().allMatch(Objects::nonNull));
        }

        /**
         * Whether the corporations, and those as they stood at the deaths (atDeath, atDeaths), are given as the readings
         * of them (routesWritten, atDeathsGiven, PipelineRules.group) read them (givesWhatItsReadingsRead).
         */
        @SuppressWarnings("ConstantValue")
        public boolean givesItsCorporations() {
            return givesTheYears(corporations)
                    && (atDeath == null || givesTheYears(atDeath.getCorporations()))
                    && atDeaths.stream().allMatch(at -> at != null && givesTheYears(at.getCorporations()));
        }

        /**
         * Whether the final returns' people and the estates are given as the readings of the deaths and the estates'
         * years (estateTaxationYearsOf, firstEstatesThirdTaxationYearEnds) read them.
         */
        @SuppressWarnings("ConstantValue")
        public boolean givesItsDeaths() {
            return finalReturns != null
                    && finalReturns.getPeople().stream().allMatch(p -> p != null && p.getId() != null)
                    && estates.stream().allMatch(e -> e != null && e.getDeceasedId() != null);
        }

        /** Whether the windUpElections are given as their readings (findRouteFixed, bumpElected) read them. */
        @SuppressWarnings("ConstantValue")
        public boolean givesItsElections() {
            return windUpElections.stream()
                    .allMatch(e -> e != null
                            && e.getCorporationId() != null
                            && e.getCorporations().stream()
                                    .allMatch(c -> c != null
                                            && c.getId() != null
                                            && c.findWindUp()
                                                    .map(w -> w.getSubsidiaries().stream()
                                                            .allMatch(Objects::nonNull))
                                                    .orElse(true)));
        }

        /** Each year given with its id, its Schedule 89 rows' proceeds, and its wind-up's entries and holdings. */
        @SuppressWarnings("ConstantValue")
        private static boolean givesTheYears(List<CorporateTaxYear> years) {
            return years.stream()
                    .allMatch(y -> y != null
                            && y.getId() != null
                            && y.getLifeInsurance().stream().allMatch(row -> row != null && row.getProceeds() != null)
                            && y.findWindUp()
                                    .map(w -> w.getSubsidiaries().stream().allMatch(Objects::nonNull)
                                            && w.getShareClasses().stream().allMatch(Objects::nonNull)
                                            && w.getShareholders().stream()
                                                    .allMatch(s -> s != null
                                                            && s.getHoldings().stream()
                                                                    .allMatch(h -> h != null
                                                                            && h.getShareClassId() != null
                                                                            && h.getShares() != null))
                                            && w.getOtherShareholders().stream()
                                                    .allMatch(s -> s != null
                                                            && s.getHoldings().stream()
                                                                    .allMatch(h -> h != null
                                                                            && h.getShareClassId() != null
                                                                            && h.getShares() != null)))
                                    .orElse(true));
        }

        /**
         * The corporations as they stood immediately before {@code deceased}'s death: their atDeaths entry, else
         * atDeath.
         */
        public Optional<AtDeath> atDeathOf(PersonId deceased) {
            return atDeaths.stream()
                    .filter(entry ->
                            entry.findDeceasedId().filter(deceased::equals).isPresent())
                    .findFirst()
                    .or(this::findAtDeath);
        }

        /** Each atDeath given, by its path in the request ({@code atDeath.}, {@code atDeaths[j].}), in order. */
        public Map<String, AtDeath> atDeathsGiven() {
            var given = new LinkedHashMap<String, AtDeath>();
            if (atDeath != null) {
                given.put("atDeath.", atDeath);
            }
            for (int j = 0; j < atDeaths.size(); j++) {
                given.put("atDeaths[" + j + "].", atDeaths.get(j));
            }
            return given;
        }

        /**
         * Whether a holding leaving its {@code sharesFairMarketValue} out is valued by a wind-up of its own, the one
         * paying the parents' holders the most: the request gives the corporations as they stood at the death, a life
         * insurance policy, or the wind-ups' routes (routesWritten). Else its value is its part of the wind-up's
         * payout.
         */
        public boolean valueAtDeathWorked() {
            return !atDeathsGiven().isEmpty() || !lifeInsurancePolicies.isEmpty() || routesWritten();
        }

        /**
         * Whether a holding's value takes the policy at its fair market value (s. 70(5)(a)): it's in force immediately
         * before the death of one of the holdings' deceased other than its insured that {@code notAtArmsLengthWith}
         * doesn't name, so s. 70(5.3) doesn't reach it for them ({@link #inForceAtAHoldingsDeath}'s in force); paid
         * out on an earlier death it's its proceeds, in the corporation's cash.
         */
        public boolean valuesAtFairMarketValue(LifeInsurancePolicy policy) {
            return deceasedValuing(policy).anyMatch(deceased -> valuesAtFairMarketValueAt(policy, deceased));
        }

        /**
         * The holdings' deceased whose value immediately before their death reads the policy's corporation: one of the
         * request's {@code corporations}, which every entry gives, or one their entry gives (their atDeaths entry's,
         * else {@code atDeath}'s). A corporation closed between a death and the wind-up stands only on that death's
         * entry, its policy valued for that deceased alone.
         */
        public Stream<PersonId> deceasedValuing(LifeInsurancePolicy policy) {
            return deceasedOfTheHoldings()
                    .filter(deceased -> gives(corporations, policy.getCorporationId())
                            || atDeathOf(deceased)
                                    .filter(at -> gives(at.getCorporations(), policy.getCorporationId()))
                                    .isPresent());
        }

        private static boolean gives(List<CorporateTaxYear> years, CorporationId id) {
            return years.stream().anyMatch(y -> id.equals(y.getId()));
        }

        /**
         * Whether the value immediately before {@code deceased}'s death takes the policy at its fair market value: in
         * force then, on another individual {@code notAtArmsLengthWith} doesn't name for them.
         */
        public boolean valuesAtFairMarketValueAt(LifeInsurancePolicy policy, PersonId deceased) {
            return !deceased.equals(policy.getInsuredId())
                    && !policy.getNotAtArmsLengthWith().contains(deceased)
                    && inForceAtTheDeathOf(policy, deceased);
        }

        /**
         * Whether the policy is in force immediately before the death of one of the holdings' deceased whose value
         * reads it ({@link #deceasedValuing}).
         */
        public boolean inForceAtAHoldingsDeath(LifeInsurancePolicy policy) {
            return deceasedValuing(policy).anyMatch(deceased -> inForceAtTheDeathOf(policy, deceased));
        }

        /**
         * In force immediately before the deceased's death: on their life, no proceeds received in the year, or its
         * insured dying that day or later (two deaths on the same date: neither precedes, the engine's dates being
         * days, so each is immediately before the other's, a convention, docs/model/shares-at-death.md).
         */
        public boolean inForceAtTheDeathOf(LifeInsurancePolicy policy, PersonId deceased) {
            return broughtByTheDeathOf(policy, deceased) || !proceedsReceived(policy, deceased);
        }

        /**
         * Whether the deceased's death brings the policy's proceeds, not yet received immediately before it: on their
         * life, or proceeds received in the year on its insured's death that day or later.
         */
        public boolean broughtByTheDeathOf(LifeInsurancePolicy policy, PersonId deceased) {
            return policy.getInsuredId().equals(deceased)
                    || (proceedsReceived(policy, deceased)
                            && insuredDiedOn(policy)
                                    .filter(day -> dateOfDeath(deceased)
                                            .filter(day::isBefore)
                                            .isEmpty())
                                    .isPresent());
        }

        /**
         * The day the policy's insured died: theirs among the final returns, else the policy's {@code
         * insuredDateOfDeath} (an insured not of the request).
         */
        public Optional<LocalDate> insuredDiedOn(LifeInsurancePolicy policy) {
            var insured = policy.getInsuredId();
            if (insured == null) {
                return Optional.empty();
            }
            return dateOfDeath(insured).or(policy::findInsuredDateOfDeath);
        }

        /** Whether the insured is one of the request's people who died, their date of death on their final return. */
        public boolean insuredOfTheRequest(LifeInsurancePolicy policy) {
            return policy.getInsuredId() != null
                    && dateOfDeath(policy.getInsuredId()).isPresent();
        }

        /**
         * Whether the corporation received proceeds under the policy in the year, as {@code deceased}'s value reads it:
         * its Schedule 89 row's ({@link #receipt(LifeInsurancePolicy, PersonId)}).
         */
        public boolean proceedsReceived(LifeInsurancePolicy policy, PersonId deceased) {
            return receipt(policy, deceased)
                    .filter(SharesAtDeathRequest::received)
                    .isPresent();
        }

        /**
         * Whether the corporation received proceeds under the policy in the year as one of the values reads it
         * ({@link #receipts}).
         */
        public boolean proceedsReceived(LifeInsurancePolicy policy) {
            return receipts(policy).flatMap(Optional::stream).anyMatch(SharesAtDeathRequest::received);
        }

        private static boolean received(CorporateLifeInsurance row) {
            return row.getProceeds().isPositive();
        }

        /**
         * The Schedule 89 row the policy names ({@code lifeInsuranceId}) in its corporation's year of the death as
         * {@code deceased}'s value reads it: their atDeaths entry's, else {@code atDeath}'s, else {@code
         * corporations}', or, where that year opens after the death (wound up on the next year's first day), its year
         * of the death in {@code precedingYears}, whose figures it opens with. Empty: it names none, or none there.
         */
        public Optional<CorporateLifeInsurance> receipt(LifeInsurancePolicy policy, PersonId deceased) {
            return receiptAsStood(policy, atDeathOf(deceased).orElse(null));
        }

        /**
         * The policy's row ({@link #receipt(LifeInsurancePolicy, PersonId)}) in the years each of the holdings'
         * deceased's value reads, or, with none, in {@code atDeath}'s, else the request's.
         */
        public Stream<Optional<CorporateLifeInsurance>> receipts(LifeInsurancePolicy policy) {
            var deceased = deceasedOfTheHoldings().toList();
            return deceased.isEmpty()
                    ? Stream.of(receiptAsStood(policy, atDeath))
                    : deceased.stream().map(d -> receipt(policy, d));
        }

        private Optional<CorporateLifeInsurance> receiptAsStood(LifeInsurancePolicy policy, @Nullable AtDeath asStood) {
            var id = policy.findLifeInsuranceId().orElse(null);
            if (id == null) {
                return Optional.empty();
            }
            var given = asStood != null ? asStood.getCorporations() : corporations;
            var preceding = asStood != null || year == null
                    ? Stream.<CorporateTaxYear>empty()
                    : precedingYears.stream()
                            .filter(p -> year.equals(p.getYear()))
                            .flatMap(p -> p.getCorporations().stream());
            return Stream.concat(given.stream(), preceding)
                    .filter(y -> policy.getCorporationId().equals(y.getId()))
                    .flatMap(y -> y.getLifeInsurance().stream())
                    .filter(row -> row.findId().filter(id::equals).isPresent())
                    .findFirst();
        }

        /**
         * Whether the estate takes the holding and winds it up: passing to it, or to the spouse or a spouse trust where
         * that's refused ({@link SharesToTheSpouse.Validator#spouseRefused}), read as the estate's (R1, docs/testing.md).
         */
        public boolean passesToTheEstate(Holding holding) {
            return !holding.passesToTheSpouse()
                    || SharesToTheSpouse.Validator.spouseRefused(this, holding).isPresent();
        }

        public Stream<PersonId> deceasedOfTheHoldings() {
            return holdings.stream().map(Holding::getHolderId).distinct();
        }

        private Optional<LocalDate> dateOfDeath(PersonId person) {
            return finalReturns.getPeople().stream()
                    .filter(p -> person.equals(p.getId()))
                    .flatMap(p -> p.findDateOfDeath().stream())
                    .findFirst();
        }

        /**
         * The parent's designation for a subsidiary, on its entry of the parent's wind-up: positive, in kind
         * (findRouteFixed).
         */
        public static final String ROUTE_IN_KIND = "windUp.subsidiaries[].bumpDesignated";

        /** A subsidiary's own payout elections: not in kind (findRouteFixed). */
        public static final Map<String, Predicate<CorporateTaxElections.WindUp>> ROUTE_NOT_IN_KIND = Map.of(
                "windUp.fundsDistributed", w -> w.findFundsDistributed().isPresent(),
                "windUp.capitalDividendElected",
                        w -> w.findCapitalDividendElected().isPresent(),
                "windUp.eligibleDividendDesignated",
                        w -> w.findEligibleDividendDesignated().isPresent());

        /** How each election the holdings leave out is chosen: each policy's default where it's left out. */
        @NotNull
        @Valid
        @Builder.Default
        SharesAtDeathPolicy policy = SharesAtDeathPolicy.DEFAULT;

        /**
         * The s. 88(1) route a given wind-up election fixes for {@code subsidiary}: one only a single route takes, read
         * by fields {@link CorporateTaxElections#isElectionField} names from {@code windUpElections} and from the years
         * of {@code corporations} alike, either of which may give them. The parent's s. 88(1)(d) designation of a
         * positive bump for it bumps only property distributed to the parent, so it means in kind ({@link
         * #ROUTE_IN_KIND}; a nil one designates nothing, which either route takes); its own payout, T2054 line 100 or
         * eligible designation is paid only paying out before the winding-up (none on a distribution on the winding-up,
         * in kind or not), so it means not in kind ({@link #ROUTE_NOT_IN_KIND}). None where neither or both are given.
         */
        public Optional<Boolean> findRouteFixed(CorporationId subsidiary) {
            boolean inKind = bumpElected(subsidiary);
            return inKind == payoutElected(subsidiary) ? Optional.empty() : Optional.of(inKind);
        }

        /** Whether a parent's filing designates a positive bump for {@code subsidiary} ({@link #ROUTE_IN_KIND}). */
        public boolean bumpElected(CorporationId subsidiary) {
            return electionsGiven()
                    .flatMap(c -> c.findWindUp().stream())
                    .flatMap(w -> w.getSubsidiaries().stream())
                    .anyMatch(b -> subsidiary.equals(b.getCorporationId())
                            && b.findBumpDesignated().filter(Money::isPositive).isPresent());
        }

        /** Whether one of {@code subsidiary}'s own filings gives a payout election ({@link #ROUTE_NOT_IN_KIND}). */
        public boolean payoutElected(CorporationId subsidiary) {
            return electionsGiven()
                    .filter(c -> subsidiary.equals(c.getId()))
                    .flatMap(c -> c.findWindUp().stream())
                    .anyMatch(w -> ROUTE_NOT_IN_KIND.values().stream().anyMatch(given -> given.test(w)));
        }

        /** The elections given: each windUpElections entry's filings, and each of the corporations' years' own. */
        private Stream<CorporateTaxElections> electionsGiven() {
            var entries = windUpElections.stream().flatMap(e -> e.getCorporations().stream());
            var years = corporations.stream().map(CorporateTaxElections::of);
            return Stream.concat(entries, years);
        }

        /**
         * Whether the pure path writes the wind-ups' routes and payout shares through WindUpGroups: the request gives
         * routes, preceding years or outside associates, or a wind-up's subsidiary entry leaves its {@code payoutShare}
         * out (but one paid out by a subsidiary whose wind-up lists the parent by class: its part is its classes', no
         * payout share given). Else its {@code corporations} are filed as they stand.
         */
        public boolean routesWritten() {
            return !subsidiariesWoundUp.isEmpty()
                    || !precedingYears.isEmpty()
                    || !outsideAssociates.isEmpty()
                    || corporations.stream()
                            .anyMatch(c -> c.findWindUp().stream()
                                    .flatMap(w -> w.getSubsidiaries().stream())
                                    .anyMatch(s -> !s.hasPayoutShare()
                                            && s.findShares().isEmpty()
                                            && s.findIssuedShares().isEmpty()
                                            && !listedPayingOut(c, s)));
        }

        /**
         * Whether the subsidiary pays out (its property not distributed) and its wind-up lists {@code parent} by class.
         */
        private boolean listedPayingOut(CorporateTaxYear parent, Subsidiary s) {
            return !s.isPropertyDistributed()
                    && corporations.stream()
                            .filter(c -> c.getId().equals(s.getCorporationId()))
                            .flatMap(c -> c.findWindUp().stream())
                            .anyMatch(w -> w.listsByClass(parent.getId()));
        }

        @Override
        @SuppressWarnings("ConstantValue")
        public List<YearRead> yearsRead() {
            var read = new ArrayList<YearRead>();
            findYear().ifPresent(year -> read.add(YearRead.of(year, "year")));
            findWindUpYear().ifPresent(year -> read.add(YearRead.of(year, "windUpYear")));
            atDeathsGiven().forEach((path, at) -> {
                if (at != null && at.getWindUpYear() != null) {
                    read.add(YearRead.of(at.getWindUpYear(), path + "windUpYear"));
                }
            });
            for (int i = 0; i < estates.size(); i++) {
                int index = i;
                var estate = estates.get(i);
                if (estate == null) {
                    continue;
                }
                estate.findTaxYearEnd()
                        .ifPresent(end -> read.add(YearRead.of(Year.from(end), "estates[" + index + "].taxYearEnd")));
            }
            return read;
        }

        /**
         * The taxation years of a deceased's estate, from their day of death on their final return: each ending on its
         * {@code taxYearEnd}'s day where given (s. 249(5): the day unchanged), else twelve months each.
         */
        public Optional<EstateTaxationYears> estateTaxationYearsOf(PersonId deceased) {
            var given = givenYearEndOf(deceased);
            return finalReturns.getPeople().stream()
                    .filter(p -> deceased.equals(p.getId()))
                    .flatMap(p -> p.findDateOfDeath().stream())
                    .findFirst()
                    .map(death -> given.map(end -> EstateTaxationYears.endingOn(death, MonthDay.from(end)))
                            .orElseGet(() -> EstateTaxationYears.from(death)));
        }

        /** The {@code taxYearEnd} given for {@code deceased}'s estate. */
        private Optional<LocalDate> givenYearEndOf(PersonId deceased) {
            return estates.stream()
                    .filter(e -> deceased.equals(e.getDeceasedId()))
                    .flatMap(e -> e.findTaxYearEnd().stream())
                    .findFirst();
        }

        /**
         * The closing day of each corporation {@code deceased}'s holdings are in: its taxation year's end in the
         * wind-up's year, its last; a redemption's day for one redeeming the shares (s. 84(3)).
         */
        public List<LocalDate> closingsOf(PersonId deceased) {
            if (findYear().isEmpty()) {
                return List.of();
            }
            var byId = new HashMap<CorporationId, CorporateTaxYear>();
            corporations.forEach(c -> byId.putIfAbsent(c.getId(), c));
            var closings = new ArrayList<LocalDate>();
            for (var h : holdings) {
                if (!deceased.equals(h.getHolderId())) {
                    continue;
                }
                // A date left out maps to none, its constraint reporting it.
                var redeemed = h.findRedemption().map(Redemption::getDate);
                var year = byId.get(h.getCorporationId());
                if (redeemed.isPresent()) {
                    closings.add(redeemed.get());
                } else if (year != null) {
                    closings.add(PipelineRules.closingDayOf(year, getWindUpYear()));
                }
            }
            return closings;
        }

        /** Whether a holding of the request redeems the corporation's shares (s. 84(3)): it runs on, not wound up. */
        public boolean redeems(CorporationId corporation) {
            return holdings.stream().anyMatch(h -> h.isRedeemed() && corporation.equals(h.getCorporationId()));
        }

        /**
         * The last day of {@code deceased}'s estate's taxation year with the wind-ups: its {@code taxYearEnd} where
         * given; else the twelve months from the death holding the last closing of a corporation their holdings are in,
         * the plan's year (EstateTaxationYears.holding; a convention, the owner's decision, 2026-12-04). Empty with no
         * day of death, or no closing and none given.
         */
        public Optional<LocalDate> closingsYearEndOf(PersonId deceased) {
            var given = givenYearEndOf(deceased);
            if (given.isPresent()) {
                return given;
            }
            return closingsOf(deceased).stream()
                    .max(LocalDate::compareTo)
                    .flatMap(last -> estateTaxationYearsOf(deceased).map(years -> years.holding(last)));
        }

        /**
         * The year the first to end of the deceased's estates' third taxation years ends in, the last the wind-up's
         * loss carries back from (s. 164(6)): empty with no day of death on the final returns.
         */
        public Optional<Year> firstEstatesThirdTaxationYearEnds() {
            return finalReturns.getPeople().stream()
                    .flatMap(p -> estateTaxationYearsOf(p.getId()).stream())
                    .map(years -> Year.from(years.thirdEnds()))
                    .min(Year::compareTo);
        }

        public Optional<Year> findWindUpYear() {
            return Optional.ofNullable(windUpYear);
        }

        @JsonIgnore
        public Year getWindUpYear() {
            return findWindUpYear().orElseGet(this::getYear);
        }

        public Optional<Year> findYear() {
            return Optional.ofNullable(year);
        }

        @JsonIgnore
        public Year getYear() {
            return findYear().orElseThrow(() -> new IllegalStateException("No year until the calculator fills it in"));
        }
    }

    /**
     * One deceased's shares of one corporation, of one class or several: a fixed claim share giving its class's cost
     * and paid-up capital is a class of its own, the rest the residual shares'.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Holding {

        @NotNull
        PersonId holderId;

        /**
         * Who holds the shares in the corporation's wind-up (its windUp's shareholders' corporationId or
         * otherShareholders' holderId): the holder, and an earlier estate whose shares rolled to the holder (s. 70(6))
         * where the wind-up lists them under it. Where the wind-up lists every holding's, each holding's value is its
         * holders' parts of the wind-up's shareClasses (s. 84(2), class by class). Empty: holderId.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        @Builder.Default
        List<@NotNull PartyId> windUpHolderIds = List.of();

        @NotNull
        CorporationId corporationId;

        /**
         * The shares' part of what the wind-up pays out after the corporation's fixed claims (by their classes and
         * number, the rest shared per share). Mutually exclusive with shares and issuedShares; left out without them,
         * defaults to all of it. Their dividend is the same part of the excess over the paid-up capital, at most what
         * they're paid, each kind within it (s. 84(2)).
         */
        @DecimalMin("0")
        @DecimalMax("1")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Given
        @JsonSerialize(using = Rate.Exact.class)
        Rate payoutShare;

        /**
         * The holder's shares of the classes with the right to the corporation's remaining property on a winding-up
         * (s. 84(2)), given with issuedShares in place of payoutShare so the ratio survives JSON without rounding.
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        BigDecimal shares;

        /** The total issued shares of those classes, given with shares. */
        @Positive
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        BigDecimal issuedShares;

        /** Their part of each of the corporation's fixed claims they hold (a class's shares by number, a freezor's). */
        @Builder.Default
        List<@Valid @NotNull FixedClaimShare> fixedClaimShares = List.of();

        /** Their adjusted cost base (the final return's Schedule 3, Part 3 column 3). Defaults to 0. */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1_SCHEDULE_3,
                line = "Part 3 column 3",
                name = "Adjusted cost base",
                precision = Precision.CENTS)
        Money sharesAdjustedCostBase = Money.ZERO;

        /**
         * The capital dividends (s. 83(2) elected, not deemed taxable by s. 83(2.1)) the holder received on the shares,
         * but those s. 112(3.01) leaves out (received while they and those they don't deal with at arm's length owned
         * 5% or less of each class, on shares owned throughout the 365 days before the death): every one a holder
         * receives is a qualified dividend (s. 112(6.1)). The loss the death's deemed disposition gives on them (s.
         * 70(5)) is less the lesser of these and the loss less taxableDividendsReceived (s. 112(3)(a)), share by share:
         * a fixed claim share worked as a class of its own has its own, part of these; passing to the spouse, the shares
         * elected their own (electedSharesCapitalDividendsReceived), all of these where every share is deemed sold at
         * its value. Defaults to 0.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money capitalDividendsReceived = Money.ZERO;

        /**
         * Every taxable dividend the holder received on the shares (s. 112(3)(a)(ii)); a fixed claim share worked as a
         * class of its own has its own, part of these. Defaults to 0.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money taxableDividendsReceived = Money.ZERO;

        /**
         * The capital dividends (s. 83(2) elected, not deemed taxable by s. 83(2.1)) the holder's estate received on the
         * shares after the death and before the wind-ups (s. 112(3.2)(a)(i)): with the wind-up's own, they take the
         * estate's loss on the shares as the stop-loss rule counts them, share by share (a fixed claim share worked as a
         * class of its own has its own, part of these). Nil with pipeline: the estate sells the shares immediately
         * after the death; and passing to the spouse, which the estate never holds. Defaults to 0.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money capitalDividendsReceivedByTheEstate = Money.ZERO;

        /**
         * Every taxable dividend the holder's estate received on the shares after the death and before the wind-ups,
         * kept or designated under s. 104(19) to an individual (s. 112(3.2)(a)(ii)(A), (B)), as
         * capitalDividendsReceivedByTheEstate. Those in the estate's taxation year with the wind-ups are its income
         * that year too: the estate's eligibleDividends and nonEligibleDividends. Nil with pipeline or passing to the
         * spouse. Defaults to 0.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money taxableDividendsReceivedByTheEstate = Money.ZERO;

        /**
         * Their fair market value immediately before the death (s. 70(5)), a corporation's policies on the deceased at
         * their cash surrender value (s. 70(5.3)). Empty: their part of what the wind-up pays out.
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        Money sharesFairMarketValue;

        /**
         * Their paid-up capital, which the wind-up returns to the estate tax-free (s. 84(2)), or the redemption (s.
         * 84(3)): its PUC by the shares' class and number. Empty: the corporation's, by payoutShare.
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
        Money sharesPaidUpCapital;

        /**
         * The corporation redeems every share of the holding from the deceased's estate on the day, its year in
         * corporations closed, and runs on (s. 84(3)): its windUp is its balance at the close, which values the shares
         * (the price), not a wind-up. Left out: the corporation is wound up.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Redemption redemption;

        public Optional<Redemption> findRedemption() {
            return Optional.ofNullable(redemption);
        }

        /** Whether the corporation redeems the shares from the estate rather than winding up. */
        @JsonIgnore
        public boolean isRedeemed() {
            return redemption != null;
        }

        /** What the wind-ups pay the shares, where it isn't the calculator's own: the plan's, once refunds settle. */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Distributions distributions;

        /**
         * The way the estate takes the holder's shares out, a planner's choice (the same for each of their holdings).
         * Empty: the request's policy.wayOut's.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        SharesAtDeath.@Nullable Way way;

        /**
         * The corporation's s. 83(2) election on the full amount of the capital dividend its wind-up pays where the
         * holder's estate takes the 50% solution (T2054 line 100 of that wind-up): past the CDA, Part III tax on the
         * excess (s. 184(2)). Refused with the corporation's windUp.capitalDividendElected. Empty: worked back from
         * distributions.fiftyPercentSolution where it's given, else the request's policy's.
         */
        @FormLine(
                form = Form.T2054,
                line = "100",
                name = "The full amount of the dividend for which this election is made",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money fiftyPercentSolutionCapitalDividend;

        /**
         * Post-mortem pipeline facts under s. 84.1, s. 88(1), and s. 84(2), given alike on every holding of the
         * deceased who holds 100% of every class of each of their corporations. Empty: no pipeline outcome is offered.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Pipeline pipeline;

        /**
         * Who takes the shares as a consequence of the death: the estate, which winds the corporation up (s. 70(5)), or
         * the spouse or a trust for them the will creates (s. 70(6)(a), (b)), whose shares aren't wound up. Defaults to
         * the estate.
         */
        @NotNull
        @Builder.Default
        PassesTo passesTo = PassesTo.ESTATE;

        /**
         * Shown, within 36 months of the death, to have vested indefeasibly in the spouse or the trust (s. 70(6)); a
         * rollover needs it. Defaults to true.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "70(6)",
                name = "Where transfer or distribution to spouse or spouse trust")
        @Builder.Default
        boolean vestedIndefeasibly = true;

        /**
         * Whether the deceased was resident in Canada immediately before the death (s. 70(6)), on a holding passing to
         * the spouse or a spouse trust, the same on each such holding of theirs. Left out: resident.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "70(6)",
                name = "Where transfer or distribution to spouse or spouse trust")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean residentInCanadaImmediatelyBeforeDeath;

        /**
         * Whether the spouse was resident in Canada immediately before the death (s. 70(6)(a)), as
         * residentInCanadaImmediatelyBeforeDeath: on a holding passing to the spouse alone, s. 70(6)(b) asking a
         * spouse trust's residence immediately after vesting instead, taken as in Canada (docs/model/README.md, Scope).
         * Left out: resident.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "70(6)",
                name = "Where transfer or distribution to spouse or spouse trust")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean spouseResidentInCanadaImmediatelyBeforeDeath;

        /**
         * The class of the shares, on a holding passing to the spouse or a spouse trust: one class's shares are one
         * pool, each share's cost their average (s. 47(1)). Required where the corporations as they stood give
         * windUp.shareClasses, whose otherShareholders then list the deceased's shares of it, shares that number; left
         * out, the corporation's residual shares. Refused on a holding passing to the estate.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        ShareClassId shareClassId;

        /**
         * Of the class's shares, how many the legal representative elects, in the final return, to have deemed sold at
         * their value (s. 70(5)) instead of rolled over at cost (s. 70(6)): each share a property (s. 248(1)), their
         * cost the class's average (s. 47(1)). Empty: the policy's (subsection70_5ElectedShares, nil by default).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(6.2)", name = "Election")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        BigDecimal subsection70_5ElectedShares;

        /**
         * Of capitalDividendsReceived, those received on the shares elected (subsection70_5ElectedShares), whose loss
         * they take off (s. 112(3)(a)(i), "on the share"): s. 47(1) pools the shares' cost alone, so where the class
         * was bought at different times which shares are elected moves it. Empty: their part, elected × received ÷
         * shares.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money electedSharesCapitalDividendsReceived;

        /**
         * Of taxableDividendsReceived, those received on the shares elected (s. 112(3)(a)(ii)), as
         * electedSharesCapitalDividendsReceived. Empty: their part, elected × received ÷ shares.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money electedSharesTaxableDividendsReceived;

        /**
         * Where a holding passing to the spouse or a spouse trust holds shares acquired in exchange for old shares
         * under s. 51, 85.1, 86 or 87 (an estate freeze's frozen shares), the capital dividends received on the old
         * shares (s. 112(7)(a)), apart from capitalDividendsReceived: what they take off a loss is no more than
         * oldShareAdjustedCostBase ((7)(b)), pro-rated by elected ÷ shares when only part of the class is elected.
         * Defaults to 0.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(7)", name = "Rules where shares exchanged")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money oldShareCapitalDividendsReceived = Money.ZERO;

        /**
         * The taxable dividends received on the old shares, as oldShareCapitalDividendsReceived (s. 112(7)(a)), apart
         * from taxableDividendsReceived. Defaults to 0.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(7)", name = "Rules where shares exchanged")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money oldShareTaxableDividendsReceived = Money.ZERO;

        /**
         * The adjusted cost base of the old shares immediately before the exchange (s. 112(7)(b)): what the old shares'
         * dividends take off a loss is no more than it (pro-rated by elected ÷ shares when only part of the class is
         * elected). Given with oldShareCapitalDividendsReceived or oldShareTaxableDividendsReceived on a spouse
         * holding.
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(7)", name = "Rules where shares exchanged")
        Money oldShareAdjustedCostBase;

        public Optional<Money> findElectedSharesCapitalDividendsReceived() {
            return Optional.ofNullable(electedSharesCapitalDividendsReceived);
        }

        public Optional<Money> findElectedSharesTaxableDividendsReceived() {
            return Optional.ofNullable(electedSharesTaxableDividendsReceived);
        }

        public Optional<Money> findOldShareAdjustedCostBase() {
            return Optional.ofNullable(oldShareAdjustedCostBase);
        }

        public Optional<Pipeline> findPipeline() {
            return Optional.ofNullable(pipeline);
        }

        /** Whether the shares pass to the spouse or a trust for them (s. 70(6)(a), (b)), not wound up by the estate. */
        @JsonIgnore
        public boolean passesToTheSpouse() {
            return passesTo == PassesTo.SPOUSE || passesTo == PassesTo.SPOUSE_TRUST;
        }

        public Optional<Boolean> findResidentInCanadaImmediatelyBeforeDeath() {
            return Optional.ofNullable(residentInCanadaImmediatelyBeforeDeath);
        }

        public Optional<Boolean> findSpouseResidentInCanadaImmediatelyBeforeDeath() {
            return Optional.ofNullable(spouseResidentInCanadaImmediatelyBeforeDeath);
        }

        public Optional<ShareClassId> findShareClassId() {
            return Optional.ofNullable(shareClassId);
        }

        public Optional<BigDecimal> findSubsection70_5ElectedShares() {
            return Optional.ofNullable(subsection70_5ElectedShares);
        }

        /**
         * Whether s. 70(6) rolls the shares over: passing to the spouse or a spouse trust, vested indefeasibly, the
         * deceased resident in Canada immediately before the death and, passing to the spouse, the spouse too ((a); a
         * spouse trust's (b) doesn't read the spouse's residence).
         */
        @JsonIgnore
        public boolean rollsOver() {
            return passesToTheSpouse()
                    && findResidentInCanadaImmediatelyBeforeDeath().orElse(true)
                    && (passesTo == PassesTo.SPOUSE_TRUST
                            || findSpouseResidentInCanadaImmediatelyBeforeDeath()
                                    .orElse(true))
                    && Boolean.TRUE.equals(vestedIndefeasibly);
        }

        /** Post-mortem pipeline facts for a deceased's wholly held corporation. */
        @Value
        @With
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Pipeline {

            /**
             * The new purchasing corporation (s. 84.1 "purchaser corporation"), named for the response's corporations
             * and windUpElections.
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(1)", name = "Non-arm's length sale of shares")
            @NotNull
            CorporationId purchaserCorporationId;

            /**
             * Whether NewCo's repayment of the note is funds distributed on the winding-up, discontinuance or
             * reorganization of its business (s. 84(2)): a fact of the series of transactions. Required.
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
            @NotNull
            Boolean distributedOnWindingUp;

            /**
             * s. 84.1(1)(b) D: fair market value of the promissory note issued by NewCo. Empty: chosen by
             * policy.pipelineNote.
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(1)", name = "Non-arm's length sale of shares")
            @PositiveOrZero
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            Money note;

            /**
             * s. 84.1(1) A: the increase in paid-up capital in respect of all shares of NewCo issued on the sale, at
             * most what its corporations statute lets it add to stated capital, the consideration for them (the
             * shares' value at death less the note). Defaults to 0.
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(1)", name = "Non-arm's length sale of shares")
            @StatuteByJurisdiction(by = CorporationsStatute.class)
            @NotNull
            @PositiveOrZero
            @Builder.Default
            Money paidUpCapital = Money.ZERO;

            /**
             * s. 84.1(2)(a.1)(i): where the deceased (or another not at arm's length with the estate) owned the share
             * at the end of 1971, the valuation-day excess reducing the hard-cost adjusted cost base. Defaults to 0.
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(2)(a.1)", name = "Adjusted cost base grind")
            @NotNull
            @PositiveOrZero
            @Builder.Default
            Money valuationDayExcess = Money.ZERO;

            /**
             * s. 84.1(2)(a.1)(ii): gains determined after 1984 on previous dispositions on which a s. 110.6 capital
             * gains deduction was claimed by the deceased, estate, or non-arm's length individual. Defaults to 0.
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(2)(a.1)", name = "Adjusted cost base grind")
            @NotNull
            @PositiveOrZero
            @Builder.Default
            Money capitalGainsDeductionClaimed = Money.ZERO;

            /**
             * Whether the corporation distributes its property to NewCo under s. 88(1)(a) on its winding-up rather
             * than selling it and paying out before it. Empty: chosen by policy.propertyDistributed.
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            Boolean propertyDistributed;

            /**
             * The estate's outlays and expenses for selling the corporation's shares to NewCo (s. 40(1)(a)(i)),
             * suspended under s. 40(3.4) and released on NewCo's wind-up (or carried back under s. 164(6) via s.
             * 40(3.61)). Defaults to 0.
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(a)", name = "Loss on certain properties")
            @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.4)(b)", name = "Loss on certain properties")
            @NotNull
            @PositiveOrZero
            @Builder.Default
            Money outlaysAndExpenses = Money.ZERO;

            public Optional<Money> findNote() {
                return Optional.ofNullable(note);
            }

            public Optional<Boolean> findPropertyDistributed() {
                return Optional.ofNullable(propertyDistributed);
            }
        }

        public Optional<Money> findFiftyPercentSolutionCapitalDividend() {
            return Optional.ofNullable(fiftyPercentSolutionCapitalDividend);
        }

        public Optional<SharesAtDeath.Way> findWay() {
            return Optional.ofNullable(way);
        }

        /** Who holds the shares in the corporation's wind-up: windUpHolderIds, else the holder. */
        public List<PartyId> heldInTheWindUpBy() {
            return windUpHolderIds.isEmpty() ? List.of(holderId) : windUpHolderIds;
        }

        public Optional<Money> findSharesFairMarketValue() {
            return Optional.ofNullable(sharesFairMarketValue);
        }

        public Optional<Distributions> findDistributions() {
            return Optional.ofNullable(distributions);
        }

        public Optional<Rate> findPayoutShare() {
            return Optional.ofNullable(payoutShare);
        }

        public Optional<BigDecimal> findShares() {
            return Optional.ofNullable(shares);
        }

        public Optional<BigDecimal> findIssuedShares() {
            return Optional.ofNullable(issuedShares);
        }

        /**
         * The holding's part of the payout after fixed claims: {@code shares / issuedShares} (at {@link Rate}
         * precision, for the request's own figure; the payout is shared by {@link #getPayoutRatio}, exact), else {@code
         * payoutShare}, else 1.
         */
        @JsonIgnore
        public Rate getPayoutShare() {
            if (shares != null && issuedShares != null) {
                return Rate.of(Ratio.of(shares, issuedShares).decimal(Money.MC));
            }
            return payoutShare != null ? payoutShare : Rate.ONE;
        }

        /** The same, exact: {@code shares / issuedShares} as the quotient it is, else {@code payoutShare}, else 1. */
        @JsonIgnore
        public Ratio getPayoutRatio() {
            if (shares != null && issuedShares != null) {
                return Ratio.of(shares, issuedShares);
            }
            return payoutShare != null ? Ratio.of(payoutShare) : Ratio.ONE;
        }

        public Optional<Money> findSharesPaidUpCapital() {
            return Optional.ofNullable(sharesPaidUpCapital);
        }
    }

    /**
     * The corporation's redemption of the estate's shares of a holding (s. 84(3)), the price their value on the day
     * (the calculator's, docs/model/shares-at-death.md): each class its own redemption and deemed dividend, fixed claim
     * classes first.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Redemption {

        /** The day after the corporation's year in corporations ends: its value and pools then are that year's close. */
        @NotNull
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
        LocalDate date;

        /**
         * Whether the corporation elects s. 83(2) on the full amount of each redeemed class's dividend (form T2054):
         * its capital part the lesser of the dividend and the CDA left immediately before, the excess a separate
         * non-eligible taxable dividend (s. 184(3)). Left out: the policy's redemptionCapitalDividend.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
        @Statute(act = Act.INCOME_TAX_ACT, section = "184(3)", name = "Election to treat excess as separate dividend")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean subsection83_2Elected;

        /**
         * Where not elected, of the classes' taxable dividends together, what the corporation designates eligible, at
         * most its general rate income pool at the end of its year in corporations less the eligible dividends it paid
         * in that year, their excessive designations excepted (s. 89(1)). Left out: the policy's redemptionEligibleDividend.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "89(14)", name = "Eligible dividend designation")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money eligibleDividendDesignated;

        /**
         * Whether the estate is affiliated with the corporation immediately after (s. 251.1(1)(g)): its loss on the
         * shares past what's carried back under s. 164(6) is then nil (s. 40(3.6), (3.61)).
         */
        @NotNull
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(3.6)", name = "Loss on shares")
        @Statute(act = Act.INCOME_TAX_ACT, section = "251.1(1)(g)", name = "Affiliated persons")
        Boolean affiliatedImmediatelyAfter;

        public Optional<Boolean> findSubsection83_2Elected() {
            return Optional.ofNullable(subsection83_2Elected);
        }

        public Optional<Money> findEligibleDividendDesignated() {
            return Optional.ofNullable(eligibleDividendDesignated);
        }

        /** Whether s. 83(2) is elected, as filed: given, else not. */
        @JsonIgnore
        public boolean isElected() {
            return Boolean.TRUE.equals(subsection83_2Elected);
        }
    }

    /**
     * One wind-up's elections: the corporation (a holding's, or one no other holds) wound up with its subsidiaries, at
     * its 50% solution's line 100 or as a whole, each corporation's elections in the group's order (each subsidiary
     * before its parent).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class WindUpElections {

        @NotNull
        CorporationId corporationId;

        /** The 50% solution's line 100 this wind-up is filed at: a holding's. Empty: the whole wind-up. */
        @FormLine(
                form = Form.T2054,
                line = "100",
                name = "The full amount of the dividend for which this election is made",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money fiftyPercentSolutionCapitalDividend;

        @NotEmpty
        @Builder.Default
        List<@Valid @NotNull CorporateTaxElections> corporations = List.of();

        public Optional<Money> findFiftyPercentSolutionCapitalDividend() {
            return Optional.ofNullable(fiftyPercentSolutionCapitalDividend);
        }
    }

    /**
     * One reported filing's final return elections, the legal representative's: named by what decides the filing.
     * {@code deceasedId} and {@code way}: that deceased's final return with the shares as the way leaves them, the
     * household's other returns in the same filing; {@code deceasedId} alone, where no holding passes to the estate:
     * their final return with their shares passing to the spouse (the rows' gains); {@code jointly} true alone: the
     * joint filing of every deceased's gain the way each takes (two deaths in a year); all three left out: the
     * household's returns without the shares.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class FinalReturnElections {

        /** One of the finalReturns' people dying in the year, a holding's holder. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PersonId deceasedId;

        /**
         * The way the deceased's shares are taken out in this filing, given with deceasedId; left out with it, their
         * return with their shares passing to the spouse.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        SharesAtDeath.@Nullable Way way;

        /** The joint filing of two deaths in the year, deceasedId and way left out. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean jointly;

        /** The filing's elections: its people and dependants each in finalReturns' order. */
        @NotNull
        @Valid
        PersonalTaxElections elections;

        public Optional<PersonId> findDeceasedId() {
            return Optional.ofNullable(deceasedId);
        }

        public Optional<SharesAtDeath.Way> findWay() {
            return Optional.ofNullable(way);
        }

        public boolean isJointly() {
            return Boolean.TRUE.equals(jointly);
        }

        /** Whether jointly is given, true or false. */
        public boolean jointlyGiven() {
            return jointly != null;
        }
    }

    /**
     * A deceased's estate, a graduated rate estate: the taxation year whose T3 has the wind-ups' dividends, and its
     * income there besides them, on the same return, which the tax on the shares isn't charged for.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class Estate {

        /** One of the holdings' holders. */
        @NotNull
        PersonId deceasedId;

        /**
         * The last day of the taxation year the wind-ups are in, the period the estate's accounts are made up for from
         * the death (s. 249(1)(b)), none more than twelve months (s. 249(5)), holding the closing of each corporation
         * the deceased's holdings are in: its T3 is under the tables of the year it ends in. Empty: the twelve months
         * from the death holding the last closing (SharesAtDeathRequest.closingsYearEndOf).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "249(1)", name = "Definition of taxation year")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate taxYearEnd;

        public Optional<LocalDate> findTaxYearEnd() {
            return Optional.ofNullable(taxYearEnd);
        }

        /** The CPP death benefit (ITA s. 56(1)(a.1); CPP s. 71(1)), the estate's where it's paid to it. */
        @FormLine(form = Form.T3, line = "12", name = "Other income", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money otherIncome = Money.ZERO;

        /**
         * The eligible dividends the estate received in its taxation year with the wind-ups before them (on the
         * holdings' shares, holdings[].taxableDividendsReceivedByTheEstate's part in the year, or on others), its own
         * (none designated to a beneficiary): actual amounts, the gross-up applied. The wind-ups' own are the
         * calculator's. Defaults to 0.
         */
        @FormLine(
                form = Form.T5,
                line = "24",
                name = "Actual amount of eligible dividends",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eligibleDividends = Money.ZERO;

        /** The same of the dividends other than eligible dividends. Defaults to 0. */
        @FormLine(
                form = Form.T3,
                line = "3A",
                name = "Actual amount of dividends other than eligible dividends",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money nonEligibleDividends = Money.ZERO;

        /**
         * The estate's gifts of the year with the wind-ups and the five before not yet deducted (s. 118.1(1) "total
         * charitable gifts" (c)(ii)(A)), and its s. 118.1(5.1) gifts of a later year of the estate's while a graduated
         * rate estate ((c)(ii)(B)); a gift by will is the estate's (s. 118.1(5)). Its T3 claims them as the estate T3
         * calculator's donations, within 75% of its income with the wind-ups' dividends. Defaults to 0.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
        Money donations = Money.ZERO;

        /**
         * Of the donations, the s. 118.1(5.1) gifts the deceased's return for the year before their death deducted
         * ((c)(i)(C)), where the final returns don't carry them back to it themselves: no T3 of the estate's may claim
         * them too. What the final return deducts of the rest is each way's own, its claim of the deceased's
         * estateGifts (finalReturns), which the year before's leave. Defaults to 0.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
        Money donationsClaimedInYearBefore = Money.ZERO;

        /**
         * Of the donations, the amount the T3 claims (s. 118.1(3), "such amount as the individual claims"), every way's;
         * one past what the way's returns leave of them, or past 75% of its net income (s. 118.1(1) "total gifts"), is
         * taken to it. Empty: as the estate T3 calculator's donationsClaimed left out, the claim leaving the T3's tax
         * least, and of those the least.
         */
        @FormLine(
                form = Form.T3_SCHEDULE_11A,
                line = "11125",
                name = "Donations claimed for the current tax year",
                precision = Precision.CENTS)
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money donationsClaimed;

        public Optional<Money> findDonationsClaimed() {
            return Optional.ofNullable(donationsClaimed);
        }

        /**
         * The part of the estate's net capital loss in the wind-up's taxation year elected under s. 164(6)(c) to be
         * treated as a capital loss of the deceased in their last taxation year (T3 Schedule 1 line 1646): within the
         * excess of the estate's capital losses over its capital gains in the year (s. 164(6)(a)), applied to
         * {@code LOSS_CARRY_BACK}, {@code FIFTY_PERCENT_SOLUTION}, and {@code PIPELINE}, ignored on {@code DOUBLE_TAX}
         * (nil), refused if past the excess. Empty: chosen by {@code policy.lossCarriedBack}.
         */
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @FormLine(
                form = Form.T3_SCHEDULE_1,
                line = "1646",
                name = "Total capital losses transferred under subsection 164(6)",
                precision = Precision.CENTS)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "164(6)(c)",
                name = "Part of graduated rate estate's loss carried back")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money lossCarriedBack;

        public Optional<Money> findLossCarriedBack() {
            return Optional.ofNullable(lossCarriedBack);
        }
    }

    /** A shareholder's shares of one corporation, not a deceased's. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class OtherHolding {

        @NotNull
        CorporationId corporationId;

        /**
         * Who holds them in the corporation's wind-up (its windUp's shareholders' corporationId or otherShareholders'
         * holderId), as a holding's windUpHolderIds. Empty: holderCorporationId, else not listed.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PartyId holderId;

        /**
         * The corporation holding them, one of the request's: its Part IV tax is its share of the refund on the
         * taxable dividends the payer does pay (s. 186(1)(b)). Empty: a person's.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        CorporationId holderCorporationId;

        /**
         * The deceased's family's (a dependant's, an earlier estate's): what the refund kept takes off them or pays
         * them more counts in what a way leaves the heirs (MOST_TO_HEIRS).
         */
        boolean family;

        /** Their part of what the wind-up pays out after the corporation's fixed claims, as a holding's. */
        @DecimalMin("0")
        @DecimalMax("1")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Given
        @JsonSerialize(using = Rate.Exact.class)
        Rate payoutShare;

        /** Their shares of the residual classes (s. 84(2)), given with issuedShares in place of payoutShare. */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        BigDecimal shares;

        /** The total issued shares of those classes, given with shares. */
        @Positive
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        BigDecimal issuedShares;

        /** Their part of each of the corporation's fixed claims they hold. */
        @Builder.Default
        List<@Valid @NotNull FixedClaimShare> fixedClaimShares = List.of();

        /** Their paid-up capital (s. 84(2)). Empty: the corporation's, by their part of the payout. */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        Money sharesPaidUpCapital;

        public Optional<CorporationId> findHolderCorporationId() {
            return Optional.ofNullable(holderCorporationId);
        }

        /** Who holds them in the corporation's wind-up: holderId, else holderCorporationId; empty: not listed. */
        public Optional<PartyId> heldInTheWindUpBy() {
            return holderId != null ? Optional.of(holderId) : Optional.ofNullable(holderCorporationId);
        }

        public Optional<Rate> findPayoutShare() {
            return Optional.ofNullable(payoutShare);
        }

        public Optional<BigDecimal> findShares() {
            return Optional.ofNullable(shares);
        }

        public Optional<BigDecimal> findIssuedShares() {
            return Optional.ofNullable(issuedShares);
        }

        /**
         * Their part of the payout after fixed claims: {@code shares / issuedShares} (at {@link Rate} precision, for
         * the request's own figure; the payout is shared by {@link #getPayoutRatio}, exact), else {@code payoutShare}.
         */
        @JsonIgnore
        public Rate getPayoutShare() {
            if (shares != null && issuedShares != null) {
                return Rate.of(Ratio.of(shares, issuedShares).decimal(Money.MC));
            }
            return Objects.requireNonNull(payoutShare, "payoutShare or shares/issuedShares required");
        }

        /** The same, exact: {@code shares / issuedShares} as the quotient it is, else {@code payoutShare}. */
        @JsonIgnore
        public Ratio getPayoutRatio() {
            if (shares != null && issuedShares != null) {
                return Ratio.of(shares, issuedShares);
            }
            return Ratio.of(Objects.requireNonNull(payoutShare, "payoutShare or shares/issuedShares required"));
        }

        public Optional<Money> findSharesPaidUpCapital() {
            return Optional.ofNullable(sharesPaidUpCapital);
        }
    }

    /** How an s. 88(1) subsidiary winds up into its parent. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class SubsidiaryWoundUp {

        @NotNull
        CorporationId corporationId;

        /**
         * Whether it distributes its property to its parent on the winding-up, each property deemed disposed of at its
         * cost amount (s. 88(1)(a)), rather than selling it and paying out before it or distributing the cash on it.
         * Its own {@code distributedOnWindingUp} says which of the others, as given on the corporation; distributed in
         * kind, that flag is overridden, the property going out in kind instead. Left out: chosen by the policy's
         * propertyDistributed among the routes it can take (paid out where another holds some of its shares), unless a
         * wind-up election given fixes it (docs/model/shares-at-death.md).
         */
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean propertyDistributed;

        public Optional<Boolean> findPropertyDistributed() {
            return Optional.ofNullable(propertyDistributed);
        }
    }

    /**
     * The corporations as they stood immediately before the death: each one's year of the death as its year end carries
     * it, wound up the day after (route-free, as {@code corporations} are where the routes are written), the death
     * taken as the year's last day, so each year carries the year's Schedule 89 rows ({@code lifeInsurance}) its
     * policies name (their {@code lifeInsuranceId}), their proceeds in its cash, and the value takes
     * them out as it does from {@code corporations} wound up the day after.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class AtDeath {

        /**
         * The deceased whose death they stood immediately before: one of the request's people who died, required on an
         * {@code atDeaths} entry, left out on {@code atDeath} (every death's).
         */
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PersonId deceasedId;

        public Optional<PersonId> findDeceasedId() {
            return Optional.ofNullable(deceasedId);
        }

        /**
         * The year they're wound up in for the value: the one their taxation year as they stood immediately before the
         * death ends in (each one's {@code taxYearEnd} in it), the death's, the one before or the next.
         */
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @NotNull
        @Min(2000)
        @Max(2201)
        Year windUpYear;

        /**
         * The request's corporations, each as it stood then, and any closed between the death and the wind-up (wound up
         * into its parent under s. 88(1), not the estate's to wind up), each a subsidiary another of them lists: it
         * stood immediately before the death (s. 70(5)(a)), its parent's shares worth what it held. One closed before
         * the death is left out, as the request's are.
         */
        @NotEmpty
        @UniqueIds
        @Builder.Default
        List<@Valid @NotNull CorporateTaxYear> corporations = List.of();

        /** Up to three of their taxation years before {@code windUpYear}, as last assessed then (s. 111(1)(a), (b)). */
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        @Builder.Default
        List<@Valid @NotNull CorporateTaxRequest> precedingYears = List.of();

        /** Their associates they don't hold then, as the request's {@code outsideAssociates}. */
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @Builder.Default
        List<@Valid @NotNull OutsideAssociate> outsideAssociates = List.of();
    }

    /**
     * A life insurance policy one of the corporations holds immediately before the death (the request's, or one closed
     * between that death and the wind-up its atDeath or atDeaths entry gives, valued for that death alone): s. 70(5.3)
     * values it at its cash surrender value where the deceased, or another individual not dealing at arm's length with
     * them at the death or when the policy was issued, is the person whose life is insured.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class LifeInsurancePolicy {

        // The policyholder.
        @NotNull
        CorporationId corporationId;

        // The person whose life is insured: a deceased of the holdings, or another individual.
        @NotNull
        PersonId insuredId;

        /**
         * The day its insured died, where they aren't one of the request's people who died (their final return gives
         * theirs) and the corporation received proceeds under it in the year (lifeInsuranceId): whether the policy was
         * in force immediately before a holdings' death turns on it (s. 70(5.3)). Required there, refused elsewhere.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate insuredDateOfDeath;

        public Optional<LocalDate> findInsuredDateOfDeath() {
            return Optional.ofNullable(insuredDateOfDeath);
        }

        /**
         * Its cash surrender value immediately before the death, without regard to any policy loans (s. 148(9)): nil
         * for a term policy. Defaults to 0.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "148(9) \"cash surrender value\"",
                name = "Cash surrender value of a life insurance policy")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money cashSurrenderValue = Money.ZERO;

        /**
         * Its adjusted cost basis to the corporation immediately before the death (s. 148(9)), for the value's wind-up
         * disposing of it (its cost amount where it goes to a parent under s. 88(1), s. 88(1)(a)(iii); else what s.
         * 148(1) takes off the proceeds): required on a policy in force (on a deceased of the holdings, or no proceeds
         * received), a cash surrender value or none, refused on one paid out before the death; the law gives it no
         * default.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "148(9) \"adjusted cost basis\"",
                name = "Adjusted cost basis of a life insurance policy")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money adjustedCostBasis;

        public Optional<Money> findAdjustedCostBasis() {
            return Optional.ofNullable(adjustedCostBasis);
        }

        /**
         * The {@code id} of the row of its corporation's Schedule 89 ({@code lifeInsurance}) for its year of the death
         * on which the corporation received proceeds under it on the insured's death, in its cash: {@code atDeath}'s
         * year where it's given, else {@code corporations}', or, where those open after the death (a wind-up the day
         * after a death on the year's last day), the year of the death among {@code precedingYears}, which they open
         * with. The proceeds are its line 354, their capital dividend account credit their excess over its line 353
         * adjusted cost basis (s. 89(1) "capital dividend account" (d)), which the value takes out where the death
         * brings them (the investments where the cash can't hold them, a convention; the cash below nil where neither
         * can, the corporation owing more than it held). Empty: no proceeds received in
         * the year.
         */
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PolicyId lifeInsuranceId;

        public Optional<PolicyId> findLifeInsuranceId() {
            return Optional.ofNullable(lifeInsuranceId);
        }

        /**
         * The request's deceased the insured, another individual, didn't deal at arm's length with at their death or
         * when the policy was issued (s. 251(1)): s. 70(5.3) reaches the policy for each of them. Empty: none.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "251(1)", name = "Arm's length")
        @Builder.Default
        List<@NotNull PersonId> notAtArmsLengthWith = List.of();

        /**
         * Its fair market value immediately before the death (s. 70(5)(a)), for a policy in force then that s. 70(5.3)
         * doesn't reach for a deceased of the holdings (on another individual at arm's length with them, not paid out
         * before their death): required on such a policy, refused on any other.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money fairMarketValue;

        public Optional<Money> findFairMarketValue() {
            return Optional.ofNullable(fairMarketValue);
        }

        /**
         * Its figures immediately before a particular deceased's death where they differ from the policy's (s. 70(5.3)
         * asks for them "immediately before the particular individual died": with two deaths on different days they
         * can differ), each deceased of the request once. Empty, or a figure left out: the policy's.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        @Builder.Default
        List<@Valid @NotNull PolicyAtDeath> atDeaths = List.of();

        /**
         * Its cash surrender value immediately before {@code deceased}'s death: their atDeaths entry's, else the
         * policy's.
         */
        public Money cashSurrenderValueAt(PersonId deceased) {
            return atDeathOf(deceased)
                    .flatMap(PolicyAtDeath::findCashSurrenderValue)
                    .orElse(cashSurrenderValue);
        }

        /**
         * Its adjusted cost basis immediately before {@code deceased}'s death: their atDeaths entry's, else the
         * policy's.
         */
        public Optional<Money> adjustedCostBasisAt(PersonId deceased) {
            return atDeathOf(deceased)
                    .flatMap(PolicyAtDeath::findAdjustedCostBasis)
                    .or(this::findAdjustedCostBasis);
        }

        /**
         * Its fair market value immediately before {@code deceased}'s death: their atDeaths entry's, else the policy's.
         */
        public Optional<Money> fairMarketValueAt(PersonId deceased) {
            return atDeathOf(deceased)
                    .flatMap(PolicyAtDeath::findFairMarketValue)
                    .or(this::findFairMarketValue);
        }

        private Optional<PolicyAtDeath> atDeathOf(PersonId deceased) {
            return atDeaths.stream()
                    .filter(entry -> deceased.equals(entry.getDeceasedId()))
                    .findFirst();
        }
    }

    /**
     * A life insurance policy's figures immediately before one deceased's death, where they differ from the policy's
     * own: each left out, the policy's.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class PolicyAtDeath {

        /** One of the request's people who died (their final return gives the day). */
        @NotNull
        PersonId deceasedId;

        /** As the policy's cashSurrenderValue, immediately before this death. */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "148(9) \"cash surrender value\"",
                name = "Cash surrender value of a life insurance policy")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money cashSurrenderValue;

        /** As the policy's adjustedCostBasis, immediately before this death. */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "148(9) \"adjusted cost basis\"",
                name = "Adjusted cost basis of a life insurance policy")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money adjustedCostBasis;

        /** As the policy's fairMarketValue, immediately before this death. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(5)", name = "Deemed disposition on death")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money fairMarketValue;

        public Optional<Money> findCashSurrenderValue() {
            return Optional.ofNullable(cashSurrenderValue);
        }

        public Optional<Money> findAdjustedCostBasis() {
            return Optional.ofNullable(adjustedCostBasis);
        }

        public Optional<Money> findFairMarketValue() {
            return Optional.ofNullable(fairMarketValue);
        }
    }

    /** The corporations of an associated group that the request doesn't hold, together (s. 125(3), (5.1)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class OutsideAssociate {

        /** One of them: none of the request's corporations. */
        @NotNull
        CorporationId corporationId;

        /** The group it is associated in, as the request's corporations name theirs. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "256(1)", name = "Associated corporations")
        @NotBlank
        String associatedGroup;

        /**
         * The percentage of the group's business limit its agreement for the calendar year assigns it (s. 125(3)).
         * Empty: where the wind-ups' corporations give their own percentages, those are taken as the agreement's and
         * this counts as none in s. 125(3)(a)'s total; where the policy chooses theirs, the request doesn't know what
         * the agreement assigns it, which isn't nil, and they get nil (s. 125(2)).
         */
        @FormLine(form = Form.T2_SCHEDULE_23, line = "5", name = "Percentage of the business limit")
        @DecimalMin("0")
        @Getter(AccessLevel.NONE)
        @JsonProperty
        @Nullable
        Rate businessLimitShare;

        /** Its adjusted aggregate investment income for its taxation year ending in the preceding calendar year. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "125(7)", name = "Adjusted aggregate investment income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money adjustedAggregateInvestmentIncome = Money.ZERO;

        /** Its taxable capital employed in Canada for its last taxation year ending in the preceding calendar year. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "181.2(1)", name = "Taxable capital employed in Canada")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money taxableCapital = Money.ZERO;

        public Optional<Rate> findBusinessLimitShare() {
            return Optional.ofNullable(businessLimitShare);
        }
    }

    /** One of a corporation's fixed claims on its wind-up's payout. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class FixedClaim {

        @NotBlank
        String id;

        @NotNull
        CorporationId corporationId;

        /**
         * The claim's class among its corporation's windUp.shareClasses, required where its wind-up gives them: the
         * class's redemption value, paid-up capital and holders are the claim's (s. 84(2), class by class; s. 89(1)
         * "paid-up capital"), so redemptionValue isn't given beside it. Empty: a wind-up without classes.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        ShareClassId shareClassId;

        /** What the claim's shares are paid first on the wind-up; where shareClassId is given, its class's alone. */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Given
        Money redemptionValue;

        public Optional<ShareClassId> findShareClassId() {
            return Optional.ofNullable(shareClassId);
        }

        public Optional<Money> findRedemptionValue() {
            return Optional.ofNullable(redemptionValue);
        }
    }

    /** A holding's part of a fixed claim. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    class FixedClaimShare {

        @NotBlank
        String claimId;

        @DecimalMin(value = "0", inclusive = false)
        @DecimalMax("1")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Given
        @JsonSerialize(using = Rate.Exact.class)
        Rate share;

        /** The holder's shares of the fixed claim's class (s. 84(2)), given with issuedShares in place of share. */
        @Positive
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        BigDecimal shares;

        /** The total issued shares of the fixed claim's class, given with shares. */
        @Positive
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        BigDecimal issuedShares;

        /**
         * The adjusted cost base of the holding's shares of the claim's class, part of the holding's
         * sharesAdjustedCostBase: the stop-loss rule works share by share (s. 112(3.2)), so each class's on its own.
         * Given with sharesPaidUpCapital, on each of the holding's fixed claim shares, and the holding's
         * sharesPaidUpCapital; empty: the holding's classes taken together.
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        Money sharesAdjustedCostBase;

        /**
         * Of the holding's capitalDividendsReceived, those received on its shares of the claim's class, whose loss at
         * the death they take off (s. 112(3)(a)(i), share by share), where sharesAdjustedCostBase works the class on
         * its own. Defaults to 0.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money capitalDividendsReceived = Money.ZERO;

        /** Of the holding's taxableDividendsReceived, those received on its shares of the claim's class. Defaults to 0. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money taxableDividendsReceived = Money.ZERO;

        /**
         * Of the holding's capitalDividendsReceivedByTheEstate, those received on its shares of the claim's class,
         * where sharesAdjustedCostBase works the class on its own (s. 112(3.2)(a)(i), share by share). Defaults to 0.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money capitalDividendsReceivedByTheEstate = Money.ZERO;

        /**
         * Of the holding's taxableDividendsReceivedByTheEstate, those received on its shares of the claim's class.
         * Defaults to 0.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money taxableDividendsReceivedByTheEstate = Money.ZERO;

        /**
         * Where the claim's shares were acquired in exchange for old shares under s. 51, 85.1, 86 or 87 (an estate
         * freeze's frozen shares), of the holding's capitalDividendsReceived, those received on the old shares, the
         * claim's shares' part of them by their cost of all the new shares the old ones were exchanged for (s.
         * 112(7)(a)): they count on the claim's shares too, what they take off the loss no more than
         * oldShareAdjustedCostBase ((7)(b)). Apart from capitalDividendsReceived. Defaults to 0.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(7)", name = "Rules where shares exchanged")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money oldShareCapitalDividendsReceived = Money.ZERO;

        /**
         * Of the holding's taxableDividendsReceived, those received on the old shares, as oldShareCapitalDividendsReceived
         * (s. 112(7)(a)). Defaults to 0.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(7)", name = "Rules where shares exchanged")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money oldShareTaxableDividendsReceived = Money.ZERO;

        /**
         * The adjusted cost base of the old shares immediately before the exchange, the claim's shares' part of it as
         * of their dividends (s. 112(7)(b)): what the old shares' dividends take off the loss is no more than it. Given
         * with oldShareCapitalDividendsReceived or oldShareTaxableDividendsReceived.
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(7)", name = "Rules where shares exchanged")
        Money oldShareAdjustedCostBase;

        /**
         * The paid-up capital of the holding's shares of the claim's class, part of the holding's (s. 84(2), 89(1)).
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        Money sharesPaidUpCapital;

        public Optional<Rate> findShare() {
            return Optional.ofNullable(share);
        }

        public Optional<BigDecimal> findShares() {
            return Optional.ofNullable(shares);
        }

        public Optional<BigDecimal> findIssuedShares() {
            return Optional.ofNullable(issuedShares);
        }

        /**
         * The holding's part of the fixed claim: {@code shares / issuedShares} (at {@link Rate} precision, for the
         * request's own figure; the claim is shared by {@link #getShareRatio}, exact), else {@code share}.
         */
        @JsonIgnore
        public Rate getShare() {
            if (shares != null && issuedShares != null) {
                return Rate.of(Ratio.of(shares, issuedShares).decimal(Money.MC));
            }
            return Objects.requireNonNull(share, "share or shares/issuedShares required");
        }

        /** The same, exact: {@code shares / issuedShares} as the quotient it is, else {@code share}. */
        @JsonIgnore
        public Ratio getShareRatio() {
            if (shares != null && issuedShares != null) {
                return Ratio.of(shares, issuedShares);
            }
            return Ratio.of(Objects.requireNonNull(share, "share or shares/issuedShares required"));
        }

        public Optional<Money> findSharesAdjustedCostBase() {
            return Optional.ofNullable(sharesAdjustedCostBase);
        }

        public Optional<Money> findSharesPaidUpCapital() {
            return Optional.ofNullable(sharesPaidUpCapital);
        }

        public Optional<Money> findOldShareAdjustedCostBase() {
            return Optional.ofNullable(oldShareAdjustedCostBase);
        }
    }

    /**
     * What the wind-ups pay a holding, each way it can be taken out; each left out is the calculator's own.
     *
     * @param windUp               the wind-up's (the double tax's and the loss carry-back's)
     * @param fiftyPercentSolution the wind-up's with its capital dividend within the holder's stop-loss limit
     * @param pipeline             NewCo's wind-up's under the post-mortem pipeline
     */
    @Builder(toBuilder = true)
    @Jacksonized
    record Distributions(
            @Valid @Nullable Distribution windUp,
            @Valid @Nullable Distribution fiftyPercentSolution,
            @Valid @Nullable Distribution pipeline) {

        public Optional<Distribution> findWindUp() {
            return Optional.ofNullable(windUp);
        }

        public Optional<Distribution> findFiftyPercentSolution() {
            return Optional.ofNullable(fiftyPercentSolution);
        }

        public Optional<Distribution> findPipeline() {
            return Optional.ofNullable(pipeline);
        }

        /** What {@code payout}'s wind-up pays the holding, where it's given. */
        public Optional<Distribution> find(SharesAtDeath.Payout payout) {
            return switch (payout) {
                case WIND_UP -> findWindUp();
                case FIFTY_PERCENT_SOLUTION -> findFiftyPercentSolution();
                case PIPELINE -> findPipeline();
            };
        }

        /** What {@code payout}'s wind-up pays the holding, which must be given. */
        public Distribution get(SharesAtDeath.Payout payout) {
            return find(payout)
                    .orElseThrow(() -> new IllegalStateException("No " + payout + " distribution for the holding"));
        }

        /** The same with {@code payout}'s wind-up paying the holding {@code paid}. */
        public Distributions with(SharesAtDeath.Payout payout, Distribution paid) {
            return switch (payout) {
                case WIND_UP -> toBuilder().windUp(paid).build();
                case FIFTY_PERCENT_SOLUTION ->
                    toBuilder().fiftyPercentSolution(paid).build();
                case PIPELINE -> toBuilder().pipeline(paid).build();
            };
        }
    }

    /**
     * What a wind-up distributes to shares (s. 84(2)): their paid-up capital returned, the rest a dividend, a capital
     * dividend (s. 83(2)), eligible (T5 box 24) and other than eligible (box 10).
     */
    @Builder(toBuilder = true)
    @Jacksonized
    record Distribution(
            @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
            @NotNull
            @PositiveOrZero
            Money paidUpCapital,

            // At the cent: the dividend paid (s. 83(2) elects on its full amount); T2054 writes it in dollars.
            @FormLine(form = Form.T2054, line = "340", name = "Share of capital dividend", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "83(2)", name = "Capital dividend")
            @NotNull
            @PositiveOrZero
            Money capital,

            @FormLine(
                    form = Form.T5,
                    line = "24",
                    name = "Actual amount of eligible dividends",
                    precision = Precision.CENTS)
            @NotNull
            @PositiveOrZero
            Money eligible,

            @FormLine(
                    form = Form.T5,
                    line = "10",
                    name = "Actual amount of dividends other than eligible dividends",
                    precision = Precision.CENTS)
            @NotNull
            @PositiveOrZero
            Money nonEligible) {

        public Money paidOut() {
            return paidUpCapital.plus(capital).plus(eligible).plus(nonEligible);
        }
    }
}
