package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.time.Year;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * A LIF's maximum under each jurisdiction's law, from lif/<year>/<jurisdiction>.json and the lifMaximum part of
 * locked-in/<jurisdiction>.json; the withdrawal limits calculator's alone.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
@SuppressWarnings("ClassCanBeRecord")
final class LifMaximumRules {

    private final Map<LockedInJurisdiction, Undated<DefaultLockedInRules.Rules>> rules;
    private final Map<LockedInJurisdiction, ByYear<MaximumFormula>> maximums;

    static LifMaximumRules of(List<LockedInTables> jurisdictions) {
        ByYear.requireSameYears(
                "registered/lif",
                jurisdictions.stream().map(LockedInTables::maximums).toArray(ByYear<?>[]::new));
        var rules = new EnumMap<LockedInJurisdiction, Undated<DefaultLockedInRules.Rules>>(LockedInJurisdiction.class);
        var maximums = new EnumMap<LockedInJurisdiction, ByYear<MaximumFormula>>(LockedInJurisdiction.class);
        for (var tables : jurisdictions) {
            rules.put(tables.jurisdiction(), tables.rules());
            maximums.put(tables.jurisdiction(), tables.maximums());
        }
        return new LifMaximumRules(rules, maximums);
    }

    Set<LockedInJurisdiction> jurisdictions() {
        return maximums.keySet();
    }

    /**
     * F, the value at the beginning of the year of an annuity of $1 a year to the end of the year the owner reaches the
     * last payment's age, by their age on December 31; one from that year.
     */
    Factor annuity(Year year, LockedInJurisdiction jurisdiction, int ageAtYearEnd) {
        return formula(year, jurisdiction).annuity(ageAtYearEnd);
    }

    boolean isWholeFund(Year year, LockedInJurisdiction jurisdiction, int ageAtYearEnd) {
        var formula = formula(year, jurisdiction);
        return formula.isWholeFundFromLastPaymentAge() && ageAtYearEnd >= formula.getLastPaymentAge();
    }

    /**
     * The investment earnings last year a LIF's maximum is at least, as the jurisdiction counts them: the fund's, with
     * those of a fund it was set up from where it counts them too; nothing where it counts none.
     */
    Money lastYearEarnings(
            Year year,
            LockedInJurisdiction jurisdiction,
            Money lastYearEarnings,
            Money lastYearTransferringFundEarnings) {
        var formula = formula(year, jurisdiction);
        if (!formula.isLastYearEarningsAllowed()) {
            return Money.ZERO;
        }
        // The greatest of the fund's own and, where counted, the two funds' together: a transferring fund's loss
        // doesn't take the fund's own earnings below themselves.
        return formula.isTransferringFundEarningsAllowed()
                ? lastYearEarnings.max(lastYearEarnings.plus(lastYearTransferringFundEarnings))
                : lastYearEarnings;
    }

    /**
     * The year's maximum after the jurisdiction's rules for money from another LIF and for a fund's first year
     * (prorated by its months, a part month counting as one), worked exactly: the calculator rounds it once.
     */
    WorkingMoney proratedLessAnotherLif(
            WithdrawalLimitsRequest.Lif request,
            WorkingMoney maximum,
            Factor annuity,
            boolean firstYear,
            int firstYearMonths) {
        var lifMaximum = getRequired(rules, request.getJurisdiction()).file().getLifMaximum();
        WorkingMoney allowed = lifMaximum
                .getFromAnotherLif()
                .maximum(maximum, annuity, request.getFromAnotherLif(), request.getFromAnotherLifAtSetUp(), firstYear);
        return firstYear && lifMaximum.isFirstYearProrated()
                ? allowed.proRata(firstYearMonths, WithdrawalLimitsRequest.MONTHS_IN_YEAR)
                : allowed;
    }

    TablesUsed maximumTablesUsed(Year year, LockedInJurisdiction jurisdiction) {
        return getRequired(maximums, jurisdiction).used(year);
    }

    TablesUsed rulesTablesUsed(LockedInJurisdiction jurisdiction) {
        return getRequired(rules, jurisdiction).used();
    }

    private MaximumFormula formula(Year year, LockedInJurisdiction jurisdiction) {
        return getRequired(maximums, jurisdiction).forYear(year);
    }

    @Value
    @Builder(toBuilder = true)
    static class LifMaximum {
        boolean firstYearProrated;

        FromAnotherLif fromAnotherLif;
    }

    enum FromAnotherLif {
        /**
         * In the fund's first year, nothing on the part set up from another LIF; what came in after set-up isn't in
         * the balance the maximum is on.
         */
        NOTHING_ON_IT_IN_FIRST_YEAR {
            @Override
            WorkingMoney maximum(
                    WorkingMoney maximum,
                    Factor annuity,
                    Money fromAnotherLif,
                    Money fromAnotherLifAtSetUp,
                    boolean firstYear) {
                return firstYear
                        ? maximum.minus(fromAnotherLifAtSetUp.toWorking().dividedBy(annuity))
                                .atLeastZero()
                        : maximum;
            }
        },
        /** In the year any comes in, nothing out of the fund at all. */
        NOTHING_FROM_FUND {
            @Override
            WorkingMoney maximum(
                    WorkingMoney maximum,
                    Factor annuity,
                    Money fromAnotherLif,
                    Money fromAnotherLifAtSetUp,
                    boolean firstYear) {
                return fromAnotherLif.isPositive() || (firstYear && fromAnotherLifAtSetUp.isPositive())
                        ? WorkingMoney.ZERO
                        : maximum;
            }
        };

        abstract WorkingMoney maximum(
                WorkingMoney maximum,
                Factor annuity,
                Money fromAnotherLif,
                Money fromAnotherLifAtSetUp,
                boolean firstYear);
    }

    /**
     * C/F, F discounted at the November yield (no less than the floor) for the first years and at laterYearsRate after
     * (each jurisdiction's provision is in its file's sources); from the year the owner reaches lastPaymentAge, the
     * whole fund where its file says so.
     */
    @Value
    @Builder(toBuilder = true)
    static class MaximumFormula implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        /** CANSIM V122487, the Government of Canada's over-10-year bond yield, for the November before the year. */
        Rate novemberYieldRate;

        Rate firstYearsFloorRate;
        int firstYears;
        Rate laterYearsRate;
        int lastPaymentAge;
        /** Each jurisdiction's file says whether, with its source. */
        boolean lastYearEarningsAllowed;
        /** The year after a fund was set up from another LIF. */
        boolean transferringFundEarningsAllowed;

        boolean wholeFundFromLastPaymentAge;

        Factor annuity(int ageAtYearEnd) {
            int payments = lastPaymentAge - ageAtYearEnd + 1;
            if (payments <= 1) {
                return Factor.ONE;
            }
            Factor first = novemberYieldRate.compound(1).max(firstYearsFloorRate.compound(1));
            Factor later = laterYearsRate.compound(1);
            Factor annuity = Factor.ZERO;
            Factor discount = Factor.ONE;
            for (int k = 0; k < payments; k++) {
                annuity = annuity.plus(discount);
                discount = discount.dividedBy(k < firstYears ? first : later);
            }
            return annuity;
        }
    }
}
