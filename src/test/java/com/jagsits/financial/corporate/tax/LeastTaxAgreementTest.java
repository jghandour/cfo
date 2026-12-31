package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.corporate.tax.CorporateTaxTestUtils.calculate;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.ByYear;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * {@code LEAST_TAX}'s agreement (s. 125(3)) on the engine alone (docs/testing.md, A calculator, complete, 10): for each
 * group the percentages it files are those worked by hand from the law; no agreement on a grid of column 5's
 * percentages (5% steps, 10% for three members; with the outside associates' given share, no more than 100% in all)
 * has a greater figure than the one filed, the figure the policy makes greatest (LeastTaxAgreement.saving: the tax the
 * percentages take off as the law works it on the unrounded limits, before the lines' whole-dollar rounding); and the
 * net tax as filed is never more than {@code LARGEST_INCOME_FIRST}'s. Where no agreement saves more than {@code
 * LARGEST_INCOME_FIRST}'s, that one is filed, percentage for percentage.
 *
 * <p>Then a sweep around the answer along the budget line: each pair of members, column 5's 0.01% steps moved from one
 * to the other up to 0.5% either way, none with a greater figure: the figure is exact, so no tolerance. (The net tax as
 * filed isn't what's swept: two agreements covering the same at each worth with different members' incomes save the
 * same, and can file net taxes apart by the lines' whole-dollar rounding, line 430, line 638 and the province's small
 * business deduction each under $0.50 from its exact figure a member.) Calendar 2026 in Ontario: each dollar of small
 * business income is worth 19% − 13% federally and 8.3% × 181/365 + 9.3% × 184/365 in Ontario.
 */
class LeastTaxAgreementTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    /** The sweep's reach either way of the answer, in column 5's steps of 0.01%: 0.5%. */
    private static final int SWEEP = 50;

    private final CorporateTaxNormalizer normalizer = CorporateTaxTestUtils.normalizer();
    private final ByYear<CorporateTaxTables> tables = CorporateTaxTestUtils.tables();
    private final ByProvince<ProvincialCorporateTax> provinces = CorporateTaxTestUtils.provinces();

    private static final CorporateTaxPolicy LARGEST_INCOME_FIRST = CorporateTaxPolicy.builder()
            .businessLimitAgreement(CorporateTaxPolicy.BusinessLimitAgreement.LARGEST_INCOME_FIRST)
            .build();

    /**
     * A member: its business income, its last year's adjusted aggregate investment income, where its taxation year
     * is short, its first day, and for a second year ending in the calendar year, its first one's business limit (s.
     * 125(5)(a)).
     */
    @Builder(toBuilder = true)
    private record Member(
            String id,
            long income,
            long investmentIncome,
            @Nullable LocalDate taxYearStart,
            @Nullable Long firstYearBusinessLimit) {}

    /** The outside associates: their given share, last year's investment income and taxable capital. */
    @Builder(toBuilder = true)
    private record Outside(Rate share, long investmentIncome, long taxableCapital) {}

    /**
     * The investment income grind reaches the federal limit and not Ontario's, outside associates at 30%: on 100%
     * line 428 is $400,000 (5 × $20,000 off), Ontario's $500,000. HoldCo's $250,000 is covered on Ontario's limit at
     * 50% and on line 428 at 62.5%, OpCo's $120,000 at 24% and 30%: Ontario's first, 50% and 20% fill the 70% left,
     * each still gaining on both. ({@code LARGEST_INCOME_FIRST} files 62.5% and 7.5%.)
     */
    @Test
    void theInvestmentIncomeGrindWithTheOutsideShareGiven() {
        assertTheLeast(
                List.of(member("holdco", 250_000), member("opco", 120_000)),
                Outside.builder().share(Rate.of("0.3")).investmentIncome(70_000).build(),
                List.of("0.5", "0.2"),
                5);
    }

    /**
     * Three members, the grind on the first's $70,000 of investment income, no outside associates: A's $300,000 is
     * covered on Ontario's limit at 60% and on line 428 at 75%, B's $150,000 at 30% and 37.5%, C has none. Both covered
     * on Ontario's (90%), the rest gains on line 428 alone, the same for each: the largest, A, takes it.
     */
    @Test
    void threeMembersOneWithNoIncome() {
        assertTheLeast(
                List.of(
                        member("a", 300_000).toBuilder()
                                .investmentIncome(70_000)
                                .build(),
                        member("b", 150_000),
                        member("c", 0)),
                null,
                List.of("0.7", "0.3", "0"),
                10);
    }

    /**
     * Both grinds, outside associates at 0% with $12,000,000 of taxable capital and $60,000 of investment income:
     * line 428 on 100% is $450,000 (the investment income's 10%, more than the capital's 5%), Ontario's $475,000 (the
     * capital's alone). X's $304,000 is covered on Ontario's at 64%, Y's $185,250 at 39%: X 64%, Y the other 36%.
     */
    @Test
    void bothGrindsWithTheOutsideAtNil() {
        assertTheLeast(
                List.of(member("x", 304_000), member("y", 185_250)),
                Outside.builder()
                        .share(Rate.ZERO)
                        .investmentIncome(60_000)
                        .taxableCapital(12_000_000)
                        .build(),
                List.of("0.64", "0.36"),
                5);
    }

    /** No grind, the limit short of the incomes: P's $420,000 is covered at 84%, Q takes the other 16%. */
    @Test
    void noGrindTheLimitShortOfTheIncomes() {
        assertTheLeast(List.of(member("p", 420_000), member("q", 85_000)), null, List.of("0.84", "0.16"), 5);
    }

    /** No grind, the limit past the incomes: each covered (40% and 20%), the largest takes the rest. */
    @Test
    void noGrindTheLimitPastTheIncomes() {
        assertTheLeast(List.of(member("p", 200_000), member("q", 100_000)), null, List.of("0.8", "0.2"), 5);
    }

    /**
     * No member has business income (the first a loss): no agreement saves anything, so {@code LARGEST_INCOME_FIRST}'s
     * is filed, the rest to the largest business income as it ranks them, the nil income before the loss: B's 100%.
     * The tie, not the request's order (the construction's own tie would give it to A).
     */
    @Test
    void noMemberWithBusinessIncomeFilesTheStatedAgreement() {
        var members = List.of(member("a", -50_000), member("b", 0));
        assertTheLeast(members, null, List.of("0", "1"), 50);
        assertTheStatedAgreement(members);
    }

    /**
     * Both members in a taxation year of 182 days (July 3 to December 31), so each one's limits are $249,315 on 100%
     * (s. 125(5)(b)), and each gains alike until its income is covered: P's $200,000 at 80.22%, Q's $150,000 at
     * 60.17%, together past 100%. Every agreement using the whole limit within each income saves the same: {@code
     * LARGEST_INCOME_FIRST}'s, worked on the full year's $500,000 (P 40%, Q 30%, the rest to P: 70% and 30%), as the
     * construction's (P first to its income, 80.21%, Q the rest). The tie files the old rule's. No grid: agreements
     * saving the same can differ by the lines' whole-dollar rounding.
     */
    @Test
    void anEqualSavingFilesTheStatedAgreement() {
        var start = LocalDate.parse("2026-07-03");
        var members = List.of(
                member("p", 200_000).toBuilder().taxYearStart(start).build(),
                member("q", 150_000).toBuilder().taxYearStart(start).build());
        var unagreed = new ArrayList<@Nullable Rate>();
        members.forEach(m -> unagreed.add(null));
        assertPercentages(calculate(request(members, null, unagreed)), members, List.of("0.7", "0.3"));
        assertTheStatedAgreement(members);
    }

    /**
     * A second year ending in the calendar year (July 1 to December 31, 184 days) whose first one was allocated
     * $50,000, 10% of the limit: s. 125(5)(a) gives it the lesser, so past 10% the agreement gives it nothing. Its
     * $400,000 of business income is the larger, but it counts as what 10% can cover: Full's $300,000 is covered at
     * 60%, Second takes its 10%, and the 30% left, which Second can't use, goes to Full: 10% and 90%. (Without the
     * bound the largest income first would give Second 80% and leave Full 20%, a third of its income.) The
     * construction gives the unused 30% to Second and saves the same, so the stated agreement is filed. Second's line
     * 410 is $50,000 × 184/365 = $25,205.48, written $25,205.
     */
    @Test
    void aSecondYearIsGivenNoMoreThanItsFirstYearsLimit() {
        var members = List.of(
                member("second", 400_000).toBuilder()
                        .taxYearStart(LocalDate.parse("2026-07-01"))
                        .firstYearBusinessLimit(50_000L)
                        .build(),
                member("full", 300_000));
        assertTheLeast(members, null, List.of("0.1", "0.9"), 5);
        assertTheStatedAgreement(members);
        var unagreed = new ArrayList<@Nullable Rate>();
        members.forEach(m -> unagreed.add(null));
        assertThat(getRequired(calculate(request(members, null, unagreed)).corporations(), CorporationId.of("second"))
                        .smallBusinessDeduction()
                        .businessLimit()
                        .businessLimit())
                .isEqualTo(Money.of(25_205));
    }

    /** {@code LEAST_TAX} files what {@code LARGEST_INCOME_FIRST} does, percentage for percentage. */
    private void assertTheStatedAgreement(List<Member> members) {
        var unagreed = new ArrayList<@Nullable Rate>();
        members.forEach(m -> unagreed.add(null));
        var request = request(members, null, unagreed);
        var stated = calculate(request.toBuilder().policy(LARGEST_INCOME_FIRST).build());
        var expected = new ArrayList<String>();
        members.forEach(m -> expected.add(percentage(stated, m).toPlainString()));
        assertPercentages(calculate(request), members, expected);
    }

    private void assertPercentages(CorporateTaxResponse response, List<Member> members, List<String> expected) {
        for (int i = 0; i < members.size(); i++) {
            assertThat(percentage(response, members.get(i)))
                    .as(members.get(i).id())
                    .isEqualByComparingTo(new BigDecimal(expected.get(i)));
        }
    }

    private BigDecimal percentage(CorporateTaxResponse response, Member member) {
        var columns = getRequired(response.corporations(), CorporationId.of(member.id()))
                .smallBusinessDeduction()
                .businessLimit()
                .schedule23();
        assertThat(columns).as(member.id()).isNotNull();
        return columns.percentage().value();
    }

    private void assertTheLeast(
            List<Member> members, @Nullable Outside outside, List<String> expected, int stepPercent) {
        var unagreed = new ArrayList<@Nullable Rate>();
        members.forEach(m -> unagreed.add(null));
        var request = request(members, outside, unagreed);
        var chosen = calculate(request);
        assertPercentages(chosen, members, expected);
        var stated = calculate(request.toBuilder().policy(LARGEST_INCOME_FIRST).build());
        assertThat(chosen.netTax()).isLessThanOrEqualTo(stated.netTax());
        var group = AssociatedMembers.of(YEAR, normalizer.normalize(request).getCorporations()).values().stream()
                .findFirst()
                .orElseThrow();
        var filed = new LinkedHashMap<CorporationId, Rate>();
        members.forEach(m -> filed.put(CorporationId.of(m.id()), Rate.of(percentage(chosen, m))));
        BigDecimal most = saving(group, filed);
        int left = 100
                - (outside == null
                        ? 0
                        : outside.share().value().movePointRight(2).intValueExact());
        var grid = new ArrayList<List<Integer>>();
        agreements(members.size(), left, stepPercent, new ArrayList<>(), grid);
        for (var percentages : grid) {
            assertThat(saving(group, members, percentages, 2))
                    .as("%s", percentages)
                    .isLessThanOrEqualTo(most);
        }
        var answer = new ArrayList<Integer>();
        expected.forEach(e -> answer.add(new BigDecimal(e).movePointRight(4).intValueExact()));
        for (int from = 0; from < members.size(); from++) {
            for (int to = from + 1; to < members.size(); to++) {
                for (int moved = -SWEEP; moved <= SWEEP; moved++) {
                    int fromSteps = answer.get(from) - moved;
                    int toSteps = answer.get(to) + moved;
                    if (moved == 0 || fromSteps < 0 || toSteps < 0) {
                        continue;
                    }
                    var steps = new ArrayList<>(answer);
                    steps.set(from, fromSteps);
                    steps.set(to, toSteps);
                    assertThat(saving(group, members, steps, 4)).as("%s", steps).isLessThanOrEqualTo(most);
                }
            }
        }
    }

    /** The figure LEAST_TAX makes greatest for the members' percentages, each {@code units} at {@code scale}. */
    private BigDecimal saving(AssociatedMembers group, List<Member> members, List<Integer> units, int scale) {
        var shares = new LinkedHashMap<CorporationId, Rate>();
        for (int i = 0; i < members.size(); i++) {
            shares.put(CorporationId.of(members.get(i).id()), Rate.of(BigDecimal.valueOf(units.get(i), scale)));
        }
        return saving(group, shares);
    }

    private BigDecimal saving(AssociatedMembers group, Map<CorporationId, Rate> shares) {
        return LeastTaxAgreement.saving(YEAR, tables.forYear(YEAR), group, provinces, shares);
    }

    /** Every agreement of the members' percentages in {@code step}s, adding to no more than {@code left}. */
    private static void agreements(int members, int left, int step, List<Integer> prefix, List<List<Integer>> grid) {
        if (prefix.size() == members) {
            grid.add(List.copyOf(prefix));
            return;
        }
        for (int p = 0; p <= left; p += step) {
            prefix.add(p);
            agreements(members, left - p, step, prefix, grid);
            prefix.removeLast();
        }
    }

    private static Member member(String id, long income) {
        return Member.builder().id(id).income(income).build();
    }

    private static CorporateTaxRequest request(
            List<Member> members, @Nullable Outside outside, List<@Nullable Rate> shares) {
        var corporations = new ArrayList<CorporateTaxYear>(members.size());
        for (int i = 0; i < members.size(); i++) {
            var m = members.get(i);
            var year = CorporateTaxYear.builder()
                    .id(CorporationId.of(m.id()))
                    .name(m.id())
                    .associatedGroup("group")
                    .businessLimitShare(shares.get(i))
                    .activeBusinessIncome(Money.of(m.income()))
                    .taxYearStart(m.taxYearStart());
            if (m.investmentIncome() > 0) {
                year.opening(Opening.builder()
                        .adjustedAggregateInvestmentIncome(Money.of(m.investmentIncome()))
                        .build());
            }
            Long firstYear = m.firstYearBusinessLimit();
            if (firstYear != null) {
                // Its last year ended in the calendar year too: nothing of the calendar year before.
                year.firstYearBusinessLimit(Money.of(firstYear))
                        .opening(Opening.builder()
                                .precedingCalendarYear(
                                        Opening.PrecedingCalendarYear.builder().build())
                                .build());
            }
            if (i == 0 && outside != null) {
                year.outsideAssociates(OutsideAssociates.builder()
                        .businessLimitShare(outside.share())
                        .adjustedAggregateInvestmentIncome(Money.of(outside.investmentIncome()))
                        .taxableCapital(Money.of(outside.taxableCapital()))
                        .build());
            }
            corporations.add(year.build());
        }
        return CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(corporations)
                .build();
    }
}
