package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A corporation's three preceding taxation years (ITA s. 111(1)(a), (b), s. 186(1)(d): "the 3 taxation years
 * immediately preceding"), two of which end in one calendar year: each an entry of its own, both of that year.
 */
class PrecedingYearsInOneCalendarYearTest implements WithAssertions {

    private static final Year YEAR = Year.of(2029);
    private static final CorporationId X = CorporationId.of("x");
    private static final CorporationId Y = CorporationId.of("y");

    /**
     * X's years: calendar 2027, January 1 to June 30, 2028, July 1 to December 31, 2028, and 2029 its loss year. Its
     * three preceding taxation years are the two of 2028 and 2027's: two entries of 2028, each its own year, are no
     * duplicate; the same year in both is.
     */
    @Test
    void twoEntriesOfOneCalendarYearEachHoldTheirOwnYear() {
        var entries = List.of(
                filing(2028, year(X, "2028-07-01", "2028-12-31")),
                filing(2028, year(X, "2028-01-01", "2028-06-30")),
                filing(2027, year(X, "2027-01-01", "2027-12-31")));

        assertThat(refused(List.of(lossYear(X)), entries)).isEmpty();
        assertThat(refused(
                        List.of(lossYear(X)),
                        List.of(
                                filing(2028, year(X, "2028-07-01", "2028-12-31")),
                                filing(2028, year(X, "2028-07-01", "2028-12-31")))))
                .extracting(ValidationError::field)
                .containsExactly("precedingYears[1].corporations[0].taxYearEnd");
    }

    /**
     * Each corporation's years are given latest first, and the entries of one calendar year are reworked the later
     * place first. One holding X's year ending December 31, 2028 and Y's ending March 31, 2028, then one holding X's
     * ending June 30, 2028: X's are latest first, so the second is reworked before the first (by the earliest year end
     * each held, the first came first and the second was refused). Given the other way round, X's June 30 year before
     * its December 31 one, the second entry holds a year of X's later than the first does: refused at its year.
     */
    @Test
    void aCorporationsYearsAreGivenLatestFirst() {
        var latestFirst = List.of(
                filing(2028, year(X, "2028-07-01", "2028-12-31"), year(Y, "2027-04-01", "2028-03-31")),
                filing(2028, year(X, "2028-01-01", "2028-06-30")));
        var earliestFirst = List.of(latestFirst.get(1), latestFirst.get(0));

        assertThat(refused(List.of(lossYear(X)), latestFirst)).isEmpty();
        assertThat(refused(List.of(lossYear(X)), earliestFirst))
                .extracting(ValidationError::field)
                .containsExactly("precedingYears[1].year");
    }

    /**
     * The entries of one calendar year, the later place first: X's year ending June 30, 2028 is reworked before its
     * year ending December 31, 2028, which reads what the first carries on (s. 152(6)(c)); 2027's before both.
     */
    @Test
    void aCorporationsEntriesAreReworkedInTheOrderOfItsYears() {
        var first = PrecedingFilings.Entry.of(filing(2028, year(X, "2028-07-01", "2028-12-31")), 0);
        var second = PrecedingFilings.Entry.of(filing(2028, year(X, "2028-01-01", "2028-06-30")), 1);
        var earlier = PrecedingFilings.Entry.of(filing(2027, year(X, "2027-01-01", "2027-12-31")), 2);

        assertThat(Stream.of(first, second, earlier).sorted()).containsExactly(earlier, second, first);
    }

    private static CorporateTaxYear lossYear(CorporationId id) {
        return CorporateTaxYear.builder()
                .id(id)
                .name(id.value())
                .activeBusinessIncome(Money.of(-10_000))
                .opening(Opening.builder()
                        .taxYearStart(LocalDate.parse("2028-07-01"))
                        .taxationYearEnds(List.of(
                                LocalDate.parse("2027-12-31"),
                                LocalDate.parse("2028-06-30"),
                                LocalDate.parse("2028-12-31")))
                        .build())
                .build();
    }

    private static CorporateTaxYear year(CorporationId id, String start, String end) {
        return CorporateTaxYear.builder()
                .id(id)
                .name(id.value())
                .taxYearStart(LocalDate.parse(start))
                .taxYearEnd(LocalDate.parse(end))
                .activeBusinessIncome(Money.of(50_000))
                .build();
    }

    private static CorporateTaxRequest filing(int year, CorporateTaxYear... corporations) {
        return CorporateTaxRequest.builder()
                .year(Year.of(year))
                .corporations(List.of(corporations))
                .build();
    }

    private static List<ValidationError> refused(
            List<CorporateTaxYear> corporations, List<CorporateTaxRequest> entries) {
        return CorporateTaxRequest.refusedPrecedingYears(corporations, YEAR, entries, "the request's year");
    }
}
