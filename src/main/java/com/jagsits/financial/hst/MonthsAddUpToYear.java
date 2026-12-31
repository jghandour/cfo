package com.jagsits.financial.hst;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.Builder;

/**
 * The months are the year's split: the twelve fiscal months or none, each of their amounts adding up to the year's
 * field of the same name, to the cent, each month's parts within its sales; the associates' supplies given for every
 * month or none, the part in Canada within them; with months, each passenger vehicle's fiscal month, without, none.
 * Reported on months.
 */
@Documented
@Constraint(validatedBy = MonthsAddUpToYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface MonthsAddUpToYear {

    String message() default "must be the year's twelve fiscal months, or none";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<MonthsAddUpToYear, HstRequest> {

        @Builder
        private record Flow(String name, Function<HstRequest.Month, Money> month, Function<HstRequest, Money> year) {}

        private static Flow flow(
                String name, Function<HstRequest.Month, Money> month, Function<HstRequest, Money> year) {
            return Flow.builder().name(name).month(month).year(year).build();
        }

        private static final List<Flow> FLOWS = List.of(
                flow("sales", HstRequest.Month::getSales, HstRequest::getSales),
                flow("exports", HstRequest.Month::getExports, HstRequest::getExports),
                flow("basicGrocerySales", HstRequest.Month::getBasicGrocerySales, HstRequest::getBasicGrocerySales),
                flow("realPropertySales", HstRequest.Month::getRealPropertySales, HstRequest::getRealPropertySales),
                flow(
                        "realPropertySalesToRegistrants",
                        HstRequest.Month::getRealPropertySalesToRegistrants,
                        HstRequest::getRealPropertySalesToRegistrants),
                flow(
                        "capitalRealPropertySales",
                        HstRequest.Month::getCapitalRealPropertySales,
                        HstRequest::getCapitalRealPropertySales),
                flow("capitalAssetSales", HstRequest.Month::getCapitalAssetSales, HstRequest::getCapitalAssetSales),
                flow("taxableExpenses", HstRequest.Month::getTaxableExpenses, HstRequest::getTaxableExpenses),
                flow(
                        "mealsAndEntertainment",
                        HstRequest.Month::getMealsAndEntertainment,
                        HstRequest::getMealsAndEntertainment),
                flow(
                        "longHaulTruckDriverMeals",
                        HstRequest.Month::getLongHaulTruckDriverMeals,
                        HstRequest::getLongHaulTruckDriverMeals),
                flow("capitalPurchases", HstRequest.Month::getCapitalPurchases, HstRequest::getCapitalPurchases),
                flow(
                        "realPropertyPurchases",
                        HstRequest.Month::getRealPropertyPurchases,
                        HstRequest::getRealPropertyPurchases));

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(HstRequest request, ConstraintValidatorContext context) {
            List<HstRequest.Month> months = request == null ? null : request.getMonths();
            if (months == null || months.stream().anyMatch(Objects::isNull)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            boolean valid = vehicles(request)
                            .allMatch(v -> v == null || v.findFiscalMonth().isPresent() != months.isEmpty())
                    || report(
                            context,
                            months.isEmpty()
                                    ? "a passenger vehicle's fiscalMonth is given only with the months"
                                    : "each passenger vehicle's fiscalMonth must be given with the months");
            if (months.isEmpty()) {
                return valid;
            }
            if (months.size() != QuickElectionWindow.MONTHS) {
                return report(context, context.getDefaultConstraintMessageTemplate());
            }
            for (var flow : FLOWS) {
                valid &= addsUp(months, flow.month(), flow.year().apply(request)) || reportFlow(context, flow.name());
            }
            valid &= months.stream()
                            .allMatch(m -> within(m.getCapitalRealPropertySales(), m.getRealPropertySales())
                                    && within(m.getRealPropertySalesToRegistrants(), m.getRealPropertySales()))
                    || report(
                            context,
                            "capitalRealPropertySales and realPropertySalesToRegistrants must be parts of the month's"
                                    + " realPropertySales");
            valid &= months.stream()
                            .allMatch(m -> m.getRealPropertySales() == null
                                    || m.getCapitalAssetSales() == null
                                    || within(m.getRealPropertySales().plus(m.getCapitalAssetSales()), m.getSales()))
                    || report(context, "realPropertySales and capitalAssetSales must be parts of the month's sales");
            long withAssociates = months.stream()
                    .filter(m -> m.findAssociatedSupplies().isPresent())
                    .count();
            if (withAssociates != 0 && withAssociates != months.size()) {
                return report(context, "associatedSupplies must be given for every month, or none");
            }
            valid &= months.stream()
                            .allMatch(m -> m.findAssociatedSuppliesInCanada()
                                    .map(inCanada -> m.findAssociatedSupplies()
                                            .filter(all -> !inCanada.isGreaterThan(all))
                                            .isPresent())
                                    .orElse(true))
                    || report(context, "associatedSuppliesInCanada must be part of the month's associatedSupplies");
            return valid;
        }

        @SuppressWarnings("ConstantValue")
        private static Stream<HstRequest.PassengerVehicle> vehicles(HstRequest request) {
            return Stream.of(request.getPassengerVehicles(), request.getZeroEmissionPassengerVehicles())
                    .filter(Objects::nonNull)
                    .flatMap(List::stream);
        }

        /** Whether a part is within its whole; true while either is missing (@NotNull reports it). */
        @SuppressWarnings("ConstantValue")
        private static boolean within(Money part, Money whole) {
            return part == null || whole == null || !part.isGreaterThan(whole);
        }

        /** Whether the months' amounts add up to the year's; true while any is missing (@NotNull reports it). */
        @SuppressWarnings("ConstantValue")
        private static boolean addsUp(
                List<HstRequest.Month> months, Function<HstRequest.Month, Money> amount, Money year) {
            var amounts = months.stream().map(amount).toList();
            return year == null
                    || amounts.stream().anyMatch(Objects::isNull)
                    || amounts.stream().collect(Money.summing()).minus(year).isZero();
        }

        private static boolean reportFlow(ConstraintValidatorContext context, String flow) {
            new Violations(context).parameter("flow", flow).at("{flow} must add up to the year's {flow}", "months");
            return false;
        }

        private static boolean report(ConstraintValidatorContext context, String message) {
            new Violations(context).at(message, "months");
            return false;
        }
    }
}
