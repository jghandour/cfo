package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.PayerYear;
import com.jagsits.financial.corporate.tax.SubsidiaryPropertyDistributed;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What a cohort's taxation years ask of another of the plan's corporations (a payer, a subsidiary, a lender or
 * borrower, an associate, a holder), each question by the corporation it's asked of; a member's own year is read
 * directly. An associate outside the cohort, its year ending in the same calendar year on another day, answers the
 * group's questions (its agreed share or a stand-in row, its figures for the grinds and the instalments) from its year
 * filed earlier in the calendar year, the plan's last run, or a finished copy of its open year; at the group's last
 * close of the calendar year, each one filed earlier its row as filed.
 */
interface Counterparties {

    TaxYear taxYear(CorporationId id);

    Optional<WindUpYear> findWindUp(CorporationId id);

    /** As designated: the eligible all it designated, the parts elected under s. 185.1(2) among them. */
    Dividends dividendsDesignatedTo(CorporationId payer, CorporationId holder);

    Dividends dividendsDesignatedButPaidUpTo(CorporationId payer, CorporationId holder);

    Optional<LocalDate> paidUpDayTo(CorporationId payer, CorporationId holder);

    Dividends paidUpTo(CorporationId payer, CorporationId holder);

    List<CorporateFlow> paidTo(CorporationId payer, CorporationId holder);

    List<CorporateFlow> paidButPaidUpTo(CorporationId payer, CorporationId holder);

    /**
     * What the corporations outside the cohort paid a member in its taxation year, by payer and by the payer's
     * taxation year (s. 186(1)(b)); none where no payer of it is outside the cohort (every year ending December 31).
     */
    List<PaidAcross> paidAcrossTo(CorporationId holder);

    /** Whether the payer's account gives its holders their safe income on hand (s. 55(2)). */
    boolean givesSafeIncomeOnHand(CorporationId payer);

    boolean distributedSubstantiallyAllTo(CorporationId subsidiary, CorporationId parent, Ratio substantiallyAll);

    /** Every flow its year booked: its dividends to trusts and its loans' flows among them. */
    List<CorporateFlow> booked(CorporationId id);

    /**
     * Whether it deducts under s. 125 this year (line 430 past nil), from {@code taxes}, the cohort's answer, or did
     * last year, from its opening.
     */
    boolean deductsSmallBusiness(CorporationId id, Map<CorporationId, CorporateTax> taxes);

    Money sharesGains(CorporationId holder);

    /**
     * Its adjusted aggregate investment income for its taxation years that ended in the calendar year before the one
     * its year ends in, as filed (s. 125(5.1)(b) E: "for each taxation year ... that ended in the preceding calendar
     * year"), never an open run's: nil in its first year.
     */
    Money filedAdjustedAggregateInvestmentIncome(CorporationId id);

    /**
     * Its taxable capital employed in Canada for its last taxation year that ended in the calendar year before the one
     * its year ends in, as filed (s. 125(5.1)(a)(iii): "for its last taxation year that ended in the preceding
     * calendar year"), never an open run's: nil in its first year.
     */
    Money filedTaxableCapital(CorporationId id);

    /**
     * Its taxable income for its last taxation year ending in the preceding calendar year (s. 248(1) "balance-due day"
     * (d)(i)(C)(II), s. 157(1.3)(b)), including wound-up subsidiaries (s. 88(1)(e.9)): nil in its first year; empty
     * where its opening doesn't give it.
     */
    default Optional<Money> filedTaxableIncomeLastYear(CorporationId id) {
        return Optional.empty();
    }

    /**
     * Its business limit for its last taxation year ending in the preceding calendar year (s. 248(1) "balance-due day"
     * (d)(i)(C)(II)), including wound-up subsidiaries (s. 88(1)(e.9)): nil in its first year; empty where its opening
     * doesn't give it.
     */
    default Optional<Money> filedBusinessLimitLastYear(CorporationId id) {
        return Optional.empty();
    }

    /**
     * Its taxable income for its taxation year ending in this calendar year (s. 157(1.3)(b)): from its return as filed
     * (or last run's, or its pre-plan opening); empty where not yet filed.
     */
    default Optional<Money> filedTaxableIncomeThisYear(CorporationId id) {
        return Optional.empty();
    }

    /**
     * Its taxable capital employed in Canada for its taxation year ending in this calendar year (s. 157(1.4)(b)): from
     * its return as filed (or last run's, or its pre-plan opening); empty where not yet filed.
     */
    default Optional<Money> filedTaxableCapitalThisYear(CorporationId id) {
        return Optional.empty();
    }

    /**
     * Where a corporation whose taxation year ends in the calendar year on another day than the cohort's is associated
     * with one of its members, the calendar year's groups over the cohort and those corporations (Schedule 23's one
     * agreement for the calendar year, line 050; s. 249(1.1)); none where none is (every year ending December 31).
     */
    Optional<CorporateTaxRequests.Groups> groupsAcross();

    /**
     * A corporation outside the cohort in one of its groups: its percentage of the group's business limit (Schedule 23
     * column 5) for its year ending in the calendar year, as filed where it closed earlier in it, else as the plan's
     * last run filed it; none in the first run before it closes.
     */
    Optional<Rate> agreedShare(CorporationId id);

    /**
     * A corporation outside the cohort in one of its groups with no {@link #agreedShare}: its row as a copy of its open
     * year finished with the flows known so far gives it, for the group's agreement to read its business income; only
     * the cohort's own answers are taken from the request.
     */
    CorporateTaxYear standIn(CorporationId id);

    /**
     * A corporation outside the cohort in one of its groups that closed its year ending in the calendar year earlier
     * in it: its row as filed. Where every member of a group outside the cohort has one, the cohort's close is the
     * group's last of the calendar year, and the request holds each of those rows beside the cohort's, the agreement
     * the calculator chooses the one every member files (Schedule 23, s. 125(3)); none for one not yet closed.
     */
    Optional<CorporateTaxYear> filedRow(CorporationId id);

    /**
     * Whether {@code id} has a taxation year ending in the calendar year of the cohort's request (ITA s. 125(5)(a):
     * "associated ... with another Canadian-controlled private corporation that has a taxation year ending in that
     * calendar year").
     */
    default boolean hasYearEndingIn(CorporationId id) {
        return true;
    }

    /**
     * Whether {@code id}'s taxation year ending in this calendar year ended before the plan's start: already filed
     * before the plan, never a stand-in row and never reassessed by the plan.
     */
    default boolean isPrePlan(CorporationId id) {
        return false;
    }

    /**
     * A payer taxation year's figures for a trust-designated dividend across year ends (s. 104(19), s. 186(1)(b),
     * s. 55(2)): its {@code PayerYear} (with {@code taxYearEnd}) and, where it keeps a safe income account, its
     * opening safe income on hand for that taxation year.
     */
    @Builder(toBuilder = true)
    record TrustPayer(PayerYear payer, @Nullable Money openingSafeIncome) {}

    /**
     * For a taxable dividend designated by a trust (s. 104(19)) where {@code payer}'s taxation year containing
     * {@code paidOn} isn't {@code payer}'s row in this cohort's request, that payer taxation year's figures (Schedule
     * 3 column D, s. 186(1)(b), s. 55(2)); empty when {@code payer}'s row in this cohort holds {@code paidOn}.
     */
    default Optional<TrustPayer> trustPayer(CorporationId payer, LocalDate paidOn) {
        return Optional.empty();
    }

    /**
     * Trust receipts in the trusts' taxation year {@code trustYear} from corporations or taxation years outside this cohort (open
     * payers' runs and settled receipts from the last run), for deciding full-year trust payouts (P1, M7b).
     */
    default List<TrustReceipt> externalTrustReceipts(TaxYear trustYear) {
        return List.of();
    }

    /**
     * Subsidiaries outside this cohort that wound up into {@code parent} under s. 88(1) in an earlier cohort on a day
     * falling in {@code parent}'s taxation year (carrying {@code TransferredFromSubsidiary} so the calculator transfers
     * their accounts, losses and instalment bases to {@code parent}).
     */
    default List<SubsidiaryPropertyDistributed> distributedAcrossTo(CorporationId parent) {
        return List.of();
    }
}
