package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

import com.jagsits.financial.common.Money;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The lines s. 118.93 lists that a return's claims ({@link PersonalTaxRequest.SeparateReturnClaims}) give, the
 * calculator chooses and moves between a final return and its separate return of rights or things: T1's, and the
 * province's like credit where it has one (no s. 118(10) or s. 118.05 line where it has none: nil). In the order the
 * final return claims them after its s. 118.2 amount and the separate return claims them: s. 118.2, s. 118.3's own and
 * a dependant's, s. 118(10), s. 118(3), s. 118.7, s. 118.01, s. 118.05.
 */
enum ListedLine {
    MEDICAL_EXPENSES,
    DISABILITY,
    DEPENDANT_DISABILITY,
    CANADA_EMPLOYMENT,
    PENSION,
    CPP_EI,
    ADOPTION,
    HOME_BUYERS;

    static final List<ListedLine> ORDER = List.of(values());

    private String federalLine() {
        return switch (this) {
            case MEDICAL_EXPENSES -> "T1 line 33200";
            case DISABILITY -> "T1 line 31600";
            case DEPENDANT_DISABILITY -> "T1 line 31800";
            case CANADA_EMPLOYMENT -> "T1 line 31260";
            case PENSION -> "T1 line 31400";
            case CPP_EI -> "T1 lines 30800, 31000 and 31200";
            case ADOPTION -> "T1 line 31300";
            case HOME_BUYERS -> "T1 line 31270";
        };
    }

    /** The province's like credit; none for a line no province has one of. */
    PersonalTaxRules.@Nullable LikeCredit likeCredit() {
        return switch (this) {
            case MEDICAL_EXPENSES -> PersonalTaxRules.LikeCredit.MEDICAL_EXPENSE_AMOUNT;
            case DISABILITY -> PersonalTaxRules.LikeCredit.DISABILITY_AMOUNT;
            case DEPENDANT_DISABILITY -> PersonalTaxRules.LikeCredit.DEPENDANT_DISABILITY_AMOUNT;
            case PENSION -> PersonalTaxRules.LikeCredit.PENSION_AMOUNT;
            case CPP_EI -> PersonalTaxRules.LikeCredit.CPP_EI_AMOUNTS;
            case ADOPTION -> PersonalTaxRules.LikeCredit.ADOPTION_EXPENSES;
            case CANADA_EMPLOYMENT, HOME_BUYERS -> null;
        };
    }

    String federalName() {
        return ElectingPersonalTaxCalculator.SHARED_AMOUNTS + ", " + federalLine();
    }

    Optional<Money> federal(PersonalTaxRequest.SeparateReturnClaims claims) {
        return switch (this) {
            case MEDICAL_EXPENSES -> claims.findAllowableMedicalExpenses();
            case DISABILITY -> claims.findDisabilityAmount();
            case DEPENDANT_DISABILITY -> claims.findDisabilityAmountTransferredFromDependant();
            case CANADA_EMPLOYMENT -> claims.findCanadaEmploymentAmount();
            case PENSION -> claims.findPensionAmount();
            case CPP_EI -> claims.findCppEiAmounts();
            case ADOPTION -> claims.findAdoptionExpenses();
            case HOME_BUYERS -> claims.findHomeBuyersAmount();
        };
    }

    void setFederal(PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder claims, Money amount) {
        switch (this) {
            case MEDICAL_EXPENSES -> claims.allowableMedicalExpenses(amount);
            case DISABILITY -> claims.disabilityAmount(amount);
            case DEPENDANT_DISABILITY -> claims.disabilityAmountTransferredFromDependant(amount);
            case CANADA_EMPLOYMENT -> claims.canadaEmploymentAmount(amount);
            case PENSION -> claims.pensionAmount(amount);
            case CPP_EI -> claims.cppEiAmounts(amount);
            case ADOPTION -> claims.adoptionExpenses(amount);
            case HOME_BUYERS -> claims.homeBuyersAmount(amount);
        }
    }

    Optional<Money> provincial(PersonalTaxRequest.SeparateReturnClaims claims) {
        return switch (this) {
            case MEDICAL_EXPENSES -> claims.findProvincialAllowableMedicalExpenses();
            case DISABILITY -> claims.findProvincialDisabilityAmount();
            case DEPENDANT_DISABILITY -> claims.findProvincialDisabilityAmountTransferredFromDependant();
            case PENSION -> claims.findProvincialPensionAmount();
            case CPP_EI -> claims.findProvincialCppEiAmounts();
            case ADOPTION -> claims.findProvincialAdoptionExpenses();
            case CANADA_EMPLOYMENT, HOME_BUYERS -> Optional.empty();
        };
    }

    /** Sets the province's like line; none for a line no province has. */
    void setProvincial(PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder claims, Money amount) {
        switch (this) {
            case MEDICAL_EXPENSES -> claims.provincialAllowableMedicalExpenses(amount);
            case DISABILITY -> claims.provincialDisabilityAmount(amount);
            case DEPENDANT_DISABILITY -> claims.provincialDisabilityAmountTransferredFromDependant(amount);
            case PENSION -> claims.provincialPensionAmount(amount);
            case CPP_EI -> claims.provincialCppEiAmounts(amount);
            case ADOPTION -> claims.provincialAdoptionExpenses(amount);
            case CANADA_EMPLOYMENT, HOME_BUYERS -> {}
        }
    }

    /** The line as T1 has it on a return's credits. */
    Money of(CreditAmounts c) {
        return switch (this) {
            case MEDICAL_EXPENSES -> c.medicalExpenses();
            case DISABILITY -> c.disability();
            case DEPENDANT_DISABILITY -> c.dependantDisability();
            case CANADA_EMPLOYMENT -> c.canadaEmployment();
            case PENSION -> c.pension();
            case CPP_EI ->
                c.cppContributions().plus(c.selfEmployedCppContributions()).plus(c.eiPremiums());
            case ADOPTION -> c.adoptionExpenses();
            case HOME_BUYERS -> c.homeBuyers();
        };
    }

    /** The province's like line on a return; nil for a line no province has. */
    Money of(PersonalTax.Provincial p) {
        return switch (this) {
            case MEDICAL_EXPENSES -> p.medicalExpenseAmount();
            case DISABILITY -> p.ownDisabilityAmount();
            case DEPENDANT_DISABILITY -> p.dependantDisabilityAmount();
            case PENSION -> p.pensionAmount();
            case CPP_EI -> p.cppEiAmounts();
            case ADOPTION -> p.adoptionExpensesAmount();
            case CANADA_EMPLOYMENT, HOME_BUYERS -> Money.ZERO;
        };
    }

    Money of(PersonalTax tax, boolean federal) {
        return federal ? of(tax.federalCredits()) : of(tax.provincial());
    }

    @Nullable
    Money cap(TaxpayerIncome.LineCaps caps) {
        return switch (this) {
            case MEDICAL_EXPENSES -> caps.medicalExpenses();
            case DISABILITY -> caps.disability();
            case DEPENDANT_DISABILITY -> caps.dependantDisability();
            case CANADA_EMPLOYMENT -> caps.canadaEmployment();
            case PENSION -> caps.pension();
            case CPP_EI -> caps.cppEi();
            case ADOPTION -> caps.adoptionExpenses();
            case HOME_BUYERS -> caps.homeBuyers();
        };
    }

    void setCap(TaxpayerIncome.LineCaps.LineCapsBuilder caps, @Nullable Money amount) {
        switch (this) {
            case MEDICAL_EXPENSES -> caps.medicalExpenses(amount);
            case DISABILITY -> caps.disability(amount);
            case DEPENDANT_DISABILITY -> caps.dependantDisability(amount);
            case CANADA_EMPLOYMENT -> caps.canadaEmployment(amount);
            case PENSION -> caps.pension(amount);
            case CPP_EI -> caps.cppEi(amount);
            case ADOPTION -> caps.adoptionExpenses(amount);
            case HOME_BUYERS -> caps.homeBuyers(amount);
        }
    }

    /**
     * A return's claims of every listed line, as the return filed it ({@code federal}, T1's; {@code provincial}, the
     * province's): given back, they file the same.
     */
    static PersonalTaxRequest.SeparateReturnClaims asFiled(CreditAmounts federal, PersonalTax.Provincial provincial) {
        var claims = PersonalTaxRequest.SeparateReturnClaims.builder();
        claim(claims, amounts(federal), amounts(provincial));
        return claims.build();
    }

    static Map<ListedLine, Money> amounts(CreditAmounts federal) {
        var amounts = new EnumMap<ListedLine, Money>(ListedLine.class);
        for (var line : ORDER) {
            amounts.put(line, line.of(federal));
        }
        return amounts;
    }

    static Map<ListedLine, Money> amounts(PersonalTax.Provincial provincial) {
        var amounts = new EnumMap<ListedLine, Money>(ListedLine.class);
        for (var line : ORDER) {
            amounts.put(line, line.of(provincial));
        }
        return amounts;
    }

    static Map<ListedLine, Money> amounts(PersonalTax tax, boolean federal) {
        return federal ? amounts(tax.federalCredits()) : amounts(tax.provincial());
    }

    /** {@code all}'s s. 118.2 amount, then {@code total} of the others in order. */
    static Map<ListedLine, Money> filled(Map<ListedLine, Money> all, Money total) {
        var claimed = new EnumMap<ListedLine, Money>(ListedLine.class);
        Money left = total;
        for (var line : ORDER) {
            Money amount = getRequired(all, line);
            Money taken = line == MEDICAL_EXPENSES ? amount : amount.min(left);
            claimed.put(line, taken);
            if (line != MEDICAL_EXPENSES) {
                left = left.minus(taken);
            }
        }
        return claimed;
    }

    /** Each line of {@code own} at most {@code one}'s. */
    static Map<ListedLine, Money> atMost(Map<ListedLine, Money> own, Map<ListedLine, Money> one) {
        var held = new EnumMap<ListedLine, Money>(ListedLine.class);
        own.forEach((line, amount) -> held.put(line, amount.min(getRequired(one, line))));
        return held;
    }

    /**
     * A return's claims within {@code room}, in order, each at most its own amount ({@code own}, the deceased's
     * entitlement, s. 70(2)(c)) and, but the s. 118.2 amount (the deceased's, on 3% of the final return's income, past
     * one return's where the room allows: s. 118.93 holds the total), one return's ({@code one}).
     */
    static Map<ListedLine, Money> within(Money room, Map<ListedLine, Money> own, Map<ListedLine, Money> one) {
        return withGiven(room, own, one, Map.of());
    }

    /** {@link #within}, each line {@code given} as given and outside {@code room}, which the others share in order. */
    static Map<ListedLine, Money> withGiven(
            Money room, Map<ListedLine, Money> own, Map<ListedLine, Money> one, Map<ListedLine, Money> given) {
        var claimed = new EnumMap<ListedLine, Money>(ListedLine.class);
        Money left = room.atLeastZero();
        for (var line : ORDER) {
            Money taken = given.get(line);
            if (taken == null) {
                Money may = line == MEDICAL_EXPENSES
                        ? getRequired(own, line)
                        : getRequired(own, line).min(getRequired(one, line));
                taken = may.min(left);
                left = left.minus(taken);
            }
            claimed.put(line, taken);
        }
        return claimed;
    }

    /** {@code given}, each line it leaves out nil. */
    static Map<ListedLine, Money> leftOutNil(Map<ListedLine, Money> given) {
        var claimed = new EnumMap<ListedLine, Money>(ListedLine.class);
        for (var line : ORDER) {
            claimed.put(line, given.getOrDefault(line, Money.ZERO));
        }
        return claimed;
    }

    /** The lines {@code claims} gives, federal or the province's; a line no province has never given (nil). */
    static Map<ListedLine, Money> given(PersonalTaxRequest.@Nullable SeparateReturnClaims claims, boolean federal) {
        var given = new EnumMap<ListedLine, Money>(ListedLine.class);
        for (var line : ORDER) {
            if (!federal && line.likeCredit() == null) {
                given.put(line, Money.ZERO);
            } else if (claims != null) {
                (federal ? line.federal(claims) : line.provincial(claims)).ifPresent(a -> given.put(line, a));
            }
        }
        return given;
    }

    /** Each listed line's cap of {@code caps}, every one set (a fill's, {@code caps(claimed, …)}). */
    static Map<ListedLine, Money> claimed(TaxpayerIncome.LineCaps caps) {
        var claimed = new EnumMap<ListedLine, Money>(ListedLine.class);
        for (var line : ORDER) {
            claimed.put(line, requireNonNull(line.cap(caps)));
        }
        return claimed;
    }

    /** {@code caps} with each listed line not {@code given} uncapped: the deceased's whole entitlement. */
    static TaxpayerIncome.LineCaps uncapped(TaxpayerIncome.LineCaps caps, Map<ListedLine, Money> given) {
        var open = caps.toBuilder();
        for (var line : ORDER) {
            if (!given.containsKey(line)) {
                line.setCap(open, null);
            }
        }
        return open.build();
    }

    /** {@code caps} with each listed line {@code claimed}'s. */
    static TaxpayerIncome.LineCaps caps(Map<ListedLine, Money> claimed, TaxpayerIncome.LineCaps caps) {
        var set = caps.toBuilder();
        claimed.forEach((line, amount) -> line.setCap(set, amount));
        return set.build();
    }

    /** Caps of each listed line {@code claimed}'s, T1's or the province's (a line it has none of left uncapped). */
    static TaxpayerIncome.LineCaps caps(Map<ListedLine, Money> claimed, boolean federal) {
        var caps = TaxpayerIncome.LineCaps.builder();
        for (var line : ORDER) {
            if (federal || line.likeCredit() != null) {
                line.setCap(caps, getRequired(claimed, line));
            }
        }
        return caps.build();
    }

    /** The tuition lines' caps, which count in s. 118.93's total beside the listed lines. */
    static Money tuition(TaxpayerIncome.LineCaps caps) {
        return requireNonNullElse(caps.tuition(), Money.ZERO)
                .plus(requireNonNullElse(caps.tuitionFromChildren(), Money.ZERO));
    }

    /** Sets each line of {@code claims}: T1's {@code federal}, the province's {@code provincial} where it has one. */
    static void claim(
            PersonalTaxRequest.SeparateReturnClaims.SeparateReturnClaimsBuilder claims,
            Map<ListedLine, Money> federal,
            Map<ListedLine, Money> provincial) {
        for (var line : ORDER) {
            line.setFederal(claims, getRequired(federal, line));
            line.setProvincial(claims, getRequired(provincial, line));
        }
    }
}
