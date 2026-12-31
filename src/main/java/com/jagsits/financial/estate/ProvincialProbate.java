package com.jagsits.financial.estate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.estate.ProbateCalculator.Probate.ProvincialReturn;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.Asset;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

public interface ProvincialProbate {

    Province province();

    TablesUsed tablesUsed();

    /** What an asset adds to the value of the estate: the deceased's share, less what the province takes off. */
    Money value(Asset asset);

    Money tax(Money valueOfEstate);

    /**
     * Whether the asset is in the value of the estate the province taxes: one its grant doesn't reach (real estate
     * situated elsewhere) still passes as it would, under its will, only left out of the value.
     */
    boolean reaches(Asset asset);

    /** Whether assets under a secondary will stay out of the probated estate (dual wills). */
    boolean secondaryWillAvoidsProbate();

    /** When the tax is paid, for an application for probate made on {@code applied}. */
    LocalDate paidOn(LocalDate applied);

    /** What the return's dates read (the days the province's offices are closed), when they're worked. */
    TablesUsed datesTablesUsed();

    /**
     * The province's return of the estate's {@code assets}, with its tax and the deposit paid toward it, and its due
     * date where the day probate is {@code granted} is given.
     */
    ProvincialReturn estateReturn(List<Asset> assets, Money tax, Money deposit, @Nullable LocalDate granted);
}
