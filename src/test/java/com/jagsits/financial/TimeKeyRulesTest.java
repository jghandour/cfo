package com.jagsits.financial;

import static com.jagsits.financial.RuleScopes.ACCOUNTING;
import static com.jagsits.financial.RuleScopes.BASE;
import static com.jagsits.financial.RuleScopes.COMMON;
import static com.jagsits.financial.RuleScopes.ESTATE;
import static com.jagsits.financial.RuleScopes.PLANNING;
import static org.assertj.core.api.Assertions.assertThat;

import com.jagsits.financial.common.ByCalendarYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.domain.JavaParameterizedType;
import java.time.Year;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Taxation years use {@code TaxYear} (or year-end {@code LocalDate}) and July–June benefit years use
 * {@code BenefitYear}, reserving raw {@code java.time.Year} for calendar-year reference tables, market returns, and
 * 4-digit CRA form-year JSON fields (docs/testing.md, Structural rules).
 */
@Tag("rules")
class TimeKeyRulesTest {

    private static final Set<String> TAXATION_YEAR_FIELD_NAMES =
            Set.of("taxYear", "taxationYear", "reassessedYear", "lossYear", "fiscalYear", "closingYear");

    private static final Set<String> BENEFIT_YEAR_FIELD_NAMES = Set.of("benefitYear", "baseYear", "paymentYear");

    /**
     * Taxation-year state in {@code planning.corporation}, {@code estate}, and loss/rework/arrears ledgers keys by
     * {@code TaxYear} (or year-end {@code LocalDate}), never raw {@code java.time.Year}; what is a calendar year's in
     * itself says so on its field ({@code @ByCalendarYear}: a payroll's year).
     */
    @Test
    void taxationYearStateUsesTaxYearNotRawYear() {
        var violations = new TreeSet<String>();
        for (var javaClass : ImportedClasses.main()) {
            if (isSkippedType(javaClass) || !isTaxationYearScope(javaClass)) {
                continue;
            }
            for (var field : javaClass.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)
                        || field.getModifiers().contains(JavaModifier.SYNTHETIC)
                        || field.isAnnotatedWith(ByCalendarYear.class)) {
                    continue;
                }
                if (isYearKeyedMapOrSet(field)) {
                    violations.add(javaClass.getName() + "." + field.getName() + " (" + describe(field) + ")");
                } else if (field.getRawType().isEquivalentTo(Year.class)
                        && TAXATION_YEAR_FIELD_NAMES.contains(field.getName())) {
                    violations.add(javaClass.getName() + "." + field.getName() + " (Year)");
                }
            }
        }
        assertThat(violations)
                .as("raw Year-keyed taxation state in corporations, estates, and loss/rework ledgers")
                .isEmpty();
    }

    /**
     * Benefit-year state in {@code personal.benefit.child}, {@code personal.benefit.credit}, and
     * {@code personal.benefit.oas} keys by {@code BenefitYear}, never raw {@code java.time.Year} (calendar-year
     * reference tables and {@code personal.benefit.cpp} earnings history excluded).
     */
    @Test
    void benefitYearStateUsesBenefitYearNotRawYear() {
        var violations = new TreeSet<String>();
        for (var javaClass : ImportedClasses.main()) {
            if (isSkippedType(javaClass) || !isBenefitYearScope(javaClass)) {
                continue;
            }
            for (var field : javaClass.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)
                        || field.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                    continue;
                }
                if (isYearKeyedMapOrSet(field)) {
                    violations.add(javaClass.getName() + "." + field.getName() + " (" + describe(field) + ")");
                } else if (field.getRawType().isEquivalentTo(Year.class)
                        && BENEFIT_YEAR_FIELD_NAMES.contains(field.getName())) {
                    violations.add(javaClass.getName() + "." + field.getName() + " (Year)");
                }
            }
        }
        assertThat(violations)
                .as("raw Year-keyed benefit-year state in personal.benefit")
                .isEmpty();
    }

    /**
     * TOSI status is tested on the dividend/payout receipt date ({@code TosiFree.isFree(PersonId, LocalDate)}), never
     * at year-end ({@code TosiFree.isFree(PersonId, Year)}), which misclassifies pre-event dividends on mid-year
     * marriages, divorces, or share rollouts.
     */
    @Test
    void tosiFreeChecksTakeADateNotAYear() {
        var violations = new TreeSet<String>();
        for (var javaClass : ImportedClasses.main()) {
            if (!javaClass.getPackageName().startsWith(PLANNING) || javaClass.isEquivalentTo(TosiFree.class)) {
                continue;
            }
            for (var call : javaClass.getMethodCallsFromSelf()) {
                if (call.getTargetOwner().isEquivalentTo(TosiFree.class)
                        && call.getName().equals("isFree")
                        && call.getTarget().getRawParameterTypes().size() == 2
                        && call.getTarget().getRawParameterTypes().get(0).isEquivalentTo(PersonId.class)
                        && call.getTarget().getRawParameterTypes().get(1).isEquivalentTo(Year.class)) {
                    violations.add(call.getOrigin().getFullName() + ":" + call.getLineNumber());
                }
            }
        }
        assertThat(violations)
                .as("callers using year-end TosiFree.isFree(PersonId, Year) instead of a receipt LocalDate")
                .isEmpty();
    }

    /**
     * A corporation can close more than one taxation year in a single calendar year (e.g., normal fiscal year-end plus
     * acquisition of control or wind-up). Per-closing projection maps in {@code planning.projection} must key by
     * {@code (CorporationId, TaxYear)}, never {@code CorporationId} alone.
     */
    @Test
    void closedCorporateSegmentsKeyByTaxYearNotCorporationAlone() {
        var violations = new TreeSet<String>();
        for (var javaClass : ImportedClasses.main()) {
            var pkg = javaClass.getPackageName();
            if (!pkg.startsWith(PLANNING + ".projection") || pkg.endsWith(".validation")) {
                continue;
            }
            for (var field : javaClass.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)
                        || field.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                    continue;
                }
                if (field.getType() instanceof JavaParameterizedType parameterized
                        && field.getRawType().isAssignableTo(Map.class)
                        && parameterized.getActualTypeArguments().size() == 2
                        && parameterized
                                .getActualTypeArguments()
                                .getFirst()
                                .toErasure()
                                .isEquivalentTo(CorporationId.class)) {
                    var name = field.getName().toLowerCase(java.util.Locale.ROOT);
                    if (name.contains("closed") || name.contains("segment")) {
                        violations.add(javaClass.getName() + "." + field.getName() + " (Map<CorporationId, ...>)");
                    }
                }
            }
        }
        assertThat(violations)
                .as("Map<CorporationId, ...> holding closed corporate segments without TaxYear in the key")
                .isEmpty();
    }

    private static boolean isSkippedType(JavaClass c) {
        if (c.isInterface()
                || c.isEnum()
                || c.getSimpleName().endsWith("Builder")
                || c.getSimpleName().endsWith("Tables")
                || c.getSimpleName().endsWith("Table")
                || c.getSimpleName().endsWith("Data")
                || c.getSimpleName().endsWith("Rules")) {
            return true;
        }
        return c.getPackageName().startsWith(COMMON + ".reference");
    }

    private static boolean isTaxationYearScope(JavaClass c) {
        var pkg = c.getPackageName();
        if (pkg.startsWith(PLANNING + ".corporation") || pkg.startsWith(ESTATE) || pkg.startsWith(ACCOUNTING)) {
            return true;
        }
        var name = c.getSimpleName();
        return name.contains("Loss")
                || name.contains("Rework")
                || name.contains("Reassess")
                || name.contains("CarryBack")
                || name.contains("CarryForward")
                || name.contains("Arrear");
    }

    private static boolean isBenefitYearScope(JavaClass c) {
        var pkg = c.getPackageName();
        return pkg.startsWith(BASE + ".personal.benefit.child")
                || pkg.startsWith(BASE + ".personal.benefit.credit")
                || pkg.startsWith(BASE + ".personal.benefit.oas");
    }

    private static boolean isYearKeyedMapOrSet(JavaField field) {
        if (!(field.getType() instanceof JavaParameterizedType parameterized)) {
            return false;
        }
        var raw = field.getRawType();
        if (!raw.isAssignableTo(Map.class) && !raw.isAssignableTo(Set.class)) {
            return false;
        }
        var args = parameterized.getActualTypeArguments();
        return !args.isEmpty() && args.getFirst().toErasure().isEquivalentTo(Year.class);
    }

    private static String describe(JavaField field) {
        return field.getRawType().getSimpleName() + "<Year"
                + (field.getRawType().isAssignableTo(Map.class) ? ", ..." : "") + ">";
    }
}
