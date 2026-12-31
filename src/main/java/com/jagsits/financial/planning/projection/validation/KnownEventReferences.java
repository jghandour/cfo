package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.drawdown.ConversionRule;
import com.jagsits.financial.planning.household.drawdown.FundingEntry;
import com.jagsits.financial.planning.household.drawdown.LifConversionRule;
import com.jagsits.financial.planning.household.drawdown.RrifConversionRule;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionEngine.BandChoicesRequest;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A start, an end, a corporation's closing, a freeze or an account's conversion at an event names what it's about in
 * the request: a person (AGE), a taxpayer (RETIREMENT, DEATH, PENSION_START), a household account (CONVERSION) or a
 * corporation (CLOSING), and the youngest dependant's age needs a dependant; a closing doesn't follow a closing
 * (closings are dated after the other events). The same for the bands a plan's choices are asked for, whose person is
 * a taxpayer in it.
 */
@Documented
@Constraint(validatedBy = {KnownEventReferences.Validator.class, KnownEventReferences.BandsValidator.class})
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownEventReferences {

    String message() default "must name a taxpayer in the plan";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class BandsValidator implements ConstraintValidator<KnownEventReferences, BandChoicesRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable BandChoicesRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getPlan() == null || request.getBands() == null) {
                return true;
            }
            var violations = new Violations(context);
            var plan = request.getPlan();
            for (int i = 0; i < request.getBands().size(); i++) {
                var band = request.getBands().get(i);
                if (band == null) {
                    continue;
                }
                var item = Validator.Item.builder().path(List.of("bands", i)).build();
                if (band.findPersonId()
                        .filter(id -> plan.findTaxpayer(id).isEmpty())
                        .isPresent()) {
                    Validator.report(violations, violations.defaultMessage(), item, "personId");
                }
                Validator.check(plan, violations, item, band.findStarts().orElse(null), "starts");
            }
            return violations.none();
        }
    }

    class Validator implements ConstraintValidator<KnownEventReferences, ProjectionRequest> {

        @Builder(toBuilder = true)
        private record Item(
                List<Object> path,
                @Nullable PlanDate starts,
                @Nullable PlanDate ends) {
            private Item {
                path = List.copyOf(path);
            }
        }

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            for (var item : items(request)) {
                check(request, violations, item, item.starts(), "starts");
                check(request, violations, item, item.ends(), "ends");
            }
            for (int i = 0; i < request.getCorporations().size(); i++) {
                var c = request.getCorporations().get(i);
                var closes = c.findCloses().orElse(null);
                var item = Item.builder()
                        .path(List.of("corporations", i))
                        .ends(closes)
                        .build();
                var freezes = c.findFreeze().map(Corporation.Freeze::getFreezes).orElse(null);
                check(
                        request,
                        violations,
                        Item.builder()
                                .path(List.of("corporations", i, "freeze"))
                                .build(),
                        freezes,
                        "freezes");
                switch (closes) {
                    case PlanDate.Closing _ ->
                        report(
                                violations,
                                "can't follow a closing: closings are dated after the other events",
                                item,
                                "closes");
                    case null, default -> check(request, violations, item, closes, "closes");
                }
            }
            var drawdown = request.getDrawdown();
            var conversions = drawdown == null ? List.<ConversionRule>of() : drawdown.getConversions();
            for (int i = 0; i < conversions.size(); i++) {
                var rule = conversions.get(i);
                if (rule == null) {
                    continue;
                }
                var item = Item.builder()
                        .path(List.of("drawdown", "conversions", i))
                        .build();
                check(request, violations, item, rule.getConverts(), "converts");
                switch (rule) {
                    case LifConversionRule lif -> {
                        check(request, violations, item, lif.getSmallBalanceFrom(), "smallBalanceFrom");
                        check(
                                request,
                                violations,
                                item,
                                lif.getShortenedLifeExpectancyFrom(),
                                "shortenedLifeExpectancyFrom");
                        check(request, violations, item, lif.getNonResidencyFrom(), "nonResidencyFrom");
                    }
                    case RrifConversionRule _ -> {}
                }
            }
            for (int i = 0; i < request.getProperties().size(); i++) {
                var p = request.getProperties().get(i);
                if (p == null) {
                    continue;
                }
                var item = Item.builder().path(List.of("properties", i)).build();
                check(request, violations, item, p.findAcquired().orElse(null), "acquired");
                check(request, violations, item, p.findSold().orElse(null), "sold");
            }
            for (int i = 0; i < request.getDebts().size(); i++) {
                var d = request.getDebts().get(i);
                if (d == null) {
                    continue;
                }
                var item = Item.builder().path(List.of("debts", i)).build();
                check(request, violations, item, d.findAdvanced().orElse(null), "advanced");
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static void check(
                ProjectionRequest request, Violations violations, Item item, @Nullable PlanDate date, String field) {
            switch (date) {
                case PlanDate.YearAfter after -> check(request, violations, item, after.getEvent(), field + ".event");
                case PlanDate.Death death
                when death.getPersonId() != null
                        && request.findTaxpayer(death.getPersonId()).isEmpty() ->
                    report(violations, violations.defaultMessage(), item, field, "personId");
                case PlanDate.Retirement retirement
                when retirement.getPersonId() != null
                        && request.findTaxpayer(retirement.getPersonId()).isEmpty() ->
                    report(violations, violations.defaultMessage(), item, field, "personId");
                case PlanDate.Age age
                when age.getPersonId() != null
                        && request.getPeople().stream().noneMatch(p -> Objects.equals(p.getId(), age.getPersonId())) ->
                    report(violations, "must name a person in the plan", item, field, "personId");
                case PlanDate.YoungestDependantAge _
                when request.getDependants().isEmpty() ->
                    report(violations, "needs a dependant in the plan", item, field);
                case PlanDate.YoungestDependantAge _
                when request.getDependants().stream().noneMatch(d -> d.getType() == Dependant.Type.CHILD) ->
                    report(violations, "needs a child dependant in the plan", item, field);
                case PlanDate.PensionStart start
                when start.getPersonId() != null
                        && request.findTaxpayer(start.getPersonId()).isEmpty() ->
                    report(violations, violations.defaultMessage(), item, field, "personId");
                case PlanDate.Conversion conversion
                when conversion.getAccountId() != null
                        && request.getAccounts().stream()
                                .noneMatch(a -> Objects.equals(a.getId(), conversion.getAccountId())) ->
                    report(violations, "must name an account in the plan", item, field, "accountId");
                case PlanDate.Closing closing
                when closing.getCorporationId() != null
                        && request.getCorporations().stream()
                                .noneMatch(c -> Objects.equals(c.getId(), closing.getCorporationId())) ->
                    report(violations, "must name a corporation in the plan", item, field, "corporationId");
                case PlanDate.Sale sale
                when sale.getPropertyId() != null
                        && request.getProperties().stream()
                                .noneMatch(p -> Objects.equals(p.getId(), sale.getPropertyId())) ->
                    report(violations, "must name a property in the plan", item, field, "propertyId");
                case null, default -> {}
            }
        }

        @SuppressWarnings("ConstantValue")
        private static List<Item> items(ProjectionRequest request) {
            var items = new ArrayList<Item>();
            for (int i = 0; i < request.getPeople().size(); i++) {
                int at = i;
                var person = request.getPeople().get(i);
                switch (person) {
                    case Taxpayer taxpayer -> {
                        taxpayer.findCpp()
                                .ifPresent(cpp -> items.add(Item.builder()
                                        .path(List.of("people", at, "cpp"))
                                        .starts(cpp.findStarts().orElse(null))
                                        .build()));
                        taxpayer.findOas()
                                .ifPresent(oas -> items.add(Item.builder()
                                        .path(List.of("people", at, "oas"))
                                        .starts(oas.findStarts().orElse(null))
                                        .build()));
                    }
                    case Dependant _ -> {}
                }
            }
            var budget = request.getBudget();
            if (budget != null) {
                for (int i = 0; i < budget.getExpenses().size(); i++) {
                    var e = budget.getExpenses().get(i);
                    if (e != null) {
                        items.add(Item.builder()
                                .path(List.of("budget", "expenses", i))
                                .starts(e.findStarts().orElse(null))
                                .ends(e.findEnds().orElse(null))
                                .build());
                    }
                }
                for (int i = 0; i < budget.getGroupShares().size(); i++) {
                    var s = budget.getGroupShares().get(i);
                    if (s != null) {
                        items.add(Item.builder()
                                .path(List.of("budget", "groupShares", i))
                                .starts(s.findStarts().orElse(null))
                                .ends(s.findEnds().orElse(null))
                                .build());
                    }
                }
                for (int i = 0; i < budget.getTransfers().size(); i++) {
                    var t = budget.getTransfers().get(i);
                    if (t != null) {
                        items.add(Item.builder()
                                .path(List.of("budget", "transfers", i))
                                .starts(t.findStarts().orElse(null))
                                .ends(t.findEnds().orElse(null))
                                .build());
                    }
                }
            }
            for (int i = 0; i < request.getIncomes().size(); i++) {
                var income = request.getIncomes().get(i);
                items.add(Item.builder()
                        .path(List.of("incomes", i))
                        .starts(income.findStarts().orElse(null))
                        .ends(income.findEnds().orElse(null))
                        .build());
            }
            for (int i = 0; i < request.getBusinesses().size(); i++) {
                var b = request.getBusinesses().get(i);
                var income = b.getBusinessIncome();
                if (income != null) {
                    items.add(Item.builder()
                            .path(List.of("businesses", i, "businessIncome"))
                            .starts(income.findStarts().orElse(null))
                            .ends(income.findEnds().orElse(null))
                            .build());
                }
                for (int j = 0; j < b.getRunningCosts().size(); j++) {
                    var cost = b.getRunningCosts().get(j);
                    if (cost != null) {
                        items.add(Item.builder()
                                .path(List.of("businesses", i, "runningCosts", j))
                                .starts(cost.findStarts().orElse(null))
                                .ends(cost.findEnds().orElse(null))
                                .build());
                    }
                }
            }
            for (int i = 0; i < request.getCorporations().size(); i++) {
                var c = request.getCorporations().get(i);
                var income = c.getBusinessIncome();
                if (income != null) {
                    items.add(Item.builder()
                            .path(List.of("corporations", i, "businessIncome"))
                            .starts(income.findStarts().orElse(null))
                            .ends(income.findEnds().orElse(null))
                            .build());
                }
                for (int j = 0; j < c.getRunningCosts().size(); j++) {
                    var cost = c.getRunningCosts().get(j);
                    if (cost != null) {
                        items.add(Item.builder()
                                .path(List.of("corporations", i, "runningCosts", j))
                                .starts(cost.findStarts().orElse(null))
                                .ends(cost.findEnds().orElse(null))
                                .build());
                    }
                }
                for (int j = 0; j < c.getDividends().size(); j++) {
                    var d = c.getDividends().get(j);
                    if (d != null) {
                        items.add(Item.builder()
                                .path(List.of("corporations", i, "dividends", j))
                                .starts(d.findStarts().orElse(null))
                                .ends(d.findEnds().orElse(null))
                                .build());
                    }
                }
            }
            for (int i = 0; i < request.getAccounts().size(); i++) {
                var account = request.getAccounts().get(i);
                var gains = account.findGainsToRealize().orElse(null);
                if (gains != null) {
                    items.add(Item.builder()
                            .path(List.of("accounts", i, "realizeGains"))
                            .starts(gains.getStarts())
                            .ends(gains.getEnds())
                            .build());
                }
            }
            for (int i = 0; i < request.getCorporations().size(); i++) {
                var c = request.getCorporations().get(i);
                for (int j = 0; j < c.getAccounts().size(); j++) {
                    var account = c.getAccounts().get(j);
                    var gains = account.findGainsToRealize().orElse(null);
                    if (gains != null) {
                        items.add(Item.builder()
                                .path(List.of("corporations", i, "accounts", j, "realizeGains"))
                                .starts(gains.getStarts())
                                .ends(gains.getEnds())
                                .build());
                    }
                }
            }
            var drawdown = request.getDrawdown();
            if (drawdown != null) {
                for (int i = 0; i < drawdown.getIncomeTargets().size(); i++) {
                    var target = drawdown.getIncomeTargets().get(i);
                    if (target != null) {
                        items.add(Item.builder()
                                .path(List.of("drawdown", "incomeTargets", i))
                                .starts(target.getStarts())
                                .ends(target.getEnds())
                                .build());
                    }
                }
                drawdown.findGisCeiling()
                        .ifPresent(gis -> items.add(Item.builder()
                                .path(List.of("drawdown", "gisCeiling"))
                                .starts(gis.getStarts())
                                .ends(gis.getEnds())
                                .build()));
                for (int i = 0; i < drawdown.getRrspDeductions().size(); i++) {
                    var deduction = drawdown.getRrspDeductions().get(i);
                    if (deduction != null) {
                        items.add(Item.builder()
                                .path(List.of("drawdown", "rrspDeductions", i))
                                .starts(deduction.getStarts())
                                .ends(deduction.getEnds())
                                .build());
                    }
                }
                var sources = drawdown.findSources().orElse(List.of());
                for (int i = 0; i < sources.size(); i++) {
                    var source = sources.get(i);
                    if (source == null) {
                        continue;
                    }
                    switch (source) {
                        case FundingEntry.Dividends dividends ->
                            items.add(Item.builder()
                                    .path(List.of("drawdown", "sources", i))
                                    .starts(dividends.findStarts().orElse(null))
                                    .ends(dividends.findEnds().orElse(null))
                                    .build());
                        // An account's or debt's place in the order has no dates.
                        case FundingEntry.Account _, FundingEntry.Debt _ -> {}
                    }
                }
            }
            return items;
        }

        private static void report(Violations violations, String message, Item item, String... field) {
            var path = new ArrayList<>(item.path());
            path.addAll(List.of(field));
            violations.at(message, path.toArray());
        }
    }
}
