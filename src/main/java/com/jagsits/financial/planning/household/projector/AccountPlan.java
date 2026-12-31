package com.jagsits.financial.planning.household.projector;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.BusinessId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.attribution.CorporateAttributionRequest;
import com.jagsits.financial.personal.benefit.oas.OasOneStartResponse;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.debt.Debt;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.business.BusinessEnd;
import com.jagsits.financial.planning.household.funding.CorporateFunding;
import com.jagsits.financial.planning.household.funding.CorporateSource;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.household.funding.ShareholderLoan;
import com.jagsits.financial.planning.household.loan.SpousalLoan;
import com.jagsits.financial.planning.investment.LossHarvesting;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.property.Property;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * What the household's projector reads of the plan.
 *
 * @param tax household tax for a year, settled as CRA collects it
 * @param loans corporations' shareholder loans: those the funding order draws in its order, then the others
 * @param oasPensions personId → their OAS pension as the OAS calculator pays it (its entitlement, suspension and
 *     schedule), for the GIS
 * @param employmentEnds each salary's end, for the GIS's statements of estimated income
 * @param trades every owner's trades of each property, the corporations' with the household's (the superficial loss
 *     rule across owners)
 * @param charitableGiftsByWill by each who dies in the plan's years, their will's gifts to charities at the death, which
 *     their estate pays
 * @param retypesReachTheYearBefore whether some corporation's taxation year ends on a day other than December 31: it
 *     closes in the household's next year, and a capital dividend its close finds past the CDA (s. 83(2)(a)) is
 *     retyped in the household's year before (AccountSimulation.retypeCapital), whose books are kept a year longer
 *     for it; and each year's books start from what the year before drew on a taxation year still open at its end
 *     (EarlierDraws)
 */
@With
@Builder(toBuilder = true)
public record AccountPlan(
        List<Account> accounts,
        Market market,
        Timeline timeline,
        LifeEvents events,
        List<HouseholdFlow.Scheduled> flows,
        YearEndTax tax,
        DrawdownPolicy drawdown,
        Earnings earnings,
        List<CorporateSource> corporations,
        List<ShareholderLoan> loans,
        CorporateFunding funding,
        List<Dependant> dependants,
        ProbateTax probate,
        DeathDispositions deathDispositions,
        Map<PersonId, RealEstateAtDeath> realEstateAtDeath,
        Map<PersonId, OasOneStartResponse> oasPensions,
        LossHarvesting lossHarvesting,
        TradeRecord trades,
        List<EmploymentEnd> employmentEnds,
        List<BusinessEnd> businessEnds,
        Map<Year, Map<PersonId, Map<BusinessId, Money>>> businessNetIncome,
        List<SpousalLoanTerms> spousalLoans,
        Map<PersonId, Money> charitableGiftsByWill,
        boolean retypesReachTheYearBefore,
        List<Debt> dynamicDebts,
        Set<DebtId> drawnDebtIds,
        @Nullable Rate primeRate,
        List<Property> properties,
        Map<Year, Map<PropertyId, Money>> propertyValues,
        Map<Year, Map<PropertyId, Money>> staticPropertyEncumbrances,
        Map<PropertyId, Money> staticPropertyPayoffsAtSale) {

    public AccountPlan {
        accounts = List.copyOf(accounts);
        requireNonNull(market);
        requireNonNull(timeline);
        requireNonNull(events);
        flows = List.copyOf(flows);
        requireNonNull(tax);
        requireNonNull(drawdown);
        requireNonNull(earnings);
        corporations = List.copyOf(corporations);
        loans = List.copyOf(loans);
        requireNonNull(funding);
        dependants = List.copyOf(dependants);
        requireNonNull(probate);
        requireNonNull(deathDispositions);
        realEstateAtDeath = Map.copyOf(realEstateAtDeath);
        oasPensions = Map.copyOf(oasPensions);
        requireNonNull(lossHarvesting);
        requireNonNull(trades);
        employmentEnds = List.copyOf(employmentEnds);
        businessEnds = businessEnds == null ? List.of() : List.copyOf(businessEnds);
        businessNetIncome = businessNetIncome == null ? Map.of() : Map.copyOf(businessNetIncome);
        spousalLoans = spousalLoans == null ? List.of() : List.copyOf(spousalLoans);
        charitableGiftsByWill = Map.copyOf(charitableGiftsByWill);
        dynamicDebts = dynamicDebts == null ? List.of() : List.copyOf(dynamicDebts);
        drawnDebtIds = drawnDebtIds == null ? Set.of() : Set.copyOf(drawnDebtIds);
        properties = properties == null ? List.of() : List.copyOf(properties);
        propertyValues = propertyValues == null ? Map.of() : Map.copyOf(propertyValues);
        staticPropertyEncumbrances =
                staticPropertyEncumbrances == null ? Map.of() : Map.copyOf(staticPropertyEncumbrances);
        staticPropertyPayoffsAtSale =
                staticPropertyPayoffsAtSale == null ? Map.of() : Map.copyOf(staticPropertyPayoffsAtSale);
    }

    public static AccountPlanBuilder builder() {
        return new AccountPlanBuilder()
                .corporations(List.of())
                .employmentEnds(List.of())
                .businessEnds(List.of())
                .businessNetIncome(Map.of())
                .loans(List.of())
                .funding(CorporateFunding.NONE)
                .dependants(List.of())
                .probate(ProbateTax.NONE)
                .deathDispositions(DeathDispositions.NONE)
                .realEstateAtDeath(Map.of())
                .oasPensions(Map.of())
                .lossHarvesting(LossHarvesting.ON)
                .spousalLoans(List.of())
                .charitableGiftsByWill(Map.of())
                .dynamicDebts(List.of())
                .drawnDebtIds(Set.of())
                .properties(List.of())
                .propertyValues(Map.of())
                .staticPropertyEncumbrances(Map.of())
                .staticPropertyPayoffsAtSale(Map.of());
    }

    /** A direct spousal loan with the prescribed rate in effect on its loan date (Reg. 4301(c)). */
    @Builder(toBuilder = true)
    public record SpousalLoanTerms(SpousalLoan loan, Rate prescribedRate, TablesUsed tables) {

        public SpousalLoanTerms {
            requireNonNull(loan);
            requireNonNull(prescribedRate);
            requireNonNull(tables);
        }
    }

    /**
     * A year's corporate attribution on one transfer to a corporation (s. 74.4(2)).
     *
     * @param periods the year's throughout which the transferor is resident in Canada, each at one prescribed rate
     * @param transfer a transfer's or a freeze's facts for the outstanding amount (s. 74.4(3)(a)); null: a loan's
     * @param designatedShare of the transferor's taxable dividends from the corporation on the shares received for it
     *     ({@code receivedPart}), the part that's a dividend on them: all, but a wasting freeze's none (its payments
     *     redeem the shares, the rest dividends deemed by s. 84)
     * @param fixedDividends the transferor's dividend incomes of a fixed type from the corporation, before
     *     designatedShare: known before the year; the dividends the year's funding pays are added at year end
     * @param redeemable a mixed freeze's: what the year's payments to the transferor can still redeem of their frozen
     *     shares (dividends deemed by s. 84); only what they're paid beyond it is a dividend on them, in each payment's
     *     share. Null: designatedShare alone decides
     * @param receivedPart the part of the transferor's dividends on each class, each day, that's on the shares they
     *     received as consideration for the transfer or the freeze (s. 74.4(2)(f))
     * @param designatedPersons the owners of its shares the rule may reach in the year (s. 74.5(5)), by id, each with
     *     their facts for "designated person", "specified shareholder" and "specified individual" and their dividends
     *     from the corporation in their split income, which reduce it ((g)), a trust's payouts of them among those
     * @param loanAccountId a loan's (s. 74.4(2), its shareholder the transferor): the shareholder loan account, whose
     *     advances and repayments (s. 74.4(3)(b)) the household gives at the year end; null: a transfer's or a
     *     freeze's
     */
    @Builder(toBuilder = true)
    public record CorporateAttribution(
            PersonId transferorId,
            CorporationId corporationId,
            List<CorporateAttributionRequest.Period> periods,
            CorporateAttributionRequest.@Nullable Transfer transfer,
            Rate designatedShare,
            List<CorporateAttributionRequest.Dividend> fixedDividends,
            Money fixedPaid,
            @Nullable Money redeemable,
            ReceivedPart receivedPart,
            Map<PersonId, CorporateAttributionRequest.Person> designatedPersons,
            TablesUsed tables,
            @Nullable AccountId loanAccountId) {

        public CorporateAttribution {
            requireNonNull(transferorId);
            requireNonNull(corporationId);
            periods = List.copyOf(periods);
            requireNonNull(designatedShare);
            fixedDividends = List.copyOf(fixedDividends);
            requireNonNull(fixedPaid);
            requireNonNull(receivedPart);
            designatedPersons = unmodifiableMap(new LinkedHashMap<>(designatedPersons));
            requireNonNull(tables);
        }

        public boolean isDesignated(PersonId person) {
            return designatedPersons.containsKey(person);
        }

        /** With the dividends added to the designated person's split income; none, or not one: this. */
        public CorporateAttribution withSplitIncome(PersonId person, List<CorporateAttributionRequest.Dividend> added) {
            var designated = designatedPersons.get(person);
            if (designated == null || added.isEmpty()) {
                return this;
            }
            var persons = new LinkedHashMap<>(designatedPersons);
            persons.put(
                    person,
                    designated.withSplitIncomeDividends(
                            Stream.concat(designated.getSplitIncomeDividends().stream(), added.stream())
                                    .toList()));
            return toBuilder().designatedPersons(persons).build();
        }

        public Optional<Money> findRedeemable() {
            return Optional.ofNullable(redeemable);
        }

        public Optional<CorporateAttributionRequest.Transfer> findTransfer() {
            return Optional.ofNullable(transfer);
        }

        public Optional<AccountId> findLoanAccountId() {
            return Optional.ofNullable(loanAccountId);
        }
    }

    /**
     * Of a transferor's shares of the corporation, the part that's the shares they received as consideration for the
     * transfer (a freeze's preferred shares for their growth shares, s. 86) or shares substituted for them, from each
     * day in the year their holdings change (January 1 first): of each class they hold, and of all their shares (for a
     * dividend of no class).
     */
    @Builder(toBuilder = true)
    public record ReceivedPart(
            Map<ShareClassId, NavigableMap<LocalDate, Rate>> byClass, NavigableMap<LocalDate, Rate> ofAll) {

        public ReceivedPart {
            var copy = new LinkedHashMap<ShareClassId, NavigableMap<LocalDate, Rate>>();
            byClass.forEach((c, byDay) -> copy.put(c, Collections.unmodifiableNavigableMap(new TreeMap<>(byDay))));
            byClass = unmodifiableMap(copy);
            ofAll = Collections.unmodifiableNavigableMap(new TreeMap<>(ofAll));
        }

        /** On a dividend paid on the day on the class (null: of no class). */
        public Rate on(@Nullable ShareClassId shareClassId, LocalDate day) {
            var byDay = shareClassId == null ? ofAll : byClass.get(shareClassId);
            if (byDay == null || byDay.isEmpty()) {
                return Rate.ZERO;
            }
            var entry = byDay.floorEntry(day);
            return entry == null ? byDay.firstEntry().getValue() : entry.getValue();
        }
    }
}
