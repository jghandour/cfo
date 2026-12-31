package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Corporations associated with each other in the year (ITA s. 256(1)), as many as the case holds, with those it doesn't
 * hold together ({@code outside}); one member and none outside is a corporation associated with none. Each member's
 * {@code association} gives its own figures (its Schedule 23 column 5 share, last year's taxable capital and adjusted
 * aggregate investment income, whether it was associated last year); the group gives each member the rest, the
 * others' totals ({@link #member(int)}).
 *
 * <p>Each member's year ends in the same calendar year, so "its last taxation year that ended in the preceding
 * calendar year" (s. 125(5.1)(a)(iii), (b)) is each one's year before, and the members associated last year were
 * associated with each other.
 */
@Builder(toBuilder = true)
public record CorporateTaxGroup(
        List<CorporateTaxCase> members,
        @Nullable Outside outside,
        @Nullable Distribution distribution,
        @Nullable WoundUp woundUp,
        @Nullable MemberWindUp windUpWith,
        @Nullable MemberDividend dividend,
        @Nullable MemberCapitalDividends capital,
        @Nullable MemberPortfolio portfolio,
        List<CorporateTaxGroup> precedingYears,
        CorporateTaxCase.@Nullable InclusionChange inclusionChange) {

    public CorporateTaxGroup(
            List<CorporateTaxCase> members,
            @Nullable Outside outside,
            @Nullable Distribution distribution,
            @Nullable WoundUp woundUp,
            @Nullable MemberWindUp windUpWith,
            @Nullable MemberDividend dividend,
            @Nullable MemberCapitalDividends capital) {
        this(members, outside, distribution, woundUp, windUpWith, dividend, capital, null, List.of(), null);
    }

    public static CorporateTaxGroupBuilder builder() {
        return new CorporateTaxGroupBuilder().precedingYears(List.of());
    }

    /**
     * A taxable dividend member {@code recipient} received from member {@code payer}, connected with it (s. 186(4)): its
     * {@code received}th connected taxable dividend received, counting from 0. Its Part IV is the payer's refund for its
     * year (s. 186(1)(b)), the payer's own return the model works: one payer, which receives none from the recipient.
     *
     * <p>The payer may pay several eligible dividends in the year, on different classes and days, and the recipient
     * hold all, part or none of each class: {@code parts} is its part of each (the request's {@code eligibleDividends},
     * by the day it was paid), which together are the dividend received; none, not given.
     */
    public record MemberDividend(
            int payer,
            int recipient,
            int received,
            @Nullable List<Part> parts) {
        public MemberDividend(int payer, int recipient, int received) {
            this(payer, recipient, received, null);
        }

        public MemberDividend {
            parts = parts == null ? null : List.copyOf(parts);
        }
    }

    /**
     * A taxable dividend member {@code recipient} received from member {@code payer}, not connected with it (s.
     * 186(4)): its {@code row}th dividend received. Its Part IV is 38 1/3% of it (s. 186(1)(a)), nothing of the payer's
     * return read: drawn only designated (s. 104(19)), so none of the payer's s. 185.1(2)(c) portions applied to it.
     */
    public record MemberPortfolio(int payer, int recipient, int row) {}

    /** What a holder received of one of the payer's dividends: the one paid (or payable) on {@code date}. */
    public record Part(LocalDate date, BigDecimal amount) {
        public Part {
            requireNonNull(date);
            requireNonNull(amount);
        }
    }

    /**
     * Member {@code payer}'s capital dividends of the year (s. 83(2)), received by member {@code recipient}, which holds
     * all, part or none of the shares of each class they're paid on: {@code parts} is its part of each, in the order
     * the payer's account takes them, the dividend as declared (nil where it holds none of the class); its last
     * dividend received, their total as declared, and its capital dividend account's events from {@code firstEvent} on
     * its parts, one for each it received, each on the day the payer paid it (the day it became payable).
     * {@code listed}: the request gives the parts by day ({@code capitalDividends}); not listed, it gives only their
     * total.
     *
     * <p>What the recipient receives is each dividend as the law has it. Where the payer elected under s. 184(3) on an
     * original dividend, its excess the part past the account immediately before it, the recipient is deemed not to
     * have received that dividend ((d)(i)) but, at the time it became payable ((d)(ii)), its proportion (its shares of
     * the class over those outstanding, so its part over the dividend) of each separate dividend: (a)'s, the part s.
     * 83(2) deemed a capital dividend, kept out of its income by s. 83(2)(b) and so into its account (s. 89(1) "capital
     * dividend account" (b)); and (c)'s, the excess, a separate taxable dividend, in its income and deducted (s.
     * 112(1)), not eligible (the model assumes no s. 89(14) designation of it), bearing Part IV at the payer's refund
     * as a connected payer's (s. 186(1)(b), (4)(a)), and not into its account (no s. 83(2) kept it out of income).
     * Where the payer didn't elect on a dividend, it bears Part III tax on its excess (s. 184(2)) and s. 83(2)(b) still
     * keeps the whole dividend out of every shareholder's income, so the recipient receives its part whole as a capital
     * dividend, all into its account.
     */
    public record MemberCapitalDividends(
            int payer, int recipient, int firstEvent, List<BigDecimal> parts, boolean listed) {
        public MemberCapitalDividends {
            parts = List.copyOf(parts);
        }
    }

    /**
     * A member wound up into another under s. 88(1), all or substantially all of its property distributed to it on
     * {@code day} of the parent's year (Income Tax Regulations s. 5301(6)); its winding-up commenced on {@code
     * commenced} (none: that day), and, where that is before the parent's year, {@code toPrecedingYear} the parent's s.
     * 88(1.1)(f) and (1.2)(d) election.
     */
    public record Distribution(
            int parent,
            int subsidiary,
            LocalDate day,
            @Nullable LocalDate commenced,
            @Nullable Boolean toPrecedingYear) {
        public Distribution(int parent, int subsidiary, LocalDate day) {
            this(parent, subsidiary, day, null, null);
        }
    }

    /**
     * Member {@code subsidiary} winding up with member {@code parent}, which holds its shares as {@code holding} has it
     * (the request's {@code windUp.subsidiaries}), both in the year.
     */
    public record MemberWindUp(int parent, int subsidiary, SubsidiaryWindUp.Holding holding) {}

    /**
     * A member wound up into another under s. 88(1), the parent first receiving an asset of it on the winding-up on
     * {@code firstReceived}, before this year, taken at the end of that day; {@code taxableIncome} and
     * {@code businessLimit} are its for its years ended in the calendar year the parent's last year ended, which s.
     * 88(1)(e.9)(i)(A)(II), (B)(II) add to the parent's ("determined without reference to subparagraph (iii)").
     *
     * <p>(e.9) applies "to any corporation (other than the subsidiary)": the subsidiary's own balance-due day reads the
     * parent's last year without them. (iii): "where the parent and the subsidiary are associated with each other in
     * the current year, the subsidiary's taxable income, the subsidiary's business limit ... for each taxation year that
     * ends after the first time that the parent receives an asset of the subsidiary on the winding-up are deemed to be
     * nil", so every other member's (C)(II) totals take the subsidiary's own as nil when its last year ends after that
     * day.
     */
    public record WoundUp(
            int parent, int subsidiary, LocalDate firstReceived, BigDecimal taxableIncome, BigDecimal businessLimit) {}

    public CorporateTaxGroup {
        members = List.copyOf(members);
        if (members.isEmpty()) {
            throw new IllegalArgumentException("no member");
        }
        precedingYears = List.copyOf(precedingYears);
        // Which of a member's taxation years an entry holds is PrecedingYearsModel's, refused there.
        for (var py : precedingYears) {
            if (!py.precedingYears().isEmpty()) {
                throw new IllegalArgumentException("a preceding year has preceding years of its own");
            }
        }
        if ((dividend != null && dividend.payer() == dividend.recipient())
                || (capital != null && capital.payer() == capital.recipient())) {
            throw new IllegalArgumentException("a member paying itself");
        }
    }

    /**
     * The associates the case doesn't hold, together.
     *
     * @param share                  their Schedule 23 column 5, together; none: left out, the request not knowing it
     * @param adjustedAggregateInvestmentIncome theirs for their years ending in the calendar year before
     * @param taxableCapital         theirs for their last years ending in the calendar year before
     * @param taxableIncome          theirs for their years ending in this year; none: not known
     * @param taxableIncomeLastYear  theirs for their last years ending in the calendar year before; none: not known
     * @param businessLimitsLastYear their business limits for those years, together; none: not known
     * @param taxableCapitalThisYear theirs for their years ending in this year; none: not known
     */
    @Builder(toBuilder = true)
    public record Outside(
            @Nullable BigDecimal share,
            BigDecimal adjustedAggregateInvestmentIncome,
            BigDecimal taxableCapital,
            @Nullable BigDecimal taxableIncome,
            @Nullable BigDecimal taxableIncomeLastYear,
            @Nullable BigDecimal businessLimitsLastYear,
            @Nullable BigDecimal taxableCapitalThisYear) {
        public Outside {
            requireNonNull(adjustedAggregateInvestmentIncome);
            requireNonNull(taxableCapital);
        }
    }

    public boolean associated() {
        return members.size() > 1 || outside != null;
    }

    /** The {@code i}th member as its return reads it: associated with the others and those outside, their totals. */
    public CorporateTaxCase member(int i) {
        var c = withAssignedToIt(i, associatedMember(i));
        if (windUpWith == null) {
            return c;
        }
        var h = windUpWith.holding();
        if (i == windUpWith.subsidiary() && h.parent() && h.propertyDistributed()) {
            // Its property distributed to its parent: it pays nothing out (s. 88(1)(d.1)), its year without the
            // wind-up.
            return c.toBuilder().windUp(null).build();
        }
        if (i != windUpWith.parent()) {
            return c;
        }
        // The subsidiary's last year as its own return reads it, the business limit assigned to it among them: s. 88(1)
        // (e.2) and s. 87(2)(aa) pass its RDTOH "at the end of" that year less its dividend refund "for" it.
        var subsidiary = withAssignedToIt(windUpWith.subsidiary(), associatedMember(windUpWith.subsidiary()));
        // Its property received on the distribution's day (CorporateTaxRequests.windingUpWith draws one).
        var received = distribution == null ? null : distribution.day();
        return withLosses(SubsidiaryWindUp.with(c, subsidiary, h, received), member(windUpWith.subsidiary()));
    }

    /**
     * The parent with the subsidiary's losses that s. 88(1.1) and (1.2) make its own "for any taxation year commencing
     * after the commencement of the winding-up": the losses not deducted in the subsidiary's years ((a)) and deductible
     * by it in a year beginning after the commencement ((b): for non-capital losses, within s. 111(1)(a)'s years for
     * its loss year, from such a year), each the parent's for its year in which the subsidiary's loss year ended ((c),
     * (d)) or, elected, the year before it where that year begins after the commencement ((f), (1.2)(d)). Deductible
     * from this year (Schedule 4 lines 105 and 205) where the winding-up commenced before it began and the year it is
     * deemed of is an earlier one; one deemed of this year is a loss of this year, in its Schedule 4 (lines 105, 205)
     * but deducted under Part I only in the years after it (s. 111(1)(a), (b)), closing the year with its own; else
     * carried to next year's row (nonCapitalReceived, netCapitalLossesReceived) by that year: commenced in this year,
     * none is the parent's for it; and one deemed of the next year (its loss year ending after this year's end) is that
     * year's. The subsidiary's loss years are its own year, last year and the twelve months
     * before each from last year's start, its losses carried forward its return's; its net capital losses each balance
     * its return carries forward, to the cent at its loss year's rate (s. 88(1.2)(a): the net capital loss "to the
     * extent that it was not deducted"), beside the parent's own (NetCapitalLosses).
     */
    private CorporateTaxCase withLosses(CorporateTaxCase parent, CorporateTaxCase subsidiary) {
        var d = distribution;
        if (d == null
                || windUpWith == null
                || d.subsidiary() != windUpWith.subsidiary()
                || !windUpWith.holding().parent()) {
            return parent;
        }
        LocalDate commenced = d.commenced() == null ? d.day() : d.commenced();
        // Commenced in the parent's year, nothing of the subsidiary's is deductible in it.
        boolean deductible = commenced.isBefore(parent.taxYearStart());
        boolean elected = Boolean.TRUE.equals(d.toPrecedingYear());
        var s4 = CorporateTaxModel.file(subsidiary).schedule4();
        var losses = parent.losses();
        var nonCapital = new ArrayList<>(losses.nonCapitalTransferred());
        var nonCapitalReceived = new ArrayList<>(losses.nonCapitalReceived());
        BigDecimal nonCapitalOfTheYear = BigDecimal.ZERO;
        BigDecimal nonCapitalElectedFromTheYear = BigDecimal.ZERO;
        BigDecimal netCapitalOfTheYear = BigDecimal.ZERO;
        for (var v : s4.nonCapitalCarriedForward()) {
            // Its loss year by its own year ends (TaxationYears), the next year's count one more than this one's.
            LocalDate ended = Vintages.nextYearsLossYear(subsidiary, v.yearsBefore());
            if (v.amount().signum() <= 0 || v.yearsBefore() > passing(d.subsidiary(), ended)) {
                continue;
            }
            int year = parentsYear(parent, ended, commenced, elected);
            var loss = new CorporateTaxCase.ByYear(year, v.amount());
            if (deductible && year >= 0 && !electedFromNextYear(parent, ended, year)) {
                nonCapital.add(loss);
                if (year == 0) {
                    nonCapitalOfTheYear = nonCapitalOfTheYear.add(v.amount());
                } else if (elected
                        && year == 1
                        && TaxationYears.including(parent, ended).index() == 0) {
                    nonCapitalElectedFromTheYear = nonCapitalElectedFromTheYear.add(v.amount());
                }
            } else {
                nonCapitalReceived.add(loss);
            }
        }
        var capital = new ArrayList<>(losses.netCapitalLossesTransferred());
        var received = new ArrayList<>(losses.netCapitalLossesReceived());
        for (var b : s4.netCapitalLossesClosing()) {
            if (b.amount().signum() <= 0) {
                continue;
            }
            int year = parentsYear(parent, b.lossYear(), commenced, elected);
            var balance = new CorporateTaxCase.NetCapitalLoss(year, b.amount(), b.rate());
            if (deductible && year >= 0 && !electedFromNextYear(parent, b.lossYear(), year)) {
                capital.add(balance);
                if (year == 0) {
                    netCapitalOfTheYear = netCapitalOfTheYear.add(b.amount());
                }
            } else {
                received.add(balance);
            }
        }
        return parent.toBuilder()
                .losses(losses.toBuilder()
                        .nonCapitalTransferred(nonCapital)
                        .nonCapitalReceived(nonCapitalReceived)
                        .netCapitalLossesTransferred(capital)
                        .netCapitalLossesReceived(received)
                        .receivedOfTheYear(
                                nonCapitalOfTheYear.signum() > 0
                                                || nonCapitalElectedFromTheYear.signum() > 0
                                                || netCapitalOfTheYear.signum() > 0
                                        ? new CorporateTaxCase.ReceivedOfTheYear(
                                                commenced,
                                                nonCapitalOfTheYear,
                                                netCapitalOfTheYear,
                                                nonCapitalElectedFromTheYear)
                                        : null)
                        .build())
                .build();
    }

    /**
     * Whether a loss of the parent's next year is deemed of this one by the election of s. 88(1.1)(f) or (1.2)(d),
     * made "in its return of income ... for the particular year", the next one: this year's return, filed before it,
     * can't show it, so it stays on next year's row under this year's end.
     */
    private static boolean electedFromNextYear(CorporateTaxCase parent, LocalDate day, int year) {
        return year == 0 && TaxationYears.including(parent, day).index() == -1;
    }

    /**
     * Which of the parent's years includes {@code day} (0 this one, −1 the next, k the k-th before), by its own year
     * ends (TaxationYears: s. 88(1.1)(c), (d) "the taxation year of the parent in which the subsidiary's loss year
     * ended"); elected, a year beginning after {@code commenced} one more (s. 88(1.1)(f), (1.2)(d): "its immediately
     * preceding taxation year").
     */
    private static int parentsYear(CorporateTaxCase parent, LocalDate day, LocalDate commenced, boolean elected) {
        var including = TaxationYears.including(parent, day);
        return elected && including.start().isAfter(commenced) ? including.index() + 1 : including.index();
    }

    /**
     * How many of member {@code s}'s taxation years before its next its non-capital loss of the loss year ending on
     * {@code ended} passing to its parent may be (s. 88(1.1)(b)): deductible "for any taxation year beginning after the
     * commencement of the winding-up", of s. 111(1)(a)'s years before such a year for that loss year
     * (CorporateTaxLaw.nonCapitalLossYears): its next, or this one where it began after the commencement. With no
     * distribution its winding-up commences in its year.
     */
    private int passing(int s, LocalDate ended) {
        int years = CorporateTaxLaw.nonCapitalLossYears(ended);
        var d = distribution;
        if (d == null || d.subsidiary() != s) {
            return years;
        }
        LocalDate commenced = d.commenced() == null ? d.day() : d.commenced();
        return years + (members.get(s).taxYearStart().isAfter(commenced) ? 1 : 0);
    }

    /** Whether a member wound up into another under s. 88(1) owes more than all it has (SubsidiaryWindUp). */
    public boolean subsidiaryOwesMoreThanItHas() {
        return windUpWith != null
                && windUpWith.holding().parent()
                && SubsidiaryWindUp.owesMoreThanItHas(
                        withAssignedToIt(windUpWith.subsidiary(), associatedMember(windUpWith.subsidiary())),
                        windUpWith.holding());
    }

    /** Whether member {@code i} distributes its property to a member winding up with it (s. 88(1)), paying nothing. */
    public boolean distributesItsProperty(int i) {
        return windUpWith != null
                && windUpWith.subsidiary() == i
                && windUpWith.holding().parent()
                && windUpWith.holding().propertyDistributed();
    }

    /** The {@code i}th member before a wind-up with another: associated with the others, their totals. */
    private CorporateTaxCase associatedMember(int i) {
        var c = withCapital(
                i,
                withPayer(
                        i,
                        withSafeIncomeParts(i, members.get(i)).toBuilder()
                                .payments(facts(i, i))
                                .build()));
        if (!associated()) {
            return c.toBuilder()
                    .association(c.association().toBuilder()
                            .associated(false)
                            .agreementTotal(BigDecimal.ZERO)
                            .associatesTaxableCapital(BigDecimal.ZERO)
                            .associatesAdjustedAggregateInvestmentIncome(BigDecimal.ZERO)
                            .build())
                    .build();
        }
        // s. 125(3)'s agreement assigns a percentage "to one or more of them": the outside associates' left out, the
        // agreement is read as assigning them none, its total the percentages the request shows (the members').
        BigDecimal outsideShare = outside == null ? null : outside.share();
        BigDecimal total = outsideShare == null ? BigDecimal.ZERO : outsideShare;
        BigDecimal capital = outside == null ? BigDecimal.ZERO : outside.taxableCapital();
        BigDecimal investmentIncome = outside == null ? BigDecimal.ZERO : outside.adjustedAggregateInvestmentIncome();
        for (int j = 0; j < members.size(); j++) {
            total = total.add(share(members.get(j)));
            if (j != i) {
                // Each associate's for its years that ended in the calendar year before (s. 125(5.1)(a)(iii), (b) E).
                capital = capital.add(members.get(j).taxableCapitalOfTheCalendarYearBefore());
                investmentIncome =
                        investmentIncome.add(members.get(j).adjustedAggregateInvestmentIncomeOfTheCalendarYearBefore());
            }
        }
        return c.toBuilder()
                .association(c.association().toBuilder()
                        .associated(true)
                        .agreementShare(share(c))
                        .agreementTotal(total)
                        .associatesTaxableCapital(capital)
                        .associatesAdjustedAggregateInvestmentIncome(investmentIncome)
                        .build())
                .build();
    }

    /**
     * A row of member {@code recipient}'s dividends received ({@code row}, its index as drawn) from member {@code
     * payer}: the member dividend's or the portfolio's.
     */
    private record FromMember(int payer, int recipient, int row) {}

    private List<FromMember> fromMembers() {
        var rows = new ArrayList<FromMember>();
        if (dividend != null) {
            rows.add(new FromMember(
                    dividend.payer(),
                    dividend.recipient(),
                    position(members.get(dividend.recipient()).dividendsReceived(), dividend.received())));
        }
        if (portfolio != null) {
            rows.add(new FromMember(portfolio.payer(), portfolio.recipient(), portfolio.row()));
        }
        return rows;
    }

    /** The rows of member {@code recipient}'s dividends received (their indices as drawn) from another member. */
    public List<Integer> rowsFromMembers(int recipient) {
        return fromMembers().stream()
                .filter(r -> r.recipient() == recipient)
                .map(FromMember::row)
                .toList();
    }

    /** Whether row {@code row} of member {@code recipient}'s dividends received is from a member keeping its account. */
    public boolean fromAMemberKeepingItsAccount(int recipient, int row) {
        return fromMembers().stream()
                .anyMatch(r -> r.recipient() == recipient && r.row() == row && keepsTheAccount(member(r.payer())));
    }

    /**
     * Member {@code member}'s rows refused for giving their own safe income ({@code dividendsReceived[<n>].safeIncome})
     * where their payer keeps its account: the account gives it.
     */
    public List<String> safeIncomeRefusals(int member) {
        return fromMembers().stream()
                .filter(r -> r.recipient() == member
                        && members.get(member).dividendsReceived().get(r.row()).safeIncome() != null
                        && keepsTheAccount(member(r.payer())))
                .map(r -> "dividendsReceived[" + r.row() + "].safeIncome")
                .toList();
    }

    /** Whether member {@code payer} keeps its safe income account and s. 55(2) reaches what it pays (s. 55(3)(a)). */
    private boolean keepsTheAccount(CorporateTaxCase payer) {
        return payer.openingSafeIncome() != null && payer.windUp() == null;
    }

    /**
     * Member {@code i}'s rows from a member keeping its safe income account, each given its part of the payer's opening
     * ({@link SafeIncomeModel#part}): s. 55(2) is taken to apply to each.
     */
    private CorporateTaxCase withSafeIncomeParts(int i, CorporateTaxCase c) {
        var received = new ArrayList<>(c.dividendsReceived());
        boolean changed = false;
        for (var r : fromMembers()) {
            if (r.recipient() != i) {
                continue;
            }
            var payer = member(r.payer());
            if (!keepsTheAccount(payer)) {
                continue;
            }
            var row = received.get(r.row());
            BigDecimal part = SafeIncomeModel.part(payer, CorporateTaxModel.file(payer), row.amount());
            received.set(r.row(), row.toBuilder().safeIncome(part).build());
            changed = true;
        }
        return changed ? c.toBuilder().dividendsReceived(received).build() : c;
    }

    /**
     * Member {@code i}'s safe income on hand for the year, where it keeps the account, and each holder's part of its
     * opening, by the keys the comparison gives them; none where it keeps none.
     */
    public Map<String, String> safeIncomeFigures(int i, T2 t2) {
        var c = member(i);
        if (c.openingSafeIncome() == null) {
            return Map.of();
        }
        var figures =
                new java.util.LinkedHashMap<>(SafeIncomeModel.Account.of(c, t2).figures());
        if (!keepsTheAccount(c)) {
            return figures;
        }
        for (var r : fromMembers()) {
            if (r.payer() != i) {
                continue;
            }
            var row = members.get(r.recipient()).dividendsReceived().get(r.row());
            figures.merge(
                    SafeIncomeModel.holder(
                            CorporateTaxEngine.memberId(r.recipient()), row.designated(), row.receivedOn()),
                    Amounts.cents(SafeIncomeModel.part(c, t2, row.amount())),
                    (a, b) -> Amounts.cents(new BigDecimal(a).add(new BigDecimal(b))));
        }
        return figures;
    }

    /**
     * The recipient's connected payers with the paying member's figures from its own return in its place: line 460 (all
     * taxable dividends paid, s. 184(3)(c)'s separate dividend in them), line 465 (s. 185.1(2)(b): the elected part
     * isn't eligible) and CC, FF and II (s. 129(1)(a)); the connected dividends before it with no figures given, payers
     * that got no refund.
     */
    private CorporateTaxCase withPayer(int i, CorporateTaxCase c) {
        if (dividend == null || dividend.recipient() != i) {
            return c;
        }
        var payerCase = member(dividend.payer());
        var t2 = CorporateTaxModel.file(payerCase);
        var payer = payer(t2);
        var connected = c.dividendsReceived().stream()
                .filter(d -> d.taxable() && d.connected())
                .toList();
        var payers = new ArrayList<>(c.investmentIncome().connectedPayers());
        while (payers.size() <= dividend.received()) {
            payers.add(noRefund(connected.get(payers.size()).amount()));
        }
        payers.set(dividend.received(), payer);
        var received = new ArrayList<>(c.dividendsReceived());
        var original = connected.get(dividend.received());
        BigDecimal elected = t2.schedule55().electedOrdinary();
        // s. 185.1(2)(c) deems "each shareholder ... who at the particular time held any of the issued shares" to have
        // received its portions: for a designated dividend that's the trust, whose designation (s. 104(19)) is of what
        // it received, so the portions are already in it.
        if (original.type() == CorporateTaxCase.DividendType.ELIGIBLE
                && elected.signum() > 0
                && !original.designated()) {
            var parts = dividend.parts();
            var pool = payerCase.generalRateIncomePool();
            // s. 185.1(2)(c)'s pro rata portions are of the dividends as paid, at the cent, not line 150's dollars.
            BigDecimal paid = payerCase
                    .investmentIncome()
                    .eligibleDividendsPaid()
                    .add(t2.windUp().eligibleDividend());
            BigDecimal nonEligible = parts == null || pool.claims().isEmpty()
                    ? spreadOverTheYear(original.amount(), pool, t2, paid)
                    : perDividend(parts, pool, t2, paid);
            if (nonEligible.signum() > 0) {
                int at = position(received, dividend.received());
                received.set(
                        at,
                        original.toBuilder()
                                .amount(original.amount().subtract(nonEligible))
                                .build());
                received.add(
                        at + 1,
                        original.toBuilder()
                                .amount(nonEligible)
                                .type(CorporateTaxCase.DividendType.NON_ELIGIBLE)
                                .otherPart(true)
                                .build());
                payers.add(dividend.received() + 1, payer);
            }
        }
        return c.toBuilder()
                .dividendsReceived(received)
                .investmentIncome(
                        c.investmentIncome().toBuilder().connectedPayers(payers).build())
                .build();
    }

    /**
     * s. 185.1(2)(c), (d) per original dividend: the recipient deemed not to have received each of the payer's eligible
     * dividends it holds part of, but its pro rata portion (its part over the dividend: its shares of the class over
     * those outstanding) of (b)'s separate one, that dividend's own claim ({@link GripModel#claimed}), as a taxable
     * dividend not eligible, and of (a)'s, the rest, as eligible.
     */
    private static BigDecimal perDividend(List<Part> parts, GripModel.Facts payer, T2 t2, BigDecimal paid) {
        var claims = payer.claims();
        var claimed = GripModel.claimed(payer, t2.schedule55().excessiveDesignation(), paid);
        BigDecimal nonEligible = BigDecimal.ZERO;
        for (var part : parts) {
            int k = 0;
            while (!claims.get(k).date().equals(part.date())) {
                k++;
            }
            nonEligible =
                    nonEligible.add(proportion(part.amount(), claims.get(k).eligibleDividend(), claimed.get(k)));
        }
        return nonEligible;
    }

    /**
     * Without the claims per dividend, or the recipient's parts of them, the request says only the year's: the
     * calculator takes the elected amount (the claims' total, or line 180 without them) as spread over the payer's
     * eligible dividends in proportion (docs/model/corporate-tax.md), so the recipient's portion is what it received of
     * them over all the eligible dividends the payer designated, no more than it received. The documented assumption,
     * not the law per dividend. A wind-up's s. 84(2) dividend is paid to the wind-up's holders, not among the
     * dividends a member received before it (s. 89(14) designates it on the payout; s. 185.1(2)(c) reaches the
     * shareholders "at the particular time" of each original dividend): its eligible part is left out of the payer's.
     */
    private static BigDecimal spreadOverTheYear(BigDecimal received, GripModel.Facts payer, T2 t2, BigDecimal paid) {
        var designation = t2.schedule55();
        BigDecimal elected = payer.claims().isEmpty()
                ? designation.electedOrdinary()
                : Amounts.sum(GripModel.claimed(payer, designation.excessiveDesignation(), paid));
        BigDecimal designated = paid.subtract(t2.windUp().eligibleDividend());
        if (designated.signum() <= 0) {
            return BigDecimal.ZERO;
        }
        return elected.compareTo(designated) >= 0 ? received : proportion(received, designated, elected);
    }

    /**
     * The recipient of the paying member's capital dividends with each as the law has it ({@link
     * MemberCapitalDividends}): its last dividend received, their total, as their capital parts only, and the separate
     * taxable dividends after it as one connected non-eligible dividend with the payer's figures ({@link #withPayer}'s);
     * each of its account's entries the capital part of its part of the payer's dividend that day.
     */
    private CorporateTaxCase withCapital(int i, CorporateTaxCase c) {
        if (capital == null || capital.recipient() != i) {
            return c;
        }
        var payerCase = member(capital.payer());
        var paid = payerCase.capitalDividendAccount().events().stream()
                .sorted(Comparator.comparing(CapitalDividendAccountModel.Event::date))
                .filter(CapitalDividendAccountModel.CapitalDividendPaid.class::isInstance)
                .map(CapitalDividendAccountModel.CapitalDividendPaid.class::cast)
                .toList();
        var excess = CapitalDividendAccountModel.of(
                        asFiled(SafeIncomeModel.applied(payerCase)).capitalDividendAccount())
                .excess();
        var events = new ArrayList<>(c.capitalDividendAccount().events());
        BigDecimal separate = BigDecimal.ZERO;
        int at = capital.firstEvent();
        for (int k = 0; k < paid.size(); k++) {
            var dividend = paid.get(k);
            BigDecimal part = capital.parts().get(k);
            if (part.signum() == 0) {
                continue;
            }
            if (!(events.get(at) instanceof CapitalDividendAccountModel.CapitalDividendReceived entry)
                    || !entry.date().equals(dividend.date())
                    || entry.amount().compareTo(part) != 0) {
                throw new IllegalStateException("the recipient's entry isn't its part of the payer's dividend");
            }
            if (dividend.separateDividend()) {
                BigDecimal its = capital.listed()
                        ? proportion(part, dividend.amount(), excess.get(k))
                        : proportionOfTheYear(capital.parts(), paid, excess, k);
                separate = separate.add(its);
                events.set(at, entry.toBuilder().amount(part.subtract(its)).build());
            }
            at++;
        }
        var received = new ArrayList<>(c.dividendsReceived());
        var whole = received.getLast();
        if (whole.taxable()) {
            throw new IllegalStateException("the recipient's last dividend isn't the capital dividends");
        }
        received.set(
                received.size() - 1,
                whole.toBuilder().amount(whole.amount().subtract(separate)).build());
        var payers = new ArrayList<>(c.investmentIncome().connectedPayers());
        if (separate.signum() > 0) {
            var connected =
                    received.stream().filter(d -> d.taxable() && d.connected()).toList();
            while (payers.size() < connected.size()) {
                payers.add(noRefund(connected.get(payers.size()).amount()));
            }
            payers.add(payer(CorporateTaxModel.file(payerCase)));
            received.add(CorporateTaxCase.DividendReceived.builder()
                    .amount(separate)
                    .type(CorporateTaxCase.DividendType.NON_ELIGIBLE)
                    .connected(true)
                    .build());
        }
        return c.toBuilder()
                .dividendsReceived(received)
                .investmentIncome(
                        c.investmentIncome().toBuilder().connectedPayers(payers).build())
                .capitalDividendAccount(
                        c.capitalDividendAccount().toBuilder().events(events).build())
                .build();
    }

    /**
     * The payer's account as its return has it: winding up, its investments sold on the year's last day first of the
     * day's events ({@link WindUpModel#sold}), so a capital dividend that day is tested against the account with the
     * sale's gain in it (s. 83(2)(a), s. 89(1) "capital dividend account" (a)).
     */
    private static CorporateTaxCase asFiled(CorporateTaxCase payer) {
        var f = payer.windUp();
        return f == null ? payer : WindUpModel.sold(payer, f.investments().subtract(f.investmentsCostBase()));
    }

    /**
     * s. 184(3)(d)(ii): the holder's proportion of the original dividend's separate taxable dividend ((c), the excess
     * over the account immediately before it), its shares of the class over those outstanding, so its part over the
     * dividend; its proportion of the capital part ((a)) the rest of its part. The law leaves the cent open: the two at
     * the cent by the largest remainder (docs/model/conventions.md), a tie to the larger of the two separate dividends,
     * between equal ones to the capital part, (a) before (c).
     */
    static BigDecimal proportion(BigDecimal part, BigDecimal dividend, BigDecimal excess) {
        BigDecimal separate = Amounts.ratio(part.multiply(excess), dividend);
        BigDecimal capital = part.subtract(separate);
        BigDecimal separateFloor = separate.setScale(2, RoundingMode.FLOOR);
        BigDecimal capitalFloor = capital.setScale(2, RoundingMode.FLOOR);
        if (separateFloor.add(capitalFloor).compareTo(part) == 0) {
            return separateFloor;
        }
        int byRemainder = separate.subtract(separateFloor)
                .setScale(10, RoundingMode.HALF_UP)
                .compareTo(capital.subtract(capitalFloor).setScale(10, RoundingMode.HALF_UP));
        boolean toSeparate = byRemainder != 0 ? byRemainder > 0 : excess.compareTo(dividend.subtract(excess)) > 0;
        return toSeparate ? separateFloor.add(new BigDecimal("0.01")) : separateFloor;
    }

    /**
     * Not listed, the request gives only the year's total received: the calculator takes the holder's proportion of
     * each of the payer's capital dividends as the same, the total over all the payer paid in the year
     * (docs/model/corporate-tax.md). The documented assumption, not the law per dividend; the pairs draw it only where
     * the recipient holds the same share of every class, where the two agree. Its separate dividends in all are at the
     * cent as {@link #proportion} has them, each day's the share so far at the cent, half up, less the days before
     * (docs/model/conventions.md: a split in time), each share its product divided last, so a half cent is one.
     */
    private static BigDecimal proportionOfTheYear(
            List<BigDecimal> parts,
            List<CapitalDividendAccountModel.CapitalDividendPaid> paid,
            List<BigDecimal> excess,
            int k) {
        BigDecimal all = Amounts.sum(paid.stream()
                .map(CapitalDividendAccountModel.CapitalDividendPaid::amount)
                .toList());
        BigDecimal elected = BigDecimal.ZERO;
        BigDecimal before = BigDecimal.ZERO;
        for (int j = 0; j < paid.size(); j++) {
            if (paid.get(j).separateDividend()) {
                elected = elected.add(excess.get(j));
                if (j < k) {
                    before = before.add(excess.get(j));
                }
            }
        }
        if (elected.signum() == 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal total = proportion(Amounts.sum(parts), all, elected);
        BigDecimal upTo = before.add(excess.get(k));
        return atTheCent(Amounts.ratio(upTo.multiply(total), elected))
                .subtract(atTheCent(Amounts.ratio(before.multiply(total), elected)));
    }

    private static BigDecimal atTheCent(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    /** The paying member's figures from its own return, as a connected payer's. */
    private static InvestmentIncomeModel.ConnectedPayer payer(T2 t2) {
        var refund = t2.refundableDividendTax();
        return InvestmentIncomeModel.ConnectedPayer.builder()
                .taxableDividendsPaid(t2.schedule3().taxableDividendsPaid())
                .eligibleDividendsPaid(t2.schedule3().eligibleDividendsPaid())
                .eligibleDividendRefund(refund.eligibleDividendRefund())
                .nonEligibleDividendRefund(refund.nonEligibleDividendRefund())
                .additionalNonEligibleDividendRefund(refund.additionalNonEligibleDividendRefund())
                .build();
    }

    /** A connected payer with no figures given: one that got no refund. */
    static InvestmentIncomeModel.ConnectedPayer noRefund(BigDecimal received) {
        return InvestmentIncomeModel.ConnectedPayer.builder()
                .taxableDividendsPaid(received)
                .eligibleDividendsPaid(BigDecimal.ZERO)
                .eligibleDividendRefund(BigDecimal.ZERO)
                .nonEligibleDividendRefund(BigDecimal.ZERO)
                .additionalNonEligibleDividendRefund(BigDecimal.ZERO)
                .build();
    }

    /** Where the {@code n}th connected taxable dividend is in the list. */
    private static int position(List<CorporateTaxCase.DividendReceived> received, int n) {
        int connected = 0;
        for (int i = 0; i < received.size(); i++) {
            var d = received.get(i);
            if (d.taxable() && d.connected() && connected++ == n) {
                return i;
            }
        }
        throw new IllegalArgumentException("no such connected dividend");
    }

    /** Its column 5; none given, nil. */
    public static BigDecimal share(CorporateTaxCase c) {
        BigDecimal share = c.association().agreementShare();
        return share == null ? BigDecimal.ZERO : share;
    }

    /** Each member's return, with any preceding years reassessed for capital losses carried back. */
    public List<T2> file() {
        return precedingYears.isEmpty()
                ? fileOwnYear()
                : PrecedingYearsModel.file(this).returns();
    }

    /** Each member's return together with any preceding-year reassessments. */
    public PrecedingYearsModel.Filed fileWithPrecedingYears() {
        return PrecedingYearsModel.file(this);
    }

    /**
     * The recipient's rows refused for what a designated dividend can't carry ({@code
     * dividendsReceived[<n>].<field>}): its parts by day ({@code eligibleDividends}), as the trust designated it the
     * payer's s. 185.1(2)(c) portions already in it, the trust the shareholder deemed to receive them.
     */
    public List<String> designatedRefusals(int member) {
        var d = dividend;
        if (d == null || d.recipient() != member || d.parts() == null) {
            return List.of();
        }
        var received = members.get(member).dividendsReceived();
        int at = position(received, d.received());
        return received.get(at).designated() ? List.of("dividendsReceived[" + at + "].eligibleDividends") : List.of();
    }

    /** The member dividend's recipient as drawn, with the dividend's row designated by the payer's trust (s. 104(19)). */
    public CorporateTaxCase withTheMemberDividendDesignated() {
        var d = requireNonNull(dividend);
        var c = members.get(d.recipient());
        var received = new ArrayList<>(c.dividendsReceived());
        int at = position(received, d.received());
        received.set(at, received.get(at).toBuilder().designated(true).build());
        return c.toBuilder().dividendsReceived(received).build();
    }

    /** Preceding-year carry-back refusals for the group. */
    public List<String> refusals() {
        return PrecedingYearsModel.refusals(this);
    }

    /** A member's id in the request: the first's {@code corporation}, the others' {@code corporation-<i>}. */
    public static String memberId(int i) {
        return i == 0 ? "corporation" : "corporation-" + i;
    }

    /**
     * Its Schedule 7 rows from a payer in the request with line 620 the payer's line 505 to it (s. 125(3.2): what the
     * assigner assigns is what the recipient has assigned to it); nil where the payer assigns it none.
     */
    private CorporateTaxCase withAssignedToIt(int i, CorporateTaxCase c) {
        var rows = new java.util.TreeMap<>(c.association().incomeFromPrivateCorporations());
        boolean changed = false;
        for (int j = 0; j < members.size(); j++) {
            var row = rows.get(memberId(j));
            if (j == i || row == null) {
                continue;
            }
            var assignment =
                    members.get(j).association().businessLimitAssignments().get(memberId(i));
            rows.put(
                    memberId(j),
                    row.toBuilder()
                            .businessLimitAssigned(assignment == null ? null : assignment.amount())
                            .build());
            changed = true;
        }
        return changed
                ? c.toBuilder()
                        .association(c.association().toBuilder()
                                .incomeFromPrivateCorporations(rows)
                                .build())
                        .build()
                : c;
    }

    /**
     * s. 125(3.2)'s refusals over the whole request ({@link BusinessLimitAssignments#refusals}), each member's own
     * fields, by their paths past the member: its limit under s. 125(2) or (3) $500,000 unassociated, the agreement's
     * percentage of it associated (nil where the percentages pass 100%, s. 125(3)(b), or none is given).
     */
    public List<String> assignmentRefusals() {
        var corporations = new ArrayList<BusinessLimitAssignments.Corporation>();
        for (int i = 0; i < members.size(); i++) {
            var c = members.get(i);
            corporations.add(BusinessLimitAssignments.Corporation.builder()
                    .id(memberId(i))
                    .taxYearStart(c.taxYearStart())
                    .taxYearEnd(c.taxYearEnd())
                    .limit(limitUnderTwoOrThree(i))
                    .assignments(c.association().businessLimitAssignments())
                    .received(c.association().incomeFromPrivateCorporations())
                    .build());
        }
        var indexById = new java.util.LinkedHashMap<String, Integer>();
        for (int i = 0; i < members.size(); i++) {
            indexById.put(memberId(i), i);
        }
        return BusinessLimitAssignments.refusals(corporations).stream()
                .map(r -> {
                    int sep = r.indexOf(':');
                    Integer index = indexById.get(r.substring(0, sep));
                    String field = r.substring(sep + 1);
                    return index == null ? field : "corporations[" + index + "]." + field;
                })
                .toList();
    }

    /** The member's business limit under s. 125(2) or (3), of which s. 125(3.2) assigns. */
    public BigDecimal limitUnderTwoOrThree(int i) {
        var a = associatedMember(i).association();
        if (!a.associated()) {
            return CorporateTaxLaw.BUSINESS_LIMIT;
        }
        BigDecimal share = a.agreementShare();
        return share == null || a.agreementTotal().compareTo(BigDecimal.ONE) > 0
                ? BigDecimal.ZERO
                : Amounts.times(CorporateTaxLaw.BUSINESS_LIMIT, share);
    }

    /** This group's own year without recursing into {@code precedingYears}. */
    List<T2> fileOwnYear() {
        var returns = new ArrayList<T2>();
        for (int i = 0; i < members.size(); i++) {
            returns.add(CorporateTaxModel.file(member(i)));
        }
        if (windUpWith == null || !windUpWith.holding().parent()) {
            return returns;
        }
        int s = windUpWith.subsidiary();
        int p = windUpWith.parent();
        if (distributesItsProperty(s)) {
            returns.set(s, distributing(s, returns.get(s)));
        } else {
            var t2 = returns.get(s);
            var subWindUp = requireNonNull(members.get(s).windUp());
            boolean assetsOnWindingUp =
                    subWindUp.intoParent() || !subWindUp.sharesDistributed().isEmpty();
            returns.set(
                    s,
                    t2.toBuilder()
                            .windUp(t2.windUp().toBuilder()
                                    .transferred(WindUpModel.Transferred.of(
                                            t2,
                                            assetsOnWindingUp,
                                            k -> k <= passing(s, Vintages.nextYearsLossYear(members.get(s), k))))
                                    .build())
                            .build());
        }
        var transferred = requireNonNull(returns.get(s).windUp().transferred());
        var parent = returns.get(p);
        returns.set(
                p,
                parent.toBuilder()
                        .windUp(parent.windUp().toBuilder()
                                .received(WindUpModel.FromSubsidiary.of(transferred))
                                .transferred(passingOn(parent.windUp().transferred(), p))
                                .build())
                        .build());
        return returns;
    }

    /**
     * What a parent itself wound up into its own parent passes on, with the losses deemed its own that its year can't
     * deduct (nonCapitalReceived, netCapitalLossesReceived, and a row of its request's keyed by this year's end):
     * deemed its own for its years in which their loss years ended (s. 88(1.1)(c), (d), (1.2)), not deducted by it
     * ((a)) and deductible in its years after its own winding-up commenced ((b)), so its winding-up passes them as its
     * own; those its year deducts ({@link #withLosses}) are in its Schedule 4 already. Line 205 the next parent writes:
     * its line 280 with these in full (each balance over its fraction for the year it is deemed of,
     * NetCapitalLosses#rateOfTheYear), in dollars (Amounts.line).
     */
    private WindUpModel.@Nullable Transferred passingOn(WindUpModel.@Nullable Transferred own, int p) {
        if (own == null) {
            return null;
        }
        var losses = member(p).losses();
        BigDecimal nonCapital = Vintages.total(losses.nonCapitalReceived());
        var parent = member(p);
        BigDecimal capital = Amounts.sum(losses.netCapitalLossesReceived().stream()
                .map(l -> l.amount()
                        .divide(
                                NetCapitalLosses.rateOfTheYear(
                                        parent, NetCapitalLosses.lossYear(parent, l.yearsBefore())),
                                Amounts.MC))
                .toList());
        var schedule4 = own.schedule4();
        return new WindUpModel.Transferred(
                own.t2(),
                own.schedule89(),
                own.schedule53(),
                new WindUpModel.Transferred.Losses(
                        schedule4.nonCapital().add(nonCapital),
                        Amounts.line(schedule4.capital().add(capital))));
    }

    /**
     * The return of member {@code s} distributing its property to its parent on the winding-up (s. 88(1)): its year
     * without the wind-up, its money, its investments and its policies at their value the funds and property distributed (s.
     * 84(2)(a)'s words, though (d.1) keeps it from deeming a dividend), every share the parent's, and what the
     * winding-up passes the parent ({@link WindUpModel.Transferred}).
     */
    private T2 distributing(int s, T2 last) {
        var with = requireNonNull(windUpWith);
        var facts = requireNonNull(members.get(s).windUp());
        BigDecimal money = SubsidiaryWindUp.money(associatedMember(s), with.holding(), last)
                .add(facts.investments())
                .add(SubsidiaryWindUp.policiesValue(facts));
        var shareClass = facts.shareClasses().getFirst().id();
        return last.toBuilder()
                .windUp(WindUpModel.Lines.NONE.toBuilder()
                        .paidOut(money)
                        .classes(Map.of(
                                WindUpModel.classKey(shareClass, null),
                                money,
                                WindUpModel.classKey(shareClass, CorporateTaxEngine.memberId(with.parent())),
                                money))
                        .transferred(WindUpModel.Transferred.of(
                                last, true, k -> k <= passing(s, Vintages.nextYearsLossYear(members.get(s), k))))
                        .build())
                .build();
    }

    /** Each member's payments, read with the others' returns. */
    public List<PaymentsModel.Lines> payments(List<T2> returns) {
        var payments = new ArrayList<PaymentsModel.Lines>();
        for (int i = 0; i < members.size(); i++) {
            var c = member(i);
            T2 before = null;
            if (c.losses().nonCapitalLossesCarriedBack().signum() > 0
                    || c.losses().capitalLossesCarriedBack().signum() > 0) {
                var strippedMembers = new ArrayList<>(members);
                strippedMembers.set(i, CorporateTaxModel.withoutLossesCarriedBack(members.get(i)));
                before = toBuilder().members(strippedMembers).build().file().get(i);
            }
            payments.add(PaymentsModel.of(
                    c, returns.get(i), associated() ? associates(i, returns) : null, distributedTo(i), before));
        }
        return payments;
    }

    /**
     * Member {@code member}'s provincial instalment option refused where the province's Act requires using the same
     * method as the federal Act when instalments are required under both (Ontario Taxation Act, 2007 s. 116(4)).
     */
    public List<String> instalmentOptionRefusals(int member, List<PaymentsModel.Lines> payments) {
        var c = members.get(member);
        var p = c.payments();
        var lines = payments.get(member);
        if (ProvincialCorporateTaxModel.of(c.province()).requiresFederalInstalmentOption()
                && lines.federalInstalmentsRequired()
                && lines.provincialInstalmentsRequired()
                && p.provincialOption() != p.option()) {
            return List.of(CorporateTaxModel.PROVINCIAL_INSTALMENT_OPTION);
        }
        return List.of();
    }

    /**
     * The subsidiary's property distributed to member {@code i} this year, with its own first and second instalment
     * bases (Reg. 5301(6)(a), (b)).
     */
    private List<PaymentsModel.Distributed> distributedTo(int i) {
        if (distribution == null || distribution.parent() != i) {
            return List.of();
        }
        var subsidiary = members.get(distribution.subsidiary());
        var bases = PaymentsModel.exactFirstInstalmentBases(subsidiary);
        var second = PaymentsModel.secondInstalmentBases(subsidiary);
        return List.of(new PaymentsModel.Distributed(distribution.day(), bases[0], bases[1], second[0], second[1]));
    }

    /** The others' figures together, those outside the case's with them (unknown where not given). */
    private PaymentsModel.Associates associates(int i, List<T2> returns) {
        BigDecimal capitalLastYear = outside == null ? BigDecimal.ZERO : outside.taxableCapital();
        for (int j = 0; j < members.size(); j++) {
            if (j != i) {
                capitalLastYear =
                        capitalLastYear.add(members.get(j).association().taxableCapitalLastYear());
            }
        }
        return PaymentsModel.Associates.builder()
                .taxableIncome(others(i, j -> returns.get(j).taxableIncome().taxableIncome(), Outside::taxableIncome))
                .taxableCapital(others(
                        i,
                        j -> returns.get(j).schedule33().taxableCapitalEmployedInCanada(),
                        Outside::taxableCapitalThisYear))
                .taxableIncomeLastYear(others(
                        i,
                        // s. 157(1.3)(b): an associate's year ending in the preceding year; one in its first has none.
                        j -> members.get(j).payments().precedingYear()
                                ? members.get(j).payments().taxableIncomeLastYear()
                                : BigDecimal.ZERO,
                        Outside::taxableIncomeLastYear))
                .taxableCapitalLastYear(capitalLastYear)
                .taxableIncomeLastCalendarYear(others(
                        i,
                        j -> lastCalendarYears(
                                i,
                                j,
                                f -> f.deemedTaxableIncomeLastYear(f.taxableIncomeLastYear()),
                                PaymentsModel.Facts::subsidiariesTaxableIncome),
                        Outside::taxableIncomeLastYear))
                .businessLimitsLastCalendarYear(others(
                        i,
                        j -> lastCalendarYears(
                                i,
                                j,
                                f -> f.deemedBusinessLimitLastYear(f.businessLimitLastYear()),
                                PaymentsModel.Facts::subsidiariesBusinessLimit),
                        Outside::businessLimitsLastYear))
                .build();
    }

    /**
     * A member's figure for its last taxation year that ended in the last calendar year (s. 248(1) "balance-due day"
     * (d)(i)(C)(II)): nil where it had none, with its wound-up subsidiaries' (s. 88(1)(e.9)(i)), else its last year's
     * as (e.9) deems it; none where that isn't shown.
     */
    private @Nullable BigDecimal lastCalendarYears(
            int i,
            int j,
            Function<PaymentsModel.Facts, @Nullable BigDecimal> figure,
            Function<PaymentsModel.Facts, BigDecimal> subsidiaries) {
        var facts = facts(i, j);
        return facts.noTaxationYearEndedLastCalendarYear() || deemedNil(i, j)
                ? subsidiaries.apply(facts)
                : figure.apply(facts);
    }

    /**
     * Member {@code j}'s payment facts as member {@code i}'s balance-due day reads them: a parent's wound-up member's
     * figures added to its subsidiaries', but for the subsidiary's own reading ((e.9)'s opening words).
     */
    private PaymentsModel.Facts facts(int i, int j) {
        var facts = members.get(j).payments();
        if (woundUp == null || woundUp.parent() != j || woundUp.subsidiary() == i) {
            return facts;
        }
        return facts.toBuilder()
                .subsidiariesTaxableIncome(facts.subsidiariesTaxableIncome().add(woundUp.taxableIncome()))
                .subsidiariesBusinessLimit(facts.subsidiariesBusinessLimit().add(woundUp.businessLimit()))
                .build();
    }

    /** (iii): the wound-up member's own, read by another, nil when its last year ends after the first receipt. */
    private boolean deemedNil(int i, int j) {
        return woundUp != null
                && woundUp.subsidiary() == j
                && i != j
                && members.get(j).taxYearStart().minusDays(1).isAfter(woundUp.firstReceived());
    }

    /** The others' total, those outside the case's with it; none where any is unknown. */
    private @Nullable BigDecimal others(
            int i, Function<Integer, @Nullable BigDecimal> figure, Function<Outside, @Nullable BigDecimal> theirs) {
        BigDecimal total = BigDecimal.ZERO;
        if (outside != null) {
            BigDecimal t = theirs.apply(outside);
            if (t == null) {
                return null;
            }
            total = t;
        }
        for (int j = 0; j < members.size(); j++) {
            if (j == i) {
                continue;
            }
            BigDecimal f = figure.apply(j);
            if (f == null) {
                return null;
            }
            total = total.add(f);
        }
        return total;
    }
}
