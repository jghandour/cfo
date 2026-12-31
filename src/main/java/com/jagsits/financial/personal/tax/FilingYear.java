package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Election;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.solver.Convergence;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A household's year as {@link ElectingPersonalTaxEngine} chooses its elections and the pure engine files them
 * ({@link PersonalTaxEngine.HouseholdYear} plus what the electing engine's steps leave on it). Every election is on
 * the incomes and dependants, as the request's fields give them; the pure engine files each filing from them alone.
 *
 * @param pensionSplitSearch how the search for the split elected on the incomes ended, the returns reporting it
 * @param allOnFinalReturn   the deceased whose final return claims all it shares with their separate return of rights
 *     or things (s. 118.93), chosen so: filed as without that return's claim, the separate return none of them
 * @param claimsReadAsGiven whether the final and separate returns' claims were read on the year as the request gives
 *     it, before its gifts went back to the year before (s. 118.1(1) "total charitable gifts" (c)(i)(B)): their lines
 *     and s. 118.93's caps are refused as given, so filing the year as the carry-back leaves it doesn't refuse them
 * @param validateFiledClaims open separate-return filers whose filed lines (as write-back will fix them) must pass
 *     s. 118.93 and s. 114.2 during candidate screening, including convention-filled and {@code allOnFinalReturn} splits
 */
@Builder(toBuilder = true)
record FilingYear(
        PersonalTaxEngine.HouseholdYear household,
        Convergence pensionSplitSearch,
        Set<PersonId> allOnFinalReturn,
        boolean claimsReadAsGiven,
        Set<PersonId> validateFiledClaims) {

    @SuppressWarnings({"ConstantValue", "DataFlowIssue"})
    FilingYear {
        requireNonNull(household);
        requireNonNull(pensionSplitSearch);
        allOnFinalReturn = allOnFinalReturn == null ? Set.of() : Set.copyOf(allOnFinalReturn);
        validateFiledClaims = validateFiledClaims == null ? Set.of() : Set.copyOf(validateFiledClaims);
    }

    static FilingYear of(PersonalTaxEngine.HouseholdYear household) {
        return FilingYear.builder()
                .household(household)
                .pensionSplitSearch(Convergence.NONE)
                .allOnFinalReturn(Set.of())
                .validateFiledClaims(Set.of())
                .build();
    }

    /**
     * s. 70(2): each one owed rights or things at death, their legal representative's election of a separate return;
     * given where every such income says whether it's elected.
     */
    static final Election<FilingYear> RIGHTS_OR_THINGS = new Election<>() {
        @Override
        public String formLine() {
            return "ITA s. 70(2)";
        }

        @Override
        public boolean given(FilingYear year) {
            return year.owingRightsOrThings().stream()
                    .allMatch(id ->
                            getRequired(year.incomes(), id).separateReturns().elected() != null);
        }
    };

    /**
     * T1032 line 22: each pensioner's split-pension amount (s. 60.03(1)); given where the split is already elected,
     * where the household isn't two of a couple, or where either of them gives theirs (the other's then nil).
     */
    static final Election<FilingYear> PENSION_SPLIT = new Election<>() {
        @Override
        public String formLine() {
            return "T1032 line 22";
        }

        @Override
        public boolean given(FilingYear year) {
            return year.asElected() != null
                    || !(year.couple() && year.incomes().size() == 2)
                    || year.incomes().values().stream()
                            .anyMatch(i -> i.elections().splitPensionAmount() != null);
        }
    };

    /**
     * s. 118.93: what each final return claims of the amounts it shares with the separate return of rights or things
     * elected; given where every such return gives its claim or is filed claiming all of them.
     */
    static final Election<FilingYear> FINAL_RETURN_CLAIMS = new Election<>() {
        @Override
        public String formLine() {
            return "ITA s. 118.93";
        }

        @Override
        public boolean given(FilingYear year) {
            return year.owingRightsOrThings().stream().allMatch(id -> {
                var sep = getRequired(year.incomes(), id).separateReturns();
                return !Boolean.TRUE.equals(sep.elected())
                        || sep.finalReturnClaims() != null
                        || sep.rightsOrThingsClaims() != null
                        || year.allOnFinalReturn().contains(id);
            });
        }
    };

    /** The household's elections chosen around each filing, innermost first. */
    static final List<Election<FilingYear>> ELECTIONS = List.of(FINAL_RETURN_CLAIMS, PENSION_SPLIT, RIGHTS_OR_THINGS);

    static boolean givesEach(Money donations, TaxpayerIncome i) {
        return givesLosses(i)
                && givesGifts(donations, i)
                && givesForeignTaxCredit(i)
                && givesProvincialChoice(i)
                && givesSeparateReturnClaims(i);
    }

    static boolean givesLosses(TaxpayerIncome i) {
        var taxable = i.taxableDeductions();
        var elections = i.elections();
        return (taxable.netCapitalLosses().isNone()
                        || elections.netCapitalLosses().isGiven())
                && (!i.claimsYearsNetCapitalLoss()
                        || elections.netCapitalLossForYear().isGiven())
                && (!Money.sum(taxable.nonCapitalLosses().values()).isPositive()
                        || elections.nonCapitalLosses().isGiven())
                && (!i.credits().minimumTaxCarryover().isPositive()
                        || elections.minimumTaxCarryover().isGiven());
    }

    /**
     * A return's gifts claim given, and where it files a separate return of rights or things that return's too (s.
     * 118.93: how they're split is the legal representative's); with none to claim, nothing to give.
     */
    static boolean givesGifts(Money donations, TaxpayerIncome i) {
        Money ownGifts = i.credits().ownGifts();
        boolean given = i.elections().gifts().isGiven();
        if (filesSeparateReturn(i)) {
            return (given && givesSeparateReturnGifts(donations, i))
                    || !donations
                            .plus(ownGifts)
                            .plus(i.findGiftsClaimed().orElse(Money.ZERO))
                            .isPositive();
        }
        return given || !donations.plus(ownGifts).isPositive();
    }

    /**
     * A separate return of rights or things' own gifts claim given ({@code rightsOrThingsReturn.claims.giftsClaimed}),
     * where the return files one and the household or the person has gifts; with none, nothing to give.
     */
    static boolean givesSeparateReturnGifts(Money donations, TaxpayerIncome i) {
        return !filesSeparateReturn(i)
                || !donations
                        .plus(i.credits().ownGifts())
                        .plus(i.findGiftsClaimed().orElse(Money.ZERO))
                        .isPositive()
                || Optional.ofNullable(i.separateReturns().rightsOrThingsClaims())
                        .flatMap(PersonalTaxRequest.SeparateReturnClaims::findGiftsClaimed)
                        .isPresent();
    }

    static boolean filesSeparateReturn(TaxpayerIncome i) {
        var sep = i.separateReturns();
        return sep.rightsOrThings().isPositive() && !Boolean.FALSE.equals(sep.elected());
    }

    static boolean givesForeignTaxCredit(TaxpayerIncome i) {
        return i.elections().foreignTaxCredit().isGiven() || !i.paysForeignNonBusinessTax();
    }

    static boolean givesProvincialChoice(TaxpayerIncome i) {
        var sep = i.separateReturns();
        return sep.provincialClaim() != null
                && (!sep.rightsOrThings().isPositive() || sep.rightsOrThingsProvincialClaim() != null);
    }

    static boolean givesSeparateReturnClaims(TaxpayerIncome i) {
        var sep = i.separateReturns();
        return !sep.rightsOrThings().isPositive()
                || Boolean.FALSE.equals(sep.elected())
                || sep.claimsSpouseAmount() != null;
    }

    Year year() {
        return household.year();
    }

    Map<PersonId, TaxpayerIncome> incomes() {
        return household.incomes();
    }

    PersonalTaxPolicy policy() {
        return household.policy();
    }

    PensionSplitting pensionSplitting() {
        return household.policy().getPensionSplit();
    }

    PersonalTaxEngine.@Nullable ElectedSplit asElected() {
        return household.asElected();
    }

    boolean couple() {
        return household.couple();
    }

    Money donations() {
        return household.donations();
    }

    List<ClaimedDependant> dependants() {
        return household.dependants();
    }

    PersonalTaxEngine.@Nullable ChildCare childCare() {
        return household.childCare();
    }

    InflationIndex inflation() {
        return household.inflation();
    }

    FilingYear withIncomes(Map<PersonId, TaxpayerIncome> incomes) {
        return toBuilder()
                .household(household.toBuilder().incomes(incomes).build())
                .build();
    }

    FilingYear withDependants(List<ClaimedDependant> dependants) {
        return toBuilder()
                .household(household.toBuilder().dependants(dependants).build())
                .build();
    }

    FilingYear withChildCare(PersonalTaxEngine.@Nullable ChildCare childCare) {
        return toBuilder()
                .household(household.toBuilder().childCare(childCare).build())
                .build();
    }

    /** Those owed rights or things at death (s. 70(2)), in the incomes' order. */
    List<PersonId> owingRightsOrThings() {
        List<PersonId> owing = null;
        for (var entry : incomes().entrySet()) {
            if (entry.getValue().separateReturns().rightsOrThings().isPositive()) {
                if (owing == null) {
                    owing = new ArrayList<>(incomes().size());
                }
                owing.add(entry.getKey());
            }
        }
        return owing == null ? List.of() : List.copyOf(owing);
    }

    /** The separate return of rights or things elected by {@code elected}'s legal representatives, the others' not. */
    FilingYear withRightsOrThingsElected(Set<PersonId> elected) {
        var owing = owingRightsOrThings();
        var set = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes()
                .forEach((id, income) -> set.put(
                        id,
                        owing.contains(id)
                                ? income.withSeparateReturns(
                                        income.separateReturns().withElected(elected.contains(id)))
                                : income));
        return withIncomes(set);
    }

    /** Each of the couple's split-pension amount as pensioner set (T1032 line 22), and how its search ended. */
    FilingYear withPensionSplit(Map<PersonId, Money> amounts, Convergence search) {
        var set = new LinkedHashMap<PersonId, TaxpayerIncome>();
        incomes()
                .forEach((id, income) -> set.put(
                        id,
                        income.withElections(
                                income.elections().withSplitPensionAmount(amounts.getOrDefault(id, Money.ZERO)))));
        return toBuilder()
                .household(household.toBuilder().incomes(set).build())
                .pensionSplitSearch(search)
                .build();
    }
}
