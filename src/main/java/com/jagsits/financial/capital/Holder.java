package com.jagsits.financial.capital;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PartyId;
import lombok.Builder;

/** Who holds property: a taxpayer, or a registered plan's trust, its owner the beneficiary (s. 251.1(1)(g)). */
sealed interface Holder {

    /** The person s. 251.1 affiliates it through: the taxpayer itself, or the plan's beneficiary. */
    PartyId party();

    /** Whether its gains and losses are a taxpayer's: a registered plan's are no one's. */
    boolean taxed();

    /** Its own id, which orders an exact tie for a cent of a split (docs/model/conventions.md): a plan's its account's. */
    String id();

    static Holder taxpayer(PartyId party) {
        return Taxpayer.builder().party(party).build();
    }

    @Builder(toBuilder = true)
    record Taxpayer(PartyId party) implements Holder {
        public Taxpayer {
            requireNonNull(party);
        }

        @Override
        public boolean taxed() {
            return true;
        }

        @Override
        public String id() {
            return party.value();
        }
    }

    @Builder(toBuilder = true)
    record Plan(AccountId account, PartyId party) implements Holder {
        public Plan {
            requireNonNull(account);
            requireNonNull(party);
        }

        @Override
        public boolean taxed() {
            return false;
        }

        @Override
        public String id() {
            return account.value();
        }
    }
}
