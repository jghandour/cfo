package com.jagsits.financial.personal.registered;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/** Locked-in rules by jurisdiction, from reference/registered/locked-in/. */
public interface LockedInRules {

    List<LockedInJurisdiction> jurisdictions();

    /** For GET .../withdrawal-limits/jurisdictions. */
    Offered offered();

    /** funds: each jurisdiction's kinds of life income fund, as its legislation names them. */
    @Builder(toBuilder = true)
    record Offered(
            List<LockedInJurisdiction> jurisdictions,
            LockedInJurisdiction defaultJurisdiction,
            Map<LockedInJurisdiction, List<String>> funds) {

        public Offered {
            jurisdictions = List.copyOf(jurisdictions);
            requireNonNull(defaultJurisdiction);
            funds = unmodifiableMap(new LinkedHashMap<>(funds));
        }
    }

    /**
     * The kinds of life income fund the jurisdiction's legislation tells apart, as it names them: one where it has
     * one kind.
     */
    List<String> funds(LockedInJurisdiction jurisdiction);

    /** Whether the kind of fund has the one-time unlock. */
    boolean hasOneTimeUnlock(LockedInJurisdiction jurisdiction, String fund);

    /** Money transferred in from a variable benefit account isn't unlocked. */
    boolean deniesOneTimeUnlockForVariableBenefitAccount(LockedInJurisdiction jurisdiction);

    /** Money transferred in by a transfer the legislation requires to be into a life income fund isn't unlocked. */
    boolean deniesOneTimeUnlockForTransferRequiredIntoLifeIncomeFund(LockedInJurisdiction jurisdiction);

    /**
     * Money from another life income fund or a locked-in retirement income fund is unlocked after all where it came in
     * under family law (an order, a family arbitration award or a domestic contract).
     */
    boolean allowsOneTimeUnlockForAnotherLifUnderFamilyLaw(LockedInJurisdiction jurisdiction);

    int lifEarliestAge(LockedInJurisdiction jurisdiction);

    Rate oneTimeUnlockShare(LockedInJurisdiction jurisdiction);

    /**
     * The age the one-time unlock asks of the owner when the fund is established (the transfer in), by the
     * jurisdiction's own test; true where it asks none.
     */
    boolean isOneTimeUnlockAge(LockedInJurisdiction jurisdiction, LocalDate birthDate, LocalDate established);

    /** What the one-time unlock's share is of, by the jurisdiction's own words. */
    OneTimeUnlockBase oneTimeUnlockBase(LockedInJurisdiction jurisdiction);

    enum OneTimeUnlockBase {
        /**
         * The value of what was transferred into the fund, on the day of the transfer: up to the share of it, all the
         * applications for that transfer together.
         */
        TRANSFERRED_IN,
        /** The funds in the fund on the day the owner transfers: the share of them, in one transfer. */
        FUNDS_IN_FUND
    }

    /** The application falls within the days after the transfer in that the jurisdiction allows for it. */
    boolean isWithinOneTimeUnlockWindow(LockedInJurisdiction jurisdiction, LocalDate transferredIn, LocalDate date);

    /** Money that came from another life income fund or a locked-in retirement income fund isn't unlocked. */
    boolean deniesOneTimeUnlockForAnotherLif(LockedInJurisdiction jurisdiction);

    /** Whether payments may begin from the earliest date a pension is payable, where the plan gives it. */
    boolean lifEarliestFromPensionDate(LockedInJurisdiction jurisdiction);

    /** By the jurisdiction's own test of the age. */
    boolean isSmallBalanceAge(LockedInJurisdiction jurisdiction, LocalDate birthDate, LocalDate date);

    /** A share of the YMPE; the reference year's amount grown with wages. */
    Money smallBalanceThreshold(LockedInJurisdiction jurisdiction, Year year, InflationIndex wages);

    boolean isSmallBalance(LockedInJurisdiction jurisdiction, Year year, Money total, InflationIndex wages);

    /** Whether a small balance may move to an RRSP or RRIF, not only be paid to the owner. */
    boolean smallBalanceAllowsTransfer(LockedInJurisdiction jurisdiction);

    TablesUsed smallBalanceThresholdTablesUsed(LockedInJurisdiction jurisdiction, Year year);

    boolean isNonResidentLongEnough(LockedInJurisdiction jurisdiction, LocalDate departure, LocalDate date);

    boolean allowsPartOnShortenedLifeExpectancy(LockedInJurisdiction jurisdiction);

    boolean allowsPartOnNonResidency(LockedInJurisdiction jurisdiction);

    TablesUsed rulesTablesUsed(LockedInJurisdiction jurisdiction);
}
