package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each holding's name is its own and it has the values its days take (the s. 104(4) day's, unless it's wound up by
 * then, each distribution of a share of it); a distributed property is a share of a holding it names, on the distribution's date in the tax year, or
 * has its own cost amount and value; the shares of a holding add up to no more than all of it, as the parts a
 * distributed property was received in do.
 */
@Documented
@Constraint(validatedBy = HoldingsDistributed.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface HoldingsDistributed {

    String message() default "must not be null: a day of the year's takes it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<HoldingsDistributed, EstateIncomeTaxRequest> {

        private final EstateRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(EstateIncomeTaxRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getHoldings() == null || request.getDistributions() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            boolean valid = true;
            var byName = new HashMap<String, Integer>();
            var holdings = request.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                if (holding != null && holding.getName() != null && byName.putIfAbsent(holding.getName(), i) != null) {
                    new Violations(context)
                            .parameter("name", holding.getName())
                            .at("duplicate name {name}", "holdings", i, "name");
                    valid = false;
                }
            }
            Optional<Year> year = request.getTrustType() == null ? Optional.empty() : request.findYear();
            var day = year.isPresent() ? request.findDeemedDispositionDay() : Optional.<LocalDate>empty();
            if (day.isPresent()) {
                for (int i = 0; i < holdings.size(); i++) {
                    var holding = holdings.get(i);
                    if (holding != null && holding.findFairMarketValue().isEmpty() && !woundUpBy(holding, day.get())) {
                        valid &= valued(context, holding, i, day.get());
                    }
                }
            }
            var shares = new HashMap<String, BigDecimal>();
            var distributions = request.getDistributions();
            for (int i = 0; i < distributions.size(); i++) {
                var distribution = distributions.get(i);
                if (distribution == null || distribution.getProperties() == null) {
                    continue;
                }
                var date = distribution.findDate();
                if (year.isPresent()
                        && date.isPresent()
                        && !request.taxYear(rules).contains(date.get())) {
                    valid = violation(context, "must be in the tax year", "distributions", i, "date");
                }
                for (var property : distribution.getProperties()) {
                    if (property == null || property.getName() == null) {
                        continue;
                    }
                    String received = receivedFromRefused(distribution, property);
                    if (received != null) {
                        valid = violation(context, received, "distributions", i, "properties");
                    }
                    var share = property.findShare();
                    if (share.isEmpty()) {
                        if (property.findCostAmount().isEmpty()
                                || property.findFairMarketValue().isEmpty()) {
                            valid = violation(
                                    context,
                                    "must each have a costAmount and fairMarketValue, or a share of a holding",
                                    "distributions",
                                    i,
                                    "properties");
                        }
                        continue;
                    }
                    var holding = byName.get(property.getName());
                    if (holding == null
                            || property.findCostAmount().isPresent()
                            || property.findFairMarketValue().isPresent()) {
                        valid = violation(
                                context,
                                "must name a holding where a share is given, with no costAmount or fairMarketValue",
                                "distributions",
                                i,
                                "properties");
                        continue;
                    }
                    if (date.isEmpty()) {
                        valid = violation(
                                context,
                                "must not be null where a property is a holding's share",
                                "distributions",
                                i,
                                "date");
                        continue;
                    }
                    valid &= valued(context, holdings.get(holding), holding, date.get());
                    if (shares.merge(property.getName(), share.get().value(), BigDecimal::add)
                                    .compareTo(BigDecimal.ONE)
                            > 0) {
                        new Violations(context)
                                .parameter("name", property.getName())
                                .at(
                                        "must add up to no more than all of holding {name}",
                                        "distributions",
                                        i,
                                        "properties");
                        valid = false;
                    }
                }
            }
            return valid;
        }

        /**
         * Why a property's receivedFrom is refused, if it is: given where s. 75(2) never applied to the trust (s.
         * 107(4.1) then asks nothing of it); a person named twice; a part smaller than the same person's contribution
         * (what s. 75(2) reaches of theirs is of what the trust received from them); or its parts, with the
         * contributions of those it doesn't name, past the whole property.
         */
        @SuppressWarnings("ConstantValue")
        private static @Nullable String receivedFromRefused(
                EstateIncomeTaxRequest.Distribution distribution, EstateIncomeTaxRequest.DistributedProperty property) {
            var received = property.getReceivedFrom();
            if (received == null || received.isEmpty()) {
                return null;
            }
            if (!distribution.isSubsection75Applied()) {
                return "must have no receivedFrom unless subsection75Applied";
            }
            var contributed = new HashMap<String, Ratio>();
            if (property.getContributions() != null) {
                property.getContributions().stream()
                        .filter(c -> c != null && c.getName() != null && c.getShare() != null)
                        .forEach(c -> contributed.merge(c.getName(), c.exactShare(), Ratio::plus));
            }
            Ratio whole = Ratio.ZERO;
            var named = new HashSet<String>();
            for (var part : received) {
                if (part == null || part.getShare() == null) {
                    continue;
                }
                whole = whole.plus(part.exactShare());
                if (part.getName() == null) {
                    continue;
                }
                if (!named.add(part.getName())) {
                    return "must name a person in receivedFrom once";
                }
                Ratio theirs = contributed.remove(part.getName());
                if (theirs != null && part.exactShare().compareTo(theirs) < 0) {
                    return "must have each receivedFrom share at least the same person's contribution's";
                }
            }
            for (Ratio others : contributed.values()) {
                whole = whole.plus(others);
            }
            return whole.compareTo(Ratio.ONE) > 0
                    ? "must have receivedFrom shares, with the other contributions', that add up to no more than 1"
                    : null;
        }

        /** Its shares cancelled on its winding-up by the end of the day: none left for the day to dispose of. */
        @SuppressWarnings("ConstantValue")
        private static boolean woundUpBy(EstateIncomeTaxRequest.Holding holding, LocalDate day) {
            return holding.findWindingUp()
                    .map(EstateIncomeTaxRequest.WindingUp::getDate)
                    .filter(date -> date != null && !date.isAfter(day))
                    .isPresent();
        }

        /** The convention's value for the day: the year end's for December 31, else the year end before's. */
        private static boolean valued(
                ConstraintValidatorContext context, EstateIncomeTaxRequest.Holding holding, int index, LocalDate day) {
            if (EstateIncomeTaxRequest.Holding.isYearEnd(day)) {
                return holding.findYearEndValue().isPresent()
                        || violation(
                                context,
                                context.getDefaultConstraintMessageTemplate(),
                                "holdings",
                                index,
                                "yearEndValue");
            }
            return holding.findPreviousYearEndValue().isPresent()
                    || violation(
                            context,
                            context.getDefaultConstraintMessageTemplate(),
                            "holdings",
                            index,
                            "previousYearEndValue");
        }

        private static boolean violation(
                ConstraintValidatorContext context, String message, String list, int index, String field) {
            new Violations(context).at(message, list, index, field);
            return false;
        }
    }
}
