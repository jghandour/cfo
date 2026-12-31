package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;

public interface PersonalTaxRules {

    TablesUsed tablesUsed(Year year);

    Money oasRecoveryThreshold(Year year, InflationIndex inflation);

    /** ITA s. 180.2(2): at most the OAS benefits in the adjusted income; the tax calculation's own rule. */
    Money oasRecoveryTax(Year year, InflationIndex inflation, Money adjustedIncome, Money benefits);

    /**
     * ITA s. 180.2(3)–(4): monthly recovery tax withheld from an OAS payment, from the base taxation year's adjusted
     * income and threshold, capped at {@code monthlyPayment}.
     */
    Money oasRecoveryWithholding(
            Year baseYear, InflationIndex inflation, Money baseYearAdjustedIncome, Money monthlyPayment);

    /** The rate net capital losses are carried at. */
    Rate capitalGainsInclusionRate(Year year);

    int donationCarryForwardYears(Year year);

    int minimumTaxCarryForwardYears(Year year);

    /** s. 118(1)(b)(ii)(D), (b.1), (d): the age from which a dependant is an adult ("under 18"). */
    int adultFromAge(Year year);

    /**
     * s. 118(1)(b)(ii)(D), (b.1), (d): the age from which a dependant is an adult across the published rules where no
     * year is asked.
     */
    int adultFromAge();

    /** s. 118(3), (7) "pension income": the age from which a RRIF's payments and an annuity's are pension income. */
    int pensionIncomeFromAge(Year year);

    /** s. 122.72(2): a month's Canada workers benefit advance under this is paid with the rest in the first month. */
    Money workersBenefitAdvanceSinglePaymentBelow(Year year);

    /** s. 118(1.1) F: the unreduced maximum basic personal amount for the year. */
    Money basicPersonalAmountMax(Year year, InflationIndex inflation);

    /** s. 118.3(1) B: the base disability amount for the year. */
    Money disabilityAmount(Year year, InflationIndex inflation);

    /** s. 118.05(3): the home buyers' amount for the year ($10,000, not indexed). */
    Money homeBuyersAmount(Year year);

    /** {@link ProvincialTax#ownSpouseOrDependantChoice}. */
    boolean ownSpouseOrDependantChoice(Province province);

    /** {@link ProvincialTax#spouseAmountRefused}. */
    Optional<String> provincialSpouseAmountRefused(
            Province province, ProvincialClaims claims, int person, boolean rightsOrThings);

    /** {@link ProvincialTax#eligibleDependantRefused}. */
    Optional<String> provincialEligibleDependantRefused(
            Province province, ProvincialClaims claims, int dependant, boolean rightsOrThings);

    /**
     * A request's claims of a province's like credits for a spouse or an eligible dependant, as its rules refuse them
     * before the returns are worked.
     *
     * @param incomes      each person's, as worked before the claims
     * @param dependants   the request's, in its order
     * @param adultFromAge {@link #adultFromAge}, where the request has dependants
     */
    @Builder(toBuilder = true)
    record ProvincialClaims(
            PersonalTaxRequest request,
            Map<PersonId, TaxpayerIncome> incomes,
            List<ClaimedDependant> dependants,
            int adultFromAge) {

        public ProvincialClaims {
            requireNonNull(request);
            incomes = Collections.unmodifiableMap(new LinkedHashMap<>(incomes));
            dependants = List.copyOf(dependants);
        }
    }

    /**
     * The province's own form lines for its like credit {@code credit}: what an election of it is named after in
     * {@code elections[]}.
     */
    String provincialFormLines(Province province, LikeCredit credit);

    /** A province's credit like a federal one an election claims. */
    enum LikeCredit {
        /** s. 118(1)(a)'s. */
        SPOUSE_AMOUNT,
        /** s. 118(1)(b)'s. */
        ELIGIBLE_DEPENDANT_AMOUNT,
        /** s. 118.3(1)'s, the person's own. */
        DISABILITY_AMOUNT,
        /** s. 118.3(2)'s, a dependant's transferred. */
        DEPENDANT_DISABILITY_AMOUNT,
        /** s. 118.2's. */
        MEDICAL_EXPENSE_AMOUNT,
        /** s. 118(3)'s. */
        PENSION_AMOUNT,
        /** s. 118.7's, the CPP contributions' and the EI premiums'. */
        CPP_EI_AMOUNTS,
        /** s. 118.01's. */
        ADOPTION_EXPENSES
    }

    /** s. 20(11)(b): the part of foreign income from property whose foreign tax isn't deducted. */
    Rate foreignPropertyIncomeLimitRate(Year year);

    /** s. 110(1)(f)(i): the U.S. social security benefits' exempt share (the convention's Art. XVIII(5)(a)). */
    Rate usSocialSecurityExemptRate(Year year);

    /** A business's T2125 for {@code year}: {@link T2125Lines#of} with the year's s. 67.1 shares. */
    T2125Lines t2125(Year year, PersonalTaxRequest.T2125 form);

    /** s. 82(1)(b)(ii). */
    Rate eligibleDividendGrossUpRate(Year year);

    /** s. 82(1)(b)(i). */
    Rate nonEligibleDividendGrossUpRate(Year year);

    /** s. 117(2); brackets count from 1. */
    Money bracketTop(Year year, InflationIndex inflation, int bracket);

    Money provincialBracketTop(Province province, Year year, InflationIndex inflation, int bracket);

    TablesUsed provincialTablesUsed(Province province, Year year);
}
