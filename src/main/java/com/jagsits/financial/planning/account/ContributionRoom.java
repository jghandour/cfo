package com.jagsits.financial.planning.account;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.flow.TaxCharacter;
import lombok.Builder;

public sealed interface ContributionRoom {

    PersonId personId();

    TaxCharacter depositCharacter();

    /** An RRSP's (s. 146(5)) or an FHSA's (s. 146.6(5)) is; a TFSA's isn't. */
    boolean deductible();

    /** A TFSA's: a withdrawal gives room back. */
    default boolean isTfsa() {
        return false;
    }

    /** An FHSA's: participation room and annual deduction limit (s. 146.6). */
    default boolean isFhsa() {
        return false;
    }

    /** An RRSP's (or spousal/group RRSP's): deduction room (s. 146(1)). */
    default boolean isRrsp() {
        return false;
    }

    /** A withdrawal gives it back the next year. */
    @Builder(toBuilder = true)
    record Tfsa(PersonId personId) implements ContributionRoom {

        public Tfsa {
            requireNonNull(personId);
        }

        public static Tfsa of(PersonId personId) {
            return Tfsa.builder().personId(personId).build();
        }

        @Override
        public TaxCharacter depositCharacter() {
            return TaxCharacter.TFSA_CONTRIBUTION;
        }

        @Override
        public boolean deductible() {
            return false;
        }

        @Override
        public boolean isTfsa() {
            return true;
        }
    }

    /** Or a spousal RRSP's contributor's. */
    @Builder(toBuilder = true)
    record Rrsp(PersonId personId) implements ContributionRoom {

        public Rrsp {
            requireNonNull(personId);
        }

        public static Rrsp of(PersonId personId) {
            return Rrsp.builder().personId(personId).build();
        }

        @Override
        public TaxCharacter depositCharacter() {
            return TaxCharacter.RRSP_CONTRIBUTION;
        }

        @Override
        public boolean deductible() {
            return true;
        }

        @Override
        public boolean isRrsp() {
            return true;
        }
    }

    /** An FHSA's participation room and annual deduction limit (ITA s. 146.6). */
    @Builder(toBuilder = true)
    record Fhsa(PersonId personId) implements ContributionRoom {

        public Fhsa {
            requireNonNull(personId);
        }

        public static Fhsa of(PersonId personId) {
            return Fhsa.builder().personId(personId).build();
        }

        @Override
        public TaxCharacter depositCharacter() {
            return TaxCharacter.FHSA_CONTRIBUTION;
        }

        @Override
        public boolean deductible() {
            return true;
        }

        @Override
        public boolean isFhsa() {
            return true;
        }
    }
}
