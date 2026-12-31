package com.jagsits.financial.planning.projection.trust;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator;
import com.jagsits.financial.estate.EstateIncomeTaxRequest;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.trust.Rollout;
import com.jagsits.financial.planning.trust.Trust;
import com.jagsits.financial.planning.trust.TrustPayout;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * What a trust received on its shares of each of the plan's corporations, per share by the day, as s. 112(3.2) and
 * (3.3) count it against a loss on them (EstateIncomeTaxRequest.DividendsOnTheShares): the capital dividends it kept
 * (the plan's trusts keep every one, s. 83(2)) and its taxable dividends, kept or paid to people ((a)(ii)(A), (B)); and
 * each s. 104(4) day's whole gain on them per share, s. 75(2)'s part a contributor's among it ((3.3)(a)(iii)(B): "the
 * trust's capital gain from the disposition"). A part is shares with one history: those the trust holds from its
 * creation and a freeze's new shares it subscribes for, each from its acquisition, until a s. 104(4) day, which makes
 * every share then held one part reacquired at its end, counting what's received after it.
 *
 * <p>A dividend of the payer's on a day is shared over all the trust's shares of it held that day (a convention,
 * docs/model/trusts.md: exact where it holds one class; the T3 takes its shares of a corporation as one property, one
 * cost amount and one value). What it received before the plan's first year, and the gain on them at a s. 104(4) day
 * before it, are its opening's (Trust.Opening.dividendsOnTheShares), on each share it holds of the corporation at the
 * plan's start.
 */
@RequiredArgsConstructor
final class TrustShareReceipts {

    /** Where a part's shares came from. */
    private enum Source {
        /** Its holdings of the corporation, from its creation. */
        HOLDINGS,
        /** A freeze's new shares it subscribed for, from the freeze. */
        NEW_SHARES
    }

    /** Shares of one history, and what it received on each of them. */
    private static final class Part {

        private final Set<Source> sources;
        /**
         * The s. 104(4) day in the plan it was reacquired at the end of; none, held since its acquisition or, with a
         * gain, since a day before the plan.
         */
        private final @Nullable LocalDate after;
        /** Its capital gain on each of them that day, nil where it gave a loss. */
        private final @Nullable UnitPrice gainPerShare;
        /** What it received on each before the open year, since its acquisition or the day. */
        private BigDecimal capitalBefore = BigDecimal.ZERO;

        private BigDecimal taxableBefore = BigDecimal.ZERO;
        private BigDecimal designatedBefore = BigDecimal.ZERO;
        private BigDecimal lifeInsuranceBefore = BigDecimal.ZERO;
        /** What it received on each in the open year, by the day. */
        private final List<EstateIncomeTaxRequest.Received> inYear = new ArrayList<>();

        private Part(Set<Source> sources, @Nullable LocalDate after, @Nullable UnitPrice gainPerShare) {
            this.sources = Set.copyOf(sources);
            this.after = after;
            this.gainPerShare = gainPerShare;
        }

        private void add(EstateIncomeTaxRequest.Received r) {
            capitalBefore = capitalBefore.add(r.getCapitalDividendsPerShare().value());
            taxableBefore = taxableBefore.add(r.getTaxableDividendsPerShare().value());
            designatedBefore = designatedBefore.add(
                    r.getDesignatedToCorporationsPartnershipsOrTrustsPerShare().value());
            lifeInsuranceBefore = lifeInsuranceBefore.add(
                    r.getLifeInsuranceCapitalDividendsDesignatedPerShare().value());
        }

        private boolean receivedBefore() {
            return capitalBefore.signum() > 0
                    || taxableBefore.signum() > 0
                    || designatedBefore.signum() > 0
                    || lifeInsuranceBefore.signum() > 0;
        }
    }

    private final Trust trust;
    private final DatedPlan plan;
    private final Shareholders shareholders;
    /** Each corporation's parts, in the order they began. */
    private final Map<CorporationId, List<Part>> parts = new HashMap<>();

    private @Nullable Year open;

    /**
     * Opens the year: what the year before received carried (those after a s. 104(4) day that year alone), a part
     * begun for shares first held in it, and the year's receipts shared over the shares held on their days: of its
     * taxable dividends, those designated to a corporation under s. 104(19) apart ((3.2)(b)(i), (3.3)(b)), being deemed
     * "for the purposes of ... section 112 ... not to have been received by the trust", the rest kept or paid to people
     * or not designated ((a)(ii)(A), (B)).
     *
     * @param payouts the year's payouts, a corporate beneficiary's designated part among them
     */
    void open(Year year, List<TrustReceipt> received, List<TrustPayout> payouts) {
        for (var list : parts.values()) {
            for (var part : list) {
                for (var r : part.inYear) {
                    if (part.after == null || r.getDate().isAfter(part.after)) {
                        part.add(r);
                    }
                }
                part.inYear.clear();
            }
        }
        boolean first = open == null;
        open = year;
        for (var corporation : plan.request().getCorporations()) {
            var list = parts.computeIfAbsent(corporation.getId(), _ -> new ArrayList<>());
            for (var source : Source.values()) {
                boolean begun = list.stream().anyMatch(p -> p.sources.contains(source));
                if (!begun && foundBy(corporation, source, year).signum() > 0) {
                    list.add(first ? opening(corporation, source) : new Part(EnumSet.of(source), null, null));
                }
            }
        }
        var byDay = new TreeMap<LocalDate, Map<CorporationId, Money[]>>();
        for (var r : received) {
            var amounts = amounts(byDay, r.payerId(), r.date());
            int i = r.type() == DividendType.CAPITAL ? 0 : 1;
            amounts[i] = amounts[i].plus(r.amount());
        }
        for (var p : payouts) {
            if (p.toCorporation() && p.beneficiarys() && !p.notDesignated()) {
                var amounts = amounts(byDay, p.payerId(), p.date());
                amounts[1] = amounts[1].minus(p.income());
                amounts[2] = amounts[2].plus(p.income());
            }
        }
        byDay.forEach((day, byPayer) -> byPayer.forEach((payer, amounts) -> {
            var corporation = plan.request().getCorporation(payer);
            var held = new HashMap<Part, BigDecimal>();
            BigDecimal all = BigDecimal.ZERO;
            for (var part : parts.getOrDefault(payer, List.of())) {
                BigDecimal shares = held(corporation, part.sources, day, shareholders);
                if (shares.signum() > 0) {
                    held.put(part, shares);
                    all = all.add(shares);
                }
            }
            if (all.signum() == 0) {
                return;
            }
            var receipt = EstateIncomeTaxRequest.Received.builder()
                    .date(day)
                    .capitalDividendsPerShare(UnitPrice.per(amounts[0], all))
                    .taxableDividendsPerShare(UnitPrice.per(amounts[1], all))
                    .designatedToCorporationsPartnershipsOrTrustsPerShare(UnitPrice.per(amounts[2], all))
                    .build();
            held.keySet().forEach(part -> part.inYear.add(receipt));
        }));
    }

    /**
     * The day's capital, taxable and designated amounts of the payer's dividends: a closing's pay-up, booked after its
     * closing day, was received on the shares its winding-up cancelled.
     */
    private Money[] amounts(Map<LocalDate, Map<CorporationId, Money[]>> byDay, CorporationId payerId, LocalDate date) {
        LocalDate day = plan.events()
                .findClosing(payerId)
                .filter(closing -> closing.isBefore(date))
                .orElse(date);
        return byDay.computeIfAbsent(day, _ -> new HashMap<>())
                .computeIfAbsent(payerId, _ -> new Money[] {Money.ZERO, Money.ZERO, Money.ZERO});
    }

    /**
     * The open year's parts of the trust's shares of the corporation, as the year finds them (before its rollout), each
     * with what it received: none where nothing was received on any.
     */
    List<EstateIncomeTaxRequest.DividendsOnTheShares> dividendsOnTheShares(CorporationId id) {
        Year year = requireNonNull(open);
        var corporation = plan.request().getCorporation(id);
        var result = new ArrayList<EstateIncomeTaxRequest.DividendsOnTheShares>();
        boolean any = false;
        for (var part : parts.getOrDefault(id, List.of())) {
            BigDecimal shares = BigDecimal.ZERO;
            for (var source : part.sources) {
                shares = shares.add(foundBy(corporation, source, year));
            }
            if (shares.signum() == 0) {
                continue;
            }
            var received = new ArrayList<EstateIncomeTaxRequest.Received>();
            if (part.receivedBefore()) {
                LocalDate start = plan.timeline().startDate();
                received.add(EstateIncomeTaxRequest.Received.builder()
                        .date(year.equals(Year.from(start)) ? start.minusDays(1) : Years.lastDay(year.minusYears(1)))
                        .capitalDividendsPerShare(UnitPrice.of(part.capitalBefore))
                        .taxableDividendsPerShare(UnitPrice.of(part.taxableBefore))
                        .designatedToCorporationsPartnershipsOrTrustsPerShare(UnitPrice.of(part.designatedBefore))
                        .lifeInsuranceCapitalDividendsDesignatedPerShare(UnitPrice.of(part.lifeInsuranceBefore))
                        .build());
            }
            received.addAll(part.inYear);
            any |= !received.isEmpty();
            // Reacquired at an earlier year's s. 104(4) day, the plan's or one before it (its opening's).
            boolean earlierDay = part.after == null || Year.from(part.after).isBefore(year);
            result.add(EstateIncomeTaxRequest.DividendsOnTheShares.builder()
                    .shares(shares)
                    .deemedDispositionGainPerShare(earlierDay ? part.gainPerShare : null)
                    .received(received)
                    .build());
        }
        return any ? result : List.of();
    }

    /**
     * The year's s. 104(4) day as its T3 answered it: every share then held one part, reacquired at the day's end, with
     * the day's whole gain on the holding per share (nil where it gave a loss) and the open year's receipts after it.
     */
    void deemed(LocalDate day, EstateIncomeTaxCalculator.DeemedDisposition deemed) {
        for (var property : deemed.properties()) {
            var id = CorporationId.of(property.name());
            var list = parts.get(id);
            if (list == null) {
                continue;
            }
            var corporation = plan.request().getCorporation(id);
            var sources = EnumSet.noneOf(Source.class);
            BigDecimal shares = BigDecimal.ZERO;
            for (var part : list) {
                BigDecimal held = held(corporation, part.sources, day, shareholders);
                if (held.signum() > 0) {
                    sources.addAll(part.sources);
                    shares = shares.add(held);
                }
            }
            if (shares.signum() == 0) {
                continue;
            }
            // A loss is reduced, never past nil: the day's gain is what the T3 gives where it's one.
            var reacquired =
                    new Part(sources, day, UnitPrice.per(property.gain().atLeastZero(), shares));
            // Every share held after the day received the same on each day.
            list.stream()
                    .filter(p -> sources.containsAll(p.sources))
                    .findFirst()
                    .ifPresent(p -> p.inYear.stream()
                            .filter(r -> r.getDate().isAfter(day))
                            .forEach(reacquired.inYear::add));
            list.removeIf(p -> sources.containsAll(p.sources));
            list.add(reacquired);
        }
    }

    /**
     * A part begun at the plan's start, of shares the trust held before it: what its opening gives it received on each,
     * and the gain on each at a s. 104(4) day before the plan, nil where the trust passed one and none is given.
     */
    private Part opening(Corporation corporation, Source source) {
        LocalDate start = plan.timeline().startDate();
        var given = acquired(corporation, source, start).isBefore(start)
                ? trust.getOpening().getDividendsOnTheShares().stream()
                        .filter(d -> d.getCorporationId().equals(corporation.getId()))
                        .findFirst()
                : Optional.<Trust.DividendsOnTheShares>empty();
        // Acquired because of s. 104(4): held at the end of the last day before the plan (a freeze's new shares
        // subscribed for after it weren't).
        boolean reacquired = trust.findLastDeemedDispositionDayBefore(Year.from(start))
                .filter(day -> !acquired(corporation, source, start).isAfter(day))
                .isPresent();
        @Nullable
        UnitPrice gain = reacquired
                ? given.flatMap(Trust.DividendsOnTheShares::findDeemedDispositionGainPerShare)
                        .orElse(UnitPrice.ZERO)
                : null;
        var part = new Part(EnumSet.of(source), null, gain);
        given.ifPresent(d -> part.add(EstateIncomeTaxRequest.Received.builder()
                .date(start.minusDays(1))
                .capitalDividendsPerShare(d.getCapitalDividendsPerShare())
                .taxableDividendsPerShare(d.getTaxableDividendsPerShare())
                .designatedToCorporationsPartnershipsOrTrustsPerShare(
                        d.getDesignatedToCorporationsPartnershipsOrTrustsPerShare())
                .lifeInsuranceCapitalDividendsDesignatedPerShare(d.getLifeInsuranceCapitalDividendsDesignatedPerShare())
                .build()));
        return part;
    }

    /** The day the trust acquired the shares from the source; {@code otherwise} where it has none. */
    private LocalDate acquired(Corporation corporation, Source source, LocalDate otherwise) {
        return switch (source) {
            case HOLDINGS -> trust.getCreated();
            case NEW_SHARES ->
                corporation.findFreeze().map(f -> f.getYear().atDay(1)).orElse(otherwise);
        };
    }

    /** Whether the trust holds shares of the corporation on the day. */
    boolean holds(Corporation corporation, LocalDate day) {
        return held(corporation, EnumSet.allOf(Source.class), day, shareholders).signum() > 0;
    }

    /** The trust's shares of the corporation from the source as the year finds them, before its rollout. */
    private BigDecimal foundBy(Corporation corporation, Source source, Year year) {
        LocalDate first = year.atDay(1);
        LocalDate acquired = acquired(corporation, source, first);
        LocalDate day = acquired.isAfter(first) ? acquired : first;
        if (Year.from(day).isAfter(year)) {
            return BigDecimal.ZERO;
        }
        boolean rolledOutInYear = trust.findRollout()
                .map(Rollout::getDate)
                .filter(d -> Year.from(d).equals(year))
                .isPresent();
        return held(
                corporation,
                EnumSet.of(source),
                day,
                rolledOutInYear ? shareholders.before(trust.getId()) : shareholders);
    }

    /** The trust's shares of the corporation from these sources on the day: none once it's closed. */
    private BigDecimal held(Corporation corporation, Set<Source> sources, LocalDate day, Shareholders holders) {
        if (holders.closedBefore(corporation.getId(), day)) {
            return BigDecimal.ZERO;
        }
        BigDecimal shares = BigDecimal.ZERO;
        if (sources.contains(Source.HOLDINGS)) {
            for (var holder : holders.on(corporation, day)) {
                if (holder.getHolderId().equals(trust.getId())) {
                    for (var holding : holder.getHoldings()) {
                        shares = shares.add(holding.getShares());
                    }
                }
            }
        }
        var freeze = corporation.findFreeze();
        if (sources.contains(Source.NEW_SHARES)
                && freeze.isPresent()
                && !day.isBefore(freeze.get().getYear().atDay(1))) {
            var mine = holders.newShares(corporation, day).get(trust.getId());
            if (mine != null) {
                shares = shares.add(mine.getShares());
            }
        }
        return shares;
    }
}
