package com.jagsits.financial.personal.benefit.cpp;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.FieldDefaults;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

/**
 * Service Canada's estimate of the CPP retirement pension (My Service Canada Account), which assumes contributions
 * continue until it starts.
 */
@Getter
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
@EqualsAndHashCode
@ToString
@SuperBuilder(toBuilder = true)
@Jacksonized
public final class CppServiceCanadaEstimate implements CppPensionSource {

    @NotNull
    @PositiveOrZero
    @Given
    Money annualAt65;

    /**
     * Month → the income from pensionable employment received in it (s. 12(1)), as an earnings record's
     * incomeReceived: from the year the pension is first paid in, the year's post-retirement earnings (s. 59.1). The
     * estimate stands for what's earned before.
     */
    @Statute(act = Act.CANADA_PENSION_PLAN, section = "12(1)", name = "Contributory salary and wages")
    @Builder.Default
    Map<YearMonth, @NotNull @PositiveOrZero Money> incomeReceived = Map.of();

    /** With only the months received that {@code contributory} keeps. */
    CppServiceCanadaEstimate receivedIn(Predicate<YearMonth> contributory) {
        if (incomeReceived.keySet().stream().allMatch(contributory)) {
            return this;
        }
        var kept = new LinkedHashMap<YearMonth, Money>();
        incomeReceived.forEach((month, amount) -> {
            if (contributory.test(month)) {
                kept.put(month, amount);
            }
        });
        return toBuilder().incomeReceived(kept).build();
    }

    @JsonIgnore
    @Override
    public Type getType() {
        return Type.ESTIMATE;
    }
}
