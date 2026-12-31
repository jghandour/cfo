package com.jagsits.financial.personal.benefit.cpp.specification;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The model's retirement pension with a division's month, worked by hand from s. 46(4), (6), 55.2(9) and Regulations
 * s. 78.3, 78.4, the model alone. Alex, born 1960-05-10, reaches 65 in 2025-06 (s. 2(2)); earns the YMPE each year from
 * 18 to 2022 but none from 1990 to 1999 and 2003 to 2012, the years of two cohabitations: with Sam (1990 to 1999) and
 * with Kim (2003 to 2012), each earning the YMPE, so each division raises Alex's basic amount. P0 is the basic amount
 * (s. 46(1), each part to the cent) at the start without either division, P1 with Sam's, P2 with both: the model's own
 * parts, its arithmetic of the parts checked elsewhere; what is worked here is the factors and their weights.
 */
class CppDivisionModelTest implements WithAssertions {

    private static final LocalDate BORN = LocalDate.parse("1960-05-10");

    private static final CppModel.Wages WAGES = new CppModel.Wages(BigDecimal.ZERO);

    private static CppModel.Case alex(@Nullable String sam, @Nullable String kim, boolean withSam, boolean withKim) {
        var divisions = new ArrayList<CppModel.Division>();
        if (withSam) {
            divisions.add(division(WAGES, 1990, 1999, sam));
        }
        if (withKim) {
            divisions.add(division(WAGES, 2003, 2012, kim));
        }
        return alex(divisions);
    }

    /**
     * A division with Lee, who earned nothing in 2013 to 2015, years Alex earned the YMPE: it lowers Alex's basic amount.
     */
    private static CppModel.Division lee(@Nullable String tookPlace) {
        return new CppModel.Division(
                Year.of(2013),
                Year.of(2015),
                LocalDate.parse("1961-02-01"),
                Map.of(),
                null,
                List.of(),
                tookPlace == null ? null : YearMonth.parse(tookPlace));
    }

    private static CppModel.Case alex(List<CppModel.Division> divisions) {
        var earnings = new TreeMap<Year, BigDecimal>();
        for (int y = 1979; y <= 2022; y++) {
            if ((y < 1990 || y > 1999) && (y < 2003 || y > 2012)) {
                earnings.put(Year.of(y), WAGES.ympe(Year.of(y)));
            }
        }
        return CppModel.Case.builder()
                .birthDate(BORN)
                .earnings(earnings)
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2024))
                .divisions(divisions)
                .build();
    }

    private static CppModel.Division division(CppModel.Wages wages, int from, int to, @Nullable String tookPlace) {
        var spouse = new TreeMap<Year, BigDecimal>();
        for (int y = from; y <= to; y++) {
            spouse.put(Year.of(y), wages.ympe(Year.of(y)));
        }
        return new CppModel.Division(
                Year.of(from),
                Year.of(to),
                LocalDate.parse("1961-02-01"),
                Map.copyOf(spouse),
                null,
                List.of(),
                tookPlace == null ? null : YearMonth.parse(tookPlace));
    }

    private static CppModel.Pension pension(CppModel.Case c, String start) {
        return CppModel.pension(c, CppModel.Wages.of(c), YearMonth.parse(start));
    }

    /** The basic amount at the start: the parts' sum. */
    private static BigDecimal basic(CppModel.Case c, String start) {
        var p = pension(c, start);
        return p.base().add(p.firstAdditional()).add(p.secondAdditional());
    }

    /**
     * s. 46(6), the design's first example reworked: a start in 2027-06, 24 months after 65 (s. 78.4: F = 1 + 24 ×
     * 0.0070 = 1.168). Sam's division in 2026-06, after 65 and before the start: its increase P1 − P0 takes the factor
     * for the 12 months from it to the start alone, 1 + 12 × 0.0070 = 1.084; P0 the start's 1.168. With Kim's in
     * 2027-01 as well, in that order: Kim's increase P2 − P1 takes 1 + 5 × 0.0070 = 1.035. A division before 65 (2024-11)
     * is in the record at the start, at F. P0 $938.29, P1 $1,129.37, P2 $1,224.91: Sam's alone 1.168 × 938.29 + 1.084 ×
     * 191.08 = $1,303.05 (1,095.92272 + 207.13072); both 1,303.05344 + 1.035 × 95.54 = $1,401.94; Sam's before 65 1.168 ×
     * 1,129.37 = $1,319.10.
     */
    @Test
    void aDivisionAfter65BeforeTheStartTakesTheFactorFromItsMonth() {
        String start = "2027-06";
        BigDecimal p0 = basic(alex(null, null, false, false), start);
        BigDecimal p1 = basic(alex(null, null, true, false), start);
        BigDecimal p2 = basic(alex(null, null, true, true), start);
        assertThat(List.of(p0, p1, p2))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("938.29"), new BigDecimal("1129.37"), new BigDecimal("1224.91"));

        var one = pension(alex("2026-06", null, true, false), start);
        BigDecimal oneHand =
                new BigDecimal("1.168").multiply(p0).add(new BigDecimal("1.084").multiply(p1.subtract(p0)));
        assertThat(one.unrounded()).isEqualByComparingTo(oneHand);
        assertThat(one.nominal()).isEqualByComparingTo("1303.05");
        assertThat(one.factor().multiply(p1)).isCloseTo(oneHand, within(new BigDecimal("1E-20")));

        var two = pension(alex("2026-06", "2027-01", true, true), start);
        BigDecimal twoHand = oneHand.add(new BigDecimal("1.035").multiply(p2.subtract(p1)));
        assertThat(two.unrounded()).isEqualByComparingTo(twoHand);
        assertThat(two.nominal()).isEqualByComparingTo("1401.94");

        var before65 = pension(alex("2024-11", null, true, false), start);
        assertThat(before65.unrounded()).isEqualByComparingTo(new BigDecimal("1.168").multiply(p1));
        assertThat(before65.factor()).isEqualByComparingTo("1.168");
    }

    /**
     * s. 46(4), the design's second example reworked: a start in 2023-06, 24 months before 65 (s. 78.3: F1 = 1 − 24 ×
     * 0.0060 = 0.856), at P0. Sam's division in 2024-11: from 2024-12 (s. 55.2(9)) F2 is the factor of a pension
     * commencing then, 6 months before 65, 0.964, so 0.856 × P0 + 0.964 × (P1 − P0). Kim's in 2025-02: from 2025-03, F1
     * the start's factor again with P1 before it, and F2 for 2025-03, 3 months before 65, 0.982: 0.856 × P1 + 0.982 × (P2
     * − P1), Sam's 0.964 gone, as F1's "at the time the retirement pension first became payable" has it. The start's
     * pension and factor are F1's; the amount in pay changes in the months after. P0 $846.45, P1 $1,019.00, P2
     * $1,076.51 (in 2023's dollars): the start 0.856 × 846.45 = $724.56; from 2024-12 724.5612 + 0.964 × 172.55 =
     * 890.8994; from 2025-03 872.264 + 0.982 × 57.51 = 928.73882, each adjusted from 2023 (s. 45(2)).
     */
    @Test
    void aDivisionAfterTheStartChangesThePensionFromTheMonthAfter() {
        String start = "2023-06";
        BigDecimal p0 = basic(alex(null, null, false, false), start);
        BigDecimal p1 = basic(alex(null, null, true, false), start);
        BigDecimal p2 = basic(alex(null, null, true, true), start);
        assertThat(List.of(p0, p1, p2))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("846.45"), new BigDecimal("1019.00"), new BigDecimal("1076.51"));

        var p = pension(alex("2024-11", "2025-02", true, true), start);
        assertThat(p.factor()).isEqualByComparingTo("0.856");
        assertThat(p.unrounded()).isEqualByComparingTo(new BigDecimal("0.856").multiply(p0));
        assertThat(p.unroundedAt(YearMonth.parse("2024-11"))).isEqualByComparingTo(p.unrounded());
        BigDecimal afterSam =
                new BigDecimal("0.856").multiply(p0).add(new BigDecimal("0.964").multiply(p1.subtract(p0)));
        assertThat(p.nominal()).isEqualByComparingTo("724.56");
        assertThat(p.unroundedAt(YearMonth.parse("2024-12"))).isEqualByComparingTo(afterSam);
        assertThat(afterSam).isEqualByComparingTo("890.8994");
        assertThat(p.unroundedAt(YearMonth.parse("2025-02"))).isEqualByComparingTo(afterSam);
        BigDecimal afterKim =
                new BigDecimal("0.856").multiply(p1).add(new BigDecimal("0.982").multiply(p2.subtract(p1)));
        assertThat(p.unroundedAt(YearMonth.parse("2025-03"))).isEqualByComparingTo(afterKim);
        assertThat(afterKim).isEqualByComparingTo("928.73882");

        // In pay: the first month, each January, and the months after each division.
        var c = alex("2024-11", "2025-02", true, true);
        assertThat(CppModel.retirementInPay(c, p, YearMonth.parse("2025-12")).keySet())
                .containsExactly(
                        YearMonth.parse("2023-06"),
                        YearMonth.parse("2024-01"),
                        YearMonth.parse("2024-12"),
                        YearMonth.parse("2025-01"),
                        YearMonth.parse("2025-03"));
    }

    /**
     * s. 46(4) on a division that lowers the pension: no increase, so F1 on the lower basic amount from the month after.
     * Undoing Kim's division's direction: Alex earning the YMPE in Kim's years and Kim nothing, the division halves it.
     */
    @Test
    void aDivisionAfterTheStartThatLowersItTakesTheStartsFactor() {
        var wages = new CppModel.Wages(BigDecimal.ZERO);
        var earnings = new TreeMap<Year, BigDecimal>();
        for (int y = 1979; y <= 2022; y++) {
            earnings.put(Year.of(y), wages.ympe(Year.of(y)));
        }
        var poorer = new CppModel.Division(
                Year.of(2003), Year.of(2012), LocalDate.parse("1961-02-01"), Map.of(), null, List.of(), null);
        var base = CppModel.Case.builder()
                .birthDate(BORN)
                .earnings(earnings)
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2024));
        BigDecimal lower = basic(base.divisions(List.of(poorer)).build(), "2023-06");
        var p = pension(
                base.divisions(List.of(poorer.withTookPlace(YearMonth.parse("2024-11"))))
                        .build(),
                "2023-06");
        assertThat(p.unroundedAt(YearMonth.parse("2024-12")))
                .isEqualByComparingTo(new BigDecimal("0.856").multiply(lower));
    }

    /**
     * s. 46(6), each division its own: Sam's (raising) and Lee's (lowering) both take place in 2026-06, after 65, before
     * a start in 2027-06 (F = 1.168). Taken one at a time in the request's order, Sam's increase Ps − P0 takes 1.084
     * (12 months from it), Lee's decrease the start's 1.168, never netted into one change; listed the other way, Lee's
     * decrease comes first at 1.168 and Sam's increase over it, Psl − Pl, at 1.084.
     */
    @Test
    void divisionsAfter65InOneMonthAreEachTheirOwn() {
        String start = "2027-06";
        BigDecimal p0 = basic(alex(List.of()), start);
        BigDecimal ps = basic(alex(List.of(division(WAGES, 1990, 1999, null))), start);
        BigDecimal pl = basic(alex(List.of(lee(null))), start);
        BigDecimal psl = basic(alex(List.of(division(WAGES, 1990, 1999, null), lee(null))), start);
        assertThat(ps).isGreaterThan(p0);
        assertThat(pl).isLessThan(p0);
        assertThat(psl).isLessThan(ps);
        BigDecimal f = new BigDecimal("1.168");
        BigDecimal fromDivision = new BigDecimal("1.084");

        var samFirst = pension(alex(List.of(division(WAGES, 1990, 1999, "2026-06"), lee("2026-06"))), start);
        assertThat(samFirst.unrounded())
                .isEqualByComparingTo(f.multiply(p0)
                        .add(fromDivision.multiply(ps.subtract(p0)))
                        .add(f.multiply(psl.subtract(ps))));

        var leeFirst = pension(alex(List.of(lee("2026-06"), division(WAGES, 1990, 1999, "2026-06"))), start);
        assertThat(leeFirst.unrounded())
                .isEqualByComparingTo(
                        f.multiply(p0).add(f.multiply(pl.subtract(p0))).add(fromDivision.multiply(psl.subtract(pl))));
    }

    /**
     * s. 46(4) after an increase: a start in 2023-06 (F1 0.856); Sam's division in 2024-11 raises it, from 2024-12
     * 0.856 × P0 + 0.964 × (Ps − P0), the factor applicable after the increase that over Ps; Lee's in 2025-02 lowers
     * it, so s. 46(4) doesn't reach it and from 2025-03 that factor stays, on Psl (not F1 on Psl). Both in 2024-11:
     * two changes in one month, the second's from 2024-12.
     */
    @Test
    void aDivisionAfterTheStartThatLowersItKeepsTheFactorAnIncreaseGave() {
        String start = "2023-06";
        BigDecimal p0 = basic(alex(List.of()), start);
        BigDecimal ps = basic(alex(List.of(division(WAGES, 1990, 1999, null))), start);
        BigDecimal psl = basic(alex(List.of(division(WAGES, 1990, 1999, null), lee(null))), start);
        assertThat(ps).isGreaterThan(p0);
        assertThat(psl).isLessThan(ps);
        BigDecimal afterSam =
                new BigDecimal("0.856").multiply(p0).add(new BigDecimal("0.964").multiply(ps.subtract(p0)));
        BigDecimal afterLee = afterSam.multiply(psl).divide(ps, MathContext.DECIMAL128);

        var p = pension(alex(List.of(division(WAGES, 1990, 1999, "2024-11"), lee("2025-02"))), start);
        assertThat(p.unroundedAt(YearMonth.parse("2024-12"))).isEqualByComparingTo(afterSam);
        assertThat(p.unroundedAt(YearMonth.parse("2025-03"))).isCloseTo(afterLee, within(new BigDecimal("1E-20")));

        var oneMonth = pension(alex(List.of(division(WAGES, 1990, 1999, "2024-11"), lee("2024-11"))), start);
        assertThat(oneMonth.changes().keySet()).containsExactly(YearMonth.parse("2024-12"));
        assertThat(oneMonth.unroundedAt(YearMonth.parse("2024-12")))
                .isCloseTo(afterLee, within(new BigDecimal("1E-20")));
    }

    /**
     * s. 55.2(9), 55.1(1)(b)(ii): Alex dies 2024-03-10, before their pension (asked from 2027-06); Sam's division is in
     * the record (taken place 2015-04), Kim's takes place in 2025-09, on an application within three years of the death.
     * Jo, Alex's survivor (born 1962-08-01), is paid to 2025-09 on the record as it stood at the death, from 2025-10 on
     * the record as divided by Kim's too, "as though" throughout: each month the survivor's pension worked on that
     * record. The death benefit and the survivor's basis are the death's alone.
     */
    @Test
    void aDivisionAfterTheDeathChangesTheSurvivorsPensionFromTheMonthAfter() {
        var c = alex("2015-04", "2025-09", true, true);
        var atDeath = alex("2015-04", null, true, false);
        var divided = alex("2015-04", "2015-04", true, true);
        var wages = CppModel.Wages.of(c);
        var jo = CppModel.Survivor.builder()
                .birthDate(LocalDate.parse("1962-08-01"))
                .build();
        var died = LocalDate.parse("2024-03-10");
        var asked = YearMonth.parse("2027-06");
        var until = YearMonth.parse("2026-12");

        var paid = CppModel.survivorPension(c, wages, died, asked, jo, until);
        var before = CppModel.survivorPension(atDeath, wages, died, asked, jo, until);
        var after = CppModel.survivorPension(divided, wages, died, asked, jo, until);
        assertThat(paid)
                .isEqualTo(java.util.stream.Stream.concat(
                                before.stream().filter(p -> !p.month().isAfter(YearMonth.parse("2025-09"))),
                                after.stream().filter(p -> p.month().isAfter(YearMonth.parse("2025-09"))))
                        .toList());
        assertThat(paid.stream()
                        .filter(p -> p.month().equals(YearMonth.parse("2025-10")))
                        .findFirst()
                        .orElseThrow()
                        .monthly())
                .isGreaterThan(paid.stream()
                        .filter(p -> p.month().equals(YearMonth.parse("2025-09")))
                        .findFirst()
                        .orElseThrow()
                        .monthly());

        YearMonth death = YearMonth.from(died);
        assertThat(CppModel.survivorBasis(c, wages, death, asked))
                .isEqualTo(CppModel.survivorBasis(atDeath, wages, death, asked));
        assertThat(CppModel.deathBenefit(c, wages, death, asked, true))
                .isEqualByComparingTo(CppModel.deathBenefit(atDeath, wages, death, asked, true));
    }

    /**
     * s. 46(2): Alex, born 1960-05-10, earned the YMPE from 1979 to 2009 and 2020 to 2022, and received a disability
     * pension deemed 2009-12 ceasing 2019-12 (120 months excluded by reason of disability, 2010-01 to 2019-12).
     * <ul>
     *   <li>Pre-start division (start 2025-06, 564 months total, 444 contributory): Lee earned nothing in 1990 to 2004
     *       (took place 2005-06). Undivided base $1,387.08, divided base $1,123.24; s. 46(2) weights them
     *       (1,387.08 × 120 + 1,123.24 × 444) / 564 = $1,179.38.</li>
     *   <li>Post-start division (start 2023-06, F1 = 0.856, 540 months total, 420 contributory): Lee's division takes
     *       place 2024-11, reworking the pension from 2024-12. Undivided base $1,288.33, divided base $1,066.21;
     *       s. 46(2) yields (1,288.33 × 120 + 1,066.21 × 420) / 540 = $1,115.57, adjusted by F1 in 2024-12.</li>
     *   <li>Increasing division: with zero earnings in 1990 to 2004 and Sam earning the YMPE, the division increases
     *       the pension, so s. 46(2) does not apply and the full divided base is paid.</li>
     * </ul>
     */
    @Test
    void aFormerDisabilityRecipientGetsWeightedBaseProtectionWhenADivisionReducesThePension() {
        var earnings = new TreeMap<Year, BigDecimal>();
        for (int y = 1979; y <= 2022; y++) {
            if (y < 2010 || y > 2019) {
                earnings.put(Year.of(y), WAGES.ympe(Year.of(y)));
            }
        }
        var disability = List.of(CppModel.Disabled.of(YearMonth.parse("2009-12"), YearMonth.parse("2019-12")));
        var lee = new CppModel.Division(
                Year.of(1990),
                Year.of(2004),
                LocalDate.parse("1961-02-01"),
                Map.of(),
                null,
                List.of(),
                YearMonth.parse("2005-06"));
        var baseCase = CppModel.Case.builder()
                .birthDate(BORN)
                .earnings(earnings)
                .disabilities(disability)
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2024));

        // Pre-start division at 65 (2025-06)
        var undivided = baseCase.divisions(List.of()).build();
        var preStart = baseCase.divisions(List.of(lee)).build();
        YearMonth at65 = YearMonth.parse("2025-06");
        assertThat(CppModel.oneStart(undivided, WAGES, at65).base()).isEqualByComparingTo("1387.08");
        var modelPre = CppModel.oneStart(preStart, WAGES, at65);
        var enginePre = CppEngine.oneStartPension(preStart, at65);
        assertThat(modelPre.base()).isEqualByComparingTo("1179.38");
        assertThat(enginePre.base()).isEqualByComparingTo("1179.38");
        assertThat(enginePre.nominal()).isEqualByComparingTo(modelPre.nominal());

        // Post-start division (start 2023-06, division takes place 2024-11 -> reworked from 2024-12)
        YearMonth at63 = YearMonth.parse("2023-06");
        var postStart = baseCase.divisions(List.of(lee.withTookPlace(YearMonth.parse("2024-11"))))
                .build();
        var modelPost = CppModel.oneStart(postStart, WAGES, at63);
        var enginePost = CppEngine.oneStartPension(postStart, at63);
        assertThat(modelPost.base()).isEqualByComparingTo("1288.33");
        assertThat(enginePost.base()).isEqualByComparingTo("1288.33");
        var reworkedChange = modelPost.changes().get(YearMonth.parse("2024-12"));
        assertThat(reworkedChange).isNotNull();
        assertThat(reworkedChange.base()).isEqualByComparingTo("1115.57");
        assertThat(CppEngine.retirementInPay(postStart, at63, YearMonth.parse("2025-12")))
                .isEqualTo(CppModel.retirementInPay(postStart, modelPost, YearMonth.parse("2025-12")));

        // Increasing division: s. 46(2) does NOT apply
        var lowEarnings = new TreeMap<>(earnings);
        for (int y = 1990; y <= 2004; y++) {
            lowEarnings.remove(Year.of(y));
        }
        var sam = division(WAGES, 1990, 2004, "2005-06");
        var lowUndivided = baseCase.earnings(lowEarnings).divisions(List.of()).build();
        var lowDivided = baseCase.earnings(lowEarnings).divisions(List.of(sam)).build();
        var modelInc = CppModel.oneStart(lowDivided, WAGES, at65);
        var engineInc = CppEngine.oneStartPension(lowDivided, at65);
        assertThat(modelInc.base())
                .isGreaterThan(CppModel.oneStart(lowUndivided, WAGES, at65).base());
        assertThat(engineInc.base()).isEqualByComparingTo(modelInc.base());
        assertThat(engineInc.nominal()).isEqualByComparingTo(modelInc.nominal());
    }

    /**
     * ss. 53(2), 53.1(2), 53.2(2), 55.2(8)(c): in the year a spouse's retirement pension becomes payable mid-year
     * (2025-07, 6 months before retirement), their YBE ($1,750), YMPE ($35,650), and YAMPE ($40,600) are prorated by
     * 6/12, and all 6 pre-retirement months are divisible — no 6/12 halving of their pre-retirement UPE.
     * On $40,000 spouse earnings in 2025 (YMPE $71,300, YAMPE $81,200): spouse base/first UPE = $35,650, second UPE =
     * $4,350; split 50/50 gives Alex (born 1966-01-15, starting 2026-02 at 60, MPEA $69,180, F = 0.64, divisor 418)
     * $17,825 base/first ($10.34 base, $3.00 first additional) and $2,175 second ($1.47), nominal $9.48.
     */
    @Test
    void spouseRetirementPensionMidYearProratesMaximumsAndDividesFullPreRetirementUpe() {
        var division = new CppModel.Division(
                Year.of(2025),
                Year.of(2025),
                LocalDate.parse("1965-06-15"),
                Map.of(Year.of(2025), BigDecimal.valueOf(40_000)),
                YearMonth.parse("2025-07"),
                List.of(),
                YearMonth.parse("2025-12"));
        var c = CppModel.Case.builder()
                .birthDate(LocalDate.parse("1966-01-15"))
                .earnings(Map.of())
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2026))
                .divisions(List.of(division))
                .build();
        YearMonth start = YearMonth.parse("2026-02");
        var model = CppModel.oneStart(c, WAGES, start);
        var engine = CppEngine.oneStartPension(c, start);
        assertThat(List.of(model.base(), model.firstAdditional(), model.secondAdditional(), model.nominal()))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(
                        new BigDecimal("10.34"),
                        new BigDecimal("3.00"),
                        new BigDecimal("1.47"),
                        new BigDecimal("9.48"));
        assertThat(List.of(engine.base(), engine.firstAdditional(), engine.secondAdditional(), engine.nominal()))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(
                        new BigDecimal("10.34"),
                        new BigDecimal("3.00"),
                        new BigDecimal("1.47"),
                        new BigDecimal("9.48"));
    }
}
