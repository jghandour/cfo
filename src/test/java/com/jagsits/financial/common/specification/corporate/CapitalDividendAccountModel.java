package com.jagsits.financial.common.specification.corporate;

import static com.jagsits.financial.common.specification.corporate.Amounts.nil;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Builder;

/**
 * A private corporation's capital dividend account through a taxation year, and Part III on capital dividends over it,
 * worked from the law independently of the engine: ITA s. 83(2), s. 89(1) "capital dividend account" (a), (b) and (d),
 * and s. 184(2) and (3), as stored in src/test/resources/law (ita-2026-11-29) and src/test/resources/forms (Schedule
 * 89's 26 edition).
 *
 * <p>Taken from the T2's other parts (group (1)): each disposition's capital gain or loss and its taxable or allowable
 * part (Schedule 6).
 *
 * <p>Facts the case can't express, so the model assumes them: that no gain or loss accrued while the property was a
 * public or non-resident-controlled corporation's ((a)(i)(C), (a)(ii)(C)); none of (a)(i.1), (c) to (c.2), (e) to (h)
 * (trusts' distributions, eligible capital property before 2017, the 1985 life insurance account, foreign affiliates);
 * no disposition under s. 40(3.1)(a), (3.12) or (12) or by a gift other than a gift of qualifying securities
 * described in s. 38(a.1); that every policy's proceeds are of a policy other
 * than an LIA policy and every death after March 21, 2016 with no s. 148(7) disposition or 10/8 policy before it
 * ((d)(iv) to (vi)); that s. 83(2.1) reaches no dividend received or paid; that every capital dividend paid was
 * elected on in time under s. 83(2), and, where s. 184(3) is elected, that the shareholders concur (s. 184(4)) and no
 * part of the excess is identified under its paragraph (b).
 */
public final class CapitalDividendAccountModel {

    /** 3/5: s. 184(2). */
    private static final BigDecimal PART_III_RATE =
            CorporateReferenceData.federal().partIIITaxRate();

    private CapitalDividendAccountModel() {}

    /**
     * The account's components from the start of the period (s. 89(1) "capital dividend account" (a)) to a moment:
     * Schedule 89's Part 2B column totals. The net gains (column 2) and the insurance (column 4, proceeds less the
     * adjusted cost basis) are signed; each is nil at least only in the account's total (7A, 7C).
     */
    @Builder(toBuilder = true)
    public record Components(
            BigDecimal netGains,
            BigDecimal capitalDividendsReceived,
            BigDecimal netInsuranceProceeds,
            BigDecimal capitalDividendsPaid) {
        public Components {
            requireNonNull(netGains);
            requireNonNull(capitalDividendsReceived);
            requireNonNull(netInsuranceProceeds);
            requireNonNull(capitalDividendsPaid);
        }

        public static final Components NONE = Components.builder()
                .netGains(BigDecimal.ZERO)
                .capitalDividendsReceived(BigDecimal.ZERO)
                .netInsuranceProceeds(BigDecimal.ZERO)
                .capitalDividendsPaid(BigDecimal.ZERO)
                .build();

        /**
         * The gains part (a) as Schedule 89 writes it: a cent line, half up from the exact sum (A0, A12), which the
         * account adds up.
         */
        public BigDecimal writtenNetGains() {
            return Amounts.atTheCent(netGains);
        }

        /**
         * The account, the sum of its written parts (A0, A12): (a) and (d) are each "the amount, if any," of their
         * totals; the account too.
         */
        public BigDecimal balance() {
            return nil(nil(writtenNetGains())
                    .add(capitalDividendsReceived)
                    .add(nil(netInsuranceProceeds))
                    .subtract(capitalDividendsPaid));
        }

        /**
         * The account as written (A0): at the cent, half up, as T2054 line 110 and the response give it; what a capital
         * dividend is measured against (s. 83(2)(a), s. 184(2)).
         */
        public BigDecimal written() {
            return Amounts.atTheCent(balance());
        }
    }

    /**
     * What happens in the year, each on its day; a day's gains, capital dividends received and insurance proceeds before
     * its capital dividends paid (days, not hours: what the day added is in the account immediately before the day's
     * dividends became payable, s. 83(2)(a), s. 89(1) "capital dividend account" (a), (b), (d)), each kind in the order
     * given.
     */
    public sealed interface Event {
        LocalDate date();

        Components after(Components before);
    }

    /** A capital gain (or, negative, a loss) and its taxable (or allowable) part: (a)(i), (a)(ii). */
    @Builder(toBuilder = true)
    public record Disposition(LocalDate date, BigDecimal gain, BigDecimal taxablePart) implements Event {
        public Disposition {
            requireNonNull(date);
            requireNonNull(gain);
            requireNonNull(taxablePart);
        }

        @Override
        public Components after(Components before) {
            return before.toBuilder()
                    .netGains(before.netGains().add(gain.subtract(taxablePart)))
                    .build();
        }
    }

    /**
     * A capital gain on the donation to a qualified donee of qualifying securities (s. 38(a.1), s. 89(1) "capital
     * dividend account" (a)(i)):
     * taxable capital gain nil, so the full gain enters (a)(i). When {@code dated}, emitted as a request {@code CdaDay};
     * otherwise left for the return's year-end balance.
     */
    @Builder(toBuilder = true)
    public record GiftedDisposition(LocalDate date, BigDecimal gain, boolean dated) implements Event {
        public GiftedDisposition {
            requireNonNull(date);
            requireNonNull(gain);
        }

        @Override
        public Components after(Components before) {
            return before.toBuilder().netGains(before.netGains().add(gain)).build();
        }
    }

    /** (b): a dividend received that s. 83(2) kept out of income. */
    @Builder(toBuilder = true)
    public record CapitalDividendReceived(LocalDate date, BigDecimal amount) implements Event {
        public CapitalDividendReceived {
            requireNonNull(date);
            requireNonNull(amount);
        }

        @Override
        public Components after(Components before) {
            return before.toBuilder()
                    .capitalDividendsReceived(before.capitalDividendsReceived().add(amount))
                    .build();
        }
    }

    /** (d): a life insurance policy's proceeds on a death, less its adjusted cost basis immediately before the death. */
    @Builder(toBuilder = true)
    public record InsuranceProceeds(LocalDate date, BigDecimal proceeds, BigDecimal adjustedCostBasis)
            implements Event {
        public InsuranceProceeds {
            requireNonNull(date);
            requireNonNull(proceeds);
            requireNonNull(adjustedCostBasis);
        }

        @Override
        public Components after(Components before) {
            return before.toBuilder()
                    .netInsuranceProceeds(
                            before.netInsuranceProceeds().add(proceeds).subtract(adjustedCostBasis))
                    .build();
        }
    }

    /**
     * Schedule 89 Part 2A's row: a subsidiary wound up into the corporation under s. 88(1), its account's components
     * the corporation's from the day it receives the subsidiary's property, deemed the same corporation as it (s.
     * 87(2)(z.1), read by s. 88(1)(e.2)), each (a) and (d) netted with the corporation's own; not before, when the
     * subsidiary hadn't yet been wound up into it.
     */
    public record FromWoundUpSubsidiary(LocalDate date, Components components) implements Event {
        public FromWoundUpSubsidiary {
            requireNonNull(date);
            requireNonNull(components);
        }

        @Override
        public Components after(Components before) {
            return before.toBuilder()
                    .netGains(before.netGains().add(components.writtenNetGains()))
                    .capitalDividendsReceived(
                            before.capitalDividendsReceived().add(components.capitalDividendsReceived()))
                    .netInsuranceProceeds(before.netInsuranceProceeds().add(components.netInsuranceProceeds()))
                    .capitalDividendsPaid(before.capitalDividendsPaid().add(components.capitalDividendsPaid()))
                    .build();
        }
    }

    /**
     * A dividend elected on under s. 83(2), becoming payable that day.
     *
     * @param separateDividend s. 184(3) elected: the excess is a separate taxable dividend instead of bearing Part III
     */
    @Builder(toBuilder = true)
    public record CapitalDividendPaid(LocalDate date, BigDecimal amount, boolean separateDividend) implements Event {
        public CapitalDividendPaid {
            requireNonNull(date);
            requireNonNull(amount);
        }

        /**
         * s. 83(2)(a): a capital dividend "to the extent of" the account immediately before; what the account loses is
         * that capital dividend, so the account never goes below nil by a dividend.
         */
        public BigDecimal capitalPart(Components before) {
            return amount.min(before.written());
        }

        @Override
        public Components after(Components before) {
            return before.toBuilder()
                    .capitalDividendsPaid(before.capitalDividendsPaid().add(capitalPart(before)))
                    .build();
        }
    }

    /**
     * The account's facts in {@link CorporateTaxCase}: Schedule 89's totals at the year's start and the year's events
     * by day, whose gains and capital dividends received are the same as the frame's {@code statements.capitalGains}
     * and {@code dividendsReceived}, dated.
     */
    @Builder(toBuilder = true)
    public record Case(Components opening, List<Event> events) {
        public Case {
            requireNonNull(opening);
            events = List.copyOf(events);
        }

        public static CaseBuilder builder() {
            return new CaseBuilder().opening(Components.NONE).events(List.of());
        }
    }

    /**
     * Schedule 89's balance at the year's end as line 430 writes it, in dollars; the account itself ({@code closing}),
     * which s. 83(2) and s. 184(2) measure a dividend against, the law's amount. Part III is on no T2 line (its own return, with Form T2054's
     * election), so the comparison reads it by the response's name once the adapter maps it.
     *
     * @param capitalDividendsPayable line 160 over Part 2B's rows: each day's capital dividends paid (or payable), as
     *                              declared, written in dollars
     * @param declared              T2054 line 100 over the year's elections: the capital dividends as declared, at the cent
     * @param accountsBefore        T2054 line 110 over the year's elections: each dividend's account immediately before
     *                              it becomes payable, written at the cent ({@link Components#written}), added up
     * @param partIIITax            line 375 over the year's elections: 3/5 of each 2A at the cent
     * @param excess                s. 184(2): each dividend's excess over the account, in the order paid
     * @param separateTaxableDividends s. 184(3)(c): taxable dividends (not designated eligible) paid, for Schedule 3's
     *                              line 470
     */
    @Form("SCHEDULE_89")
    @Builder(toBuilder = true)
    public record Lines(
            Components closing,
            @Line("160") BigDecimal capitalDividendsPayable,
            BigDecimal declared,
            @Line("430") BigDecimal balance,
            BigDecimal capitalDividends,
            BigDecimal accountsBefore,
            List<BigDecimal> excess,
            BigDecimal partIIITax,
            BigDecimal separateTaxableDividends) {
        public Lines {
            excess = List.copyOf(excess);
        }
    }

    public static Lines of(Case c) {
        Components account = c.opening();
        BigDecimal capitalDividends = BigDecimal.ZERO;
        BigDecimal partIIITax = BigDecimal.ZERO;
        BigDecimal separate = BigDecimal.ZERO;
        var payableByDay = new java.util.TreeMap<java.time.LocalDate, BigDecimal>();
        BigDecimal accountsBefore = BigDecimal.ZERO;
        List<BigDecimal> excess = new ArrayList<>();
        for (Event event : inOrder(c.events())) {
            switch (event) {
                case CapitalDividendPaid paid -> {
                    BigDecimal capital = paid.capitalPart(account);
                    BigDecimal over = paid.amount().subtract(capital);
                    payableByDay.merge(paid.date(), paid.amount(), BigDecimal::add);
                    accountsBefore = accountsBefore.add(account.written());
                    capitalDividends = capitalDividends.add(capital);
                    excess.add(over);
                    if (paid.separateDividend()) {
                        separate = separate.add(over);
                    } else {
                        // Line 375: 3/5 of 2A, line 100 less line 110 as written, at the cent.
                        partIIITax = partIIITax.add(Amounts.atTheCent(PART_III_RATE.multiply(over)));
                    }
                }
                case Disposition _,
                        GiftedDisposition _,
                        CapitalDividendReceived _,
                        InsuranceProceeds _,
                        FromWoundUpSubsidiary _ -> {}
            }
            account = event.after(account);
        }
        // Part 2B: a row for each day capital dividends became payable, column 8 written in dollars.
        BigDecimal payable =
                Amounts.sum(payableByDay.values().stream().map(Amounts::line).toList());
        return Lines.builder()
                .closing(account)
                .capitalDividendsPayable(payable)
                .declared(Amounts.sum(payableByDay.values()))
                .balance(Amounts.line(account.balance()))
                .capitalDividends(capitalDividends)
                .accountsBefore(accountsBefore)
                .excess(excess)
                .partIIITax(partIIITax)
                .separateTaxableDividends(separate)
                .build();
    }

    /** The account at a moment counts what happened "immediately before" it: a day's additions before its dividends. */
    private static List<Event> inOrder(List<Event> events) {
        return events.stream()
                .sorted(comparing(Event::date).thenComparing(e -> e instanceof CapitalDividendPaid))
                .toList();
    }
}
