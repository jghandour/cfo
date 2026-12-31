package com.jagsits.financial.planning.household.funding;

import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Optional;

/** The class each recipient's funding dividends from a corporation are declared on, on a day (FundingClass). */
public interface FundingClasses {

    /** Each taxpayer holds their own classes alone, and their holders don't change. */
    FundingClasses NONE = new FundingClasses() {
        @Override
        public Optional<FundingClass> of(PersonId personId, LocalDate day) {
            return Optional.empty();
        }

        @Override
        public List<FundingClass> classes(LocalDate day) {
            return List.of();
        }

        @Override
        public List<FundingClass> classesIn(Year year) {
            return List.of();
        }

        @Override
        public boolean any() {
            return false;
        }
    };

    /** The class the person's dividends are declared on that day; empty where they hold none. */
    Optional<FundingClass> of(PersonId personId, LocalDate day);

    /** The classes the taxpayers' dividends are declared on that day, each once (one list for the same holders). */
    List<FundingClass> classes(LocalDate day);

    /** The classes of every period of the year (a year's start, each change of holders in it), each once. */
    List<FundingClass> classesIn(Year year);

    /** Whether any day's classes are other than each taxpayer's own, held alone. */
    boolean any();
}
