package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.investment.Holdings;
import com.jagsits.financial.planning.investment.ListedHoldings;
import com.jagsits.financial.planning.investment.SummaryHoldings;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A holding's or a freeze's new shares' sharesElectedOutOfSpousalRollover (s. 70(6.2)) is a taxpayer's, with a spouse
 * in the plan to roll the shares to (s. 70(6)); a whole number of shares, each share a property (s. 248(1)), but where
 * it is all the holder's of the class; and at most the holder's shares of the class as entered, their holdings of one
 * class one pool (s. 47(1)). What's held at the death is the run's: it files at most that. An investment's (or summary
 * holdings') electedOutOfSpousalRolloverShare is on a non-registered account a taxpayer holds, with a spouse in the
 * plan: a registered plan passes by its own rules, and a corporation or a trust has no death to elect at.
 */
@Documented
@Constraint(validatedBy = ValidSpousalRolloverElections.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidSpousalRolloverElections {

    String NOT_A_TAXPAYER =
            "only a taxpayer's shares roll to a spouse at their death (s. 70(6)): a trust, a corporation"
                    + " or a dependant has no death in the plan to elect at";
    String NO_SPOUSE = "the plan has no spouse for the shares to roll over to (s. 70(6)): leave it out";
    String NOT_WHOLE = "must be a whole number of shares, or all the holder's of the class: the election is made share"
            + " by share (s. 70(6.2), s. 248(1) \"property\")";
    String PAST_THE_SHARES =
            "must be at most the holder's {shares} shares of the class: their holdings of one class are"
                    + " one pool (s. 47(1))";

    String NOT_A_TAXPAYERS_HOLDINGS = "only a taxpayer's holdings roll to a spouse at their death (s. 70(6)): a trust,"
            + " a corporation or a dependant has no death in the plan to elect at";
    String REGISTERED = "only a non-registered account's holdings roll to a spouse at their cost (s. 70(6)): a"
            + " registered plan passes by its own rules";
    String NO_SPOUSE_FOR_HOLDINGS = "the plan has no spouse for the holdings to roll over to (s. 70(6)): leave it out";

    String message() default NOT_A_TAXPAYER;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidSpousalRolloverElections, ProjectionRequest> {

        private static final String FIELD = "sharesElectedOutOfSpousalRollover";
        private static final String SHARE_FIELD = "electedOutOfSpousalRolloverShare";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.getPeople() == null) {
                return true;
            }
            var violations = new Violations(context);
            boolean couple = request.getPeople().stream().allMatch(Objects::nonNull) && request.hasCouple();
            var accounts = request.getAccounts();
            for (int i = 0; accounts != null && i < accounts.size(); i++) {
                var account = accounts.get(i);
                if (account != null) {
                    String why = !(account instanceof NonRegisteredAccount)
                            ? REGISTERED
                            : !heldByATaxpayer(request, account)
                                    ? NOT_A_TAXPAYERS_HOLDINGS
                                    : couple ? null : NO_SPOUSE_FOR_HOLDINGS;
                    elected(violations, why, account.findHoldings().orElse(null), "accounts", i);
                }
            }
            var corporations = request.getCorporations();
            for (int i = 0; corporations != null && i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                if (corporation == null) {
                    continue;
                }
                for (int j = 0;
                        corporation.getAccounts() != null
                                && j < corporation.getAccounts().size();
                        j++) {
                    var account = corporation.getAccounts().get(j);
                    if (account != null) {
                        elected(
                                violations,
                                NOT_A_TAXPAYERS_HOLDINGS,
                                account.findHoldings().orElse(null),
                                "corporations",
                                i,
                                "accounts",
                                j);
                    }
                }
                holdings(violations, request, couple, corporation, i);
                newShares(violations, request, couple, corporation, i);
            }
            var trusts = request.getTrusts();
            for (int i = 0; trusts != null && i < trusts.size(); i++) {
                var trust = trusts.get(i);
                if (trust != null) {
                    elected(
                            violations,
                            NOT_A_TAXPAYERS_HOLDINGS,
                            trust.findHoldings().orElse(null),
                            "trusts",
                            i);
                }
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static boolean heldByATaxpayer(ProjectionRequest request, Account account) {
            return Stream.concat(account.findOwnerId().stream(), account.findCoOwnerId().stream())
                    .anyMatch(id -> id != null && request.findTaxpayer(id).isPresent());
        }

        /** Each electedOutOfSpousalRolloverShare the holdings give, reported where {@code why} says it can't apply. */
        @SuppressWarnings("ConstantValue")
        private static void elected(
                Violations violations, @Nullable String why, @Nullable Holdings holdings, Object... path) {
            if (why == null) {
                return;
            }
            switch (holdings) {
                case SummaryHoldings summary -> {
                    if (summary.findElectedOutOfSpousalRolloverShare().isPresent()) {
                        report(violations, why, path, "holdings", SHARE_FIELD);
                    }
                }
                case ListedHoldings listed -> {
                    var investments = listed.getInvestments();
                    for (int k = 0; investments != null && k < investments.size(); k++) {
                        var investment = investments.get(k);
                        if (investment != null
                                && investment
                                        .findElectedOutOfSpousalRolloverShare()
                                        .isPresent()) {
                            report(violations, why, path, "holdings", "investments", k, SHARE_FIELD);
                        }
                    }
                }
                case null -> {}
            }
        }

        private static void report(Violations violations, String why, Object[] path, Object... field) {
            var at = new ArrayList<>(List.of(path));
            at.addAll(List.of(field));
            violations.at(why, at.toArray());
        }

        /** Each holder's elections on their holdings, pooled by class. */
        @SuppressWarnings("ConstantValue")
        private static void holdings(
                Violations violations, ProjectionRequest request, boolean couple, Corporation corporation, int i) {
            var holders = corporation.getShareholders();
            var pools = new LinkedHashMap<PoolKey, Pool>();
            for (int j = 0; holders != null && j < holders.size(); j++) {
                var holder = holders.get(j);
                if (holder == null || holder.getHolderId() == null || holder.getHoldings() == null) {
                    continue;
                }
                for (int k = 0; k < holder.getHoldings().size(); k++) {
                    var holding = holder.getHoldings().get(k);
                    if (holding == null || holding.getShares() == null || holding.getShareClassId() == null) {
                        continue;
                    }
                    var elected = holding.findSharesElectedOutOfSpousalRollover();
                    List<Object> path = List.of("corporations", i, "shareholders", j, "holdings", k, FIELD);
                    var pool = pools.computeIfAbsent(
                            PoolKey.builder()
                                    .holderId(holder.getHolderId())
                                    .shareClassId(holding.getShareClassId())
                                    .build(),
                            _ -> new Pool());
                    pool.shares = pool.shares.add(holding.getShares());
                    if (elected.isPresent() && electing(violations, request, couple, holder.getHolderId(), path)) {
                        pool.elected = pool.elected.add(elected.get());
                        pool.paths.add(path);
                    }
                }
            }
            pools.values().forEach(pool -> pool.check(violations));
        }

        /** Each holder's elections on the freeze's new shares, pooled. */
        @SuppressWarnings("ConstantValue")
        private static void newShares(
                Violations violations, ProjectionRequest request, boolean couple, Corporation corporation, int i) {
            var freeze = corporation.findFreeze();
            if (freeze.isEmpty() || freeze.get().getShareholders() == null) {
                return;
            }
            var subscribers = freeze.get().getShareholders();
            var pools = new LinkedHashMap<PartyId, Pool>();
            for (int j = 0; j < subscribers.size(); j++) {
                var shares = subscribers.get(j);
                if (shares == null || shares.getHolderId() == null || shares.getShares() == null) {
                    continue;
                }
                var elected = shares.findSharesElectedOutOfSpousalRollover();
                List<Object> path = List.of("corporations", i, "freeze", "shareholders", j, FIELD);
                var pool = pools.computeIfAbsent(shares.getHolderId(), _ -> new Pool());
                pool.shares = pool.shares.add(shares.getShares());
                if (elected.isPresent() && electing(violations, request, couple, shares.getHolderId(), path)) {
                    pool.elected = pool.elected.add(elected.get());
                    pool.paths.add(path);
                }
            }
            pools.values().forEach(pool -> pool.check(violations));
        }

        /** Whether the holder can elect at their death: a taxpayer with a spouse in the plan; reported where not. */
        private static boolean electing(
                Violations violations, ProjectionRequest request, boolean couple, PartyId holder, List<Object> path) {
            boolean taxpayer =
                    holder.findPerson().flatMap(request::findTaxpayer).isPresent();
            if (!taxpayer) {
                violations.at(NOT_A_TAXPAYER, path.toArray());
                return false;
            }
            if (!couple) {
                violations.at(NO_SPOUSE, path.toArray());
                return false;
            }
            return true;
        }

        @Builder
        private record PoolKey(PartyId holderId, ShareClassId shareClassId) {}

        /** A holder's shares of a class and what they elect of them, with the fields electing. */
        private static final class Pool {
            private BigDecimal shares = BigDecimal.ZERO;
            private BigDecimal elected = BigDecimal.ZERO;
            private final List<List<Object>> paths = new ArrayList<>();

            void check(Violations violations) {
                if (paths.isEmpty()) {
                    return;
                }
                boolean all = elected.compareTo(shares) == 0;
                boolean whole = elected.stripTrailingZeros().scale() <= 0;
                for (var path : paths) {
                    if (elected.compareTo(shares) > 0) {
                        violations.parameter("shares", shares.toPlainString()).at(PAST_THE_SHARES, path.toArray());
                    } else if (!whole && !all) {
                        violations.at(NOT_WHOLE, path.toArray());
                    }
                }
            }
        }
    }
}
