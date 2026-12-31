package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.planning.business.HstMethod;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoan;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.util.List;
import java.util.function.BiFunction;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The plan's facts of its corporations, fixed through a run.
 *
 * @param lawChanges         what their tax is worked out under (a stress case's)
 * @param extraHstAssociates non-corporate associates' (sole proprietorships') supplies and tax for a corporation's
 *                           threshold period (ETA s. 127(2), (4); Streamlined Accounting (GST/HST) Regulations s.
 *                           2(3)(b)); empty when none
 */
@Builder(toBuilder = true)
public record CorporatePlan(
        List<Corporation> corporations,
        Market market,
        Timeline timeline,
        LifeEvents events,
        Associations associations,
        Shareholders shareholders,
        List<InterCorporateLoan> interCorporateLoans,
        LawChanges lawChanges,
        @Nullable BiFunction<CorporationId, TaxYear, HstMethod.AssociateSupply> extraHstAssociates,
        @Nullable Rate primeRate,
        @Nullable BiFunction<PropertyId, LocalDate, @Nullable Money> propertyValue,
        @Nullable BiFunction<PropertyId, LocalDate, @Nullable PropertyBasis> propertyBasis,
        @Nullable BiFunction<PropertyId, LocalDate, Money> staticPropertyEncumbrance,
        @Nullable BiFunction<CorporationId, LocalDate, Money> staticDebtBalance) {

    /**
     * Tax basis of a corporate real property as of a date: total adjusted cost base (including land transfer tax and
     * closing costs for in-plan purchases) and, for depreciable buildings, capital cost and current undepreciated
     * capital cost after CCA claimed through that date.
     */
    @Builder(toBuilder = true)
    public record PropertyBasis(
            Money adjustedCostBase,
            @Nullable Money buildingCapitalCost,
            @Nullable Money buildingUcc) {
        public PropertyBasis {
            requireNonNull(adjustedCostBase);
            if ((buildingCapitalCost == null) != (buildingUcc == null)) {
                throw new IllegalArgumentException(
                        "buildingCapitalCost and buildingUcc must both be set or both be null");
            }
        }
    }

    public static final BiFunction<CorporationId, TaxYear, HstMethod.AssociateSupply> NO_EXTRA_HST_ASSOCIATES =
            (_, _) -> HstMethod.AssociateSupply.NONE;

    public static final BiFunction<PropertyId, LocalDate, @Nullable Money> NO_PROPERTY_VALUE = (_, _) -> null;

    public static final BiFunction<PropertyId, LocalDate, @Nullable PropertyBasis> NO_PROPERTY_BASIS = (_, _) -> null;

    public static final BiFunction<PropertyId, LocalDate, Money> NO_PROPERTY_ENCUMBRANCE = (_, _) -> Money.ZERO;

    public static final BiFunction<CorporationId, LocalDate, Money> NO_STATIC_DEBT_BALANCE = (_, _) -> Money.ZERO;

    public CorporatePlan {
        corporations = List.copyOf(corporations);
        requireNonNull(market);
        requireNonNull(timeline);
        requireNonNull(events);
        requireNonNull(associations);
        requireNonNull(shareholders);
        interCorporateLoans = List.copyOf(interCorporateLoans);
        requireNonNull(lawChanges);
        extraHstAssociates = extraHstAssociates == null ? NO_EXTRA_HST_ASSOCIATES : extraHstAssociates;
        propertyValue = propertyValue == null ? NO_PROPERTY_VALUE : propertyValue;
        propertyBasis = propertyBasis == null ? NO_PROPERTY_BASIS : propertyBasis;
        staticPropertyEncumbrance =
                staticPropertyEncumbrance == null ? NO_PROPERTY_ENCUMBRANCE : staticPropertyEncumbrance;
        staticDebtBalance = staticDebtBalance == null ? NO_STATIC_DEBT_BALANCE : staticDebtBalance;
    }

    public static CorporatePlanBuilder builder() {
        return new CorporatePlanBuilder()
                .propertyValue(NO_PROPERTY_VALUE)
                .propertyBasis(NO_PROPERTY_BASIS)
                .staticPropertyEncumbrance(NO_PROPERTY_ENCUMBRANCE)
                .staticDebtBalance(NO_STATIC_DEBT_BALANCE);
    }

    public BiFunction<CorporationId, TaxYear, HstMethod.AssociateSupply> extraHstAssociatesOrNone() {
        return extraHstAssociates == null ? NO_EXTRA_HST_ASSOCIATES : extraHstAssociates;
    }

    public BiFunction<PropertyId, LocalDate, @Nullable Money> propertyValueOrNone() {
        return propertyValue == null ? NO_PROPERTY_VALUE : propertyValue;
    }

    public BiFunction<PropertyId, LocalDate, @Nullable PropertyBasis> propertyBasisOrNone() {
        return propertyBasis == null ? NO_PROPERTY_BASIS : propertyBasis;
    }

    public BiFunction<PropertyId, LocalDate, Money> staticPropertyEncumbranceOrNone() {
        return staticPropertyEncumbrance == null ? NO_PROPERTY_ENCUMBRANCE : staticPropertyEncumbrance;
    }

    public BiFunction<CorporationId, LocalDate, Money> staticDebtBalanceOrNone() {
        return staticDebtBalance == null ? NO_STATIC_DEBT_BALANCE : staticDebtBalance;
    }
}
