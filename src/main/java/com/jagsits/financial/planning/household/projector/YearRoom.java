package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.account.ContributionRoom;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/**
 * TFSA room gains the annual limit (alive and 18+) and last year's TFSA withdrawals each January 1 after the start
 * year, and is used by deposits into any of the person's TFSAs. RRSP room gains last year's earned income at the RRSP
 * rate (up to the dollar limit), and is used by deposits into their RRSPs and group RRSPs and into spousal RRSPs they
 * contribute to. Tracks all taxpayers and any dependant who owns a TFSA, FHSA, or RRSP or earns employment income.
 */
final class YearRoom {

    private final Year year;
    private final Timeline timeline;
    private final List<Person> trackedPeople;
    private final Map<PersonId, Person> peopleById;
    private final BookedFlows booked;
    private final TfsaRoomBook tfsa;
    private final FhsaRoomBook fhsa;
    private final RrspRoomBook rrsp;
    private final TablesUsed tables;

    YearRoom(
            Year year,
            Timeline timeline,
            List<Person> trackedPeople,
            BookedFlows booked,
            TfsaRoomBook tfsa,
            FhsaRoomBook fhsa,
            RrspRoomBook rrsp,
            TablesUsed tables) {
        this.year = year;
        this.timeline = timeline;
        this.trackedPeople = List.copyOf(trackedPeople);
        var byId = new LinkedHashMap<PersonId, Person>();
        trackedPeople.forEach(p -> byId.put(p.getId(), p));
        this.peopleById = Map.copyOf(byId);
        this.booked = booked;
        this.tfsa = tfsa;
        this.fhsa = fhsa;
        this.rrsp = rrsp;
        this.tables = tables;
        tfsa.startYear(year);
        fhsa.startYear(year);
        rrsp.startYear(year);
    }

    List<Person> trackedPeople() {
        return trackedPeople;
    }

    Optional<Person> findPerson(PersonId id) {
        return Optional.ofNullable(peopleById.get(id));
    }

    Optional<Money> findTfsaRoom(HouseholdLedger ledger) {
        return ledger.account()
                .findRoom()
                .filter(ContributionRoom::isTfsa)
                .flatMap(room -> findPerson(room.personId())
                        .map(person -> tfsa.remaining(person, booked.tfsaDeposited(room.personId()))));
    }

    Optional<Money> findFhsaRoom(HouseholdLedger ledger) {
        return ledger.account()
                .findRoom()
                .filter(ContributionRoom::isFhsa)
                .flatMap(room -> findPerson(room.personId())
                        .map(person -> fhsa.remaining(person, booked.fhsaDeposited(room.personId()))));
    }

    Optional<Year> findFhsaMaturityYear(Person person) {
        return fhsa.findMaximumParticipationPeriodEnd(person);
    }

    boolean isQualifyingFhsaSuccessorAge(LocalDate birthDate, LocalDate deathDate) {
        return fhsa.isQualifyingSuccessorAge(birthDate, deathDate);
    }

    Optional<Money> findRrspRoom(HouseholdLedger ledger) {
        return ledger.account()
                .findRoom()
                .filter(ContributionRoom::isRrsp)
                .flatMap(room -> findPerson(room.personId())
                        .map(person -> rrsp.remaining(person, booked.rrspContributed(room.personId()))));
    }

    Optional<Money> findRrspNewRoom(HouseholdLedger ledger) {
        return ledger.account()
                .findRoom()
                .filter(ContributionRoom::isRrsp)
                .flatMap(room -> findPerson(room.personId()).map(rrsp::newRoom));
    }

    void settleTfsaExcessTax(YearBooks books, LocalDate yearEnd) {
        settleExcessTax(
                tfsaExcessTax(),
                PersonLedger::addTfsaExcessTaxDue,
                (personId, amount) -> HouseholdFlow.TfsaExcessTax.builder()
                        .date(yearEnd)
                        .amount(amount)
                        .personId(personId)
                        .build(),
                books,
                yearEnd);
    }

    void settleRrspExcessTax(YearBooks books, LifeEvents events, LocalDate yearEnd) {
        int firstMonth =
                year.equals(timeline.getStartYear()) ? timeline.startDate().getMonthValue() : 1;
        settleExcessTax(
                rrsp.excessTax(trackedPeople, firstMonth),
                PersonLedger::addRrspExcessTaxDue,
                (personId, amount) -> HouseholdFlow.RrspExcessTax.builder()
                        .date(yearEnd)
                        .amount(amount)
                        .personId(personId)
                        .build(),
                books,
                yearEnd);
    }

    void settleFhsaExcessTax(YearBooks books, LocalDate yearEnd) {
        int firstMonth =
                year.equals(timeline.getStartYear()) ? timeline.startDate().getMonthValue() : 1;
        settleExcessTax(
                fhsa.excessTax(trackedPeople, firstMonth),
                PersonLedger::addFhsaExcessTaxDue,
                (personId, amount) -> HouseholdFlow.FhsaExcessTax.builder()
                        .date(yearEnd)
                        .amount(amount)
                        .personId(personId)
                        .build(),
                books,
                yearEnd);
    }

    /**
     * In non-last years, defers excess taxes to next year's {@link TaxPaymentSchedule} on their statutory due dates
     * (ITA ss. 207.07(1) June 30, 204.3(1) 90 days after year end). In the plan's last year, settles them on
     * {@code yearEnd} so no unpaid tax escapes the plan's end (matching {@link TaxSettlement}).
     */
    private void settleExcessTax(
            Map<PersonId, Money> owed,
            BiConsumer<PersonLedger, Money> deferToNextYear,
            BiFunction<PersonId, Money, HouseholdFlow.Scheduled> flow,
            YearBooks books,
            LocalDate yearEnd) {
        if (owed.isEmpty()) {
            return;
        }
        if (!year.equals(timeline.getLastYear())) {
            owed.forEach((personId, amount) -> deferToNextYear.accept(books.person(personId), amount));
            return;
        }
        var byAccount = new LinkedHashMap<HouseholdLedger, Money>();
        owed.forEach((personId, amount) -> {
            booked.book(flow.apply(personId, amount));
            if (amount.isPositive()) {
                byAccount.merge(books.cashAccountOf(personId), amount, Money::plus);
            }
        });
        byAccount.forEach((account, amount) -> books.pay(amount, account, yearEnd, FlowOrigin.TAX));
    }

    private Map<PersonId, Money> tfsaExcessTax() {
        int firstMonth =
                year.equals(timeline.getStartYear()) ? timeline.startDate().getMonthValue() : 1;
        return tfsa.excessTax(trackedPeople, firstMonth, booked::tfsaDeposited, booked::tfsaWithdrawn);
    }

    /** Schedule 7 line 10. */
    Map<PersonId, Money> rrspContributionsAvailable(List<PersonId> people) {
        var available = new LinkedHashMap<PersonId, Money>();
        for (var id : people) {
            available.put(
                    id,
                    rrsp.contributionsAvailable(
                            timeline.getPerson(id),
                            booked::rrspContributed,
                            booked::rrspQualifyingGroupPlan,
                            booked::rrspSpousal,
                            booked::rrspPlanWithdrawals,
                            booked::llpQualifyingStudentYears));
        }
        return available;
    }

    void prepareFhsa() {
        fhsa.prepare(
                trackedPeople,
                booked::fhsaDeposited,
                booked::fhsaQualifyingWithdrawn,
                booked::fhsaTaxableWithdrawn,
                booked::fhsaTransferredToRrsp);
    }

    void prepareRrsp() {
        rrsp.prepare(
                trackedPeople,
                RrspRoomBook.YearActivity.builder()
                        .contributions(booked::rrspContributed)
                        .qualifying(booked::rrspQualifyingGroupPlan)
                        .spousal(booked::rrspSpousal)
                        .received(booked::rrspReceived)
                        .planWithdrawals(booked::rrspPlanWithdrawals)
                        .llpStudentYears(booked::llpQualifyingStudentYears)
                        .build());
    }

    Map<PersonId, PersonRoom> close(Map<PersonId, ReturnAmounts> returns) {
        var rooms = new LinkedHashMap<PersonId, PersonRoom>();
        for (var person : trackedPeople) {
            var id = person.getId();
            tfsa.close(person, booked.tfsaDeposited(id), booked.tfsaWithdrawn(id));
            if (fhsa.isTracked(id)) {
                Money fhsaDeduction =
                        returns.getOrDefault(id, ReturnAmounts.NONE).fhsaDeduction();
                fhsa.close(
                        person,
                        booked.fhsaDeposited(id),
                        fhsaDeduction,
                        booked.fhsaQualifyingWithdrawn(id),
                        booked.fhsaTaxableWithdrawn(id),
                        booked.fhsaTransferredToRrsp(id));
            }
            rooms.put(
                    id,
                    PersonRoom.builder()
                            .tfsa(tfsa.room(id))
                            .rrsp(rrsp.room(id))
                            .fhsa(fhsa.findRoom(id).orElse(null))
                            .tables(tables)
                            .build());
        }
        return rooms;
    }
}
