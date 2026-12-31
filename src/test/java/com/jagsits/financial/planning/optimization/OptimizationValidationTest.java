package com.jagsits.financial.planning.optimization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TransferId;
import com.jagsits.financial.personal.registered.RespRules;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.account.RespAccount;
import com.jagsits.financial.planning.budget.Budget;
import com.jagsits.financial.planning.budget.Transfer;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.optimization.OptimizationEngine.AssumptionSweep;
import com.jagsits.financial.planning.optimization.OptimizationEngine.Sweep;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.Decisions;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.stress.MarketCase;
import com.jagsits.financial.planning.stress.PathStart;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.junit.jupiter.api.Test;

class OptimizationValidationTest {

    private static final Validator VALIDATOR =
            Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void assumptionSweepEnforcesTargetAssumptionsBounds() {
        var negativePrime = AssumptionSweep.builder()
                .assumption(Sweep.Assumption.PRIME_RATE)
                .rates(List.of(Rate.of("-0.01")))
                .build();
        assertThat(VALIDATOR.validate(negativePrime))
                .anySatisfy(v -> assertThat(v.getPropertyPath().toString()).startsWith("rates[0]"));

        var validReturn = AssumptionSweep.builder()
                .assumption(Sweep.Assumption.ANNUAL_RETURN_RATE)
                .rates(List.of(Rate.of("-0.25"), Rate.of("0.30")))
                .build();
        assertThat(VALIDATOR.validate(validReturn)).isEmpty();

        var tooHighInflation = AssumptionSweep.builder()
                .assumption(Sweep.Assumption.INFLATION_RATE)
                .rates(List.of(Rate.of("0.25")))
                .build();
        assertThat(VALIDATOR.validate(tooHighInflation))
                .anySatisfy(v -> assertThat(v.getPropertyPath().toString()).startsWith("rates[0]"));
    }

    @Test
    void marketCaseRejectsYoungestDependantAgeAndMinusOneExcessReturn() {
        var youngest = MarketCase.builder()
                .from(MarketCase.From.AT)
                .at(PlanDate.YoungestDependantAge.builder().age(18).build())
                .path(List.of(MarketCase.Stretch.builder().years(1).build()))
                .build();
        assertThat(PathStart.onCalendar(youngest.findAt().orElseThrow())).isFalse();
        assertThat(VALIDATOR.validate(youngest))
                .anySatisfy(v -> assertThat(v.getPropertyPath().toString()).isEqualTo("at"));

        var minusOne = MarketCase.Stretch.builder()
                .years(1)
                .excessReturnRate(Rate.of("-1"))
                .build();
        assertThat(VALIDATOR.validate(minusOne))
                .anySatisfy(v -> assertThat(v.getPropertyPath().toString()).isEqualTo("excessReturnRate"));
    }

    @Test
    void estateFreezeOpenExcludesParentOrGrandparentDependants() {
        var alex = PersonId.of("alex");
        var parent = PersonId.of("parent");
        var child = PersonId.of("child");
        var corpId = CorporationId.of("holdco");
        var common = ShareClassId.of("common");
        var corp = Corporation.builder()
                .id(corpId)
                .name("HoldCo")
                .shareClasses(List.of(
                        Corporation.ShareClass.Common.builder().id(common).build()))
                .shareholders(List.of(Corporation.Shareholder.builder()
                        .holderId(alex)
                        .holdings(List.of(Corporation.Holding.builder()
                                .shareClassId(common)
                                .shares(BigDecimal.valueOf(100))
                                .build()))
                        .build()))
                .build();
        var plan = ProjectionRequest.builder()
                .people(List.of(
                        Taxpayer.builder()
                                .id(alex)
                                .birthDate(LocalDate.parse("1980-01-01"))
                                .build(),
                        Dependant.builder()
                                .id(parent)
                                .type(Dependant.Type.PARENT_OR_GRANDPARENT)
                                .birthDate(LocalDate.parse("1950-01-01"))
                                .build(),
                        Dependant.builder()
                                .id(child)
                                .type(Dependant.Type.CHILD)
                                .birthDate(LocalDate.parse("2015-01-01"))
                                .build()))
                .corporations(List.of(corp))
                .build();
        var calendar = PlanCalendar.builder()
                .startDate(LocalDate.parse("2026-01-01"))
                .lastYear(Year.of(2030))
                .events(LifeEvents.of(List.of()))
                .normalized(plan)
                .build();

        var offer = EstateFreeze.open(corp, plan, calendar).orElseThrow();
        var freeze = (EstateFreeze) offer.values();
        assertThat(freeze.getShareholders()).extracting(s -> s.getHolderId()).containsExactly(child);
    }

    @Test
    void dependantOptionsAlwaysPopulatesOwnWhenTransfersDoNotMatchSinglePreset() {
        var alex = PersonId.of("alex");
        var child = PersonId.of("child");
        var respId = AccountId.of("resp");
        var nonRegId = AccountId.of("child-nr");
        var cashId = AccountId.of("cash");
        var resp = RespAccount.builder()
                .id(respId)
                .ownerId(alex)
                .beneficiaryIds(List.of(child))
                .build();
        var childNr = NonRegisteredAccount.builder().id(nonRegId).ownerId(child).build();
        var plan = ProjectionRequest.builder()
                .people(List.of(
                        Taxpayer.builder()
                                .id(alex)
                                .birthDate(LocalDate.parse("1980-01-01"))
                                .build(),
                        Dependant.builder()
                                .id(child)
                                .type(Dependant.Type.CHILD)
                                .birthDate(LocalDate.parse("2020-01-01"))
                                .build()))
                .accounts(List.of(resp, childNr))
                .budget(Budget.builder()
                        .transfers(List.of(
                                Transfer.builder()
                                        .id(TransferId.of("t-resp"))
                                        .fromAccountId(cashId)
                                        .toAccountId(respId)
                                        .amount(PlanAmount.Fixed.builder()
                                                .value(Money.of(1_000))
                                                .build())
                                        .build(),
                                Transfer.builder()
                                        .id(TransferId.of("t-gift-1"))
                                        .fromAccountId(cashId)
                                        .toAccountId(nonRegId)
                                        .amount(PlanAmount.Fixed.builder()
                                                .value(Money.of(1_000))
                                                .build())
                                        .build(),
                                Transfer.builder()
                                        .id(TransferId.of("t-gift-2"))
                                        .fromAccountId(cashId)
                                        .toAccountId(nonRegId)
                                        .amount(PlanAmount.Fixed.builder()
                                                .value(Money.of(2_000))
                                                .build())
                                        .build()))
                        .build())
                .build();
        var calendar = PlanCalendar.builder()
                .startDate(LocalDate.parse("2026-01-01"))
                .lastYear(Year.of(2045))
                .events(LifeEvents.of(List.of()))
                .normalized(plan)
                .build();
        var base = DecisionVariable.Variant.builder()
                .plan(plan)
                .decisions(Decisions.PLAN)
                .startYear(Year.of(2026))
                .lastYear(Year.of(2045))
                .build();
        var respRules = mock(RespRules.class);
        when(respRules.cesgMaxAgeAtPrevYearEnd()).thenReturn(17);
        when(respRules.lifetimeContributionLimit()).thenReturn(Money.of(50_000));

        var offers = DependantOptions.offers(plan, base, calendar, respRules);
        assertThat(offers).hasSize(2);
        assertThat(offers).allSatisfy(o -> assertThat(o.own()).isNotNull());
    }
}
