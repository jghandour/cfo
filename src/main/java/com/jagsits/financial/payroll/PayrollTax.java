package com.jagsits.financial.payroll;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** A province's payroll tax for the year, on its return, with when it's paid. */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
public interface PayrollTax {

    @JsonProperty
    Money remuneration();

    @JsonProperty
    Money exemption();

    @JsonProperty
    Rate rate();

    @JsonProperty
    Money tax();

    /** Each instalment of the year's tax by the day it's due, in the year or after it; none where none is due. */
    @JsonProperty
    List<? extends Instalment> instalments();

    /** By the request's associated groups, in order: what each one's agreement may allocate. */
    @JsonProperty
    List<? extends Group> groups();

    /** The tax less every instalment for the year: owing where positive, overpaid (refunded) where negative. */
    @JsonProperty
    Money balanceDue();

    /** The day the year's return is due, with what the instalments leave of its tax, and the day it may be paid. */
    @JsonProperty
    DueDay due();

    /** The province's tables and holidays its figures and days read. */
    @JsonIgnore
    TablesUsed tables();

    interface Group {

        /**
         * The most the group's agreement may allocate its members in all for the year; empty where it isn't known (the
         * group's other members not given).
         */
        Optional<Money> findTotalAvailableExemptionAmount();
    }

    interface Instalment {

        LocalDate dueDate();

        /** The day it may be paid: the due date, or the next day that isn't a holiday where it is one. */
        LocalDate paymentDate();

        Money amount();
    }
}
