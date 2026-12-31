package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.corporate.Amounts;
import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.SubsidiaryWindUp;
import com.jagsits.financial.common.specification.corporate.WindUpModel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A wind-up's payout split among a class's holders, worked by hand from s. 84(2) before the model ran: the dividend
 * deemed paid on the class is what's distributed on it less the paid-up capital it reduces, and each holder is deemed to
 * receive "that proportion of the amount of the excess that the number of the shares of that class held by the person
 * ... is of the number of the issued shares of that class". So what each holder is paid is split by its shares, the
 * excess split by its shares (docs/model/conventions.md, Splitting an amount at the cent: the largest remainder, a tie to
 * the larger part, then the earlier), and its capital returned is what it's paid less its dividend. A corporation
 * holding only cash has no income, no tax and no refund, so it pays out its cash, all of it non-eligible (no GRIP, no
 * capital dividend account).
 */
class WindUpHoldersHandWorkedTest implements WithAssertions {

    /**
     * Two holders of 50 common shares each, $100.01 paid out, $100.00 of paid-up capital: each is paid $50.005, the tie
     * to the first, $50.01 and $50.00; the excess, $0.01, $0.005 each, the tie to the first again. The first's capital
     * returned $50.00, its dividend $0.01; the second's $50.00 and nil.
     */
    @Test
    void twoHoldersAtATieCent() {
        var lines = model(one("100.01", "100.00", 50, 50));

        assertThat(lines)
                .containsEntry("WIND_UP.HOLDER.0.PAID_UP_CAPITAL", "50.00")
                .containsEntry("WIND_UP.HOLDER.0.DIVIDENDS", "0.01")
                .containsEntry("WIND_UP.HOLDER.1.PAID_UP_CAPITAL", "50.00")
                .containsEntry("WIND_UP.HOLDER.1.DIVIDENDS", "0.00");
    }

    /**
     * Three holders of 43, 43 and 14 shares, $1,000.11 paid out, $1,000.10 of paid-up capital. Paid: $430.0473,
     * $430.0473, $140.0154, floored $430.04, $430.04, $140.01, the two cents left to the two cut most, $430.05, $430.05,
     * $140.01. The excess, $0.01: $0.0043, $0.0043, $0.0014, the cent to the first (the tie with the second to the
     * earlier). Capital returned: $430.04, $430.05, $140.01 ($1,000.10), each within what it's paid. (Capital split by
     * shares first, as before, gave the cent of capital to the first and the dividend to the second.)
     */
    @Test
    void threeHoldersOfOneClass() {
        var lines = model(one("1000.11", "1000.10", 43, 43, 14));

        assertThat(lines)
                .containsEntry("WIND_UP.HOLDER.0.PAID_UP_CAPITAL", "430.04")
                .containsEntry("WIND_UP.HOLDER.0.DIVIDENDS", "0.01")
                .containsEntry("WIND_UP.HOLDER.1.PAID_UP_CAPITAL", "430.05")
                .containsEntry("WIND_UP.HOLDER.1.DIVIDENDS", "0.00")
                .containsEntry("WIND_UP.HOLDER.2.PAID_UP_CAPITAL", "140.01")
                .containsEntry("WIND_UP.HOLDER.2.DIVIDENDS", "0.00");
    }

    /**
     * The same three, $0.18 paid out, $0.01 of paid-up capital. Paid: $0.0774, $0.0774, $0.0252: $0.08, $0.08, $0.02.
     * The excess, $0.17: $0.0731, $0.0731, $0.0238, floored $0.07, $0.07, $0.02, the cent left cut most from the third,
     * which is paid only $0.02: its dividend can't pass what it's paid (the excess is part of what's distributed to it),
     * so the cent goes to the next in the order, the first. Dividends $0.08, $0.07, $0.02; capital returned nil, $0.01,
     * nil.
     */
    @Test
    void aDividendsCentWithinWhatTheHolderIsPaid() {
        var lines = model(one("0.18", "0.01", 43, 43, 14));

        assertThat(lines)
                .containsEntry("WIND_UP.HOLDER.0.PAID_UP_CAPITAL", "0.00")
                .containsEntry("WIND_UP.HOLDER.0.DIVIDENDS", "0.08")
                .containsEntry("WIND_UP.HOLDER.1.PAID_UP_CAPITAL", "0.01")
                .containsEntry("WIND_UP.HOLDER.1.DIVIDENDS", "0.07")
                .containsEntry("WIND_UP.HOLDER.2.PAID_UP_CAPITAL", "0.00")
                .containsEntry("WIND_UP.HOLDER.2.DIVIDENDS", "0.02");
    }

    /**
     * Two classes: 100 preferred shares, $100 of paid-up capital, redeemable for $100, all P's; 100 common shares, $1 of
     * paid-up capital, 50 each P's and Q's. $2,101 paid out: the preferred $100, all paid-up capital; the common
     * $2,001, $1 of paid-up capital, a $2,000 excess. P is paid $1,000.50 on its common, its dividend $1,000.00, its
     * capital returned $0.50: $100.50 in all; Q the same on its common, $0.50 and $1,000.00.
     */
    @Test
    void severalClasses() {
        var facts = WindUpModel.Facts.builder()
                .cash(new BigDecimal("2101"))
                .shareClasses(List.of(
                        WindUpModel.ShareClass.builder()
                                .id("preferred")
                                .paidUpCapital(new BigDecimal("100"))
                                .redemptionValue(new BigDecimal("100"))
                                .remainingProperty(false)
                                .build(),
                        WindUpModel.ShareClass.builder()
                                .id("common")
                                .paidUpCapital(BigDecimal.ONE)
                                .remainingProperty(true)
                                .build()))
                .shareholders(List.of(
                        holder("P", holding("preferred", 100), holding("common", 50)),
                        holder("Q", holding("common", 50))))
                .build();

        assertThat(model(facts))
                .containsEntry("WIND_UP.PAID_OUT", "2101.00")
                .containsEntry("WIND_UP.HOLDER.0.PAID_UP_CAPITAL", "100.50")
                .containsEntry("WIND_UP.HOLDER.0.DIVIDENDS", "1000.00")
                .containsEntry("WIND_UP.HOLDER.1.PAID_UP_CAPITAL", "0.50")
                .containsEntry("WIND_UP.HOLDER.1.DIVIDENDS", "1000.00");
    }

    /**
     * A subsidiary's parent with 43% of its one class, the rest an outside holder's, as the shares-at-death model splits
     * it (SubsidiaryWindUp.holdersPart): $1,000.11 paid out, $1,000.10 of paid-up capital returned, $0.01 of dividends.
     * The parent is paid $430.0473 against the outside holder's $570.0627: the cent left to the parent (cut $0.0073
     * against $0.0027), $430.05. The excess, $0.0043 against $0.0057, the cent the outside holder's: the parent's
     * dividend nil, its capital returned all it's paid, $430.05. (Corrected after the model ran: first worked as
     * though the 57% were three holders'.)
     */
    @Test
    void aParentsPartOfOneClass() {
        var lines = WindUpModel.Lines.NONE.toBuilder()
                .paidOut(new BigDecimal("1000.11"))
                .paidUpCapitalReturned(new BigDecimal("1000.10"))
                .nonEligibleDividend(new BigDecimal("0.01"))
                .build();

        var parent = SubsidiaryWindUp.holdersPart(lines, new BigDecimal("0.43"));

        assertThat(parent.paidUpCapitalReturned()).isEqualByComparingTo("430.05");
        assertThat(parent.nonEligibleDividend()).isEqualByComparingTo("0.00");
        assertThat(parent.paidOut()).isEqualByComparingTo("430.05");
    }

    /**
     * A subsidiary's parent holding 40% of each of two classes, two holders outside the request 30% each: 100 preferred
     * shares, $100 of paid-up capital redeemable for $100; 100 common shares, $1 of paid-up capital. The subsidiary has
     * only cash, $2,101.01, so it pays that out. The preferred $100: the parent paid $40, all paid-up capital. The
     * common $2,001.01: $800.404, $600.303, $600.303, the cent to the parent, $800.41; the excess $2,000.01, $800.004,
     * the cent to the parent again, $800.01; its capital returned $0.40. The parent is paid $840.41, a non-eligible
     * dividend of $800.01 and $40.40 of capital. (Its 40% of the whole at once would be $840.404 against $1,260.606, the
     * cent the outside holders', $840.40.) Its cost base of each class's shares the capital returned on them, $40 and
     * $0.40: no gain or loss.
     */
    @Test
    void aSubsidiarysParentHoldingPartOfEachClass() {
        var subsidiary = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .windUp(WindUpModel.Facts.builder()
                        .cash(new BigDecimal("2101.01"))
                        .shareClasses(List.of(
                                WindUpModel.ShareClass.builder()
                                        .id("preferred")
                                        .paidUpCapital(new BigDecimal("100"))
                                        .redemptionValue(new BigDecimal("100"))
                                        .remainingProperty(false)
                                        .build(),
                                WindUpModel.ShareClass.builder()
                                        .id("common")
                                        .paidUpCapital(BigDecimal.ONE)
                                        .remainingProperty(true)
                                        .build()))
                        .shareholders(List.of(holder(
                                "parent",
                                holding("preferred", 40).toBuilder()
                                        .adjustedCostBase(new BigDecimal("40"))
                                        .build(),
                                holding("common", 40).toBuilder()
                                        .adjustedCostBase(new BigDecimal("0.40"))
                                        .build())))
                        .otherHolders(List.of(
                                new WindUpModel.OtherHolder(
                                        "other-0",
                                        WindUpModel.Kind.INDIVIDUAL,
                                        Map.of("preferred", BigDecimal.valueOf(30), "common", BigDecimal.valueOf(30))),
                                new WindUpModel.OtherHolder(
                                        "other-1",
                                        WindUpModel.Kind.INDIVIDUAL,
                                        Map.of("preferred", BigDecimal.valueOf(30), "common", BigDecimal.valueOf(30)))))
                        .build())
                .build();
        var parent = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .windUp(WindUpModel.Facts.builder().cash(BigDecimal.ZERO).build())
                .build();

        var with = SubsidiaryWindUp.with(
                parent,
                subsidiary,
                SubsidiaryWindUp.Holding.builder()
                        .share(new BigDecimal("0.40"))
                        .sharesAdjustedCostBase(new BigDecimal("40.40"))
                        .build(),
                null);

        assertThat(java.util.Objects.requireNonNull(with.windUp()).cash()).isEqualByComparingTo("840.41");
        assertThat(with.dividendsReceived()).singleElement().satisfies(d -> {
            assertThat(d.amount()).isEqualByComparingTo("800.01");
            assertThat(d.type()).isEqualTo(CorporateTaxCase.DividendType.NON_ELIGIBLE);
        });
        // Each class's capital returned its shares' cost base there ($40 and $0.40): no gain or loss on either.
        assertThat(with.statements().capitalGains()).isEqualByComparingTo("0");
    }

    /**
     * A tie cent between a subsidiary's parent and a holder the request lists (docs/model/conventions.md, Splitting an
     * amount at the cent: among every holder the request lists of the class, its shareholders and other shareholders,
     * a tie to the larger weight; the shares no one lists the rest's, losing every tie). The subsidiary, only cash,
     * pays out $1,000.50 on one class of 10,000 shares, no paid-up capital: the parent's 100 shares $10.005, the
     * other's 9,900 $990.495, floored $10.00 and $990.49, the cent left a tie. Listed (otherHolders), the other holder
     * takes it by its larger weight: the parent is paid $10.00, its s. 84(2) dividend $10.00 (the excess split alike).
     * Unlisted (the class's issued shares given, no one else named), the rest loses the tie: the parent $10.01.
     */
    @Test
    void aTieCentGoesToTheLargerListedHolder() {
        var shares = WindUpModel.ShareClass.builder()
                .id("common")
                .paidUpCapital(BigDecimal.ZERO)
                .issuedShares(BigDecimal.valueOf(10_000))
                .build();
        var listed = WindUpModel.Facts.builder()
                .cash(new BigDecimal("1000.50"))
                .shareClasses(List.of(shares))
                .shareholders(List.of(holder("parent", holding("common", 100))))
                .otherHolders(List.of(new WindUpModel.OtherHolder(
                        "other-0", WindUpModel.Kind.INDIVIDUAL, Map.of("common", BigDecimal.valueOf(9_900)))))
                .build();
        var unlisted = listed.toBuilder().otherHolders(List.of()).build();
        var holding =
                SubsidiaryWindUp.Holding.builder().share(new BigDecimal("0.01")).build();
        var parent = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .windUp(WindUpModel.Facts.builder().cash(BigDecimal.ZERO).build())
                .build();

        var withListed = SubsidiaryWindUp.with(parent, subsidiary(listed), holding, null);
        var withUnlisted = SubsidiaryWindUp.with(parent, subsidiary(unlisted), holding, null);

        assertThat(java.util.Objects.requireNonNull(withListed.windUp()).cash()).isEqualByComparingTo("10.00");
        assertThat(withListed.dividendsReceived().getFirst().amount()).isEqualByComparingTo("10.00");
        assertThat(java.util.Objects.requireNonNull(withUnlisted.windUp()).cash())
                .isEqualByComparingTo("10.01");
    }

    /**
     * s. 88(1): a parent with 95% of each of two classes, the other 5% an outside holder's, the subsidiary (only cash,
     * $2,100.64) distributing it on the winding-up, no dividend ((d.1)). The preferred, redeemable for $100.32, takes
     * that: the parent's 95% $95.304, $95.30; the common the $2,000.32 left, the parent's $1,900.304, $1,900.30. The
     * parent receives $1,995.60, each class's part by its rights and its shares of each (where 95% of the whole at once
     * would be $1,995.608, $1,995.61).
     */
    @Test
    void aParentUnderSection88HoldingPartOfEachClass() {
        var facts = WindUpModel.Facts.builder()
                .cash(new BigDecimal("2100.64"))
                .distributedOnWindingUp(true)
                .shareClasses(List.of(
                        WindUpModel.ShareClass.builder()
                                .id("preferred")
                                .paidUpCapital(new BigDecimal("100"))
                                .redemptionValue(new BigDecimal("100.32"))
                                .remainingProperty(false)
                                .build(),
                        WindUpModel.ShareClass.builder()
                                .id("common")
                                .paidUpCapital(BigDecimal.ONE)
                                .remainingProperty(true)
                                .build()))
                .shareholders(List.of(holder("parent", holding("preferred", 95), holding("common", 95))))
                .otherHolders(List.of(new WindUpModel.OtherHolder(
                        "other-0",
                        WindUpModel.Kind.INDIVIDUAL,
                        Map.of("preferred", BigDecimal.valueOf(5), "common", BigDecimal.valueOf(5)))))
                .build();
        var parent = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .windUp(WindUpModel.Facts.builder().cash(BigDecimal.ZERO).build())
                .build();

        var with = SubsidiaryWindUp.with(
                parent,
                subsidiary(facts),
                SubsidiaryWindUp.Holding.builder()
                        .share(new BigDecimal("0.95"))
                        .parent(true)
                        .build(),
                null);

        assertThat(java.util.Objects.requireNonNull(with.windUp()).cash()).isEqualByComparingTo("1995.60");
        assertThat(with.dividendsReceived()).isEmpty();
    }

    /**
     * A parent's loss on a subsidiary's shares, reduced by s. 112(3)(b) for tax, booked in full on its statements
     * (Schedule 1: amount A the statements' net income, line 111 "loss on disposal of assets", line 401 "gain on
     * disposal of assets per financial statements"; s. 112(3) is the Act's, which the books don't know). The
     * subsidiary, only cash, pays out $1,000 on its 100 common shares, $100 of paid-up capital: the excess, $900, a
     * non-eligible dividend (s. 84(2)). The parent's 40 shares, cost $600, are paid $400: its dividend $360, its capital
     * returned $40 (its proceeds, s. 54 "proceeds of disposition" (j)), a loss of $560 on the shares; less the $360
     * dividend received on them (s. 112(3)(b), the 365 days of s. 112(3.01)(b) not established), $200. So the holder's
     * line: a $200 loss, $360 taken off it. The parent's Schedule 1: A the $360 dividend less the $560 loss, -$200;
     * line 111 $560, line 401 nil; C $360, the dividend (deducted at T2 line 320); Schedule 6 a $200 capital loss.
     * The same where the subsidiary lists no classes, the parent's cost given on its holding.
     */
    @Test
    void aParentsLossOnTheSharesBookedInFull() {
        var facts = WindUpModel.Facts.builder()
                .cash(new BigDecimal("1000"))
                .shareClasses(List.of(WindUpModel.ShareClass.builder()
                        .id("common")
                        .paidUpCapital(new BigDecimal("100"))
                        .issuedShares(BigDecimal.valueOf(100))
                        .build()))
                .shareholders(List.of(holder(
                        "parent",
                        holding("common", 40).toBuilder()
                                .adjustedCostBase(new BigDecimal("600"))
                                .build())))
                .build();
        var parent = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .windUp(WindUpModel.Facts.builder().cash(BigDecimal.ZERO).build())
                .build();
        var unlisted = WindUpModel.Facts.builder()
                .cash(new BigDecimal("1000"))
                .paidUpCapital(new BigDecimal("100"))
                .build();

        assertThat(model(facts))
                .containsEntry("WIND_UP.HOLDER.0.PAID_UP_CAPITAL", "40.00")
                .containsEntry("WIND_UP.HOLDER.0.DIVIDENDS", "360.00")
                .containsEntry("WIND_UP.HOLDER.0.GAIN", "-200.00")
                .containsEntry("WIND_UP.HOLDER.0.LESS_DIVIDENDS_RECEIVED", "360.00");
        for (var with : List.of(
                SubsidiaryWindUp.with(
                        parent,
                        subsidiary(facts),
                        SubsidiaryWindUp.Holding.builder()
                                .share(new BigDecimal("0.40"))
                                .build(),
                        null),
                SubsidiaryWindUp.with(
                        parent,
                        subsidiary(unlisted),
                        SubsidiaryWindUp.Holding.builder()
                                .share(new BigDecimal("0.40"))
                                .sharesAdjustedCostBase(new BigDecimal("600"))
                                .build(),
                        null))) {
            assertThat(with.statements().capitalGains()).isEqualByComparingTo("-200");
            assertThat(CorporateTaxModel.lines(CorporateTaxModel.file(with)))
                    .containsEntry("SCHEDULE_1.A", "-200.00")
                    .containsEntry("SCHEDULE_1.111", "560.00")
                    .containsEntry("SCHEDULE_1.401", "0.00")
                    .containsEntry("SCHEDULE_1.C", "360.00")
                    .containsEntry("SCHEDULE_6.Q", "200.00");
        }
    }

    private static CorporateTaxCase subsidiary(WindUpModel.Facts facts) {
        return CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .windUp(facts)
                .build();
    }

    private static WindUpModel.Facts one(String cash, String paidUpCapital, int... shares) {
        var holders = new java.util.ArrayList<WindUpModel.Holder>();
        for (int i = 0; i < shares.length; i++) {
            holders.add(holder("H" + i, holding("common", shares[i])));
        }
        return WindUpModel.Facts.builder()
                .cash(new BigDecimal(cash))
                .shareClasses(List.of(WindUpModel.ShareClass.builder()
                        .id("common")
                        .paidUpCapital(new BigDecimal(paidUpCapital))
                        .build()))
                .shareholders(holders)
                .build();
    }

    private static WindUpModel.Holder holder(String id, WindUpModel.Holding... holdings) {
        return WindUpModel.Holder.builder().id(id).holdings(List.of(holdings)).build();
    }

    private static WindUpModel.Holding holding(String shareClass, int shares) {
        return WindUpModel.Holding.builder()
                .shareClass(shareClass)
                .shares(BigDecimal.valueOf(shares))
                .adjustedCostBase(BigDecimal.ZERO)
                .build();
    }

    private static Map<String, String> model(WindUpModel.Facts facts) {
        var c = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .windUp(facts)
                .build();
        var lines = new LinkedHashMap<>(CorporateTaxModel.lines(CorporateTaxModel.file(c)));
        WindUpModel.holderFigures(CorporateTaxModel.file(c).windUp())
                .forEach((key, amount) ->
                        lines.put(key, key.endsWith(".SHARES") ? WindUpModel.shares(amount) : Amounts.cents(amount)));
        return lines;
    }
}
