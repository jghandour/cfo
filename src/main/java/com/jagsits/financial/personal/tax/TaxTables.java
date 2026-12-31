package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Fraction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.Amounts;
import com.jagsits.financial.common.reference.Indexable;
import com.jagsits.financial.common.reference.Indexing;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.common.reference.Unrounded;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.List;
import java.util.stream.IntStream;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * The parts of reference/tax/personal/<year>/<jurisdiction>.json the engine uses: the Form 428 core every jurisdiction
 * has with the arithmetic its return does on it, the federal rules and each province's own programmes. A later year's
 * are indexed except the amounts the file marks not indexed.
 */
interface TaxTables extends ReferenceFile {

    List<Bracket> getBrackets();

    Rate getCreditRate();

    Credits getCredits();

    DividendTaxCredit getDividendTaxCredit();

    /** Split income's rate (T1206 Chart C's high rate). */
    default Rate topRate() {
        return getBrackets().getLast().getRate();
    }

    /**
     * A share of each gross-up, the amount s. 82(1)(b)(i) or (ii) adds to income (s. 121; each province's Act): the
     * dividends' taxable amounts less the dividends.
     */
    default Money dividendCredit(Year year, Money eligibleGrossUp, Money nonEligibleGrossUp) {
        var dtc = getDividendTaxCredit();
        return eligibleGrossUp
                .times(dtc.getEligible().grossUpCreditRate(year))
                .plus(nonEligibleGrossUp.times(dtc.getNonEligible().grossUpCreditRate(year)))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * The tax on income by the brackets, each band on its own as the Acts add them (s. 117(2), each province's Act),
     * unrounded: a formula's working figure (the returns' worksheets, T4127's withholding), written at its line. A
     * province may index some starts and not others: past a fixed one the bands overlap and income there is taxed at
     * both rates, as the Act reads.
     */
    default WorkingMoney workingBracketTax(WorkingMoney income) {
        return WorkingMoney.bracketTax(income, getBrackets(), Bracket::getFrom, Bracket::getRate);
    }

    /**
     * The tax on income as the return's chart has the filer write it (Schedule 1 Part A, each province's Form 428 Part
     * A): the tax up to the start of the column the income is in (the chart's printed figure, to the cent), plus the
     * amount above that start at the column's rate (written to the cent), the bands' own arithmetic otherwise
     * ({@link #workingBracketTax}). The column is the highest start the income is "more than": where indexed starts
     * pass a fixed one, its rate is every band's covering it.
     */
    default Money chartTax(Money income) {
        return WorkingMoney.chartTax(income, getBrackets(), Bracket::getFrom, Bracket::getRate);
    }

    Rate splitIncomeRate();

    /** What a trust other than a graduated rate estate's gifts past the first tier are credited at. */
    Rate trustDonationRate();

    @Value
    @With
    @Builder
    class Federal implements TaxTables, Indexable<Federal> {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Year taxYear;

        @Builder.Default
        List<Bracket> brackets = List.of();

        Rate creditRate;
        Credits credits;
        DividendTaxCredit dividendTaxCredit;
        /**
         * The provinces' dividend tax credits are on the same grossed-up amount.
         */
        DividendGrossUp dividendGrossUp;

        OasRecovery oasRecovery;
        MinimumTax minimumTax;
        int donationCarryForwardYears;

        /** ITA s. 111(1.1)(b)(i): the most of a pre-1986 capital loss balance a year deducts off other income. */
        Money pre1986CapitalLossLimit;

        Rate capitalGainsInclusionRate;
        Rate pensionSplitMaximumShare;
        /** ITA s. 110.7(1)(b)(i). */
        Rate northernResidentsIncomeRate;

        /** Canada–U.S. Tax Convention Art. XVIII(5)(a): the share of a U.S. social security benefit exempt. */
        Rate usSocialSecurityExemptRate;

        /** ITA s. 110(1)(h). */
        Rate usSocialSecurityDeductionRate;

        /** ITA s. 67.1(1): what a business deducts of the food, beverages and entertainment it paid (T2125 line 8523). */
        Rate mealsAndEntertainmentDeductibleShare;

        /** ITA s. 67.1(1.1), (5) "specified percentage": of a long-haul truck driver's food and beverages. */
        Rate longHaulTruckDriverMealsDeductibleShare;

        ForeignTaxCredit foreignTaxCredit;
        TopUpCredit topUpCredit;
        ChildCare childCare;
        CanadaWorkersBenefit workersBenefit;
        MedicalExpenseSupplement medicalExpenseSupplement;

        Indexing indexing;

        /**
         * The indexed amounts before rounding, which the next year is indexed from (ITA s. 117.1(1)(a), "but for
         * subsection (3)"); the OAS recovery threshold is the published one.
         */
        Unrounded unrounded;

        /** s. 127.53(1)(b): the first dollar amount in s. 117(2)(d), the start of the fourth bracket. */
        public Money minimumTaxExemption() {
            return brackets.get(minimumTax.getBasicExemptionBracket() - 1).getFrom();
        }

        @Override
        public Rate splitIncomeRate() {
            return topRate();
        }

        /** ITA s. 118.1(3) D (a): C, the highest individual percentage (s. 248(1)), the top bracket's rate. */
        @Override
        public Rate trustDonationRate() {
            return topRate();
        }

        /** s. 117.1(1), (3): from the amounts before rounding, to the dollar, half up. */
        @Override
        public Federal indexed(Factor factor) {
            return unrounded.indexed(this::map, indexing, factor);
        }

        /** s. 117.1(1): rounded to three decimals. */
        @Override
        public Factor yearlyFactor(Factor ratio) {
            return indexing.yearlyFactor(ratio);
        }

        private Federal map(Amounts f) {
            return withBrackets(Bracket.map(brackets, f))
                    .withCredits(credits.map(f.in("credits")))
                    .withOasRecovery(
                            oasRecovery.withThreshold(f.at("oasRecovery.threshold", oasRecovery.getThreshold())))
                    .withWorkersBenefit(workersBenefit.map(f.in("workersBenefit")))
                    .withMedicalExpenseSupplement(medicalExpenseSupplement.map(f.in("medicalExpenseSupplement")));
        }
    }

    /**
     * ITA s. 63(3): the child care expense deduction limits and ages; not indexed (s. 117.1 doesn't list s. 63).
     */
    @Value
    @With
    @Builder
    class ChildCare {
        int eligibleThroughAge;
        int youngChildUnderAge;
        Money disabledAmount;
        Money youngChildAmount;
        Money otherChildAmount;
        Fraction earnedIncomeLimitShare;
        int periodicWeeksDivisor;
    }

    /**
     * ITA s. 122.7(2) and (3): the amounts s. 117.1(2)(p) to (r) index (the maxima, the thresholds the phase-outs start
     * at, the secondary earner exemption); the rates and the working income thresholds are the statute's.
     */
    @Value
    @With
    @Builder
    class CanadaWorkersBenefit {
        Rate phaseInRate;
        Money workingIncomeThreshold;
        Money singleMax;
        Money familyMax;
        Rate phaseOutRate;
        Money singleThreshold;
        Money familyThreshold;
        Money secondaryEarnerExemption;
        Money disabilityMax;
        Money disabilityWorkingIncomeThreshold;
        Money disabilitySingleThreshold;
        Money disabilityFamilyThreshold;
        Rate disabilityBothPhaseOutRate;

        /**
         * s. 122.72(2): a month's advance under this is paid with the rest in the first month specified (s. 122.72(3));
         * the Act's figure, not indexed (s. 117.1(2) lists no s. 122.72 amount).
         */
        Money advanceSinglePaymentBelow;

        /** s. 122.7(1) "eligible individual" (a): 19 or older at the end of the year. */
        int eligibleFromAge;

        /** s. 122.7(1) "eligible dependant" (b): under 19 at the end of the year. */
        int dependantUnderAge;

        CanadaWorkersBenefit map(Amounts f) {
            return withSingleMax(f.at("singleMax", singleMax))
                    .withFamilyMax(f.at("familyMax", familyMax))
                    .withSingleThreshold(f.at("singleThreshold", singleThreshold))
                    .withFamilyThreshold(f.at("familyThreshold", familyThreshold))
                    .withSecondaryEarnerExemption(f.at("secondaryEarnerExemption", secondaryEarnerExemption))
                    .withDisabilityMax(f.at("disabilityMax", disabilityMax))
                    .withDisabilitySingleThreshold(f.at("disabilitySingleThreshold", disabilitySingleThreshold))
                    .withDisabilityFamilyThreshold(f.at("disabilityFamilyThreshold", disabilityFamilyThreshold));
        }
    }

    /**
     * ITA s. 122.51: the amounts s. 117.1(2)(n), (o) index (A's maximum, (c)'s income floor and B's threshold); the
     * rates and the age are the Act's.
     */
    @Value
    @With
    @Builder
    class MedicalExpenseSupplement {
        Money maximum;
        Money incomeFloor;
        Money incomeThreshold;
        Rate rate;
        Rate reductionRate;
        int fromAge;

        MedicalExpenseSupplement map(Amounts f) {
            return withMaximum(f.at("maximum", maximum))
                    .withIncomeFloor(f.at("incomeFloor", incomeFloor))
                    .withIncomeThreshold(f.at("incomeThreshold", incomeThreshold));
        }
    }

    /** Form T691; federal.json's notes give the lines. */
    @Value
    @With
    @Builder
    class MinimumTax {
        Rate taxRate;
        /** The bracket (from 1) whose start is the basic exemption (Federal.minimumTaxExemption). */
        int basicExemptionBracket;

        /** ITA s. 127.52(1)(d.1): 3/10 of capital gains on gifts of publicly listed securities. */
        Rate giftedSecuritiesInclusionRate;

        Rate deductionsDisallowedShare;

        Rate creditsAllowedShare;
        Rate donationCreditAllowedShare;
        Rate foreignTaxAllowedShare;

        int carryForwardYears;
    }

    @Value
    @Builder
    class ForeignTaxCredit {
        Rate propertyIncomeLimitRate;
    }

    @Value
    @With
    @Builder
    class Bracket {
        Money from;
        Rate rate;
        boolean indexed;

        Bracket map(Amounts f) {
            return indexed ? withFrom(f.at("from", from)) : this;
        }

        static List<Bracket> map(List<Bracket> brackets, Amounts f) {
            return IntStream.range(0, brackets.size())
                    .mapToObj(i -> brackets.get(i).map(f.in("brackets", i)))
                    .toList();
        }
    }

    @Value
    @With
    @Builder
    class Credits {
        CreditAmount basicPersonal;
        Age age;
        int pensionIncomeFromAge;

        Money pensionIncomeMax;
        boolean pensionIncomeMaxIndexed;
        /** Up to employment income; zero where a province has none. */
        Money canadaEmployment;

        Spouse spouse;
        Money disability;
        DisabilitySupplement disabilitySupplement;
        /** For each eligible child (ITA s. 118.01(2) B(a)). */
        Money adoptionExpensesMax;
        /** s. 118.05(3)'s $10,000, not indexed; zero where a province has none. */
        Money homeBuyersAmount;
        /**
         * ITA s. 118.81(a) A(ii) D: the most of the year's fees whose credit transfers, $5,000, not indexed; zero where a
         * province has none to transfer.
         */
        Money tuitionTransferMax;

        Money medicalExpenseThreshold;

        Rate medicalExpenseIncomeRate;
        /** s. 118.2(2)(b.1) per-patient attendant care cap ($10,000 federal; indexed where a province indexes it). */
        Money medicalAttendantCareCap;
        /** s. 118.2(2)(b.1) per-patient cap when the claiming taxpayer dies in the year ($20,000 federal). */
        Money medicalAttendantCareDeathCap;

        boolean medicalAttendantCareCapIndexed;
        /** Per-dependant cap on other-dependant medical expenses (s. 118.2(1) D and provincial counterparts); null if uncapped. */
        @Nullable
        Money medicalDependantCap;

        Donations donations;
        Caregiver caregiver;

        Credits map(Amounts f) {
            var mapped = withBasicPersonal(basicPersonal.map(f.in("basicPersonal")))
                    .withAge(age.map(f.in("age")))
                    .withCanadaEmployment(f.at("canadaEmployment", canadaEmployment))
                    .withSpouse(spouse.map(f.in("spouse")))
                    .withDisability(f.at("disability", disability))
                    .withDisabilitySupplement(disabilitySupplement.map(f.in("disabilitySupplement")))
                    .withAdoptionExpensesMax(f.at("adoptionExpensesMax", adoptionExpensesMax))
                    .withMedicalExpenseThreshold(f.at("medicalExpenseThreshold", medicalExpenseThreshold))
                    .withCaregiver(caregiver.map(f.in("caregiver")));
            if (medicalAttendantCareCapIndexed) {
                mapped = mapped.withMedicalAttendantCareCap(f.at("medicalAttendantCareCap", medicalAttendantCareCap))
                        .withMedicalAttendantCareDeathCap(
                                f.at("medicalAttendantCareDeathCap", medicalAttendantCareDeathCap));
            }
            if (medicalDependantCap != null) {
                mapped = mapped.withMedicalDependantCap(f.at("medicalDependantCap", medicalDependantCap));
            }
            if (pensionIncomeMaxIndexed) {
                mapped = mapped.withPensionIncomeMax(f.at("pensionIncomeMax", pensionIncomeMax));
            }
            if (donations.isFirstTierIndexed()) {
                mapped = mapped.withDonations(
                        donations.withFirstTier(f.at("donations.firstTier", donations.getFirstTier())));
            }
            return mapped;
        }
    }

    /**
     * A credit's base amount: flat, or phased out on the claimant's income from max down to min over a bracket
     * (federal).
     */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonSubTypes({
        @JsonSubTypes.Type(value = CreditAmount.Flat.class, name = "FLAT"),
        @JsonSubTypes.Type(value = CreditAmount.PhasedOut.class, name = "PHASED_OUT")
    })
    sealed interface CreditAmount permits CreditAmount.Flat, CreditAmount.PhasedOut {

        Money at(WorkingMoney income, List<Bracket> brackets);

        default Money at(Money income, List<Bracket> brackets) {
            return at(income.toWorking(), brackets);
        }

        CreditAmount map(Amounts f);

        @Value
        @With
        @Builder
        class Flat implements CreditAmount {
            Money amount;

            @Override
            public Money at(WorkingMoney income, List<Bracket> brackets) {
                return amount;
            }

            @Override
            public Flat map(Amounts f) {
                return withAmount(f.at("amount", amount));
            }
        }

        /**
         * ITA s. 118(1.1) E: from the start of {@code phasedOutOverBracket} (from 1; s. 117(2)(d)'s, the fourth) to the
         * next one's.
         */
        @Value
        @Builder(toBuilder = true)
        class PhasedOut implements CreditAmount {
            Money max;
            Money min;
            int phasedOutOverBracket;

            @Override
            public Money at(WorkingMoney income, List<Bracket> brackets) {
                Money phaseOutFrom = brackets.get(phasedOutOverBracket - 1).getFrom();
                if (!income.isGreaterThan(phaseOutFrom.toWorking())) {
                    return max;
                }
                Money phaseOutTo = brackets.get(phasedOutOverBracket).getFrom();
                if (!income.isLessThan(phaseOutTo.toWorking())) {
                    return min;
                }
                // Line 30000's worksheet, its result written to the cent.
                return max.toWorking()
                        .minus(max.minus(min)
                                .toWorking()
                                .proRata(income.minus(phaseOutFrom.toWorking()), phaseOutTo.minus(phaseOutFrom)))
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            }

            @Override
            public PhasedOut map(Amounts f) {
                return toBuilder().max(f.at("max", max)).min(f.at("min", min)).build();
            }
        }
    }

    /** ITA s. 118.3(1) C and provincial counterparts: supplement for under-18, reduced past careExpenseThreshold. */
    @Value
    @With
    @Builder
    class DisabilitySupplement {
        Money amount;
        Money careExpenseThreshold;
        int underAge;

        DisabilitySupplement map(Amounts f) {
            return withAmount(f.at("amount", amount))
                    .withCareExpenseThreshold(f.at("careExpenseThreshold", careExpenseThreshold));
        }
    }

    /**
     * The first tier at creditRate, the rest at aboveFirstTierRate, or at highIncomeRate (federal; zero where a
     * province has none) on the part up to taxable income above the top bracket threshold; claims are limited to
     * netIncomeLimitShare × net income.
     */
    @Value
    @With
    @Builder
    class Donations {
        Money firstTier;
        boolean firstTierIndexed;

        Rate aboveFirstTierRate;

        @Nullable
        Rate highIncomeRate;

        /**
         * A province's, on all past the first tier, for a trust other than a graduated rate estate; federally the top
         * bracket's rate (Federal.trustDonationRate), so none.
         */
        @Nullable
        Rate trustAboveFirstTierRate;

        Rate netIncomeLimitShare;
        /** ITA s. 118.1(1). */
        Rate atDeathNetIncomeLimitShare;
    }

    @Value
    @With
    @Builder
    class Caregiver {
        int adultFromAge;
        /**
         * Whether an infirm spouse is among those the adults' amount is for (federal: s. 118(1)(d)(ii)(A)).
         */
        boolean infirmSpouse;

        InfirmAdult infirmAdult;
        Money infirmChildUnder18;

        Caregiver map(Amounts f) {
            return withInfirmAdult(infirmAdult.map(f.in("infirmAdult")))
                    .withInfirmChildUnder18(f.at("infirmChildUnder18", infirmChildUnder18));
        }
    }

    /**
     * The amount for an infirm adult dependant, given one of two ways, each amount indexed on its own: a maximum less
     * the dependant's income over reducedWhenIncomeExceeds (federal: s. 118(1)(d)), or a base less the greater of that
     * income and reducedWhenIncomeExceeds, the floor (a province's statute that gives it so; its file says which).
     */
    @Value
    @With
    @Builder
    class InfirmAdult {
        @Nullable
        Money amount;

        @Nullable
        Money base;

        Money reducedWhenIncomeExceeds;

        /** For a dependant with {@code income}, at least nil. */
        Money at(Money income) {
            if (base != null) {
                return base.minus(income.max(reducedWhenIncomeExceeds)).atLeastZero();
            }
            return requireNonNull(amount)
                    .minus(income.minus(reducedWhenIncomeExceeds).atLeastZero())
                    .atLeastZero();
        }

        InfirmAdult map(Amounts f) {
            return withAmount(amount == null ? null : f.at("amount", amount))
                    .withBase(base == null ? null : f.at("base", base))
                    .withReducedWhenIncomeExceeds(f.at("reducedWhenIncomeExceeds", reducedWhenIncomeExceeds));
        }
    }

    /**
     * The spouse amount and the amount for an eligible dependant, the same formula (s. 118(1)(a), (b)): base (federal: the claimant's basic personal amount on their income; else flat), with
     * infirmAddition for an infirm dependant, less the spouse's or dependant's income over
     * reducedWhenDependantIncomeExceeds (federal: all of it).
     */
    @Value
    @With
    @Builder
    class Spouse {
        CreditAmount base;
        Money reducedWhenDependantIncomeExceeds;
        Money infirmAddition;

        Money amount(Money claimantIncome, Money dependantIncome, Money addition, List<Bracket> brackets) {
            return base.at(claimantIncome, brackets)
                    .plus(addition)
                    .minus(dependantIncome
                            .minus(reducedWhenDependantIncomeExceeds)
                            .atLeastZero())
                    .atLeastZero();
        }

        Spouse map(Amounts f) {
            return withBase(base.map(f.in("base")))
                    .withReducedWhenDependantIncomeExceeds(
                            f.at("reducedWhenDependantIncomeExceeds", reducedWhenDependantIncomeExceeds))
                    .withInfirmAddition(f.at("infirmAddition", infirmAddition));
        }
    }

    @Value
    @With
    @Builder
    class Age {
        int fromAge;

        Money amount;
        Money incomeThreshold;
        Rate reductionRate;

        Age map(Amounts f) {
            return withAmount(f.at("amount", amount)).withIncomeThreshold(f.at("incomeThreshold", incomeThreshold));
        }
    }

    @Value
    @With
    @Builder
    class OasRecovery {
        @FormLine(
                form = Form.T1_FEDERAL_WORKSHEET,
                line = "23500 line 16",
                name = "OAS benefits base amount",
                precision = Precision.CENTS)
        Money threshold;

        Rate rate;

        /** ITA s. 180.2(2): at most the OAS benefits in income (A(a)); line 42200, written to the cent. */
        @FormLine(
                form = Form.T1_FEDERAL_WORKSHEET,
                line = "23500 line 19",
                name = "OAS benefits repayment",
                precision = Precision.CENTS)
        Money tax(Money adjustedIncome, Money benefits) {
            return adjustedIncome
                    .atLeastZero()
                    .minus(threshold)
                    .atLeastZero()
                    .times(rate)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .min(benefits);
        }

        /**
         * ITA s. 180.2(3)–(4): monthly withholding on an OAS payment from the base taxation year's adjusted income
         * (15% of the excess over the base year's threshold divided by 12, capped at the monthly payment).
         */
        Money monthlyWithholding(Money baseYearAdjustedIncome, Money monthlyPayment) {
            return baseYearAdjustedIncome
                    .atLeastZero()
                    .minus(threshold)
                    .atLeastZero()
                    .times(rate)
                    .dividedBy(BigDecimal.valueOf(12))
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .min(monthlyPayment);
        }
    }

    /**
     * ITA s. 118(11): (A − B × C) × D, A the credits deducted at the lowest rate plus the donation credit up to
     * donationsUpTo × that rate, B × C that rate on the first bracket's threshold, D the rate here.
     */
    @Value
    @Builder
    class TopUpCredit {
        Rate rate;
        Money donationsUpTo;
        Year lastYear;
    }

    @Value
    @Builder
    class DividendTaxCredit {
        DividendRate eligible;
        DividendRate nonEligible;
    }

    @Value
    @Builder
    class DividendGrossUp {
        Rate eligibleRate;
        Rate nonEligibleRate;
    }

    @Value
    @Builder
    class DividendRate {
        /** Of the gross-up, not of the taxable amount. */
        Rate grossUpCreditRate;

        @Builder.Default
        List<DividendRateChange> changes = List.of();

        /** A loop, not a stream: asked for every kind of dividend in every tax calculation. */
        Rate grossUpCreditRate(Year year) {
            DividendRateChange latest = null;
            for (int i = 0; i < changes.size(); i++) {
                var change = changes.get(i);
                if (!change.getFromYear().isAfter(year)
                        && (latest == null || change.getFromYear().isAfter(latest.getFromYear()))) {
                    latest = change;
                }
            }
            return latest == null ? grossUpCreditRate : latest.getGrossUpCreditRate();
        }
    }

    @Value
    @Builder
    class DividendRateChange {
        Year fromYear;
        Rate grossUpCreditRate;
    }
}
