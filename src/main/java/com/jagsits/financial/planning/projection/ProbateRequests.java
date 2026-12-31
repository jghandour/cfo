package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.household.projector.EstateAssets;
import com.jagsits.financial.planning.household.projector.ProbateTax;
import com.jagsits.financial.planning.person.Taxpayer;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

final class ProbateRequests {

    private ProbateRequests() {}

    /**
     * What the person holds today and how each passes at their death, as the plan's estates take it: their household
     * accounts and property, each at their share of its value at the start; held with another, it passes to them,
     * outside the estate. Probate is applied for and granted as the projection has it after the plan's death.
     */
    static ProbateRequest pageRequest(Taxpayer person, DatedPlan dated) {
        var plan = dated.request();
        var grant = ProbateTax.Grant.of(person, dated.events().getDeath(person.getId()));
        var request = ProbateRequest.builder()
                .province(person.provinceIn(Year.from(plan.getStartDate())))
                .probateApplied(grant.applied())
                .probateGranted(grant.granted())
                .deposit(Money.ZERO);
        var assets = new ArrayList<ProbateRequest.Asset>();
        for (var account : plan.getAccounts()) {
            var shares = account.holderShares();
            if (shares.containsKey(person.getId())) {
                var passesBy = shares.size() > 1 ? PassesBy.OUTSIDE_ESTATE : account.getPassesBy();
                Rate share = getRequired(shares, person.getId());
                assets.add(probateAccount(
                        account.getType(), account.displayName(), account.openingValue(), share, passesBy));
            }
        }
        for (var property : plan.getProperties()) {
            var holders = Stream.concat(Stream.of(property.getOwnerId()), Stream.ofNullable(property.getCoOwnerId()))
                    .toList();
            if (holders.contains(person.getId())) {
                Money encumbrances = plan.getDebts().stream()
                        .filter(d -> d.findSecuredByPropertyId()
                                .map(property.getId()::equals)
                                .orElse(false))
                        .map(d -> d.getBalance())
                        .collect(Money.summing());
                assets.add(ProbateRequest.RealEstate.builder()
                        .name(property.getName())
                        .provinceOrState(property.getProvinceOrState())
                        .fairMarketValue(property.getValue()
                                .dividedBy(holders.size())
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .encumbrances(
                                encumbrances.dividedBy(holders.size()).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .passesBy(holders.size() > 1 ? PassesBy.OUTSIDE_ESTATE : property.getPassesBy())
                        .build());
            }
        }
        return request.assets(assets).build();
    }

    /**
     * Builds the probate request for an estate at death: accounts, real estate, private-company shares, and amounts
     * owed to the estate (e.g. final-return refund), with no separate pre-paid deposit.
     */
    static ProbateRequest forEstate(
            Province province, EstateAssets assets, Money owedToEstate, ProbateTax.Grant grant) {
        var request = ProbateRequest.builder()
                .province(province)
                .probateApplied(grant.applied())
                .probateGranted(grant.granted())
                .deposit(Money.ZERO);
        var builtAssets = new ArrayList<ProbateRequest.Asset>(assets.assets().size() + 1);
        for (var asset : assets.assets()) {
            Money value = asset.value().atLeastZero();
            builtAssets.add(
                    switch (asset) {
                        case EstateAssets.OfAccount account ->
                            probateAccount(account.type(), account.name(), value, Rate.ONE, account.passesBy());
                        case EstateAssets.OfRealEstate realEstate ->
                            ProbateRequest.RealEstate.builder()
                                    .name(realEstate.name())
                                    .provinceOrState(realEstate.provinceOrState())
                                    .fairMarketValue(value)
                                    .encumbrances(realEstate.encumbrances())
                                    .passesBy(realEstate.passesBy())
                                    .build();
                        case EstateAssets.OfShares shares ->
                            ProbateRequest.OtherAsset.builder()
                                    .fairMarketValue(value)
                                    .passesBy(shares.passesBy())
                                    .build();
                    });
        }
        builtAssets.add(ProbateRequest.OtherAsset.builder()
                .fairMarketValue(owedToEstate)
                .passesBy(PassesBy.PRIMARY_WILL)
                .build());
        return request.assets(builtAssets).build();
    }

    /**
     * An account as a province's return of the estate lists it: a chequing or savings account a bank account, a loan to or
     * from a corporation other property (a debt owed to the deceased), any other an investment.
     */
    static ProbateRequest.Asset probateAccount(
            AccountType type, @Nullable String name, Money value, Rate share, PassesBy passesBy) {
        return switch (type) {
            case SAVINGS, CHEQUING ->
                ProbateRequest.BankAccount.builder()
                        .name(name)
                        .balance(value)
                        .ownerShare(share)
                        .passesBy(passesBy)
                        .build();
            case SHAREHOLDER_LOAN, DUE_FROM_SHAREHOLDER ->
                ProbateRequest.OtherAsset.builder()
                        .name(name)
                        .fairMarketValue(value)
                        .ownerShare(share)
                        .passesBy(passesBy)
                        .build();
            case TFSA, FHSA, RESP, RRSP, SPOUSAL_RRSP, GROUP_RRSP, NON_REGISTERED, LIRA, LIF, RRIF, SPOUSAL_RRIF ->
                ProbateRequest.Investment.builder()
                        .name(name)
                        .fairMarketValue(value)
                        .ownerShare(share)
                        .passesBy(passesBy)
                        .build();
        };
    }
}
