package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.personal.shareholder.ShareholderDebtRequest;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Maps a plan's {@link DueFromShareholderAccount} and {@link DebtCall} into {@link ShareholderDebtRequest}s for the
 * standalone shareholder debts calculator (the single {@code *Requests} seam for {@code personal.shareholder}).
 */
final class ShareholderDebtRequests {

    private ShareholderDebtRequests() {}

    /** Request used to check unreplaced series entries up to the debt's call or plan end. */
    static ShareholderDebtRequest forUnreplaced(DebtCall call, DueFromShareholderAccount account) {
        return ShareholderDebtRequest.builder()
                .startDate(call.start())
                .endDate(call.runsTo())
                .lenderTaxYearEnd(call.lenderTaxYearEnd())
                .advances(account.getAdvances().stream()
                        .map(ShareholderDebtRequests::advance)
                        .toList())
                .repayments(account.getRepayments().stream()
                        .map(ShareholderDebtRequests::repayment)
                        .toList())
                .build();
    }

    /** Full request for one {@link DueFromShareholderAccount} across the plan. */
    static ShareholderDebtRequest of(
            DebtCall call,
            ShareholderDebtRequest.Connection atStart,
            List<DueFromShareholderAccount.Advance> lent,
            Function<LocalDate, ShareholderDebtRequest.Connection> connectionOn,
            List<DueFromShareholderAccount.Repayment> repayments,
            List<DueFromShareholderAccount.InterestPaid> interestPaid) {
        LocalDate start = call.start();
        return ShareholderDebtRequest.builder()
                .startDate(start)
                .endDate(call.last())
                .callDate(call.calledInPlan() ? call.called() : null)
                .lenderTaxYearEnd(call.findLenderTaxYearEnd().orElse(null))
                .debtor(debtor(atStart))
                .advances(lent.stream()
                        .map(a -> advance(a, connectionOn.apply(a.findDate().orElse(start))))
                        .toList())
                .repayments(repayments.stream()
                        .map(ShareholderDebtRequests::repayment)
                        .toList())
                .interestPaid(interestPaid.stream()
                        .map(p -> ShareholderDebtRequest.InterestPaid.builder()
                                .year(p.getYear())
                                .date(p.getDate())
                                .amount(p.getAmount())
                                .build())
                        .toList())
                .build();
    }

    private static ShareholderDebtRequest.@Nullable Debtor debtor(ShareholderDebtRequest.Connection atStart) {
        if (atStart.equals(ShareholderDebtRequest.Connection.SHAREHOLDER)) {
            return null;
        }
        return ShareholderDebtRequest.Debtor.builder()
                .type(ShareholderDebtRequest.Debtor.Type.INDIVIDUAL)
                .shareholder(atStart.isShareholder())
                .notAtArmsLength(atStart.isNotAtArmsLength())
                .affiliated(atStart.isAffiliated())
                .build();
    }

    static ShareholderDebtRequest.Advance advance(DueFromShareholderAccount.Advance a) {
        return ShareholderDebtRequest.Advance.builder()
                .id(a.findId().orElse(null))
                .year(a.getYear())
                .date(a.findDate().orElse(null))
                .amount(a.getAmount())
                .partOfASeries(a.isPartOfASeries())
                .build();
    }

    private static ShareholderDebtRequest.Advance advance(
            DueFromShareholderAccount.Advance a, ShareholderDebtRequest.Connection connection) {
        return ShareholderDebtRequest.Advance.builder()
                .id(a.findId().orElse(null))
                .year(a.getYear())
                .date(a.findDate().orElse(null))
                .amount(a.getAmount())
                .partOfASeries(a.isPartOfASeries())
                .connection(connection)
                .build();
    }

    private static ShareholderDebtRequest.Repayment repayment(DueFromShareholderAccount.Repayment r) {
        return ShareholderDebtRequest.Repayment.builder()
                .date(r.getDate())
                .amount(r.getAmount())
                .partOfASeries(r.isPartOfASeries())
                .advanceId(r.findAdvanceId().orElse(null))
                .build();
    }
}
