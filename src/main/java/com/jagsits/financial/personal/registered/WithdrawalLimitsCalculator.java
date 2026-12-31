package com.jagsits.financial.personal.registered;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Engine;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A RRIF's or LIF's minimum withdrawal for a year and a LIF's maximum, its one entry point for the endpoint, the
 * projection and the specification. Locked-in rules: {@link LockedInRules}.
 */
public interface WithdrawalLimitsCalculator extends Calculator {

    WithdrawalLimits calculate(WithdrawalLimitsRequest request);

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    sealed interface WithdrawalLimits extends Warned<WithdrawalLimits> permits RrifLimits, LifLimits {

        Engine engine();

        Year year();

        int minimumAge();

        Minimum minimum();

        /**
         * A LIF's maximum, or the minimum where more (s. 146.3(1) "retirement income fund"); none for a RRIF, or where
         * the law caps each payment at a share of what the fund holds then ({@code valueShare}).
         */
        Optional<Money> findMaximumWithdrawal();

        Optional<Rate> findMaximumValueShare();
    }

    @JsonTypeName("RRIF")
    @Builder(toBuilder = true)
    record RrifLimits(Engine engine, Year year, int minimumAge, Minimum minimum, List<Warning> warnings)
            implements WithdrawalLimits {

        @Override
        public RrifLimits withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static RrifLimitsBuilder builder() {
            return new RrifLimitsBuilder().warnings(List.of());
        }

        public RrifLimits {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(year);
            requireNonNull(minimum);
        }

        @Override
        public Optional<Money> findMaximumWithdrawal() {
            return Optional.empty();
        }

        @Override
        public Optional<Rate> findMaximumValueShare() {
            return Optional.empty();
        }
    }

    @JsonTypeName("LIF")
    @Builder(toBuilder = true)
    record LifLimits(
            Engine engine,
            Year year,
            int minimumAge,
            Minimum minimum,
            Maximum maximum,
            @Nullable Unlocking unlocking,
            List<Warning> warnings)
            implements WithdrawalLimits {

        @Override
        public LifLimits withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static LifLimitsBuilder builder() {
            return new LifLimitsBuilder().warnings(List.of());
        }

        public LifLimits {
            warnings = List.copyOf(warnings);
            requireNonNull(engine);
            requireNonNull(year);
            requireNonNull(minimum);
            requireNonNull(maximum);
        }

        @Override
        public Optional<Money> findMaximumWithdrawal() {
            return maximum.findValueShare().isPresent()
                    ? Optional.empty()
                    : Optional.of(maximum.minimumPaid() ? minimum.amount() : maximum.amount());
        }

        @Override
        public Optional<Rate> findMaximumValueShare() {
            return maximum.findValueShare();
        }

        public Optional<Unlocking> findUnlocking() {
            return Optional.ofNullable(unlocking);
        }
    }

    @Builder(toBuilder = true)
    record Minimum(
            @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(1)", name = "RRIF minimum amount")
            @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "7308(4)", name = "RRIF prescribed factor")
            Rate rate,

            @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(1)", name = "RRIF minimum amount")
            Money amount) {

        public static final Minimum NIL =
                Minimum.builder().rate(Rate.ZERO).amount(Money.ZERO).build();

        public Minimum {
            requireNonNull(rate);
            requireNonNull(amount);
        }
    }

    /**
     * The pension law's: the January 1 balance ÷ F (rate is 1/F), or last year's earnings when more
     * ({@code fromEarnings}), then its rules for the first year and for money from another LIF. {@code minimumPaid}:
     * the minimum is more, so it's paid instead (a RRIF pays at least its minimum).
     *
     * @param valueShare where the law caps each payment at a share of what the fund holds just before it, not the year
     *                   at an amount ({@code amount} is then the share of January 1's balance): the whole fund from the
     *                   year of 90 under federal rules, prorated by the months left in its first year; null elsewhere
     */
    @Builder(toBuilder = true)
    record Maximum(
            @StatuteByJurisdiction(by = LockedInJurisdiction.class)
            Rate rate,

            @StatuteByJurisdiction(by = LockedInJurisdiction.class)
            Money amount,

            boolean fromEarnings,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146.3(1) \"retirement income fund\"",
                    name = "Retirement income fund")
            boolean minimumPaid,

            @StatuteByJurisdiction(by = LockedInJurisdiction.class) @Nullable
            Rate valueShare) {

        public Maximum {
            requireNonNull(rate);
            requireNonNull(amount);
        }

        public Optional<Rate> findValueShare() {
            return Optional.ofNullable(valueShare);
        }
    }

    /**
     * How the pension legislation lets money out of the locked-in account, on the day of the application: each way's
     * eligibility, what it allows, the one-time maximum and the first year the account may become a LIF. The owner's
     * choice among them is the caller's.
     *
     * @param engine what the unlocking read: the jurisdiction's rules and the YMPE's year
     * @param shortenedLifeExpectancy the physician's statement is made (a withdrawal of all of the account, or of part
     *                                where {@code shortenedLifeExpectancyAllowsPart})
     * @param nonResident the owner has been away from Canada the legislation's months or more (all of the account, or
     *                    part where {@code nonResidencyAllowsPart})
     * @param smallBalance where the request gave the owner's total: whether the age and the total are within the
     *                     small-balance rule (all of the account may go), and whether it may go to an RRSP or RRIF
     * @param oneTimeUnlockShare the share that may move to an RRSP or RRIF when the account becomes a LIF: nil when
     *                           the owner's age when the fund was established or the days since the transfer in fail
     *                           the legislation's rules; {@code oneTimeUnlockMaximum} is it of what the legislation's
     *                           words make it of: what was transferred in, less what came from another fund where that
     *                           is denied, less what was already unlocked of that transfer; or the funds in the fund
     *                           on the application, nil once a transfer was made
     * @param earliestLifYear the first year the owner may have the account as a LIF (the year they reach the
     *                        legislation's age)
     */
    @Builder(toBuilder = true)
    record Unlocking(
            Engine engine,

            @StatuteByJurisdiction(by = LockedInJurisdiction.class)
            boolean shortenedLifeExpectancy,

            @StatuteByJurisdiction(by = LockedInJurisdiction.class)
            boolean shortenedLifeExpectancyAllowsPart,

            @StatuteByJurisdiction(by = LockedInJurisdiction.class)
            boolean nonResident,

            @StatuteByJurisdiction(by = LockedInJurisdiction.class)
            boolean nonResidencyAllowsPart,

            @StatuteByJurisdiction(by = LockedInJurisdiction.class) @Nullable
            SmallBalance smallBalance,

            @StatuteByJurisdiction(by = LockedInJurisdiction.class)
            Rate oneTimeUnlockShare,

            @StatuteByJurisdiction(by = LockedInJurisdiction.class)
            Money oneTimeUnlockMaximum,

            @StatuteByJurisdiction(by = LockedInJurisdiction.class)
            Year earliestLifYear) {

        public Unlocking {
            requireNonNull(engine);
            requireNonNull(oneTimeUnlockShare);
            requireNonNull(oneTimeUnlockMaximum);
            requireNonNull(earliestLifYear);
        }

        public Optional<SmallBalance> findSmallBalance() {
            return Optional.ofNullable(smallBalance);
        }
    }

    /**
     * Whether a small balance may be unlocked.
     *
     * @param eligible the owner's age and total pass; {@code threshold} is the YMPE's share the total is compared with
     * @param transferAllowed the money may go to the owner's RRSP or RRIF rather than be paid to them; where not, the
     *                        legislation pays it to the holder in a lump sum, income when received
     */
    @Builder(toBuilder = true)
    record SmallBalance(
            @StatuteByJurisdiction(by = LockedInJurisdiction.class)
            boolean eligible,

            @StatuteByJurisdiction(by = LockedInJurisdiction.class)
            boolean transferAllowed,

            @StatuteByJurisdiction(by = LockedInJurisdiction.class)
            Money threshold) {

        public SmallBalance {
            requireNonNull(threshold);
        }
    }
}
