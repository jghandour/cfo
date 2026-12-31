package com.jagsits.financial.personal.tax.specification;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.personal.CoupleCase;
import com.jagsits.financial.common.specification.personal.GiftCarryBackModel;
import com.jagsits.financial.common.specification.personal.LossCarryBackModel;
import com.jagsits.financial.common.specification.personal.PersonalTaxCase;
import com.jagsits.financial.common.specification.personal.PersonalTaxModel;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.Assume;
import com.jagsits.financial.common.specification.property.ForAll;
import com.jagsits.financial.common.specification.property.Property;
import com.jagsits.financial.common.specification.property.Provide;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Worked by hand from s. 111 and T1A before any engine ran. Each earlier year has $300,000 of salary: past the federal
 * top bracket's $253,414 indexed (s. 117(2)(e), 33%) and Ontario's $220,000 (Taxation Act, 2007 s. 8(1), 13.16%), its
 * Ontario tax past both surtax thresholds (s. 48: 20% and 36%, so each dollar of Ontario tax 1.56), the health premium
 * at its $900 and the credits fixed (the federal basic amount at its least past the top bracket). A dollar off its
 * taxable income is $0.33 + $0.1316 × 1.56 = $0.535296: $10,000 is $3,300 + $1,316 × 1.56 ($263.20 + $473.76 surtax),
 * $5,352.96, and $5,000 $1,650 + $658 + $131.60 + $236.88, $2,676.48.
 */
class LossCarryBackModelTest implements WithAssertions {

    private static final List<BigDecimal> NONE = List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

    /** T1A line 66270: 2027's $10,000 rental loss to 2026, deducted there whole (line 25200 left to the year). */
    @Test
    void aNonCapitalLossToOneYear() {
        var c = LossCarryBackModel.Case.single(
                rentalLoss(2027, "10000")
                        .nonCapitalLossCarriedBack(lines("10000", "0", "0"))
                        .build(),
                List.of(salaried(2026).build()));
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        var reassessed = LossCarryBackModel.reassessed(c);
        assertThat(reassessed).hasSize(1);
        assertThat(reassessed.getFirst().year()).isEqualTo(2026);
        assertThat(reassessed.getFirst().taxChange()).isEqualByComparingTo("-5352.96");
        // Division C: the earlier year's net income doesn't move.
        var after = LossCarryBackModel.reassessedYear(c, 0).people().getFirst();
        assertThat(PersonalTaxModel.netIncome(after))
                .isEqualByComparingTo(PersonalTaxModel.netIncome(salaried(2026).build()));
        assertThat(PersonalTaxModel.nonCapitalLossesClaimed(after)).isEqualByComparingTo("10000");
    }

    /** Lines 66270 and 66260: 2028's $10,000 loss split, $5,000 to 2027 and $5,000 to 2026; latest first. */
    @Test
    void aNonCapitalLossSplitAcrossTwoYears() {
        var c = LossCarryBackModel.Case.single(
                rentalLoss(2028, "10000")
                        .nonCapitalLossCarriedBack(lines("5000", "5000", "0"))
                        .build(),
                List.of(salaried(2026).build(), salaried(2027).build()));
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        var reassessed = LossCarryBackModel.reassessed(c);
        assertThat(reassessed).extracting(LossCarryBackModel.Reassessed::year).containsExactly(2027, 2026);
        assertThat(reassessed).allSatisfy(r -> assertThat(r.taxChange()).isEqualByComparingTo("-2676.48"));
    }

    /**
     * Line 66380: 2027's $20,000 capital loss, a $10,000 net capital loss (s. 38(b), half), to 2026, which had a
     * $30,000 gain ($15,000 taxable): s. 111(1.1)(a) deducts it against the gain at 2026's rate, the same half, so
     * $10,000 off its taxable income.
     */
    @Test
    void aNetCapitalLossToOneYear() {
        var c = LossCarryBackModel.Case.single(
                PersonalTaxCase.nothing()
                        .year(2027)
                        .capitalGains(new BigDecimal("-20000"))
                        .netCapitalLossCarriedBack(lines("10000", "0", "0"))
                        .build(),
                List.of(salaried(2026).capitalGains(new BigDecimal("30000")).build()));
        assertThat(LossCarryBackModel.netCapitalLoss(c.lossYear().returns().getFirst()))
                .isEqualByComparingTo("10000");
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        assertThat(LossCarryBackModel.reassessed(c).getFirst().taxChange()).isEqualByComparingTo("-5352.96");
    }

    /**
     * s. 111(2): dying in 2027 with no other income, the year's $10,000 net capital loss is left whole and goes back to
     * 2026, the year before the death, which had no gain: there it comes off any income, not the taxable capital gains
     * alone (s. 111(1.1) would deduct none of it), so $10,000 off.
     */
    @Test
    void aNetCapitalLossFromTheYearOfDeath() {
        var c = LossCarryBackModel.Case.single(
                PersonalTaxCase.nothing()
                        .year(2027)
                        .finalReturn(true)
                        .dateOfDeath(LocalDate.parse("2027-06-30"))
                        .capitalGains(new BigDecimal("-20000"))
                        .netCapitalLossCarriedBack(lines("10000", "0", "0"))
                        .build(),
                List.of(salaried(2026).build()));
        assertThat(LossCarryBackModel.netCapitalLoss(c.lossYear().returns().getFirst()))
                .isEqualByComparingTo("10000");
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        assertThat(LossCarryBackModel.reassessed(c).getFirst().taxChange()).isEqualByComparingTo("-5352.96");
    }

    /**
     * Under s. 70(2) and s. 111(8), the salary owed at death is the final return's income unless the separate return is
     * elected, so T1A's amount L is worked on the return as filed. A 2028 final return (died September 27) with a
     * $10,000 rental loss and $24,843.60 owed at death, $2,672.77 carried back to 2027: not elected, its income is
     * $24,843.60 less $10,000, $14,843.60, so it has no non-capital loss (L nil) and the carry-back is refused; elected,
     * the salary goes on the separate return, the final return's loss is $10,000 and the line stands.
     */
    @Test
    void theSalaryOwedAtDeathIsInTheLossYearUnlessElected() {
        var notElected = PersonalTaxCase.nothing()
                .year(2028)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2028-09-27"))
                .rentalIncome(new BigDecimal("-10000"))
                .employmentOwedAtDeath(new BigDecimal("24843.60"))
                .electsRightsOrThings(false)
                .nonCapitalLossCarriedBack(lines("2672.77", "0", "0"))
                .netCapitalLossCarriedBack(NONE)
                .build();
        var c = LossCarryBackModel.Case.single(
                notElected, List.of(salaried(2027).build()));
        assertThat(LossCarryBackModel.nonCapitalLoss(LossCarryBackModel.filed(notElected)))
                .isEqualByComparingTo("0");
        assertThat(LossCarryBackModel.refusals(c)).containsExactly("people[0].lossCarryback");
        var elected = notElected.toBuilder()
                .electsRightsOrThings(true)
                .finalReturnClaims(PersonalTaxExamplesTest.finalReturnClaims("0", "0", "0", "0"))
                .rightsOrThingsClaims(PersonalTaxExamplesTest.separateReturnClaims("0", "0", "0", "0", "0", "0"))
                .build();
        assertThat(LossCarryBackModel.nonCapitalLoss(LossCarryBackModel.filed(elected)))
                .isEqualByComparingTo("10000");
        assertThat(LossCarryBackModel.refusals(LossCarryBackModel.Case.single(
                        elected, List.of(salaried(2027).build()))))
                .isEmpty();
    }

    /**
     * Refused beside preceding years: line 66260 to 2025, which wasn't filed, alone; refused, it counts in no subtotal
     * held to amount L, so line 66270's $10,000 isn't past the $10,000 loss.
     */
    @Test
    void aCarryBackToAYearNotFiledAndPastTheLossIsRefused() {
        var c = LossCarryBackModel.Case.single(
                rentalLoss(2027, "10000")
                        .nonCapitalLossCarriedBack(lines("10000", "1", "0"))
                        .build(),
                List.of(salaried(2026).build()));
        assertThat(LossCarryBackModel.refusals(c))
                .containsExactly("people[0].lossCarryback.nonCapitalLossToSecondYear");
    }

    /**
     * Over the draws: a carry-back leaves every earlier year's net income as it was (Division C / Division E) and never
     * raises a reassessed person's tax, unless (a) the person filed a separate return of rights or things (ITA ss.
     * 70(2), 118.93; Ontario TA 2007 s. 8 para. 11) in the year before and the other spouse's gift carry-back raises
     * their claim, consuming unclaimed household gifts and shrinking s. 118.93's one-return total for left-out credits
     * (seed -2707382715717012816, try 33: person 1's 2026 tax rises $351.64; see {@link
     * #aReassessedYearsRowCountsItsSeparateReturnsTax}), (b) line 40427 (ITA s. 120.2(1)) falls — either because an
     * earlier reassessed year's s. 120.2(3) additional tax fell and shrank the carryover carried into a later preceding
     * year (s. 120.2(1)(a); see {@link #aCarryBackThatCutsMinimumTaxCarryoverRaisesALaterPrecedingYear}) or because a
     * federal-only credit increase (federal tuition carry-forward under s. 118.61(1) or spouse transfer under s. 118.8)
     * cuts line 40427 and with it Ontario's s. 15(4) carryover credit, (c) federal additional minimum tax (T1 line
     * 41700 less line 40600, s. 127.5) turns on — switching off Ontario LIFT (TA 2007 s. 21.1(2)(d)), Ontario tax
     * reduction (s. 20(9)(a)), Ontario minimum tax carryover (s. 15(2)), or regular Ontario FTC (s. 21(2) to s. 21(3))
     * (see {@link #aCarryBackThatTriggersMinimumTaxCanRaiseTheYearsOwnTax}) — or rises beside foreign tax (where s.
     * 127.54(2)(a)'s special foreign tax credit can fall faster than s. 127.51's minimum amount), or (d) Ontario
     * foreign tax credit (ON428 line 82) falls beside foreign tax because a loss carry-back shrinks s.
     * 126(1)(b)(ii)(A)(III)'s denominator and raises federal deductible FTC (cutting Ontario s. 21(2) D while federal
     * credit claimed is held down by TOSI, dividends or an explicit claim) or under AMT with U.S. social security state
     * tax (s. 21(3) C/I ratio).
     */
    @Property(tries = Tries.NORMAL)
    void aCarryBackNeverRaisesTheEarlierYearsTax(@ForAll("acceptedLossCarryBacks") LossCarryBackModel.Case c) {
        for (int offset = 0; offset < 3; offset++) {
            var before = LossCarryBackModel.precedingYear(c, offset);
            if (before != null) {
                var after = LossCarryBackModel.reassessedYear(c, offset).returns();
                for (int i = 0; i < after.size(); i++) {
                    assertThat(PersonalTaxModel.netIncome(after.get(i)))
                            .isEqualByComparingTo(
                                    PersonalTaxModel.netIncome(before.returns().get(i)));
                }
            }
        }
        var reassessed = LossCarryBackModel.reassessed(c);
        for (var r : reassessed) {
            int offset = c.lossYear().year() - r.year() - 1;
            if (r.rightsOrThingsTaxBefore() != null
                    && offset == 0
                    && reassessed.stream()
                            .anyMatch(o -> o.year() == r.year()
                                    && o.person() != r.person()
                                    && o.giftsClaimedAfter().compareTo(o.giftsClaimedBefore()) > 0)) {
                continue;
            }
            var beforeYear = requireNonNull(LossCarryBackModel.precedingYear(c, offset));
            var before = LossCarryBackModel.asFiled(c, beforeYear).returns().get(r.person());
            var after = LossCarryBackModel.reassessedYear(c, offset).returns().get(r.person());
            var beforeLines = PersonalTaxModel.compare(before);
            var afterLines = PersonalTaxModel.compare(after);
            BigDecimal before40427 = new BigDecimal(beforeLines.get("T1.40427"));
            BigDecimal after40427 = new BigDecimal(afterLines.get("T1.40427"));
            if (after40427.compareTo(before40427) < 0
                    && (after.minimumTaxCarryover().compareTo(before.minimumTaxCarryover()) < 0
                            || after.tuitionCarriedForward().compareTo(before.tuitionCarriedForward()) > 0
                            || after.transferFromSpouse().compareTo(before.transferFromSpouse()) > 0)) {
                continue;
            }
            BigDecimal beforeAmt = additionalMinimumTax(beforeLines);
            BigDecimal afterAmt = additionalMinimumTax(afterLines);
            boolean hasForeignTax = PersonalTaxModel.totalForeignTaxPaid(before).signum() > 0
                    || before.usSocialSecurityStateTaxPaid().signum() > 0;
            if ((beforeAmt.signum() == 0 && afterAmt.signum() > 0)
                    || (hasForeignTax && afterAmt.compareTo(beforeAmt) > 0)) {
                continue;
            }
            if (hasForeignTax
                    && new BigDecimal(afterLines.get("ON428.82")).compareTo(new BigDecimal(beforeLines.get("ON428.82")))
                            < 0
                    && ((afterAmt.signum() > 0
                                    && before.usSocialSecurityStateTaxPaid().signum() > 0)
                            || PersonalTaxModel.netCapitalLossesClaimed(after)
                                            .compareTo(PersonalTaxModel.netCapitalLossesClaimed(before))
                                    > 0
                            || PersonalTaxModel.nonCapitalLossesClaimed(after)
                                            .compareTo(PersonalTaxModel.nonCapitalLossesClaimed(before))
                                    > 0)) {
                continue;
            }
            assertThat(r.taxChange()).as(c::toString).isLessThanOrEqualTo(BigDecimal.ZERO);
        }
    }

    /** Federal additional minimum tax (ITA s. 127.5): T1 line 41700 less line 40600. */
    private static BigDecimal additionalMinimumTax(Map<String, String> lines) {
        return new BigDecimal(lines.get("T1.41700")).subtract(new BigDecimal(lines.get("T1.40600")));
    }

    /**
     * ITA ss. 120.2(1)(a), 120.2(3), 127.51, 127.52(1)(i)(i), 152(6)(c); Ontario TA 2007 ss. 15, 16, 19.2(3.1): 2026
     * has $10,000 of interest (regular tax nil) and $700,000 of gifted securities' gains (30%, $210,000 in ATI),
     * yielding $6,753.16 of federal AMT (20.5% of $220,000 less $181,440, less 50% of 14% × $16,452) and $1,663.58 of
     * Ontario AMT (5.05 / 20.5 of $6,753.16), $8,416.74 total. Carrying $20,000 of 2028 non-capital loss back to 2026
     * deducts $10,000 on line 25200 (regular tax still nil), cutting ATI by $5,000 (s. 127.52(1)(i)(i)), federal AMT by
     * $1,025.00 and Ontario AMT by $252.50 (-$1,277.50). That shrinks 2026's s. 120.2(3) additional tax carried into
     * 2027 ($6,753.16 to $5,728.16), raising 2027's tax on $300,000 of salary by $1,025.00 federal plus $252.50 × 1.56
     * ($393.90) Ontario = $1,418.90.
     */
    @Test
    void aCarryBackThatCutsMinimumTaxCarryoverRaisesALaterPrecedingYear() {
        var c = LossCarryBackModel.Case.single(
                rentalLoss(2028, "20000")
                        .nonCapitalLossCarriedBack(lines("0", "20000", "0"))
                        .build(),
                List.of(
                        PersonalTaxCase.nothing()
                                .year(2026)
                                .interest(new BigDecimal("10000"))
                                .giftedSecuritiesCapitalGains(new BigDecimal("700000"))
                                .build(),
                        salaried(2027)
                                .minimumTaxCarryovers(Map.of(2026, new BigDecimal("6753.16")))
                                .build()));
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        var reassessed = LossCarryBackModel.reassessed(c);
        assertThat(reassessed).extracting(LossCarryBackModel.Reassessed::year).containsExactly(2027, 2026);
        assertThat(reassessed.get(0).taxChange()).isEqualByComparingTo("1418.90");
        assertThat(reassessed.get(1).taxChange()).isEqualByComparingTo("-1277.50");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * ITA ss. 127.5, 127.51, 127.52(1)(i)(i); Ontario TA 2007 ss. 19.2(3.1), 20(9)(a), 21.1(2)(d): 2026 has $30,000 of
     * employment income (regular federal tax 14% × ($30,000 − $16,452 − $1,501) = $1,686.58; Ontario basic tax $859.06
     * wiped out by LIFT, plus $300 health premium = $1,986.58 total) and $552,400 of gifted securities' gains (30%,
     * $165,720 in ATI, minimum amount $1,670.69 < $1,686.58, so no AMT). Carrying $2,000 of 2027 non-capital loss back
     * cuts regular federal tax by $280.00 to $1,406.58 and minimum amount by 20.5% × 50% × $2,000 = $205.00 to
     * $1,465.69, turning federal s. 127.5 AMT on ($59.11). That switches off Ontario LIFT (s. 21.1(2)(d); tax reduction
     * under s. 20(9)(a) is also denied, though already nil here): Ontario basic tax ($758.06) plus Ontario AMT ($14.56)
     * plus $300 health premium jumps from $300.00 to $1,072.62, raising total 2026 tax by $551.73 ($1,986.58 to
     * $2,538.31).
     */
    @Test
    void aCarryBackThatTriggersMinimumTaxCanRaiseTheYearsOwnTax() {
        var c = LossCarryBackModel.Case.single(
                rentalLoss(2027, "2000")
                        .nonCapitalLossCarriedBack(lines("2000", "0", "0"))
                        .build(),
                List.of(PersonalTaxCase.nothing()
                        .year(2026)
                        .employmentIncome(new BigDecimal("30000"))
                        .giftedSecuritiesCapitalGains(new BigDecimal("552400"))
                        .build()));
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        var reassessed = LossCarryBackModel.reassessed(c);
        assertThat(reassessed).hasSize(1);
        assertThat(reassessed.getFirst().totalTaxBefore()).isEqualByComparingTo("1986.58");
        assertThat(reassessed.getFirst().totalTaxAfter()).isEqualByComparingTo("2538.31");
        assertThat(reassessed.getFirst().taxChange()).isEqualByComparingTo("551.73");
        assertThat(PersonalTaxComparisonTest.differences(c)).isEmpty();
    }

    /**
     * A final return's gifts carried back (s. 118.1(1) "total charitable gifts" (c)(i)(B)): Alex dies in 2027 with
     * $90,000 of own gifts, $20,000 claimed on the final return; 2026, $300,000 of salary and no gifts, claimed nil as
     * assessed. 2026's line 34000 reassessed at $10,000, all of the year of death's: 14% of the first $200 and 33% of the
     * $9,800 above it, the taxable income past the top bracket by more (s. 118.1(3)), $28 + $3,234; Ontario's 5.05% and
     * 11.16% (Taxation Act, 2007 s. 9(21)), $10.10 + $1,093.68 = $1,103.78, with its surtax's 56%, $618.12 (each
     * surtax line to the cent, $220.76 + $397.36): $4,983.90 off. The final return keeps its $20,000 claim, its own gifts
     * $80,000 after.
     */
    @Test
    void aFinalReturnsGiftsGoBackToTheYearBefore() {
        var c = LossCarryBackModel.Case.single(
                diesIn2027()
                        .ownGifts(new BigDecimal("90000"))
                        .giftsClaim(new BigDecimal("20000"))
                        .giftsClaimedInYearBefore(new BigDecimal("10000"))
                        .build(),
                List.of(salaried(2026).giftsClaim(BigDecimal.ZERO).build()));
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        var reassessed = LossCarryBackModel.reassessed(c);
        assertThat(reassessed).hasSize(1);
        assertThat(reassessed.getFirst().year()).isEqualTo(2026);
        assertThat(reassessed.getFirst().taxChange()).isEqualByComparingTo("-4983.90");
        var refiled = LossCarryBackModel.lossYearRefiled(c).people().getFirst();
        assertThat(refiled.ownGifts()).isEqualByComparingTo("80000");
        assertThat(LossCarryBackModel.totalTax(refiled))
                .isEqualByComparingTo(
                        LossCarryBackModel.totalTax(c.lossYear().people().getFirst()));
    }

    /**
     * The year before's claim past what's left to claim: 2026 claimed $1,000 of its $6,000 of 2021's own gifts as
     * assessed; the $5,000 left, beyond 2027's reach (s. 118.1(1) "total charitable gifts" (c)(i)(A), the five years
     * before), go first (s. 118.1(2.1)), then the $70,000 of the year of death's own the final return leaves; $80,000
     * asked is filed as given, its last $4,000 of the gifts the final return claimed, whose $20,000 claim is cut to the
     * $16,000 left it (a gift deducted once). Past the $96,000 the year before may claim ($6,000 and $90,000),
     * refused; below its $1,000 as assessed, on a person not dying, and with no year before, too; pooled gifts said to be
     * theirs past the household's, refused.
     */
    @Test
    void theYearBeforesClaimTakesItsOwnEarlierGiftsFirstThenCutsTheFinalReturnsAndIsRefusedPastItsPool() {
        var yearBefore = salaried(2026)
                .ownGiftsCarriedForward(Map.of(2021, new BigDecimal("6000")))
                .giftsClaim(new BigDecimal("1000"))
                .build();
        var death = diesIn2027().ownGifts(new BigDecimal("90000")).giftsClaim(new BigDecimal("20000"));
        var c = LossCarryBackModel.Case.single(
                death.giftsClaimedInYearBefore(new BigDecimal("80000")).build(), List.of(yearBefore));
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        var after = LossCarryBackModel.reassessedYear(c, 0).people().getFirst();
        assertThat(after.giftsClaim()).isEqualByComparingTo("80000");
        var refiled = LossCarryBackModel.lossYearRefiled(c).people().getFirst();
        assertThat(refiled.ownGifts()).isEqualByComparingTo("16000");
        assertThat(refiled.giftsClaim()).isEqualByComparingTo("16000");
        String field = "people[0]." + GiftCarryBackModel.GIFTS_CLAIMED_IN_YEAR_BEFORE;
        assertThat(LossCarryBackModel.refusals(LossCarryBackModel.Case.single(
                        death.giftsClaimedInYearBefore(new BigDecimal("96000.01"))
                                .build(),
                        List.of(yearBefore))))
                .containsExactly(field);
        assertThat(LossCarryBackModel.refusals(LossCarryBackModel.Case.single(
                        death.giftsClaimedInYearBefore(new BigDecimal("999.99")).build(), List.of(yearBefore))))
                .containsExactly(field);
        assertThat(LossCarryBackModel.refusals(LossCarryBackModel.Case.single(
                        death.giftsClaimedInYearBefore(new BigDecimal("2000")).build(), List.of())))
                .containsExactly(field);
        assertThat(LossCarryBackModel.refusals(LossCarryBackModel.Case.single(
                        salaried(2027)
                                .giftsClaimedInYearBefore(new BigDecimal("2000"))
                                .giftsMadeByThem(new BigDecimal("1"))
                                .build(),
                        List.of(yearBefore))))
                .containsExactly(field, "people[0]." + GiftCarryBackModel.GIFTS_MADE_BY_THEM);
    }

    /**
     * Over the draws (docs/model/personal-tax.md, Readings, Gifts carried back and minimum tax): a final return's gifts
     * carried back never raise the year of death's tax where its claims are held, unless (a) a separate return of
     * rights or things in the year of death counts those unclaimed gifts in s. 118.93's one total (carrying them back
     * removes them from what one combined return could deduct under s. 118.1, shrinking left-out s. 118.93 credits:
     * seed 4146609332628613678, try 21), or (b) the year before's minimum tax carryover falls (s. 127.531(c) cuts its
     * minimum amount by 4/5 of the credit while regular tax is already at nil, reducing s. 120.2(3)'s additional tax
     * carried into the year of death). Not where a given claim takes gifts the year of death claimed: its claims are
     * then cut (Reading 3, a gift deducted once) and its tax can rise (the 20,000-case run's seed 388744129313363895:
     * a 2027 final return claiming $17,327.54 of its $147,111.57, the year before given $154,957.56, all of them; the
     * final return's claim cut to nil, its tax $750.00 to $7,641.34).
     */
    // The drawn households' own refusals (their claims, a refused one in twenty, and the losses' refused draws) and
    // the claims the carry-back moves leave under a tenth of the draws: the discard ratio lets a run through with one
    // draw kept in a hundred (at 40, a run that kept two failed as exhausted, 2026-12-14).
    @Property(tries = Tries.NORMAL, maxDiscardRatio = 100)
    void aGiftCarryBackNeverRaisesTheYearOfDeathsTax(@ForAll("giftCarryBacks") LossCarryBackModel.Case c) {
        Assume.that(LossCarryBackModel.refusals(c).isEmpty()
                && c.lossYear().refusals().isEmpty());
        var people = c.lossYear().people().stream()
                .map(p -> p.toBuilder().giftsClaimedInYearBefore(null).build())
                .toList();
        var couple = c.lossYear().couple();
        var without = c.toBuilder()
                .lossYear(
                        couple == null
                                ? LossCarryBackModel.Household.of(people.getFirst())
                                : LossCarryBackModel.Household.of(couple.withPeople(people.get(0), people.get(1))))
                .build();
        var with = LossCarryBackModel.lossYearRefiled(c).returns();
        var before = LossCarryBackModel.lossYearRefiled(without).returns();
        for (int i = 0; i < with.size(); i++) {
            Assume.that(!Boolean.TRUE.equals(with.get(i).electsRightsOrThings()));
            Assume.that(LossCarryBackModel.giftsClaimed(with.get(i))
                            .compareTo(LossCarryBackModel.giftsClaimed(before.get(i)))
                    == 0);
            Assume.that(
                    with.get(i).minimumTaxCarryover().compareTo(before.get(i).minimumTaxCarryover()) >= 0);
        }
        for (int i = 0; i < with.size(); i++) {
            assertThat(LossCarryBackModel.totalTax(with.get(i)))
                    .as(c::toString)
                    .isLessThanOrEqualTo(LossCarryBackModel.totalTax(before.get(i)));
        }
    }

    /**
     * s. 118.93 with gifts carried back from a year of death electing a separate return of rights or things (seed
     * 4146609332628613678, try 21): unclaimed gifts of the year of death enlarge what one combined return could deduct
     * under s. 118.1, raising s. 118.93's one total for left-out credits on the two returns. Carrying those unclaimed
     * gifts back to the year before removes them from the year of death's pool (s. 118.1(1)), shrinking s. 118.93's
     * total and raising the year of death's tax even though its own gift claims stay unchanged.
     */
    @Test
    void carryingUnclaimedGiftsBackLowersRightsOrThingsOneTotal() {
        var baseDeath = diesIn2027()
                .employmentIncome(new BigDecimal("15000"))
                .eiPremiums(new BigDecimal("500"))
                .employmentOwedAtDeath(new BigDecimal("25000"))
                .electsRightsOrThings(true)
                .ownGiftsCarriedForward(Map.of(2026, new BigDecimal("800")))
                .ownGifts(new BigDecimal("50000"))
                .giftsClaim(new BigDecimal("500"))
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .giftsClaimed(new BigDecimal("300"))
                        .ontarioMedicalExpenses(new BigDecimal("5000"))
                        .build())
                .medicalExpenses(new BigDecimal("10000"));
        var yearBefore = salaried(2026).giftsClaim(BigDecimal.ZERO).build();
        var without = LossCarryBackModel.Case.single(baseDeath.build(), List.of(yearBefore));
        var with = LossCarryBackModel.Case.single(
                baseDeath.giftsClaimedInYearBefore(new BigDecimal("50000")).build(), List.of(yearBefore));
        assertThat(LossCarryBackModel.refusals(with)).isEmpty();
        var rBefore = LossCarryBackModel.lossYearRefiled(without).returns().getFirst();
        var rWith = LossCarryBackModel.lossYearRefiled(with).returns().getFirst();
        assertThat(LossCarryBackModel.giftsClaimed(rWith))
                .isEqualByComparingTo(LossCarryBackModel.giftsClaimed(rBefore));
        assertThat(LossCarryBackModel.totalTax(rWith)).isGreaterThan(LossCarryBackModel.totalTax(rBefore));
        assertThat(LossCarryBackModel.reassessed(with).getFirst().taxChange()).isLessThan(BigDecimal.ZERO);
    }

    /**
     * Two dying in the year (docs/model/personal-tax.md, Conventions, the year of death's claims cut by what went back;
     * F3, the 20,000-case run's seed 4440183625752695303): the dying draw on the year's pool in the request's order,
     * each leaving what the dying after them claim past their own. Alex's $160,336.19 takes the whole $158,109.46 pool
     * (Sam's $1,165.41 is within Sam's own $114,499.80) and $2,226.73 of Alex's own; the $80,631.48 given back takes the
     * $76,828.00 of Alex's own left, then the $2,226.73 claimed and $1,576.75 of the pool: Alex's claim is cut by
     * $3,803.48 to $156,532.71, Sam's stands.
     */
    @Test
    void twoDyingDrawOnThePoolInTheRequestsOrder() {
        var alex = PersonalTaxCase.nothing()
                .year(2027)
                .age(70)
                .pensionIncome(new BigDecimal("400000"))
                .donations(new BigDecimal("158109.46"))
                .giftsMadeByThem(new BigDecimal("158109.46"))
                .ownGifts(new BigDecimal("79054.73"))
                .giftsClaim(new BigDecimal("160336.19"))
                .giftsClaimedInYearBefore(new BigDecimal("80631.48"))
                .build();
        var sam = PersonalTaxCase.nothing()
                .year(2027)
                .age(70)
                .pensionIncome(new BigDecimal("40000"))
                .ownGifts(new BigDecimal("114499.80"))
                .giftsClaim(new BigDecimal("1165.41"))
                .build();
        var c = LossCarryBackModel.Case.builder()
                .lossYear(LossCarryBackModel.Household.of(new CoupleCase(
                        alex,
                        sam,
                        BigDecimal.ZERO,
                        false,
                        null,
                        null,
                        false,
                        false,
                        false,
                        false,
                        LocalDate.parse("2027-05-01"),
                        true,
                        false,
                        null,
                        false,
                        null,
                        LocalDate.parse("2027-12-16"))))
                .precedingYears(List.of(LossCarryBackModel.Household.of(couple(
                        salaried(2026).giftsClaim(BigDecimal.ZERO).build(),
                        salaried(2026).giftsClaim(BigDecimal.ZERO).build()))))
                .build();
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        var refiled = LossCarryBackModel.lossYearRefiled(c).people();
        assertThat(refiled.get(0).giftsClaim()).isEqualByComparingTo("156532.71");
        assertThat(refiled.get(1).giftsClaim()).isEqualByComparingTo("1165.41");
    }

    /**
     * F10 (the 20,000-case run's seed 6486922712988044624): one who died in a preceding year has no carry-back, so their
     * claim, refused on its own, takes nothing of the year before's pool. Alex, dead in 2026, asks $5,000 of 2027's
     * $5,000 pool; Sam's $15,000 (Sam's own $10,000 of 2028 and the pool) stands.
     */
    @Test
    void aClaimOfOneWhoDiedBeforeTakesNothingOfTheOthers() {
        var alex = PersonalTaxCase.nothing()
                .year(2028)
                .age(70)
                .pensionIncome(new BigDecimal("40000"))
                .ownGifts(new BigDecimal("1"))
                .giftsClaim(BigDecimal.ZERO)
                .giftsClaimedInYearBefore(new BigDecimal("5000"))
                .build();
        var sam = PersonalTaxCase.nothing()
                .year(2028)
                .age(70)
                .pensionIncome(new BigDecimal("40000"))
                .ownGifts(new BigDecimal("10000"))
                .giftsClaim(BigDecimal.ZERO)
                .giftsClaimedInYearBefore(new BigDecimal("15000"))
                .build();
        var c = LossCarryBackModel.Case.builder()
                .lossYear(LossCarryBackModel.Household.of(dying(alex, sam, "2028-05-01", "2028-11-01")))
                .precedingYears(List.of(
                        LossCarryBackModel.Household.of(couple(
                                salaried(2027)
                                        .donations(new BigDecimal("5000"))
                                        .giftsClaim(BigDecimal.ZERO)
                                        .build(),
                                salaried(2027).giftsClaim(BigDecimal.ZERO).build())),
                        LossCarryBackModel.Household.of(
                                dying(salaried(2026).build(), salaried(2026).build(), "2026-06-01", null))))
                .build();
        assertThat(LossCarryBackModel.refusals(c))
                .contains("people[0]." + GiftCarryBackModel.GIFTS_CLAIMED_IN_YEAR_BEFORE)
                .doesNotContain("people[1]." + GiftCarryBackModel.GIFTS_CLAIMED_IN_YEAR_BEFORE);
    }

    private static CoupleCase dying(
            PersonalTaxCase first, PersonalTaxCase second, String death, @Nullable String survivorDeath) {
        return new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                LocalDate.parse(death),
                true,
                false,
                null,
                false,
                null,
                survivorDeath == null ? null : LocalDate.parse(survivorDeath));
    }

    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<LossCarryBackModel.Case> giftCarryBacks() {
        return PersonalTaxGenerators.giftCarryBacks();
    }

    private static PersonalTaxCase.PersonalTaxCaseBuilder diesIn2027() {
        return PersonalTaxCase.nothing()
                .year(2027)
                .age(70)
                .pensionIncome(new BigDecimal("40000"))
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2027-05-01"));
    }

    /**
     * The carry-backs as drawn ({@link PersonalTaxGenerators#lossCarryBacks}) that file: neither the carry-back nor
     * the loss year refused, and no election left open. About four in five draws are refused (a refused field drawn
     * on purpose in the households, the carry-back lines or the gifts), so the property takes those that file rather
     * than discard the rest.
     */
    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<LossCarryBackModel.Case> acceptedLossCarryBacks() {
        return PersonalTaxGenerators.lossCarryBacks().filter(LossCarryBackModelTest::files);
    }

    private static boolean files(LossCarryBackModel.Case c) {
        try {
            return LossCarryBackModel.refusals(c).isEmpty()
                    && c.lossYear().refusals().isEmpty();
        } catch (IllegalStateException open) {
            return false;
        }
    }

    /**
     * A couple each carrying back: in 2027 Alex's $10,000 rental loss (line 66270) and Sam's $5,000 (66270) to 2026, a
     * year each earned $300,000 (neither's figures reaching the other's: no spouse amount, no transfer). Alex's 2026
     * falls $5,352.96, Sam's $2,676.48, each their own.
     */
    @Test
    void aCoupleEachCarryingBack() {
        var c = LossCarryBackModel.Case.builder()
                .lossYear(LossCarryBackModel.Household.of(couple(
                        rentalLoss(2027, "10000")
                                .nonCapitalLossCarriedBack(lines("10000", "0", "0"))
                                .build(),
                        rentalLoss(2027, "5000")
                                .nonCapitalLossCarriedBack(lines("5000", "0", "0"))
                                .build())))
                .precedingYears(List.of(LossCarryBackModel.Household.of(
                        couple(salaried(2026).build(), salaried(2026).build()))))
                .build();
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        var reassessed = LossCarryBackModel.reassessed(c);
        assertThat(reassessed).extracting(LossCarryBackModel.Reassessed::person).containsExactly(0, 1);
        assertThat(reassessed.get(0).taxChange()).isEqualByComparingTo("-5352.96");
        assertThat(reassessed.get(1).taxChange()).isEqualByComparingTo("-2676.48");
    }

    /**
     * s. 111(1.1)(a) across a rate change: a stress case's 75% inclusion from 2027 makes 2027's $20,000 capital loss a
     * $15,000 net capital loss (line 66380 asks it all); 2026 takes it as a balance of 2027 at its 75%, and deducts it at
     * its own half, $15,000 × 0.5 / 0.75 = $10,000, against its $15,000 of taxable gains: $5,352.96 off.
     */
    @Test
    void aNetCapitalLossAcrossARateChange() {
        var change = new LossCarryBackModel.InclusionChange(2027, new BigDecimal("0.75"));
        var c = LossCarryBackModel.Case.builder()
                .lossYear(LossCarryBackModel.Household.of(change.applied(PersonalTaxCase.nothing()
                        .year(2027)
                        .capitalGains(new BigDecimal("-20000"))
                        .netCapitalLossCarriedBack(lines("15000", "0", "0"))
                        .build())))
                .precedingYears(List.of(LossCarryBackModel.Household.of(change.applied(
                        salaried(2026).capitalGains(new BigDecimal("30000")).build()))))
                .lawChange(change)
                .build();
        assertThat(LossCarryBackModel.netCapitalLoss(c.lossYear().returns().getFirst()))
                .isEqualByComparingTo("15000");
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        var after = LossCarryBackModel.reassessedYear(c, 0).people().getFirst();
        assertThat(after.netCapitalLosses()).containsOnlyKeys(2027);
        assertThat(after.netCapitalLosses().get(2027)).isEqualByComparingTo("15000");
        assertThat(PersonalTaxModel.netCapitalLossesLimit(after)).isEqualByComparingTo("10000");
        assertThat(LossCarryBackModel.reassessed(c).getFirst().taxChange()).isEqualByComparingTo("-5352.96");
    }

    /**
     * s. 111(1.1)(a), (3)(b)(ii) with two balances at different rates, a stress case's 75% from 2027: 2026, at the law's
     * half, has $5,000 of capital gains ($2,500 taxable), a 2024 balance of $1,000 at one-half and a 2027 one of $3,000
     * at 75% (a loss carried back), $1,000 + $3,000 × 0.5 / 0.75 = $3,000 at the year's rate. Line 25300 claims
     * $2,000.01: 2024's whole ($1,000), then $1,000.01 of 2027's, $1,000.01 × 0.75 / 0.5 = $1,500.015, $1,500.02 to the
     * cent; 2027 closes at $1,499.98. A cent past $3,000 is refused.
     */
    @Test
    void balancesAtTwoRatesOldestFirst() {
        var change = new LossCarryBackModel.InclusionChange(2027, new BigDecimal("0.75"));
        var year = change.applied(salaried(2026)
                .capitalGains(new BigDecimal("5000"))
                .netCapitalLosses(Map.of(2024, new BigDecimal("1000"), 2027, new BigDecimal("3000")))
                .netCapitalLossesClaim(new BigDecimal("2000.01"))
                .build());
        assertThat(PersonalTaxModel.netCapitalLossesLimit(year)).isEqualByComparingTo("3000");
        assertThat(PersonalTaxModel.refusals(year)).isEmpty();
        var lines = PersonalTaxModel.compare(year);
        assertThat(lines.get("T1.25300")).isEqualTo("2000.01");
        assertThat(lines.get(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD + ".2027"))
                .isEqualTo("1499.98");
        assertThat(lines).doesNotContainKey(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD + ".2024");
        assertThat(PersonalTaxModel.refusals(year.toBuilder()
                        .netCapitalLossesClaim(new BigDecimal("3000.01"))
                        .build()))
                .containsExactly(PersonalTaxModel.NET_CAPITAL_LOSSES_CLAIM);
        assertThat(PersonalTaxComparisonTest.differences(year)).isEmpty();
    }

    /**
     * s. 111(2)(b) the year before death, the same balances, no claim: (1.1)(a) deducts to the $2,500 of taxable gains,
     * 2024's $1,000 and $1,500 of 2027's at the year's rate ($2,250 of it at its own); (b) deducts the $750 left of
     * 2027's as it is (T4011: "readjust the loss that remains"), $3,250 in all, none carried forward.
     */
    @Test
    void balancesAtTwoRatesTheYearBeforeDeath() {
        var change = new LossCarryBackModel.InclusionChange(2027, new BigDecimal("0.75"));
        var year = change.applied(salaried(2026)
                .capitalGains(new BigDecimal("5000"))
                .netCapitalLosses(Map.of(2024, new BigDecimal("1000"), 2027, new BigDecimal("3000")))
                .diesNextYear(true)
                .build());
        assertThat(PersonalTaxModel.netCapitalLossesLimit(year)).isEqualByComparingTo("3250");
        var lines = PersonalTaxModel.compare(year);
        assertThat(lines.get("T1.25300")).isEqualTo("3250.00");
        assertThat(lines.keySet()).noneMatch(k -> k.startsWith(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD));
    }

    private static CoupleCase couple(PersonalTaxCase first, PersonalTaxCase second) {
        return new CoupleCase(
                first,
                second,
                BigDecimal.ZERO,
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                null,
                false,
                false,
                null,
                false,
                null,
                null);
    }

    /**
     * s. 152(6)(c) with s. 118.61(1): 2028's $10,000 loss to 2026 alone (line 66260), where $40,000 of interest and
     * $30,000 of tuition carried in leave federal tax nil, D the tax before tuition at 14% and the rest carried on.
     * $10,000 less taxable income, all in the lowest bracket, is $1,400 less of that tax, $10,000 less of D, so 2026
     * carries $10,000 more tuition into 2027 (its federal tax still nil). 2027's $300,000 salary uses all it carries in
     * (D its A, no Ontario tuition): $10,000 more at 14%, $1,400 less federal tax, Ontario's unchanged. 2027 is
     * reassessed though no loss goes to it.
     */
    @Test
    void aLaterYearTakesTheTuitionTheEarlierYearNowCarriesOn() {
        var c = LossCarryBackModel.Case.single(
                rentalLoss(2028, "10000")
                        .nonCapitalLossCarriedBack(lines("0", "10000", "0"))
                        .build(),
                List.of(
                        PersonalTaxCase.nothing()
                                .year(2026)
                                .interest(new BigDecimal("40000"))
                                .tuitionCarriedForward(new BigDecimal("30000"))
                                .build(),
                        salaried(2027).build()));
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        var reassessed = LossCarryBackModel.reassessed(c);
        assertThat(reassessed).extracting(LossCarryBackModel.Reassessed::year).containsExactly(2027, 2026);
        assertThat(reassessed.getFirst().taxChange()).isEqualByComparingTo("-1400.00");
        var before = PersonalTaxModel.compare(
                LossCarryBackModel.precedingYear(c, 1).people().getFirst());
        var after = PersonalTaxModel.compare(
                LossCarryBackModel.reassessedYear(c, 1).people().getFirst());
        assertThat(after.get("T1.42000")).isEqualTo("0.00").isEqualTo(before.get("T1.42000"));
        assertThat(new BigDecimal(after.get(PersonalTaxModel.TUITION_CARRIED_FORWARD))
                        .subtract(new BigDecimal(before.get(PersonalTaxModel.TUITION_CARRIED_FORWARD))))
                .isEqualByComparingTo("10000");
    }

    /**
     * The loss year's own return reads the year before as reassessed (s. 118.61(1) A): 2027's $10,000 loss to 2026,
     * the same 2026 as above, which now carries on $10,000 more tuition; 2027, with nothing but the loss, uses none of
     * it and carries it all on.
     */
    @Test
    void theLossYearTakesTheTuitionTheYearBeforeNowCarriesOn() {
        var c = LossCarryBackModel.Case.single(
                rentalLoss(2027, "10000")
                        .nonCapitalLossCarriedBack(lines("10000", "0", "0"))
                        .build(),
                List.of(PersonalTaxCase.nothing()
                        .year(2026)
                        .interest(new BigDecimal("40000"))
                        .tuitionCarriedForward(new BigDecimal("30000"))
                        .build()));
        var refiled = LossCarryBackModel.lossYearRefiled(c).people().getFirst();
        assertThat(refiled.tuitionCarriedForward()).isEqualByComparingTo("10000");
        assertThat(PersonalTaxModel.compare(refiled).get(PersonalTaxModel.TUITION_CARRIED_FORWARD))
                .isEqualTo("10000.00");
    }

    /**
     * T4037 ch. 5, Example 2's order, with s. 111(1.1)(b): $6,000 of net capital losses from 1984 and $7,000 from 2010
     * (1988's and 1990's rates out of scope), a pre-1986 balance of $5,275 ($6,000 less the $500 and $300 × 0.5/(2/3)
     * of capital gains deductions), $10,000 of taxable gains in 2026 and $80,000 of interest. (a) takes the oldest
     * first, all of 1984's and $4,000 of 2010's; (b) the least of $2,000, $5,275 and the $3,000 left: $2,000 more of
     * 2010's, line 25300 $12,000, 2010's $1,000 left. Next year's balance: $5,275 less the $6,000 claimed of 1984's,
     * nil. The year before death, s. 111(2)(b) instead: all $13,000.
     */
    @Test
    void aPre1986BalanceDeductsUpToTwoThousandOffOtherIncome() {
        var year = PersonalTaxCase.nothing()
                .year(2026)
                .interest(new BigDecimal("80000"))
                .capitalGains(new BigDecimal("20000"))
                .netCapitalLosses(Map.of(1984, new BigDecimal("6000"), 2010, new BigDecimal("7000")))
                .pre1986CapitalLossBalance(new BigDecimal("5275"))
                .build();
        var lines = PersonalTaxModel.compare(year);
        assertThat(lines.get("T1.25300")).isEqualTo("12000.00");
        assertThat(lines.get(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD + ".2010"))
                .isEqualTo("1000.00");
        assertThat(lines).doesNotContainKey(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD + ".1984");
        assertThat(lines.get(PersonalTaxModel.PRE_1986_CAPITAL_LOSS_BALANCE_CARRIED_FORWARD))
                .isEqualTo("0.00");
        assertThat(PersonalTaxModel.compare(year.toBuilder().diesNextYear(true).build())
                        .get("T1.25300"))
                .isEqualTo("13000.00");
        assertThat(PersonalTaxModel.refusals(year.toBuilder()
                        .pre1986CapitalLossBalance(new BigDecimal("6000.01"))
                        .build()))
                .containsExactly(PersonalTaxModel.PRE_1986_CAPITAL_LOSS_BALANCE);
    }

    /** s. 111(1.1)(b) with no gains: $5,000 of 1984's against $50,000 of interest, $2,000 deducted, $3,000 left. */
    @Test
    void aPre1986BalanceAgainstOtherIncomeAlone() {
        var lines = PersonalTaxModel.compare(PersonalTaxCase.nothing()
                .year(2026)
                .interest(new BigDecimal("50000"))
                .netCapitalLosses(Map.of(1984, new BigDecimal("5000")))
                .pre1986CapitalLossBalance(new BigDecimal("5000"))
                .build());
        assertThat(lines.get("T1.25300")).isEqualTo("2000.00");
        assertThat(lines.get(PersonalTaxModel.NET_CAPITAL_LOSSES_CARRIED_FORWARD + ".1984"))
                .isEqualTo("3000.00");
        assertThat(lines.get(PersonalTaxModel.PRE_1986_CAPITAL_LOSS_BALANCE_CARRIED_FORWARD))
                .isEqualTo("3000.00");
    }

    /**
     * T1A line 66270: 2027's $10,000 rental loss to 2026, which holds $4,000 of 2006's, twenty years before (s.
     * 111(1)(a)), claimed whole as last assessed (line 25200 $4,000, its last year). Reassessed, the 2027 balance is
     * deducted after 2006's (s. 111(3)(b)(i)); the claim took all it could, so it is raised by the line, $14,000:
     * $10,000 more off a taxable income past the top brackets, $5,352.96 less tax. Given as $4,000 the same.
     */
    @Test
    void aNonCapitalLossToAYearHoldingATwentyYearOldBalance() {
        var before = salaried(2026).nonCapitalLosses(Map.of(2006, new BigDecimal("4000")));
        for (var preceding : List.of(
                before.build(),
                before.nonCapitalLossesClaim(new BigDecimal("4000")).build())) {
            var c = LossCarryBackModel.Case.single(
                    rentalLoss(2027, "10000")
                            .nonCapitalLossCarriedBack(lines("10000", "0", "0"))
                            .build(),
                    List.of(preceding));
            assertThat(LossCarryBackModel.refusals(c)).isEmpty();
            assertThat(PersonalTaxModel.nonCapitalLossesClaimed(preceding)).isEqualByComparingTo("4000");
            assertThat(LossCarryBackModel.reassessed(c).getFirst().taxChange()).isEqualByComparingTo("-5352.96");
            var after = LossCarryBackModel.reassessedYear(c, 0).people().getFirst();
            assertThat(PersonalTaxModel.nonCapitalLossesClaimed(after)).isEqualByComparingTo("14000");
            assertThat(PersonalTaxModel.nonCapitalLossesExpired(after)).isEqualByComparingTo("0");
        }
    }

    /**
     * s. 111(2): Alex dies in 2027 with a pension of 40,000 and a capital loss of 80,000, the year's net capital loss
     * 40,000; the final return claims 15,000 of it, so R is 25,000 (T1A Part 5) and line 66380 takes all of it to
     * 2026, $1 more refused. 2026, the year before the death, had $300,000 of salary and its own capital loss of 20,000
     * (10,000 net), claimed whole as last assessed. There the 2027 loss is deducted after 2026's own (s.
     * 111(3)(b)(ii)), against any income: line 25300 10,000 + 25,000, taxable income 265,000, still past every top
     * bracket, so $25,000 × 0.535296 = $13,382.40 less tax.
     */
    @Test
    void theYearOfDeathsLossLeftByItsOwnClaimGoesBackAfterTheYearBeforesOwn() {
        var death = diesIn2027()
                .capitalGains(new BigDecimal("-80000"))
                .netCapitalLossForYearClaimed(new BigDecimal("15000"))
                .nonCapitalLossCarriedBack(NONE);
        var yearBefore = salaried(2026)
                .capitalGains(new BigDecimal("-20000"))
                .netCapitalLossForYearClaimed(new BigDecimal("10000"))
                .build();
        var c = LossCarryBackModel.Case.single(
                death.netCapitalLossCarriedBack(lines("25000", "0", "0")).build(), List.of(yearBefore));
        assertThat(LossCarryBackModel.netCapitalLoss(c.lossYear().returns().getFirst()))
                .isEqualByComparingTo("25000");
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        assertThat(LossCarryBackModel.reassessed(c).getFirst().taxChange()).isEqualByComparingTo("-13382.40");
        var after = LossCarryBackModel.reassessedYear(c, 0).people().getFirst();
        assertThat(PersonalTaxModel.netCapitalLossesClaimed(after)).isEqualByComparingTo("35000");
        assertThat(LossCarryBackModel.refusals(LossCarryBackModel.Case.single(
                        death.netCapitalLossCarriedBack(lines("25001", "0", "0"))
                                .build(),
                        List.of(yearBefore))))
                .containsExactly("people[0].lossCarryback");
    }

    /**
     * s. 164(6)(f): Alex dies in 2027 with own capital losses of 20,000 (10,000 allowable) and the estate's 20,000
     * transferred under (c) (10,000), claiming none of the year's own 20,000 net capital loss on the final return. Its
     * T1A lines may take min(N − c, O) = min(20,000, 10,000): 10,000 to 2026 stands, off any income there (s.
     * 111(2)), $5,352.96 less tax; 10,000.01 is refused.
     */
    @Test
    void theEstatesTransferredLossesNeverGoBackToTheYearBefore() {
        var death = diesIn2027()
                .capitalGains(new BigDecimal("-20000"))
                .capitalLossesTransferred(new BigDecimal("20000"))
                .netCapitalLossForYearClaimed(BigDecimal.ZERO)
                .nonCapitalLossCarriedBack(NONE);
        var c = LossCarryBackModel.Case.single(
                death.netCapitalLossCarriedBack(lines("10000", "0", "0")).build(),
                List.of(salaried(2026).build()));
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        assertThat(LossCarryBackModel.reassessed(c).getFirst().taxChange()).isEqualByComparingTo("-5352.96");
        assertThat(LossCarryBackModel.refusals(LossCarryBackModel.Case.single(
                        death.netCapitalLossCarriedBack(lines("10000.01", "0", "0"))
                                .build(),
                        List.of(salaried(2026).build()))))
                .containsExactly("people[0].lossCarryback");
    }

    /**
     * s. 70(2), s. 118.93, s. 152(6)(c): a reassessed year's row gives its separate return's tax, the change across
     * both returns. 2025: Sam, 45, dies with $80,000 of interest and $60,000 of salary owed on a separate return,
     * $30,000 of medical expenses left out on both returns, both gifts claims nil; the household's $20,000 of gifts
     * unclaimed. As assessed, one return's total counts the gifts' credit room, so each return claims the deceased's
     * own line 33200, $27,600 ($30,000 less 3% of the final return's $80,000). Each line to the cent as its form
     * writes it. The final return: federal $8,319.38 and $4,638.13 (14.5% of $57,375, 20.5% of $22,625) less
     * $6,340.71 (14.5% of $16,129 and $27,600), $6,616.80; Ontario $2,670.74 and $2,480.93 (5.05% of $52,886, 9.15% of
     * $27,114) less $2,037.52 (5.05% of $12,747 and $27,600), $3,114.15, and the $750 health premium: $10,480.95. The
     * separate return: $8,319.38 and $538.13 (20.5% of $2,625) less $6,340.71, $2,516.80; Ontario $2,670.74 and $650.93
     * (9.15% of $7,114) less $2,037.52, $1,284.15, no premium (s. 24(5)): $3,800.95.
     *
     * <p>Alex dies in 2026 and claims $22,000 in 2025: the household's $20,000 first (s. 118.1(2.1)), then $2,000 of
     * 2026's own. Sam's one return could now deduct none of the gifts, so the total is the listed lines' alone:
     * federally line 33200 on one return's income, $27,166 ($30,000 less $2,834), and the $1,471 Canada employment
     * amount, $28,637; Ontario's $27,115 ($30,000 less $2,885). The final return's line 33200 stays $27,600 federally
     * and falls to $27,115 in Ontario, its credits $2,013.03, $24.49 more tax: $10,505.44. The separate return is left
     * $1,037 federally and none in Ontario: $8,857.51 less $2,489.07 (14.5% of $17,166), $6,368.44, and $3,321.67 less
     * $643.72 (5.05% of $12,747), $2,677.95: $9,046.39. Sam's change is $24.49 and $5,245.44, $5,269.93.
     */
    @Test
    void aReassessedYearsRowCountsItsSeparateReturnsTax() {
        var alex = PersonalTaxCase.nothing()
                .year(2026)
                .age(45)
                .finalReturn(true)
                .dateOfDeath(LocalDate.parse("2026-07-18"))
                .interest(new BigDecimal("60000"))
                .ownGifts(new BigDecimal("3000"))
                .giftsClaim(BigDecimal.ZERO)
                .giftsClaimedInYearBefore(new BigDecimal("22000"))
                .build();
        var sam = PersonalTaxCase.nothing()
                .year(2025)
                .age(45)
                .interest(new BigDecimal("80000"))
                .employmentOwedAtDeath(new BigDecimal("60000"))
                .electsRightsOrThings(true)
                .medicalExpenses(new BigDecimal("30000"))
                .giftsClaim(BigDecimal.ZERO)
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .giftsClaimed(BigDecimal.ZERO)
                        .build())
                .build();
        var yearBefore = new CoupleCase(
                PersonalTaxCase.nothing()
                        .year(2025)
                        .age(45)
                        .interest(new BigDecimal("100000"))
                        .donations(new BigDecimal("20000"))
                        .giftsClaim(BigDecimal.ZERO)
                        .build(),
                sam,
                BigDecimal.ZERO,
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                LocalDate.parse("2025-07-18"),
                false,
                false,
                null,
                false,
                null,
                null);
        var c = LossCarryBackModel.Case.builder()
                .lossYear(LossCarryBackModel.Household.of(alex))
                .precedingYears(List.of(LossCarryBackModel.Household.of(yearBefore)))
                .build();
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        var reassessed = LossCarryBackModel.reassessed(c);
        assertThat(reassessed).extracting(LossCarryBackModel.Reassessed::person).containsExactly(0, 1);
        assertThat(reassessed.get(0).rightsOrThingsTaxBefore()).isNull();
        assertThat(reassessed.get(0).rightsOrThingsTaxAfter()).isNull();
        var row = reassessed.get(1);
        assertThat(row.totalTaxBefore()).isEqualByComparingTo("10480.95");
        assertThat(row.totalTaxAfter()).isEqualByComparingTo("10505.44");
        assertThat(row.rightsOrThingsTaxBefore()).isEqualByComparingTo("3800.95");
        assertThat(row.rightsOrThingsTaxAfter()).isEqualByComparingTo("9046.39");
        assertThat(row.taxChange()).isEqualByComparingTo("5269.93");
    }

    /**
     * The 100-case run's try 81, seed -5724670361104974372, at its smallest: in 2026 Sam dies (July 18), $80,000 of
     * pension and $10,000 of salary owed at death on a separate return (s. 70(2)), disabled; Sam's final return claims
     * the household's $5,000 of 2026 gifts (line 34000, $5,000; the separate return's nil), its pension and disability
     * amounts left out, so filled within s. 118.93's one total, which counts the gifts' credit. Alex, $300,000 of
     * salary in 2026 and no claim, dies in 2027 with $90,000 of own gifts, $20,000 claimed on the final return, and
     * asks $10,000 for 2026. No gift of 2026 is left (the household's are deducted on Sam's return, s. 118.1(1) "total
     * charitable gifts": "to the extent it is not otherwise included in determining an amount that is deducted ... for
     * any taxation year"), so the $10,000 is all 2027's ((c)(i)(B)): Alex's 2026 falls $4,983.90, as {@link
     * #aFinalReturnsGiftsGoBackToTheYearBefore} works it (the same income and claim; Sam's income leaves no amount to
     * transfer, s. 118.8, and no spouse amount). Sam's returns keep the household's gifts and with them s. 118.93's
     * total: no line moves, no change in Sam's tax.
     */
    @Test
    void theYearBeforesRaiseLeavesTheGiftsTheDeceasedSpousesReturnsDeducted() {
        var alex = diesIn2027()
                .ownGifts(new BigDecimal("90000"))
                .giftsClaim(new BigDecimal("20000"))
                .giftsClaimedInYearBefore(new BigDecimal("10000"))
                .build();
        var sam = PersonalTaxCase.nothing()
                .year(2026)
                .age(70)
                .pensionIncome(new BigDecimal("80000"))
                .disability(true)
                .employmentOwedAtDeath(new BigDecimal("10000"))
                .electsRightsOrThings(true)
                .giftsClaim(new BigDecimal("5000"))
                .rightsOrThingsClaims(PersonalTaxCase.SeparateReturnClaims.builder()
                        .giftsClaimed(BigDecimal.ZERO)
                        .build())
                .build();
        var yearBefore = new CoupleCase(
                salaried(2026)
                        .donations(new BigDecimal("5000"))
                        .giftsClaim(BigDecimal.ZERO)
                        .build(),
                sam,
                BigDecimal.ZERO,
                false,
                null,
                null,
                false,
                false,
                false,
                false,
                LocalDate.parse("2026-07-18"),
                false,
                false,
                null,
                false,
                null,
                null);
        var c = LossCarryBackModel.Case.builder()
                .lossYear(LossCarryBackModel.Household.of(alex))
                .precedingYears(List.of(LossCarryBackModel.Household.of(yearBefore)))
                .build();
        assertThat(LossCarryBackModel.refusals(c)).isEmpty();
        var reassessed = LossCarryBackModel.reassessed(c);
        assertThat(reassessed).extracting(LossCarryBackModel.Reassessed::person).containsExactly(0, 1);
        assertThat(reassessed.get(0).giftsClaimedAfter()).isEqualByComparingTo("10000");
        assertThat(reassessed.get(0).taxChange()).isEqualByComparingTo("-4983.90");
        var row = reassessed.get(1);
        assertThat(row.giftsClaimedAfter()).isEqualByComparingTo("5000");
        assertThat(row.totalTaxAfter()).isEqualByComparingTo(row.totalTaxBefore());
        assertThat(row.rightsOrThingsTaxAfter()).isEqualByComparingTo(row.rightsOrThingsTaxBefore());
        assertThat(row.taxChange()).isEqualByComparingTo("0");
        assertThat(LossCarryBackModel.lossYearRefiled(c).people().getFirst().ownGifts())
                .isEqualByComparingTo("80000");
    }

    private static PersonalTaxCase.PersonalTaxCaseBuilder rentalLoss(int year, String loss) {
        return PersonalTaxCase.nothing()
                .year(year)
                .rentalIncome(new BigDecimal(loss).negate())
                .netCapitalLossCarriedBack(NONE);
    }

    private static PersonalTaxCase.PersonalTaxCaseBuilder salaried(int year) {
        return PersonalTaxCase.nothing().year(year).employmentIncome(new BigDecimal("300000"));
    }

    private static List<BigDecimal> lines(String first, String second, String third) {
        return List.of(new BigDecimal(first), new BigDecimal(second), new BigDecimal(third));
    }
}
