package com.jagsits.financial.planning.investment;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;

/**
 * Who a person or a corporation is affiliated with in a year (ITA s. 251.1(1)), itself among them: whose purchases
 * make its loss superficial (s. 54).
 */
@FunctionalInterface
public interface Affiliation {

    Set<PartyId> of(PartyId party, Year year);

    /**
     * The year's facts s. 251.1(1) reads about the parties, as the capital property calculator takes them: their
     * spouses and who holds each corporation's shares. None: each is affiliated only with itself.
     */
    default CapitalPropertyRequest.YearAffiliations facts(Year year, Collection<PartyId> parties) {
        return CapitalPropertyRequest.YearAffiliations.builder().year(year).build();
    }

    /**
     * Whether the person doesn't deal at arm's length with the corporation on the day (s. 251(1), (2)(b)): a trust's
     * corporate beneficiary brings its own (s. 251(1)(b)). None: they do.
     */
    default boolean isNotAtArmsLengthOn(PersonId person, CorporationId corporation, LocalDate day) {
        return false;
    }

    /**
     * The month and day each of the corporation's taxation years ends (T2 line 061), where not December 31, as the
     * capital property request leaves it out. None: the calendar year's.
     */
    default Optional<MonthDay> findTaxYearEnd(CorporationId corporation) {
        return Optional.empty();
    }

    /** The person's date of death, from which no one is affiliated with them. None: they don't die. */
    default Optional<LocalDate> findDateOfDeath(PersonId person) {
        return Optional.empty();
    }

    /**
     * The death s. 104(4)(a) fixes for an alter ego or joint trust, the capital property request's
     * lifetimeBeneficiaryDateOfDeath. None: the trust has no lifetime beneficiary, or they don't die.
     */
    default Optional<LocalDate> findLifetimeBeneficiaryDateOfDeath(TrustId trust) {
        return Optional.empty();
    }
}
