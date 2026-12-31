package com.jagsits.financial.personal.benefit.payment;

import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

final class DefaultBenefitPaymentDates implements BenefitPaymentDates {

    static final String FILE = "benefits/payment-dates/federal.json";

    private final PaymentCalendar serviceCanada;
    private final PaymentCalendar childBenefits;
    private final PaymentCalendar groceriesBenefit;
    private final PaymentCalendar workersBenefitAdvances;
    private final TablesUsed tables;

    DefaultBenefitPaymentDates(Undated<Reference> read) {
        var reference = read.file();
        tables = read.used();
        serviceCanada = new PaymentCalendar(FILE, reference.getDates(), tables);
        childBenefits = new PaymentCalendar(FILE, reference.getChildBenefitDates(), tables);
        groceriesBenefit = new PaymentCalendar(FILE, reference.getGroceriesBenefitDates(), tables);
        workersBenefitAdvances = new PaymentCalendar(FILE, reference.getWorkersBenefitAdvanceDates(), tables);
    }

    @Override
    public TablesUsed tablesUsed() {
        return tables;
    }

    @Override
    public LocalDate paymentDate(YearMonth month) {
        return serviceCanada.paymentDate(month);
    }

    @Override
    public LocalDate childBenefitPaymentDate(YearMonth month) {
        return childBenefits.paymentDate(month);
    }

    @Override
    public LocalDate groceriesBenefitPaymentDate(YearMonth month) {
        return groceriesBenefit.paymentDate(month);
    }

    @Override
    public LocalDate workersBenefitAdvancePaymentDate(YearMonth month) {
        return workersBenefitAdvances.paymentDate(month);
    }

    @Value
    @Builder
    @SuppressWarnings("ClassCanBeRecord")
    static class Reference implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Map<String, List<LocalDate>> dates;
        Map<String, List<LocalDate>> childBenefitDates;
        Map<String, List<LocalDate>> groceriesBenefitDates;
        Map<String, List<LocalDate>> workersBenefitAdvanceDates;
    }
}
