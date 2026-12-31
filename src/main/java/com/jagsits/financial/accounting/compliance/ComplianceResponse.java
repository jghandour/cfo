package com.jagsits.financial.accounting.compliance;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.reference.Engine;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Statutory tax filings and corporate minute-book entries required for a taxation year and its events, each with its
 * statutory authority and holiday-adjusted due date.
 */
@Builder(toBuilder = true)
public record ComplianceResponse(
        Engine engine, List<Warning> warnings, List<FilingRequirement> filings, List<MinuteBookEntry> minuteBookEntries)
        implements Warned<ComplianceResponse> {

    @Override
    public ComplianceResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public ComplianceResponse {
        requireNonNull(engine);
        warnings = List.copyOf(warnings);
        filings = List.copyOf(filings);
        minuteBookEntries = List.copyOf(minuteBookEntries);
    }

    public enum FilingType {
        T2_RETURN,
        T2_SCHEDULE_50,
        T2_SCHEDULE_9,
        T1135,
        T5_SLIPS_AND_SUMMARY,
        T2054,
        T2057
    }

    public enum EventType {
        ANNUAL,
        DIVIDEND,
        REDEMPTION,
        ESTATE_FREEZE,
        WIND_UP
    }

    public enum MinuteBookEntryType {
        ISC_REGISTER_ANNUAL_REVIEW,
        DIVIDEND_DECLARATION_AND_SOLVENCY,
        ELIGIBLE_DIVIDEND_DESIGNATION,
        CAPITAL_DIVIDEND_ELECTION,
        SHARE_REDEMPTION_AND_SOLVENCY,
        STATED_CAPITAL_REDUCTION,
        SECURITIES_REGISTER_UPDATE,
        ISC_REGISTER_UPDATE,
        ARTICLES_OF_AMENDMENT_SPECIAL_RESOLUTION,
        SHARE_EXCHANGE_DIRECTORS_RESOLUTION,
        SHARE_CERTIFICATES_ISSUANCE,
        VOLUNTARY_WINDING_UP_SPECIAL_RESOLUTION,
        VOLUNTARY_WINDING_UP_DIRECTOR_NOTICE,
        VOLUNTARY_DISSOLUTION_AUTHORIZATION
    }

    /**
     * One statutory tax filing triggered by the taxation year or an event in it.
     */
    @Builder(toBuilder = true)
    public record FilingRequirement(
            FilingType type,
            Form form,
            Act act,
            String section,
            DueDay due,
            @Nullable Year calendarYear,
            @Nullable LocalDate eventDate) {

        public FilingRequirement {
            requireNonNull(type);
            requireNonNull(form);
            requireNonNull(act);
            requireNonNull(section);
            requireNonNull(due);
        }
    }

    /**
     * One corporate minute-book resolution, shareholder notice, register update, or election record triggered by the
     * taxation year or an event in it.
     */
    @Builder(toBuilder = true)
    public record MinuteBookEntry(
            MinuteBookEntryType type,
            EventType event,
            Act act,
            String section,
            LocalDate eventDate,
            @Nullable DueDay due) {

        public MinuteBookEntry {
            requireNonNull(type);
            requireNonNull(event);
            requireNonNull(act);
            requireNonNull(section);
            requireNonNull(eventDate);
        }
    }
}
