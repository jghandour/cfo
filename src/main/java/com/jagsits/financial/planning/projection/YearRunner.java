package com.jagsits.financial.planning.projection;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRequest;
import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.payroll.PayrollRequest;
import com.jagsits.financial.personal.benefit.oas.OasOneStartResponse;
import com.jagsits.financial.planning.business.HstMethod;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.corporation.projector.CorporateCaches;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporatePlan;
import com.jagsits.financial.planning.corporation.projector.LastRunPools;
import com.jagsits.financial.planning.debt.DebtYear;
import com.jagsits.financial.planning.household.business.BusinessYears;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.projector.Earnings;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.household.projector.RealEstateAtDeath;
import com.jagsits.financial.planning.projection.trust.TrustDividendsPaid;
import com.jagsits.financial.planning.projection.trust.TrustInvestmentIncome;
import com.jagsits.financial.planning.projection.trust.TrustTrades;
import com.jagsits.financial.planning.shareholder.FreezeRedemptionTracker;
import com.jagsits.financial.planning.shareholder.ShareholderLoans;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Runs the household's accounts and the corporations year by year. Corporations in the funding order run in step with
 * the household: each year's dividend capacity comes from their state at the end of the year before, and once the
 * household's year is done they run it with the dividends it took. Otherwise they run on their own.
 */
public interface YearRunner {

    /** The plan's corporations' association each year, worked out once for its rounds. */
    Associations associations(DatedPlan plan);

    /** The capital property calculator's answers, kept through one projection's runs. */
    RequestCache<CapitalPropertyRequest, CapitalPropertyResponse> capitalPropertyCache();

    /** The corporate tax calculator's and its rules' answers, kept through one projection as the capital property's. */
    CorporateCaches corporateCaches();

    /** Opaque snapshot of a plan's state before a calendar year starts, shared across stress runs with an identical prefix. */
    interface PrefixSnapshot {}

    /** Result of running only the years before a cut year, with the state snapshot captured right before the cut. */
    @Builder(toBuilder = true)
    record PrefixRun(PlanRun run, @Nullable PrefixSnapshot snapshot) {
        public PrefixRun {
            requireNonNull(run);
        }
    }

    /** One round's run of the plan. */
    PlanRun run(PlanInputs given, RoundInputs round);

    /**
     * Runs only years before {@code stopBefore} and returns the partial {@link PlanRun} along with a reusable snapshot
     * right before {@code stopBefore} starts (or {@code null} snapshot if the state cannot be snapshotted).
     */
    default PrefixRun runPrefix(PlanInputs given, RoundInputs round, Year stopBefore) {
        return PrefixRun.builder().run(run(given, round)).build();
    }

    /**
     * Runs only years before {@code stopBefore} and returns a reusable snapshot right before {@code stopBefore} starts,
     * or {@code null} if the prefix cannot be cleanly snapshotted (non-Dec-31 year end, corporations apart, or
     * unsettled payment-round changes before {@code stopBefore}).
     */
    default @Nullable PrefixSnapshot prefixSnapshot(PlanInputs given, RoundInputs round, Year stopBefore) {
        return null;
    }

    @Builder(toBuilder = true)
    record PlanInputs(
            DatedPlan plan,
            Map<CorporationId, TosiFree> tosiFree,
            Map<CorporationId, TosiFree> tosiFreeThroughTrusts,
            ShareholderLoans shareholderLoans,
            Map<PersonId, RealEstateAtDeath> realEstateAtDeath,
            Map<PersonId, OasOneStartResponse> oasPensions,
            LawChanges lawChanges,
            Associations associations,
            RequestCache<CapitalPropertyRequest, CapitalPropertyResponse> capitalPropertyCache,
            CorporateCaches corporateCaches,
            boolean corporationsApart,
            BusinessYears businessYears,
            @Nullable BiFunction<CorporationId, TaxYear, HstMethod.AssociateSupply> extraHstAssociates,
            Map<Year, Map<PropertyId, Money>> propertyValues,
            Map<Year, Map<PropertyId, Money>> corporatePropertyValues,
            Map<PropertyId, NavigableMap<LocalDate, CorporatePlan.PropertyBasis>> corporatePropertyBases,
            Map<Year, Map<PropertyId, Money>> staticPropertyEncumbrances,
            Map<PropertyId, Money> staticPropertyPayoffsAtSale,
            Map<CorporationId, Map<Year, Map<DebtId, DebtYear>>> corporateDebtYears) {
        public PlanInputs {
            requireNonNull(plan);
            requireNonNull(associations);
            propertyValues = propertyValues == null ? Map.of() : Map.copyOf(propertyValues);
            corporatePropertyValues = corporatePropertyValues == null ? Map.of() : Map.copyOf(corporatePropertyValues);
            corporatePropertyBases = corporatePropertyBases == null ? Map.of() : Map.copyOf(corporatePropertyBases);
            staticPropertyEncumbrances =
                    staticPropertyEncumbrances == null ? Map.of() : Map.copyOf(staticPropertyEncumbrances);
            staticPropertyPayoffsAtSale =
                    staticPropertyPayoffsAtSale == null ? Map.of() : Map.copyOf(staticPropertyPayoffsAtSale);
            corporateDebtYears = corporateDebtYears == null ? Map.of() : Map.copyOf(corporateDebtYears);
            requireNonNull(capitalPropertyCache);
            requireNonNull(corporateCaches);
            tosiFree = unmodifiableMap(new LinkedHashMap<>(tosiFree));
            tosiFreeThroughTrusts = unmodifiableMap(new LinkedHashMap<>(tosiFreeThroughTrusts));
            requireNonNull(shareholderLoans);
            realEstateAtDeath = unmodifiableMap(new LinkedHashMap<>(realEstateAtDeath));
            oasPensions = unmodifiableMap(new LinkedHashMap<>(oasPensions));
            requireNonNull(lawChanges);
            businessYears = businessYears == null ? BusinessYears.NONE : businessYears;
            extraHstAssociates =
                    extraHstAssociates == null ? CorporatePlan.NO_EXTRA_HST_ASSOCIATES : extraHstAssociates;
        }

        BiFunction<CorporationId, TaxYear, HstMethod.AssociateSupply> extraHstAssociatesOrNone() {
            return extraHstAssociates == null ? CorporatePlan.NO_EXTRA_HST_ASSOCIATES : extraHstAssociates;
        }

        /**
         * Whether the corporations run apart from the household (no funding source draws on them, no shareholder loan,
         * no class dividend out of a pool to a person, no securities held, no redeeming freeze meeting another
         * corporation). Worked once per plan.
         */
        static boolean corporationsApart(ProjectionRequest request) {
            return fundingCorporations(request).isEmpty()
                    && request.getCorporations().stream()
                            .allMatch(c -> c.shareholderLoans().isEmpty())
                    && !paysPeopleFromPools(request)
                    && !holdSecurities(request)
                    && !redeemingFreezeMeetsAnother(request);
        }

        static List<CorporationId> fundingCorporations(ProjectionRequest request) {
            var corporations =
                    request.getCorporations().stream().map(Corporation::getId).toList();
            var drawdown = request.getDrawdown();
            return Stream.concat(
                            drawdown.getSourceIds().stream(),
                            drawdown.getIncomeTargets().stream()
                                    .filter(target -> target.findFloor().isPresent())
                                    .flatMap(target -> target.getSourceIds().stream()))
                    .flatMap(source -> source.findCorporation().stream())
                    .filter(corporations::contains)
                    .distinct()
                    .toList();
        }

        /** A wasting or mixed freeze in a plan with another corporation, which can be associated or connected with it. */
        private static boolean redeemingFreezeMeetsAnother(ProjectionRequest request) {
            return request.getCorporations().size() > 1
                    && request.getCorporations().stream()
                            .anyMatch(c -> c.findFreeze().isPresent()
                                    && c.getFreezePayouts().redeemsShares());
        }

        private static boolean holdSecurities(ProjectionRequest request) {
            return request.getCorporations().stream()
                    .flatMap(c -> c.getAccounts().stream())
                    .flatMap(a -> a.findHoldings().stream())
                    .flatMap(h -> h.listedInvestments().stream())
                    .anyMatch(i -> i.findSecurity().isPresent());
        }

        /**
         * Whether a corporation pays a class dividend out of a pool on a class people hold: decided in the run, as the
         * year starts, so the corporations run in step with the household.
         */
        private static boolean paysPeopleFromPools(ProjectionRequest request) {
            // Those a rollout gives shares hold them from its day, their entries as entered kept (Shareholders).
            var everHeld = Shareholders.of(request.getTrusts()).on(request.getCorporations(), LocalDate.MAX);
            return everHeld.stream()
                    .anyMatch(c -> c.getDividends().stream()
                            .filter(d -> d.getAmount().findPool().isPresent())
                            .anyMatch(d -> c.getShareholders().stream()
                                    .filter(h -> h.getHolderId().findPerson().isPresent())
                                    .anyMatch(h -> h.getHoldings().stream()
                                            .anyMatch(holding ->
                                                    holding.getShareClassId().equals(d.getShareClassId())))));
        }
    }

    /**
     * What one round runs with: the incomes it pays and what follows from them, and the draws it's held to.
     *
     * @param payments   the household's flows
     * @param drawLimits the rounds' own, tightened by each
     * @param elections  the capital dividends past the CDA the payers elect to treat as taxable, as the rounds found
     * @param trustDividends what the rounds found the trusts paid of the dividends declared to them
     * @param trustInvestments what the last trust round's investments earned, weighed with the dividends' payouts
     * @param trustTrades the last trust round's trades of their investments, for the loss rules
     * @param payrolls   each year's plan corporations' years of payroll of the salaries they pay
     * @param yearEnds   what the corporations are worth at each year's end, for the next year's association by value
     */
    @Builder(toBuilder = true)
    record RoundInputs(
            List<HouseholdFlow.Scheduled> payments,
            Earnings earnings,
            HouseholdTax householdTax,
            List<CorporateFlow.Scheduled> corporateFlows,
            Attributions attributions,
            TosiDecisions tosiDecisions,
            DividendLimits dividendLimits,
            DrawLimits drawLimits,
            LastRunPools elections,
            TrustDividendsPaid trustDividends,
            ClosingPayouts closingPayouts,
            FirstDeaths firstDeaths,
            EarlierRedemptions earlierRedemptions,
            TrustInvestmentIncome trustInvestments,
            TrustTrades trustTrades,
            Map<Year, Map<CorporationId, PayrollRequest>> payrolls,
            YearEnds yearEnds,
            @Nullable FreezeRedemptionTracker freezeRedemptions,
            @Nullable Year resumeFrom,
            @Nullable PrefixSnapshot resumeSnapshot) {
        public RoundInputs {
            payments = List.copyOf(payments);
            requireNonNull(earnings);
            requireNonNull(householdTax);
            corporateFlows = List.copyOf(corporateFlows);
            requireNonNull(attributions);
            requireNonNull(tosiDecisions);
            requireNonNull(dividendLimits);
            requireNonNull(drawLimits);
            requireNonNull(elections);
            requireNonNull(trustDividends);
            requireNonNull(closingPayouts);
            requireNonNull(firstDeaths);
            requireNonNull(earlierRedemptions);
            requireNonNull(trustInvestments);
            requireNonNull(trustTrades);
            payrolls = Map.copyOf(payrolls);
            requireNonNull(yearEnds);
        }

        /** What the deaths' shares became, as the round has them (Shareholders). */
        SharesAtDeaths atDeaths() {
            return SharesAtDeaths.builder()
                    .inherited(firstDeaths.inherited())
                    .redeemed(earlierRedemptions.redeemed())
                    .build();
        }
    }
}
