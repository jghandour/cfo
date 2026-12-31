package com.jagsits.financial.personal.benefit.cpp;

import static java.util.Collections.unmodifiableSortedMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import jakarta.validation.constraints.NotNull;
import java.time.Year;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

public interface CppInputs {

    CppStatement statement(CppStatementRequest request);

    /**
     * Pensionable earnings by year read from a statement; the first and last year are left out when none was read.
     */
    @Builder(toBuilder = true)
    record CppStatement(
            @FormLine(
                    form = Form.CPP_STATEMENT_OF_CONTRIBUTIONS,
                    line = "Your pensionable earnings",
                    name = "Your pensionable earnings: base and second additional portions",
                    precision = Precision.CENTS)
            SortedMap<Year, Money> earnings,

            int yearsRead,
            @Nullable Year firstYear,
            @Nullable Year lastYear,
            List<Warning> warnings)
            implements Warned<CppStatement> {

        @Override
        public CppStatement withAmountsTaken(List<Warning> taken) {
            return toBuilder().warnings(Warned.plus(warnings, taken)).build();
        }

        public static CppStatementBuilder builder() {
            return new CppStatementBuilder().warnings(List.of());
        }

        public CppStatement {
            warnings = List.copyOf(warnings);
            earnings = unmodifiableSortedMap(new TreeMap<>(requireNonNull(earnings)));
        }

        static CppStatement of(SortedMap<Year, Money> earnings) {
            return earnings.isEmpty()
                    ? CppStatement.builder().earnings(earnings).yearsRead(0).build()
                    : CppStatement.builder()
                            .earnings(earnings)
                            .yearsRead(earnings.size())
                            .firstYear(earnings.firstKey())
                            .lastYear(earnings.lastKey())
                            .build();
        }
    }

    @Builder(toBuilder = true)
    record CppStatementRequest(@NotNull String text) {}
}
