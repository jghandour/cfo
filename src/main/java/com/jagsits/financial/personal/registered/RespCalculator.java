package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.form.Form.T1;
import static com.jagsits.financial.common.form.Form.T1172;
import static com.jagsits.financial.common.form.Form.T1E_OVP;
import static com.jagsits.financial.common.form.Form.T4A;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import com.jagsits.financial.common.validation.ValidationError;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * One RESP beneficiary's year (ITA ss. 146.1, 204.9, 204.91, 204.94; CESA ss. 5–6; CESR ss. 4, 10–11): Basic and
 * Additional Canada Education Savings Grant (CESG), Canada Learning Bond (CLB), provincial grants, EAP apportionment
 * and grant repayments, Part X.4 1% monthly excess contribution tax (Form T1E-OVP), and Part X.5 20% additional tax on
 * Accumulated Income Payments (Form T1172, T1 line 41800).
 */
public interface RespCalculator extends Calculator {

    RespResponse calculate(RespRequest request);

    /**
     * The most an educational assistance payment to the beneficiary may be on the day, after the request's: what s.
     * 146.1(2)(g.1)(ii) leaves, the request's EAPs accepted on or before it and its other EAPs counted (no limit once
     * enrolled 13 consecutive weeks in a qualifying program, (ii)(A)(I)), within the total available for an EAP after
     * the day's own withdrawals, the day's grants paid after them (CESR s. 10(2.2); docs/model/resp.md, The year walked
     * in time). None to one under 16 in a specified program ((i)(B)).
     */
    Money eapRoom(
            RespRequest request,
            LocalDate day,
            RespRequest.EducationalProgram program,
            boolean enrolledThirteenConsecutiveWeeks);

    /**
     * What calculating the request refuses (an EAP past its limit, ITA s. 146.1(2)(g.1), or past the total available,
     * CESR s. 10(2.2); a benefit year's thresholds not stored): none where it calculates. Asked of the request with the
     * transactions its law constraints refuse left out, so the normalizer gathers both into one response.
     */
    List<ValidationError> refusals(RespRequest request);

    /** One beneficiary's RESP year: opening balances, family income for grants/CLB, and dated transactions. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @FromFirstStoredYear(RespCalculator.class)
    @AipsPermitted
    @ContributionsInPeriod
    @WithdrawalsBeforeTermination
    @BeforeYearOf16WithinLifetime
    @BeforeYearOf16Given
    class RespRequest implements YearsRead {

        /** The calendar year; empty: the current one. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Year year;

        /** Province of residence for provincial grants. */
        @NotNull
        @Builder.Default
        Province province = Province.DEFAULT;

        /** Beneficiary's birth date: sets CESG (under 17 at prior year end) and CLB (under 15 / 21) eligibility. */
        @NotNull
        LocalDate birthDate;

        /**
         * Whether the beneficiary is resident in Canada, one fact for the whole year: at each contribution and before
         * each bond's payment (CESA s. 7(c)), at each EAP (CESR s. 10(3)), and for the year's grant room (CESA s. 5(3)
         * B, which leaves out a year throughout which they weren't). A change of residence in the year isn't expressed.
         */
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "7", name = "Conditions")
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "10(3)", name = "EAP of a non-resident")
        @Builder.Default
        boolean residentInCanada = true;

        /** Year the RESP was opened; empty: no plan-lifetime limit check. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(i)", name = "RESP termination deadline")
        @Nullable
        Year planOpenedYear;

        /**
         * Specified plan (non-family RESP for a DTC-eligible beneficiary): 35-year contribution period and 40-year
         * termination deadline instead of 31/35 (ITA s. 146.1(1) "specified plan").
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(1) \"specified plan\"", name = "Specified plan")
        boolean specifiedPlan;

        /**
         * Whether the plan has only one beneficiary or all beneficiaries are siblings (required for Additional CESG and
         * CLB, CESR ss. 4(2), 6(1)(d)).
         */
        @Statute(
                act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                section = "4(2)",
                name = "Additional amount for siblings only")
        @Statute(
                act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                section = "6(1)",
                name = "Canada Learning Bond conditions")
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "1 \"brother\"", name = "Brother")
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "1 \"sister\"", name = "Sister")
        @Builder.Default
        boolean siblingsOnly = true;

        /**
         * The adjusted income used to determine the Canada child benefit in respect of January in the year (CESA s.
         * 5(4)), or of the first month in the year eligibility is established for a beneficiary born in it (s. 5(5);
         * January of the next year for one born in December, s. 5(6)): the additional grant's tier. Empty: no
         * additional grant or Canada Learning Bond.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(5)", name = "Eligible individual: first month")
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(6)", name = "Beneficiary born in December")
        @PositiveOrZero
        @Nullable
        Money adjustedFamilyIncome;

        /**
         * The adjusted income used to determine the Canada child benefit for the benefit year beginning in July of the
         * year (CESA s. 6(2)): the learning bond's for that benefit year. The one begun the July before, for a
         * beneficiary born from January to May, takes the January income, its January to June's. Left out, the January
         * income.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(3)", name = "Meaning of benefit year")
        @PositiveOrZero
        @Nullable
        Money benefitYearAdjustedFamilyIncome;

        /** Number of qualified dependants in the family for CLB >3-child threshold formula (CESA s. 6(2.1)). */
        @Min(1)
        @Builder.Default
        int qualifiedDependants = 1;

        /** Cumulative contributions made for this beneficiary in all prior years (never reduced by withdrawals). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "204.9(1)", name = "RESP lifetime limit")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorLifetimeContributions = Money.ZERO;

        /**
         * The contributions made to, and not withdrawn from, RESPs for the beneficiary before the year they attain 16
         * (CESR s. 4(1)(c)(i)), at the beginning of the year. Required in the years the beneficiary attains 16 and 17;
         * unused in the others.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(
                act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                section = "4(1)(c)(i)",
                name = "Contributions before the year of 16")
        @PositiveOrZero
        @Nullable
        Money contributionsBeforeYearOf16NotWithdrawn;

        /**
         * Excess contributions remaining at the end of the preceding year (Form T1E-OVP Part 3 line 1, January's).
         */
        @FormLine(
                form = T1E_OVP,
                line = "Part 3 line 1",
                name = "Excess contributions at the end of December of the preceding year",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "204.91(1)", name = "Tax payable on RESP excess contributions")
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "204.9(1) \"subscriber’s gross cumulative excess\"",
                name = "Subscriber’s gross cumulative excess")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorYearEndExcess = Money.ZERO;

        /** Unused Basic CESG grant room carried forward from prior years (CESA s. 5(3)). */
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(3)", name = "Unused CES grant room")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorUnusedCesgRoom = Money.ZERO;

        /** Total CESG (Basic + Additional) paid in all prior years (CESA s. 5(10): $7,200 lifetime cap). */
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(10)", name = "Lifetime CESG cap")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorLifetimeCesg = Money.ZERO;

        /**
         * Total Canada Learning Bond paid in all prior years (CESA s. 6(2)): none, the next is the first benefit year's
         * $500. The bonds stop at $2,000, the most the Act's benefit years give (the $500 and fifteen of $100; ESDC's
         * RESP guide, chapter 6).
         */
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(2)", name = "Amount of Canada Learning Bond")
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(2.4)", name = "Bond paid once")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorLifetimeClb = Money.ZERO;

        /** Total provincial grants paid in all prior years. */
        @Given
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorLifetimeProvincialGrants = Money.ZERO;

        /**
         * Number of calendar years before the year the beneficiary attains 16 in which at least $100 of the year's own
         * contributions was made and not withdrawn (CESR s. 4(1)(c)(ii)), at the beginning of the year. Required in the
         * years the beneficiary attains 16 and 17; before them, left out, none (the response counts on from it).
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(
                act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                section = "4(1)(c)(ii)",
                name = "Annual contributions before age 16")
        @Min(0)
        @Nullable
        Integer yearsWithMin100BeforeAge16;

        /**
         * Assisted contributions withdrawn for the beneficiary in either of the two preceding years other than as CESR
         * s. 4(3)(a) to (c) except: no additional grant is paid through the year.
         */
        @Statute(
                act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                section = "4(3)",
                name = "Assisted contributions withdrawn")
        boolean assistedContributionsWithdrawnInTwoPrecedingYears;

        /**
         * The first day in the year assisted contributions were withdrawn from another RESP the beneficiary was then a
         * beneficiary under, other than as CESR s. 4(3)(a) to (c) except (the other plan's facts: a beneficiary of it
         * eligible for an EAP, an eligible transfer, an excess withdrawn within $4,000): no additional grant is paid
         * from that day, the day's own contributions included, through the year. Left out, none.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(
                act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                section = "4(3)",
                name = "Assisted contributions withdrawn")
        @Nullable
        LocalDate otherAssistedContributionsWithdrawalDate;

        /** Whether to include the $25 first-year CLB administrative fee (CESR s. 15). */
        boolean includeClbAdminFee;

        /**
         * Whether this plan is the one designated to receive the beneficiary's Canada Learning Bond payments: the bond
         * is paid to the trustee of the plan applied for (CESA s. 6(1)), one plan at a time (form ESDC SDE 0093; ESDC's
         * RESP guide, 6.2.4). Not designated, no bond is paid into it. Left out, designated.
         */
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(1)", name = "Canada Learning Bond")
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(4)", name = "Designation of the bond’s trust")
        @Builder.Default
        boolean clbDesignatedPlan = true;

        /**
         * Opening balances for EAP apportionment (CESR s. 10) and grant repayment (CESR s. 11): the grant account, which
         * the year's grants are credited to (s. 4(4)) and its EAPs' and repayments' parts debited from (ss. 10(5), 11(8)).
         */
        @Statute(
                act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                section = "1 \"grant account\"",
                name = "Grant account")
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "4(4)", name = "Grant account credited")
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "10(5)", name = "Accounts debited on an EAP")
        @Statute(
                act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                section = "11(8)",
                name = "Accounts debited on a repayment")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money grantAccountBalance = Money.ZERO;

        /** The beneficiary's CLB account, which the year's bonds are credited to (CESR s. 6(2)). */
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "1 \"CLB account\"", name = "CLB account")
        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "6(2)", name = "CLB account credited")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money clbAccountBalance = Money.ZERO;

        @Given
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money provincialGrantBalance = Money.ZERO;

        @Statute(
                act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                section = "10(2.2)",
                name = "Total amount available for an EAP")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money accumulatedIncomeBalance = Money.ZERO;

        @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "2", name = "Order of withdrawals")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money assistedContributionsBalance = Money.ZERO;

        /**
         * Cumulative CESG already paid out as part of prior EAPs for this beneficiary (CESR s. 10(2)(b): $7,200 cap).
         */
        @Given
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorEapCesg = Money.ZERO;

        /** Whether at least one beneficiary in the RESP is currently eligible to receive an EAP (CESR s. 11(1)). */
        boolean beneficiaryEligibleForEap;

        /** Form T1172 Part A: subscriber meets original-subscriber / spouse criteria for RRSP rollover reduction. */
        @Builder.Default
        boolean eligibleForAipRrspRollover = true;

        /** Form T1172 line 2: RRSP/PRPP/SPP contribution deducted on line 20800 to offset AIP additional tax. */
        @FormLine(
                form = T1172,
                line = "2",
                name = "RRSP contributions deducted to reduce AIP additional tax",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money aipRrspRolloverDeducted = Money.ZERO;

        /** Form T1172 line 5: prior lifetime AIP RRSP rollover reductions used ($50,000 lifetime cap). */
        @FormLine(
                form = T1172,
                line = "5",
                name = "Prior amounts used to reduce AIP additional tax",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money priorAipRrspReductionsUsed = Money.ZERO;

        /**
         * Inflation index for projecting federal income thresholds beyond the last published year; empty: unindexed.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        InflationIndexRequest prices;

        @Builder.Default
        List<@NotNull @Valid Contribution> contributions = List.of();

        @Builder.Default
        List<@NotNull @Valid Withdrawal> withdrawals = List.of();

        /**
         * The year's contributions into registered education savings plans in respect of the beneficiary other than
         * this plan's, dated (Form T1E-OVP Part 1, Section C): those into other plans, another subscriber's or the
         * subscriber's own (bySubscriber); this plan's are all in contributions, taken as the subscriber's. ITA s.
         * 204.9(1)'s excess amount is on "all contributions ... into all registered education savings plans by or on
         * behalf of all subscribers", the subscriber's share of it A/B, A the subscriber's own, B all; CESR s. 4(1)(d)
         * holds each contribution, with "all other contributions to RESPs", to the lifetime limit, and s. 4(1)(c)(ii)
         * counts the year's $100 "made to, and not withdrawn from, RESPs" (less what otherRefundsOfPayments return of
         * the year's). They earn no grant in this plan, but the grants paid on them in theirs take from the
         * beneficiary's year and lifetime (CESA s. 5(2)(b), (4)(b), (10)). Left out, none.
         */
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "204.9(1) \"excess amount\"", name = "Excess amount")
        List<@NotNull @Valid OtherContribution> otherContributions = List.of();

        /**
         * The year's refunds of payments (ITA s. 146.1(1): withdrawals of contributions) from registered education
         * savings plans in respect of the beneficiary other than this plan, dated: what each returns of the year's own
         * contributions is not among those "made to, and not withdrawn from, RESPs" (CESR s. 4(1)(c)(ii)), what it
         * returns of those made before the year of 16 not among s. 4(1)(c)(i)'s, and one the subscriber withdrew is a
         * portion of their excess "withdrawn from a registered education savings plan" (ITA s. 204.91(1)(b)). They
         * reduce no contribution made (s. 204.9(1)). Left out, none.
         */
        @Builder.Default
        List<@NotNull @Valid OtherRefundOfPayments> otherRefundsOfPayments = List.of();

        /**
         * The educational assistance payments made to or for the beneficiary under the promoter's registered education
         * savings plans other than this year's withdrawals (this plan's in earlier years, the promoter's other plans'),
         * dated: the "other educational assistance payments" s. 146.1(2)(g.1)(ii) counts in the 12 months or 13 weeks
         * ending at each payment. Left out, none.
         */
        @Builder.Default
        List<@NotNull @Valid OtherEap> otherEaps = List.of();

        /**
         * The greater amount the Minister designated for the Canada Education Savings Act approved in writing for the
         * beneficiary, in place of s. 146.1(2)(g.1)(ii)'s $8,000 or $4,000. Left out, none.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(g.1)(ii)", name = "EAP limit approved by the Minister")
        @PositiveOrZero
        @Nullable
        Money approvedEapLimit;

        public Optional<Money> findApprovedEapLimit() {
            return Optional.ofNullable(approvedEapLimit);
        }

        @Override
        @SuppressWarnings("ConstantValue")
        public List<YearRead> yearsRead() {
            var y = findYear();
            if (y.isEmpty()) {
                return List.of();
            }
            // The learning bond for the benefit year begun the July before (CESA s. 6(2)(a)).
            boolean bornBeforeJune = birthDate != null
                    && Year.from(birthDate).equals(y.get())
                    && birthDate.getMonthValue() < Month.JUNE.getValue();
            return bornBeforeJune
                    ? List.of(YearRead.of(y.get(), "year"), YearRead.of(y.get().minusYears(1), "birthDate"))
                    : List.of(YearRead.of(y.get(), "year"));
        }

        public Optional<Year> findYear() {
            return Optional.ofNullable(year);
        }

        @JsonIgnore
        public Year getYear() {
            return findYear().orElseThrow(() -> new IllegalStateException("No year until the calculator fills it in"));
        }

        public Optional<Year> findPlanOpenedYear() {
            return Optional.ofNullable(planOpenedYear);
        }

        public Optional<Money> findContributionsBeforeYearOf16NotWithdrawn() {
            return Optional.ofNullable(contributionsBeforeYearOf16NotWithdrawn);
        }

        public Optional<Integer> findYearsWithMin100BeforeAge16() {
            return Optional.ofNullable(yearsWithMin100BeforeAge16);
        }

        public Optional<LocalDate> findOtherAssistedContributionsWithdrawalDate() {
            return Optional.ofNullable(otherAssistedContributionsWithdrawalDate);
        }

        public Optional<Money> findAdjustedFamilyIncome() {
            return Optional.ofNullable(adjustedFamilyIncome);
        }

        public Optional<Money> findBenefitYearAdjustedFamilyIncome() {
            return Optional.ofNullable(benefitYearAdjustedFamilyIncome).or(this::findAdjustedFamilyIncome);
        }

        public Optional<InflationIndexRequest> findPrices() {
            return Optional.ofNullable(prices);
        }

        @SuppressWarnings({"unused", "ConstantValue"})
        @JsonIgnore
        @AssertTrue(
                message = "contributions and withdrawals, this plan's and the other plans', must be dated in the year")
        public boolean isDatedInTheYear() {
            if (year == null) {
                return true;
            }
            return Stream.of(
                            contributions.stream().filter(Objects::nonNull).map(Contribution::getDate),
                            otherContributions.stream().filter(Objects::nonNull).map(OtherContribution::getDate),
                            otherRefundsOfPayments.stream()
                                    .filter(Objects::nonNull)
                                    .map(OtherRefundOfPayments::getDate),
                            withdrawals.stream().filter(Objects::nonNull).map(Withdrawal::getDate),
                            Stream.ofNullable(otherAssistedContributionsWithdrawalDate))
                    .flatMap(dates -> dates)
                    .filter(Objects::nonNull)
                    .allMatch(date -> Year.from(date).equals(year));
        }

        @Value
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Contribution {

            @NotNull
            LocalDate date;

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(1) \"contribution\"", name = "Contribution")
            @NotNull
            @PositiveOrZero
            Money amount;
        }

        /** A contribution in respect of the beneficiary outside this plan's own, made in the year. */
        @Value
        @Builder(toBuilder = true)
        @Jacksonized
        @OtherGrantsWithinAct
        public static class OtherContribution {

            @NotNull
            LocalDate date;

            @Given
            @NotNull
            @PositiveOrZero
            Money amount;

            /**
             * The CES grant paid on it in its own plan (CESA s. 5(2)), which takes the year's grant from this plan's:
             * among the grants "paid before that time" (s. 5(2)(b)(iii)) for this plan's contributions after its day
             * and on it (a convention: given as paid in full, it could only have been paid before this plan's of the
             * day).
             */
            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(2)", name = "Amount of CES grant")
            @NotNull
            @PositiveOrZero
            @Builder.Default
            Money basicCesg = Money.ZERO;

            /**
             * The additional amount paid on it (CESA s. 5(4)), which takes the year's $100 or $50 from this plan's, its
             * own day's included, as the basic grant does.
             */
            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(4)", name = "Additional amount of grant")
            @NotNull
            @PositiveOrZero
            @Builder.Default
            Money additionalCesg = Money.ZERO;

            /**
             * Made by or on behalf of the subscriber, into another plan (T1E-OVP Part 3 line 4, "Contributions you
             * made"; s. 204.9(1)'s A); otherwise another subscriber's (line 5). Left out, another subscriber's.
             */
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "204.9(1) \"subscriber’s share of the excess amount\"",
                    name = "Subscriber’s share of the excess amount")
            boolean bySubscriber;
        }

        /** A refund of payments in respect of the beneficiary from another plan, made in the year. */
        @Value
        @Builder(toBuilder = true)
        @Jacksonized
        public static class OtherRefundOfPayments {

            @NotNull
            LocalDate date;

            @Given
            @NotNull
            @PositiveOrZero
            Money amount;

            /**
             * The part of it that returns the year's own contributions, so not counted in the year's $100 (CESR s.
             * 4(1)(c)(ii)). Left out, none.
             */
            @Statute(
                    act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                    section = "4(1)(c)(ii)",
                    name = "Annual contributions before age 16")
            @NotNull
            @PositiveOrZero
            @Builder.Default
            Money contributionsOfTheYear = Money.ZERO;

            /**
             * The part of it that returns contributions made before the year the beneficiary attains 16 (CESR s.
             * 4(1)(c)(i)). Left out, none.
             */
            @Statute(
                    act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                    section = "4(1)(c)(i)",
                    name = "Contributions before the year of 16")
            @NotNull
            @PositiveOrZero
            @Builder.Default
            Money contributionsBeforeYearOf16 = Money.ZERO;

            /**
             * Withdrawn by the subscriber, from another plan of theirs: a portion of their excess withdrawn (ITA s.
             * 204.91(1)(b)), as far as there is one when it's made; otherwise another subscriber's. Left out, another
             * subscriber's.
             */
            boolean bySubscriber;

            @SuppressWarnings({"unused", "ConstantValue"})
            @JsonIgnore
            @AssertTrue(message = "the contributions a refund returns must be within it")
            public boolean isContributionsReturnedWithin() {
                if (contributionsOfTheYear == null || contributionsBeforeYearOf16 == null || amount == null) {
                    return true;
                }
                return !contributionsOfTheYear.plus(contributionsBeforeYearOf16).isGreaterThan(amount);
            }
        }

        @Value
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Withdrawal {

            public enum Type {
                /** Educational Assistance Payment to enrolled beneficiary (T4A box 042, ITA s. 56(1)(q)). */
                EAP,
                /**
                 * A refund of contributions for post-secondary education: the grant is repaid on its assisted
                 * contributions as on any other where no beneficiary is eligible for an EAP (CESR s. 11(1)).
                 */
                PSE,
                /**
                 * A refund of contributions otherwise (CESR s. 11(1)'s repayment where no one is eligible for an EAP).
                 */
                NON_EDUCATIONAL_REFUND,
                /** Withdrawal of excess contributions to reduce Part X.4 tax (CESR s. 11(2) <= $4,000 exception). */
                EXCESS_WITHDRAWAL,
                /** Accumulated Income Payment to subscriber (T4A box 040, T1 line 13000 + T1172 Part X.5 20% tax). */
                AIP
            }

            @NotNull
            LocalDate date;

            @Given
            @NotNull
            @PositiveOrZero
            Money amount;

            @NotNull
            @Builder.Default
            Withdrawal.Type type = Withdrawal.Type.EAP;

            /** An EAP's: the program the beneficiary is enrolled in at the payment (s. 146.1(2)(g.1)(i)). */
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.1(1) \"qualifying educational program\"",
                    name = "Qualifying educational program")
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.1(1) \"specified educational program\"",
                    name = "Specified educational program")
            @NotNull
            @Builder.Default
            EducationalProgram program = EducationalProgram.QUALIFYING;

            /**
             * An EAP's in a qualifying educational program: the beneficiary has been enrolled in one throughout at
             * least 13 consecutive weeks in the 12-month period that ends at the payment (s. 146.1(2)(g.1)(ii)(A)(I)),
             * so its $8,000 doesn't limit it.
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(g.1)(ii)(A)(I)", name = "13 consecutive weeks")
            boolean enrolledThirteenConsecutiveWeeks;

            /**
             * A refund of contributions': the part of it that returns the year's own contributions, so not counted in
             * the year's $100 (CESR s. 4(1)(c)(ii)). Left out, none.
             */
            @Statute(
                    act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                    section = "4(1)(c)(ii)",
                    name = "Annual contributions before age 16")
            @NotNull
            @PositiveOrZero
            @Builder.Default
            Money contributionsOfTheYear = Money.ZERO;

            /**
             * A refund of contributions': the part of it that returns contributions made before the year the
             * beneficiary attains 16 (CESR s. 4(1)(c)(i)). Left out, none.
             */
            @Statute(
                    act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                    section = "4(1)(c)(i)",
                    name = "Contributions before the year of 16")
            @NotNull
            @PositiveOrZero
            @Builder.Default
            Money contributionsBeforeYearOf16 = Money.ZERO;

            /**
             * An accumulated income payment's: the fair market value of the property held in the plan immediately
             * before it, CESR s. 11(4)'s C, which bounds the grant and CLB accounts it makes repayable. Left out, the
             * property is taken as holding at least the balances the request gives, so both accounts are repaid whole.
             */
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Statute(
                    act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                    section = "11(4)",
                    name = "Grant and CLB repayment on an accumulated income payment")
            @PositiveOrZero
            @Nullable
            Money propertyFairMarketValue;

            public Optional<Money> findPropertyFairMarketValue() {
                return Optional.ofNullable(propertyFairMarketValue);
            }

            @SuppressWarnings({"unused", "ConstantValue"})
            @JsonIgnore
            @AssertTrue(message = "the property's fair market value is given for an accumulated income payment only")
            public boolean isFairMarketValueOfAnAip() {
                return propertyFairMarketValue == null || type == Type.AIP;
            }

            /** Whether it returns contributions (s. 146.1(1) "refund of payments"). */
            @JsonIgnore
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(1) \"refund of payments\"", name = "Refund of payments")
            public boolean isRefundOfPayments() {
                return type == Type.PSE || type == Type.NON_EDUCATIONAL_REFUND || type == Type.EXCESS_WITHDRAWAL;
            }

            @SuppressWarnings({"unused", "ConstantValue"})
            @JsonIgnore
            @AssertTrue(message = "the contributions a withdrawal returns must be a refund of contributions within it")
            public boolean isContributionsReturnedWithin() {
                if (contributionsOfTheYear == null || contributionsBeforeYearOf16 == null || amount == null) {
                    return true;
                }
                Money returned = contributionsOfTheYear.plus(contributionsBeforeYearOf16);
                return !returned.isPositive() || (isRefundOfPayments() && !returned.isGreaterThan(amount));
            }
        }

        /** The program a beneficiary paid an EAP is enrolled in at the payment, at a post-secondary institution. */
        public enum EducationalProgram {
            /** s. 146.1(1) "qualifying educational program": full-time (s. 146.1(2)(g.1)(i)(A)). */
            QUALIFYING,
            /** s. 146.1(1) "specified educational program": part-time, the beneficiary 16 or older ((i)(B)). */
            SPECIFIED
        }

        /** An educational assistance payment outside this year's withdrawals, for the limits' periods. */
        @Value
        @Builder(toBuilder = true)
        @Jacksonized
        public static class OtherEap {

            @NotNull
            LocalDate date;

            @Given
            @NotNull
            @PositiveOrZero
            Money amount;
        }
    }

    @Builder(toBuilder = true)
    record RespResponse(
            Engine engine,
            Year year,
            PlanLimits planLimits,
            Grants grants,
            EapApportionment eapApportionment,
            OverContributionTax overContributionTax,
            AipTax aipTax,
            List<Warning> warnings)
            implements Warned<RespResponse> {

        @Override
        public RespResponse withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static RespResponseBuilder builder() {
            return new RespResponseBuilder().warnings(List.of());
        }

        public RespResponse {
            requireNonNull(engine);
            requireNonNull(year);
            requireNonNull(planLimits);
            requireNonNull(grants);
            requireNonNull(eapApportionment);
            requireNonNull(overContributionTax);
            requireNonNull(aipTax);
            warnings = List.copyOf(warnings);
        }
    }

    /**
     * Plan contribution and termination limits (ITA ss. 146.1(2)(i), 204.9(1)).
     *
     * @param contributionsInYear this plan's contributions of the year (the request's {@code contributions}), not
     *     the other plans'
     * @param lifetimeContributionsEnd every contribution for the beneficiary to the year's end, every subscriber's
     *     into every plan: {@code priorLifetimeContributions}, {@code contributions} and {@code otherContributions}
     */
    @Builder(toBuilder = true)
    record PlanLimits(
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(1) \"contribution\"", name = "Contribution")
            Money contributionsInYear,

            @Statute(act = Act.INCOME_TAX_ACT, section = "204.9(1)", name = "RESP lifetime limit")
            Money lifetimeContributionsEnd,

            @Statute(act = Act.INCOME_TAX_ACT, section = "204.9(1) \"excess amount\"", name = "Excess amount")
            Money remainingLifetimeRoom,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(h)", name = "Contribution period") @Nullable
            Year contributionPeriodEnd,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(i)", name = "RESP termination deadline") @Nullable
            Year terminationYear,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(h)", name = "Contribution period")
            boolean withinContributionPeriod,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(g.1)(ii)(A)(II)", name = "EAP 12-month limit")
            Money eapTwelveMonthLimit,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(2)(g.1)(ii)(B)", name = "EAP 13-week limit")
            Money eapThirteenWeekLimit) {

        public PlanLimits {
            requireNonNull(contributionsInYear);
            requireNonNull(lifetimeContributionsEnd);
            requireNonNull(remainingLifetimeRoom);
            requireNonNull(eapTwelveMonthLimit);
            requireNonNull(eapThirteenWeekLimit);
        }
    }

    /** Federal CESG (Basic + Additional), Canada Learning Bond, and provincial grants for the year. */
    @Builder(toBuilder = true)
    record Grants(
            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(3)", name = "Unused CES grant room")
            Money basicCesgRoomAvailable,

            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(2)", name = "Amount of CES grant")
            @Statute(
                    act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                    section = "4(1)",
                    name = "CES grant on a contribution not withdrawn")
            Money basicCesg,

            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(4)", name = "Additional amount of grant")
            Money additionalCesg,

            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(10)", name = "Lifetime CESG cap")
            Money totalCesg,

            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(2)", name = "Amount of Canada Learning Bond")
            Money clb,

            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "15", name = "CLB administrative fee")
            Money clbAdminFee,

            @Planner Money provincialGrant,
            @Planner Money totalGrants,

            @Statute(
                    act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                    section = "1 \"assisted contribution\"",
                    name = "Assisted contribution")
            Money assistedContributions,

            @Planner Money contributionForFullBasicCesg,

            @Statute(
                    act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                    section = "4(1)(c)(ii)",
                    name = "Annual contributions before age 16")
            int yearsWithMin100BeforeAge16End,

            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(3)", name = "Unused CES grant room")
            Money unusedBasicCesgRoomEnd,

            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "5(10)", name = "Lifetime CESG cap")
            Money lifetimeCesgEnd,

            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_ACT, section = "6(2)", name = "Amount of Canada Learning Bond")
            Money lifetimeClbEnd) {

        public Grants {
            requireNonNull(basicCesgRoomAvailable);
            requireNonNull(basicCesg);
            requireNonNull(additionalCesg);
            requireNonNull(totalCesg);
            requireNonNull(clb);
            requireNonNull(clbAdminFee);
            requireNonNull(provincialGrant);
            requireNonNull(totalGrants);
            requireNonNull(assistedContributions);
            requireNonNull(contributionForFullBasicCesg);
            requireNonNull(unusedBasicCesgRoomEnd);
            requireNonNull(lifetimeCesgEnd);
            requireNonNull(lifetimeClbEnd);
        }
    }

    /** EAP apportionment across CLB, CESG, provincial grants and income (CESR s. 10), and grant repayments (s. 11). */
    @Builder(toBuilder = true)
    record EapApportionment(
            @FormLine(
                    form = T4A,
                    line = "042",
                    name = "RESP educational assistance payments",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.1(1) \"educational assistance payment\"",
                    name = "Educational assistance payment")
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(7)", name = "Educational assistance payments in income")
            Money totalEap,

            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "10(1)", name = "EAP CLB portion")
            Money clbPortion,

            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "10(2)", name = "EAP CESG portion")
            Money cesgPortion,

            @Planner Money provincialGrantPortion,

            @Statute(
                    act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                    section = "10(2.1)",
                    name = "EAP accumulated income portion")
            Money incomePortion,

            @Statute(
                    act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                    section = "11(1)",
                    name = "CESG repayment on non-educational withdrawal")
            @Statute(
                    act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                    section = "11(4)",
                    name = "Grant and CLB repayment on an accumulated income payment")
            @Statute(act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS, section = "11(3)", name = "Repayment events")
            Money grantRepayment,

            @Statute(
                    act = Act.CANADA_EDUCATION_SAVINGS_REGULATIONS,
                    section = "11(4)",
                    name = "Grant and CLB repayment on an accumulated income payment")
            Money clbRepayment) {

        public EapApportionment {
            requireNonNull(totalEap);
            requireNonNull(clbPortion);
            requireNonNull(cesgPortion);
            requireNonNull(provincialGrantPortion);
            requireNonNull(incomePortion);
            requireNonNull(grantRepayment);
            requireNonNull(clbRepayment);
        }
    }

    /** Form T1E-OVP (ITA s. 204.91): monthly month-end excess and 1% tax. */
    @Builder(toBuilder = true)
    record OverContributionTax(
            List<MonthExcess> months,

            @FormLine(
                    form = T1E_OVP,
                    line = "Area 3 line 3",
                    name = "Total of your share of the excess contributions",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "204.9(1) \"subscriber’s gross cumulative excess\"",
                    name = "Subscriber’s gross cumulative excess")
            Money totalExcess,

            @FormLine(
                    form = T1E_OVP,
                    line = "Area 3 line 5",
                    name = "Tax payable on RESP excess contributions for the year",
                    precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "204.91(1)", name = "Tax payable on RESP excess contributions")
            Money tax,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "204.9(1) \"subscriber’s gross cumulative excess\"",
                    name = "Subscriber’s gross cumulative excess")
            Money yearEndExcess) {

        public OverContributionTax {
            months = List.copyOf(months);
            requireNonNull(totalExcess);
            requireNonNull(tax);
            requireNonNull(yearEndExcess);
        }
    }

    @Builder(toBuilder = true)
    record MonthExcess(
            Month month,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "204.9(1) \"subscriber’s gross cumulative excess\"",
                    name = "Subscriber’s gross cumulative excess")
            Money monthEndExcess) {

        public MonthExcess {
            requireNonNull(month);
            requireNonNull(monthEndExcess);
        }
    }

    /** Form T1172 (ITA s. 204.94): Part X.5 20% additional tax on Accumulated Income Payments (T1 line 41800). */
    @Builder(toBuilder = true)
    record AipTax(
            @FormLine(form = T4A, line = "040", name = "RESP accumulated income payments", precision = Precision.CENTS)
            @FormLine(form = T1172, line = "68270", name = "Total of all AIPs received", precision = Precision.CENTS)
            @FormLine(
                    form = T1172,
                    line = "68280",
                    name = "Total of all AIPs received (Part B)",
                    precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.1(1) \"accumulated income payment\"",
                    name = "Accumulated income payment")
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.1(7.1)", name = "Accumulated income payments in income")
            Money totalAip,

            @FormLine(
                    form = T1172,
                    line = "7",
                    name = "Amount of AIPs reduced by RRSP contributions",
                    precision = Precision.CENTS)
            Money rrspRolloverReduction,

            @FormLine(
                    form = T1172,
                    line = "8",
                    name = "Amount of AIPs subject to the additional tax",
                    precision = Precision.CENTS)
            Money taxableAip,

            @FormLine(form = T1172, line = "10", name = "Additional tax on AIPs", precision = Precision.CENTS)
            @FormLine(form = T1172, line = "13", name = "Additional tax on AIPs (Part B)", precision = Precision.CENTS)
            @FormLine(form = T1, line = "41800", name = "Special taxes", precision = Precision.CENTS)
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "204.94(2)",
                    name = "Additional tax on accumulated income payments")
            Money additionalTax) {

        public AipTax {
            requireNonNull(totalAip);
            requireNonNull(rrspRolloverReduction);
            requireNonNull(taxableAip);
            requireNonNull(additionalTax);
        }
    }
}
