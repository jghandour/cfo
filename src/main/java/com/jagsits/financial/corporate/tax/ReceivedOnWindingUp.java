package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.*;
import org.jspecify.annotations.Nullable;

/**
 * What a subsidiary's winding-up passes to it (s. 88(1)(e.2)), on the day it receives the subsidiary's assets.
 *
 * @param subsidiary  the subsidiary
 * @param day         the day it receives them, taken as the end of it
 * @param transferred the subsidiary's figures, as its return gives them
 * @param capitalDividendsFromIt the capital dividends it received from the subsidiary in the year
 * @param onTheWindingUp whether the subsidiary distributes to it on the winding-up (all passes) or paid out before
 *     it (its CDA and losses alone)
 * @param nonCapitalLosses of its non-capital losses passed, those in this year's Schedule 4 (line 105), its own for
 *     its years before this one (deductible in it) or for this one (its loss of the year: line 135's under s.
 *     186(1)(c), carried forward under the year's last day), by those years' last days: the winding-up commenced
 *     before this year began (s. 88(1.1): "any taxation year commencing after the commencement of the winding-up")
 * @param netCapitalLosses of its net capital losses passed, those in this year's Schedule 4 alike (line 205), each the
 *     corporation's for its year in which the subsidiary's loss year ended, this one or one before, keyed by that
 *     year's last day (s. 88(1.2))
 * @param carriedForward what its next year opens with of it ({@code CorporateTax.woundUpSubsidiaries}), itself wound
 *     up in the year alike (what it received passes on with its own as well); none while its wind-ups settle
 */
@Builder(toBuilder = true)
public record ReceivedOnWindingUp(
        CorporationId subsidiary,
        LocalDate day,
        WindUpPaidOut.TransferredToParent transferred,

        @Statute(act = Act.INCOME_TAX_ACT, section = "89(1)", name = "Capital dividend account")
        Money capitalDividendsFromIt,

        boolean onTheWindingUp,

        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
        Map<LocalDate, Money> nonCapitalLosses,

        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
        Money electedFromThisYear,

        @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
        List<WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear> netCapitalLosses,

        Opening.@Nullable WoundUpSubsidiary carriedForward) {

    public static ReceivedOnWindingUpBuilder builder() {
        return new ReceivedOnWindingUpBuilder().electedFromThisYear(Money.ZERO);
    }

    // Jackson leaves a field the request doesn't give null, which these take as none.
    @SuppressWarnings({"ConstantValue", "DataFlowIssue"})
    public ReceivedOnWindingUp {
        requireNonNull(subsidiary);
        requireNonNull(day);
        requireNonNull(transferred);
        requireNonNull(capitalDividendsFromIt);
        nonCapitalLosses = nonCapitalLosses == null ? Map.of() : Map.copyOf(nonCapitalLosses);
        electedFromThisYear = electedFromThisYear == null ? Money.ZERO : electedFromThisYear;
        netCapitalLosses = netCapitalLosses == null ? List.of() : List.copyOf(netCapitalLosses);
    }

    /** Its net capital losses in this year's Schedule 4, in full (line 205's part), to the cent. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    public Money capitalLosses() {
        return netCapitalLosses.stream()
                .map(WindUpPaidOut.TransferredToParent.NetCapitalLossOfAYear::amount)
                .collect(Money.summing());
    }

    /**
     * What a subsidiary already wound up earlier in the calendar year passes to {@code parent} from its
     * {@link SubsidiaryPropertyDistributed#findTransferred()} figures (s. 88(1)(e.2), (1.1), (1.2)).
     *
     * @param inclusionRateInForce the capital gains inclusion rate in force for a year, the law's as a stress case
     *     changes it: its net capital losses, given in full, are carried forward at it
     */
    public static ReceivedOnWindingUp from(
            SubsidiaryPropertyDistributed distribution,
            CorporateTaxYear parent,
            Year year,
            Function<Year, Rate> inclusionRateInForce) {
        return WindingUp.outsideReceived(distribution, parent, year, inclusionRateInForce);
    }
}
