package com.jagsits.financial.planning.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.TrustId;
import java.time.LocalDate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A part of what a trust pays or keeps of a payer's dividends of a type on a day, as its T3 has it: whose it is, and
 * what of it is income and split income.
 *
 * @param payerId      the corporation whose dividend it's paid out of
 * @param personId     the beneficiary paid it, or the contributor whose income what the trust keeps is
 * @param taxpayerId   whose income it is: the beneficiary's (s. 104(13)) unless attributed
 * @param attributedBy the rule that makes it the taxpayer's, where it isn't the beneficiary's own
 * @param kind         paid to a taxpayer, kept by the trust, or paid to a dependant or a corporation
 * @param split        a beneficiary's split income (s. 120.4(1) "split income" (a)(i), through s. 104(19)): not free of
 *     TOSI, or a dependant's
 * @param amount       what's paid or kept, at the cent (s. 104(6)(b)); a s. 75(2) part as the calculator deems it
 * @param income       the part of it that is the trust's income (s. 104(13)(a), s. 104(6)(b) A), the rest a payment of
 *     capital: s. 75(2)'s the contributor's whole
 * @param notDesignated paid a corporation that ceases to exist before the trust's year ends: it has no taxation year
 *     the trust's ends in, so s. 104(19) designates none of it and s. 104(13)(a) includes it in no one's income; the
 *     trust deducts it all the same (s. 104(6)(b)), its slip's box 26, the corporation's cash alone (the owner's
 *     decision 6, docs/model/trusts.md)
 * @param individualWhoseDeathIsThatDeath paid or kept for the individual whose death s. 104(4)(a) fixes (personId),
 *     anyone where the trust has none: TrustSlipPart
 */
@Builder(toBuilder = true)
public record TrustPayout(
        TrustId trustId,
        CorporationId payerId,
        LocalDate date,
        DividendType type,
        PartyId personId,
        PartyId taxpayerId,
        @Nullable AttributedBy attributedBy,
        Kind kind,
        boolean split,
        Money amount,
        Money income,
        boolean notDesignated,
        boolean individualWhoseDeathIsThatDeath) {

    public TrustPayout {
        requireNonNull(trustId);
        requireNonNull(payerId);
        requireNonNull(date);
        requireNonNull(type);
        requireNonNull(personId);
        requireNonNull(taxpayerId);
        requireNonNull(kind);
        requireNonNull(amount);
        requireNonNull(income);
    }

    /** Who the law deems the income of, in place of the beneficiary it was paid (s. 104(13)). */
    public enum AttributedBy {
        /** The contributor's, as income from property that may revert to them or they direct (s. 75(2)). */
        SUBSECTION_75_2,
        /** The contributor's, as their spouse's income from property they lent or transferred to it (s. 74.3(1)). */
        SECTION_74_3,
        /** The lender's, as a relative's income from property lent to it to split income (s. 56(4.1)). */
        SUBSECTION_56_4_1
    }

    /** Where the payout goes. */
    public enum Kind {
        /** Paid to a taxpayer, into the household's cash-flow account. */
        PAID,
        /** Kept by the trust: no one is paid it. */
        KEPT,
        /** Paid to a dependant, leaving the plan as their own dividends do. */
        TO_DEPENDANT,
        /**
         * Paid to one of the plan's corporations, into its cash-flow account: a taxable dividend on the payer's share
         * it receives, designated under s. 104(19), on its return (CorporateFlow.FromTrust).
         */
        TO_CORPORATION
    }

    /** The receipt it's paid out of: its trust, payer, day and type, with no amount (TrustReceipt.key). */
    public TrustReceipt receiptKey() {
        return TrustReceipt.builder()
                .trustId(trustId)
                .payerId(payerId)
                .date(date)
                .type(type)
                .amount(Money.ZERO)
                .build();
    }

    /** Paid to the beneficiary and theirs (s. 104(13)): on their T3 slip, their split income where not free. */
    public boolean beneficiarys() {
        return attributedBy == null;
    }

    /** The contributor's (s. 75(2)): on the trust's T3 and a slip in their name, kept or paid out. */
    public boolean contributors() {
        return attributedBy == AttributedBy.SUBSECTION_75_2;
    }

    /** The slip it's on and whether it's split income. */
    public TrustSlipPart slipPart() {
        return TrustSlipPart.builder()
                .deemedIncomeOfThePerson(contributors())
                .individualWhoseDeathIsThatDeath(individualWhoseDeathIsThatDeath)
                .split(split)
                .build();
    }

    /** Kept by the trust. */
    public boolean kept() {
        return kind == Kind.KEPT;
    }

    /** Paid to a dependant. */
    public boolean toDependant() {
        return kind == Kind.TO_DEPENDANT;
    }

    /** Paid to one of the plan's corporations. */
    public boolean toCorporation() {
        return kind == Kind.TO_CORPORATION;
    }
}
