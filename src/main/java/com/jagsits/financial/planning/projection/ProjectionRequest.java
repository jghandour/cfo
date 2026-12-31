package com.jagsits.financial.planning.projection;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import com.jagsits.financial.common.validation.UniqueIds;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator;
import com.jagsits.financial.estate.EstateTaxationYears;
import com.jagsits.financial.estate.ProbateCalculator;
import com.jagsits.financial.estate.SharesAtDeathCalculator;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.payroll.PayrollCalculator;
import com.jagsits.financial.personal.attribution.CorporateAttributionCalculator;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.OasCalculator;
import com.jagsits.financial.personal.registered.RrspCalculator;
import com.jagsits.financial.personal.registered.TfsaCalculator;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.OneCashFlowAccount;
import com.jagsits.financial.planning.account.ShareholderLoanAccount;
import com.jagsits.financial.planning.budget.Budget;
import com.jagsits.financial.planning.common.Assumptions;
import com.jagsits.financial.planning.common.Elements;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.DividendsThroughTrusts;
import com.jagsits.financial.planning.corporation.model.InterCorporateLoan;
import com.jagsits.financial.planning.debt.Debt;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.account.OwnedByPerson;
import com.jagsits.financial.planning.household.business.Business;
import com.jagsits.financial.planning.household.drawdown.Drawdown;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.loan.SpousalLoan;
import com.jagsits.financial.planning.insurance.LifeInsurancePolicy;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.OutsidePerson;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.Relationship;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.validation.*;
import com.jagsits.financial.planning.property.Property;
import com.jagsits.financial.planning.stress.StressCase;
import com.jagsits.financial.planning.trust.Trust;
import com.jagsits.financial.realty.RealPropertyPolicy;
import jakarta.validation.GroupSequence;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** The API is stateless: each call carries the full request. Amounts are annual, CAD, in startDate dollars. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@OneOrTwoTaxpayers
@KnownRelationshipPeople
@KnownWillPeople
@ValidSupporters
@NamedParentsAreParents
@SharedCustodyParentsApart
@DependantsShareableApart
@CommonLawPartnersByTwelveMonths
@UnionsDontOverlap
@KnownPersonReferences
@DonorNamedWhereNotSpouses
@KnownDebtReferences
@KnownBudgetAccounts
@ValidBonuses
@LastPayInTheYearBeforeStart
@NotRecoveredBeforeStart
@ValidTopUps
@ValidConversions
@ValidFundingOrder
@UniqueAccountIds
@UnambiguousIds
@PostRetirementBenefitsInPay
@ValidSpousalContributors
@ValidSpousalLoans
@ValidInterCorporateLoans
@AccountReturnsDefined
@OwnedSinceBeforeStart
@ShareLossFactsWhereTheyApply
@ValidSpousalRolloverElections
@FitsTimeline
@KnownCorporationReferences
@KnownBusinessReferences
@KnownTrustReferences
@ValidTrustRollouts
@LifetimeBenefitTrusts
@TrustsCreatedInTime
@ValidFreezes
@AcyclicOwnership
@TrustPaymentsNotCircular
@KnownInsuranceReferences
@OnePrincipalResidence
@ValidProperties
@LifConversionAllowed
@LockedInFundOfJurisdiction
@RespOpeningFacts
@PartialUnlockingAllowed
@KnownEventReferences
@ShareholderDebtsRepaid
@UnpaidRemittancesFromStart
@OpeningTaxYearsBeforeStart
@OpeningNetCapitalLossYears
@OpeningNonCapitalLossYears
@OpeningPre1986CapitalLossBalance
@OpeningTrustMinimumTaxYears
@OpeningTrustDividendsOnTheShares
@PaidBeforeStartInItsYear
@WindsUpInTheEstatesFirstThreeYears
@PipelineHeldWholly
@YearEndHeirsRelated
@YearEndNoFreeze
@YearEndNoRollout
@YearEndTrustBeneficiariesKept
@SpecifiedClassesIssuedWithPrescribedRate
@FromFirstStoredYear({
    PersonalTaxCalculator.class,
    PayrollCalculator.class,
    OasCalculator.class,
    GisCalculator.class,
    CppCalculator.class,
    WithdrawalLimitsCalculator.class,
    RrspCalculator.class,
    TfsaCalculator.class,
    SalesTaxCreditCalculator.class,
    ChildBenefitCalculator.class,
    CorporateTaxCalculator.class,
    HstCalculator.class,
    ProbateCalculator.class,
    EstateIncomeTaxCalculator.class,
    SharesAtDeathCalculator.class,
    CorporateAttributionCalculator.class
})
@GroupSequence({Elements.class, ProjectionRequest.class})
public class ProjectionRequest implements YearsRead {

    /** Not used in the projection. */
    @Size(max = 100)
    @Nullable
    String name;

    /** Also the date real dollars are in. Defaults to today (PlanNormalizer). */
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate startDate;

    /**
     * The year the plan starts in is the first it reads every calculator's tables of: a start before the latest of
     * their first stored years is refused.
     */
    @Override
    public List<YearRead> yearsRead() {
        return findStartDate()
                .map(start -> List.of(YearRead.of(Year.from(start), "startDate")))
                .orElse(List.of());
    }

    public Optional<LocalDate> findStartDate() {
        return Optional.ofNullable(startDate);
    }

    @JsonIgnore
    public LocalDate getStartDate() {
        return findStartDate().orElseThrow(() -> new IllegalStateException("The start date isn't resolved"));
    }

    @NotEmpty
    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid Person> people = List.of();

    /**
     * Empty with two taxpayers: they are a couple from before the plan.
     */
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid Relationship> relationships = List.of();

    /**
     * The people outside the plan its wills and trusts name (estateTrusteeIds, newEstateTrusteeIds,
     * giftOverBeneficiaries, trusteeIds, newTrusteeIds), and whom they're related to.
     */
    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid OutsidePerson> outsidePeople = List.of();

    /**
     * Who of a couple supports their spouse for the spouse amount (ITA s. 118(1)(a)): required for a couple
     * (empty list where neither supports, one or both where they do); absent or empty when there is no couple.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "118(1)(a)", name = "Married or common-law partnership status")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    List<@NotNull(groups = Elements.class) PersonId> supporterIds;

    public Optional<List<PersonId>> findSupporterIds() {
        return Optional.ofNullable(supporterIds);
    }

    public boolean supportsSpouse(PersonId id) {
        return supporterIds != null && supporterIds.contains(id);
    }

    /**
     * Whether the plan has two taxpayers who are spouses in any year of the plan (no union relationship listed means a
     * couple from before the plan; a listed union ending before the start date's year leaves them apart throughout).
     */
    @JsonIgnore
    @SuppressWarnings("ConstantValue")
    public boolean hasCouple() {
        if (getTaxpayers().size() != 2) {
            return false;
        }
        if (relationships == null) {
            return true;
        }
        var unions = relationships.stream()
                .filter(com.jagsits.financial.planning.person.UnionRelationship.class::isInstance)
                .map(com.jagsits.financial.planning.person.UnionRelationship.class::cast)
                .toList();
        if (unions.isEmpty()) {
            return true;
        }
        var startYearFirst = findStartDate().map(d -> Year.from(d).atDay(1)).orElse(null);
        return unions.stream()
                .anyMatch(u -> u.findEndDate().isEmpty()
                        || startYearFirst == null
                        || !u.findEndDate().get().isBefore(startYearFirst));
    }

    @NotNull
    @Valid
    Assumptions assumptions;

    @NotNull
    @Valid
    Budget budget;

    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid Income> incomes = List.of();

    /** Unincorporated businesses (sole proprietorships) carried on by taxpayers in the plan (Form T2125, ITA s. 9). */
    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid Business> businesses = List.of();

    @UniqueIds
    @OneCashFlowAccount
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid @OwnedByPerson Account> accounts = List.of();

    /**
     * Homes and other properties (not part of netWorth; reported beside it).
     */
    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid Property> properties = List.of();

    /**
     * Household debts beyond mortgages: lines of credit, HELOCs, and loans (subtracted from household netWorth; a
     * secured one also reduces its property's probate value at death).
     */
    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid Debt> debts = List.of();

    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid LifeInsurancePolicy> lifeInsurance = List.of();

    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid Corporation> corporations = List.of();

    /** Direct prescribed-rate loans between spouses or common-law partners (ITA s. 74.5(2)). */
    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid SpousalLoan> spousalLoans = List.of();

    /** Loans between the plan's corporations (ITA ss. 12(3), 20(1)(c)(i), 129(6)). */
    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid InterCorporateLoan> interCorporateLoans = List.of();

    /** Trusts holding a corporation's shares or investments (docs/model/trusts.md). */
    @UniqueIds
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid Trust> trusts = List.of();

    @NotNull
    @Valid
    @Builder.Default
    PensionSplitting pensionIncomeSplitting = PensionSplitting.LEAST_TAX;

    /**
     * Each December 31, sell non-registered holdings (a person's and a corporation's) worth less than they cost and
     * switch to a similar fund: the loss offsets gains, this year's, carried back or forward.
     */
    @Builder.Default
    boolean harvestLosses = true;

    /** Applied for as soon as the law allows (CPP Act s. 65.1). */
    boolean cppSharing;

    /**
     * The days after the last death the estate winds the corporations up, a planner's convention
     * (docs/model/shares-at-death.md): within its first three taxation years, where its loss on the shares carries back
     * to the final return (ITA s. 164(6)), each at most twelve months from the death's day (s. 249(5)): from the
     * December 31 the plan's deaths fall on, to the December 30 three years on (WindsUpInTheEstatesFirstThreeYears:
     * 1,094 days after a death in a leap year). Left out, the day after.
     */
    @NotNull
    @Min(1)
    @Max(1095)
    @Builder.Default
    Integer corporationsWoundUpDaysAfterLastDeath = 1;

    @NotNull
    @Valid
    @Builder.Default
    RealPropertyPolicy realPropertyPolicy = RealPropertyPolicy.DEFAULT;

    /**
     * Post-mortem pipeline offered at the last death where every corporation is held wholly by that deceased
     * (ITA ss. 84.1, 88(1), 84(2)): empty, no pipeline is offered.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(1)", name = "Non-arm's length sale of shares")
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Pipeline pipeline;

    public Optional<Pipeline> findPipeline() {
        return Optional.ofNullable(pipeline);
    }

    /** Post-mortem pipeline facts at the last death (ITA ss. 84.1, 84(2), 40(1)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Pipeline {

        /**
         * Whether NewCo's repayment of the promissory note is funds distributed on the winding-up, discontinuance
         * or reorganization of its business (s. 84(2)): a fact of the series of transactions. Required.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
        @NotNull
        Boolean distributedOnWindingUp;

        /**
         * The estate's outlays and expenses on the sale of the shares to NewCo (s. 40(1)(a)(i)), deductible from
         * its s. 40(1)(b) loss and eligible for s. 164(6) carry-back (via s. 40(3.61)). Defaults to 0.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money outlaysAndExpenses = Money.ZERO;
    }

    @NotNull
    @Valid
    @Builder.Default
    Drawdown drawdown = Drawdown.builder().build();

    /** Run after the presets (POST /api/v1/simulations/stress); not used in the projection. */
    @Builder.Default
    List<@NotNull(groups = Elements.class) @Valid StressCase> stressCases = List.of();

    @JsonIgnore
    @SuppressWarnings("ConstantValue")
    public List<Taxpayer> getTaxpayers() {
        if (people == null) {
            return List.of();
        }
        Taxpayer first = null;
        java.util.ArrayList<Taxpayer> many = null;
        for (var p : people) {
            if (p instanceof Taxpayer t) {
                if (first == null) {
                    first = t;
                } else {
                    if (many == null) {
                        many = new java.util.ArrayList<>(people.size());
                        many.add(first);
                    }
                    many.add(t);
                }
            }
        }
        if (many != null) {
            return java.util.Collections.unmodifiableList(many);
        }
        return first == null ? List.of() : List.of(first);
    }

    /**
     * Whether some of the plan's corporations hold each other's shares in a circle, through any number of them.
     * Validation reads it before a missing corporation or id is reported, so one is passed over.
     */
    @SuppressWarnings("ConstantValue")
    public boolean corporationsHoldInACircle() {
        if (corporations == null) {
            return false;
        }
        var listed = corporations.stream()
                .filter(c -> c != null && c.getId() != null)
                .toList();
        var ids = listed.stream().map(Corporation::getId).collect(Collectors.toSet());
        var holders = new HashMap<CorporationId, List<CorporationId>>();
        listed.forEach(c -> holders.putIfAbsent(c.getId(), c.corporateHolders(ids)));
        var done = new HashSet<CorporationId>();
        return holders.keySet().stream().anyMatch(id -> inACircle(id, holders, new HashSet<>(), done));
    }

    /**
     * Whether some of the plan's corporations receive each other's dividends in a circle through trusts, as holders or
     * a trust's corporate beneficiaries over every day's holdings (DividendsThroughTrusts). Validation reads it before a
     * missing corporation, trust or id is reported, so one is passed over.
     */
    @SuppressWarnings("ConstantValue")
    public boolean corporationsReceiveInACircleThroughTrusts() {
        return corporations != null
                && trusts != null
                && DividendsThroughTrusts.of(corporations, trusts).inACircleThroughTrusts();
    }

    private static boolean inACircle(
            CorporationId id,
            Map<CorporationId, List<CorporationId>> holders,
            Set<CorporationId> path,
            Set<CorporationId> done) {
        if (done.contains(id)) {
            return false;
        }
        if (!path.add(id)) {
            return true;
        }
        for (var holder : holders.getOrDefault(id, List.of())) {
            if (inACircle(holder, holders, path, done)) {
                return true;
            }
        }
        path.remove(id);
        done.add(id);
        return false;
    }

    /**
     * What a date that follows a birth, a retirement or a death reads before the plan's other events are worked out:
     * the people's own (Taxpayer.ownEvents).
     */
    @JsonIgnore
    public LifeEvents getPeopleCalendar() {
        return LifeEvents.of(getTaxpayers().stream()
                .flatMap(person -> person.ownEvents().stream())
                .toList());
    }

    /** The year of the last death, the plan's last: a death is at the end of the person's last year. */
    @JsonIgnore
    public Year getLastYear() {
        return Taxpayer.lastYearOfAny(getTaxpayers());
    }

    /** The day the estate winds the corporations up: corporationsWoundUpDaysAfterLastDeath after the last death. */
    @JsonIgnore
    public LocalDate getCorporationsWoundUp() {
        return Years.lastDay(getLastYear()).plusDays(corporationsWoundUpDaysAfterLastDeath);
    }

    /**
     * The last day of the last estate's third taxation year, the last its legal representative's loss carries back
     * from (ITA s. 164(6)).
     */
    @JsonIgnore
    public LocalDate getLastEstatesThirdTaxationYearEnds() {
        return EstateTaxationYears.from(Years.lastDay(getLastYear())).thirdEnds();
    }

    @JsonIgnore
    @SuppressWarnings("ConstantValue")
    public List<Dependant> getDependants() {
        if (people == null) {
            return List.of();
        }
        Dependant first = null;
        java.util.ArrayList<Dependant> many = null;
        for (var p : people) {
            if (p instanceof Dependant d) {
                if (first == null) {
                    first = d;
                } else {
                    if (many == null) {
                        many = new java.util.ArrayList<>(people.size());
                        many.add(first);
                    }
                    many.add(d);
                }
            }
        }
        if (many != null) {
            return java.util.Collections.unmodifiableList(many);
        }
        return first == null ? List.of() : List.of(first);
    }

    @SuppressWarnings("ConstantValue")
    public Optional<Taxpayer> findTaxpayer(PersonId id) {
        if (id == null || people == null) {
            return Optional.empty();
        }
        for (var p : people) {
            if (p instanceof Taxpayer t && Objects.equals(t.getId(), id)) {
                return Optional.of(t);
            }
        }
        return Optional.empty();
    }

    @SuppressWarnings("ConstantValue")
    public Optional<Dependant> findDependant(PersonId id) {
        if (id == null || people == null) {
            return Optional.empty();
        }
        for (var p : people) {
            if (p instanceof Dependant d && Objects.equals(d.getId(), id)) {
                return Optional.of(d);
            }
        }
        return Optional.empty();
    }

    @SuppressWarnings("ConstantValue")
    public Optional<OutsidePerson> findOutsidePerson(PersonId id) {
        if (id == null || outsidePeople == null) {
            return Optional.empty();
        }
        for (var p : outsidePeople) {
            if (p != null && Objects.equals(p.getId(), id)) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    @SuppressWarnings("ConstantValue")
    public Optional<Person> findPerson(PersonId id) {
        if (id == null || people == null) {
            return Optional.empty();
        }
        for (var p : people) {
            if (p != null && Objects.equals(p.getId(), id)) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    @SuppressWarnings("ConstantValue")
    public Person getPerson(PersonId id) {
        if (id != null && people != null) {
            for (var p : people) {
                if (p != null && Objects.equals(p.getId(), id)) {
                    return p;
                }
            }
        }
        throw new NoSuchElementException("No person with id " + id);
    }

    @SuppressWarnings("ConstantValue")
    public Taxpayer getTaxpayer(PersonId id) {
        if (id != null && people != null) {
            for (var p : people) {
                if (p instanceof Taxpayer t && Objects.equals(t.getId(), id)) {
                    return t;
                }
            }
        }
        throw new NoSuchElementException("No person with id " + id);
    }

    @SuppressWarnings("ConstantValue")
    Optional<Income> findIncome(IncomeId id) {
        if (id == null || incomes == null) {
            return Optional.empty();
        }
        for (var i : incomes) {
            if (i != null && Objects.equals(i.getId(), id)) {
                return Optional.of(i);
            }
        }
        return Optional.empty();
    }

    public Income getIncome(IncomeId id) {
        return findIncome(id).orElseThrow(() -> new NoSuchElementException("No income with id " + id));
    }

    @SuppressWarnings("ConstantValue")
    Optional<Corporation> findCorporation(CorporationId id) {
        if (id == null || corporations == null) {
            return Optional.empty();
        }
        for (var c : corporations) {
            if (c != null && Objects.equals(c.getId(), id)) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }

    public Corporation getCorporation(CorporationId id) {
        return findCorporation(id).orElseThrow(() -> new NoSuchElementException("No corporation with id " + id));
    }

    /**
     * Of the plan as entered (validation's; a normalized plan's is {@link DatedPlan#getShareholderLoan}): the
     * corporation's shareholder loan account for whoever pays from the account, its owner (empty: the cash-flow
     * account's, the one normalizing will flag where none is).
     */
    public Optional<ShareholderLoanAccount> findShareholderLoan(
            CorporationId corporationId, @Nullable AccountId paidFrom) {
        return (paidFrom == null ? findCashFlowAccount().<Account>map(a -> a) : findAccount(paidFrom))
                .flatMap(account -> findShareholderLoan(corporationId, account));
    }

    Optional<ShareholderLoanAccount> findShareholderLoan(CorporationId corporationId, Account paidFrom) {
        return paidFrom.findOwnerId()
                .flatMap(person -> findCorporation(corporationId).flatMap(c -> c.findShareholderLoan(person)));
    }

    @SuppressWarnings("ConstantValue")
    Optional<Account> findAccount(AccountId id) {
        if (id == null || accounts == null) {
            return Optional.empty();
        }
        for (var a : accounts) {
            if (a != null && Objects.equals(a.getId(), id)) {
                return Optional.of(a);
            }
        }
        return Optional.empty();
    }

    @SuppressWarnings("ConstantValue")
    public Optional<CashAccount> findCashFlowAccount() {
        if (accounts == null) {
            return Optional.empty();
        }
        return CashAccount.withCashFlowAccount(
                        accounts,
                        c -> c.findOwnerId().flatMap(this::findTaxpayer).isPresent())
                .flatMap(CashAccount::findCashFlowAccount);
    }
}
