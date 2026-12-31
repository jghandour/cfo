package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

public interface ProbateTax {

    ProbateTax NONE = new ProbateTax() {
        @Override
        public Assessed on(Province province, EstateAssets assets, Money owedToEstate, Grant grant) {
            return Assessed.builder()
                    .tax(Money.ZERO)
                    .paid(grant.applied())
                    .tables(TablesUsed.NONE)
                    .build();
        }

        @Override
        public TablesUsed tablesUsed(Year year) {
            return TablesUsed.NONE;
        }
    };

    /**
     * On an estate, by the deceased's province's probate: what it holds, thing by thing, and what is owed to it
     * (property of the deceased under the primary will), applied for and granted on the grant's
     * days. The province decides what is probated and when its tax is paid.
     */
    Assessed on(Province province, EstateAssets assets, Money owedToEstate, Grant grant);

    TablesUsed tablesUsed(Year year);

    /**
     * When probate is applied for and granted: the deceased's days after their death, then after the
     * application (a planner's convention, Taxpayer's probateAppliedDaysAfterDeath and probateGrantedDaysAfterApplication).
     */
    @Builder(toBuilder = true)
    record Grant(LocalDate applied, LocalDate granted) {

        public Grant {
            requireNonNull(applied);
            requireNonNull(granted);
        }

        public static Grant of(Taxpayer person, LocalDate death) {
            LocalDate applied = death.plusDays(person.getProbateAppliedDaysAfterDeath());
            return Grant.builder()
                    .applied(applied)
                    .granted(applied.plusDays(person.getProbateGrantedDaysAfterApplication()))
                    .build();
        }
    }

    /**
     * The probate tax on an estate.
     *
     * @param paid when the tax is paid
     * @param returnDue when the province's return of the estate is due, where it asks one
     * @param tables what the calculator read
     */
    @Builder(toBuilder = true)
    record Assessed(Money tax, LocalDate paid, @Nullable DueDay returnDue, TablesUsed tables) {

        public Assessed {
            requireNonNull(tax);
            requireNonNull(paid);
            requireNonNull(tables);
        }
    }
}
