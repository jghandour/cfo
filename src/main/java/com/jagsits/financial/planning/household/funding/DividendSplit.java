package com.jagsits.financial.planning.household.funding;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.trust.TrustSlip;
import com.jagsits.financial.planning.trust.TrustSlipPart;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;

/**
 * A corporation's funding dividends of a year: by type, by person, and the other holders' parts.
 *
 * @param received       personId → what each received by type: of the types of the dividends they were paid (their
 *                       shares' part of each class's, their own where on none), each typed when paid
 * @param splitReceived  personId → the part of {@code received} received on dates when the person is not free of TOSI
 *                       (their split income, s. 120.4(1) "split income" (a)(i))
 * @param dividends      the taxpayers' dividends of the calendar year by type (their T5s'): its segments' added up
 * @param segments       the dividends of each of the corporation's taxation years the household's year holds days of,
 *                       in date order: one for a corporation whose years end December 31
 * @param receivedOnClasses what each taxpayer received of the dividends declared on each class each day, the
 *                       household's part of {@code received} by class (none where no class is shared: FundingClasses)
 * @param receipts       each taxpayer's dividends of each day by kind, on a class or on none, as typed when paid, in
 *                       the order the household's books keep them (s. 112(3)(a) counts them against a loss on the
 *                       shares)
 * @param splitThroughTrusts personId → the slip it's on → what the trusts holding some of those classes paid them of
 *                       their parts that's their split income (a dependant's always), as paid: the slip designates
 *                       it
 * @param throughTrustsWith a fill's trial top-up (splitWith): trustId → personId → slip part → what the trust would
 *                       pay on of its part of it as the person's income, by type (those paid are the year's flows), on
 *                       the slip it designates them on
 */
@Builder(toBuilder = true)
public record DividendSplit(
        @JsonUnwrapped Dividends dividends,
        @Planner Map<PersonId, Money> byPerson,
        @JsonIgnore Map<PersonId, Dividends> received,
        @JsonIgnore Map<PersonId, Dividends> splitReceived,
        @JsonIgnore List<Segment> segments,
        @JsonIgnore List<ReceivedOn> receivedOnClasses,
        @JsonIgnore List<DividendReceived> receipts,
        @JsonIgnore Map<PersonId, Map<TrustSlip, Dividends>> splitThroughTrusts,
        @JsonIgnore Map<TrustId, Map<PersonId, Map<TrustSlipPart, Dividends>>> throughTrustsWith,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "84(3)", name = "Redemption, etc.")
        Map<PersonId, Money> capitalReturned,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
        Map<PersonId, Money> shareGains)
        implements Deflatable<DividendSplit> {

    public static DividendSplitBuilder builder() {
        return new DividendSplitBuilder()
                .segments(List.of())
                .receivedOnClasses(List.of())
                .receipts(List.of())
                .splitThroughTrusts(Map.of())
                .splitReceived(Map.of())
                .throughTrustsWith(Map.of())
                .capitalReturned(Map.of())
                .shareGains(Map.of());
    }

    /**
     * The dividends of one of the corporation's taxation years, those of the household's year's days it holds: its own
     * pools typed them, and its own s. 185.1(2) election is made of them.
     *
     * @param taxYear       the corporation's taxation year
     * @param dividends     the taxpayers' dividends of its days by type, after its election
     * @param capitalByDate the capital dividends paid each day, each no more than the CDA then, as the year's flows book
     *                      them
     * @param typesByDate   the taxpayers' dividends of each day by type, as typed when paid and before the election:
     *                      the flows of each type are shared among the days by them
     * @param toOthers      what the other holders of the classes they were declared on were paid (FundingClass), each
     *                      day's part of the types of that day's dividends
     * @param elected       of the taxpayers' non-eligible dividends, those designated eligible and elected non-eligible
     *                      (ITA s. 185.1(2)): the designation all the same
     */
    @Builder(toBuilder = true)
    public record Segment(
            TaxYear taxYear,
            Dividends dividends,
            @Planner SortedMap<LocalDate, Money> capitalByDate,
            SortedMap<LocalDate, Dividends> typesByDate,
            List<ToHolder> toOthers,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "185.1(2)(b)",
                    name = "Election to treat excessive eligible dividend designation as an ordinary dividend")
            Money elected) {
        public Segment {
            requireNonNull(taxYear);
            requireNonNull(dividends);
            requireNonNull(elected);
            capitalByDate = Collections.unmodifiableSortedMap(new TreeMap<>(capitalByDate));
            typesByDate = Collections.unmodifiableSortedMap(new TreeMap<>(typesByDate));
            toOthers = List.copyOf(toOthers);
        }

        public static SegmentBuilder builder() {
            return new SegmentBuilder()
                    .capitalByDate(Collections.emptySortedMap())
                    .typesByDate(Collections.emptySortedMap())
                    .toOthers(List.of())
                    .elected(Money.ZERO);
        }
    }

    /**
     * A holder's part of a day's dividends declared on a class.
     *
     * @param elected of its non-eligible dividends, those designated eligible and elected non-eligible (s. 185.1(2))
     */
    @Builder(toBuilder = true)
    public record ToHolder(
            PartyId holderId,
            ShareClassId shareClassId,
            LocalDate date,
            Dividends dividends,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "185.1(2)(b)",
                    name = "Election to treat excessive eligible dividend designation as an ordinary dividend")
            Money elected) {
        public ToHolder {
            requireNonNull(holderId);
            requireNonNull(shareClassId);
            requireNonNull(date);
            requireNonNull(dividends);
            requireNonNull(elected);
        }

        public static ToHolderBuilder builder() {
            return new ToHolderBuilder().elected(Money.ZERO);
        }
    }

    /** A taxpayer's part of a day's dividends declared on a class. */
    @Builder(toBuilder = true)
    public record ReceivedOn(
            PersonId personId,
            ShareClassId shareClassId,
            LocalDate date,
            @Planner Money amount) {
        public ReceivedOn {
            requireNonNull(personId);
            requireNonNull(shareClassId);
            requireNonNull(date);
            requireNonNull(amount);
        }
    }

    public DividendSplit {
        requireNonNull(dividends);
        byPerson = byPerson.isEmpty() ? Map.of() : unmodifiableMap(new LinkedHashMap<>(byPerson));
        received = received.isEmpty() ? Map.of() : unmodifiableMap(new LinkedHashMap<>(received));
        splitReceived = splitReceived == null || splitReceived.isEmpty()
                ? Map.of()
                : unmodifiableMap(new LinkedHashMap<>(splitReceived));
        segments = List.copyOf(segments);
        receivedOnClasses = List.copyOf(receivedOnClasses);
        receipts = List.copyOf(receipts);
        if (splitThroughTrusts.isEmpty()) {
            splitThroughTrusts = Map.of();
        } else {
            var throughTrustsSplit =
                    LinkedHashMap.<PersonId, Map<TrustSlip, Dividends>>newLinkedHashMap(splitThroughTrusts.size());
            splitThroughTrusts.forEach((personId, bySlip) ->
                    throughTrustsSplit.put(personId, unmodifiableMap(new LinkedHashMap<>(bySlip))));
            splitThroughTrusts = unmodifiableMap(throughTrustsSplit);
        }
        if (throughTrustsWith.isEmpty()) {
            throughTrustsWith = Map.of();
        } else {
            var throughTrusts = LinkedHashMap.<TrustId, Map<PersonId, Map<TrustSlipPart, Dividends>>>newLinkedHashMap(
                    throughTrustsWith.size());
            throughTrustsWith.forEach((trustId, byRecipient) -> {
                var copy = LinkedHashMap.<PersonId, Map<TrustSlipPart, Dividends>>newLinkedHashMap(byRecipient.size());
                byRecipient.forEach(
                        (personId, bySlip) -> copy.put(personId, unmodifiableMap(new LinkedHashMap<>(bySlip))));
                throughTrusts.put(trustId, unmodifiableMap(copy));
            });
            throughTrustsWith = unmodifiableMap(throughTrusts);
        }
        capitalReturned = capitalReturned == null || capitalReturned.isEmpty()
                ? Map.of()
                : unmodifiableMap(new LinkedHashMap<>(capitalReturned));
        shareGains = shareGains == null || shareGains.isEmpty()
                ? Map.of()
                : unmodifiableMap(new LinkedHashMap<>(shareGains));
    }

    /** What the other holders were paid in the calendar year: its segments' parts, in date order. */
    @JsonIgnore
    public List<ToHolder> toOthers() {
        if (segments.isEmpty()) {
            return List.of();
        }
        if (segments.size() == 1) {
            return segments.getFirst().toOthers();
        }
        var all = new ArrayList<ToHolder>();
        segments.forEach(segment -> all.addAll(segment.toOthers()));
        return Collections.unmodifiableList(all);
    }

    @Override
    public DividendSplit deflate(Factor inflationFactor) {
        return DividendSplit.builder()
                .dividends(dividends.deflate(inflationFactor))
                .byPerson(Deflatable.deflateEach(byPerson, inflationFactor))
                .received(Deflatable.deflateEach(received, inflationFactor))
                .segments(segments.stream()
                        .map(segment -> Segment.builder()
                                .taxYear(segment.taxYear())
                                .dividends(segment.dividends().deflate(inflationFactor))
                                .capitalByDate(segment.capitalByDate())
                                .elected(segment.elected().deflate(inflationFactor))
                                .build())
                        .toList())
                .build();
    }
}
