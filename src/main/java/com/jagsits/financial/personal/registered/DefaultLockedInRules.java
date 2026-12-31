package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.*;
import com.jagsits.financial.payroll.ContributionTables;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.time.Year;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Reads locked-in/<jurisdiction>.json (its lifMaximum part is {@link LifMaximumRules}'). The small-balance threshold
 * is a share of the year's YMPE (cpp/<year>.json, grown with wages beyond it).
 */
@SuppressWarnings("ClassCanBeRecord")
class DefaultLockedInRules implements LockedInRules {

    private final Map<LockedInJurisdiction, Undated<Rules>> rules;

    private final IndexedByYear<ContributionTables.Cpp> cpp;

    /** A file that asks an age of the one-time unlock says how the age is counted: one that doesn't isn't read. */
    DefaultLockedInRules(Map<LockedInJurisdiction, Undated<Rules>> rules, IndexedByYear<ContributionTables.Cpp> cpp) {
        rules.forEach((jurisdiction, read) -> {
            var oneTime = read.file().getUnlocking().getOneTimeUnlock();
            if (oneTime.getMinAge() != null && oneTime.getMinAgeTest() == null) {
                throw new IllegalStateException(
                        jurisdiction + ": the one-time unlock's minAge is given without its minAgeTest");
            }
        });
        this.rules = rules;
        this.cpp = cpp;
    }

    @Override
    public TablesUsed rulesTablesUsed(LockedInJurisdiction jurisdiction) {
        return getRequired(rules, jurisdiction).used();
    }

    @Override
    public List<LockedInJurisdiction> jurisdictions() {
        return Arrays.stream(LockedInJurisdiction.values())
                .filter(rules::containsKey)
                .toList();
    }

    @Override
    public Offered offered() {
        var funds = new LinkedHashMap<LockedInJurisdiction, List<String>>();
        jurisdictions().forEach(jurisdiction -> funds.put(jurisdiction, funds(jurisdiction)));
        return Offered.builder()
                .jurisdictions(jurisdictions())
                .defaultJurisdiction(LockedInJurisdiction.DEFAULT)
                .funds(funds)
                .build();
    }

    @Override
    public List<String> funds(LockedInJurisdiction jurisdiction) {
        return jurisdiction(jurisdiction).getFunds();
    }

    @Override
    public boolean hasOneTimeUnlock(LockedInJurisdiction jurisdiction, String fund) {
        return fund.equals(
                jurisdiction(jurisdiction).getUnlocking().getOneTimeUnlock().getFund());
    }

    @Override
    public boolean deniesOneTimeUnlockForVariableBenefitAccount(LockedInJurisdiction jurisdiction) {
        return jurisdiction(jurisdiction).getUnlocking().getOneTimeUnlock().isDeniedForVariableBenefitAccount();
    }

    @Override
    public boolean deniesOneTimeUnlockForTransferRequiredIntoLifeIncomeFund(LockedInJurisdiction jurisdiction) {
        return jurisdiction(jurisdiction)
                .getUnlocking()
                .getOneTimeUnlock()
                .isDeniedForTransferRequiredIntoLifeIncomeFund();
    }

    @Override
    public boolean allowsOneTimeUnlockForAnotherLifUnderFamilyLaw(LockedInJurisdiction jurisdiction) {
        return jurisdiction(jurisdiction)
                .getUnlocking()
                .getOneTimeUnlock()
                .isAllowedForMoneyFromAnotherLifUnderFamilyLaw();
    }

    @Override
    public int lifEarliestAge(LockedInJurisdiction jurisdiction) {
        return jurisdiction(jurisdiction).getLifEarliestAge();
    }

    @Override
    public Rate oneTimeUnlockShare(LockedInJurisdiction jurisdiction) {
        return jurisdiction(jurisdiction).getUnlocking().getOneTimeUnlock().getShare();
    }

    @Override
    public boolean isOneTimeUnlockAge(LockedInJurisdiction jurisdiction, LocalDate birthDate, LocalDate established) {
        var oneTime = jurisdiction(jurisdiction).getUnlocking().getOneTimeUnlock();
        var minAge = oneTime.getMinAge();
        var test = oneTime.getMinAgeTest();
        return minAge == null || requireNonNull(test).age(birthDate, established) >= minAge;
    }

    @Override
    public OneTimeUnlockBase oneTimeUnlockBase(LockedInJurisdiction jurisdiction) {
        return jurisdiction(jurisdiction).getUnlocking().getOneTimeUnlock().getBase();
    }

    @Override
    public boolean isWithinOneTimeUnlockWindow(
            LockedInJurisdiction jurisdiction, LocalDate transferredIn, LocalDate date) {
        return !date.isBefore(transferredIn)
                && !date.isAfter(transferredIn.plusDays(jurisdiction(jurisdiction)
                        .getUnlocking()
                        .getOneTimeUnlock()
                        .getWindowDays()));
    }

    @Override
    public boolean deniesOneTimeUnlockForAnotherLif(LockedInJurisdiction jurisdiction) {
        return jurisdiction(jurisdiction).getUnlocking().getOneTimeUnlock().isDeniedForMoneyFromAnotherLif();
    }

    @Override
    public boolean lifEarliestFromPensionDate(LockedInJurisdiction jurisdiction) {
        return jurisdiction(jurisdiction).isLifEarliestFromPensionDate();
    }

    @Override
    public boolean isSmallBalanceAge(LockedInJurisdiction jurisdiction, LocalDate birthDate, LocalDate date) {
        var smallBalance = jurisdiction(jurisdiction).getUnlocking().getSmallBalance();
        return smallBalance.getMinAgeTest().age(birthDate, date) >= smallBalance.getMinAge();
    }

    @Override
    public TablesUsed smallBalanceThresholdTablesUsed(LockedInJurisdiction jurisdiction, Year year) {
        return cpp.used(year).plus(rulesTablesUsed(jurisdiction));
    }

    @Override
    public Money smallBalanceThreshold(LockedInJurisdiction jurisdiction, Year year, InflationIndex wages) {
        return cpp.forYear(year, wages)
                .getYmpe()
                .times(jurisdiction(jurisdiction)
                        .getUnlocking()
                        .getSmallBalance()
                        .getYmpeShare())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    @Override
    public boolean isSmallBalance(LockedInJurisdiction jurisdiction, Year year, Money total, InflationIndex wages) {
        int compared = total.compareTo(smallBalanceThreshold(jurisdiction, year, wages));
        return compared < 0
                || (compared == 0
                        && jurisdiction(jurisdiction)
                                .getUnlocking()
                                .getSmallBalance()
                                .isIncludesThreshold());
    }

    @Override
    public boolean smallBalanceAllowsTransfer(LockedInJurisdiction jurisdiction) {
        return jurisdiction(jurisdiction).getUnlocking().getSmallBalance().isTransferAllowed();
    }

    @Override
    public boolean isNonResidentLongEnough(LockedInJurisdiction jurisdiction, LocalDate departure, LocalDate date) {
        return !departure
                .plusMonths(jurisdiction(jurisdiction).getUnlocking().getNonResidencyMonths())
                .isAfter(date);
    }

    @Override
    public boolean allowsPartOnShortenedLifeExpectancy(LockedInJurisdiction jurisdiction) {
        return jurisdiction(jurisdiction).getUnlocking().isShortenedLifeExpectancyAllowsPart();
    }

    @Override
    public boolean allowsPartOnNonResidency(LockedInJurisdiction jurisdiction) {
        return jurisdiction(jurisdiction).getUnlocking().isNonResidencyAllowsPart();
    }

    private Rules jurisdiction(LockedInJurisdiction jurisdiction) {
        return getRequired(rules, jurisdiction).file();
    }

    @Value
    @Builder(toBuilder = true)
    static class Rules implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        List<String> funds;
        int lifEarliestAge;
        boolean lifEarliestFromPensionDate;
        Unlocking unlocking;
        LifMaximumRules.LifMaximum lifMaximum;
    }

    @Value
    @Builder(toBuilder = true)
    static class Unlocking {
        OneTimeUnlock oneTimeUnlock;
        SmallBalance smallBalance;
        int nonResidencyMonths;

        boolean shortenedLifeExpectancyAllowsPart;

        boolean nonResidencyAllowsPart;
    }

    @Value
    @Builder(toBuilder = true)
    static class OneTimeUnlock {
        Rate share;
        OneTimeUnlockBase base;
        int windowDays;
        String fund;
        boolean deniedForMoneyFromAnotherLif;
        boolean allowedForMoneyFromAnotherLifUnderFamilyLaw;
        boolean deniedForVariableBenefitAccount;
        boolean deniedForTransferRequiredIntoLifeIncomeFund;

        @Nullable
        Integer minAge;

        @Nullable
        AgeTest minAgeTest;
    }

    @Value
    @Builder(toBuilder = true)
    static class SmallBalance {
        int minAge;
        AgeTest minAgeTest;
        Rate ympeShare;
        boolean includesThreshold;
        boolean transferAllowed;
    }

    enum AgeTest {
        REACHED_IN_YEAR {
            @Override
            int age(LocalDate birthDate, LocalDate date) {
                return date.getYear() - birthDate.getYear();
            }
        },
        /**
         * On the day the owner signs the application: a February 29 birthday reached on February 28 in a common year
         * (each jurisdiction's own statute, cited in its file), where {@link Period} reaches it on March 1.
         */
        ON_APPLICATION {
            @Override
            int age(LocalDate birthDate, LocalDate date) {
                int years = Period.between(birthDate, date).getYears();
                return !date.isBefore(birthDate)
                                && !birthDate.plusYears(years + 1L).isAfter(date)
                        ? years + 1
                        : years;
            }
        };

        abstract int age(LocalDate birthDate, LocalDate date);
    }
}
