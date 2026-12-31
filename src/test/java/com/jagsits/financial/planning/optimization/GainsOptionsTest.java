package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class GainsOptionsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final AccountId ALEX_ACCOUNT = AccountId.of("alex-non-reg");
    private static final AccountId SAM_ACCOUNT = AccountId.of("sam-non-reg");
    private static final OptionAges AGES = OptionAges.builder()
            .pensionIncome(65)
            .oasStart(65)
            .latestRrifStart(71)
            .build();

    @Test
    void dependantOwnedAccountOmitsRetirementWindows() {
        var start = LocalDate.parse("2026-01-01");
        var plan = ProjectionRequest.builder()
                .startDate(start)
                .people(List.of(
                        Taxpayer.builder().id(ALEX).build(),
                        Dependant.builder().id(SAM).build()))
                .accounts(List.of(
                        NonRegisteredAccount.builder()
                                .id(ALEX_ACCOUNT)
                                .ownerId(ALEX)
                                .build(),
                        NonRegisteredAccount.builder()
                                .id(SAM_ACCOUNT)
                                .ownerId(SAM)
                                .build()))
                .build();
        var calendar = new PlanCalendar(start, Year.of(2060), LifeEvents.of(List.of()), plan);

        var offers = GainsOptions.offers(plan, calendar, AGES);
        var byAccount = offers.stream().map(o -> (GainsRealized) o.values()).toList();

        var alex = byAccount.stream()
                .filter(v -> v.getAccountId().equals(ALEX_ACCOUNT))
                .findFirst()
                .orElseThrow();
        assertThat(alex.getRealizings()).hasSize(3);
        assertThat(alex.getRealizings())
                .anySatisfy(r -> assertThat(r)
                        .isInstanceOfSatisfying(
                                Realizing.Each.class,
                                e -> assertThat(e.getGains().getStarts())
                                        .isEqualTo(PlanDate.Retirement.builder()
                                                .personId(ALEX)
                                                .build())));

        var sam = byAccount.stream()
                .filter(v -> v.getAccountId().equals(SAM_ACCOUNT))
                .findFirst()
                .orElseThrow();
        assertThat(sam.getRealizings()).hasSize(1);
        assertThat(sam.getRealizings().getFirst()).isInstanceOfSatisfying(Realizing.Each.class, e -> {
            assertThat(e.getGains().getStarts()).isNull();
            assertThat(e.getGains().getEnds()).isNull();
        });
    }
}
