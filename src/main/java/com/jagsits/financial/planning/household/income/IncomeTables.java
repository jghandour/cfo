package com.jagsits.financial.planning.household.income;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.payroll.ContributionTables;
import com.jagsits.financial.personal.benefit.cpp.CppPensionTables;
import lombok.Builder;

/** @param cpp CPP contributions by the year published: the YAMPE a salary that follows it pays */
@Builder(toBuilder = true)
record IncomeTables(IndexedByYear<ContributionTables.Cpp> cpp, TablesUsed cppPensionTables) {

    IncomeTables {
        requireNonNull(cpp);
        requireNonNull(cppPensionTables);
    }

    static IncomeTables of(IndexedByYear<ContributionTables.Cpp> cpp, Undated<CppPensionTables> cppPension) {
        return IncomeTables.builder()
                .cpp(cpp)
                .cppPensionTables(cppPension.used())
                .build();
    }
}
