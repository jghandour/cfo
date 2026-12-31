package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.Contribution;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.OtherContribution;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.OtherEap;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.OtherRefundOfPayments;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.Withdrawal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One beneficiary's RESP year walked in time: each contribution's grant on what was paid before it (CESA s. 5(2) to
 * (4), (10); CESR s. 4), each EAP's parts on the balances immediately before it (CESR s. 10), each refund of
 * contributions' grant repayment (s. 11) and the excess at each month's end (ITA ss. 204.9(1), 204.91(1)). A grant is
 * paid on application (CESA s. 5(1)), never at its contribution, and the request gives no day of payment: by convention
 * each contribution's grant is paid at the end of its day, after the day's withdrawals, so those are judged on the plan
 * as it stood at the day's start and a contribution is assisted (CESR s. 1) from the next day. An EAP the law refuses
 * (past its limit, ITA s. 146.1(2)(g.1); past the total available, CESR s. 10(2.2)) is reported and is none made for
 * every entry after it, its own day's later ones included: within a day the withdrawals are walked in the request's
 * order, each tested against what the entries accepted before it leave.
 */
final class RespYearWalk {

    /** What the year's grants turn on that the walk doesn't change. */
    @Builder
    record Terms(
            boolean grantPayable,
            boolean sixteenOrSeventeen,
            Money basicRoomAvailable,
            @Nullable AdditionalTier additional,
            List<BondCredit> bonds) {

        Terms {
            bonds = List.copyOf(bonds);
        }
    }

    /** A Canada Learning Bond paid into the CLB account on the day (CESA s. 6(2)), and its fee (CESR s. 15). */
    @Builder
    record BondCredit(LocalDate date, Money amount, Money adminFee) {}

    /** The additional amount's rate and most for the year (CESA s. 5(4)). */
    @Builder
    record AdditionalTier(Rate rate, Money max) {}

    @Builder
    record Walked(
            Money basicCesg,
            Money additionalCesg,
            Money otherBasicCesg,
            Money otherAdditionalCesg,
            Money assistedContributions,
            Money eligibleContributions,
            Money yearContributionsNotWithdrawn,
            Money contributionsBeforeYearOf16NotWithdrawn,
            Money clbPortion,
            Money cesgPortion,
            Money provincialGrantPortion,
            Money incomePortion,
            Money grantRepayment,
            Money clbRepayment,
            List<Money> monthEndExcess,
            Money eapAvailable,
            List<Paid> eapsPaid,
            List<ValidationError> refused) {

        Walked {
            monthEndExcess = List.copyOf(monthEndExcess);
            eapsPaid = List.copyOf(eapsPaid);
            refused = List.copyOf(refused);
        }
    }

    /**
     * Within a day: the bonds paid, then the other plans' contributions and refunds, then this plan's contributions,
     * then its withdrawals in the request's order, this plan's grants of the day paid after them all ({@link
     * #payTheDaysGrants}). An other plan's grant is given as paid in full, which it could be only if paid before this
     * plan's of the day.
     */
    private enum Kind {
        BOND,
        OTHER_CONTRIBUTION,
        OTHER_REFUND,
        CONTRIBUTION,
        WITHDRAWAL
    }

    @Builder
    private record Event(LocalDate date, Kind kind, int index) {}

    /** An EAP the walk accepted, which the limits' periods count. */
    @Builder
    record Paid(LocalDate date, Money amount) {}

    private final RespRules rules;
    private final RespRequest request;
    private final Terms terms;

    private Money yearContributions = Money.ZERO;
    private Money otherYearContributions = Money.ZERO;
    private Money subscriberOtherYearContributions = Money.ZERO;
    private Money basicPaid = Money.ZERO;
    private Money additionalPaid = Money.ZERO;
    private Money otherBasicPaid = Money.ZERO;
    private Money otherAdditionalPaid = Money.ZERO;
    private Money lifetimeCesg;
    private Money assisted;
    private Money assistedInYear = Money.ZERO;
    private Money eligible = Money.ZERO;
    private Money yearOwnWithdrawn = Money.ZERO;
    private Money beforeYearOf16;
    /**
     * This plan's contributions of the year made on earlier days and not withdrawn, by what refunds say they return.
     */
    private Money yearOwnLeft = Money.ZERO;
    /** What is left, after the day's withdrawals so far, of each of this plan's contributions of the day, in order. */
    private final List<Money> theDaysLeft = new ArrayList<>();
    /** The first day of the year no additional amount is paid on a contribution (CESR s. 4(3)); none, null. */
    private @Nullable LocalDate additionalBarredFrom;

    private Money grantAccount;
    private Money clbAccount;
    private Money provincial;
    private Money income;
    private Money eapCesg;
    private Money clbPortion = Money.ZERO;
    private Money cesgPortion = Money.ZERO;
    private Money provincialPortion = Money.ZERO;
    private Money incomePortion = Money.ZERO;
    private Money repayment = Money.ZERO;
    private Money clbRepayment = Money.ZERO;
    private Money excessWithdrawn = Money.ZERO;
    private final List<Paid> eapsAccepted = new ArrayList<>();
    private final List<ValidationError> refused = new ArrayList<>();

    private RespYearWalk(RespRules rules, RespRequest request, Terms terms) {
        this.rules = rules;
        this.request = request;
        this.terms = terms;
        this.lifetimeCesg = request.getPriorLifetimeCesg();
        this.assisted = request.getAssistedContributionsBalance();
        // Read only in the years of 16 and 17, where the request gives it (BeforeYearOf16Given).
        this.beforeYearOf16 =
                request.findContributionsBeforeYearOf16NotWithdrawn().orElse(Money.ZERO);
        this.additionalBarredFrom = request.isAssistedContributionsWithdrawnInTwoPrecedingYears()
                ? request.getYear().atDay(1)
                : request.findOtherAssistedContributionsWithdrawalDate().orElse(null);
        this.grantAccount = request.getGrantAccountBalance();
        this.clbAccount = request.getClbAccountBalance();
        this.provincial = request.getProvincialGrantBalance();
        this.income = request.getAccumulatedIncomeBalance();
        this.eapCesg = request.getPriorEapCesg();
    }

    /**
     * The plan as it stands at the start of {@code day}: the year's transactions dated before it, their grants paid,
     * and the bonds in the CLB account from it.
     */
    static Walked atStartOf(RespRules rules, RespRequest request, Terms terms, LocalDate day) {
        return new RespYearWalk(rules, request, terms).walk(day, false);
    }

    /**
     * The plan after {@code day}'s own transactions and before the day's grants are paid (they are paid after its
     * withdrawals): what another payment on the day would find.
     */
    static Walked afterTheWithdrawalsOf(RespRules rules, RespRequest request, Terms terms, LocalDate day) {
        return new RespYearWalk(rules, request, terms).walk(day, true);
    }

    private Walked walk(LocalDate startOf, boolean throughIt) {
        var events = events(startOf, throughIt);
        var monthEnds = new ArrayList<Money>(12);
        int next = 0;
        for (Month month : Month.values()) {
            while (next < events.size() && events.get(next).date().getMonth() == month) {
                var event = events.get(next++);
                apply(event);
                boolean lastOfItsDay =
                        next == events.size() || !events.get(next).date().equals(event.date());
                if (lastOfItsDay && event.date().isBefore(startOf)) {
                    payTheDaysGrants(event.date());
                }
            }
            monthEnds.add(netExcess());
        }
        return Walked.builder()
                .basicCesg(basicPaid)
                .additionalCesg(additionalPaid)
                .otherBasicCesg(otherBasicPaid)
                .otherAdditionalCesg(otherAdditionalPaid)
                .assistedContributions(assistedInYear)
                .eligibleContributions(eligible)
                .yearContributionsNotWithdrawn(
                        allYearContributions().minus(yearOwnWithdrawn).atLeastZero())
                .contributionsBeforeYearOf16NotWithdrawn(beforeYearOf16)
                .clbPortion(clbPortion)
                .cesgPortion(cesgPortion)
                .provincialGrantPortion(provincialPortion)
                .incomePortion(incomePortion)
                .grantRepayment(repayment)
                .clbRepayment(clbRepayment)
                .monthEndExcess(monthEnds)
                .eapAvailable(eapAvailable())
                .eapsPaid(List.copyOf(eapsAccepted))
                .refused(List.copyOf(refused))
                .build();
    }

    /** The transactions dated before {@code startOf}, with its own where asked, and the bonds in the account by it. */
    private List<Event> events(LocalDate startOf, boolean throughIt) {
        LocalDate before = throughIt ? startOf.plusDays(1) : startOf;
        var events = new ArrayList<Event>();
        var bonds = terms.bonds();
        for (int i = 0; i < bonds.size(); i++) {
            if (!bonds.get(i).date().isAfter(startOf)) {
                events.add(Event.builder()
                        .date(bonds.get(i).date())
                        .kind(Kind.BOND)
                        .index(i)
                        .build());
            }
        }
        var contributions = request.getContributions();
        for (int i = 0; i < contributions.size(); i++) {
            if (contributions.get(i).getDate().isBefore(before)) {
                events.add(Event.builder()
                        .date(contributions.get(i).getDate())
                        .kind(Kind.CONTRIBUTION)
                        .index(i)
                        .build());
            }
        }
        var others = request.getOtherContributions();
        for (int i = 0; i < others.size(); i++) {
            if (others.get(i).getDate().isBefore(before)) {
                events.add(Event.builder()
                        .date(others.get(i).getDate())
                        .kind(Kind.OTHER_CONTRIBUTION)
                        .index(i)
                        .build());
            }
        }
        var otherRefunds = request.getOtherRefundsOfPayments();
        for (int i = 0; i < otherRefunds.size(); i++) {
            if (otherRefunds.get(i).getDate().isBefore(before)) {
                events.add(Event.builder()
                        .date(otherRefunds.get(i).getDate())
                        .kind(Kind.OTHER_REFUND)
                        .index(i)
                        .build());
            }
        }
        var withdrawals = request.getWithdrawals();
        for (int i = 0; i < withdrawals.size(); i++) {
            if (withdrawals.get(i).getDate().isBefore(before)) {
                events.add(Event.builder()
                        .date(withdrawals.get(i).getDate())
                        .kind(Kind.WITHDRAWAL)
                        .index(i)
                        .build());
            }
        }
        events.sort(Comparator.comparing(Event::date).thenComparing(Event::kind).thenComparingInt(Event::index));
        return events;
    }

    private void apply(Event event) {
        switch (event.kind()) {
            case BOND ->
                clbAccount = clbAccount.plus(terms.bonds().get(event.index()).amount());
            case CONTRIBUTION -> contribute(request.getContributions().get(event.index()));
            case OTHER_CONTRIBUTION ->
                otherContribution(request.getOtherContributions().get(event.index()));
            case OTHER_REFUND -> otherRefund(request.getOtherRefundsOfPayments().get(event.index()));
            case WITHDRAWAL -> withdraw(event.index(), request.getWithdrawals().get(event.index()));
        }
    }

    /** A contribution of this plan's: made now, its grant paid at the end of its day. */
    private void contribute(Contribution contribution) {
        yearContributions = yearContributions.plus(contribution.getAmount());
        theDaysLeft.add(contribution.getAmount());
    }

    /**
     * The grants on this plan's contributions of the day, in order, each on what the day's withdrawals left of it (CESR
     * s. 4(1): a grant "in respect of a contribution that has been made ... and has not been withdrawn"), its
     * conditions read as they stand after them. CESR s. 4(1)(d): the contribution tested whole, with every other
     * contribution made by the end of its day (the calculator's convention for "all other contributions ... made",
     * which the words don't bound in time).
     */
    private void payTheDaysGrants(LocalDate day) {
        boolean withinLifetimeLimit = !madeByTheEndOf(day).isGreaterThan(rules.lifetimeContributionLimit());
        for (Money left : theDaysLeft) {
            if (left.isPositive() && terms.grantPayable() && sixteenOrSeventeenMet() && withinLifetimeLimit) {
                eligible = eligible.plus(left);
                grant(left, day);
            }
            yearOwnLeft = yearOwnLeft.plus(left);
        }
        theDaysLeft.clear();
    }

    /**
     * ITA s. 204.9(1)'s B and, the subscriber's, A: a contribution outside this plan earns no grant in it, and the
     * grants paid on it in its own plan are among those "paid before that time ... in respect of the beneficiary"
     * (CESA s. 5(2)(b)(iii), (4)(b)(iii), (10)), taken as paid on its day, before this plan's of that day.
     */
    private void otherContribution(OtherContribution contribution) {
        otherYearContributions = otherYearContributions.plus(contribution.getAmount());
        otherBasicPaid = otherBasicPaid.plus(contribution.getBasicCesg());
        otherAdditionalPaid = otherAdditionalPaid.plus(contribution.getAdditionalCesg());
        lifetimeCesg = lifetimeCesg.plus(contribution.getBasicCesg()).plus(contribution.getAdditionalCesg());
        if (contribution.isBySubscriber()) {
            subscriberOtherYearContributions = subscriberOtherYearContributions.plus(contribution.getAmount());
        }
    }

    /**
     * Another plan's refund of payments: what it returns of the year's own contributions and of those before the year
     * of 16 is withdrawn from RESPs (CESR s. 4(1)(c)), and one the subscriber withdrew withdraws the excess there is
     * (ITA s. 204.91(1)(b)). It takes nothing of this plan's contributions, and no contribution made (s. 204.9(1)).
     */
    private void otherRefund(OtherRefundOfPayments refund) {
        yearOwnWithdrawn = yearOwnWithdrawn.plus(refund.getContributionsOfTheYear());
        beforeYearOf16 =
                beforeYearOf16.minus(refund.getContributionsBeforeYearOf16()).atLeastZero();
        if (refund.isBySubscriber()) {
            excessWithdrawn = excessWithdrawn.plus(refund.getAmount().min(netExcess()));
        }
    }

    /** Every contribution in respect of the beneficiary made by the end of the day, this plan's and the others'. */
    private Money madeByTheEndOf(LocalDate day) {
        return Stream.concat(
                        request.getContributions().stream()
                                .filter(c -> !c.getDate().isAfter(day))
                                .map(Contribution::getAmount),
                        request.getOtherContributions().stream()
                                .filter(c -> !c.getDate().isAfter(day))
                                .map(OtherContribution::getAmount))
                .reduce(request.getPriorLifetimeContributions(), Money::plus);
    }

    /** CESR s. 4(1)(c): in the year of 16 or 17, $2,000 before the year of 16 not withdrawn, or four years of $100. */
    private boolean sixteenOrSeventeenMet() {
        return !terms.sixteenOrSeventeen()
                || !beforeYearOf16.isLessThan(rules.age16And17MinCumulative())
                || request.findYearsWithMin100BeforeAge16().orElse(0) >= rules.age16And17MinYears();
    }

    /**
     * Each contribution's grant its own payment, to the cent, half up (a convention: the Act gives no rounding). The
     * $7,200 (CESA s. 5(10)) cuts the additional amount first, the basic grant kept (a convention: s. 5(10) names no
     * part; s. 5(4)'s amount "is increased by"). An assisted contribution is the whole contribution (CESR s. 1).
     */
    private void grant(Money amount, LocalDate day) {
        Money basic = amount.times(rules.basicCesgRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .min(rules.annualBasicCesgMax()
                        .min(terms.basicRoomAvailable())
                        .minus(basicPaid)
                        .minus(otherBasicPaid)
                        .atLeastZero());
        Money additional = additional(amount, day);
        Money lifetimeLeft = rules.lifetimeCesgMax().minus(lifetimeCesg).atLeastZero();
        basic = basic.min(lifetimeLeft);
        additional = additional.min(lifetimeLeft.minus(basic));
        Money paid = basic.plus(additional);
        if (paid.isPositive()) {
            assisted = assisted.plus(amount);
            assistedInYear = assistedInYear.plus(amount);
        }
        basicPaid = basicPaid.plus(basic);
        additionalPaid = additionalPaid.plus(additional);
        lifetimeCesg = lifetimeCesg.plus(paid);
        grantAccount = grantAccount.plus(paid);
    }

    /**
     * CESA s. 5(4); none from the day assisted contributions were withdrawn other than as CESR s. 4(3) excepts, that
     * day included ("the period that begins on the day of the withdrawal"), from this plan or another of the
     * beneficiary's ("in respect of an individual who was a beneficiary under the RESP", whichever plan the
     * contribution is to), or through the year where it was in either of the two years before.
     */
    private Money additional(Money amount, LocalDate day) {
        var tier = terms.additional();
        if (tier == null || (additionalBarredFrom != null && !additionalBarredFrom.isAfter(day))) {
            return Money.ZERO;
        }
        return amount.times(tier.rate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .min(tier.max().minus(additionalPaid).minus(otherAdditionalPaid).atLeastZero());
    }

    private void withdraw(int index, Withdrawal withdrawal) {
        switch (withdrawal.getType()) {
            case EAP -> eap(index, withdrawal);
            case PSE, NON_EDUCATIONAL_REFUND, EXCESS_WITHDRAWAL -> refund(withdrawal);
            case AIP -> aip(withdrawal);
        }
    }

    /**
     * CESR s. 10: each part by its formula once, on the balances immediately before the payment, to the cent, half up;
     * nothing refills what s. 10(2)(b)'s $7,200 cuts. A payment the plan can't make (ITA s. 146.1(2)(g.1)) or past the
     * total available, which is no EAP (s. 146.1(1): "other than a refund of payments"), is refused and none made.
     */
    private void eap(int index, Withdrawal eap) {
        Money amount = eap.getAmount();
        String amountField = "withdrawals[" + index + "].amount";
        boolean permitted = withinLimits(index, eap);
        Money available = eapAvailable();
        boolean pastAvailable = amount.isGreaterThan(available);
        if (pastAvailable && refused.stream().noneMatch(e -> e.field().equals(amountField))) {
            refused.add(ValidationError.of(
                    amountField,
                    "is more than the $" + available.asWritten() + " available for an EAP (CESR s. 10(2.2))"));
        }
        if (!permitted || pastAvailable) {
            return;
        }
        eapsAccepted.add(Paid.builder().date(eap.getDate()).amount(amount).build());
        if (!available.isPositive()) {
            return;
        }
        Money clb = part(amount, clbInEap(), available);
        Money grant = part(amount, grantInEap(), available)
                .min(rules.lifetimeCesgMax().minus(eapCesg).atLeastZero());
        Money fromIncome = part(amount, income, available);
        Money fromProvincial = part(amount, provincial, available);
        clbAccount = clbAccount.minus(clb);
        grantAccount = grantAccount.minus(grant);
        income = income.minus(fromIncome);
        provincial = provincial.minus(fromProvincial);
        eapCesg = eapCesg.plus(grant);
        clbPortion = clbPortion.plus(clb);
        cesgPortion = cesgPortion.plus(grant);
        incomePortion = incomePortion.plus(fromIncome);
        provincialPortion = provincialPortion.plus(fromProvincial);
    }

    /**
     * ITA s. 146.1(2)(g.1): to a beneficiary in a specified educational program only once 16 ((i)(B)); in a qualifying
     * program not yet enrolled 13 consecutive weeks, with the other payments of the 12 months ending at it at most
     * $8,000 ((ii)(A)(II)); in a specified program, of the 13 weeks, $4,000 ((ii)(B)); either, the Minister's greater
     * amount where given. The limit is tested only where the age passes; each refusal on its own field.
     */
    private boolean withinLimits(int index, Withdrawal eap) {
        LocalDate day = eap.getDate();
        if (!rules.eapAgeReached(request.getBirthDate(), day, eap.getProgram())) {
            refused.add(ValidationError.of(
                    "withdrawals[" + index + "].program",
                    "a specified educational program's EAP is for a beneficiary 16 or older"));
            return false;
        }
        var limit = rules.eapLimit(
                day,
                eap.getProgram(),
                eap.isEnrolledThirteenConsecutiveWeeks(),
                request.findApprovedEapLimit().orElse(null));
        if (limit.isEmpty()) {
            return true;
        }
        Money total = paidInPeriod(rules.eapPeriodStartsAfter(day, eap.getProgram()), day)
                .plus(eap.getAmount());
        if (!total.isGreaterThan(limit.get())) {
            return true;
        }
        refused.add(ValidationError.of(
                "withdrawals[" + index + "].amount",
                "with the other EAPs in the period ending at it, $" + total.inWholeDollars() + ", more than $"
                        + limit.get().inWholeDollars() + " (s. 146.1(2)(g.1)(ii))"));
        return false;
    }

    /**
     * The other payments s. 146.1(2)(g.1)(ii) counts in the period after {@code from} ending on {@code day}: the other
     * EAPs given and the year's accepted so far, the day's earlier ones in the request's order included (a convention:
     * the law orders none within a day; the alternative, a day's payments judged together, would refuse a payment
     * within its limit alone for one the plan can't make, or refuse both of two that pass it together).
     */
    private Money paidInPeriod(LocalDate from, LocalDate day) {
        Money others = request.getOtherEaps().stream()
                .filter(e -> e.getDate().isAfter(from) && !e.getDate().isAfter(day))
                .map(OtherEap::getAmount)
                .reduce(Money.ZERO, Money::plus);
        return eapsAccepted.stream()
                .filter(p -> p.date().isAfter(from) && !p.date().isAfter(day))
                .map(Paid::amount)
                .reduce(others, Money::plus);
    }

    /**
     * An accumulated income payment, a payment under paragraph (b) of "trust" (ITA s. 146.1(1)): CESR s. 11(3)(c), (4)
     * make repayable the lesser of the grant and CLB accounts immediately before it, Y, and (C × Y)/(Y + G), C the
     * property's fair market value, G the provincial amounts; left out, C is taken as no less than Y + G. Section 11(4)
     * gives one amount for the accounts together: each is debited (s. 11(8)) in proportion to its balance, to the cent,
     * half up, the CLB account the rest (a convention). The payment itself comes out of the accumulated income.
     */
    private void aip(Withdrawal aip) {
        Money accounts = grantAccount.plus(clbAccount);
        if (accounts.isPositive()) {
            Money repaid = aip.findPropertyFairMarketValue()
                    .map(c -> c.proRata(accounts, accounts.plus(provincial))
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                            .min(accounts))
                    .orElse(accounts);
            Money fromGrant = repaid.proRata(grantAccount, accounts)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .min(grantAccount);
            Money fromClb = repaid.minus(fromGrant);
            grantAccount = grantAccount.minus(fromGrant);
            clbAccount = clbAccount.minus(fromClb);
            repayment = repayment.plus(fromGrant);
            clbRepayment = clbRepayment.plus(fromClb);
        }
        income = income.minus(aip.getAmount()).atLeastZero();
    }

    private static Money part(Money amount, Money balance, Money available) {
        return amount.proRata(balance, available).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** CESR s. 10(2.2): the total available to the beneficiary for an EAP. */
    private Money eapAvailable() {
        return income.plus(provincial).plus(clbInEap()).plus(grantInEap());
    }

    /** s. 10(2.2)(c), (3). */
    private Money clbInEap() {
        return request.isResidentInCanada() ? clbAccount : Money.ZERO;
    }

    /** s. 10(2.2)(d), (3). */
    private Money grantInEap() {
        return request.isResidentInCanada() && eapCesg.isLessThan(rules.lifetimeCesgMax()) ? grantAccount : Money.ZERO;
    }

    /**
     * A refund of contributions: the assisted ones first (CESR s. 2(a)), which are earlier days', the day's own not yet
     * assisted. Where no beneficiary is eligible for an EAP, the grant repaid on them (s. 11(1)) and the additional
     * amount barred from the day (s. 4(3)), the day's own contributions included, unless it is all or part of the
     * excess there is at the time while the year's excess amount is at most $4,000 (ss. 11(2), 4(3)(c)): the type
     * states the withdrawal's purpose and the facts bound it, so a refund typed for education repays where no one is
     * eligible, and one typed as an excess is excepted only within the excess there is and the $4,000. It withdraws the
     * excess there is at the time (ITA s. 204.91(1)(b)), and of the day's own contributions what
     * {@link #takeTheDaysOwn} says.
     */
    private void refund(Withdrawal withdrawal) {
        Money amount = withdrawal.getAmount();
        boolean excessExcepted = withdrawal.getType() == Withdrawal.Type.EXCESS_WITHDRAWAL
                && !amount.isGreaterThan(netExcess())
                && !excessAmountForYear().isGreaterThan(rules.noGrantRepaymentExcessCap());
        boolean repayable = !request.isBeneficiaryEligibleForEap() && !excessExcepted;
        Money assistedWithdrawn = amount.min(assisted);
        if (assistedWithdrawn.isPositive() && repayable) {
            barFrom(withdrawal.getDate());
            Money repaid = grantAccount
                    .proRata(assistedWithdrawn, assisted)
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                    .min(grantAccount);
            grantAccount = grantAccount.minus(repaid);
            repayment = repayment.plus(repaid);
        }
        assisted = assisted.minus(assistedWithdrawn);
        takeTheDaysOwn(withdrawal, amount.minus(assistedWithdrawn));
        excessWithdrawn = excessWithdrawn.plus(amount.min(netExcess()));
        beforeYearOf16 = beforeYearOf16
                .minus(withdrawal.getContributionsBeforeYearOf16())
                .atLeastZero();
        yearOwnWithdrawn = yearOwnWithdrawn.plus(withdrawal.getContributionsOfTheYear());
    }

    /**
     * Which unassisted contributions made after 1997 a refund takes CESR s. 2 leaves open; the request says how much of
     * the year's it returns ({@code contributionsOfTheYear}). The calculator's convention: the day's own contributions
     * last, so a refund takes them only where what it returns of the year's goes past the year's earlier contributions
     * not withdrawn, and only as far as its unassisted part ({@code unassisted}) goes; among the day's own, in the
     * request's order. The alternative, the day's own first among the year's, would cost a contribution its grant while
     * contributions on which no grant can now be paid stood before it.
     */
    private void takeTheDaysOwn(Withdrawal withdrawal, Money unassisted) {
        Money ofTheYear = withdrawal.getContributionsOfTheYear();
        Money fromEarlierDays = ofTheYear.min(yearOwnLeft);
        yearOwnLeft = yearOwnLeft.minus(fromEarlierDays);
        Money reach = ofTheYear.minus(fromEarlierDays).min(unassisted);
        for (int i = 0; i < theDaysLeft.size() && reach.isPositive(); i++) {
            Money taken = reach.min(theDaysLeft.get(i));
            theDaysLeft.set(i, theDaysLeft.get(i).minus(taken));
            reach = reach.minus(taken);
        }
    }

    private void barFrom(LocalDate day) {
        if (additionalBarredFrom == null || day.isBefore(additionalBarredFrom)) {
            additionalBarredFrom = day;
        }
    }

    /**
     * ITA s. 204.9(1) "excess amount" (b): the year's contributions so far by all subscribers into all plans in
     * respect of the beneficiary past what the lifetime limit left.
     */
    private Money excessAmountForYear() {
        Money room = rules.lifetimeContributionLimit()
                .minus(request.getPriorLifetimeContributions())
                .atLeastZero();
        return allYearContributions().minus(room).atLeastZero();
    }

    private Money allYearContributions() {
        return yearContributions.plus(otherYearContributions);
    }

    /**
     * s. 204.9(1) "subscriber's share of the excess amount": (A/B) × C, A the subscriber's contributions in the year so
     * far (this plan's and theirs into others), B all subscribers', C the excess amount; to the cent, half up (a
     * convention: the Act gives no rounding; T1E-OVP's line 11 ratio is unrounded too).
     */
    private Money subscribersShare() {
        Money excess = excessAmountForYear();
        if (!excess.isPositive()) {
            return Money.ZERO;
        }
        return excess.proRata(yearContributions.plus(subscriberOtherYearContributions), allYearContributions())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** s. 204.91(1): the gross cumulative excess, the subscriber's share, less the portion of it withdrawn. */
    private Money netExcess() {
        return request.getPriorYearEndExcess()
                .plus(subscribersShare())
                .minus(excessWithdrawn)
                .atLeastZero();
    }
}
