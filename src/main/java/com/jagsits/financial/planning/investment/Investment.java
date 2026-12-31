package com.jagsits.financial.planning.investment;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.common.Identifiable;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Yields;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.InvestmentId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Its yields are parts of its return: the distributions are reinvested or paid out and taxed each year (by its owner's
 * rules); the rest of the return is unrealized growth, taxed when sold.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@ValidCashHolding
public class Investment implements Identifiable<InvestmentId> {

    @NotNull
    @NotBlank
    InvestmentId id;

    @Nullable
    String name;

    /**
     * The security it is (a ticker or fund code): its owner's holdings of the same one, in the accounts they hold
     * alone, are identical properties whose cost base is averaged on each sale (ITA s. 47(1)). Empty: its own.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    String security;

    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money balance = Money.ZERO;

    /**
     * Empty: the balance, no unrealized gain (AccountNormalizer).
     */
    @PositiveOrZero
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.INCOME_TAX_ACT, section = "54 \"adjusted cost base\"", name = "Adjusted cost base")
    Money adjustedCostBase;

    /** Distributions included; empty: its account's (AccountNormalizer). */
    @DecimalMin("-0.5")
    @DecimalMax("0.5")
    @Getter(AccessLevel.NONE)
    @Nullable
    @Given
    Rate annualReturnRate;

    @NotNull
    @Valid
    @Builder.Default
    Yields yields = Yields.NONE;

    /**
     * A non-registered account's: of the units held at the death of a holder whose interest passes to their spouse,
     * the share their legal representative elects out of the spousal rollover (ITA s. 70(6.2)), each unit a property
     * (s. 248(1)) and the units of one security identical (s. 47(1)), so the share is a number of them. Empty: none.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "70(6.2)", name = "Election")
    @DecimalMin("0")
    @DecimalMax("1")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Rate electedOutOfSpousalRolloverShare;

    /**
     * What it is, as the forms ask: the section of T1 Schedule 3 and the part of T2 Schedule 6 a sale of it goes on, and
     * the investment allowance's class a corporation holding it has it in (ITA s. 181.2(4); T2 Schedule 33). Empty: a
     * share for Schedules 3 and 6 (a convention, docs/model/capital-property.md), in no allowance class.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Type type;

    /**
     * A share's: whether its owner, with the persons it doesn't deal with at arm's length (s. 251(1)), owns more than 5%
     * of the issued shares of a class of the corporation whose share it is, so that its dividends always count against
     * a loss on it (s. 112(3.01)(a)). A trust's: the trust, its corporate beneficiaries and the persons they don't deal
     * with at arm's length (s. 112(3.31)(a)(i), (3.32)(a)). Left out, not.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "112(3.01)",
            name = "Loss on share that is capital property — excluded dividends")
    boolean moreThanFivePercentOfAClassOwned;

    /**
     * A trust's share: whether the trust, its corporate beneficiaries and the persons they don't deal with at arm's
     * length own exactly 5% of the issued shares of a class of the corporation whose share it is: not more than 5%
     * (s. 112(3.31)(a)(i), (3.32)(a)), but not less than 5%, so that s. 112(3.2)(a)(ii)(C)(II) doesn't count the
     * dividends designated to a corporation among the taxable dividends. Left out, not: owning not more than 5%, they
     * own less.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
    boolean exactlyFivePercentOfAClassOwned;

    /**
     * A share's: the day its owner acquired the shares of it held on the start date (the latest, bought on several),
     * for s. 112(3.01)(b): dividends received on them before the plan, or in it, are left out of s. 112(3) only if
     * they were owned throughout the 365 days before their disposition. On or before the start date
     * (OwnedSinceBeforeStart). Empty: not established, so the shares count from the start date.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "112(3.01)",
            name = "Loss on share that is capital property — excluded dividends")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate ownedSince;

    /**
     * A share's: the taxable dividends its owner received on the shares of it held on the start date, before the plan.
     * A person's loss on them is less what (a) takes ((a)(ii)), a corporation's less all of them ((b)(i), s. 112(1)
     * deducting the whole of a dividend from a taxable Canadian corporation); a trust's those it kept or designated
     * under s. 104(19) to an individual (other than a trust), s. 112(3.2)(a)(ii)(A), (B). Empty: none.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @PositiveOrZero
    Money taxableDividendsReceivedBefore;

    /**
     * A share's: the capital dividends (s. 83(2) elected, not deemed taxable by s. 83(2.1)) its owner received on the
     * shares of it held on the start date, before the plan (s. 112(3)(a)(i), (b)(ii)). Empty: none.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @PositiveOrZero
    Money capitalDividendsReceivedBefore;

    /**
     * A trust's share: the taxable dividends it received on the shares of it held on the start date, before the plan,
     * and designated under s. 104(19) to a corporation, partnership or trust (s. 112(3.2)(b)(i)): T3 slip boxes 49 and
     * 23 to such a beneficiary. Empty: none.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.2)", name = "Stop-loss rule for shares held by a trust")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @PositiveOrZero
    Money designatedToCorporationsPartnershipsOrTrustsBefore;

    /**
     * A trust's share: the shares of it held on the start date were acquired because of s. 104(4) at the trust's last
     * deemed disposition day before the plan, and this is its capital gain on them from that day's deemed disposition
     * (nil where it gave a loss): s. 112(3.3) applies to them in place of (3.2), the dividends received before the plan
     * then those since the end of that day. Empty: not so acquired.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3.3)", name = "Loss on share held by trust — special cases")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @PositiveOrZero
    Money deemedDispositionGain;

    /**
     * The kinds of capital property a portfolio holds, each with its T1 Schedule 3 section and T2 Schedule 6 part
     * ({@code capitalProperty}) and its s. 181.2(4) class where it has one (Schedule 33's line).
     */
    @RequiredArgsConstructor
    public enum Type {
        /** Schedule 3's shares, Schedule 6 Part 1; s. 181.2(4)(a), line 401. */
        SHARE_OF_A_CORPORATION(CapitalPropertyRequest.Property.Type.SHARE),
        /** Schedule 3's units, Schedule 6 Part 4; no share of a corporation, in no class of s. 181.2(4). */
        UNIT_OF_A_MUTUAL_FUND_TRUST(CapitalPropertyRequest.Property.Type.MUTUAL_FUND_UNIT),
        /**
         * A bond, debenture, note or similar obligation of a corporation not a financial institution: Schedule 3's
         * bonds, Schedule 6 Part 3; s. 181.2(4)(c), line 403.
         */
        DEBT_OF_A_CORPORATION(CapitalPropertyRequest.Property.Type.BOND),
        /** Schedule 3's bonds, Schedule 6 Part 3; s. 181.2(4)(d), line 404. */
        LONG_TERM_DEBT_OF_A_FINANCIAL_INSTITUTION(CapitalPropertyRequest.Property.Type.BOND),
        /** A government's bond or note: Schedule 3's bonds, Schedule 6 Part 3; in no class of s. 181.2(4). */
        DEBT_OF_A_GOVERNMENT(CapitalPropertyRequest.Property.Type.BOND),
        /** Legal tender held inside an account: earns interest at its own rate, with no capital gain or loss. */
        CASH(null);

        private final CapitalPropertyRequest.Property.@Nullable Type capitalProperty;

        /** Its Schedule 3 section and Schedule 6 part, where it is capital property (empty for cash). */
        public Optional<CapitalPropertyRequest.Property.Type> findCapitalProperty() {
            return Optional.ofNullable(capitalProperty);
        }

        public boolean isCash() {
            return this == CASH;
        }
    }

    @JsonIgnore
    public boolean isCash() {
        return type == Type.CASH;
    }

    public Optional<Type> findType() {
        return Optional.ofNullable(type);
    }

    public Optional<Rate> findElectedOutOfSpousalRolloverShare() {
        return Optional.ofNullable(electedOutOfSpousalRolloverShare);
    }

    public Optional<String> findSecurity() {
        return Optional.ofNullable(security);
    }

    public Optional<LocalDate> findOwnedSince() {
        return Optional.ofNullable(ownedSince);
    }

    public Optional<Money> findTaxableDividendsReceivedBefore() {
        return Optional.ofNullable(taxableDividendsReceivedBefore);
    }

    public Optional<Money> findCapitalDividendsReceivedBefore() {
        return Optional.ofNullable(capitalDividendsReceivedBefore);
    }

    public Optional<Money> findDesignatedToCorporationsPartnershipsOrTrustsBefore() {
        return Optional.ofNullable(designatedToCorporationsPartnershipsOrTrustsBefore);
    }

    public Optional<Money> findDeemedDispositionGain() {
        return Optional.ofNullable(deemedDispositionGain);
    }

    Optional<Money> findAdjustedCostBase() {
        return Optional.ofNullable(adjustedCostBase);
    }

    @JsonIgnore
    public Money getAdjustedCostBase() {
        return findAdjustedCostBase()
                .orElseThrow(() -> new IllegalStateException("Investment " + id + " isn't normalized"));
    }

    public Optional<Rate> findAnnualReturnRate() {
        return Optional.ofNullable(annualReturnRate);
    }

    @JsonIgnore
    public Rate getAnnualReturnRate() {
        return findAnnualReturnRate()
                .orElseThrow(() -> new IllegalStateException("Investment " + id + " isn't normalized"));
    }
}
