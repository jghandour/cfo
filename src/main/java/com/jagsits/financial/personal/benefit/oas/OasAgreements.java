package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * reference/oas/agreements.json: the social security agreements under OAS Act s. 40(1) whose terms for the pension are
 * read, each version of an agreement's terms an entry, in the order they took effect, with what its country credits and
 * the Canadian residence below which none is owed by virtue of it.
 */
@SuppressWarnings("ClassCanBeRecord")
@Value
@Builder
class OasAgreements implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    List<Agreement> agreements;

    /**
     * The country's terms in force on the day: the latest version by then; none before the first, nor for a start
     * approved before it (SI/82-105 Art. XVI(4)).
     */
    Optional<Agreement> findAgreement(String country, LocalDate day, LocalDate approval) {
        Agreement found = null;
        for (var agreement : agreements) {
            if (!agreement.getCountry().equals(country)) {
                continue;
            }
            if (found == null && approval.isBefore(agreement.getInForce())) {
                return Optional.empty();
            }
            if (!day.isBefore(agreement.getInForce())) {
                found = agreement;
            }
        }
        return Optional.ofNullable(found);
    }

    List<LocalDate> laterVersions(List<String> countries, LocalDate after) {
        return agreements.stream()
                .filter(a ->
                        countries.contains(a.getCountry()) && a.getInForce().isAfter(after))
                .map(Agreement::getInForce)
                .distinct()
                .sorted()
                .toList();
    }

    @SuppressWarnings("ClassCanBeRecord")
    @Value
    @Builder
    static class Agreement {
        String country;
        String name;
        LocalDate inForce;
        Credit credit;
        int minimumCanadianResidenceMonths;
        LocalDate residenceFrom;

        String terms;
        PaysAbroad paysAbroad;
        AbroadPension abroadPension;
        /**
         * It doesn't reduce a pension approved under an earlier version (SI/97-111 Art. 8(3)).
         */
        boolean keepsEarlierPension;
    }

    /** OAS Act s. 9(2), (4). */
    enum PaysAbroad {
        /**
         * Anywhere (SI/97-111's Art. IX(3)(a)).
         */
        ANYWHERE {
            @Override
            boolean paysIn(String agreementCountry, @Nullable String country) {
                return true;
            }
        },
        /**
         * Only in the agreement's country (SI/82-105's Art. VIII(2)).
         */
        IN_COUNTRY {
            @Override
            boolean paysIn(String agreementCountry, @Nullable String country) {
                return agreementCountry.equals(country);
            }
        };

        /**
         * Whether totalizing pays it to one abroad in the country (empty: one without an agreement read).
         */
        abstract boolean paysIn(String agreementCountry, @Nullable String country);
    }

    enum AbroadPension {
        /**
         * The residence in Canada from residenceFrom alone (SI/97-111's Art. IX(1), (2)).
         */
        RESIDENCE_FROM,
        /**
         * The Act's partial pension, with no full pension under s. 3(1)(a), (b) (SI/82-105's Art. VIII(2)).
         */
        PARTIAL
    }

    enum Credit {
        /**
         * Three months for each calendar quarter wholly in it (a United States quarter of coverage).
         */
        QUARTERS {
            @Override
            int months(LocalDate from, LocalDate to) {
                YearMonth whole = YearMonth.from(from.minusDays(1)).plusMonths(1);
                YearMonth first =
                        quarterOf(whole).isBefore(whole) ? quarterOf(whole).plusMonths(3) : whole;
                YearMonth end = quarterOf(YearMonth.from(to));
                long quarters = first.until(end, ChronoUnit.MONTHS) / 3;
                return (int) Math.max(0, quarters) * 3;
            }
        };

        abstract int months(LocalDate from, LocalDate to);

        private static YearMonth quarterOf(YearMonth month) {
            return month.withMonth((month.getMonthValue() - 1) / 3 * 3 + 1);
        }
    }
}
