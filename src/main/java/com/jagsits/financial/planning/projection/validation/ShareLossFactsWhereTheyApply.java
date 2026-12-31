package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.InvestmentAccount;
import com.jagsits.financial.planning.investment.Holdings;
import com.jagsits.financial.planning.investment.Investment;
import com.jagsits.financial.planning.investment.ListedHoldings;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A listed investment's s. 112(3) facts (ownedSince, taxableDividendsReceivedBefore, capitalDividendsReceivedBefore,
 * moreThanFivePercentOfAClassOwned) are given only where they reduce a loss: on a share (its type left out or
 * SHARE_OF_A_CORPORATION), held in an account that taxes its gains (not a registered plan's, whose loss is no
 * taxpayer's), as the capital property calculator refuses a disposition's dividends there. A trust's s. 112(3.2) and
 * (3.3) facts (exactlyFivePercentOfAClassOwned, designatedToCorporationsPartnershipsOrTrustsBefore,
 * deemedDispositionGain) on a trust's holdings alone: exactly 5% never with more than 5%, and a s. 104(4) day's gain
 * only where the trust had such a day before the plan.
 */
@Documented
@Constraint(validatedBy = ShareLossFactsWhereTheyApply.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ShareLossFactsWhereTheyApply {

    String NOT_A_SHARE = "dividends reduce a loss on a share alone (s. 112(3))";
    String REGISTERED = "a registered plan's loss is no taxpayer's (s. 112(3))";
    String TRUSTS = "a trust's alone (s. 112(3.2), (3.3))";
    String MORE_THAN_FIVE_PERCENT = "is more than 5% already (moreThanFivePercentOfAClassOwned)";
    String NO_DEEMED_DISPOSITION_DAY = "the trust had no s. 104(4) day before the plan (s. 112(3.3))";

    String message() default NOT_A_SHARE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ShareLossFactsWhereTheyApply, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var accounts = request.getAccounts();
            for (int i = 0; accounts != null && i < accounts.size(); i++) {
                account(violations, accounts.get(i), "accounts", i);
            }
            var corporations = request.getCorporations();
            for (int i = 0; corporations != null && i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                for (int j = 0;
                        corporation != null
                                && corporation.getAccounts() != null
                                && j < corporation.getAccounts().size();
                        j++) {
                    account(violations, corporation.getAccounts().get(j), "corporations", i, "accounts", j);
                }
            }
            var trusts = request.getTrusts();
            for (int i = 0; trusts != null && i < trusts.size(); i++) {
                var trust = trusts.get(i);
                if (trust != null) {
                    boolean dayBefore = request.getStartDate() != null
                            && trust.getCreated() != null
                            && trust.getTrustType() != null
                            && trust.findLastDeemedDispositionDayBefore(Year.from(request.getStartDate()))
                                    .isPresent();
                    trustHoldings(violations, trust.findHoldings().orElse(null), dayBefore, "trusts", i);
                }
            }
            return violations.none();
        }

        private static void account(Violations violations, @Nullable Account account, Object... path) {
            if (account instanceof InvestmentAccount invested) {
                holdings(violations, invested.getHoldings(), invested.taxesGains() ? null : REGISTERED, path);
                notATrusts(violations, invested.getHoldings(), path);
            }
        }

        /** A trust's facts given on another owner's investments. */
        @SuppressWarnings("ConstantValue")
        private static void notATrusts(Violations violations, @Nullable Holdings holdings, Object... path) {
            if (!(holdings instanceof ListedHoldings listed) || listed.getInvestments() == null) {
                return;
            }
            var investments = listed.getInvestments();
            for (int k = 0; k < investments.size(); k++) {
                var investment = investments.get(k);
                if (investment != null) {
                    for (var field : trusts(investment)) {
                        report(violations, TRUSTS, path, k, field);
                    }
                }
            }
        }

        private static void report(Violations violations, String why, Object[] path, int k, String field) {
            var at = new ArrayList<>(List.of(path));
            at.addAll(List.of("holdings", "investments", k, field));
            violations.at(why, at.toArray());
        }

        /**
         * Reports each listed investment's facts given where they can't apply: all of them where {@code owner} says
         * why, else on one that isn't a share.
         */
        @SuppressWarnings("ConstantValue")
        private static void holdings(
                Violations violations, @Nullable Holdings holdings, @Nullable String owner, Object... path) {
            if (!(holdings instanceof ListedHoldings listed) || listed.getInvestments() == null) {
                return;
            }
            var investments = listed.getInvestments();
            for (int k = 0; k < investments.size(); k++) {
                var investment = investments.get(k);
                if (investment == null) {
                    continue;
                }
                String why = owner != null
                        ? owner
                        : investment.findType().orElse(Investment.Type.SHARE_OF_A_CORPORATION)
                                        == Investment.Type.SHARE_OF_A_CORPORATION
                                ? null
                                : NOT_A_SHARE;
                if (why == null) {
                    continue;
                }
                for (var field : given(investment)) {
                    var at = new ArrayList<>(List.of(path));
                    at.addAll(List.of("holdings", "investments", k, field));
                    violations.at(why, at.toArray());
                }
            }
        }

        /**
         * A trust's listed investments' facts as anyone's, and its own: exactly 5% not with more than 5%, a s. 104(4)
         * day's gain only after such a day before the plan.
         */
        @SuppressWarnings("ConstantValue")
        private static void trustHoldings(
                Violations violations,
                @Nullable Holdings holdings,
                boolean deemedDispositionDayBefore,
                Object... path) {
            holdings(violations, holdings, null, path);
            if (!(holdings instanceof ListedHoldings listed) || listed.getInvestments() == null) {
                return;
            }
            var investments = listed.getInvestments();
            for (int k = 0; k < investments.size(); k++) {
                var investment = investments.get(k);
                if (investment == null) {
                    continue;
                }
                if (investment.isExactlyFivePercentOfAClassOwned() && investment.isMoreThanFivePercentOfAClassOwned()) {
                    report(violations, MORE_THAN_FIVE_PERCENT, path, k, "exactlyFivePercentOfAClassOwned");
                }
                if (investment.findDeemedDispositionGain().isPresent() && !deemedDispositionDayBefore) {
                    report(violations, NO_DEEMED_DISPOSITION_DAY, path, k, "deemedDispositionGain");
                }
                boolean share = investment.findType().orElse(Investment.Type.SHARE_OF_A_CORPORATION)
                        == Investment.Type.SHARE_OF_A_CORPORATION;
                if (!share) {
                    for (var field : trusts(investment)) {
                        report(violations, NOT_A_SHARE, path, k, field);
                    }
                }
            }
        }

        /** A trust's s. 112(3.2), (3.3) facts the investment gives. */
        private static List<String> trusts(Investment investment) {
            var given = new ArrayList<String>();
            if (investment.isExactlyFivePercentOfAClassOwned()) {
                given.add("exactlyFivePercentOfAClassOwned");
            }
            if (investment
                    .findDesignatedToCorporationsPartnershipsOrTrustsBefore()
                    .isPresent()) {
                given.add("designatedToCorporationsPartnershipsOrTrustsBefore");
            }
            if (investment.findDeemedDispositionGain().isPresent()) {
                given.add("deemedDispositionGain");
            }
            return given;
        }

        /** The s. 112(3) facts the investment gives. */
        private static List<String> given(Investment investment) {
            var given = new ArrayList<String>();
            if (investment.findOwnedSince().isPresent()) {
                given.add("ownedSince");
            }
            if (investment.findTaxableDividendsReceivedBefore().isPresent()) {
                given.add("taxableDividendsReceivedBefore");
            }
            if (investment.findCapitalDividendsReceivedBefore().isPresent()) {
                given.add("capitalDividendsReceivedBefore");
            }
            if (investment.isMoreThanFivePercentOfAClassOwned()) {
                given.add("moreThanFivePercentOfAClassOwned");
            }
            return given;
        }
    }
}
