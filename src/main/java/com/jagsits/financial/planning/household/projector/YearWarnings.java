package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.debt.Debt;
import com.jagsits.financial.planning.household.loan.SpousalLoan;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class YearWarnings {

    private static final int BARE_TRUST_REPORTING_START_YEAR = 2026;
    private static final int ADULT_AGE = 18;

    private final Year year;
    private final Timeline timeline;
    private final Map<PersonId, Dependant> dependants;
    private final Function<AccountId, Account> accounts;
    private final Predicate<Account> isRrif;
    /** Those a spousal withdrawal in the year may be attributed for (RrspRules.spousalPremiumYears). */
    private final List<Year> spousalPremiumYears;

    private final List<Warning> added = new ArrayList<>();

    void fillNotSettled(PersonId personId, Convergence convergence) {
        added.add(Solver.FILL.notSettled(year, List.of(personId), convergence));
    }

    void taxNotSettled(Convergence convergence) {
        added.add(Solver.TAX.notSettled(
                year, timeline.people().stream().map(Taxpayer::getId).toList(), convergence));
    }

    /** A small balance the plan would move to an RRSP that its jurisdiction's law only pays to the owner. */
    void smallBalancePaidOut(AccountId lockedIn, AccountId unlockTo, String jurisdiction, Money amount) {
        var account = accounts.apply(lockedIn);
        added.add(Warning.builder()
                .year(year)
                .code("SMALL_BALANCE_PAID_OUT")
                .about(List.of(lockedIn, account.getOwnerId()))
                .amount(amount)
                .message(String.format(
                        "%s's %s is paid to them as taxable cash, not moved to %s: the law for %s pays a small balance"
                                + " only to its holder (%s is for the one-time unlocking).",
                        name(account.getOwnerId()),
                        account.displayName(),
                        accounts.apply(unlockTo).displayName(),
                        jurisdiction,
                        accounts.apply(unlockTo).displayName()))
                .build());
    }

    /** Portfolio line of credit exceeded its maintenance LTV and triggered a margin call cure. */
    void marginCall(Debt debt, Money amount) {
        var about = new ArrayList<com.jagsits.financial.common.id.Id>();
        about.add(debt.getId());
        debt.findSecuredByAccountId().ifPresent(about::add);
        added.add(Warning.builder()
                .year(year)
                .code("MARGIN_CALL")
                .about(about)
                .amount(amount)
                .message(String.format(
                        "Portfolio line of credit %s exceeded its maintenance LTV and triggered a margin call cure.",
                        debt.displayName()))
                .build());
    }

    /** Direct spousal loan advance was short of the requested principal. */
    void spousalLoanPrincipalShort(SpousalLoan loan, Money shortfall) {
        added.add(Warning.builder()
                .year(year)
                .code("SPOUSAL_LOAN_PRINCIPAL_SHORT")
                .about(List.of(loan.getId(), loan.getToAccountId(), loan.getLenderId(), loan.getBorrowerId()))
                .amount(shortfall)
                .message(String.format(
                        "Spousal loan %s advanced less than requested: insufficient available funds.",
                        loan.displayName()))
                .build());
    }

    /** Scheduled principal repayment on a direct spousal loan fell short. */
    void spousalLoanRepaymentShort(SpousalLoan loan, Money shortfall) {
        added.add(Warning.builder()
                .year(year)
                .code("SPOUSAL_LOAN_REPAYMENT_SHORT")
                .about(List.of(loan.getId(), loan.getLenderId(), loan.getBorrowerId()))
                .amount(shortfall)
                .message(String.format(
                        "Spousal loan %s repaid less principal than scheduled: insufficient available funds.",
                        loan.displayName()))
                .build());
    }

    /** Annual December 31 interest was unpaid or short, disqualifying s. 74.5(2) for this year and all future years. */
    void spousalLoanInterestUnpaid(SpousalLoan loan, Money shortfall) {
        added.add(Warning.builder()
                .year(year)
                .code("SPOUSAL_LOAN_INTEREST_UNPAID")
                .about(List.of(loan.getId(), loan.getToAccountId(), loan.getLenderId(), loan.getBorrowerId()))
                .amount(shortfall)
                .message(String.format(
                        "Spousal loan %s had unpaid interest on December 31: attribution under ss. 74.1(1) and "
                                + "74.2(1) applies permanently from %s under ss. 74.5(2)(b) and (c).",
                        loan.displayName(), year))
                .build());
    }

    @Builder(toBuilder = true)
    record Inputs(
            @SharedMutable("transient read-once parameter record")
            Collection<HouseholdLedger> ledgers,

            @SharedMutable("transient read-once parameter record")
            Map<AccountId, Money> roomLimited,

            @SharedMutable("transient read-once parameter record")
            Map<AccountId, PersonId> noRollover,

            @SharedMutable("transient read-once parameter record")
            Map<AccountId, Money> taxedAtDeath,

            @SharedMutable("transient read-once parameter record")
            Map<AccountId, Money> blockedDeposits,

            @SharedMutable("transient read-once parameter record")
            Map<AccountId, Map<PersonId, Money>> attributed,

            @SharedMutable("transient read-once parameter record")
            Map<PersonId, PersonRoom> rooms) {
        Inputs {
            requireNonNull(ledgers);
            requireNonNull(roomLimited);
            requireNonNull(noRollover);
            requireNonNull(taxedAtDeath);
            requireNonNull(blockedDeposits);
            requireNonNull(attributed);
            requireNonNull(rooms);
        }
    }

    List<Warning> of(Inputs inputs) {
        var warnings = new ArrayList<>(added);
        if (year.getValue() >= BARE_TRUST_REPORTING_START_YEAR && !dependants.isEmpty()) {
            for (var ledger : inputs.ledgers()) {
                var account = ledger.account();
                var dep = dependants.get(account.getOwnerId());
                if (dep == null) {
                    continue;
                }
                if (!ledger.balance().isPositive() && !ledger.opening().isPositive()) {
                    continue;
                }
                if (dep.ageIn(year) < ADULT_AGE || account.isRevocable()) {
                    warnings.add(Warning.builder()
                            .year(year)
                            .code("BARE_TRUST_REPORTING")
                            .about(List.of(account.getId(), dep.getId()))
                            .message(String.format(
                                    "%s (%s) is an in-trust account: for tax years ending on or after December 31, "
                                            + "2026, bare trust T3 reporting rules (ITA s. 150(1.3)) may apply unless "
                                            + "an exemption is met.",
                                    account.displayName(), dep.displayName()))
                            .build());
                }
            }
        }
        inputs.roomLimited().forEach((id, amount) -> {
            if (amount.isPositive()) {
                var account = accounts.apply(id);
                boolean isFhsa = account.findRoom().filter(r -> r.isFhsa()).isPresent();
                warnings.add(Warning.builder()
                        .year(year)
                        .code(isFhsa ? "FHSA_ROOM_LIMITED" : "TFSA_ROOM_LIMITED")
                        .about(List.of(id, account.getOwnerId()))
                        .amount(amount)
                        .message(String.format(
                                "Not deposited into %s: %s has no %s room left; it stayed in its source.",
                                account.displayName(), name(account.getOwnerId()), isFhsa ? "FHSA" : "TFSA"))
                        .build());
            }
        });
        inputs.noRollover().forEach((id, spouseId) -> {
            var account = accounts.apply(id);
            warnings.add(Warning.builder()
                    .year(year)
                    .code("NO_ROLLOVER_ACCOUNT")
                    .about(List.of(id, account.getOwnerId()))
                    .amount(inputs.taxedAtDeath().get(id))
                    .message(String.format(
                            "%s's %s is paid out at their death, taxed to %s (a refund of premiums or "
                                    + "designated benefit): they have no RRSP or RRIF in the plan to roll it into.",
                            name(account.getOwnerId()), account.displayName(), name(spouseId)))
                    .build());
        });
        inputs.blockedDeposits().forEach((id, amount) -> {
            var account = accounts.apply(id);
            warnings.add(Warning.builder()
                    .year(year)
                    .code("DEPOSIT_BLOCKED")
                    .about(List.of(id, account.getOwnerId()))
                    .amount(amount)
                    .message(String.format(
                            "Not deposited into %s: %s.",
                            account.displayName(),
                            account.refusesDeposits()
                                    ? "locked-in accounts can't take contributions"
                                    : isRrif.test(account)
                                            ? "it is a RRIF, which can't take contributions"
                                            : "its owner has died"))
                    .build());
        });
        inputs.attributed()
                .forEach((id, byContributor) -> byContributor.forEach((contributor, amount) -> {
                    var account = accounts.apply(id);
                    if (amount.isPositive()) {
                        Year from = spousalPremiumYears.getFirst();
                        warnings.add(Warning.builder()
                                .year(year)
                                .code("SPOUSAL_ATTRIBUTION")
                                .about(List.of(id, contributor))
                                .amount(amount)
                                .message(String.format(
                                        "%s withdrawals taxed to %s (spousal contributions in %s-%s).",
                                        account.displayName(), name(contributor), from, year))
                                .build());
                    }
                }));
        inputs.rooms().forEach((personId, room) -> {
            Money tax = requireNonNull(room.tfsa().overContributionTax());
            if (tax.isPositive()) {
                warnings.add(Warning.builder()
                        .year(year)
                        .code("TFSA_OVER_CONTRIBUTION_TAX")
                        .about(List.of(personId))
                        .amount(tax)
                        .message(String.format(
                                "%s over-contributed to their TFSA: tax at 1%% a month on the excess.", name(personId)))
                        .build());
                Money excess = room.tfsa().excess();
                if (excess.isPositive()) {
                    warnings.add(overContribution(personId, "TFSA", excess));
                }
            }
            Money rrspTax = requireNonNull(room.rrsp().overContributionTax());
            if (rrspTax.isPositive()) {
                warnings.add(Warning.builder()
                        .year(year)
                        .code("RRSP_OVER_CONTRIBUTION_TAX")
                        .about(List.of(personId))
                        .amount(rrspTax)
                        .message(String.format(
                                "%s over-contributed to their RRSP: tax at 1%% a month on the excess past the buffer.",
                                name(personId)))
                        .build());
            }
            if (room.rrsp().excess().isPositive()) {
                warnings.add(overContribution(personId, "RRSP", room.rrsp().excess()));
            }
            if (room.fhsa() != null) {
                Money fhsaTax = requireNonNull(room.fhsa().overContributionTax());
                if (fhsaTax.isPositive()) {
                    warnings.add(Warning.builder()
                            .year(year)
                            .code("FHSA_OVER_CONTRIBUTION_TAX")
                            .about(List.of(personId))
                            .amount(fhsaTax)
                            .message(String.format(
                                    "%s over-contributed to their FHSA: tax at 1%% a month on the excess.",
                                    name(personId)))
                            .build());
                }
                if (room.fhsa().excess().isPositive()) {
                    warnings.add(overContribution(personId, "FHSA", room.fhsa().excess()));
                }
            }
        });
        return warnings;
    }

    private Warning overContribution(PersonId personId, String kind, Money excess) {
        return Warning.builder()
                .year(year)
                .code(kind + "_OVER_CONTRIBUTION")
                .about(List.of(personId))
                .amount(excess)
                .message(String.format("%s's %s over-contribution (left at year end).", name(personId), kind))
                .build();
    }

    private String name(PersonId personId) {
        var dep = dependants.get(personId);
        return dep != null ? dep.displayName() : timeline.getPerson(personId).displayName();
    }
}
