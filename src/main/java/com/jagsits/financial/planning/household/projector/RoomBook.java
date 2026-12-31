package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import lombok.Builder;

/**
 * Each kind records its year its own way (RRSP deductions against the year's income, TFSA withdrawals restored next
 * year); what they share is the year they're in and the room they report, a statement of their kind's.
 */
sealed interface RoomBook<S extends RoomBook.RoomStatement> permits TfsaRoomBook, FhsaRoomBook, RrspRoomBook {

    /**
     * Opens a year (the projection's first adds no room: the starting room is all of it).
     */
    void startYear(Year year);

    S room(PersonId personId);

    /**
     * A person's room for a year: closing = opening + added − used, a negative closing an over-contribution. A record a
     * kind, each with its own law's room, excess and tax, an RRSP's and an FHSA's with their deduction.
     */
    sealed interface RoomStatement {

        Money opening();

        /**
         * TFSA: January 1 annual limit (alive and 18+) plus last year's withdrawals. RRSP: last year's earned income at
         * the RRSP rate, up to the dollar limit. FHSA: the participation room the year adds.
         */
        Money newRoom();

        /** This year's across the person's accounts (spousal RRSP contributions count for the contributor). */
        Money contributed();

        Money roomRemaining();

        /** Subject to the monthly tax at year end. */
        Money excess();

        /** Paid on December 31. */
        Money overContributionTax();

        default boolean isOverLimit() {
            return !excess().isZero();
        }
    }

    /**
     * A TFSA's contribution room (s. 207.01(1)), given back the next year by what's withdrawn.
     *
     * @param excess less this year's withdrawals, which reduce an excess when made (and are restored as room next year)
     * @param overContributionTax of the highest excess in each month (RC243)
     */
    @Builder(toBuilder = true)
    record TfsaStatement(
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"unused TFSA contribution room\"",
                    name = "Unused TFSA contribution room")
            Money opening,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"unused TFSA contribution room\"",
                    name = "Unused TFSA contribution room")
            Money newRoom,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"unused TFSA contribution room\"",
                    name = "Unused TFSA contribution room")
            Money contributed,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"unused TFSA contribution room\"",
                    name = "Unused TFSA contribution room")
            Money roomRemaining,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"excess TFSA amount\"",
                    name = "Excess TFSA amount")
            Money excess,

            @Statute(act = Act.INCOME_TAX_ACT, section = "207.02", name = "Tax payable on excess TFSA amount")
            Money overContributionTax)
            implements RoomStatement, Deflatable<TfsaStatement> {

        public TfsaStatement {
            requireNonNull(opening);
            requireNonNull(newRoom);
            requireNonNull(contributed);
            requireNonNull(roomRemaining);
            requireNonNull(excess);
            requireNonNull(overContributionTax);
        }

        /** Its excess is the room overdrawn, less the year's withdrawals. */
        static TfsaStatement of(Money opening, Money newRoom, Money contributed, Money withdrawn, Money tax) {
            Money remaining = opening.plus(newRoom).minus(contributed);
            return TfsaStatement.builder()
                    .opening(opening)
                    .newRoom(newRoom)
                    .contributed(contributed)
                    .roomRemaining(remaining)
                    .excess(remaining.negate().atLeastZero().minus(withdrawn).atLeastZero())
                    .overContributionTax(tax)
                    .build();
        }

        @Override
        public TfsaStatement deflate(Factor inflationFactor) {
            return toBuilder()
                    .opening(opening.deflate(inflationFactor))
                    .newRoom(newRoom.deflate(inflationFactor))
                    .contributed(contributed.deflate(inflationFactor))
                    .roomRemaining(roomRemaining.deflate(inflationFactor))
                    .excess(excess.deflate(inflationFactor))
                    .overContributionTax(overContributionTax.deflate(inflationFactor))
                    .build();
        }
    }

    /**
     * An RRSP's deduction room (s. 146(1)), a spousal RRSP's its contributor's, with the year's deduction.
     *
     * @param opening the unused RRSP deduction room the year opens with plus the pension adjustment reversals less the
     *     net past service pension adjustment (A + R − C), less the contributions carried in not yet deducted; below nil
     *     where the room is, though the deduction limit is then nil
     * @param newRoom B, the year's new room
     * @param roomRemaining opening + newRoom − contributed: the next year's unused room less the contributions carried
     *     forward, below nil where the room is (s. 146(1) "unused RRSP deduction room", "positive or negative")
     * @param excess on the undeducted premiums (s. 204.2(1.2)), what was received out of the plans as income taken off
     * @param overContributionTax of each month's cumulative excess past the buffer (T1-OVP)
     * @param deducted contributions deducted from income this year, pay included (its refund comes with the return)
     * @param carriedForward contributions made but not yet deducted
     */
    @Builder(toBuilder = true)
    record RrspStatement(
            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146(1) \"unused RRSP deduction room\"",
                    name = "Unused RRSP deduction room")
            Money opening,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146(1) \"RRSP deduction limit\"",
                    name = "RRSP deduction limit")
            Money newRoom,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146(1) \"unused RRSP deduction room\"",
                    name = "Unused RRSP deduction room")
            Money contributed,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "146(1) \"unused RRSP deduction room\"",
                    name = "Unused RRSP deduction room")
            Money roomRemaining,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "204.2(1.1)",
                    name = "Cumulative excess amount in respect of RRSPs")
            Money excess,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "204.1(2.1)",
                    name = "Tax payable by individuals — contributions after 1990")
            Money overContributionTax,

            @FormLine(form = Form.T1, line = "20800", name = "RRSP deduction", precision = Precision.CENTS)
            Money deducted,

            @FormLine(
                    form = Form.T1_SCHEDULE_7,
                    line = "23",
                    name = "Unused contributions available to carry forward to a future year",
                    precision = Precision.CENTS)
            Money carriedForward)
            implements RoomStatement, Deflatable<RrspStatement> {

        public RrspStatement {
            requireNonNull(opening);
            requireNonNull(newRoom);
            requireNonNull(contributed);
            requireNonNull(roomRemaining);
            requireNonNull(excess);
            requireNonNull(overContributionTax);
            requireNonNull(deducted);
            requireNonNull(carriedForward);
        }

        @Override
        public RrspStatement deflate(Factor inflationFactor) {
            return toBuilder()
                    .opening(opening.deflate(inflationFactor))
                    .newRoom(newRoom.deflate(inflationFactor))
                    .contributed(contributed.deflate(inflationFactor))
                    .roomRemaining(roomRemaining.deflate(inflationFactor))
                    .excess(excess.deflate(inflationFactor))
                    .overContributionTax(overContributionTax.deflate(inflationFactor))
                    .deducted(deducted.deflate(inflationFactor))
                    .carriedForward(carriedForward.deflate(inflationFactor))
                    .build();
        }
    }

    /**
     * An FHSA's participation room and annual deduction (s. 146.6), with the year's deduction.
     *
     * @param opening the participation room carried forward
     * @param newRoom the year's new participation room (annual increment and re-participation room net of opening
     *     carryforward, s. 207.01(1) "excess FHSA amount" variable D)
     * @param roomRemaining the participation room unused at the year's end
     * @param deducted contributions deducted from income this year
     * @param carriedForward contributions made but not yet deducted
     */
    @Builder(toBuilder = true)
    record FhsaStatement(
            @FormLine(
                    form = Form.RC728_SCHEDULE_A,
                    line = "Section 1 line 41",
                    name = "FHSA participation room carryforward",
                    precision = Precision.CENTS)
            Money opening,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"excess FHSA amount\"",
                    name = "Excess FHSA amount")
            Money newRoom,

            @FormLine(form = Form.T4FHSA, line = "18", name = "Contributions", precision = Precision.CENTS)
            Money contributed,

            @FormLine(
                    form = Form.RC728_SCHEDULE_A,
                    line = "Section 2 column G",
                    name = "Unused FHSA participation room after the transaction",
                    precision = Precision.CENTS)
            Money roomRemaining,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "207.01(1) \"excess FHSA amount\"",
                    name = "Excess FHSA amount")
            Money excess,

            @Statute(act = Act.INCOME_TAX_ACT, section = "207.021", name = "Tax payable on excess FHSA amount")
            Money overContributionTax,

            @FormLine(form = Form.T1, line = "20805", name = "FHSA deduction", precision = Precision.CENTS)
            Money deducted,

            @FormLine(
                    form = Form.T1_SCHEDULE_15,
                    line = "58",
                    name = "Unused FHSA contributions available to deduct in future years",
                    precision = Precision.CENTS)
            Money carriedForward)
            implements RoomStatement, Deflatable<FhsaStatement> {

        public FhsaStatement {
            requireNonNull(opening);
            requireNonNull(newRoom);
            requireNonNull(contributed);
            requireNonNull(roomRemaining);
            requireNonNull(excess);
            requireNonNull(overContributionTax);
            requireNonNull(deducted);
            requireNonNull(carriedForward);
        }

        @Override
        public FhsaStatement deflate(Factor inflationFactor) {
            return toBuilder()
                    .opening(opening.deflate(inflationFactor))
                    .newRoom(newRoom.deflate(inflationFactor))
                    .contributed(contributed.deflate(inflationFactor))
                    .roomRemaining(roomRemaining.deflate(inflationFactor))
                    .excess(excess.deflate(inflationFactor))
                    .overContributionTax(overContributionTax.deflate(inflationFactor))
                    .deducted(deducted.deflate(inflationFactor))
                    .carriedForward(carriedForward.deflate(inflationFactor))
                    .build();
        }
    }
}
