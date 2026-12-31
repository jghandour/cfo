package com.jagsits.financial.personal.benefit.cpp.specification;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The model's disability pensions worked by hand from the Act, the model alone. */
class CppDisabilityModelTest implements WithAssertions {

    /**
     * s. 44(1)(b)(ii), (2)(a), (2.1), 13(1)(a): Alex, born 1976-05-22, reaches 18 in 1994-06 (s. 2(2)) and earns
     * $50,100, $48,801, $57,026 and $58,175 in 2012 to 2015, then $39,808.00 self-employed in 2025 and $877.50 in 2026.
     * A first disability, deemed 2016-10, pays from 2017-02 to 2024-08, so 2016-11 to 2024-08 are excluded (s. 49(c)).
     * A second is deemed 2026-05, s. 51.3 having Alex disabled from 2026-03. At 2026-03 (the late applicant's test),
     * the contributory period ends that month (s. 44(2)(b)(ii)): the last six years in it wholly or partly are 2026,
     * 2025, 2024 (September on), 2016 (to October), 2015 and 2014. 2026's self-employed earnings are prorated to its
     * three months (s. 13(1)(a)(ii)(B)), $219.38, under the exemption s. 44(2.1) prorates to them, 3,500 × 3/12 =
     * $875.00: no contributions. 2024 and 2016 have no earnings. Three of the six, so (2)(a)(i) fails; five years in
     * all, so (i.1) fails; and (ii) fails on 2026, a year after the first's cessation without contributions. At
     * 2026-05, 2026's $365.63 is under $1,458.33 likewise. No second disability pension.
     */
    @Test
    void selfEmployedEarningsAreProratedToTheMonthDisabled() {
        var earnings = Map.of(
                Year.of(2012), new BigDecimal("50100"),
                Year.of(2013), new BigDecimal("48801"),
                Year.of(2014), new BigDecimal("57026"),
                Year.of(2015), new BigDecimal("58175"));
        var c = CppModel.Case.builder()
                .birthDate(LocalDate.parse("1976-05-22"))
                .earnings(earnings)
                .selfEmployed(Map.of(
                        Year.of(2025), new BigDecimal("39808.00"),
                        Year.of(2026), new BigDecimal("877.50")))
                .disabilities(List.of(
                        CppModel.Disabled.of(YearMonth.parse("2016-10"), YearMonth.parse("2024-08")),
                        new CppModel.Disabled(
                                YearMonth.parse("2026-05"),
                                YearMonth.parse("2026-03"),
                                YearMonth.parse("2030-12"),
                                null)))
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2033))
                .build();
        var benefits = CppModel.disabilityBenefits(c, CppModel.Wages.of(c), YearMonth.parse("2036-06"), null);
        assertThat(benefits.getFirst().type()).isEqualTo(CppModel.BenefitType.DISABILITY_PENSION);
        assertThat(benefits.getLast().type()).isEqualTo(CppModel.BenefitType.NONE);
        assertThat(benefits.getLast().qualification()).isEqualTo(new CppModel.DisabilityQualification(26, 5, 3, false));
    }

    /**
     * s. 44(2)(a), (2)(b)(ii), 13(1)(a), 17(a), 19(a), 53(1)(b)(i)(B): Alex, born 1976-05-22, has three prior
     * contributed years (2023 to 2025) and is deemed disabled in 2026-04 (4 months in 2026). In 2026 Alex earns $2,000
     * of employment income ($500/mo Jan-Apr) and $6,000 of self-employment income (prorated 4/12 to $2,000, total
     * $4,000). With months after 2026-04 excluded from the onset year's Schedule 8 / contribution proration (4/12 of
     * $3,500 YBE = $1,166.67), base unadjusted pensionable earnings are $4,000 >= 4/12 of $7,400 ($2,466.67), so 2026
     * counts as the fourth year of the last six and Alex qualifies.
     */
    @Test
    void onsetYearMixedEarnerDisabilityMqpProratesSchedule8ToDeemedMonth() {
        var c = CppModel.Case.builder()
                .birthDate(LocalDate.parse("1976-05-22"))
                .earnings(Map.of(
                        Year.of(2023), new BigDecimal("30000"),
                        Year.of(2024), new BigDecimal("30000"),
                        Year.of(2025), new BigDecimal("30000")))
                .received(Map.of(
                        YearMonth.parse("2026-01"), new BigDecimal("500"),
                        YearMonth.parse("2026-02"), new BigDecimal("500"),
                        YearMonth.parse("2026-03"), new BigDecimal("500"),
                        YearMonth.parse("2026-04"), new BigDecimal("500")))
                .selfEmployed(Map.of(Year.of(2026), new BigDecimal("6000")))
                .disabilities(List.of(CppModel.Disabled.of(YearMonth.parse("2026-04"), null)))
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2026))
                .build();
        var benefit = CppModel.disabilityBenefits(c, CppModel.Wages.of(c), YearMonth.parse("2036-06"), null)
                .getFirst();
        assertThat(benefit.type()).isEqualTo(CppModel.BenefitType.DISABILITY_PENSION);
        assertThat(benefit.qualification()).isEqualTo(new CppModel.DisabilityQualification(33, 4, 4, true));
        assertThat(benefit.first()).isEqualTo(YearMonth.parse("2026-08"));
    }

    /**
     * s. 57(1.2)(c), 55.2(9): Alex, born 1985-04-20, earns $30,000 in each of 2010 to 2019, is deemed disabled in
     * 2026-02 and ceases to be in 2030-12, and dies in 2045-06 with no survivor, the retirement pension asked from
     * 2055-05. As the record stood in 2026-02, none of the last six years (2021 to 2026) has contributions: no
     * disability pension (s. 44(2)(a)). A division of 2022 to 2025 with a spouse earning $120,000 in each gives those
     * years $60,000: four of the six, so with it in the record a pension is payable from 2026-06 (s. 69) to 2030-12 (s.
     * 70(1)(a)). s. 55.2(9) pays it "in no case ... in respect of the month in which the division takes place or any
     * prior month". Taking place in 2035-03, after all its months, it is never paid: no disability pension received,
     * the death after 2024, the minimum qualifying period met on ten years (s. 44(3)(b)), no retirement pension before
     * the death and no survivor's pension, so $5,000 (s. 57(1.2)). Taking place in 2028-03, it is paid from 2028-04 to
     * 2030-12: received, so $2,500 (s. 57(1)(b)).
     */
    @Test
    void aDisabilityPensionADivisionMakesPayableOnlyForEarlierMonthsIsNotReceived() {
        YearMonth death = YearMonth.parse("2045-06");
        YearMonth asked = YearMonth.parse("2055-05");
        var never = alexDividedIn("2035-03");
        var paid = alexDividedIn("2028-03");

        assertThat(CppModel.disabilityBenefits(never, CppModel.Wages.of(never), asked, death))
                .singleElement()
                .extracting(CppModel.DisabilityBenefit::type)
                .isEqualTo(CppModel.BenefitType.NONE);
        assertThat(CppModel.deathBenefit(never, CppModel.Wages.of(never), death, asked, false))
                .isEqualByComparingTo("5000");

        var benefit = CppModel.disabilityBenefits(paid, CppModel.Wages.of(paid), asked, death)
                .getFirst();
        assertThat(benefit.type()).isEqualTo(CppModel.BenefitType.DISABILITY_PENSION);
        assertThat(benefit.first()).isEqualTo(YearMonth.parse("2028-04"));
        assertThat(benefit.last()).isEqualTo(YearMonth.parse("2030-12"));
        assertThat(CppModel.deathBenefit(paid, CppModel.Wages.of(paid), death, asked, false))
                .isEqualByComparingTo("2500");
    }

    /**
     * s. 49(c), 51(1)'s B, 13(1)(a), 55.2(9): Sam, born 1970-06-10, reaches 18 in 1988-07 and 65 in 2035-07 (s. 2(2)),
     * earns $30,000 in each of 1990 to 1999 (the YMPE's $28,900 in 1990) and nothing after. Deemed disabled in 2015-03,
     * ceasing to be in 2028-12: none of the last six years (2010 to 2015) has contributions, so no disability pension
     * on Sam's own record (s. 44(2)(a)). A division of 2010 to 2014 with a spouse earning $120,000 gives Sam half the
     * spouse's unadjusted pensionable earnings, the YMPE's, in each: five of the six, so with it a pension is payable
     * from 2015-07 (s. 69) to 2028-12 (s. 70(1)(a)). The retirement pension from 2035-07, at 65 (factor 1), wages flat
     * (the YMPE $76,700 from 2027, s. 18(2), so the MPEA for 2035 is $76,700). Its contributory period is 1988-07 to
     * 2035-06, 564 months (s. 49(b)(iii)). The ratios of unadjusted pensionable earnings to the YMPE: 1 for 1990,
     * 30,000/YMPE for 1991 to 1999, 0.5 for 2010 to 2014, 11.34577266739771202549... in all, each year's twelve months
     * at the ratio × MPEA/12 (s. 51(1), 52). No addition: none after 2018, and s. 51.1's six years before 2015 have none.
     * <ul>
     *   <li>The division taking place in 2030-03, after the pension's last month: s. 55.2(9) pays it for no month, so no
     *       month is excluded. 17% of 564 is 95.88, 96 months dropped (s. 48(4)), 468 left: 25% × 76,700 ×
     *       11.345772667... / 468 = $464.86.
     *   <li>Taking place in 2020-06, while Sam is disabled: paid from 2020-07 to 2028-12, so 2015-04 to 2028-12 are
     *       excluded, 165 months, 399 left; 17% is 67.83, 68 dropped, 331 left: $657.27.
     *   <li>The first, Sam dying in 2032-08 (before the pension, the division before the death): the survivor's basis
     *       on the period to the death (s. 49(b)(ii)), 530 months, none excluded; 17% is 90.1, 91 dropped, 439 left; the
     *       MPEA for 2032 (s. 58(3.3)(b)) $76,700: $495.57 (495.5699...).
     * </ul>
     */
    @Test
    void aDisabilityPensionADivisionMakesPayableExcludesMonthsOnlyWherePaid() {
        YearMonth start = YearMonth.parse("2035-07");
        var never = samDividedIn("2030-03");
        var wages = CppModel.Wages.of(never);
        assertThat(CppModel.disabilityBenefits(never, wages, start, null))
                .singleElement()
                .extracting(CppModel.DisabilityBenefit::type)
                .isEqualTo(CppModel.BenefitType.NONE);
        assertThat(CppModel.payable(never, wages, start, null).runs()).isEmpty();
        var neverPaid = CppModel.pension(never, wages, start);
        assertThat(List.of(neverPaid.base(), neverPaid.firstAdditional(), neverPaid.secondAdditional()))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("464.86"), BigDecimal.ZERO, BigDecimal.ZERO);

        var paid = samDividedIn("2020-06");
        assertThat(CppModel.payable(paid, wages, start, null).runs())
                .singleElement()
                .satisfies(run -> {
                    assertThat(run.first()).isEqualTo(YearMonth.parse("2020-07"));
                    assertThat(run.last()).isEqualTo(YearMonth.parse("2028-12"));
                    assertThat(run.excludes(YearMonth.parse("2015-04"))).isTrue();
                });
        var paidPension = CppModel.pension(paid, wages, start);
        assertThat(List.of(paidPension.base(), paidPension.firstAdditional(), paidPension.secondAdditional()))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("657.27"), BigDecimal.ZERO, BigDecimal.ZERO);

        var basis = CppModel.survivorBasis(never, wages, YearMonth.parse("2032-08"), start);
        assertThat(basis.base()).isEqualByComparingTo("495.57");
        assertThat(basis.first()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(basis.second()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    /**
     * s. 51(1)'s B (a), 55.2(9): Sam, born 1966-06-10, reaches 18 in 1984-07, 60 on 2026-06-10 and 65 in 2031-07 (s.
     * 2(2)), earns $30,000 in each of 1990 to 1999 (ratios 8.84577266739771202549... in all) and nothing after. Deemed
     * disabled in 2027-06, ceasing to be in 2029-12: none of 2022 to 2027 has contributions. A division of 2022 to 2025
     * with a spouse earning $120,000 gives Sam half the YMPE in each, four of the six (s. 44(2)(a)(i)); taking place in
     * 2028-03, the pension is paid from 2028-04 (s. 55.2(9)), where on the record divided throughout it would be from
     * 2027-10 (s. 69). The benefit "first became payable" in 2028, so C is the MPEA for 2028, (68,500 + 71,300 + 74,600 +
     * 76,700 × 2) / 5 = $73,560 (wages and prices flat, the YMPE $76,700 from 2027, E/F 1), not 2027's $71,540 or (b)'s $76,700 for
     * 2031; the disability pension's own G is 2028's too. The retirement pension from 2031-07: 1984-07 to 2031-06 is 564
     * months, 2027-07 to 2029-12 excluded (30, every one after the 60th birthday), 534 left; 17% is 90.78, 91 dropped,
     * 443 left; the ratios 10.84577266739771202549... with 2022 to 2025's 0.5 each: 25% × 73,560 × 10.845772667... / 443
     * = $450.23 ($437.87 on 2027's, $469.45 on (b)'s).
     */
    @Test
    void aDisabilityPensionADivisionMakesPayableFirstBecomesPayableAfterIt() {
        var spouse = new TreeMap<Year, BigDecimal>();
        for (int y = 2022; y <= 2025; y++) {
            spouse.put(Year.of(y), new BigDecimal("120000"));
        }
        var c = thirtyThousandIn1990s("1966-06-10")
                .disabilities(List.of(CppModel.Disabled.of(YearMonth.parse("2027-06"), YearMonth.parse("2029-12"))))
                .divisions(List.of(division(2022, 2025, spouse, "2028-03")))
                .build();
        var wages = CppModel.Wages.of(c);
        YearMonth start = YearMonth.parse("2031-07");
        var benefit = CppModel.disabilityBenefits(c, wages, start, null).getFirst();
        assertThat(benefit.type()).isEqualTo(CppModel.BenefitType.DISABILITY_PENSION);
        assertThat(benefit.first()).isEqualTo(YearMonth.parse("2028-04"));
        assertThat(benefit.last()).isEqualTo(YearMonth.parse("2029-12"));
        assertThat(java.util.Objects.requireNonNull(benefit.parts()).mpea()).isEqualByComparingTo("73560");
        var pension = CppModel.pension(c, wages, start);
        assertThat(pension.base()).isEqualByComparingTo("450.23");
    }

    /**
     * s. 44(2)(b)(iii), 55.2(9), 69: Sam, born 1970-06-10, earns $30,000 in each of 1990 to 1999 and in 2023. A first
     * disability, deemed 2015-03, ceasing 2022-12, qualifies only on a division of 2010 to 2014 with a spouse earning
     * $120,000 (half the YMPE to Sam in each). A second is deemed 2024-03.
     * <ul>
     *   <li>The division taking place in 2024-05, after the first's months: the first is never paid, so none of its
     *       months is excluded from the second's contributory period. Its last six years, 2019 to 2024, have
     *       contributions in 2023 alone: no second pension (s. 44(2)(a)(i)); nor (i.1), 16 years, nor (ii), no previous
     *       cessation.
     *   <li>Taking place in 2020-06: the first is paid from 2020-07 to 2022-12, so 2015-04 to 2022-12 are excluded;
     *       the last six years are 2024, 2023, 2015 (to March), 2014, 2013 and 2012, four with contributions: a second
     *       pension, from 2024-04, the month after the one deemed, Sam having received one within the five years
     *       before (s. 69(a)).
     * </ul>
     */
    @Test
    void anEarlierDisabilityNeverPaidExcludesNothingFromALatersPeriod() {
        YearMonth asked = YearMonth.parse("2035-07");
        var never = twoDisabilitiesDividedIn("2024-05");
        assertThat(CppModel.disabilityBenefits(never, CppModel.Wages.of(never), asked, null))
                .extracting(CppModel.DisabilityBenefit::type)
                .containsExactly(CppModel.BenefitType.NONE, CppModel.BenefitType.NONE);

        var paid = twoDisabilitiesDividedIn("2020-06");
        var benefits = CppModel.disabilityBenefits(paid, CppModel.Wages.of(paid), asked, null);
        assertThat(benefits)
                .extracting(CppModel.DisabilityBenefit::type)
                .containsExactly(CppModel.BenefitType.DISABILITY_PENSION, CppModel.BenefitType.DISABILITY_PENSION);
        assertThat(benefits.getFirst().first()).isEqualTo(YearMonth.parse("2020-07"));
        assertThat(benefits.getLast().first()).isEqualTo(YearMonth.parse("2024-04"));
    }

    /**
     * s. 44(1)(b), (2)(a), (b)(ii), 55.2(9), Regulations s. 54.2: Sam, born 1970-06-10, reaches 18 in 1988-07 (s. 2(2))
     * and earns $30,000 in each of 1990 to 1999; deemed disabled in 2016-03. A division of 2010 and 2011 with a spouse
     * earning $120,000 gives Sam half the YMPE in each. The contributory period is 1988-07 to 2016-03 (s. 44(2)(b)), 29
     * calendar years in it wholly or partly; on Sam's own record 10 with contributions, none of the last six (2011 to
     * 2016): no pension. With the division, 12 and one of the last six (2011): none either. Taking place in 2016-03,
     * the month deemed, the division is effective on its last day and its earnings attributed from 2016-04 (Regulations
     * s. 54.2(1), (2)): the record as it stood when Sam was deemed disabled is Sam's own, so the minimum qualifying
     * period counted is 29, 10, 0. Taking place in 2016-02, it is in the record then: 29, 12, 1.
     */
    @Test
    void theQualificationCountedIsTheRecordsInTheMonthDeemed() {
        var spouse = new TreeMap<Year, BigDecimal>();
        for (int y = 2010; y <= 2011; y++) {
            spouse.put(Year.of(y), new BigDecimal("120000"));
        }
        YearMonth asked = YearMonth.parse("2035-07");
        for (var tookPlace : List.of("2016-03", "2016-02")) {
            var c = thirtyThousandIn1990s("1970-06-10")
                    .disabilities(List.of(CppModel.Disabled.of(YearMonth.parse("2016-03"), null)))
                    .divisions(List.of(division(2010, 2011, spouse, tookPlace)))
                    .build();
            var qualification = tookPlace.equals("2016-03")
                    ? new CppModel.DisabilityQualification(29, 10, 0, false)
                    : new CppModel.DisabilityQualification(29, 12, 1, false);
            assertThat(CppModel.disabilityBenefits(c, CppModel.Wages.of(c), asked, null))
                    .as("taking place in %s", tookPlace)
                    .singleElement()
                    .satisfies(b -> {
                        assertThat(b.type()).isEqualTo(CppModel.BenefitType.NONE);
                        assertThat(b.qualification()).isEqualTo(qualification);
                    });
        }
    }

    private static CppModel.Case twoDisabilitiesDividedIn(String tookPlace) {
        var spouse = new TreeMap<Year, BigDecimal>();
        for (int y = 2010; y <= 2014; y++) {
            spouse.put(Year.of(y), new BigDecimal("120000"));
        }
        var c = thirtyThousandIn1990s("1970-06-10").build();
        var earnings = new TreeMap<>(c.earnings());
        earnings.put(Year.of(2023), new BigDecimal("30000"));
        return c.toBuilder()
                .earnings(earnings)
                .disabilities(List.of(
                        CppModel.Disabled.of(YearMonth.parse("2015-03"), YearMonth.parse("2022-12")),
                        CppModel.Disabled.of(YearMonth.parse("2024-03"), null)))
                .divisions(List.of(division(2010, 2014, spouse, tookPlace)))
                .build();
    }

    private static CppModel.Case.CaseBuilder thirtyThousandIn1990s(String born) {
        var earnings = new TreeMap<Year, BigDecimal>();
        for (int y = 1990; y <= 1999; y++) {
            earnings.put(Year.of(y), new BigDecimal("30000"));
        }
        return CppModel.Case.builder()
                .birthDate(LocalDate.parse(born))
                .earnings(earnings)
                .disabilities(List.of())
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2026));
    }

    private static CppModel.Division division(int from, int to, Map<Year, BigDecimal> spouse, String tookPlace) {
        return new CppModel.Division(
                Year.of(from),
                Year.of(to),
                LocalDate.parse("1965-01-01"),
                Map.copyOf(spouse),
                null,
                List.of(),
                YearMonth.parse(tookPlace));
    }

    private static CppModel.Case samDividedIn(String tookPlace) {
        var earnings = new TreeMap<Year, BigDecimal>();
        for (int y = 1990; y <= 1999; y++) {
            earnings.put(Year.of(y), new BigDecimal("30000"));
        }
        var spouse = new TreeMap<Year, BigDecimal>();
        for (int y = 2010; y <= 2014; y++) {
            spouse.put(Year.of(y), new BigDecimal("120000"));
        }
        return CppModel.Case.builder()
                .birthDate(LocalDate.parse("1970-06-10"))
                .earnings(earnings)
                .disabilities(List.of(CppModel.Disabled.of(YearMonth.parse("2015-03"), YearMonth.parse("2028-12"))))
                .divisions(List.of(new CppModel.Division(
                        Year.of(2010),
                        Year.of(2014),
                        LocalDate.parse("1969-01-01"),
                        Map.copyOf(spouse),
                        null,
                        List.of(),
                        YearMonth.parse(tookPlace))))
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2026))
                .build();
    }

    private static CppModel.Case alexDividedIn(String tookPlace) {
        var earnings = new TreeMap<Year, BigDecimal>();
        for (int y = 2010; y <= 2019; y++) {
            earnings.put(Year.of(y), new BigDecimal("30000"));
        }
        var spouse = new TreeMap<Year, BigDecimal>();
        for (int y = 2022; y <= 2025; y++) {
            spouse.put(Year.of(y), new BigDecimal("120000"));
        }
        return CppModel.Case.builder()
                .birthDate(LocalDate.parse("1985-04-20"))
                .earnings(earnings)
                .disabilities(List.of(CppModel.Disabled.of(YearMonth.parse("2026-02"), YearMonth.parse("2030-12"))))
                .divisions(List.of(new CppModel.Division(
                        Year.of(2022),
                        Year.of(2025),
                        LocalDate.parse("1984-01-01"),
                        Map.copyOf(spouse),
                        null,
                        List.of(),
                        YearMonth.parse(tookPlace))))
                .inflationRate(BigDecimal.ZERO)
                .asOfYear(Year.of(2026))
                .build();
    }
}
