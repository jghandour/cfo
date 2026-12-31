package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.TrustId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * A dividend received from a taxable Canadian corporation (Schedule 3's Part 1). From a corporation it's connected
 * with (s. 186(4): it controls it, or holds more than 10% of its voting shares and of their value), the Part IV tax
 * on it is its share of the payer's dividend refund (s. 186(1)(b)); from any other, 38 1/3% of it (s. 186(1)(a)).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@PayerShareholdingsOfThePayer
@CapitalDividendsAddUp
@EligibleDividendsAddUp
@AsTheTrustDesignated
public class TaxableDividendReceived {
    /**
     * The payer: another corporation in the request, whose return gives its refund for its taxation year there, or one
     * outside it.
     */
    @NotNull
    @NotBlank
    CorporationId fromCorporationId;

    /**
     * As the payer designated them. From a payer in the request that elected under s. 185.1(2), the calculator takes
     * the eligible as s. 185.1(2)(c) has them received: their pro rata portion of its separate dividend not eligible;
     * from one that elected under s. 184(3), the capital as (d) has them: their proportion of its separate taxable
     * dividend not eligible. From a payer outside the request, given with its figures (payer), or designated by a
     * trust (designatedByTrustId), as received: those portions already among the non-eligible, as the calculator
     * takes them as given.
     */
    @NotNull
    @Valid
    @Builder.Default
    Dividends dividends = Dividends.NONE;

    /**
     * Its capital dividends, by the day each of the payer's original dividends became payable: where the payer elects
     * under s. 184(3), the holder receives its proportion of each one's separate dividends ((d)(ii)), so its part of
     * each, against the excess that day. Given, they add up to the capital dividends; none given, its proportion of
     * each of the payer's capital dividends of the year is taken as the same.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "184(3)", name = "Election to treat excess as separate dividend")
    @Builder.Default
    List<@Valid @NotNull CapitalDividendReceived> capitalDividends = List.of();

    /**
     * Its eligible dividends as designated, by the day each of the payer's original dividends was paid: where the payer
     * elects under s. 185.1(2) on one, the holder receives its pro rata portion of that one's separate dividend
     * ((c), (d)). Given, they add up to the eligible dividends; none given, its portion of each of the payer's eligible
     * dividends of the year is taken as the same.
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "185.1(2)",
            name = "Election to treat excessive eligible dividend designation as an ordinary dividend")
    @Builder.Default
    List<@Valid @NotNull EligibleDividendReceived> eligibleDividends = List.of();

    /**
     * The payer's share classes and who holds them when it paid: whether the corporation controls it with the
     * persons it doesn't deal with at arm's length (s. 186(2)), and its shares of the payer's voting shares and of
     * their value (s. 186(4)(b)), each class's fair market value per share its own, voting rights included (s.
     * 186(4)(b)(ii), not s. 256(1.2)(g)'s value taken as non-voting), required where (b) decides (it holds more than
     * 10% of the voting shares without controlling the payer) and not read elsewhere; none given, it holds none of
     * the payer's shares.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "186(4)", name = "Connected corporations")
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Shareholdings payerShareholdings;

    /**
     * The trust whose return designated these dividends to it under s. 104(19): taxable dividends received by the
     * trust on the payer's shares, deemed received by it. Taken as the trust designated them (its T3 slip's boxes 49
     * and 23), the payer's s. 184(3) and s. 185.1(2) separate dividends already among what the trust received;
     * connected or not as payerShareholdings (the trust among the holders) and notAtArmsLengthPersons (the trust
     * among them, s. 251(1)(b)) decide (s. 186(2), (4)(a)). Left out, received on shares it holds.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(19)", name = "Designation in respect of taxable dividends")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    TrustId designatedByTrustId;

    /**
     * The payer's figures for its taxation year in which it paid the dividend (s. 186(1)(b)): a payer outside the
     * request's, or, with that year's last day (its taxYearEnd, Schedule 3 column D: a line for each of the
     * payer's tax years), a payer in the request's as the holder's return gives them, the payer's own return there not
     * read for the dividend. Left out for a payer in the request whose return gives them.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    PayerYear payer;

    /**
     * Whether it's the holder's part of its payer's winding-up payout (s. 84(2)), booked by the calculator; never a
     * request input. That payout is no original dividend the payer elected on (its excess past the CDA already
     * among its non-eligible, its eligible designation within the GRIP), so the holder's proportions of the separate
     * dividends (s. 184(3)(d)(ii), s. 185.1(2)(c)) leave it out.
     */
    @JsonIgnore
    @Builder.Default
    boolean onWindingUp = false;

    /**
     * Safe income on hand attributable to the shares on which the taxable dividend is received (ITA s. 55(2.1)(c))
     * when s. 55(2) applies: of the taxable dividend above this amount, what isn't its part of the portion subject to
     * Part IV not refunded in the series is deemed not to be a dividend and is instead a capital gain (s. 55(2)(a),
     * (c)). Empty: safe income covers the dividend or s. 55(2) does not apply.
     */
    @PositiveOrZero
    @Statute(act = Act.INCOME_TAX_ACT, section = "55(2.1)(c)", name = "Safe income")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money safeIncome;

    /**
     * Of the Part IV tax in respect of the dividend, what is refunded as a consequence of the payment of a dividend
     * by a corporation where the payment is part of the series s. 55(2.1) refers to: the portion of the dividend
     * subject to Part IV that isn't so refunded stays a dividend (s. 55(2)'s parenthetical). Left out, none is
     * refunded. Given only with safeIncome, at most the Part IV in respect of the dividend.
     */
    @PositiveOrZero
    @Statute(act = Act.INCOME_TAX_ACT, section = "55(2)", name = "Deemed proceeds or gain")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money partIVRefundedInTheSeries;

    /**
     * The day it was received, in the taxation year: what s. 55(2)(c) deems a gain enters the capital dividend
     * account then, "at the time of the payment of the dividend" (Folio S3-F2-C1 ¶1.31.1), so a capital dividend
     * paid later in the year is tested against an account with it (s. 83(2)(a)). Given only with safeIncome. Left
     * out, the year's end.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "55(2)", name = "Deemed proceeds or gain")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate receivedOn;

    public Optional<Money> findSafeIncome() {
        return Optional.ofNullable(safeIncome);
    }

    public Optional<Money> findPartIVRefundedInTheSeries() {
        return Optional.ofNullable(partIVRefundedInTheSeries);
    }

    public Optional<LocalDate> findReceivedOn() {
        return Optional.ofNullable(receivedOn);
    }

    public Optional<PayerYear> findPayer() {
        return Optional.ofNullable(payer);
    }

    public Optional<Shareholdings> findPayerShareholdings() {
        return Optional.ofNullable(payerShareholdings);
    }

    public Optional<TrustId> findDesignatedByTrustId() {
        return Optional.ofNullable(designatedByTrustId);
    }
}
