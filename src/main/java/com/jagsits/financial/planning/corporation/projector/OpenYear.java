package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's taxation year open in step with the household, opened as the household's year started or as the
 * corporation's year before closed within it: prepared, and, where it isn't its last, its first round begun so it goes
 * day by day with the household (docs/architecture.md, The CDA in step), and the run a day's CDA is quoted from. It
 * stays open across the household's years until its own last day (a June 30 year opened on July 1). A run that can't
 * go on any more is dropped: the year then runs at its close from its start.
 */
@RequiredArgsConstructor
final class OpenYear {
    private final TaxYear taxYear;
    private final CorporationState.Prepared prepared;
    /** The first round's run key; none for a closing year, which isn't run day by day. */
    private OpenCorporateYear.@Nullable RunKey key;
    /** The first round advanced to the month's start; none where it can't go on (or never began). */
    private @Nullable CorporateYearRun advanced;
    /**
     * The key a day's CDA is quoted with: the first round's where the corporation receives none of the pool's dividends
     * and no run has worked the year, else one with the last run's tax payments and its payers' dividends paid up to it.
     */
    private OpenCorporateYear.@Nullable RunKey quoteKey;
    /** The run a day's CDA is quoted from, advanced as the first round is: the first round's own where the keys agree. */
    private @Nullable CorporateYearRun quoteBase;
    /** Whether the quote's key reads the last run's return (LastRunPools.quoted). */
    private boolean quotedWithLastRunsKey;
    /**
     * The flows dated in its year that household years already ended gave (a June 30 year's July to December), which
     * every run of it takes with the household year's own.
     */
    private List<CorporateFlow.Scheduled> carried = List.of();
    /** The day the quoting run was last applied through the days before; none yet. */
    private @Nullable LocalDate dayRunOn;
    /** The quoting run applied through the days before {@link #dayRunOn}; none where it couldn't be. */
    private @Nullable CorporateYearRun dayRun;
    /** Cached CDA below opening on {@link #dayRunOn} with zero extra dividend on that day; null if not yet computed. */
    private @Nullable Money dayZeroCdaBelow;
    /** Cash surplus after {@link #dayRunOn} with zero extra dividend: any paid <= this keeps {@link #dayZeroCdaBelow}. */
    private @Nullable Money dayZeroCashSurplus;
    /** Realized suspended-loss adjustments on or before {@link #dayRunOn}, reused when trades or pending losses allow. */
    private TradeRecord.@Nullable QuoteRealized dayRealized;
    /** Trades snapshot against which {@link #dayRealized} was computed. */
    private @Nullable PropertyTrades dayRealizedBase;
    /** Year-level tight-floor quote result reused across later quote days in this tax year when still valid. */
    private TradeRecord.@Nullable QuoteRealized yearRealized;
    /** Trades snapshot against which {@link #yearRealized} was computed. */
    private @Nullable PropertyTrades yearRealizedBase;
    /** Day on which {@link #yearRealized} was computed. */
    private @Nullable LocalDate yearRealizedDay;
    /** {@link TradeRecord#publishedVersion()} when {@link #yearRealized} was computed. */
    private int yearRealizedPublishedVersion;

    TaxYear taxYear() {
        return taxYear;
    }

    CorporationState.Prepared prepared() {
        return prepared;
    }

    /** The household year's flows given, with those carried before them: the list given where none is carried. */
    List<CorporateFlow.Scheduled> withCarried(List<CorporateFlow.Scheduled> flows) {
        if (carried.isEmpty()) {
            return flows;
        }
        var all = new ArrayList<>(carried);
        all.addAll(flows);
        return all;
    }

    /** The household's year ended with it open: its flows dated in this year carried to its close. */
    void carry(List<CorporateFlow.Scheduled> flows) {
        var more = new ArrayList<>(carried);
        flows.stream().filter(f -> taxYear.contains(f.date())).forEach(more::add);
        carried = List.copyOf(more);
    }

    /** Its year begun day by day: the first round's run and the one quotes are read from, with their keys. */
    void begin(
            OpenCorporateYear.RunKey key,
            CorporateYearRun advanced,
            OpenCorporateYear.RunKey quoteKey,
            CorporateYearRun quoteBase,
            boolean quotedWithLastRunsKey) {
        this.key = key;
        this.advanced = advanced;
        this.quoteKey = quoteKey;
        this.quoteBase = quoteBase;
        this.quotedWithLastRunsKey = quotedWithLastRunsKey;
    }

    /**
     * The household's next year started with it open: the loans' flows of that calendar year dated in it, known now,
     * with those it opened with, in both its keys. Its runs take them at their next replan (advance), or are dropped
     * there where a day already applied moved.
     */
    void loanFlows(List<CorporateFlow> loanFlows) {
        if (key != null) {
            key = key.toBuilder().loanFlows(loanFlows).build();
        }
        if (quoteKey != null) {
            quoteKey = quoteKey.toBuilder().loanFlows(loanFlows).build();
        }
        // A day's run kept for its quotes was applied with the flows before.
        clearDayRun();
    }

    /**
     * The household's next year started with it open: the pool dividends of that calendar year paid to it and dated in
     * its taxation year, added to the quoting key so its quotes see them too.
     */
    void addPaidUpToIt(List<CorporateFlow> more) {
        if (more.isEmpty() || quoteKey == null) {
            return;
        }
        var combined = new ArrayList<>(quoteKey.paidUpToIt());
        combined.addAll(more);
        quoteKey = quoteKey.toBuilder().paidUpToIt(combined).build();
        quoteBase = null;
        clearDayRun();
    }

    OpenCorporateYear.@Nullable RunKey key() {
        return key;
    }

    @Nullable
    CorporateYearRun advanced() {
        return advanced;
    }

    OpenCorporateYear.@Nullable RunKey quoteKey() {
        return quoteKey;
    }

    @Nullable
    CorporateYearRun quoteBase() {
        return quoteBase;
    }

    boolean quotedWithLastRunsKey() {
        return quotedWithLastRunsKey;
    }

    /**
     * Its preceding year's return was reassessed (reassessGroupAcross): drops cached runs and refreshes both keys'
     * estimated tax payments from the reopened opening.
     */
    void reopened(List<CorporateFlow> taxPayments, List<CorporateFlow> quoteTaxPayments) {
        if (key != null) {
            key = key.toBuilder().taxPayments(taxPayments).build();
        }
        if (quoteKey != null) {
            quoteKey = quoteKey.toBuilder().taxPayments(quoteTaxPayments).build();
        }
        advanced = null;
        quoteBase = null;
        clearDayRun();
    }

    /** Its draws can't be known by the day: neither run goes on, the year running at its end from its start. */
    void dropRuns() {
        advanced = null;
        quoteBase = null;
        clearDayRun();
    }

    void dropAdvanced() {
        advanced = null;
    }

    void dropQuoteBase() {
        quoteBase = null;
    }

    /** Whether the quoting run was applied through the days before {@code day} ({@link #dayRun}). */
    boolean dayRunIsOn(LocalDate day) {
        return day.equals(dayRunOn);
    }

    @Nullable
    CorporateYearRun dayRun() {
        return dayRun;
    }

    void dayRun(LocalDate day, @Nullable CorporateYearRun run) {
        dayRunOn = day;
        dayRun = run;
        dayZeroCdaBelow = null;
        dayZeroCashSurplus = null;
        dayRealized = null;
        dayRealizedBase = null;
    }

    private void clearDayRun() {
        dayRunOn = null;
        dayRun = null;
        dayZeroCdaBelow = null;
        dayZeroCashSurplus = null;
        dayRealized = null;
        dayRealizedBase = null;
        yearRealized = null;
        yearRealizedBase = null;
        yearRealizedDay = null;
        yearRealizedPublishedVersion = 0;
    }

    @Nullable
    Money dayZeroCdaBelow() {
        return dayZeroCdaBelow;
    }

    @Nullable
    Money dayZeroCashSurplus() {
        return dayZeroCashSurplus;
    }

    void dayZeroQuote(Money cdaBelow, @Nullable Money cashSurplus) {
        dayZeroCdaBelow = cdaBelow;
        dayZeroCashSurplus = cashSurplus;
    }

    TradeRecord.@Nullable QuoteRealized dayRealized() {
        return dayRealized;
    }

    @Nullable
    PropertyTrades dayRealizedBase() {
        return dayRealizedBase;
    }

    void dayRealized(TradeRecord.QuoteRealized realized, PropertyTrades base) {
        dayRealized = realized;
        dayRealizedBase = base;
    }

    TradeRecord.@Nullable QuoteRealized yearRealized() {
        return yearRealized;
    }

    @Nullable
    PropertyTrades yearRealizedBase() {
        return yearRealizedBase;
    }

    @Nullable
    LocalDate yearRealizedDay() {
        return yearRealizedDay;
    }

    int yearRealizedPublishedVersion() {
        return yearRealizedPublishedVersion;
    }

    void yearRealized(TradeRecord.QuoteRealized realized, PropertyTrades base, LocalDate day, int publishedVersion) {
        yearRealized = realized;
        yearRealizedBase = base;
        yearRealizedDay = day;
        yearRealizedPublishedVersion = publishedVersion;
    }

    /**
     * Captures the open year's durable state across a calendar-year boundary, dropping cached incremental runs
     * ({@code advanced}, {@code quoteBase}, {@code dayRun}) which replay cleanly from {@code prepared} and
     * {@code carried}.
     */
    Saved save() {
        return new Saved(taxYear, prepared.save(), key, quoteKey, quotedWithLastRunsKey, List.copyOf(carried));
    }

    static OpenYear fromSaved(
            Saved saved,
            CorporationState state,
            Timeline timeline,
            Market market,
            RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments> instalmentsCache) {
        var restored =
                new OpenYear(saved.taxYear, state.restorePrepared(saved.prepared, timeline, market, instalmentsCache));
        restored.key = saved.key;
        restored.quoteKey = saved.quoteKey;
        restored.quotedWithLastRunsKey = saved.quotedWithLastRunsKey;
        restored.carried = saved.carried;
        return restored;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Saved {
        private final TaxYear taxYear;
        private final CorporationState.Prepared.Saved prepared;
        private final OpenCorporateYear.@Nullable RunKey key;
        private final OpenCorporateYear.@Nullable RunKey quoteKey;
        private final boolean quotedWithLastRunsKey;
        private final List<CorporateFlow.Scheduled> carried;
    }
}
