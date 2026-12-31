package com.jagsits.financial.capital;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest.Property;
import com.jagsits.financial.capital.CapitalPropertyResponse.Disposition;
import com.jagsits.financial.capital.CapitalPropertyResponse.Schedule3;
import com.jagsits.financial.capital.CapitalPropertyResponse.Schedule6;
import com.jagsits.financial.capital.CapitalPropertyResponse.SuspendedLoss;
import com.jagsits.financial.capital.CapitalPropertyResponse.T3Schedule1;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;

/**
 * Each owner's year on its form, each disposition in its property's section: T1 Schedule 3's Part 3 (shares and
 * units, bonds), T2 Schedule 6's parts (shares in Part 1, bonds in Part 3, units of a mutual fund trust among other
 * properties in Part 4), T3 Schedule 1's lines (shares and units on line 3, bonds on line 4); a suspended loss realized
 * in its property's part (s. 40(3.4)(b): a loss from a disposition of the property). Schedules 3 and 1 are in cents, as
 * each disposition is; Schedule 6 in dollars, each row's gain or loss written so and each part's line their sum, the
 * year's gains and losses at the cent beside them.
 */
final class Schedules {

    private static final Money DOLLAR = Money.of(1);

    private Schedules() {}

    @Builder(toBuilder = true)
    private record OwnerYear(PartyId owner, Year year) {
        OwnerYear {
            requireNonNull(owner);
            requireNonNull(year);
        }
    }

    /** A trust's taxation year, by its last day (s. 104(13.4)(a) may end one before December 31). */
    @Builder(toBuilder = true)
    private record TrustYear(TrustId trust, LocalDate taxYearEnd) {
        TrustYear {
            requireNonNull(trust);
            requireNonNull(taxYearEnd);
        }
    }

    static List<Schedule3> schedule3(List<Disposition> dispositions, Set<PartyId> people) {
        var years = new LinkedHashMap<OwnerYear, Schedule3>();
        for (var d : dispositions) {
            if (!people.contains(d.ownerId())) {
                continue;
            }
            PersonId person = d.ownerId().findPerson().orElseThrow();
            Year year = Year.from(d.date());
            boolean bond = d.type() == Property.Type.BOND;
            var line = Schedule3.builder()
                    .personId(person)
                    .year(year)
                    .sharesProceeds(bond ? Money.ZERO : d.proceeds())
                    .sharesGainOrLoss(bond ? Money.ZERO : d.gainOrLoss())
                    .bondsProceeds(bond ? d.proceeds() : Money.ZERO)
                    .bondsGainOrLoss(bond ? d.gainOrLoss() : Money.ZERO)
                    .build();
            years.merge(
                    OwnerYear.builder().owner(person).year(year).build(),
                    line,
                    (a, b) -> a.toBuilder()
                            .sharesProceeds(a.sharesProceeds().plus(b.sharesProceeds()))
                            .sharesGainOrLoss(a.sharesGainOrLoss().plus(b.sharesGainOrLoss()))
                            .bondsProceeds(a.bondsProceeds().plus(b.bondsProceeds()))
                            .bondsGainOrLoss(a.bondsGainOrLoss().plus(b.bondsGainOrLoss()))
                            .build());
        }
        return List.copyOf(years.values());
    }

    @Builder
    private record CorporationYear(CorporationId corporation, LocalDate taxYearEnd) {}

    static List<Schedule6> schedule6(
            List<Disposition> dispositions, List<SuspendedLoss> losses, CapitalPropertyRequest request) {
        var years = new LinkedHashMap<CorporationYear, Schedule6>();
        var adjustments = new LinkedHashMap<CorporationYear, Money>();
        for (var d : dispositions) {
            d.ownerId().findCorporation().ifPresent(corporation -> {
                LocalDate taxYearEnd = request.taxYearEndOf(corporation, d.date());
                var key = CorporationYear.builder()
                        .corporation(corporation)
                        .taxYearEnd(taxYearEnd)
                        .build();
                // Schedule 6 Part 1 column 8 (line 150) is each row's gain or loss before s. 112(3), rounded to the
                // dollar; line 160 is the year's total s. 112(3) adjustment in dollars; line A is column 8 + line 160.
                // When a share loss is both reduced by s. 112(3) and suspended (wholly or partly) by s. 40(3.4),
                // d.gainOrLoss() holds only the non-suspended loss (nil when wholly suspended), so column 8 holds
                // d.gainOrLoss() - lessDividendsReceived and line 160 adds +lessDividendsReceived back, netting line A
                // to d.gainOrLoss() (nil when wholly suspended).
                Money column8 = d.type() == Property.Type.SHARE
                        ? d.gainOrLoss().minus(d.lessDividendsReceived())
                        : d.gainOrLoss();
                add(years, key, d.type(), Money.ZERO, d.gainOrLoss(), column8);
                if (d.type() == Property.Type.SHARE && d.lessDividendsReceived().isPositive()) {
                    adjustments.merge(key, d.lessDividendsReceived(), Money::plus);
                }
            });
        }
        for (var loss : losses) {
            Property.Type type = loss.type();
            for (var realized : loss.realizations()) {
                var corporation = realized.transferorId().findCorporation();
                if (corporation.isEmpty()) {
                    continue;
                }
                Money realizedGainOrLoss = realized.loss().negate();
                var key = CorporationYear.builder()
                        .corporation(corporation.get())
                        .taxYearEnd(request.taxYearEndOf(corporation.get(), realized.date()))
                        .build();
                add(years, key, type, realized.loss(), realizedGainOrLoss, realizedGainOrLoss);
            }
        }
        adjustments.forEach((key, totalAdjustment) -> {
            var existing = years.get(key);
            if (existing != null) {
                Money line160 = inDollars(totalAdjustment);
                years.put(
                        key,
                        existing.toBuilder()
                                .section112Adjustment(line160)
                                .sharesGainOrLoss(existing.sharesGainOrLoss().plus(line160))
                                .build());
            }
        });
        return List.copyOf(years.values());
    }

    /**
     * Each trust's taxation year of {@code dispositions}, those its T3 Schedule 1 reports: not the s. 104(4) day's,
     * whose deemed disposition is Form T1055's (T3 Schedule 1: "If the trust is reporting a deemed disposition, first
     * complete Form T1055"). A lifetime beneficiary's death ends the year at the end of its day, a new one beginning
     * immediately after (s. 104(13.4)(a)): each its own Schedule 1.
     */
    static List<T3Schedule1> t3Schedule1(
            List<Disposition> dispositions, List<SuspendedLoss> losses, CapitalPropertyRequest request) {
        var years = new LinkedHashMap<TrustYear, T3Schedule1>();
        for (var d : dispositions) {
            d.ownerId()
                    .findTrust()
                    .ifPresent(trust -> add(
                            years,
                            TrustYear.builder()
                                    .trust(trust)
                                    .taxYearEnd(request.taxYearEndOf(trust, d.date()))
                                    .build(),
                            d.type(),
                            d.proceeds(),
                            Money.ZERO,
                            d.gainOrLoss()));
        }
        for (var loss : losses) {
            Property.Type type = loss.type();
            for (var realized : loss.realizations()) {
                realized.transferorId()
                        .findTrust()
                        .ifPresent(trust -> add(
                                years,
                                TrustYear.builder()
                                        .trust(trust)
                                        .taxYearEnd(request.taxYearEndOf(trust, realized.date()))
                                        .build(),
                                type,
                                Money.ZERO,
                                realized.loss(),
                                realized.loss().negate()));
            }
        }
        return List.copyOf(years.values());
    }

    private static void add(
            Map<TrustYear, T3Schedule1> years,
            TrustYear key,
            Property.Type type,
            Money proceeds,
            Money realized,
            Money gainOrLoss) {
        boolean bond = type == Property.Type.BOND;
        var line = T3Schedule1.builder()
                .trustId(key.trust())
                .year(Year.from(key.taxYearEnd()))
                .taxYearEnd(key.taxYearEnd())
                .suspendedLossesRealized(realized)
                .sharesProceeds(bond ? Money.ZERO : proceeds)
                .sharesGainOrLoss(bond ? Money.ZERO : gainOrLoss)
                .bondsProceeds(bond ? proceeds : Money.ZERO)
                .bondsGainOrLoss(bond ? gainOrLoss : Money.ZERO)
                .build();
        years.merge(
                key,
                line,
                (a, b) -> a.toBuilder()
                        .suspendedLossesRealized(a.suspendedLossesRealized().plus(b.suspendedLossesRealized()))
                        .sharesProceeds(a.sharesProceeds().plus(b.sharesProceeds()))
                        .sharesGainOrLoss(a.sharesGainOrLoss().plus(b.sharesGainOrLoss()))
                        .bondsProceeds(a.bondsProceeds().plus(b.bondsProceeds()))
                        .bondsGainOrLoss(a.bondsGainOrLoss().plus(b.bondsGainOrLoss()))
                        .build());
    }

    /** A row's gain or loss (line 150) as Schedule 6 has it written: the nearest dollar, half up (Precision). */
    private static Money inDollars(Money amount) {
        return amount.roundedTo(DOLLAR, RoundingMode.HALF_UP);
    }

    /** A row of the corporation's taxation year: its gain or loss at the cent, and in dollars on its part's line. */
    private static void add(
            Map<CorporationYear, Schedule6> years,
            CorporationYear key,
            Property.Type type,
            Money realized,
            Money gainOrLoss,
            Money partRow) {
        Money written = inDollars(partRow);
        var line = Schedule6.builder()
                .corporationId(key.corporation())
                .year(Year.from(key.taxYearEnd()))
                .taxYearEnd(key.taxYearEnd())
                .suspendedLossesRealized(realized)
                .capitalGainsOrLosses(gainOrLoss)
                .section112Adjustment(Money.ZERO)
                .sharesGainOrLoss(type == Property.Type.SHARE ? written : Money.ZERO)
                .bondsGainOrLoss(type == Property.Type.BOND ? written : Money.ZERO)
                .otherGainOrLoss(type == Property.Type.MUTUAL_FUND_UNIT ? written : Money.ZERO)
                .build();
        years.merge(
                key,
                line,
                (a, b) -> a.toBuilder()
                        .suspendedLossesRealized(a.suspendedLossesRealized().plus(b.suspendedLossesRealized()))
                        .capitalGainsOrLosses(a.capitalGainsOrLosses().plus(b.capitalGainsOrLosses()))
                        .sharesGainOrLoss(a.sharesGainOrLoss().plus(b.sharesGainOrLoss()))
                        .bondsGainOrLoss(a.bondsGainOrLoss().plus(b.bondsGainOrLoss()))
                        .otherGainOrLoss(a.otherGainOrLoss().plus(b.otherGainOrLoss()))
                        .build());
    }
}
