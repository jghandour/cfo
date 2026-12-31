package com.jagsits.financial.planning.event;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import lombok.Builder;

/** Written to JSON in a projection's events, its {@code _type} the record's name. */
@JsonTypeInfo(use = JsonTypeInfo.Id.SIMPLE_NAME, property = "_type")
public sealed interface LifeEvent {

    LocalDate date();

    @Builder(toBuilder = true)
    record Retirement(PersonId personId, LocalDate date) implements LifeEvent {
        public Retirement {
            requireNonNull(personId);
            requireNonNull(date);
        }
    }

    /**
     * Two people's union, a marriage or common-law partnership.
     *
     * @param cohabitedFrom              for CPP pension sharing; LocalDate.MIN: before the plan, not known
     * @param survivalExpectedAtMarriage a marriage's spouses each expected at it to survive a year (CPP Act s. 63(7))
     * @param livingApartElection        their joint election, living apart, not to have s. 74.2 apply to a
     *                                   disposition (ITA s. 74.5(3)(b))
     * @param giftsToPartnerRevoked      those of the two whose will's gifts to the other the province's succession law
     *                                   revokes at their death
     * @param survivingOnSimultaneousDeath those of the two whose property, both dying on the same day (the plan fixes
     *                                   the day, not the hour: a convention), the province's succession law disposes
     *                                   of as if they survived the other
     */
    @Builder(toBuilder = true)
    record Union(
            PersonId first,
            PersonId second,
            LocalDate date,
            boolean commonLaw,
            @JsonIgnore LocalDate cohabitedFrom,
            @JsonIgnore boolean survivalExpectedAtMarriage,
            @JsonIgnore boolean livingApartElection,
            @JsonIgnore Set<PersonId> giftsToPartnerRevoked,
            @JsonIgnore Set<PersonId> survivingOnSimultaneousDeath)
            implements LifeEvent {
        public Union {
            requireNonNull(first);
            requireNonNull(second);
            requireNonNull(date);
            requireNonNull(cohabitedFrom);
            giftsToPartnerRevoked = Set.copyOf(giftsToPartnerRevoked);
            survivingOnSimultaneousDeath = Set.copyOf(survivingOnSimultaneousDeath);
        }

        /** Cohabiting from before the plan unless a date is given. */
        public static UnionBuilder builder() {
            return new UnionBuilder()
                    .cohabitedFrom(LocalDate.MIN)
                    .survivalExpectedAtMarriage(true)
                    .giftsToPartnerRevoked(Set.of())
                    .survivingOnSimultaneousDeath(Set.of());
        }

        boolean includes(PersonId id) {
            return first.equals(id) || second.equals(id);
        }

        PersonId partnerOf(PersonId id) {
            return first.equals(id) ? second : first;
        }
    }

    /** CRA: living apart 90 days because of a breakdown. */
    @Builder(toBuilder = true)
    record Separation(PersonId first, PersonId second, LocalDate date) implements LifeEvent {
        public Separation {
            requireNonNull(first);
            requireNonNull(second);
            requireNonNull(date);
        }

        boolean ends(Union union) {
            return union.includes(first) && union.includes(second) && date.isAfter(union.date());
        }
    }

    /** A separation alone leaves them spouses for the rollovers at a death; a divorce doesn't. */
    @Builder(toBuilder = true)
    record Divorce(PersonId first, PersonId second, LocalDate date) implements LifeEvent {
        public Divorce {
            requireNonNull(first);
            requireNonNull(second);
            requireNonNull(date);
        }

        boolean ends(Union union) {
            return union.includes(first) && union.includes(second) && date.isAfter(union.date());
        }
    }

    /** A dependant to their parents in the plan (a taxpayer to none); may be before the plan. */
    @Builder(toBuilder = true)
    record Birth(PersonId personId, List<PersonId> parents, LocalDate date) implements LifeEvent {
        public Birth {
            requireNonNull(personId);
            parents = List.copyOf(parents);
            requireNonNull(date);
        }
    }

    /** December 31 of their last year: alive through the year they reach their life expectancy. */
    @Builder(toBuilder = true)
    record Death(PersonId personId, LocalDate date) implements LifeEvent {
        public Death {
            requireNonNull(personId);
            requireNonNull(date);
        }
    }

    /** In the month after they reach its start age. */
    @Builder(toBuilder = true)
    record PensionStart(PersonId personId, Pension pension, LocalDate date) implements LifeEvent {
        public PensionStart {
            requireNonNull(personId);
            requireNonNull(pension);
            requireNonNull(date);
        }
    }

    enum Pension {
        CPP,
        OAS
    }

    /** January 1 of an RRSP's first year as a RRIF. */
    @Builder(toBuilder = true)
    record RrifConversion(AccountId accountId, LocalDate date) implements LifeEvent {
        public RrifConversion {
            requireNonNull(accountId);
            requireNonNull(date);
        }
    }

    /** January 1 of a LIRA's first year as a LIF. */
    @Builder(toBuilder = true)
    record LifConversion(AccountId accountId, LocalDate date) implements LifeEvent {
        public LifConversion {
            requireNonNull(accountId);
            requireNonNull(date);
        }
    }

    /** It pays everything up at that year's end. */
    @Builder(toBuilder = true)
    record CorporationClosing(CorporationId corporationId, LocalDate date) implements LifeEvent {
        public CorporationClosing {
            requireNonNull(corporationId);
            requireNonNull(date);
        }
    }

    /** A real property sold on its disposition date. */
    @Builder(toBuilder = true)
    record Sale(PropertyId propertyId, LocalDate date) implements LifeEvent {
        public Sale {
            requireNonNull(propertyId);
            requireNonNull(date);
        }
    }

    /** A real property purchased on its acquisition date (on or after the plan's start). */
    @Builder(toBuilder = true)
    record Purchase(PropertyId propertyId, LocalDate date) implements LifeEvent {
        public Purchase {
            requireNonNull(propertyId);
            requireNonNull(date);
        }
    }
}
