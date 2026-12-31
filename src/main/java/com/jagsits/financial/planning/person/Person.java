package com.jagsits.financial.planning.person;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.Named;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Period;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = Taxpayer.class, name = "TAXPAYER"),
    @JsonSubTypes.Type(value = Dependant.class, name = "DEPENDANT")
})
public sealed interface Person extends Named<PersonId> permits Taxpayer, Dependant {

    LocalDate getBirthDate();

    boolean isDisabilityTaxCredit();

    boolean isInfirm();

    Optional<LocalDate> findInfirmFrom();

    Optional<LocalDate> findInfirmTo();

    /**
     * Dependent by reason of mental or physical infirmity at any time in {@code year} (ITA s. 118(1)(a) C, (d)):
     * any overlap between {@code [infirmFrom, infirmTo]} (unbounded on an omitted side) and the calendar year where
     * either date is given, else {@link #isInfirm()}.
     */
    default boolean isInfirmIn(Year year) {
        var from = findInfirmFrom();
        var to = findInfirmTo();
        if (from.isPresent() || to.isPresent()) {
            return from.map(d -> !d.isAfter(Years.lastDay(year))).orElse(true)
                    && to.map(d -> !d.isBefore(year.atDay(1))).orElse(true);
        }
        return isInfirm();
    }

    /**
     * The plan's corporations whose business and affairs they manage, while under 18, without a significant degree of
     * influence by a parent: their shares of these, held or deemed through a trust, aren't deemed a parent's (ITA s.
     * 256(1.3)).
     */
    List<CorporationId> getIndependentlyManagedCorporationIds();

    default int ageIn(Year year) {
        return year.getValue() - getBirthDate().getYear();
    }

    /**
     * Whole years lived by the date (negative before birth), a birthday on February 29 reached on February 28 in a
     * common year (docs/model/conventions.md), where {@link Period} reaches it on March 1.
     */
    default int ageOn(LocalDate date) {
        int years = Period.between(getBirthDate(), date).getYears();
        return !date.isBefore(getBirthDate())
                        && !getBirthDate().plusYears(years + 1L).isAfter(date)
                ? years + 1
                : years;
    }

    /** None for a dependant (or one missing, which validation reads before it's reported). */
    static Optional<Taxpayer> findTaxpayer(@Nullable Person person) {
        return switch (person) {
            case Taxpayer taxpayer -> Optional.of(taxpayer);
            case Dependant _ -> Optional.empty();
            case null -> Optional.empty();
        };
    }

    static Optional<Dependant> findDependant(Person person) {
        return switch (person) {
            case Dependant dependant -> Optional.of(dependant);
            case Taxpayer _ -> Optional.empty();
        };
    }
}
