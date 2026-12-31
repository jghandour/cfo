package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.CarryForward;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLossBalances;
import com.jagsits.financial.common.NonCapitalLossPeriod;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** Losses of other years and the year's (Schedule 4): non-capital losses (Part 1) and net capital losses (Part 2). */
final class T2Schedule4 {

    private T2Schedule4() {}

    /**
     * Part 2. Losses of other years are carried at the law's inclusion rate and used at the year's.
     *
     * @param deductible the most the claim can take (s. 111(1.1)), as line 332 writes it, in whole dollars: the least
     *                   of the net capital losses of other years at the year's inclusion rate (each A × B/C, unrounded)
     *                   and the taxable capital gains
     * @param deduction  what of them comes off the taxable gains, up to them and the claim (line 332)
     * @param closing   carried forward at year end, at the law's rate: those carried in less the deduction, plus the
     *                  year's allowable loss less what of it is carried back
     * @param loss      the year's own (s. 111(8) "net capital loss"), at the law's rate
     * @param closingRates of the loss years in {@code closing}, each whose inclusion rate isn't the one in force for
     *                  its year (s. 111(1.1)(a) C): a year a stress case's change fell inside, at its blended rate
     * @param claimed   s. 111(1.1)(a)'s A by loss year: what the deduction took of each balance, at the loss year's
     *                  rate, the oldest first (the deduction's part from it × C/B, at the cent)
     */
    @Builder(toBuilder = true)
    record NetCapitalLosses(
            Money deductible,
            Money deduction,
            Map<LocalDate, Money> claimed,
            Map<LocalDate, Money> closing,
            Map<LocalDate, Rate> closingRates,
            Money loss,
            Money carryBackCut,
            Room carryBackRoom,
            Part2 lines) {

        NetCapitalLosses {
            requireNonNull(deductible);
            requireNonNull(loss);
            requireNonNull(deduction);
            claimed = Collections.unmodifiableMap(new LinkedHashMap<>(claimed));
            closing = Collections.unmodifiableMap(new LinkedHashMap<>(closing));
            closingRates = Collections.unmodifiableMap(new LinkedHashMap<>(closingRates));
            requireNonNull(carryBackCut);
            requireNonNull(carryBackRoom);
            requireNonNull(lines);
        }

        /**
         * Warns of a carry-back asked past the year's net capital loss, as the T1A's does ({@link CarryBackWindow}).
         */
        List<Warning> warnings(CorporateTaxYear c, Year year) {
            return cut(c, year, carryBackCut, "net capital loss");
        }

        /**
         * The rates of the loss years carried forward that aren't the ones in force for their years: those the opening
         * gave, and the year's own where a stress case's change falls inside it.
         */
        private static Map<LocalDate, Rate> closingRates(
                Map<LocalDate, Money> closing,
                NetCapitalLossBalances.InclusionRates<LocalDate> rates,
                T2Schedule6 gains,
                LocalDate end,
                Money ownLeft) {
            var carried = new LinkedHashMap<LocalDate, Rate>();
            rates.lossYears().forEach((lossYear, rate) -> {
                if (closing.containsKey(lossYear)) {
                    carried.put(lossYear, rate);
                }
            });
            if (ownLeft.isPositive() && closing.containsKey(end)) {
                if (!gains.inclusionRate().equals(gains.yearEndRate())) {
                    carried.put(end, gains.inclusionRate());
                } else {
                    carried.remove(end);
                }
            }
            return carried;
        }

        /**
         * Each line written in whole dollars, half up: line 225 is line 332's written deduction in full, to the dollar
         * (within half a dollar of it, so at any rate up to one it gives line 332 back), no more than the losses it's
         * applied from (2F); closing balances are kept per loss year at each loss year's inclusion rate (s.
         * 111(1.1)(a), oldest first s. 111(3)(b)(ii)). No claim is nil.
         */
        static NetCapitalLosses of(Year year, LawChanges law, CorporateTaxYear c, T2Schedule6 gains) {
            var claims = c.getClaims();
            // The loss years carried back are later than any carried in, so the two never name the same year.
            var lossYears = new LinkedHashMap<>(c.getOpening().getNetCapitalLossInclusionRates());
            lossYears.putAll(c.getNetCapitalLossCarriedBackInclusionRates());
            LocalDate end = c.taxYear(year).end();
            var opening =
                    NetCapitalLossBalances.of(c.openingWithLossesCarriedBack().getNetCapitalLosses());
            var ofTheYear = ofTheYear(c, year);
            var years = TaxationYears.of(c, year);
            var transferred = transferred(c, c.openingsLastDay(year), lossYears);
            var rates = NetCapitalLossBalances.InclusionRates.<LocalDate>builder()
                    .year(year)
                    .law(gains.lawInclusionRate())
                    .changes(law)
                    .yearsOwn(gains.inclusionRate())
                    .lossYears(lossYears)
                    .yearOf(Year::from)
                    .build();
            Money transferredInFull = inFull(transferred, lossYears, law, gains.lawInclusionRate())
                    .plus(OfTheYear.total(ofTheYear).dividedBy(gains.inclusionRate()))
                    .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
            var pool = opening.plus(transferred);
            WorkingMoney carriedIn = pool.atTheYearsRate(rates);
            Money deduction = claims.findCapitalLosses()
                    .map(full -> full.times(gains.inclusionRate())
                            .min(carriedIn)
                            .min(gains.taxableCapitalGains().toWorking())
                            .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP))
                    .orElse(Money.ZERO);
            Money openingInFull = opening.inFull(rates);
            Money currentYear = gains.totalCapitalLosses();
            Money available = openingInFull.plus(transferredInFull).plus(currentYear);
            Money applied = deduction
                    .dividedBy(gains.inclusionRate())
                    .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP)
                    .min(available);
            Money before = available.minus(applied);
            var asked = claims.getCarryBack().capitalLosses(gains.inclusionRate());
            // s. 111(1)(b): the year's net capital loss carried back in full, a subsidiary's deemed of it included
            // where
            // the preceding year began after its winding-up commenced (s. 88(1.2)). What is granted of each part is at
            // the cent ("such portion ... as the corporation claims" of the loss itself, the balance left kept at the
            // cent as every balance is); lines 951 to 953 write it in whole dollars as the schedule's every line, and
            // line 280 is amount 2G less the lines as written (floored at nil where whole-dollar rounding of lines 205,
            // 225 and 951 to 953 leaves a negative dollar).
            var inFullOfTheYear = ofTheYear.stream()
                    .map(part -> part.withAmount(part.amount()
                            .dividedBy(gains.inclusionRate())
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP)))
                    .toList();
            var capitalRoom = Room.of(currentYear, inFullOfTheYear, end, years);
            var room = new CarryBackRoom(capitalRoom);
            var carriedBack = room.grant(asked);
            var lines = carriedBack.stream().map(Money::roundedToDollar).toList();
            Money closingInFull = before.minus(Money.sum(lines)).atLeastZero();
            Money ownLoss = currentYear.times(gains.inclusionRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money ownLeft = room.own().times(gains.inclusionRate()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            var deemedLeft = new LinkedHashMap<LocalDate, Money>();
            for (int i = 0; i < ofTheYear.size(); i++) {
                var part = ofTheYear.get(i);
                Money carried = inFullOfTheYear
                        .get(i)
                        .amount()
                        .minus(room.deemed().get(i).amount());
                deemedLeft.merge(
                        part.key(),
                        part.amount()
                                .minus(carried.times(gains.inclusionRate())
                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                                .atLeastZero(),
                        Money::plus);
            }
            deemedLeft.values().removeIf(m -> !m.isPositive());
            var taken = pool.apply(deduction, rates);
            // s. 111(8): each taxation year has its own net capital loss, at its own rate, so each loss year's balance
            // left is carried under its own last day, another ending in this calendar year as any other.
            Map<LocalDate, Money> closingBalances =
                    taken.left().plus(end, ownLeft).plus(deemedLeft).balances();
            return NetCapitalLosses.builder()
                    .deductible(carriedIn
                            .min(gains.taxableCapitalGains().toWorking())
                            .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP))
                    .deduction(deduction)
                    .claimed(taken.taken())
                    .closing(closingBalances)
                    .closingRates(closingRates(
                            closingBalances, rates, gains, end, ownLeft.plus(Money.sum(deemedLeft.values()))))
                    .loss(ownLoss)
                    .carryBackCut(Money.sum(asked).minus(Money.sum(carriedBack)))
                    .carryBackRoom(capitalRoom)
                    .lines(Part2.builder()
                            .opening(openingInFull)
                            .transferred(transferredInFull)
                            .currentYear(currentYear)
                            .available(available)
                            .applied(applied)
                            .beforeCarryBack(before)
                            .carryBackToFirstYear(lines.get(0))
                            .carryBackToSecondYear(lines.get(1))
                            .carryBackToThirdYear(lines.get(2))
                            .closing(closingInFull)
                            .build())
                    .build();
        }

        /**
         * The net capital losses of the subsidiaries wound up into it deductible in it (s. 88(1.2)): those its
         * opening's rows carry and those received in the year of its years before this one, each the corporation's for
         * its year in which the subsidiary's loss year ended, under that year's last day. The amount is the
         * subsidiary's net capital loss itself ("any net capital loss of the subsidiary ... shall ... be deemed to be a
         * net capital loss of the parent"), netted at the subsidiary's own rate for its own loss year and never again.
         * s. 111(1.1)(a)'s C is "the fraction required to be used under section 38 in respect of the taxpayer for the
         * loss year": the taxpayer is the corporation and the loss year its year the loss is deemed of, so C is always
         * its own fraction for that year, named in {@code lossYears} (its opening's, or a row's, which its own return
         * named for it) or the one in force for it, never the subsidiary's. A row's balance deemed of this year or a
         * later one ({@link #ofTheYear}) is not among them.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1.1)", name = "Net capital losses")
        private static Map<LocalDate, Money> transferred(
                CorporateTaxYear c, LocalDate lastDay, Map<LocalDate, Rate> lossYears) {
            var transferred = new LinkedHashMap<LocalDate, Money>();
            for (var s : c.getOpening().getWoundUpSubsidiaries()) {
                s.getNetCapitalLosses().forEach((key, balance) -> {
                    if (key.isAfter(lastDay)) {
                        return;
                    }
                    var named = s.getNetCapitalLossInclusionRates().get(key);
                    if (named != null) {
                        lossYears.putIfAbsent(key, named);
                    }
                    transferred.merge(key, balance, Money::plus);
                });
            }
            for (var r : c.getReceivedOnWindingUp()) {
                for (var loss : r.netCapitalLosses()) {
                    LocalDate key = loss.lossYearEnd();
                    if (!key.isAfter(lastDay)) {
                        transferred.merge(key, loss.net(), Money::plus);
                    }
                }
            }
            return transferred;
        }

        /**
         * The subsidiaries' net capital losses deemed its own for this year (s. 88(1.2): "for its taxation year in
         * which the particular taxation year of the subsidiary ended"): those its opening's rows carry (a subsidiary's
         * year that ended after the year of receipt did) and those received in the year whose loss year ended in it
         * (the winding-up commenced before it began), each the net capital loss itself. Not deductible in it, s.
         * 111(1)(b) reaching the losses of other years alone, so carried forward under its last day with its own, at
         * its rate (s. 111(1.1)(a) C). In line 205 and the closing, both ways alike.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        private static List<OfTheYear> ofTheYear(CorporateTaxYear c, Year year) {
            LocalDate lastDay = c.openingsLastDay(year);
            var ofTheYear = new ArrayList<OfTheYear>();
            for (var s : c.getOpening().getWoundUpSubsidiaries()) {
                var commenced = s.findWindingUpCommenced().orElse(null);
                s.getNetCapitalLosses().forEach((key, balance) -> {
                    if (key.isAfter(lastDay)) {
                        ofTheYear.add(OfTheYear.builder()
                                .key(key)
                                .commenced(commenced)
                                .amount(balance)
                                .build());
                    }
                });
            }
            for (var r : c.getReceivedOnWindingUp()) {
                var commenced = commenced(c, r);
                for (var loss : r.netCapitalLosses()) {
                    LocalDate key = loss.lossYearEnd();
                    if (key.isAfter(lastDay)) {
                        ofTheYear.add(OfTheYear.builder()
                                .key(key)
                                .commenced(commenced)
                                .amount(loss.net())
                                .build());
                    }
                }
            }
            return OfTheYear.leastReachFirst(ofTheYear);
        }

        /** The rate of the balances under {@code key}: the one named, else the one in force for its year. */
        private static Rate rateOf(LocalDate key, Map<LocalDate, Rate> lossYears, LawChanges law, Rate lawRate) {
            Rate named = lossYears.get(key);
            return named != null ? named : law.capitalGainsInclusionRate(Year.from(key), lawRate);
        }

        /**
         * Line 205's part from those deductible: the subsidiaries' net capital losses deemed the corporation's, in full
         * at its rates for the years they are deemed of (s. 111(1.1)(a) C), unrounded (the line's total is written in
         * whole dollars).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
        private static WorkingMoney inFull(
                Map<LocalDate, Money> transferred, Map<LocalDate, Rate> lossYears, LawChanges law, Rate lawRate) {
            return transferred.entrySet().stream()
                    .map(e -> e.getValue().dividedBy(rateOf(e.getKey(), lossYears, law, lawRate)))
                    .collect(WorkingMoney.summing());
        }
    }

    /** The warning for {@code amount} of a kind's carry-back cut, none where nothing was. */
    private static List<Warning> cut(CorporateTaxYear c, Year year, Money amount, String kind) {
        return amount.isPositive()
                ? List.of(c.warning(
                        year,
                        CarryBackWindow.PAST_THE_LOSS,
                        amount,
                        CarryBackWindow.pastTheLossMessage("T2 Schedule 4", kind)
                                .replace("%", "%%")))
                : List.of();
    }

    /** Each request as its line has it written, in whole dollars. */
    private static List<Money> written(List<Money> requests) {
        return requests.stream().map(Money::roundedToDollar).toList();
    }

    /**
     * Part 1.
     *
     * @param loss      the year's (s. 111(8)): business and property losses beyond the year's other income, the net
     *                  capital losses deducted included
     * @param deduction losses of other years (line 331): the claim (nil where none is made), no more than those of the
     *                  20 years before
     * @param closing   carried forward at year end
     * @param closingByYear the closing by the taxation year each arose in, named by its last day (s. 111(1)(a):
     *                  deductible for the 20 taxation years after)
     */
    @Builder(toBuilder = true)
    record NonCapitalLosses(
            Money loss,
            Money deduction,
            Money closing,
            Map<LocalDate, Money> closingByYear,
            Money carryBackCut,
            Money carryBackForPartIVCut,
            Room carryBackRoom,
            Part1 lines) {

        NonCapitalLosses {
            requireNonNull(loss);
            requireNonNull(deduction);
            requireNonNull(closing);
            closingByYear = Collections.unmodifiableMap(new LinkedHashMap<>(closingByYear));
            requireNonNull(carryBackCut);
            requireNonNull(carryBackForPartIVCut);
            requireNonNull(carryBackRoom);
            requireNonNull(lines);
        }

        /** Warns of a carry-back asked past the year's non-capital loss left, each kind apart. */
        List<Warning> warnings(CorporateTaxYear c, Year year) {
            var warnings = new ArrayList<>(cut(c, year, carryBackCut, "non-capital loss"));
            warnings.addAll(cut(c, year, carryBackForPartIVCut, "non-capital loss for Part IV tax"));
            return warnings;
        }

        /**
         * The losses of other years by the year each arose in, oldest first (s. 111(3)(b)): those the opening dates by
         * year, the rest taken as last year's. What line 130 and then line 135 use is taken oldest first, the year's
         * own loss last, a later year's loss carried back to the year by line 130 alone and after the rest; only what's
         * left of the year's own can be carried back.
         *
         * @param income net income less the net capital losses deducted (and the s. 112 dividends, never in it)
         */
        static NonCapitalLosses of(Year year, CorporateTaxYear c, Money income) {
            var claims = c.getClaims();
            LocalDate lastYear = c.openingsLastDay(year);
            LocalDate end = c.taxYear(year).end();
            var years = TaxationYears.of(c, year);
            var pool = vintages(lastYear, c.openingWithLossesCarriedBack());
            Money opening = Money.sum(pool.values());
            Money expired = Money.ZERO;
            for (var vintage : pool.entrySet()) {
                if (expired(vintage.getKey(), years)) {
                    expired = expired.plus(vintage.getValue());
                }
            }
            pool.entrySet().removeIf(v -> expired(v.getKey(), years));
            Money beginning = opening.minus(expired);
            // A later year's loss carried back here on its lines 901 to 903 is deducted under s. 111(1)(a) alone: s.
            // 186(1)(d) takes a later year's loss against Part IV only "as it claims", on the loss year's lines 911 to
            // 913. It is the newest of the losses before the year (s. 111(3)(b)), so line 130 takes it last, and line
            // 135 never: it draws on the year's own loss (s. 186(1)(c)) and the earlier ones alone, oldest first.
            Money carriedIn =
                    c.getNonCapitalLossesCarriedBack().roundedToDollar().min(Money.sum(pool.values()));
            takeNewest(pool, carriedIn);
            var transferred = transferred(year, c);
            // A subsidiary's loss deemed the corporation's for this year itself is no loss of another year.
            transferred.keySet().removeIf(arose -> arose.isAfter(lastYear));
            var ofTheYear = ofTheYear(c, lastYear);
            var electedFromThisYear = electedFromThisYear(c, lastYear);
            transferred.forEach((arose, amount) -> pool.merge(arose, amount, Money::plus));
            Money lastYearPool = pool.getOrDefault(lastYear, Money.ZERO);
            Money heldIn = OfTheYear.total(ofTheYear);
            Money transferredIn = Money.sum(transferred.values()).plus(heldIn);
            Money loss = income.negate().atLeastZero();
            Money available = beginning.plus(transferredIn).plus(loss);
            // s. 88(1.1): the subsidiaries' losses are the parent's from this year, so deductible as its own (s.
            // 111(1)(a)), line 130 applied against lines 102 to 105 alike.
            Money deduction = claims.findNonCapitalLosses()
                    .map(beginning.plus(transferredIn).minus(heldIn)::min)
                    .orElse(Money.ZERO)
                    .roundedToDollar();
            Money fromEarlier = deduction.min(Money.sum(pool.values()));
            Money carriedBackLeft = carriedIn.minus(deduction.minus(fromEarlier));
            // s. 186(1)(c): "such part of the particular corporation's non-capital loss ... for the year as it claims",
            // a subsidiary's deemed its for this year included: s. 88(1.1) deems it so "for the purposes of ... Part
            // IV" and reaches "the tax payable under Part IV by the parent for any taxation year commencing after the
            // commencement of the winding-up", though line 130 can't take it in its own year.
            Money forPartIV = claims.getNonCapitalLossesForPartIV()
                    .min(available.minus(deduction).minus(carriedBackLeft))
                    .roundedToDollar();
            Money earlier = Money.sum(pool.values());
            Money used = fromEarlier.plus(forPartIV);
            var left = CarryForward.oldestFirst(pool, used.min(earlier));
            // s. 88(1.1)(f) moves a subsidiary's loss of this year to lastYear for taxable income alone; for Part IV
            // it stays a loss of this year, so any unused part after non-elected lastYear losses may be carried back
            // on lines 912 and 913 (not line 911, since s. 186(1)(d) caps Part IV carry-back at what s. 111 allows in
            // that year, and a lastYear loss is not deductible under s. 111 in lastYear).
            Money lastYearLeft = left.getOrDefault(lastYear, Money.ZERO);
            Money nonElectedLastYear =
                    lastYearPool.minus(OfTheYear.total(electedFromThisYear)).atLeastZero();
            Money electedUsed =
                    lastYearPool.minus(lastYearLeft).minus(nonElectedLastYear).atLeastZero();
            var electedLeft = OfTheYear.take(electedFromThisYear, electedUsed);
            // What line 135 takes of the year's loss beyond the earlier years' comes off the subsidiaries' part first
            // (a convention: which part of the one loss the claim is of the Act leaves to it), so its own keeps its
            // room to carry back; what it takes of either is that much less to carry back or forward (s.
            // 111(3)(a)(ii)).
            Money ofThisYear = used.minus(earlier).atLeastZero();
            var heldLeft = OfTheYear.take(ofTheYear, ofThisYear);
            Money ownLeft = loss.minus(ofThisYear.minus(heldIn).atLeastZero());
            var asked = written(claims.getCarryBack().nonCapitalLosses());
            var askedForPartIV = written(claims.getCarryBack().nonCapitalLossesForPartIV());
            // s. 111(1)(a) and s. 186(1)(d) carry the year's loss back, a subsidiary's deemed of it included where the
            // preceding year began after its winding-up commenced (s. 88(1.1)).
            var nonCapitalRoom = Room.of(ownLeft, heldLeft, electedLeft, end, years);
            var room = new CarryBackRoom(nonCapitalRoom);
            var carriedBack = new ArrayList<>(room.grant(asked, false));
            Money grantedFirst = Money.sum(carriedBack);
            carriedBack.addAll(room.grant(askedForPartIV, true));
            Money electedCarriedBack = OfTheYear.total(electedLeft).minus(OfTheYear.total(room.electedForPartIV()));
            Money before = available.minus(deduction).minus(forPartIV);
            Money closing = before.minus(Money.sum(carriedBack));
            var byYear = new TreeMap<>(left);
            if (electedCarriedBack.isPositive()) {
                byYear.merge(lastYear, electedCarriedBack.negate(), Money::plus);
            }
            byYear.merge(lastYear, carriedBackLeft, Money::plus);
            byYear.put(end, room.own());
            room.deemed().forEach(part -> byYear.merge(part.key(), part.amount(), Money::plus));
            byYear.values().removeIf(m -> !m.isGreaterThan(Money.ZERO));
            return NonCapitalLosses.builder()
                    .loss(loss)
                    .deduction(deduction)
                    .closing(closing)
                    .closingByYear(byYear)
                    .carryBackCut(Money.sum(asked).minus(grantedFirst))
                    .carryBackRoom(nonCapitalRoom)
                    .carryBackForPartIVCut(Money.sum(askedForPartIV)
                            .minus(Money.sum(carriedBack).minus(grantedFirst)))
                    .lines(Part1.builder()
                            .opening(opening)
                            .expired(expired)
                            .beginning(beginning)
                            .transferred(transferredIn)
                            .currentYear(loss)
                            .available(available)
                            .applied(deduction)
                            .appliedForPartIV(forPartIV)
                            .beforeCarryBack(before)
                            .carryBackToFirstYear(carriedBack.get(0))
                            .carryBackToSecondYear(carriedBack.get(1))
                            .carryBackToThirdYear(carriedBack.get(2))
                            .carryBackForPartIVToFirstYear(carriedBack.get(3))
                            .carryBackForPartIVToSecondYear(carriedBack.get(4))
                            .carryBackForPartIVToThirdYear(carriedBack.get(5))
                            .closing(closing)
                            .build())
                    .build();
        }

        /**
         * The non-capital losses of the subsidiaries wound up into it that s. 88(1.1) deems its own from this year
         * (line 105): those its opening carries, and those received this year of its years up to this one, each by the
         * last day of its taxation year in which the subsidiary's loss year ended (s. 88(1.1)(c), (d)), written in
         * whole dollars: those of the 20 years before (s. 111(1)(a)), the older ones no longer deductible by the
         * subsidiary either ((b)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
        private static TreeMap<LocalDate, Money> transferred(Year year, CorporateTaxYear c) {
            var transferred = new TreeMap<LocalDate, Money>();
            c.getOpening()
                    .getWoundUpSubsidiaries()
                    .forEach(s -> s.getNonCapitalLosses()
                            .forEach((arose, loss) -> transferred.merge(arose, loss.roundedToDollar(), Money::plus)));
            // Those received this year, where the winding-up commenced before it (s. 88(1.1)).
            c.getReceivedOnWindingUp()
                    .forEach(r -> r.nonCapitalLosses()
                            .forEach((arose, loss) -> transferred.merge(arose, loss.roundedToDollar(), Money::plus)));
            transferred.entrySet().removeIf(v -> expired(v.getKey(), TaxationYears.of(c, year)));
            return transferred;
        }

        /**
         * Past s. 111(1)(a)'s "20 taxation years immediately preceding" (s. 186(1)(d)(i)'s alike): the taxation year
         * ending on {@code arose} is the 21st or an earlier one before this, counted by the corporation's own years, or
         * it ended before 2006, its shorter period over ({@link NonCapitalLossPeriod#TWENTY_YEARS_FROM}).
         */
        private static boolean expired(LocalDate arose, TaxationYears years) {
            return NonCapitalLossPeriod.expired(arose, years.back(arose));
        }

        /** Takes {@code amount} off {@code pool}'s newest years first, dropping a year it empties. */
        private static void takeNewest(TreeMap<LocalDate, Money> pool, Money amount) {
            Money toTake = amount;
            for (var arose : List.copyOf(pool.descendingKeySet())) {
                if (!toTake.isPositive()) {
                    return;
                }
                Money has = getRequired(pool, arose);
                Money take = has.min(toTake);
                toTake = toTake.minus(take);
                if (has.isGreaterThan(take)) {
                    pool.put(arose, has.minus(take));
                } else {
                    pool.remove(arose);
                }
            }
        }

        /**
         * What line 105 holds of a subsidiary's losses deemed the corporation's for this year itself or a later one (s.
         * 88(1.1)): no loss of a year before, so line 130 can't take it (s. 111(1)(a)), {@code lastYear} the opening's
         * last day.
         */
        static Money ofThisYear(CorporateTaxYear c, LocalDate lastYear) {
            return OfTheYear.total(ofTheYear(c, lastYear));
        }

        /**
         * The subsidiaries' non-capital losses deemed its own for this year itself (s. 88(1.1)(c), (d): "for the
         * taxation year of the parent in which the subsidiary's loss year ended"), or a later one: those its opening's
         * rows carry under a day after last year's end and those received in the year whose loss year ended in it, in
         * whole dollars, each with the day its winding-up commenced.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
        private static List<OfTheYear> ofTheYear(CorporateTaxYear c, LocalDate lastYear) {
            var ofTheYear = new ArrayList<OfTheYear>();
            for (var s : c.getOpening().getWoundUpSubsidiaries()) {
                var commenced = s.findWindingUpCommenced().orElse(null);
                s.getNonCapitalLosses().forEach((key, loss) -> {
                    if (key.isAfter(lastYear)) {
                        ofTheYear.add(OfTheYear.builder()
                                .key(key)
                                .commenced(commenced)
                                .amount(loss.roundedToDollar())
                                .build());
                    }
                });
            }
            for (var r : c.getReceivedOnWindingUp()) {
                var commenced = commenced(c, r);
                r.nonCapitalLosses().forEach((key, loss) -> {
                    if (key.isAfter(lastYear)) {
                        ofTheYear.add(OfTheYear.builder()
                                .key(key)
                                .commenced(commenced)
                                .amount(loss.roundedToDollar())
                                .build());
                    }
                });
            }
            return OfTheYear.leastReachFirst(ofTheYear);
        }

        /**
         * Subsidiaries' non-capital losses whose loss year ended in this year but were elected into {@code lastYear}
         * under s. 88(1.1)(f): that election applies "for the purpose of computing the parent's taxable income" alone,
         * so for Part IV they remain losses of this year, eligible on lines 912 and 913 where that preceding year
         * commenced after the winding-up commenced (not line 911: s. 186(1)(d) caps at s. 111 deductibility in that
         * year).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
        private static List<OfTheYear> electedFromThisYear(CorporateTaxYear c, LocalDate lastYear) {
            var elected = new ArrayList<OfTheYear>();
            for (var r : c.getReceivedOnWindingUp()) {
                Money amount = r.electedFromThisYear().roundedToDollar();
                if (amount.isPositive()) {
                    elected.add(OfTheYear.builder()
                            .key(lastYear)
                            .commenced(commenced(c, r))
                            .amount(amount)
                            .build());
                }
            }
            return OfTheYear.leastReachFirst(elected);
        }

        /** Each as Schedule 4's Part 6 has it written, in whole dollars, and line 180 the same. */
        private static TreeMap<LocalDate, Money> vintages(LocalDate lastYear, Opening opening) {
            TreeMap<LocalDate, Money> pool = new TreeMap<>();
            opening.getNonCapitalLossesByYear().forEach((arose, loss) -> pool.put(arose, loss.roundedToDollar()));
            Money undated = opening.getNonCapitalLosses().roundedToDollar().minus(Money.sum(pool.values()));
            if (undated.isGreaterThan(Money.ZERO)) {
                pool.merge(lastYear, undated, Money::plus);
            }
            return pool;
        }
    }

    /** The day the winding-up of a subsidiary received in the year commenced: its entry's; none without one. */
    private static @Nullable LocalDate commenced(CorporateTaxYear c, ReceivedOnWindingUp r) {
        return c.getSubsidiaryDistributions().stream()
                .filter(d -> d.getCorporationId().equals(r.subsidiary()))
                .map(SubsidiaryPropertyDistributed::windingUpCommenced)
                .findFirst()
                .orElse(null);
    }

    /**
     * A subsidiary's loss deemed the corporation's for this year (s. 88(1.1), (1.2)), or for a later one where {@code
     * key} is after this year's end.
     *
     * @param key       the last day of the corporation's year it is deemed of
     * @param commenced the day the subsidiary's winding-up commenced; none where the request doesn't give it
     */
    @Builder(toBuilder = true)
    record OfTheYear(
            LocalDate key,
            @Nullable LocalDate commenced,

            @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
            @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
            Money amount) {

        OfTheYear {
            requireNonNull(key);
            requireNonNull(amount);
        }

        OfTheYear withAmount(Money amount) {
            return toBuilder().amount(amount).build();
        }

        /**
         * Whether it can be carried back to the corporation's preceding year beginning on {@code start}: deemed of the
         * year ending on {@code end} itself, and that preceding year one "commencing after the commencement of the
         * winding-up" (s. 88(1.1), (1.2)), never one "that commenced before the commencement" ((1.1)(c), (d)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
        boolean reaches(@Nullable LocalDate end, LocalDate start) {
            return key.equals(end) && commenced != null && start.isAfter(commenced);
        }

        /**
         * Oldest year first, and within a year the part that reaches the fewest preceding years first (its winding-up
         * commenced the latest, or on no day the request gives): which part of the one loss a claim takes the Act
         * leaves to the claim, and this order (a convention) leaves the most of it for the years only some of it
         * reaches.
         */
        static List<OfTheYear> leastReachFirst(List<OfTheYear> parts) {
            var sorted = new ArrayList<>(parts);
            sorted.sort(Comparator.comparing(OfTheYear::key)
                    .thenComparing(OfTheYear::commenced, Comparator.nullsFirst(Comparator.<LocalDate>reverseOrder())));
            return sorted;
        }

        static Money total(List<OfTheYear> parts) {
            return parts.stream().map(OfTheYear::amount).collect(Money.summing());
        }

        /** {@code parts} with {@code amount} taken off them in their order, each emptied kept at nil. */
        static List<OfTheYear> take(List<OfTheYear> parts, Money amount) {
            var left = new ArrayList<OfTheYear>();
            Money toTake = amount;
            for (var part : parts) {
                Money take = part.amount().min(toTake).atLeastZero();
                toTake = toTake.minus(take);
                left.add(part.withAmount(part.amount().minus(take)));
            }
            return left;
        }
    }

    /**
     * What is left of a kind of the year's loss to carry back before any line asks it: its own, the subsidiaries' parts
     * deemed of the year ({@link OfTheYear}), and the first days of its three preceding years, the first preceding
     * first. Kept with the year's tax, so a request worked on a run without the carry-back is cut as Schedule 4 grants
     * it ({@link CorporateTax#carryBackWithinTheLosses}).
     */
    @Builder(toBuilder = true)
    record Room(
            @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
            @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
            Money own,

            List<OfTheYear> deemed,
            List<OfTheYear> electedForPartIV,
            @Nullable LocalDate end,
            List<LocalDate> starts) {

        Room {
            requireNonNull(own);
            deemed = List.copyOf(deemed);
            electedForPartIV = electedForPartIV == null ? List.of() : List.copyOf(electedForPartIV);
            starts = List.copyOf(starts);
        }

        /** The room of a loss of its own alone, none deemed (no year needed). */
        static Room ownOnly(Money own) {
            return Room.builder()
                    .own(own)
                    .deemed(List.of())
                    .electedForPartIV(List.of())
                    .starts(List.of())
                    .build();
        }

        static Room of(Money own, List<OfTheYear> deemed, LocalDate end, TaxationYears years) {
            return of(own, deemed, List.of(), end, years);
        }

        static Room of(
                Money own,
                List<OfTheYear> deemed,
                List<OfTheYear> electedForPartIV,
                LocalDate end,
                TaxationYears years) {
            var starts = new ArrayList<LocalDate>(CarryBackWindow.YEARS);
            for (int back = 1; back <= CarryBackWindow.YEARS; back++) {
                starts.add(years.start(back));
            }
            return Room.builder()
                    .own(own)
                    .deemed(deemed)
                    .electedForPartIV(electedForPartIV)
                    .end(end)
                    .starts(starts)
                    .build();
        }

        /** Each kind's lines granted of {@code asked} in turn, from one room (Part I / capital). */
        List<List<Money>> grant(List<List<Money>> asked) {
            var room = new CarryBackRoom(this);
            return asked.stream().map(a -> room.grant(a, false)).toList();
        }

        /** Non-capital lines 901–903 (Part I) then 911–913 (Part IV), from one room. */
        List<List<Money>> grantNonCapital(List<Money> askedPartI, List<Money> askedPartIV) {
            var room = new CarryBackRoom(this);
            return List.of(room.grant(askedPartI, false), room.grant(askedPartIV, true));
        }
    }

    /**
     * What is left of the year's loss to carry back to its three preceding years (s. 111(1)(a), (b), s. 186(1)(d)):
     * its own, each subsidiary's part deemed of the year ({@link OfTheYear#reaches}), and for Part IV lines 912 and
     * 913 any subsidiary loss elected into the preceding year under s. 88(1.1)(f) whose subsidiary loss year ended in
     * this year. Each line is granted in turn, the first previous year's first, from the most restricted parts first
     * (elected for Part IV on lines 912–913, then deemed parts, then own loss); what a request asks past it is cut,
     * warned.
     */
    private static final class CarryBackRoom {
        private Money own;
        private final List<OfTheYear> deemed;
        private final List<OfTheYear> electedForPartIV;
        private final @Nullable LocalDate end;
        private final List<LocalDate> starts;

        CarryBackRoom(Room room) {
            this.own = room.own();
            this.deemed = new ArrayList<>(room.deemed());
            this.electedForPartIV = new ArrayList<>(room.electedForPartIV());
            this.end = room.end();
            this.starts = room.starts();
        }

        /** The lines granted of {@code asked}, a line a preceding year from the first, taken off what is left. */
        List<Money> grant(List<Money> asked) {
            return grant(asked, false);
        }

        /**
         * The lines granted of {@code asked}; when {@code forPartIV} is true, offsets 1 and 2 (lines 912 and 913,
         * second and third preceding years) may also draw on {@link #electedForPartIV} where that preceding year began
         * after the winding-up commenced (s. 88(1.1)(f), s. 186(1)(d)).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        List<Money> grant(List<Money> asked, boolean forPartIV) {
            var granted = new ArrayList<Money>();
            for (int i = 0; i < asked.size(); i++) {
                Money request = asked.get(i).atLeastZero();
                Money left = request;
                if (forPartIV && i >= 1) {
                    for (int j = 0; j < electedForPartIV.size() && left.isPositive(); j++) {
                        var part = electedForPartIV.get(j);
                        if (part.commenced() != null && starts.get(i).isAfter(part.commenced())) {
                            Money take = part.amount().min(left);
                            electedForPartIV.set(
                                    j, part.withAmount(part.amount().minus(take)));
                            left = left.minus(take);
                        }
                    }
                }
                for (int j = 0; j < deemed.size() && left.isPositive(); j++) {
                    var part = deemed.get(j);
                    if (part.reaches(end, starts.get(i))) {
                        Money take = part.amount().min(left);
                        deemed.set(j, part.withAmount(part.amount().minus(take)));
                        left = left.minus(take);
                    }
                }
                Money fromOwn = own.min(left).atLeastZero();
                own = own.minus(fromOwn);
                granted.add(request.minus(left.minus(fromOwn)));
            }
            return granted;
        }

        /** The own loss left. */
        Money own() {
            return own;
        }

        /** The deemed parts left, in their order. */
        List<OfTheYear> deemed() {
            return List.copyOf(deemed);
        }

        /** The s. 88(1.1)(f) elected parts left for Part IV, in their order. */
        List<OfTheYear> electedForPartIV() {
            return List.copyOf(electedForPartIV);
        }
    }

    /**
     * Schedule 4 Part 1's lines; the first four (1A, 1C, 1D, 1M) are the return's, added by the taxable income that
     * works them.
     */
    @Builder(toBuilder = true)
    public record Part1(
            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "1N",
                    name = "Non-capital losses at the end of the previous tax year",
                    precision = Precision.DOLLARS)
            Money opening,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "100",
                    name = "Non-capital loss expired",
                    precision = Precision.DOLLARS)
            Money expired,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "102",
                    name = "Non-capital losses at the beginning of the tax year",
                    precision = Precision.DOLLARS)
            Money beginning,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "105",
                    name = "Non-capital losses transferred on an amalgamation or on the wind-up of a subsidiary"
                            + " corporation",
                    precision = Precision.DOLLARS)
            Money transferred,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "110",
                    name = "Current-year non-capital loss",
                    precision = Precision.DOLLARS)
            Money currentYear,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "1P",
                    name = "Subtotal (line 102 plus amount 1O)",
                    precision = Precision.DOLLARS)
            Money available,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "130",
                    name = "Non-capital losses of previous tax years applied in the current tax year",
                    precision = Precision.DOLLARS)
            Money applied,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "135",
                    name =
                            "Current and previous years non-capital losses applied against current-year taxable dividends subject to Part IV tax",
                    precision = Precision.DOLLARS)
            Money appliedForPartIV,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "1R",
                    name = "Non-capital losses before any request for a carryback",
                    precision = Precision.DOLLARS)
            Money beforeCarryBack,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "901",
                    name = "First previous tax year to reduce taxable income",
                    precision = Precision.DOLLARS)
            Money carryBackToFirstYear,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "902",
                    name = "Second previous tax year to reduce taxable income",
                    precision = Precision.DOLLARS)
            Money carryBackToSecondYear,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "903",
                    name = "Third previous tax year to reduce taxable income",
                    precision = Precision.DOLLARS)
            Money carryBackToThirdYear,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "911",
                    name = "First previous tax year to reduce taxable dividends subject to Part IV tax",
                    precision = Precision.DOLLARS)
            Money carryBackForPartIVToFirstYear,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "912",
                    name = "Second previous tax year to reduce taxable dividends subject to Part IV tax",
                    precision = Precision.DOLLARS)
            Money carryBackForPartIVToSecondYear,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "913",
                    name = "Third previous tax year to reduce taxable dividends subject to Part IV tax",
                    precision = Precision.DOLLARS)
            Money carryBackForPartIVToThirdYear,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "180",
                    name = "Closing balance of non-capital losses to be carried forward to future tax years",
                    precision = Precision.DOLLARS)
            Money closing)
            implements Deflatable<Part1> {

        public Part1 {
            requireNonNull(opening);
            requireNonNull(expired);
            requireNonNull(beginning);
            requireNonNull(transferred);
            requireNonNull(currentYear);
            requireNonNull(available);
            requireNonNull(applied);
            requireNonNull(appliedForPartIV);
            requireNonNull(beforeCarryBack);
            requireNonNull(carryBackToFirstYear);
            requireNonNull(carryBackToSecondYear);
            requireNonNull(carryBackToThirdYear);
            requireNonNull(carryBackForPartIVToFirstYear);
            requireNonNull(carryBackForPartIVToSecondYear);
            requireNonNull(carryBackForPartIVToThirdYear);
            requireNonNull(closing);
        }

        @Override
        public Part1 deflate(Factor inflationFactor) {
            return Part1.builder()
                    .opening(opening.deflate(inflationFactor))
                    .expired(expired.deflate(inflationFactor))
                    .beginning(beginning.deflate(inflationFactor))
                    .transferred(transferred.deflate(inflationFactor))
                    .currentYear(currentYear.deflate(inflationFactor))
                    .available(available.deflate(inflationFactor))
                    .applied(applied.deflate(inflationFactor))
                    .appliedForPartIV(appliedForPartIV.deflate(inflationFactor))
                    .beforeCarryBack(beforeCarryBack.deflate(inflationFactor))
                    .carryBackToFirstYear(carryBackToFirstYear.deflate(inflationFactor))
                    .carryBackToSecondYear(carryBackToSecondYear.deflate(inflationFactor))
                    .carryBackToThirdYear(carryBackToThirdYear.deflate(inflationFactor))
                    .carryBackForPartIVToFirstYear(carryBackForPartIVToFirstYear.deflate(inflationFactor))
                    .carryBackForPartIVToSecondYear(carryBackForPartIVToSecondYear.deflate(inflationFactor))
                    .carryBackForPartIVToThirdYear(carryBackForPartIVToThirdYear.deflate(inflationFactor))
                    .closing(closing.deflate(inflationFactor))
                    .build();
        }
    }

    /** Schedule 4 Part 2's lines, capital losses in full. */
    @Builder(toBuilder = true)
    public record Part2(
            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "200",
                    name = "Capital losses at the end of the previous tax year",
                    precision = Precision.DOLLARS)
            Money opening,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "205",
                    name =
                            "Capital losses transferred on an amalgamation or on the wind-up of a subsidiary corporation",
                    precision = Precision.DOLLARS)
            Money transferred,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "210",
                    name = "Current-year capital loss",
                    precision = Precision.DOLLARS)
            Money currentYear,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "2F",
                    name = "Subtotal (amount 2C plus line 210 plus line 220)",
                    precision = Precision.DOLLARS)
            Money available,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "225",
                    name = "Capital losses from previous tax years applied against the current-year net capital gain",
                    precision = Precision.DOLLARS)
            Money applied,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "2G",
                    name = "Capital losses before any request for a carryback",
                    precision = Precision.DOLLARS)
            Money beforeCarryBack,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "951",
                    name = "First previous tax year",
                    precision = Precision.DOLLARS)
            Money carryBackToFirstYear,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "952",
                    name = "Second previous tax year",
                    precision = Precision.DOLLARS)
            Money carryBackToSecondYear,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "953",
                    name = "Third previous tax year",
                    precision = Precision.DOLLARS)
            Money carryBackToThirdYear,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "280",
                    name = "Closing balance of capital losses to be carried forward to future tax years",
                    precision = Precision.DOLLARS)
            Money closing)
            implements Deflatable<Part2> {

        public Part2 {
            requireNonNull(opening);
            requireNonNull(transferred);
            requireNonNull(currentYear);
            requireNonNull(available);
            requireNonNull(applied);
            requireNonNull(beforeCarryBack);
            requireNonNull(carryBackToFirstYear);
            requireNonNull(carryBackToSecondYear);
            requireNonNull(carryBackToThirdYear);
            requireNonNull(closing);
        }

        @Override
        public Part2 deflate(Factor inflationFactor) {
            return Part2.builder()
                    .opening(opening.deflate(inflationFactor))
                    .transferred(transferred.deflate(inflationFactor))
                    .currentYear(currentYear.deflate(inflationFactor))
                    .available(available.deflate(inflationFactor))
                    .applied(applied.deflate(inflationFactor))
                    .beforeCarryBack(beforeCarryBack.deflate(inflationFactor))
                    .carryBackToFirstYear(carryBackToFirstYear.deflate(inflationFactor))
                    .carryBackToSecondYear(carryBackToSecondYear.deflate(inflationFactor))
                    .carryBackToThirdYear(carryBackToThirdYear.deflate(inflationFactor))
                    .closing(closing.deflate(inflationFactor))
                    .build();
        }
    }

    /** Part 1's first lines, from the return: net income and what comes off it before the year's loss. */
    @Builder(toBuilder = true)
    public record Part1Loss(
            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "1A",
                    name = "Net income (loss) for income tax purposes",
                    precision = Precision.DOLLARS)
            Money netIncome,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "1C",
                    name = "Net capital losses deducted in the year",
                    precision = Precision.DOLLARS)
            Money netCapitalLossesDeducted,

            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "1D",
                    name = "Taxable dividends deductible under section 112 or subsections 113(1) or 138(6)",
                    precision = Precision.DOLLARS)
            Money taxableDividendsDeductible,

            // Negative, as the form computes it before "if positive, enter 0".
            @FormLine(
                    form = Form.T2_SCHEDULE_4,
                    line = "1M",
                    name = "Current-year non-capital loss",
                    precision = Precision.DOLLARS)
            Money currentYearLoss)
            implements Deflatable<Part1Loss> {

        public Part1Loss {
            requireNonNull(netIncome);
            requireNonNull(netCapitalLossesDeducted);
            requireNonNull(taxableDividendsDeductible);
            requireNonNull(currentYearLoss);
        }

        @Override
        public Part1Loss deflate(Factor inflationFactor) {
            return Part1Loss.builder()
                    .netIncome(netIncome.deflate(inflationFactor))
                    .netCapitalLossesDeducted(netCapitalLossesDeducted.deflate(inflationFactor))
                    .taxableDividendsDeductible(taxableDividendsDeductible.deflate(inflationFactor))
                    .currentYearLoss(currentYearLoss.deflate(inflationFactor))
                    .build();
        }
    }

    /** Schedule 4 as filed: Part 1 from its first lines, and Part 2. */
    @Builder(toBuilder = true)
    public record Lines(Part1Loss loss, Part1 nonCapital, Part2 capital) implements Deflatable<Lines> {

        public Lines {
            requireNonNull(loss);
            requireNonNull(nonCapital);
            requireNonNull(capital);
        }

        @Override
        public Lines deflate(Factor inflationFactor) {
            return Lines.builder()
                    .loss(loss.deflate(inflationFactor))
                    .nonCapital(nonCapital.deflate(inflationFactor))
                    .capital(capital.deflate(inflationFactor))
                    .build();
        }
    }
}
