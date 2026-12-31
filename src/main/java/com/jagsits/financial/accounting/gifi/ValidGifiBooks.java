package com.jagsits.financial.accounting.gifi;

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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Verifies that cent-exact books balance ({@code sum(assets) == sum(liabilities) + sum(equity)}), that no GIFI code
 * appears in more than one Schedule 100 or Schedule 125 section, that no computed total, subtotal, or out-of-scope
 * extraordinary-item line is supplied as a detail line, and that {@code roundingLine} names a GIFI code present on the
 * balance sheet.
 */
@Documented
@Constraint(validatedBy = ValidGifiBooks.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidGifiBooks {

    String message() default "invalid GIFI books";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidGifiBooks, GifiRequest> {

        /**
         * CRA Guide RC4088 GIFI total and subtotal codes on Schedules 100 and 125 (including partnership and farming
         * totals) that must not be supplied as detail lines to prevent double-counting.
         */
        private static final Set<String> TOTAL_LINES = Set.of(
                // Schedule 100 subtotals and grand totals
                "1599",
                "2008",
                "2009",
                "2178",
                "2179",
                "2589",
                "2599",
                "3139",
                "3450",
                "3499",
                "3545",
                "3550",
                "3575",
                "3585",
                "3620",
                "3640",
                "3680",
                "3849",
                // Schedule 125 subtotals and grand totals
                "8089",
                "8299",
                "8518",
                "8519",
                "9367",
                "9368",
                "9369",
                "9659",
                "9898",
                "9899",
                "9970",
                "9975",
                "9998",
                "9999");

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable GifiRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getAssets() == null
                    || request.getLiabilities() == null
                    || request.getEquity() == null) {
                return true;
            }
            if (hasIncomplete(request.getAssets())
                    || hasIncomplete(request.getLiabilities())
                    || hasIncomplete(request.getEquity())) {
                return true;
            }
            var violations = new Violations(context);
            Money totalAssets = sum(request.getAssets());
            Money totalLiabilitiesAndEquity = sum(request.getLiabilities()).plus(sum(request.getEquity()));
            if (!totalAssets.equals(totalLiabilitiesAndEquity)) {
                violations.at("total assets must equal total liabilities plus equity at cent precision", "assets");
            }
            checkTotalLines(violations, "assets", request.getAssets());
            checkTotalLines(violations, "liabilities", request.getLiabilities());
            checkTotalLines(violations, "equity", request.getEquity());
            if (request.getRevenue() != null && !hasIncomplete(request.getRevenue())) {
                checkTotalLines(violations, "revenue", request.getRevenue());
            }
            if (request.getExpenses() != null && !hasIncomplete(request.getExpenses())) {
                checkTotalLines(violations, "expenses", request.getExpenses());
            }
            if (request.getIncomeTaxes() != null && !hasIncomplete(request.getIncomeTaxes())) {
                checkTotalLines(violations, "incomeTaxes", request.getIncomeTaxes());
            }

            Set<String> seen100 = new HashSet<>(codes(request.getAssets()));
            checkCrossSection(violations, "liabilities", request.getLiabilities(), seen100, "Schedule 100");
            seen100.addAll(codes(request.getLiabilities()));
            checkCrossSection(violations, "equity", request.getEquity(), seen100, "Schedule 100");
            seen100.addAll(codes(request.getEquity()));

            Set<String> seen125 = new HashSet<>();
            if (request.getRevenue() != null && !hasIncomplete(request.getRevenue())) {
                seen125.addAll(codes(request.getRevenue()));
            }
            if (request.getExpenses() != null && !hasIncomplete(request.getExpenses())) {
                checkCrossSection(violations, "expenses", request.getExpenses(), seen125, "Schedule 125");
                seen125.addAll(codes(request.getExpenses()));
            }
            if (request.getIncomeTaxes() != null && !hasIncomplete(request.getIncomeTaxes())) {
                checkCrossSection(violations, "incomeTaxes", request.getIncomeTaxes(), seen125, "Schedule 125");
            }

            String roundingLine = request.getRoundingLine();
            if (roundingLine != null && !seen100.contains(roundingLine)) {
                violations.at("must match a GIFI code present in equity, liabilities, or assets", "roundingLine");
            }
            return violations.none();
        }

        private static void checkTotalLines(Violations violations, String section, List<GifiRequest.GifiLine> lines) {
            for (int i = 0; i < lines.size(); i++) {
                if (TOTAL_LINES.contains(lines.get(i).getCode())) {
                    violations.at("cannot supply a computed GIFI total line", section, i, "code");
                }
            }
        }

        private static void checkCrossSection(
                Violations violations,
                String section,
                List<GifiRequest.GifiLine> lines,
                Set<String> prior,
                String schedule) {
            for (int i = 0; i < lines.size(); i++) {
                if (prior.contains(lines.get(i).getCode())) {
                    violations
                            .parameter("schedule", schedule)
                            .at("GIFI code cannot appear in more than one {schedule} section", section, i, "code");
                }
            }
        }

        private static Set<String> codes(List<GifiRequest.GifiLine> lines) {
            var out = new HashSet<String>();
            for (var line : lines) {
                out.add(line.getCode());
            }
            return out;
        }

        private static boolean hasIncomplete(List<GifiRequest.GifiLine> lines) {
            return lines.stream().anyMatch(line -> line == null || line.getCode() == null || line.getAmount() == null);
        }

        private static Money sum(List<GifiRequest.GifiLine> lines) {
            return lines.stream().map(GifiRequest.GifiLine::getAmount).collect(Money.summing());
        }
    }
}
