package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;

import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.DepreciableClass;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.Property;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.PropertyAtDeathRequest;
import com.jagsits.financial.personal.registered.RrspTestUtils;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import com.jagsits.financial.realty.RealPropertyTestUtils;
import jakarta.validation.Validator;
import java.util.Map;

/**
 * Wires the property at death calculator and its normalizer without Spring, as {@link EstateBeanConfig} does.
 */
public final class PropertyAtDeathTestUtils {

    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final EstateBeanConfig CONFIG = new EstateBeanConfig();

    static final PropertyAtDeathRules RULES =
            CONFIG.propertyAtDeathRules(REFERENCE, PersonalTaxEngineTestUtils.rules(), RrspTestUtils.rules());
    static final PropertyAtDeathCalculator CALCULATOR = CONFIG.propertyAtDeathCalculator(
            PersonalTaxEngineTestUtils.rules(), RULES, RealPropertyTestUtils.dispositions(), "test");
    static final Validator VALIDATOR = ValidatorTestUtils.of(
            Map.of(PassesAsTheLawAllows.Validator.class, () -> new PassesAsTheLawAllows.Validator(RULES)), CALCULATOR);
    static final PropertyAtDeathNormalizer NORMALIZER = CONFIG.propertyAtDeathNormalizer(VALIDATOR);

    private PropertyAtDeathTestUtils() {}

    public static PropertyAtDeathCalculator calculator() {
        return CALCULATOR;
    }

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static PropertyAtDeath calculate(PropertyAtDeathRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    static PropertyAtDeath calculate(PropertyAtDeathRequest.PropertyAtDeathRequestBuilder request) {
        return calculate(request.build());
    }

    /** A death on {@code date}, resident in Canada, with no spouse and no children or grandchildren. */
    static PropertyAtDeathRequest.PropertyAtDeathRequestBuilder death(String date) {
        return PropertyAtDeathRequest.builder().dateOfDeath(day(date));
    }

    /** The deceased's alone, worth {@code value}, passing to the estate. */
    static Property.PropertyBuilder property(String id, PropertyAtDeathCalculator.Type type, String value) {
        return Property.builder().id(id).type(type).fairMarketValue(money(value));
    }

    static Property.PropertyBuilder capitalProperty(String id, String value, String adjustedCostBase) {
        return property(id, PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY, value)
                .adjustedCostBase(money(adjustedCostBase));
    }

    static Property.PropertyBuilder depreciableProperty(String id, String classId, String value, String capitalCost) {
        return property(id, PropertyAtDeathCalculator.Type.DEPRECIABLE_PROPERTY, value)
                .classId(classId)
                .capitalCost(money(capitalCost));
    }

    /** A rental's class (the default), nothing added in the year. */
    static DepreciableClass.DepreciableClassBuilder depreciableClass(
            String id, String classNumber, String undepreciatedCapitalCost) {
        return DepreciableClass.builder()
                .id(id)
                .classNumber(classNumber)
                .undepreciatedCapitalCost(money(undepreciatedCapitalCost));
    }
}
