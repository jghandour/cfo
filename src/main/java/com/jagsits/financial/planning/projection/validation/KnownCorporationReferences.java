package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.ExpenseCategory;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.budget.PaidByMethod;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * What a corporation id (each names one: {@code @PlanReference}) leaves to say: a corporate expense's taxable benefit
 * goes to a person, a reimbursed one needs a shareholder loan account for whoever pays it, every shareholder's holderId
 * names a person, dependant, another corporation or a trust in the request, and funding dividend recipients are people;
 * a closing corporation holding another still open is held by one corporation alone.
 */
@Documented
@Constraint(validatedBy = KnownCorporationReferences.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownCorporationReferences {

    String message() default "must be a corporation id";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownCorporationReferences, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            Set<CorporationId> corporations = PlanIds.of(context).corporations();

            // A dependant's dividends leave the plan, worked out ahead; one out of a pool is decided in the run.
            var corporationList = request.getCorporations();
            for (int i = 0; i < corporationList.size(); i++) {
                var c = corporationList.get(i);
                if (c == null || c.getDividends() == null) {
                    continue;
                }
                for (int j = 0; j < c.getDividends().size(); j++) {
                    var d = c.getDividends().get(j);
                    if (d == null
                            || d.getAmount() == null
                            || d.getAmount().findPool().isEmpty()) {
                        continue;
                    }
                    boolean dependants = c.getShareholders().stream()
                            .filter(h -> h.getHolderId() != null && h.getHoldings() != null)
                            .filter(h -> h.getHoldings().stream()
                                    .anyMatch(
                                            holding -> Objects.equals(holding.getShareClassId(), d.getShareClassId())))
                            .anyMatch(h -> h.getHolderId()
                                    .findPerson()
                                    .flatMap(request::findDependant)
                                    .isPresent());
                    if (dependants) {
                        violations.at(
                                "can't pay a dependant out of a pool: their dividends leave the plan, a FIXED amount",
                                "corporations",
                                i,
                                "dividends",
                                j,
                                "amount");
                    }
                }
            }
            if (request.getBudget() != null) {
                var expenses = request.getBudget().getExpenses();
                for (int i = 0; i < expenses.size(); i++) {
                    var paidBy = expenses.get(i).findPaidBy().orElse(null);
                    if (paidBy == null || paidBy.getCorporationId() == null) {
                        continue;
                    }
                    var payer = paidBy.getCorporationId();
                    if (!corporations.contains(payer)) {
                        continue; // reported on the id (@PlanReference); what follows needs it known
                    }
                    if (paidBy.findTaxableBenefitTo()
                            .filter(to -> request.findTaxpayer(to).isEmpty())
                            .isPresent()) {
                        violations.at("must be a person id", "budget", "expenses", i, "paidBy", "taxableBenefitToId");
                    } else if (paidBy.getCategory() == ExpenseCategory.PRIVATE_HEALTH_SERVICES_PLAN
                            && paidBy.findTaxableBenefitTo().isPresent()) {
                        violations.at(
                                "must be left out for a private health services plan (tax-free to the employee, ITA s. 6(1)(a)(i))",
                                "budget",
                                "expenses",
                                i,
                                "paidBy",
                                "taxableBenefitToId");
                    }
                    if (paidBy.getMethod() == PaidByMethod.REIMBURSED
                            && request.findShareholderLoan(
                                            payer,
                                            expenses.get(i).findFromAccountId().orElse(null))
                                    .isEmpty()) {
                        violations.at(
                                "needs a SHAREHOLDER_LOAN account in the corporation for the owner of the account it's paid from",
                                "budget",
                                "expenses",
                                i,
                                "paidBy",
                                "method");
                    }
                }
                var groupShares = request.getBudget().getGroupShares();
                for (int i = 0; i < groupShares.size(); i++) {
                    var share = groupShares.get(i);
                    var paidBy = share == null ? null : share.getPaidBy();
                    if (paidBy == null || paidBy.getCorporationId() == null) {
                        continue;
                    }
                    var payer = paidBy.getCorporationId();
                    if (!corporations.contains(payer)) {
                        continue; // reported on the id (@PlanReference); what follows needs it known
                    }
                    if (paidBy.findTaxableBenefitTo()
                            .filter(to -> request.findTaxpayer(to).isEmpty())
                            .isPresent()) {
                        violations.at(
                                "must be a person id", "budget", "groupShares", i, "paidBy", "taxableBenefitToId");
                    } else if (paidBy.getCategory() == ExpenseCategory.PRIVATE_HEALTH_SERVICES_PLAN
                            && paidBy.findTaxableBenefitTo().isPresent()) {
                        violations.at(
                                "must be left out for a private health services plan (tax-free to the employee, ITA s. 6(1)(a)(i))",
                                "budget",
                                "groupShares",
                                i,
                                "paidBy",
                                "taxableBenefitToId");
                    }
                    if (paidBy.getMethod() == PaidByMethod.REIMBURSED && share.getGroup() != null) {
                        boolean missingLoan = expenses.stream()
                                .filter(e -> share.getGroup().equals(e.getGroup())
                                        && e.findPaidBy().isEmpty()
                                        && e.findCarryingChargeFor().isEmpty()
                                        && !e.isInKind())
                                .anyMatch(e -> request.findShareholderLoan(
                                                payer, e.findFromAccountId().orElse(null))
                                        .isEmpty());
                        if (missingLoan) {
                            violations.at(
                                    "needs a SHAREHOLDER_LOAN account in the corporation for the owner of the account each expense in the group is paid from",
                                    "budget",
                                    "groupShares",
                                    i,
                                    "paidBy",
                                    "method");
                        }
                    }
                }
            }
            var list = request.getCorporations();
            for (int i = 0; i < list.size(); i++) {
                Corporation c = list.get(i);
                var shareholders = c.getShareholders();
                for (int j = 0; j < shareholders.size(); j++) {
                    var holder = shareholders.get(j).getHolderId();
                    if (holder != null && (!holder.resolved() || holder.equals(c.getId()))) {
                        violations.at(
                                "must be a person, another corporation or a trust id",
                                "corporations",
                                i,
                                "shareholders",
                                j,
                                "holderId");
                    }
                }
                if (c.isDistributedOnWindingUp()) {
                    if (c.findCloses().isEmpty()) {
                        violations.at("requires closes to be set", "corporations", i, "distributedOnWindingUp");
                    } else if (!soleCorporateHolder(c)
                            || c.getShareholders()
                                    .getFirst()
                                    .getHolderId()
                                    .findCorporation()
                                    .filter(corporations::contains)
                                    .isEmpty()) {
                        violations.at(
                                "requires a single parent corporation in the plan holding all its shares (ITA s. 88(1))",
                                "corporations",
                                i,
                                "distributedOnWindingUp");
                    }
                }
            }
            reportSharesDistributedWithoutAParent(request, violations);
            return violations.none();
        }

        /**
         * A closing corporation holding shares of another of the plan's corporations still open after its closing
         * day distributes them as they are (s. 88(1)(a), 69(5)): the plan covers that only into one corporation
         * holding all its shares, its parent, to which they pass at their cost amount (docs/model/README.md, Scope).
         */
        private static void reportSharesDistributedWithoutAParent(ProjectionRequest request, Violations violations) {
            var calendar = request.getTaxpayers().stream().allMatch(Validator::isComplete)
                    ? request.getPeopleCalendar()
                    : null;
            var list = request.getCorporations();
            for (int i = 0; i < list.size(); i++) {
                var c = list.get(i);
                var closes = c == null ? Optional.<LocalDate>empty() : closingDay(c, calendar);
                if (closes.isEmpty() || soleCorporateHolder(c)) {
                    continue;
                }
                boolean holdsOneStillOpen = list.stream()
                        .filter(held -> held != null && !Objects.equals(c.getId(), held.getId()))
                        .filter(held -> held.getShareholders().stream()
                                .anyMatch(h -> h != null
                                        && c.getId() != null
                                        && c.getId().equals(h.getHolderId())))
                        .anyMatch(held -> held.findCloses().isEmpty()
                                || closingDay(held, calendar)
                                        .map(day -> day.isAfter(closes.get()))
                                        .orElse(false));
                if (holdsOneStillOpen) {
                    violations.at(
                            "can't distribute another plan corporation's shares with no 90% corporate holder, or with"
                                    + " other holders beside it: not covered (one corporation must hold all its"
                                    + " shares)",
                            "corporations", i, "closes");
                }
            }
        }

        private static Optional<LocalDate> closingDay(Corporation c, @Nullable LifeEvents calendar) {
            return c.findCloses().flatMap(closes -> switch (closes) {
                case PlanDate.Date date -> Optional.ofNullable(date.getDate());
                case PlanDate.Closing _ -> Optional.empty();
                default -> calendar == null ? Optional.empty() : dayOf(closes, calendar);
            });
        }

        private static Optional<LocalDate> dayOf(PlanDate closes, LifeEvents calendar) {
            try {
                return closes.findDay(calendar);
            } catch (NoSuchElementException _) {
                // An event of a person the request doesn't have: KnownEventReferences reports it.
                return Optional.empty();
            }
        }

        /** Held by one corporation alone, with no freeze's growth shares held by others. */
        private static boolean soleCorporateHolder(Corporation c) {
            var holders = c.getShareholders().stream()
                    .map(h -> h == null ? null : h.getHolderId())
                    .distinct()
                    .toList();
            return holders.size() == 1
                    && holders.getFirst() != null
                    && holders.getFirst().findCorporation().isPresent()
                    && c.findFreeze().isEmpty();
        }

        private static boolean isComplete(@Nullable Taxpayer person) {
            return person != null
                    && person.getBirthDate() != null
                    && person.getRetirementDate() != null
                    && person.getLifeExpectancy() != null;
        }
    }
}
