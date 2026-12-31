package com.jagsits.financial.common.specification.personal;

import com.jagsits.financial.common.specification.corporate.PaymentsModel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * T1 lines 42000 and 43500, Step 6 (lines 43700 to 48500, line 45200 the refundable medical expense supplement) and the
 * individual's balance-due day (ITA s. 248(1) "balance-due day", Interpretation Act s. 26), written without the engine.
 *
 * <p>Sources: the ITA as stored (src/test/resources/law/ita-2026-11-29.txt), s. 117(2.1), s. 122.7(5), (12)(c),
 * s. 122.72(1), s. 248(1) "balance-due day" (b) and (c); Schedule 6 Step 4 (forms/t1-schedule-6-2025.txt); Holidays Act
 * (holidays-act-2026-09-30.txt) and Interpretation Act s. 26 and s. 35(1) (interpretation-act-2026-11-12.txt);
 * Taxation Act, 2007 (on-taxation-act-2026-07-01.txt) s. 84(1) para. 14.2 and (2.1) para. 1.2 (CARE credit refundable
 * on the final return as well).
 *
 * <p>T1 line 41500 (advanced Canada workers benefit, s. 117(2.1), the lesser of the year's benefit under s. 122.7(2)
 * and (3) and the advances) is in line 42000 ("Add lines 139 to 141": lines 41700, 41500 and 41800) and so in line
 * 43500. The model's {@code T1.42000} of the return's lines ({@link PersonalTaxModel#exactLines}) is lines 41700 and
 * 41800 alone, the return's tax before Schedule 6: {@link Step6#netFederalTax()} adds line 41500. The advances that
 * cap it, (b)'s, are {@link WorkersBenefitModel#advancedWorkersBenefitLimits}.
 */
public final class Step6Model {

    /** Step 6's line 45200, apart from the return's own. */
    public static final String STEP6_SUPPLEMENT = "step6.T1.45200";

    private Step6Model() {}

    /**
     * A return's statutory due date and the day it may be paid (Interpretation Act s. 26, past Sundays and federal
     * holidays).
     */
    public record DueDay(LocalDate dueDate, LocalDate paymentDate) {}

    /**
     * Lines 41500, 42000, 42100, 42200, 42800 and 43500 and Step 6's lines (T1 lines 43700 to 48500).
     *
     * @param selfEmployedContributions line 42100, the CPP contributions on self-employed earnings (SelfEmployedCppModel)
     */
    public record Step6(
            BigDecimal netFederalTax,
            BigDecimal socialBenefitsRepayment,
            BigDecimal provincialTax,
            BigDecimal selfEmployedContributions,
            BigDecimal totalPayable,
            BigDecimal advancedWorkersBenefit,
            BigDecimal incomeTaxDeducted,
            BigDecimal cppOverpayment,
            BigDecimal eiOverpayment,
            BigDecimal workersBenefit,
            BigDecimal medicalExpenseSupplement,
            BigDecimal instalmentsPaid,
            BigDecimal provincialCredits,
            BigDecimal totalCredits,
            BigDecimal refund,
            BigDecimal balanceOwing) {}

    /**
     * s. 248(1) "balance-due day": (c) April 30 of the following year, or (b) six months after the day of death where a
     * return's individual died on or after November 1 of the taxation year and on or before April 30 of the following
     * year.
     */
    public static DueDay balanceDueDay(PersonalTaxCase c) {
        LocalDate death = c.dateOfDeath();
        LocalDate standardDue = LocalDate.parse(
                (c.year() + 1) + "-" + PersonalReferenceData.payments().balanceDue());
        LocalDate dueDate =
                death != null && !death.isBefore(LocalDate.parse(c.year() + "-11-01")) && !death.isAfter(standardDue)
                        ? death.plusMonths(6)
                        : standardDue;
        return new DueDay(dueDate, PaymentsModel.payable(dueDate));
    }

    /** Step 6 from a single person's {@link PersonalTaxModel#exactLines}. */
    public static Step6 step6(PersonalTaxCase c, Map<String, String> exactLines) {
        return step6(
                c,
                new BigDecimal(exactLines.get("T1.42000")),
                new BigDecimal(exactLines.get("T1.23500")),
                new BigDecimal(exactLines.get("ON428.90")),
                new BigDecimal(exactLines.getOrDefault(PersonalTaxModel.WORKERS_BENEFIT, "0")),
                new BigDecimal(exactLines.getOrDefault(MedicalExpenseSupplementModel.SUPPLEMENT, "0")),
                new BigDecimal(exactLines.getOrDefault(CareCreditModel.CARE_CREDIT, "0")));
    }

    /**
     * Step 6 from each tax ({@code netFederalTax} line 42000 before line 41500), benefit and refundable credit amount,
     * each rounded to the cent as the return writes it.
     */
    public static Step6 step6(
            PersonalTaxCase c,
            BigDecimal netFederalTax,
            BigDecimal socialBenefitsRepayment,
            BigDecimal ontarioTax,
            BigDecimal workersBenefit,
            BigDecimal medicalExpenseSupplement,
            BigDecimal careCredit) {
        return step6(
                c,
                netFederalTax,
                socialBenefitsRepayment,
                ontarioTax,
                workersBenefit,
                WorkersBenefitModel.advancedWorkersBenefitLimit(c),
                medicalExpenseSupplement,
                careCredit);
    }

    /** Step 6 with s. 117(2.1)(b)'s {@code advanceLimit} (WorkersBenefitModel's). */
    public static Step6 step6(
            PersonalTaxCase c,
            BigDecimal netFederalTax,
            BigDecimal socialBenefitsRepayment,
            BigDecimal ontarioTax,
            BigDecimal workersBenefit,
            BigDecimal advanceLimit,
            BigDecimal medicalExpenseSupplement,
            BigDecimal careCredit) {
        BigDecimal cwb = PersonalTaxModel.line(workersBenefit);
        // s. 117(2.1): the lesser of the year's CWB under s. 122.7(2)-(3) and the advance limit under s. 117(2.1)(b).
        BigDecimal acwb = cwb.min(advanceLimit);
        BigDecimal line42000 = PersonalTaxModel.line(netFederalTax).add(acwb);
        BigDecimal line42200 = PersonalTaxModel.line(socialBenefitsRepayment);
        BigDecimal line42800 = PersonalTaxModel.line(ontarioTax);
        // Line 43500, "Add lines 143 to 147": lines 42000, 42100, 42120 (nil: no EI agreement, EI Act s. 152.02),
        // 42200 and 42800.
        BigDecimal line42100 = SelfEmployedCppModel.contributions(c).payable();
        BigDecimal totalPayable = line42000.add(line42100).add(line42200).add(line42800);
        BigDecimal supplement = PersonalTaxModel.line(medicalExpenseSupplement);
        BigDecimal provincialCredits = PersonalTaxModel.line(careCredit);
        BigDecimal totalCredits = c.incomeTaxDeducted()
                .add(c.cppOverpayment())
                .add(c.eiOverpayment())
                .add(cwb)
                .add(supplement)
                .add(c.instalmentsPaid())
                .add(provincialCredits);
        BigDecimal balance = totalPayable.subtract(totalCredits);
        return new Step6(
                line42000,
                line42200,
                line42800,
                line42100,
                totalPayable,
                acwb,
                c.incomeTaxDeducted(),
                c.cppOverpayment(),
                c.eiOverpayment(),
                cwb,
                supplement,
                c.instalmentsPaid(),
                provincialCredits,
                totalCredits,
                balance.negate().max(BigDecimal.ZERO),
                balance.max(BigDecimal.ZERO));
    }

    /** Lines 42000 and 43500 and Step 6's, formatted to the cent as T1 lines. */
    public static Map<String, String> lines(Step6 step6) {
        var out = new LinkedHashMap<String, String>();
        out.put("T1.42000", PersonalTaxModel.cents(step6.netFederalTax()));
        out.put("T1.43500", PersonalTaxModel.cents(step6.totalPayable()));
        out.put("T1.41500", PersonalTaxModel.cents(step6.advancedWorkersBenefit()));
        out.put("T1.43700", PersonalTaxModel.cents(step6.incomeTaxDeducted()));
        out.put("T1.44800", PersonalTaxModel.cents(step6.cppOverpayment()));
        out.put("T1.45000", PersonalTaxModel.cents(step6.eiOverpayment()));
        out.put("T1.45300", PersonalTaxModel.cents(step6.workersBenefit()));
        out.put(STEP6_SUPPLEMENT, PersonalTaxModel.cents(step6.medicalExpenseSupplement()));
        out.put("T1.47600", PersonalTaxModel.cents(step6.instalmentsPaid()));
        out.put("T1.47900", PersonalTaxModel.cents(step6.provincialCredits()));
        out.put("T1.48200", PersonalTaxModel.cents(step6.totalCredits()));
        out.put("T1.48400", PersonalTaxModel.cents(step6.refund()));
        out.put("T1.48500", PersonalTaxModel.cents(step6.balanceOwing()));
        return out;
    }
}
