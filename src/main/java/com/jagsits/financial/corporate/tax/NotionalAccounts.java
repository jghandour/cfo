package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's notional accounts: the general rate income pool (what it can pay as eligible dividends; Schedule 53),
 * eligible and non-eligible refundable dividend tax on hand (Schedule 3), and the capital dividend account (paid out
 * tax-free; Schedule 89). RDTOH is never negative (s. 129(4): "the amount, if any, by which"), a request's by
 * validation and the projection's carried one floored as it's carried; GRIP and CDA can be (a loss carried back, or
 * losses that undo gains already paid out).
 *
 * @param cdaNetGains the CDA's gains part (s. 89(1) "capital dividend account" (a)): the non-taxable part of every
 *                    capital gain less the non-allowable part of every capital loss since it began, negative while
 *                    the losses are larger; only what's above zero is in the CDA. Written even when nil, so an
 *                    opening written out reads back the same (left out, it's the whole CDA)
 * @param cdaLifeInsurance the CDA's life insurance part ((d)): every policy's proceeds less every policy's adjusted
 *                    cost basis since it began, negative while the cost bases are larger; only what's above zero is in
 *                    the CDA
 * @param cdaCapitalDividendsReceived the CDA's capital dividends received ((b)) since it began
 * @param cdaCapitalDividendsPaid the capital dividends that became payable by it since it began, as the account takes
 *                    them off: with the three other parts, the account is their total (Schedule 89 Part 2A's columns)
 */
@Builder(toBuilder = true)
public record NotionalAccounts(
        @FormLine(
                form = Form.T2_SCHEDULE_53,
                line = "590",
                name = "GRIP at the end of the tax year",
                precision = Precision.DOLLARS)
        Money grip,

        @FormLine(
                form = Form.T2,
                line = "530",
                name = "Eligible refundable dividend tax on hand at the end of the year",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        Money eligibleRdtoh,

        @FormLine(
                form = Form.T2,
                line = "545",
                name = "Non-eligible refundable dividend tax on hand at the end of the year",
                precision = Precision.DOLLARS)
        @PositiveOrZero
        Money nonEligibleRdtoh,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"capital dividend account\"",
                name = "Capital dividend account")
        Money cda,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"capital dividend account\"",
                name = "Capital dividend account")
        Money cdaNetGains,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"capital dividend account\"",
                name = "Capital dividend account")
        Money cdaLifeInsurance,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"capital dividend account\"",
                name = "Capital dividend account")
        Money cdaCapitalDividendsReceived,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "89(1) \"capital dividend account\"",
                name = "Capital dividend account")
        Money cdaCapitalDividendsPaid) {

    static final NotionalAccounts NONE = NotionalAccounts.builder()
            .grip(Money.ZERO)
            .eligibleRdtoh(Money.ZERO)
            .nonEligibleRdtoh(Money.ZERO)
            .cda(Money.ZERO)
            .cdaNetGains(Money.ZERO)
            .cdaLifeInsurance(Money.ZERO)
            .cdaCapitalDividendsReceived(Money.ZERO)
            .cdaCapitalDividendsPaid(Money.ZERO)
            .build();

    public NotionalAccounts {
        requireNonNull(grip);
        requireNonNull(eligibleRdtoh);
        requireNonNull(nonEligibleRdtoh);
        requireNonNull(cda);
        requireNonNull(cdaNetGains);
        requireNonNull(cdaLifeInsurance);
        requireNonNull(cdaCapitalDividendsReceived);
        requireNonNull(cdaCapitalDividendsPaid);
    }

    /** The account is its parts' total: (a) and (d) above nil, (b), less the capital dividends that became payable. */
    @JsonIgnore
    @AssertTrue(
            message = "cda must be cdaNetGains and cdaLifeInsurance above nil, plus cdaCapitalDividendsReceived, less"
                    + " cdaCapitalDividendsPaid")
    public boolean isCdaItsParts() {
        return rest(cda, cdaNetGains, cdaLifeInsurance)
                .equals(cdaCapitalDividendsReceived.minus(cdaCapitalDividendsPaid));
    }

    /** What the account leaves of its gains and insurance parts, each above nil: (b) less what became payable. */
    private static Money rest(Money cda, Money netGains, Money lifeInsurance) {
        return cda.minus(netGains.atLeastZero()).minus(lifeInsurance.atLeastZero());
    }

    /**
     * In a request, an account left out is empty, the CDA's gains part left out is the whole CDA, and its life insurance
     * part left out is nil; its capital dividends received and paid left out are what the account leaves of those two
     * parts, received where above nil and paid where below, one left out what the other leaves.
     */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    static NotionalAccounts of(Given given) {
        Money cda = given.cda();
        Money cdaNetGains = given.cdaNetGains();
        Money cdaLifeInsurance = given.cdaLifeInsurance();
        Money cdaCapitalDividendsReceived = given.cdaCapitalDividendsReceived();
        Money cdaCapitalDividendsPaid = given.cdaCapitalDividendsPaid();
        Money account = requireNonNullElse(cda, Money.ZERO);
        Money netGains = requireNonNullElse(cdaNetGains, account);
        Money lifeInsurance = requireNonNullElse(cdaLifeInsurance, Money.ZERO);
        Money rest = rest(account, netGains, lifeInsurance);
        Money received = cdaCapitalDividendsReceived != null
                ? cdaCapitalDividendsReceived
                : cdaCapitalDividendsPaid != null ? rest.plus(cdaCapitalDividendsPaid) : rest.atLeastZero();
        Money paid = requireNonNullElse(cdaCapitalDividendsPaid, received.minus(rest));
        return NotionalAccounts.builder()
                .grip(requireNonNullElse(given.grip(), Money.ZERO))
                .eligibleRdtoh(requireNonNullElse(given.eligibleRdtoh(), Money.ZERO))
                .nonEligibleRdtoh(requireNonNullElse(given.nonEligibleRdtoh(), Money.ZERO))
                .cda(account)
                .cdaNetGains(netGains)
                .cdaLifeInsurance(lifeInsurance)
                .cdaCapitalDividendsReceived(received)
                .cdaCapitalDividendsPaid(paid)
                .build();
    }

    /** The accounts as a request gives them, any left out, each read at its line's precision. */
    @Builder
    record Given(
            @FormLine(
                    form = Form.T2_SCHEDULE_53,
                    line = "590",
                    name = "GRIP at the end of the tax year",
                    precision = Precision.DOLLARS)
            @Nullable
            Money grip,

            @FormLine(
                    form = Form.T2,
                    line = "530",
                    name = "Eligible refundable dividend tax on hand at the end of the year",
                    precision = Precision.DOLLARS)
            @Nullable
            Money eligibleRdtoh,

            @FormLine(
                    form = Form.T2,
                    line = "545",
                    name = "Non-eligible refundable dividend tax on hand at the end of the year",
                    precision = Precision.DOLLARS)
            @Nullable
            Money nonEligibleRdtoh,

            @Nullable Money cda,
            @Nullable Money cdaNetGains,
            @Nullable Money cdaLifeInsurance,
            @Nullable Money cdaCapitalDividendsReceived,
            @Nullable Money cdaCapitalDividendsPaid) {}
}
