package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ExpenseId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.id.TransferId;
import com.jagsits.financial.planning.budget.Transfer;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** Emits dated real-property sale proceeds, capital gains, rental cash flows, and net rental income into the household and corporations. */
@Builder(toBuilder = true)
record RealPropertyFlows(
        List<Proceeds> proceeds,
        List<Gain> gains,
        List<Purchase> purchases,
        List<PurchaseTransfer> purchaseTransfers,
        List<RentalCash> rentalCash,
        List<RentalIncome> rentalIncome,
        List<CorporateProceeds> corporateProceeds,
        List<CorporateGain> corporateGains,
        List<CorporatePurchase> corporatePurchases,
        List<CorporateRentalCash> corporateRentalCash,
        List<CorporateRentalIncome> corporateRentalIncome,
        List<CorporateBusinessIncome> corporateBusinessIncome)
        implements FlowContributor {

    RealPropertyFlows {
        proceeds = proceeds == null ? List.of() : List.copyOf(proceeds);
        gains = gains == null ? List.of() : List.copyOf(gains);
        purchases = purchases == null ? List.of() : List.copyOf(purchases);
        purchaseTransfers = purchaseTransfers == null ? List.of() : List.copyOf(purchaseTransfers);
        rentalCash = rentalCash == null ? List.of() : List.copyOf(rentalCash);
        rentalIncome = rentalIncome == null ? List.of() : List.copyOf(rentalIncome);
        corporateProceeds = corporateProceeds == null ? List.of() : List.copyOf(corporateProceeds);
        corporateGains = corporateGains == null ? List.of() : List.copyOf(corporateGains);
        corporatePurchases = corporatePurchases == null ? List.of() : List.copyOf(corporatePurchases);
        corporateRentalCash = corporateRentalCash == null ? List.of() : List.copyOf(corporateRentalCash);
        corporateRentalIncome = corporateRentalIncome == null ? List.of() : List.copyOf(corporateRentalIncome);
        corporateBusinessIncome = corporateBusinessIncome == null ? List.of() : List.copyOf(corporateBusinessIncome);
    }

    @Override
    public void addTo(PlanFlows flows) {
        for (var p : proceeds) {
            if (p.amount().isPositive()) {
                flows.add(HouseholdFlow.RealEstateSaleProceeds.builder()
                        .date(p.date())
                        .amount(p.amount())
                        .toAccountId(p.toAccountId())
                        .propertyId(p.propertyId())
                        .personId(p.personId())
                        .build());
            }
        }
        for (var g : gains) {
            if (!g.amount().isZero()) {
                flows.add(HouseholdFlow.RealEstateSaleGain.builder()
                        .date(g.date())
                        .amount(g.amount())
                        .propertyId(g.propertyId())
                        .personId(g.personId())
                        .build());
            }
        }
        for (var t : purchaseTransfers) {
            if (t.amount().isPositive()) {
                flows.add(HouseholdFlow.Transfer.builder()
                        .date(t.date())
                        .amount(t.amount())
                        .fromAccountId(t.fromAccountId())
                        .toAccountId(t.toAccountId())
                        .transferId(t.transferId())
                        .character(TaxCharacter.NON_TAXABLE)
                        .fhsaQualifyingWithdrawal(t.fhsaQualifyingWithdrawal())
                        .rrspWithdrawal(t.rrspWithdrawal())
                        .build());
            }
        }
        for (var p : purchases) {
            if (p.amount().isPositive()) {
                flows.add(HouseholdFlow.Expense.builder()
                        .date(p.date())
                        .amount(p.amount())
                        .fromAccountId(p.fromAccountId())
                        .expenseId(ExpenseId.of("purchase-" + p.propertyId().value()))
                        .character(TaxCharacter.NON_TAXABLE)
                        .build());
            }
        }
        for (var c : rentalCash) {
            if (c.amount().isPositive()) {
                flows.add(HouseholdFlow.RealEstateRentalCash.builder()
                        .date(c.date())
                        .amount(c.amount())
                        .toAccountId(c.accountId())
                        .propertyId(c.propertyId())
                        .personId(c.personId())
                        .build());
            } else if (c.amount().isLessThan(Money.ZERO)) {
                flows.add(HouseholdFlow.Expense.builder()
                        .date(c.date())
                        .amount(c.amount().negate())
                        .fromAccountId(c.accountId())
                        .expenseId(ExpenseId.of("rental-" + c.propertyId().value()))
                        .character(TaxCharacter.NON_TAXABLE)
                        .build());
            }
        }
        for (var r : rentalIncome) {
            if (!r.amount().isZero()) {
                flows.add(HouseholdFlow.RealEstateRentalIncome.builder()
                        .date(r.date())
                        .amount(r.amount())
                        .propertyId(r.propertyId())
                        .personId(r.personId())
                        .build());
            }
        }
        for (var p : corporateProceeds) {
            if (p.amount().isPositive()) {
                flows.add(CorporateFlow.RealEstateSaleProceeds.builder()
                        .date(p.date())
                        .amount(p.amount())
                        .corporationId(p.corporationId())
                        .propertyId(p.propertyId())
                        .build());
            }
        }
        for (var g : corporateGains) {
            if (!g.amount().isZero()) {
                flows.add(CorporateFlow.RealEstateSaleGain.builder()
                        .date(g.date())
                        .amount(g.amount())
                        .corporationId(g.corporationId())
                        .propertyId(g.propertyId())
                        .build());
            }
        }
        for (var p : corporatePurchases) {
            if (p.amount().isPositive()) {
                flows.add(CorporateFlow.Expense.builder()
                        .date(p.date())
                        .amount(p.amount())
                        .corporationId(p.corporationId())
                        .expenseId(ExpenseId.of("purchase-" + p.propertyId().value()))
                        .character(TaxCharacter.NON_TAXABLE)
                        .build());
            }
        }
        for (var c : corporateRentalCash) {
            if (c.amount().isPositive()) {
                flows.add(CorporateFlow.RealEstateRentalCash.builder()
                        .date(c.date())
                        .amount(c.amount())
                        .corporationId(c.corporationId())
                        .propertyId(c.propertyId())
                        .build());
            } else if (c.amount().isLessThan(Money.ZERO)) {
                flows.add(CorporateFlow.Expense.builder()
                        .date(c.date())
                        .amount(c.amount().negate())
                        .corporationId(c.corporationId())
                        .expenseId(ExpenseId.of("rental-" + c.propertyId().value()))
                        .character(TaxCharacter.NON_TAXABLE)
                        .build());
            }
        }
        for (var r : corporateRentalIncome) {
            if (!r.amount().isZero()) {
                flows.add(CorporateFlow.RealEstateRentalIncome.builder()
                        .date(r.date())
                        .amount(r.amount())
                        .corporationId(r.corporationId())
                        .propertyId(r.propertyId())
                        .build());
            }
        }
        for (var b : corporateBusinessIncome) {
            if (b.amount().isPositive()) {
                flows.add(CorporateFlow.RealEstateFlippedBusinessIncome.builder()
                        .date(b.date())
                        .amount(b.amount())
                        .corporationId(b.corporationId())
                        .propertyId(b.propertyId())
                        .build());
            }
        }
    }

    @Builder(toBuilder = true)
    record Proceeds(LocalDate date, Money amount, AccountId toAccountId, PropertyId propertyId, PersonId personId) {
        Proceeds {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(toAccountId);
            requireNonNull(propertyId);
            requireNonNull(personId);
        }
    }

    @Builder(toBuilder = true)
    record Gain(LocalDate date, Money amount, PropertyId propertyId, PersonId personId) {
        Gain {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(propertyId);
            requireNonNull(personId);
        }
    }

    @Builder(toBuilder = true)
    record Purchase(LocalDate date, Money amount, AccountId fromAccountId, PropertyId propertyId, PersonId personId) {
        Purchase {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(propertyId);
            requireNonNull(personId);
        }
    }

    @Builder(toBuilder = true)
    record PurchaseTransfer(
            LocalDate date,
            Money amount,
            AccountId fromAccountId,
            AccountId toAccountId,
            TransferId transferId,
            boolean fhsaQualifyingWithdrawal,
            Transfer.@Nullable RrspWithdrawal rrspWithdrawal) {
        PurchaseTransfer {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(fromAccountId);
            requireNonNull(toAccountId);
            requireNonNull(transferId);
        }
    }

    @Builder(toBuilder = true)
    record RentalCash(LocalDate date, Money amount, AccountId accountId, PropertyId propertyId, PersonId personId) {
        RentalCash {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(accountId);
            requireNonNull(propertyId);
            requireNonNull(personId);
        }
    }

    @Builder(toBuilder = true)
    record RentalIncome(LocalDate date, Money amount, PropertyId propertyId, PersonId personId) {
        RentalIncome {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(propertyId);
            requireNonNull(personId);
        }
    }

    @Builder(toBuilder = true)
    record CorporateProceeds(LocalDate date, Money amount, CorporationId corporationId, PropertyId propertyId) {
        CorporateProceeds {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(propertyId);
        }
    }

    @Builder(toBuilder = true)
    record CorporateGain(LocalDate date, Money amount, CorporationId corporationId, PropertyId propertyId) {
        CorporateGain {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(propertyId);
        }
    }

    @Builder(toBuilder = true)
    record CorporatePurchase(LocalDate date, Money amount, CorporationId corporationId, PropertyId propertyId) {
        CorporatePurchase {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(propertyId);
        }
    }

    @Builder(toBuilder = true)
    record CorporateRentalCash(LocalDate date, Money amount, CorporationId corporationId, PropertyId propertyId) {
        CorporateRentalCash {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(propertyId);
        }
    }

    @Builder(toBuilder = true)
    record CorporateRentalIncome(LocalDate date, Money amount, CorporationId corporationId, PropertyId propertyId) {
        CorporateRentalIncome {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(propertyId);
        }
    }

    @Builder(toBuilder = true)
    record CorporateBusinessIncome(LocalDate date, Money amount, CorporationId corporationId, PropertyId propertyId) {
        CorporateBusinessIncome {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(propertyId);
        }
    }
}
