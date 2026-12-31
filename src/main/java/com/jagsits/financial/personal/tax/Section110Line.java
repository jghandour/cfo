package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The Division C deductions under ITA s. 110 that a final return and its separate return of rights or things share
 * under ss. 70(2)(c) and 114.2: line 25000 (s. 110(1)(f) net federal supplements) and line 25600 (s. 110(1)(f)(i)
 * treaty-exempt 15% and s. 110(1)(h) 35% of U.S. social security benefits). Across both returns their total may not
 * exceed what could be deducted under s. 110 if no separate return were filed.
 */
enum Section110Line {
    OTHER_PAYMENTS,
    TREATY_EXEMPT,
    US_SOCIAL_SECURITY;

    /** T1 order: line 25000, then line 25600 (s. 110(1)(f)(i) before s. 110(1)(h)). */
    static final List<Section110Line> ORDER = List.of(values());

    /**
     * Order when moving deductions from the final return to the separate return: s. 110(1)(h) first, then (f)(i), then
     * (f), keeping s. 110(1)(f) on the final return longest (s. 111(8) E(b) and s. 126(1)(b)(ii)(A)(III)).
     */
    static final List<Section110Line> MOVE_TO_SEPARATE_ORDER =
            List.of(US_SOCIAL_SECURITY, TREATY_EXEMPT, OTHER_PAYMENTS);

    static final String SHARED_DEDUCTIONS = "ITA s. 114.2";

    String electionName() {
        return switch (this) {
            case OTHER_PAYMENTS -> SHARED_DEDUCTIONS + ", T1 line 25000";
            case TREATY_EXEMPT -> SHARED_DEDUCTIONS + ", T1 line 25600 (s. 110(1)(f)(i))";
            case US_SOCIAL_SECURITY -> SHARED_DEDUCTIONS + ", T1 line 25600 (s. 110(1)(h))";
        };
    }

    Optional<Money> get(PersonalTaxRequest.SeparateReturnClaims claims) {
        return switch (this) {
            case OTHER_PAYMENTS -> claims.findOtherPaymentsDeduction();
            case TREATY_EXEMPT -> claims.findTreatyExemptDeduction();
            case US_SOCIAL_SECURITY -> claims.findUsSocialSecurityDeduction();
        };
    }

    void set(PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder claims, Money amount) {
        switch (this) {
            case OTHER_PAYMENTS -> claims.otherPaymentsDeduction(amount);
            case TREATY_EXEMPT -> claims.treatyExemptDeduction(amount);
            case US_SOCIAL_SECURITY -> claims.usSocialSecurityDeduction(amount);
        }
    }

    Money of(PersonalTax tax) {
        return switch (this) {
            case OTHER_PAYMENTS -> tax.supplementsDeduction() == null ? Money.ZERO : tax.supplementsDeduction();
            case US_SOCIAL_SECURITY ->
                tax.usSocialSecurityDeduction() == null ? Money.ZERO : tax.usSocialSecurityDeduction();
            case TREATY_EXEMPT -> {
                Money additional = tax.additionalDeductions() == null ? Money.ZERO : tax.additionalDeductions();
                Money usSs = tax.usSocialSecurityDeduction() == null ? Money.ZERO : tax.usSocialSecurityDeduction();
                yield additional.minus(usSs).atLeastZero();
            }
        };
    }

    Money ofSeparate(PersonalTax tax) {
        return switch (this) {
            case OTHER_PAYMENTS ->
                tax.findRightsOrThingsOtherPaymentsDeduction().orElse(Money.ZERO);
            case TREATY_EXEMPT -> tax.findRightsOrThingsTreatyExemptDeduction().orElse(Money.ZERO);
            case US_SOCIAL_SECURITY ->
                tax.findRightsOrThingsUsSocialSecurityDeduction().orElse(Money.ZERO);
        };
    }

    static Map<Section110Line, Money> amounts(PersonalTax tax) {
        var map = new EnumMap<Section110Line, Money>(Section110Line.class);
        for (var line : ORDER) {
            map.put(line, line.of(tax));
        }
        return map;
    }

    static Map<Section110Line, Money> amountsSeparate(PersonalTax tax) {
        var map = new EnumMap<Section110Line, Money>(Section110Line.class);
        for (var line : ORDER) {
            map.put(line, line.ofSeparate(tax));
        }
        return map;
    }

    static Money total(PersonalTax tax) {
        return Money.sum(amounts(tax).values());
    }

    static Money totalSeparate(PersonalTax tax) {
        return Money.sum(amountsSeparate(tax).values());
    }

    static Map<Section110Line, Money> given(PersonalTaxRequest.@Nullable SeparateReturnClaims claims) {
        var map = new EnumMap<Section110Line, Money>(Section110Line.class);
        if (claims != null) {
            for (var line : ORDER) {
                line.get(claims).ifPresent(a -> map.put(line, a));
            }
        }
        return map;
    }

    /**
     * Final return's s. 110 caps: each given line stands; each left out takes up to its own entitlement within what
     * {@code oneTotal} leaves after every s. 110 line given on either return, in T1 order.
     */
    static TaxpayerIncome.Section110Caps fillFinal(
            Money oneTotal,
            Map<Section110Line, Money> fullFinal,
            Map<Section110Line, Money> finalGiven,
            Map<Section110Line, Money> separateGiven) {
        Money room = oneTotal.minus(Money.sum(finalGiven.values()))
                .minus(Money.sum(separateGiven.values()))
                .atLeastZero();
        var filled = new EnumMap<Section110Line, Money>(Section110Line.class);
        for (var line : ORDER) {
            Money explicit = finalGiven.get(line);
            if (explicit != null) {
                filled.put(line, explicit);
            } else {
                Money taken = getRequired(fullFinal, line).min(room);
                filled.put(line, taken);
                room = room.minus(taken);
            }
        }
        return toCaps(filled);
    }

    /**
     * Separate return's s. 110 caps: each given line stands; each left out takes what {@code oneTotal} leaves after
     * the final return's filed s. 110 deductions and the separate return's given s. 110 lines, within the taxpayer's
     * entitlement ({@code entitlement}), in T1 order.
     */
    static TaxpayerIncome.Section110Caps fillSeparate(
            Money oneTotal,
            Map<Section110Line, Money> entitlement,
            Map<Section110Line, Money> finalFiled,
            Map<Section110Line, Money> separateGiven) {
        Money room = oneTotal.minus(Money.sum(finalFiled.values()))
                .minus(Money.sum(separateGiven.values()))
                .atLeastZero();
        var filled = new EnumMap<Section110Line, Money>(Section110Line.class);
        for (var line : ORDER) {
            Money explicit = separateGiven.get(line);
            if (explicit != null) {
                filled.put(line, explicit);
            } else {
                Money taken = getRequired(entitlement, line).min(room);
                filled.put(line, taken);
                room = room.minus(taken);
            }
        }
        return toCaps(filled);
    }

    /**
     * Moves {@code amount} of s. 110 deductions onto the separate return in {@link #MOVE_TO_SEPARATE_ORDER}, each line
     * within {@code entitlement}.
     */
    static Map<Section110Line, Money> allocateToSeparate(Money amount, Map<Section110Line, Money> entitlement) {
        var allocated = new EnumMap<Section110Line, Money>(Section110Line.class);
        Money left = amount.atLeastZero();
        for (var line : MOVE_TO_SEPARATE_ORDER) {
            Money taken = getRequired(entitlement, line).min(left);
            allocated.put(line, taken);
            left = left.minus(taken);
        }
        return allocated;
    }

    static TaxpayerIncome.Section110Caps toCaps(Map<Section110Line, Money> amounts) {
        return TaxpayerIncome.Section110Caps.builder()
                .otherPayments(getRequired(amounts, OTHER_PAYMENTS))
                .treatyExempt(getRequired(amounts, TREATY_EXEMPT))
                .usSocialSecurity(getRequired(amounts, US_SOCIAL_SECURITY))
                .build();
    }

    static void claim(
            PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder claims,
            Map<Section110Line, Money> amounts) {
        for (var line : ORDER) {
            line.set(claims, getRequired(amounts, line));
        }
    }

    static void claim(
            PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder claims,
            TaxpayerIncome.Section110Caps caps) {
        if (caps.otherPayments() != null) {
            claims.otherPaymentsDeduction(caps.otherPayments());
        }
        if (caps.treatyExempt() != null) {
            claims.treatyExemptDeduction(caps.treatyExempt());
        }
        if (caps.usSocialSecurity() != null) {
            claims.usSocialSecurityDeduction(caps.usSocialSecurity());
        }
    }
}
