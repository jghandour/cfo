package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;
import static java.util.Objects.requireNonNullElse;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.FormAmount;
import com.jagsits.financial.common.form.FormAmounts;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.CalculatorYear;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.corporate.tax.ActualInstalments;
import com.jagsits.financial.corporate.tax.AsAssessed;
import com.jagsits.financial.corporate.tax.BalanceSheet;
import com.jagsits.financial.corporate.tax.BusinessLimitAssignment;
import com.jagsits.financial.corporate.tax.CarryBack;
import com.jagsits.financial.corporate.tax.CdaDay;
import com.jagsits.financial.corporate.tax.Claims;
import com.jagsits.financial.corporate.tax.ClaimsBeforeFutureTaxConsequences;
import com.jagsits.financial.corporate.tax.CorporateInvestmentIncome;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateT5Slip;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxNormalizer;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.DividendOnShares;
import com.jagsits.financial.corporate.tax.EarlierYearRemuneration;
import com.jagsits.financial.corporate.tax.IncomeFromAssociatedCorporation;
import com.jagsits.financial.corporate.tax.IncomeFromPrivateCorporation;
import com.jagsits.financial.corporate.tax.InstalmentFrequency;
import com.jagsits.financial.corporate.tax.InstalmentPayment;
import com.jagsits.financial.corporate.tax.InstalmentSchedule;
import com.jagsits.financial.corporate.tax.NotionalAccounts;
import com.jagsits.financial.corporate.tax.OntarioCorporateTaxAmounts;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.OutsideAssociates;
import com.jagsits.financial.corporate.tax.PayerYear;
import com.jagsits.financial.corporate.tax.PersonalServicesBusiness;
import com.jagsits.financial.corporate.tax.RefundableDividendTaxOnHandLines;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.corporate.tax.SubsidiaryPropertyDistributed;
import com.jagsits.financial.corporate.tax.T2Schedule53PriorYear;
import com.jagsits.financial.corporate.tax.T2Schedule6Parts;
import com.jagsits.financial.corporate.tax.TaxableDividendReceived;
import com.jagsits.financial.corporate.tax.UnpaidRemuneration;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationContext;
import org.springframework.util.function.SingletonSupplier;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.annotation.JsonSerialize;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.ser.std.StdSerializer;

/**
 * The one class of the specification that knows the engine (SpecificationIsolationTest): the case as the corporate tax
 * calculator's request, normalized as its endpoint does, and every amount of the corporation's return under its
 * {@code @FormLine} as {@code <form>.<line>} (the T2's schedules without their "T2_"), to the cent.
 *
 * <p>Groups (1) and (2) are each a request fact, the s. 20(12) and s. 126(1) claims the case's; Schedule 23, filed
 * only by a member of an associated group, is nil for one that isn't, and its column 5 is the percentage as the form
 * writes it. Groups (3) to (5): a dividend from a connected corporation is from a payer outside the request, controlled,
 * with that payer's figures (past the case's list, a payer that got no refund: no Part IV), but a group's
 * {@link CorporateTaxGroup.MemberDividend}, from the paying member with no figures given, and each capital dividend
 * received one from a payer outside the request; Part III, on no T2 line, is read from {@code partIIITax}. Schedule
 * 53's Part 2 is the case's years before, the first to the third. An opening CDA's life insurance part
 * is its running proceeds less cost bases, {@code cdaLifeInsurance}. An associated corporation is the one member
 * of its named group the request holds, the others its outside associates; a {@link CorporateTaxGroup} is every member
 * in one request, each with its own figures and column 5 share, those outside on the first. Last year's figures the
 * payments read are the opening's, the way of paying {@code instalments}, a wind-up {@code windUp}; the response's
 * payments, {@code nextOpening} (its years too) and wind-up are read under {@code PAYMENTS.}, {@code OPENING.} and
 * {@code WIND_UP.}, as the model names them.
 */
public final class CorporateTaxEngine {

    public static final String PART_III = "PART_III.184(2)";

    private static final SingletonSupplier<ApplicationContext> CONTEXT =
            SingletonSupplier.of(SpecificationContextEngine::context);
    private static final Supplier<CorporateTaxCalculator> CALCULATOR =
            SingletonSupplier.of(() -> CONTEXT.obtain().getBean(CorporateTaxCalculator.class));
    private static final Supplier<CorporateTaxNormalizer> NORMALIZER =
            SingletonSupplier.of(() -> CONTEXT.obtain().getBean(CorporateTaxNormalizer.class));
    /**
     * The response's writing rounds amounts to the cent and rates to their shown places; a request carries the case's
     * exact figures (a capital loss's half, a share), so it's written exactly: built once, its serializers with it.
     */
    private static final Supplier<JsonMapper> EXACT_MAPPER = SingletonSupplier.of(() -> CONTEXT.obtain()
            .getBean(JsonMapper.class)
            .rebuild()
            .addMixIn(Money.class, ExactMoney.class)
            .addMixIn(Rate.class, ExactRate.class)
            .build());

    private static final CorporationId ID = CorporationId.of("corporation");
    private static final String GROUP = "group";

    private CorporateTaxEngine() {}

    /** s. 111(1.1)(a)'s A by loss year: {@code NET_CAPITAL_LOSSES_CLAIMED.<its last day>}. */
    public static final String NET_CAPITAL_LOSSES_CLAIMED = "NET_CAPITAL_LOSSES_CLAIMED.";

    /** Next year's opening's net capital losses by loss year, each at its rate. */
    public static final String OPENING_NET_CAPITAL_LOSS = "OPENING.NET_CAPITAL_LOSS.";

    /**
     * Next year's opening's rows of wound-up subsidiaries' net capital losses (s. 88(1.2)), by the last day of the
     * corporation's year each is deemed of, the rows summed.
     */
    public static final String OPENING_WOUND_UP_NET_CAPITAL_LOSS = "OPENING.WOUND_UP_NET_CAPITAL_LOSS.";

    /** Next year's opening's wound-up subsidiaries' non-capital losses by the corporation's year (s. 88(1.1)). */
    public static final String OPENING_WOUND_UP_NON_CAPITAL_LOSS = "OPENING.WOUND_UP_NON_CAPITAL_LOSS.";

    /** The key under which a refused request gives its refusals ({@link #refusals}). */
    public static final String REFUSED = "REFUSED";

    public static Map<String, String> compare(CorporateTaxCase c) {
        return compared(request(c), 1).getFirst();
    }

    /** Each member's lines, in the group's order; each member's {@link #REFUSED} alone where the request is refused. */
    public static List<Map<String, String>> compare(CorporateTaxGroup group) {
        return compared(request(group), group.members().size());
    }

    private static List<Map<String, String>> compared(CorporateTaxRequest request, int members) {
        CorporateTaxResponse response;
        try {
            response = CALCULATOR.get().calculate(NORMALIZER.get().normalize(request));
        } catch (InvalidRequestException refused) {
            var refusal = Map.of(REFUSED, refusals(refused));
            var all = new ArrayList<Map<String, String>>();
            for (int i = 0; i < members; i++) {
                all.add(refusal);
            }
            return all;
        }
        JsonNode tree = CONTEXT.obtain().getBean(JsonMapper.class).valueToTree(response);
        var lines = new ArrayList<Map<String, String>>();
        for (int i = 0; i < members; i++) {
            var id = id(i);
            var figures = lines(response.corporations().get(id));
            warnings(tree.path("corporations").path(id.value()).path("warnings"), figures);
            for (var py : response.precedingYears()) {
                var r = py.corporations().get(id);
                if (r != null) {
                    LocalDate end = py.taxYearEnds().get(id);
                    String prefix = "PRECEDING." + (end == null ? py.year().toString() : end.toString()) + ".";
                    figures.put(prefix + "530", cents(r.eligibleRdtoh().amount()));
                    figures.put(prefix + "545", cents(r.nonEligibleRdtoh().amount()));
                    figures.put(
                            prefix + "REFUND_ERDTOH",
                            cents(r.dividendRefundFromEligibleRdtoh().amount()));
                    figures.put(
                            prefix + "REFUND_NERDTOH",
                            cents(r.dividendRefundFromNonEligibleRdtoh().amount()));
                    figures.put(prefix + "590", cents(r.grip().amount()));
                    figures.put(prefix + "190", cents(r.partIII1Tax().amount()));
                    figures.put(prefix + "BALANCE", cents(r.netTax().amount()));
                }
            }
            lines.add(figures);
        }
        return lines;
    }

    /**
     * Each refused field as the engine reports it (preserving {@code corporations[i].} indices, sorted), the wind-up's
     * payout with the amount its message gives ({@code <field> <amount>}: "$X more", what it must pay out more,
     * positive; "$X less", negative).
     */
    private static String refusals(InvalidRequestException refused) {
        return refused.getErrors().stream()
                .map(e -> {
                    String field = e.field();
                    var amount = MORE_OR_LESS.matcher(e.message());
                    if (!amount.find()) {
                        return field;
                    }
                    String figure = amount.group(1).replace(",", "");
                    return field + " " + (amount.group(2).equals("less") ? "-" : "") + figure;
                })
                .sorted()
                .collect(Collectors.joining("; "));
    }

    private static final java.util.regex.Pattern MORE_OR_LESS =
            java.util.regex.Pattern.compile("\\$([0-9,]+\\.[0-9]{2}) (more|less)");

    /**
     * The member's FOREIGN_TAX_CREDIT_PAST_THE_LIMIT warning, its amount; each LOSS_CARRYBACK_PAST_THE_LOSS, its kind
     * the one its message names (Schedule 4's "non-capital loss for Part IV tax", "non-capital loss" or "capital
     * loss").
     */
    private static void warnings(JsonNode warnings, Map<String, String> figures) {
        for (JsonNode w : warnings) {
            String code = w.path("code").asString();
            if (code.equals("FOREIGN_TAX_CREDIT_PAST_THE_LIMIT")) {
                figures.put("WARNING." + code, cents(w.path("amount").decimalValue()));
            }
            if (code.equals("LOSS_CARRYBACK_PAST_THE_LOSS")) {
                String message = w.path("message").asString();
                figures.put(
                        message.contains("for Part IV tax")
                                ? CorporateTaxModel.CARRY_BACK_PAST_THE_LOSS_FOR_PART_IV
                                : message.contains("non-capital")
                                        ? CorporateTaxModel.CARRY_BACK_PAST_THE_NON_CAPITAL_LOSS
                                        : CorporateTaxModel.CARRY_BACK_PAST_THE_CAPITAL_LOSS,
                        cents(w.path("amount").decimalValue()));
            }
        }
    }

    private static Map<String, String> lines(CorporateTax tax) {
        var lines = new TreeMap<String, Money>();
        // What a wind-up passes its parent is the parent's lines, apart from the corporation's own.
        var w = tax.windUp();
        var transferred = w == null ? null : w.transferredToParent();
        var own = transferred == null
                ? tax
                : tax.withWindUp(w.toBuilder().transferredToParent(null).build());
        // What its subsidiaries wound up into it passed is the calculator's own record (receivedOnWindingUp, not in
        // the response): its lines are the return's in Schedule 89 Part 2A and Schedule 4, or next year's (Schedule 53
        // line 240, s. 89(6)).
        for (FormAmount amount : FormAmounts.of(own.withReceivedOnWindingUp(List.of()))) {
            String key = key(amount);
            if (WRITTEN_TWICE.contains(key) && lines.containsKey(key)) {
                once(lines, key.substring("T2.".length()), amount.amount());
            } else {
                lines.merge(key, amount.amount(), Money::plus);
            }
        }
        page7(tax.refundableDividendTaxOnHand(), lines);
        if (transferred != null) {
            for (FormAmount amount : FormAmounts.of(transferred)) {
                // Line 205 is the total, in dollars; each balance it passes is written in full at the cent too.
                if (amount.line().equals("205") && amount.precision() == Precision.CENTS) {
                    continue;
                }
                lines.merge("TRANSFERRED." + key(amount), amount.amount(), Money::plus);
            }
            // Schedule 4 line 105 totalled over the losses passed: nil with none.
            lines.putIfAbsent("TRANSFERRED.SCHEDULE_4.105", Money.ZERO);
        }
        // s. 55(2)(c)'s gain, which no form line holds: nil where none.
        var safeIncomeGain = tax.safeIncomeCapitalGain();
        lines.put("ITA_55.2(c)", safeIncomeGain == null ? Money.ZERO : safeIncomeGain);
        // Its safe income on hand's year where it keeps the account, and each holder's part of the opening, by the
        // holder, a trust's designation (the trust the row's payer's) and the row's day: no form line holds them.
        var account = tax.safeIncomeOnHand();
        if (account != null) {
            lines.put(SafeIncomeModel.OPENING, account.opening());
            lines.put(SafeIncomeModel.ADDITIONS, account.additions());
            lines.put(SafeIncomeModel.REDUCTIONS, account.reductions());
            lines.put(SafeIncomeModel.CLOSING, account.closing());
        }
        for (var holder : tax.safeIncomeByHolder()) {
            lines.merge(
                    SafeIncomeModel.holder(
                            holder.corporationId().value(), holder.designatedByTrustId() != null, holder.receivedOn()),
                    holder.safeIncome(),
                    Money::plus);
        }
        // Schedule 23 is filed by an associated corporation only, and its column 5 is a percentage.
        var schedule23 = tax.smallBusinessDeduction().businessLimit().schedule23();
        // A schedule's columns totalled over its rows: nil with none.
        for (String column : List.of(
                "SCHEDULE_3.240",
                "SCHEDULE_3.242",
                "SCHEDULE_3.275",
                "SCHEDULE_3.280",
                "SCHEDULE_89.160",
                "T2054.100",
                "T2054.110",
                "T2054.2A")) {
            lines.putIfAbsent(column, Money.ZERO);
        }
        lines.putIfAbsent("SCHEDULE_23.4", Money.ZERO);
        lines.putIfAbsent("SCHEDULE_23.6", Money.ZERO);
        lines.put(
                "SCHEDULE_23.5",
                schedule23 == null
                        ? Money.ZERO
                        : Money.of(schedule23.percentage().value().movePointRight(2)));
        lines.put(PART_III, tax.partIIITax());
        lines.put("PART_III_1.89(1)(c)", tax.artificialDesignation());
        lines.put("PART_III_1.185.1(1)", tax.artificialDesignationTax());
        var reassessed = tax.reassessed();
        lines.put("REASSESSMENT.530", reassessed == null ? Money.ZERO : reassessed.eligibleRdtoh());
        lines.put("REASSESSMENT.545", reassessed == null ? Money.ZERO : reassessed.nonEligibleRdtoh());
        lines.put(
                "REASSESSMENT.REFUND_ERDTOH",
                reassessed == null ? Money.ZERO : reassessed.dividendRefundFromEligibleRdtoh());
        lines.put(
                "REASSESSMENT.REFUND_NERDTOH",
                reassessed == null ? Money.ZERO : reassessed.dividendRefundFromNonEligibleRdtoh());
        lines.put("REASSESSMENT.590", reassessed == null ? Money.ZERO : reassessed.grip());
        lines.put(
                "REASSESSMENT.EXCESS_ELIGIBLE",
                reassessed == null ? Money.ZERO : reassessed.excessiveEligibleDividends());
        lines.put("REASSESSMENT.190", reassessed == null ? Money.ZERO : reassessed.partIII1Tax());
        lines.put("REASSESSMENT.BALANCE", reassessed == null ? Money.ZERO : reassessed.netTax());
        windUp(tax.windUp(), lines);
        opening(tax.nextOpening(), lines);
        tax.netCapitalLossesClaimed().forEach((year, a) -> lines.put(NET_CAPITAL_LOSSES_CLAIMED + year, a));
        var figures = new LinkedHashMap<String, String>();
        lines.forEach((key, amount) -> figures.put(key, cents(amount.amount())));
        // Schedule 500's 2I, a rate the form lines leave out: to the cent, as the model writes its lines (the case's
        // taxable income is all Ontario's, so the factor is one or, with none, nil).
        if (tax.provincial() instanceof OntarioCorporateTaxAmounts ontario) {
            figures.put("SCHEDULE_500.2I", cents(ontario.domesticFactor().value()));
        }
        sharesReceived(tax.windUp(), figures);
        payments(tax.payments(), figures);
        openingYears(tax.nextOpening(), figures);
        return figures;
    }

    /**
     * T2 page 7's lines beside the RDTOH accounts, each once: the response writes 530 and 545 twice (the account's year
     * end before the refund, and beside the accounts), so a second figure that differs from the first is kept under
     * {@code T2.PAGE_7.<line>}, which the model never gives.
     */
    private static void page7(RefundableDividendTaxOnHandLines page7, Map<String, Money> lines) {
        for (FormAmount amount : FormAmounts.of(page7)) {
            lines.computeIfPresent(key(amount), (line, figure) -> figure.minus(amount.amount()));
        }
        lines.put("T2.520", page7.erdtohAtEndOfPreviousYear());
        lines.put("T2.525", page7.netErdtohTransferred());
        lines.put("T2.570", page7.erdtohDividendRefundForPreviousYear());
        lines.put("T2.535", page7.nerdtohAtEndOfPreviousYear());
        lines.put("T2.540", page7.netNerdtohTransferred());
        lines.put("T2.575", page7.nerdtohDividendRefundForPreviousYear());
        once(lines, "530", page7.erdtohAtEndOfYear());
        once(lines, "545", page7.nerdtohAtEndOfYear());
    }

    /**
     * The lines the response writes twice: 784, the dividend refund, where it's worked and in page 9's summary; a second
     * figure that differs from the first is kept apart ({@link #once}).
     */
    private static final Set<String> WRITTEN_TWICE = Set.of("T2.784");

    private static void once(Map<String, Money> lines, String line, Money figure) {
        var first = lines.get("T2." + line);
        if (first == null) {
            lines.put("T2." + line, figure);
        } else if (!first.equals(figure)) {
            lines.put("T2.PAGE_7." + line, figure);
        }
    }

    /**
     * Next year's opening's years as PaymentsModel.nextOpening writes them: its {@code taxYearStart} (absent where the
     * response leaves it out) and its {@code lastYearOfMoreThan182Days} (none where it has none).
     */
    private static void openingYears(Opening o, Map<String, String> figures) {
        figures.put(
                "OPENING.TAX_YEAR_START",
                o.findTaxYearStart().map(LocalDate::toString).orElse("absent"));
        figures.put(
                "OPENING.LAST_YEAR_OF_MORE_THAN_182_DAYS",
                o.findLastYearOfMoreThan182Days()
                        .map(y -> y.getTaxYearStart() + " " + y.getTaxYearEnd() + " "
                                + cents(y.getFederalTax().amount()) + " "
                                + cents(y.getProvincialTax().amount()))
                        .orElse("none"));
    }

    /** What it paid out winding up, nil each when it carries on. */
    private static void windUp(@Nullable WindUpPaidOut w, Map<String, Money> lines) {
        lines.put("WIND_UP.CAPITAL_GAIN", w == null ? Money.ZERO : w.capitalGain());
        lines.put("WIND_UP.PAID_OUT", w == null ? Money.ZERO : w.fundsDistributed());
        lines.put("WIND_UP.PAID_UP_CAPITAL", w == null ? Money.ZERO : w.paidUpCapitalReturned());
        lines.put("WIND_UP.CAPITAL_DIVIDEND", w == null ? Money.ZERO : w.capitalDividend());
        lines.put("WIND_UP.ELIGIBLE_DIVIDEND", w == null ? Money.ZERO : w.eligibleDividend());
        lines.put("WIND_UP.NON_ELIGIBLE_DIVIDEND", w == null ? Money.ZERO : w.nonEligibleDividend());
        lines.put("WIND_UP.DIVIDEND_REFUND", w == null ? Money.ZERO : w.dividendRefund());
        if (w == null) {
            return;
        }
        for (int i = 0; i < w.shareholders().size(); i++) {
            var h = w.shareholders().get(i);
            lines.put(WindUpModel.holderKey(i, "PAID_UP_CAPITAL"), h.paidUpCapitalReturned());
            lines.put(
                    WindUpModel.holderKey(i, "DIVIDENDS"),
                    h.capitalDividend().plus(h.eligibleDividend()).plus(h.nonEligibleDividend()));
            lines.put(WindUpModel.holderKey(i, "GAIN"), h.sharesGainOrLoss());
            int holder = i;
            h.findLessDividendsReceived()
                    .ifPresent(less -> lines.put(WindUpModel.holderKey(holder, "LESS_DIVIDENDS_RECEIVED"), less));
        }
        for (var k : w.shareClasses()) {
            lines.put(WindUpModel.classKey(k.id().value(), null), k.fundsDistributed());
            k.shareholders()
                    .forEach(h -> lines.put(
                            WindUpModel.classKey(k.id().value(), h.holderId().value()), h.fundsDistributed()));
        }
    }

    /** Each holder's shares received in kind, their number as given ({@link WindUpModel#shares}) and their cost. */
    private static void sharesReceived(@Nullable WindUpPaidOut w, Map<String, String> figures) {
        if (w == null) {
            return;
        }
        for (int i = 0; i < w.shareholders().size(); i++) {
            for (var r : w.shareholders().get(i).sharesReceived()) {
                String at = "SHARES_RECEIVED." + r.corporationId().value() + ".";
                figures.put(WindUpModel.holderKey(i, at + "SHARES"), WindUpModel.shares(r.shares()));
                figures.put(
                        WindUpModel.holderKey(i, at + "COST"), cents(r.cost().amount()));
            }
        }
    }

    /** Next year's opening as the response gives it, under OpeningModel's names. */
    private static void opening(Opening o, Map<String, Money> lines) {
        var notional = o.getNotional();
        lines.put("OPENING.GRIP", notional.grip());
        lines.put("OPENING.ELIGIBLE_DIVIDENDS_OFF_GRIP", o.getEligibleDividendsOffGrip());
        lines.put("OPENING.ERDTOH", notional.eligibleRdtoh());
        lines.put("OPENING.NERDTOH", notional.nonEligibleRdtoh());
        lines.put("OPENING.REFUND_ERDTOH", o.getDividendRefundFromEligibleRdtoh());
        lines.put("OPENING.REFUND_NERDTOH", o.getDividendRefundFromNonEligibleRdtoh());
        lines.put("OPENING.CDA", notional.cda());
        lines.put("OPENING.CDA_NET_GAINS", notional.cdaNetGains());
        lines.put("OPENING.CDA_LIFE_INSURANCE", notional.cdaLifeInsurance());
        lines.put("OPENING.CDA_CAPITAL_DIVIDENDS_RECEIVED", notional.cdaCapitalDividendsReceived());
        lines.put("OPENING.CDA_CAPITAL_DIVIDENDS_PAID", notional.cdaCapitalDividendsPaid());
        lines.put("OPENING.AAII", o.getAdjustedAggregateInvestmentIncome());
        lines.put(
                "OPENING.NET_CAPITAL_LOSSES", Money.sum(o.getNetCapitalLosses().values()));
        lines.put("OPENING.NON_CAPITAL_LOSSES", o.getNonCapitalLosses());
        lines.put("OPENING.FEDERAL_TAX", o.getFederalTax());
        lines.put("OPENING.PROVINCIAL_TAX", o.getProvincialTax());
        lines.put("OPENING.TAX_OWING", o.getTaxOwing());
        lines.put("OPENING.PART_III_TAX_OWING", o.getPartIIITaxOwing());
        o.findTaxableIncome().ifPresent(t -> lines.put("OPENING.TAXABLE_INCOME", t));
        o.findBusinessLimit().ifPresent(l -> lines.put("OPENING.BUSINESS_LIMIT", l));
        lines.put(
                "OPENING.SMALL_BUSINESS_DEDUCTION_CLAIMED",
                o.isSmallBusinessDeductionClaimed() ? Money.of(BigDecimal.ONE) : Money.ZERO);
        o.getNonCapitalLossesByYear().forEach((d, a) -> lines.merge("OPENING.NON_CAPITAL_LOSS." + d, a, Money::plus));
        o.getDonations().forEach((d, a) -> lines.merge("OPENING.GIFT." + d, a, Money::plus));
        o.getNetCapitalLosses().forEach((d, a) -> lines.merge(OPENING_NET_CAPITAL_LOSS + d, a, Money::plus));
        o.getWoundUpSubsidiaries()
                .forEach(w -> w.getNetCapitalLosses()
                        .forEach((d, a) -> lines.merge(OPENING_WOUND_UP_NET_CAPITAL_LOSS + d, a, Money::plus)));
        o.getWoundUpSubsidiaries()
                .forEach(w -> w.getNonCapitalLosses()
                        .forEach((d, a) -> lines.merge(OPENING_WOUND_UP_NON_CAPITAL_LOSS + d, a, Money::plus)));
    }

    private static void payments(InstalmentSchedule p, Map<String, String> figures) {
        figures.put("PAYMENTS.FREQUENCY", p.frequency().name());
        figures.put("PAYMENTS.QUALIFIES_FOR_QUARTERLY", Boolean.toString(p.qualifiesForQuarterly()));
        figures.put("PAYMENTS.FEDERAL_BASE", cents(p.federalBase().amount()));
        figures.put("PAYMENTS.PROVINCIAL_BASE", cents(p.provincialBase().amount()));
        figures.put(
                "PAYMENTS.INSTALMENTS",
                p.instalments().stream()
                        .map(i -> i.dueDate() + " " + i.paymentDate() + " "
                                + cents(i.amount().amount()))
                        .toList()
                        .toString());
        figures.put(
                "PAYMENTS.BALANCE_DUE",
                p.balanceDue().dueDate() + " " + p.balanceDue().paymentDate());
        figures.put("PAYMENTS.BALANCE", cents(p.balance().amount()));
        figures.put("PAYMENTS.LAST_YEAR_BALANCE", cents(p.lastYearBalance().amount()));
        figures.put(
                "PAYMENTS.LAST_YEAR_BALANCE_DUE",
                p.lastYearBalanceDue().dueDate() + " " + p.lastYearBalanceDue().paymentDate());
        var ch = p.charges();
        if (ch != null) {
            figures.put(
                    "PAYMENTS.CHARGES.FEDERAL_INTEREST",
                    cents(ch.federalInterest().amount()));
            figures.put(
                    "PAYMENTS.CHARGES.PROVINCIAL_INTEREST",
                    cents(ch.provincialInterest().amount()));
            figures.put(
                    "PAYMENTS.CHARGES.TOTAL_INTEREST", cents(ch.totalInterest().amount()));
            figures.put(
                    "PAYMENTS.CHARGES.FEDERAL_PENALTY",
                    cents(ch.federalPenalty().amount()));
            figures.put(
                    "PAYMENTS.CHARGES.PROVINCIAL_PENALTY",
                    cents(ch.provincialPenalty().amount()));
            figures.put(
                    "PAYMENTS.CHARGES.TOTAL_PENALTY", cents(ch.totalPenalty().amount()));
            figures.put("PAYMENTS.CHARGES.TOTAL", cents(ch.total().amount()));
            figures.put(
                    "PAYMENTS.CHARGES.FEDERAL_NO_INSTALMENT_INTEREST",
                    cents(ch.federalNoInstalmentInterest().amount()));
            figures.put(
                    "PAYMENTS.CHARGES.PROVINCIAL_NO_INSTALMENT_INTEREST",
                    cents(ch.provincialNoInstalmentInterest().amount()));
            figures.put(
                    "PAYMENTS.CHARGES.FEDERAL_OPTION",
                    ch.federalInterestOption() == null
                            ? "none"
                            : ch.federalInterestOption().name());
            figures.put(
                    "PAYMENTS.CHARGES.PROVINCIAL_OPTION",
                    ch.provincialInterestOption() == null
                            ? "none"
                            : ch.provincialInterestOption().name());
        }
    }

    /** The years {@code GET /api/v1/corporate/tax/years} offers. */
    public static Set<Year> years() {
        return CONTEXT.obtain().getBean(PublishedYears.class).of(CALCULATOR.get()).years().stream()
                .map(CalculatorYear::year)
                .collect(Collectors.toSet());
    }

    public static CorporateTaxRequest request(CorporateTaxCase c) {
        var association = c.association();
        var corporation = corporation(c, ID, association.associated());
        if (association.associated()) {
            BigDecimal share = association.agreementShare();
            corporation = corporation.toBuilder()
                    .outsideAssociates(OutsideAssociates.builder()
                            .businessLimitShare(share(
                                    share == null
                                            ? BigDecimal.ZERO
                                            : association.agreementTotal().subtract(share)))
                            .adjustedAggregateInvestmentIncome(
                                    money(association.associatesAdjustedAggregateInvestmentIncome()))
                            .taxableCapital(money(association.associatesTaxableCapital()))
                            .build())
                    .build();
        }
        var request =
                CorporateTaxRequest.builder().year(Year.from(c.taxYearEnd())).corporations(List.of(corporation));
        if (c.inclusionChange() != null) {
            request.lawChanges(lawChanges(c.inclusionChange()));
        }
        return withLists(request.build(), List.of(c), null);
    }

    private static LawChanges lawChanges(CorporateTaxCase.InclusionChange change) {
        return LawChanges.builder()
                .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                        .from(change.from())
                        .rate(Rate.of(change.rate()))
                        .lowerRateUpTo(Money.ZERO)
                        .build())
                .build();
    }

    /**
     * Every member of the group in one request, each with its own figures and its column 5 share, those outside it on
     * the first.
     */
    public static CorporateTaxRequest request(CorporateTaxGroup group) {
        var request = CorporateTaxRequest.builder()
                .year(Year.from(group.members().getFirst().taxYearEnd()));
        var corporations = new ArrayList<CorporateTaxYear>(group.members().size());
        for (int i = 0; i < group.members().size(); i++) {
            var corporation = corporation(group.members().get(i), id(i), group.associated());
            var outside = group.outside();
            if (i == 0 && outside != null) {
                BigDecimal outsideShare = outside.share();
                corporation = corporation.toBuilder()
                        .outsideAssociates(OutsideAssociates.builder()
                                .businessLimitShare(outsideShare == null ? null : share(outsideShare))
                                .adjustedAggregateInvestmentIncome(money(outside.adjustedAggregateInvestmentIncome()))
                                .taxableCapital(money(outside.taxableCapital()))
                                .taxableIncomeThisYear(orNull(outside.taxableIncome()))
                                .taxableIncomeLastYear(orNull(outside.taxableIncomeLastYear()))
                                .businessLimitLastYear(orNull(outside.businessLimitsLastYear()))
                                .taxableCapitalThisYear(orNull(outside.taxableCapitalThisYear()))
                                .build())
                        .build();
            }
            var distribution = group.distribution();
            if (distribution != null && distribution.parent() == i) {
                corporation = corporation.toBuilder()
                        .subsidiaryDistributions(List.of(SubsidiaryPropertyDistributed.builder()
                                .corporationId(id(distribution.subsidiary()))
                                .distributionDate(distribution.day())
                                .windingUpCommenced(distribution.commenced())
                                .lossesToPrecedingYear(distribution.toPrecedingYear())
                                .build()))
                        .build();
            }
            var with = group.windUpWith();
            if (with != null && with.parent() == i) {
                var windUp = requireNonNull(corporation.getWindUp());
                corporation = corporation.toBuilder()
                        .windUp(windUp.toBuilder()
                                .subsidiaries(List.of(subsidiary(with.holding(), id(with.subsidiary()))))
                                .build())
                        .build();
            }
            var woundUp = group.woundUp();
            if (woundUp != null && woundUp.parent() == i) {
                var opening = corporation.getOpening();
                var woundUpSubsidiaries = new ArrayList<>(opening.getWoundUpSubsidiaries());
                woundUpSubsidiaries.add(Opening.WoundUpSubsidiary.builder()
                        .corporationId(id(woundUp.subsidiary()))
                        .firstAssetReceivedDate(woundUp.firstReceived())
                        .taxableIncome(money(woundUp.taxableIncome()))
                        .businessLimit(money(woundUp.businessLimit()))
                        .build());
                corporation = corporation.toBuilder()
                        .opening(opening.toBuilder()
                                .woundUpSubsidiaries(woundUpSubsidiaries)
                                .build())
                        .build();
            }
            var dividend = group.dividend();
            if (dividend != null && dividend.recipient() == i) {
                corporation =
                        fromMember(group.members().get(i), corporation, dividend.received(), id(dividend.payer()));
            }
            var portfolio = group.portfolio();
            if (portfolio != null && portfolio.recipient() == i) {
                corporation = fromMemberAt(corporation, portfolio.row(), id(portfolio.payer()));
            }
            var capital = group.capital();
            if (capital != null && capital.recipient() == i) {
                corporation = capitalFromMember(corporation, id(capital.payer()), id(i));
            }
            corporations.add(corporation);
        }
        request.corporations(corporations);
        if (!group.precedingYears().isEmpty()) {
            var preceding =
                    new ArrayList<CorporateTaxRequest>(group.precedingYears().size());
            for (var py : group.precedingYears()) {
                preceding.add(request(py));
            }
            request.precedingYears(preceding);
        }
        if (group.inclusionChange() != null) {
            request.lawChanges(lawChanges(group.inclusionChange()));
        }
        return withLists(listedFiguresLeftOut(request.build()), group.members(), group);
    }

    /**
     * Each subsidiary entry whose subsidiary's own wind-up lists the parent by class without the figures those holdings
     * give (its cost base, paid-up capital, dividends and holdings, and its payout share paid out): the request leaves them out.
     */
    private static CorporateTaxRequest listedFiguresLeftOut(CorporateTaxRequest request) {
        return request.withCorporations(listedFiguresLeftOut(request.getCorporations()));
    }

    /** {@link #listedFiguresLeftOut(CorporateTaxRequest)} of the years {@code all}. */
    public static List<CorporateTaxYear> listedFiguresLeftOut(List<CorporateTaxYear> all) {
        var corporations = new ArrayList<CorporateTaxYear>();
        for (var c : all) {
            var windUp = c.findWindUp();
            if (windUp.isEmpty()) {
                corporations.add(c);
                continue;
            }
            var subsidiaries = new ArrayList<Subsidiary>();
            for (var s : windUp.get().getSubsidiaries()) {
                boolean listed = all.stream()
                        .filter(o -> o.getId().equals(s.getCorporationId()))
                        .flatMap(o -> o.findWindUp().stream())
                        .anyMatch(w -> w.listsByClass(c.getId()));
                subsidiaries.add(
                        listed
                                ? s.toBuilder()
                                        .sharesAdjustedCostBase(null)
                                        .sharesPaidUpCapital(null)
                                        .dividendsReceived(Money.ZERO)
                                        .holdings(List.of())
                                        .payoutShare(
                                                s.isPropertyDistributed()
                                                        ? s.findPayoutShare().orElse(null)
                                                        : null)
                                        .build()
                                : s);
            }
            corporations.add(c.withWindUp(windUp.get().withSubsidiaries(subsidiaries)));
        }
        return corporations;
    }

    /**
     * The fields the request's JSON has that the adapter writes there (docs/model/corporate-tax.md): each member's
     * instalment options ({@link #instalments}), its s. 185.1(2) claims ({@code excessiveDesignationClaims}), and a recipient's parts of a paying member's eligible dividends
     * ({@code eligibleDividends}) and capital dividends ({@code capitalDividends}) by day, where the group gives them.
     */
    private static CorporateTaxRequest withLists(
            CorporateTaxRequest request, List<CorporateTaxCase> members, @Nullable CorporateTaxGroup group) {
        var dividend = group == null ? null : group.dividend();
        var capital = group == null ? null : group.capital();
        var mapper = EXACT_MAPPER.get();
        ObjectNode tree = mapper.valueToTree(request);
        var corporations = (ArrayNode) tree.get("corporations");
        for (int i = 0; i < members.size(); i++) {
            var node = (ObjectNode) corporations.get(i);
            instalments(members.get(i), node);
            var list = members.get(i).generalRateIncomePool().claims();
            if (!list.isEmpty()) {
                var array = node.putArray("excessiveDesignationClaims");
                for (var k : list) {
                    array.addObject()
                            .put("date", k.date().toString())
                            .put("eligibleDividend", k.eligibleDividend())
                            .put("claimed", k.claimed());
                }
            }
        }
        if (dividend != null && dividend.parts() != null) {
            var received = (ArrayNode) corporations.get(dividend.recipient()).get("dividendsReceived");
            String payer = id(dividend.payer()).value();
            for (var entry : received) {
                if (entry.get("fromCorporationId").asString().equals(payer)) {
                    parts(((ObjectNode) entry).putArray("eligibleDividends"), dividend.parts());
                    break;
                }
            }
        }
        if (capital != null && capital.listed()) {
            var received = (ArrayNode) corporations.get(capital.recipient()).get("dividendsReceived");
            var paid = members.get(capital.payer()).capitalDividendAccount().events().stream()
                    .sorted(java.util.Comparator.comparing(CapitalDividendAccountModel.Event::date))
                    .filter(CapitalDividendAccountModel.CapitalDividendPaid.class::isInstance)
                    .map(CapitalDividendAccountModel.CapitalDividendPaid.class::cast)
                    .toList();
            var parts = new ArrayList<CorporateTaxGroup.Part>();
            for (int k = 0; k < paid.size(); k++) {
                if (capital.parts().get(k).signum() > 0) {
                    parts.add(new CorporateTaxGroup.Part(
                            paid.get(k).date(), capital.parts().get(k)));
                }
            }
            parts(((ObjectNode) received.get(received.size() - 1)).putArray("capitalDividends"), parts);
        }
        // The preceding years are each their own request, already written (their own lists and inclusion rates): the
        // round trip through JSON would drop the fields it leaves out (an earlier loss year's inclusion rate).
        return withInclusionRates(
                mapper.treeToValue(tree, CorporateTaxRequest.class)
                        .withPrecedingYears(request.getPrecedingYears())
                        .withLawChanges(request.getLawChanges()),
                members);
    }

    /**
     * Each earlier loss year's inclusion rate (s. 111(1.1)(a) C) on its member's opening: a field the request's JSON
     * leaves out, so set after it's read.
     */
    private static CorporateTaxRequest withInclusionRates(CorporateTaxRequest request, List<CorporateTaxCase> members) {
        var corporations = new ArrayList<>(request.getCorporations());
        for (int i = 0; i < members.size(); i++) {
            var c = members.get(i);
            if (!c.payments().precedingYear()
                    || c.losses().earlierNetCapitalLosses().isEmpty()) {
                continue;
            }
            var rates = new TreeMap<LocalDate, Rate>();
            c.losses()
                    .earlierNetCapitalLosses()
                    .forEach(l -> rates.put(yearOfOrigin(c, l.yearsBefore()), Rate.of(l.inclusionRate())));
            corporations.set(
                    i,
                    corporations
                            .get(i)
                            .withOpening(corporations.get(i).getOpening().withNetCapitalLossInclusionRates(rates)));
        }
        return request.withCorporations(corporations);
    }

    /**
     * The subparagraph it pays its instalments by (T7B-CORP's options), with its estimate under the first, federal
     * ({@code instalmentOption}, {@code estimatedTax}) and the province's ({@code provincialInstalments}), and its
     * second instalment bases in its opening.
     */
    private static void instalments(CorporateTaxCase c, ObjectNode node) {
        var p = c.payments();
        node.put("instalmentOption", p.option().name());
        if (p.estimatedTax() != null) {
            node.put("estimatedTax", p.estimatedTax());
        }
        var provincial = node.putObject("provincialInstalments")
                .put("_type", c.province())
                .put("instalmentOption", p.provincialOption().name());
        if (p.provincialEstimatedTax() != null) {
            provincial.put("estimatedTax", p.provincialEstimatedTax());
        }
        var opening = (ObjectNode) node.get("opening");
        if (p.secondInstalmentBase() != null) {
            opening.put("secondInstalmentBase", p.secondInstalmentBase());
        }
        if (p.provincialSecondInstalmentBase() != null) {
            opening.put("provincialSecondInstalmentBase", p.provincialSecondInstalmentBase());
        }
    }

    private static void parts(ArrayNode array, List<CorporateTaxGroup.Part> parts) {
        for (var part : parts) {
            array.addObject().put("date", part.date().toString()).put("amount", part.amount());
        }
    }

    /**
     * The recipient's last dividend received, the member {@code payer}'s capital dividends as declared, as from that
     * member, every share of it held: for the engine to take what the payer's return makes of them.
     */
    private static CorporateTaxYear capitalFromMember(
            CorporateTaxYear corporation, CorporationId payer, CorporationId recipient) {
        var dividends = new ArrayList<>(corporation.getDividendsReceived());
        var from = dividends.getLast();
        dividends.set(
                dividends.size() - 1,
                from.toBuilder()
                        .fromCorporationId(payer)
                        .payerShareholdings(shareholdings(payer, recipient, CorporateTaxCase.PayerShares.WHOLLY_HELD))
                        .build());
        return corporation.toBuilder().dividendsReceived(dividends).build();
    }

    /**
     * The recipient's {@code received}th connected taxable dividend as one from the member {@code payer}: its
     * shareholdings of that member, and no figures of its own, for the engine to take the payer's return's.
     */
    private static CorporateTaxYear fromMember(
            CorporateTaxCase c, CorporateTaxYear corporation, int received, CorporationId payer) {
        var dividends = new ArrayList<>(corporation.getDividendsReceived());
        int entry = 0;
        int connected = 0;
        for (var d : c.dividendsReceived()) {
            if (d.taxable() && d.connected() && connected++ == received) {
                var from = dividends.get(entry);
                var shares = from.findPayerShareholdings().orElseThrow();
                dividends.set(
                        entry,
                        from.toBuilder()
                                .fromCorporationId(payer)
                                .payer(null)
                                .payerShareholdings(
                                        shares.toBuilder().corporationId(payer).build())
                                .build());
                return corporation.toBuilder().dividendsReceived(dividends).build();
            }
            entry++;
        }
        throw new IllegalArgumentException("no such connected dividend");
    }

    /**
     * The recipient's {@code row}th dividend received as one from the member {@code payer}, not connected: its
     * shareholdings of that member, if any.
     */
    private static CorporateTaxYear fromMemberAt(CorporateTaxYear corporation, int row, CorporationId payer) {
        var dividends = new ArrayList<>(corporation.getDividendsReceived());
        var from = dividends.get(row);
        dividends.set(
                row,
                from.toBuilder()
                        .fromCorporationId(payer)
                        .payerShareholdings(from.findPayerShareholdings()
                                .map(s -> s.toBuilder().corporationId(payer).build())
                                .orElse(null))
                        .build());
        return corporation.toBuilder().dividendsReceived(dividends).build();
    }

    private static @Nullable Money orNull(@Nullable BigDecimal amount) {
        return amount == null ? null : money(amount);
    }

    /** The day a lot's dividends are given on where it has no ownedSince: before any winding-up drawn. */
    private static final LocalDate LOT_DIVIDENDS_DAY = LocalDate.parse("2000-01-01");

    /**
     * How a member holds another winding up with it, as the request's Subsidiary has it: under 90%, its lots the
     * subsidiary's holdings, its shares of each the lot's part of {@code SubsidiaryWindUp.ISSUED} times its share.
     */
    private static Subsidiary subsidiary(SubsidiaryWindUp.Holding h, CorporationId id) {
        BigDecimal value = h.fairMarketValueAtControl();
        BigDecimal costAmount = h.costAmountAtControl();
        BigDecimal held = h.share().multiply(SubsidiaryWindUp.ISSUED);
        boolean lots = !h.lots().isEmpty();
        return Subsidiary.builder()
                .corporationId(id)
                .payoutShare(Rate.of(h.share()))
                .propertyDistributed(h.propertyDistributed())
                .sharesAdjustedCostBase(
                        lots
                                ? money(Amounts.sum(h.lots().stream()
                                        .map(SubsidiaryWindUp.Lot::adjustedCostBase)
                                        .toList()))
                                : orNull(h.sharesAdjustedCostBase()))
                .dividendsReceived(money(lots ? BigDecimal.ZERO : h.dividendsReceived()))
                // Each lot's dividends received on its own shares (s. 112(3)), with no s. 112(3.01) facts: they count.
                .holdings(h.lots().stream()
                        .map(l -> Subsidiary.Holding.builder()
                                .shares(l.part().multiply(held).stripTrailingZeros())
                                .ownedSince(l.ownedSince())
                                .dividends(
                                        l.dividendsReceived().signum() == 0
                                                ? List.of()
                                                : List.of(DividendOnShares.builder()
                                                        .date(
                                                                l.ownedSince() == null
                                                                        ? LOT_DIVIDENDS_DAY
                                                                        : l.ownedSince())
                                                        .amount(money(l.dividendsReceived()))
                                                        .build()))
                                .build())
                        .toList())
                .bumpDesignated(orNull(h.bumpDesignated()))
                .lastAcquiredControl(
                        value == null
                                ? null
                                : Subsidiary.LastAcquiredControl.builder()
                                        .investmentsFairMarketValue(money(value))
                                        .investmentsCostAmount(money(costAmount == null ? BigDecimal.ZERO : costAmount))
                                        .build())
                .build();
    }

    /** The member's id, as its request and a wind-up's holders name it. */
    public static String memberId(int member) {
        return id(member).value();
    }

    private static CorporationId id(int member) {
        return member == 0 ? ID : CorporationId.of("corporation-" + member);
    }

    /** One corporation's year, its associates outside the request left to the caller. */
    public static CorporateTaxYear corporation(CorporateTaxCase c, CorporationId id, boolean associated) {
        var s = c.statements();
        Year year = Year.from(c.taxYearEnd());
        var association = c.association();
        var personalServices = c.personalServices();
        return CorporateTaxYear.builder()
                .id(id)
                .province(Province.valueOf(c.province()))
                .taxYearStart(c.taxYearStart())
                .taxYearEnd(c.taxYearEnd().equals(year.atMonth(12).atEndOfMonth()) ? null : c.taxYearEnd())
                .associatedGroup(associated ? GROUP : null)
                .activeBusinessIncome(money(sum(
                        s.businessIncome(), s.donations(), s.mealsAndEntertainment(), s.longHaulTruckDriverMeals())))
                .amortization(money(s.amortization()))
                .capitalCostAllowance(money(s.capitalCostAllowance()))
                .incomeTaxes(money(s.incomeTaxes()))
                .gainOnDisposalOfAssets(orNull(s.gainOnDisposalOfAssets()))
                .lossOnDisposalOfAssets(orNull(s.lossOnDisposalOfAssets()))
                .unpaidRemuneration(s.unpaidRemuneration().stream()
                        .map(u -> UnpaidRemuneration.builder()
                                .amount(money(u.amount()))
                                .paymentDate(u.paid())
                                .build())
                        .toList())
                .earlierYearsRemunerationPaid(s.earlierYearsRemunerationPaid().stream()
                        .map(e -> EarlierYearRemuneration.builder()
                                .year(Year.from(e.yearEnd()))
                                .amount(money(e.amount()))
                                .paymentDate(e.paid())
                                .build())
                        .toList())
                .personalServicesBusiness(PersonalServicesBusiness.builder()
                        .incorporatedEmployee(personalServices.incorporatedEmployee())
                        .moreThanFiveFullTimeEmployees(personalServices.moreThanFiveFullTimeEmployees())
                        .paidByAssociatedCorporation(personalServices.paidByAssociatedCorporation())
                        .expensesNotAllowed(money(s.deniedPersonalServicesExpenses()))
                        .build())
                .mealsAndEntertainment(money(s.mealsAndEntertainment()))
                .longHaulTruckDriverMeals(money(s.longHaulTruckDriverMeals()))
                .donations(money(s.donations()))
                .claims(claims(c))
                .investmentIncome(CorporateInvestmentIncome.builder()
                        .interest(money(s.interest()))
                        .expenses(money(s.investmentExpenses()))
                        .foreignNonBusinessIncome(money(s.foreignNonBusinessIncome()))
                        .foreignNonBusinessTaxPaid(money(s.foreignNonBusinessTaxPaid()))
                        .rentalIncome(money(s.rentalIncome()))
                        .capitalGains(money(s.capitalGains()))
                        .giftedSecuritiesCapitalGains(money(s.giftedSecuritiesCapitalGains()))
                        .activeAssetCapitalGains(money(s.activeAssetCapitalGains()))
                        .schedule6(schedule6(s.schedule6()))
                        .build())
                .t5Slips(c.t5Slips().stream()
                        .map(slip -> CorporateT5Slip.builder()
                                .payerId(PayerId.of(slip.payerId()))
                                .interest(money(slip.interest()))
                                .capitalGainsDividends(money(slip.capitalGainsDividends()))
                                .build())
                        .toList())
                .balanceSheet(balanceSheet(c.balanceSheet()))
                .businessLimitShare(
                        associated ? share(requireNonNullElse(association.agreementShare(), BigDecimal.ZERO)) : null)
                // s. 125(5)(a) reads it for a later year ending in the calendar year, associated: the request refuses
                // it
                // on any other.
                .firstYearBusinessLimit(
                        associated && c.secondYearInTheCalendarYear()
                                ? orNull(association.firstYearBusinessLimit())
                                : null)
                .businessLimitAssignments(businessLimitAssignments(c))
                .incomeFromPrivateCorporations(incomeFromPrivateCorporations(c))
                .fromAssociatedCorporations(c.fromAssociatedCorporations().stream()
                        .map(a -> IncomeFromAssociatedCorporation.builder()
                                .payerId(CorporationId.of(a.payerId()))
                                .deductiblePortion(money(a.deductiblePortion()))
                                .expenses(money(a.expenses()))
                                .payerNotACcpcOrElected(a.payerNotACcpcOrElected())
                                .build())
                        .toList())
                .dividendsReceived(dividendsReceived(c, id))
                .notAtArmsLengthPersons(
                        c.dividendsReceived().stream().anyMatch(d -> d.payer() != null)
                                ? notAtArmsLength(c)
                                : List.of())
                .dividendsPaid(dividendsPaid(c))
                .capitalDividendAccountDays(capitalDividendAccountDays(c))
                .lifeInsurance(lifeInsurance(c))
                .excessiveDesignationElected(money(c.generalRateIncomePool().electedOrdinary()))
                .artificialEligibleDesignation(c.generalRateIncomePool().artificial())
                .futureTaxConsequences(futureTaxConsequences(c))
                .asAssessed(asAssessed(c))
                .opening(c.payments().precedingYear() ? opening(c) : null)
                .openingSafeIncome(orNull(c.openingSafeIncome()))
                .nonCapitalLossesCarriedBack(money(c.losses().nonCapitalLossesCarriedBack()))
                .nonCapitalLossesCarriedBackForPartIV(money(c.losses().nonCapitalLossesCarriedBackForPartIV()))
                // Keyed by the last day of the taxation year after this one, a year on (a mechanical mapping of the
                // case's year after).
                .netCapitalLossesCarriedBack(capitalLossMap(
                        c.taxYearEnd().plusYears(1),
                        money(c.losses()
                                .capitalLossesCarriedBack()
                                .multiply(c.inclusionRateOn(c.taxYearEnd().plusYears(1))))))
                .claimsBeforeFutureTaxConsequences(claimsBefore(c.losses().claimsBefore()))
                .instalments(
                        InstalmentFrequency.valueOf(c.payments().frequency().name()))
                .actualInstalments(
                        c.payments().actualInstalments() == null
                                ? null
                                : ActualInstalments.builder()
                                        .payments(c.payments().actualInstalments().payments().stream()
                                                .map(ap -> InstalmentPayment.builder()
                                                        .date(ap.date())
                                                        .amount(money(ap.amount()))
                                                        .build())
                                                .toList())
                                        .build())
                .windUp(windUp(c.windUp(), id))
                .build();
    }

    /** A day the model's shares were acquired by, 365 days and more before any year it draws (s. 112(3.01)(b)). */
    public static final LocalDate LONG_HELD = LocalDate.parse("1990-01-01");

    /** T2 page 5's rows as the case gives them, a recipient outside the request with its year's dates. */
    private static Map<CorporationId, BusinessLimitAssignment> businessLimitAssignments(CorporateTaxCase c) {
        var rows = new LinkedHashMap<CorporationId, BusinessLimitAssignment>();
        c.association()
                .businessLimitAssignments()
                .forEach((id, row) -> rows.put(
                        CorporationId.of(id),
                        BusinessLimitAssignment.builder()
                                .incomePaid(money(row.incomePaid()))
                                .incomeProvidedDirectly(money(row.incomeProvidedDirectly()))
                                .deductibleAgainstSpecifiedIncome(money(row.deductibleAgainstSpecifiedIncome()))
                                .amount(money(row.amount()))
                                .taxYearStart(row.recipientYearStart())
                                .taxYearEnd(row.recipientYearEnd())
                                .build()));
        return rows;
    }

    /** Schedule 7 Part 7's rows as the case gives them, a payer outside the request with what it assigns. */
    private static Map<CorporationId, IncomeFromPrivateCorporation> incomeFromPrivateCorporations(CorporateTaxCase c) {
        var rows = new LinkedHashMap<CorporationId, IncomeFromPrivateCorporation>();
        c.association()
                .incomeFromPrivateCorporations()
                .forEach((id, row) -> rows.put(
                        CorporationId.of(id),
                        IncomeFromPrivateCorporation.builder()
                                .income(money(row.income()))
                                .businessLimitAssigned(orNull(row.businessLimitAssigned()))
                                .incomeProvidedDirectly(orNull(row.incomeProvidedDirectly()))
                                .deductibleAgainstSpecifiedIncome(orNull(row.deductibleAgainstSpecifiedIncome()))
                                .taxYearEnd(row.payerYearEnd())
                                .build()));
        return rows;
    }

    private static @Nullable WindUpYear windUp(WindUpModel.@Nullable Facts w, CorporationId id) {
        if (w == null) {
            return null;
        }
        BigDecimal limit = w.capitalDividendLimit();
        return WindUpYear.builder()
                .cash(money(w.cash()))
                .investments(money(w.investments()))
                .investmentsCostBase(money(w.investmentsCostBase()))
                .paidUpCapital(money(w.paidUpCapital()))
                .taxPaid(money(w.taxPaid()))
                .capitalDividendElected(limit == null ? null : money(limit))
                .fundsDistributed(orNull(w.fundsDistributed()))
                .eligibleDividendDesignated(orNull(w.eligibleDividendDesignated()))
                .shareClasses(w.shareClasses().stream()
                        .map(k -> {
                            BigDecimal value = k.redemptionValue();
                            return WindUpYear.ClassOfShares.builder()
                                    .id(ShareClassId.of(k.id()))
                                    .issuedShares(k.issuedShares())
                                    .paidUpCapital(money(k.paidUpCapital()))
                                    .redemptionValue(value == null ? null : money(value))
                                    .remainingProperty(k.remainingProperty())
                                    .build();
                        })
                        .toList())
                .shareholders(w.shareholders().stream()
                        .map(h -> {
                            var at = h.notAtArmsLengthAtTheDistribution();
                            return WindUpYear.Shareholder.builder()
                                    .corporationId(CorporationId.of(h.id()))
                                    .notAtArmsLengthPersons(parties(h.notAtArmsLength()))
                                    .notAtArmsLengthPersonsAtTheDistribution(at == null ? null : parties(at))
                                    .holdings(h.holdings().stream()
                                            .map(x -> WindUpYear.Holding.builder()
                                                    .ownedSince(x.ownedSince())
                                                    .shareClassId(ShareClassId.of(x.shareClass()))
                                                    .shares(x.shares())
                                                    .adjustedCostBase(money(x.adjustedCostBase()))
                                                    .dividendsReceived(money(x.dividendsReceived()))
                                                    .dividends(x.dividends().stream()
                                                            .map(d -> dividendOnShares(d, id))
                                                            .toList())
                                                    .build())
                                            .toList())
                                    .build();
                        })
                        .toList())
                .otherShareholders(w.otherHolders().stream()
                        .map(o -> WindUpYear.OtherShareholder.builder()
                                .holderId(PartyId.of(o.id()))
                                .kind(WindUpYear.HolderKind.valueOf(o.kind().name()))
                                .holdings(new TreeMap<>(o.shares())
                                        .entrySet().stream()
                                                .map(e -> WindUpYear.SharesOfAClass.builder()
                                                        .shareClassId(ShareClassId.of(e.getKey()))
                                                        .shares(e.getValue())
                                                        .build())
                                                .toList())
                                .build())
                        .toList())
                .distributedOnWindingUp(w.distributedOnWindingUp())
                .sharesDistributed(w.sharesDistributed().stream()
                        .map(k -> {
                            BigDecimal value = k.fairMarketValue();
                            BigDecimal atControl = k.fairMarketValueAtControl();
                            BigDecimal bump = k.bumpDesignated();
                            BigDecimal costThen = k.costAmountAtControl();
                            return WindUpYear.SharesDistributed.builder()
                                    .corporationId(CorporationId.of(k.corporation()))
                                    .shares(k.shares())
                                    .adjustedCostBase(money(k.adjustedCostBase()))
                                    .fairMarketValue(value == null ? null : money(value))
                                    .lastAcquiredControl(
                                            atControl == null
                                                    ? null
                                                    : WindUpYear.SharesDistributed.AtControl.builder()
                                                            .fairMarketValue(money(atControl))
                                                            .costAmount(money(
                                                                    costThen == null ? BigDecimal.ZERO : costThen))
                                                            .build())
                                    .bumpDesignated(bump == null ? null : money(bump))
                                    .build();
                        })
                        .toList())
                .lifeInsurancePolicies(w.policies().stream()
                        .map(p -> WindUpYear.LifeInsurancePolicy.builder()
                                .cashSurrenderValue(money(p.cashSurrenderValue()))
                                .adjustedCostBasis(money(p.adjustedCostBasis()))
                                .fairMarketValue(p.fairMarketValue() == null ? null : money(p.fairMarketValue()))
                                .build())
                        .toList())
                .build();
    }

    private static List<PartyId> parties(Set<String> ids) {
        return ids.stream().sorted().map(PartyId::of).toList();
    }

    /** A dividend on the wind-up's shares, its payer the corporation winding up ({@code id}) unless it names another. */
    private static DividendOnShares dividendOnShares(WindUpModel.Dividend d, CorporationId id) {
        var payer = d.payerShares();
        return DividendOnShares.builder()
                .date(d.date())
                .amount(money(d.amount()))
                .notAtArmsLengthPersons(parties(d.notAtArmsLength()))
                .payerShareholdings(payer == null ? null : shareholdings(payer, id))
                .build();
    }

    private static Shareholdings shareholdings(WindUpModel.PayerShares payer, CorporationId id) {
        String other = payer.payer();
        var shareClasses = new ArrayList<ShareClass>();
        new TreeMap<>(payer.issued())
                .forEach((k, issued) -> shareClasses.add(ShareClass.builder()
                        .id(ShareClassId.of(k))
                        .voting(true)
                        .common(true)
                        .issuedShares(issued)
                        .build()));
        var shareholders = new ArrayList<Shareholding>();
        new TreeMap<>(payer.held())
                .forEach((holder, byClass) -> new TreeMap<>(byClass).forEach((k, n) -> {
                    if (n.signum() > 0) {
                        shareholders.add(Shareholding.builder()
                                .holderId(PartyId.of(holder))
                                .shareClassId(ShareClassId.of(k))
                                .shares(n)
                                .build());
                    }
                }));
        return Shareholdings.builder()
                .corporationId(other == null ? id : CorporationId.of(other))
                .shareClasses(shareClasses)
                .shareholders(shareholders)
                .build();
    }

    private static @Nullable AsAssessed asAssessed(CorporateTaxCase c) {
        var a = c.asAssessed();
        return a == null
                ? null
                : AsAssessed.builder()
                        .eligibleRdtoh(money(a.erdtoh()))
                        .nonEligibleRdtoh(money(a.nerdtoh()))
                        .dividendRefundFromEligibleRdtoh(money(a.refundFromErdtoh()))
                        .dividendRefundFromNonEligibleRdtoh(money(a.refundFromNerdtoh()))
                        .grip(money(a.grip()))
                        .excessiveEligibleDividends(money(a.excessiveEligibleDividends()))
                        .partIII1Tax(money(a.partIII1Tax()))
                        .netTax(money(a.balance()))
                        .build();
    }

    private static @Nullable ClaimsBeforeFutureTaxConsequences claimsBefore(
            CorporateTaxCase.@Nullable ClaimsBefore claims) {
        return claims == null
                ? null
                : ClaimsBeforeFutureTaxConsequences.builder()
                        .donations(money(claims.donations()))
                        .nonCapitalLosses(money(claims.nonCapitalLosses()))
                        .capitalLosses(money(claims.capitalLosses()))
                        .build();
    }

    private static Claims claims(CorporateTaxCase c) {
        var losses = c.losses();
        var claims = Claims.builder()
                .nonCapitalLossesForPartIV(money(losses.nonCapitalLossesForPartIV()))
                .foreignNonBusinessIncomeTaxDeducted(money(c.foreignTaxDeduction()))
                .foreignTaxCredit(orNull(c.foreignTaxCredit()))
                .carryBack(CarryBack.builder()
                        .nonCapitalLossToFirstYear(
                                money(losses.nonCapitalCarryBack().get(0)))
                        .nonCapitalLossToSecondYear(
                                money(losses.nonCapitalCarryBack().get(1)))
                        .nonCapitalLossToThirdYear(
                                money(losses.nonCapitalCarryBack().get(2)))
                        .nonCapitalLossForPartIVToFirstYear(
                                money(losses.nonCapitalCarryBackForPartIV().get(0)))
                        .nonCapitalLossForPartIVToSecondYear(
                                money(losses.nonCapitalCarryBackForPartIV().get(1)))
                        .nonCapitalLossForPartIVToThirdYear(
                                money(losses.nonCapitalCarryBackForPartIV().get(2)))
                        .capitalLossToFirstYear(money(losses.capitalCarryBack().get(0)))
                        .capitalLossToSecondYear(money(losses.capitalCarryBack().get(1)))
                        .capitalLossToThirdYear(money(losses.capitalCarryBack().get(2)))
                        .netCapitalLossToFirstYear(
                                money(losses.netCapitalCarryBack().get(0)))
                        .netCapitalLossToSecondYear(
                                money(losses.netCapitalCarryBack().get(1)))
                        .netCapitalLossToThirdYear(
                                money(losses.netCapitalCarryBack().get(2)))
                        .build());
        if (c.gifts().claim() != null) {
            claims.donations(money(c.gifts().claim()));
        }
        if (losses.nonCapitalLossClaim() != null) {
            claims.nonCapitalLosses(money(losses.nonCapitalLossClaim()));
        }
        if (losses.capitalLossClaim() != null) {
            claims.capitalLosses(money(losses.capitalLossClaim()));
        }
        return claims.build();
    }

    private static BalanceSheet balanceSheet(CorporateTaxCase.BalanceSheet b) {
        return BalanceSheet.builder()
                .reserves(money(b.reserves()))
                .capitalStock(money(b.capitalStock()))
                .retainedEarnings(money(b.retainedEarnings()))
                .contributedSurplus(money(b.contributedSurplus()))
                .otherSurpluses(money(b.otherSurpluses()))
                .deferredForeignExchangeGains(money(b.deferredForeignExchangeGains()))
                .loansAndAdvances(money(b.loansAndAdvances()))
                .bondsAndMortgages(money(b.bondsAndMortgages()))
                .dividendsDeclaredUnpaid(money(b.dividendsDeclaredUnpaid()))
                .otherIndebtedness(money(b.otherIndebtedness()))
                .deferredTaxDebit(money(b.deferredTaxDebit()))
                .deficit(money(b.deficit()))
                .deferredForeignExchangeLosses(money(b.deferredForeignExchangeLosses()))
                .sharesOfOtherCorporations(money(b.sharesOfOtherCorporations()))
                .loansToOtherCorporations(money(b.loansToOtherCorporations()))
                .bondsOfOtherCorporations(money(b.bondsOfOtherCorporations()))
                .financialInstitutionLongTermDebt(money(b.financialInstitutionLongTermDebt()))
                .dividendsReceivable(money(b.dividendsReceivable()))
                .build();
    }

    private static Rate share(BigDecimal share) {
        return Rate.of(share.setScale(Rate.SCALE, RoundingMode.UNNECESSARY));
    }

    private static Opening opening(CorporateTaxCase c) {
        var losses = c.losses();
        var association = c.association();
        var opening = Opening.builder()
                // The losses carried back to the year are the year's own, beside the opening's.
                .nonCapitalLosses(money(sum(losses.nonCapitalLosses().stream()
                                .map(CorporateTaxCase.ByYear::amount)
                                .toList()))
                        .minus(money(losses.nonCapitalLossesCarriedBack())))
                // Last year's, keyed by the opening's last day (a mechanical mapping of the case's year before).
                .netCapitalLosses(netCapitalLosses(c))
                .adjustedAggregateInvestmentIncome(money(association.adjustedAggregateInvestmentIncomeLastYear()))
                .earlierYearsAdjustedAggregateInvestmentIncome(
                        money(association.earlierYearsAdjustedAggregateInvestmentIncome()))
                .taxableCapital(money(association.taxableCapitalLastYear()))
                .associated(association.associatedLastYear())
                .taxOwing(money(c.payments().taxOwingLastYear()))
                .federalTax(money(c.payments().federalTaxLastYear()))
                .provincialTax(money(c.payments().provincialTaxLastYear()))
                .smallBusinessDeductionClaimed(c.payments().smallBusinessDeductionLastYear())
                .noTaxationYearEndedLastCalendarYear(c.payments().noTaxationYearEndedLastCalendarYear());
        var p = c.payments();
        if (p.subsidiariesTaxableIncome().signum() > 0
                || p.subsidiariesBusinessLimit().signum() > 0
                || p.subsidiaryDistributed() != null) {
            // What the subsidiary's winding-up passes is on its entry, by the corporation's years (B5), keyed by their
            // last days: this year's, or the k-th before's (TaxationYears).
            var transferredLosses = new TreeMap<LocalDate, Money>();
            losses.nonCapitalTransferred()
                    .forEach(l -> transferredLosses.merge(
                            l.yearsBefore() == 0 ? c.taxYearEnd() : yearOfOrigin(c, l.yearsBefore()),
                            money(l.amount()),
                            Money::plus));
            opening.woundUpSubsidiaries(List.of(Opening.WoundUpSubsidiary.builder()
                    .taxableIncome(money(p.subsidiariesTaxableIncome()))
                    .businessLimit(money(p.subsidiariesBusinessLimit()))
                    .distributionDate(p.subsidiaryDistributed())
                    .firstInstalmentBase(money(p.subsidiaryFirstInstalmentBase()))
                    .provincialFirstInstalmentBase(money(p.subsidiaryProvincialFirstInstalmentBase()))
                    .gripAddition(money(c.generalRateIncomePool().postWindUp()))
                    .nonCapitalLosses(transferredLosses)
                    .netCapitalLosses(woundUpNetCapitalLosses(c))
                    .windingUpCommenced(losses.windingUpCommenced())
                    .build()));
        }
        BigDecimal taxableIncome = c.payments().taxableIncomeLastYear();
        if (taxableIncome != null) {
            opening.taxableIncome(money(taxableIncome));
        }
        BigDecimal businessLimit = c.payments().businessLimitLastYear();
        if (businessLimit != null) {
            opening.businessLimit(money(businessLimit));
        }
        if (c.secondYearInTheCalendarYear()) {
            // The payments' facts name one year before: its taxable income and business limit stand for the last
            // year's that ended in the calendar year before too (s. 248(1) "balance-due day" (d)(i)(C)(II)).
            opening.precedingCalendarYear(Opening.PrecedingCalendarYear.builder()
                    .adjustedAggregateInvestmentIncome(
                            money(association.adjustedAggregateInvestmentIncomeCalendarYearBefore()))
                    .taxableCapital(money(association.taxableCapitalCalendarYearBefore()))
                    .taxableIncome(orNull(taxableIncome))
                    .businessLimit(orNull(businessLimit))
                    .build());
        }
        if (p.lastYearStart() != null) {
            opening.taxYearStart(p.lastYearStart());
        }
        var longer = p.longerYear();
        if (longer != null) {
            opening.lastYearOfMoreThan182Days(Opening.LastYearOfMoreThan182Days.builder()
                    .taxYearStart(longer.start())
                    .taxYearEnd(longer.end())
                    .federalTax(money(longer.federalTax()))
                    .provincialTax(money(longer.provincialTax()))
                    .build());
        }
        var before = c.payments().yearBeforeLast();
        if (before != null) {
            opening.yearBeforeLast(Opening.YearBeforeLast.builder()
                    .taxableIncome(money(before.taxableIncome()))
                    .businessLimit(money(before.businessLimit()))
                    .smallBusinessDeductionClaimed(before.smallBusinessDeductionClaimed())
                    .build());
        }
        // Keyed by the last day of the taxation year each arose or was made in (TaxationYears).
        var gifts = new TreeMap<LocalDate, Money>();
        c.gifts()
                .carriedForward()
                .forEach(g -> gifts.merge(yearOfOrigin(c, g.yearsBefore()), money(g.amount()), Money::plus));
        opening.donations(gifts);
        // A later year's loss carried back is dated by none of the opening's years: the newest vintages it's in.
        var byYear = new TreeMap<LocalDate, Money>();
        Vintages.takeNewest(losses.nonCapitalLosses(), losses.nonCapitalLossesCarriedBack())
                .forEach(l -> byYear.merge(yearOfOrigin(c, l.yearsBefore()), money(l.amount()), Money::plus));
        opening.nonCapitalLossesByYear(byYear);
        opening.taxationYearEnds(p.taxationYearEnds());
        opening.partIIITaxOwing(money(p.partIIITaxOwingLastYear()));
        return notionalAccounts(c, opening).build();
    }

    /**
     * Group (3): each dividend its own row of Schedule 3: from a payer whose shares the case gives, with its
     * shareholdings, for the engine to find it connected or not; a portfolio dividend (no shares held), from a payer
     * outside the request; a connected one with its payer's figures (past the case's list, a payer that got no
     * refund); and each capital dividend received (no Part IV on it, so its payer's shares aren't given). The voting shares the case has owned by persons related to the
     * corporation are held by one of them, {@code related}, and a trust's by the payer's own trust, which designates a
     * designated one ({@code designatedByTrustId}, s. 104(19)).
     */
    private static List<TaxableDividendReceived> dividendsReceived(CorporateTaxCase c, CorporationId id) {
        var payers = c.investmentIncome().connectedPayers().iterator();
        var received = new ArrayList<TaxableDividendReceived>();
        int n = 0;
        for (var d : c.dividendsReceived()) {
            var shares = d.payer();
            var payerId = CorporationId.of("payer-" + n++);
            var dividend = TaxableDividendReceived.builder()
                    .fromCorporationId(payerId)
                    .dividends(Dividends.of(
                            switch (d.type()) {
                                case ELIGIBLE -> DividendType.ELIGIBLE;
                                case NON_ELIGIBLE -> DividendType.NON_ELIGIBLE;
                                case CAPITAL -> DividendType.CAPITAL;
                            },
                            money(d.amount())));
            if (d.taxable() && shares != null) {
                dividend.payerShareholdings(shareholdings(payerId, id, shares));
            }
            if (d.designated()) {
                dividend.designatedByTrustId(trust(payerId));
            }
            if (d.safeIncome() != null) {
                dividend.safeIncome(money(d.safeIncome()));
            }
            if (d.partIVRefunded() != null) {
                dividend.partIVRefundedInTheSeries(money(d.partIVRefunded()));
            }
            if (d.receivedOn() != null) {
                dividend.receivedOn(d.receivedOn());
            }
            if (d.taxable() && d.connected()) {
                var payer = payers.hasNext() ? payers.next() : null;
                // Past the case's list, the model's payer paid exactly what was received (InvestmentIncomeModel).
                dividend.payer(
                        payer == null
                                ? PayerYear.builder()
                                        .taxableDividendsPaid(money(d.amount()))
                                        .build()
                                : payer(payer));
            }
            received.add(dividend.build());
        }
        return received;
    }

    private static final ShareClassId VOTING = ShareClassId.of("voting");
    private static final ShareClassId OTHER = ShareClassId.of("other");
    private static final PartyId RELATED = PartyId.of("related");
    private static final PartyId OTHERS = PartyId.of("others");

    /** Each payer's trust holder. */
    private static TrustId trust(CorporationId payer) {
        return TrustId.of(payer.value() + "-trust");
    }

    /**
     * Those related to it, and each payer's trust it's beneficially interested in (s. 251(1)(b)), the payers numbered
     * as dividendsReceived numbers them.
     */
    private static List<PartyId> notAtArmsLength(CorporateTaxCase c) {
        var persons = new ArrayList<PartyId>();
        persons.add(RELATED);
        int n = 0;
        for (var d : c.dividendsReceived()) {
            var shares = d.payer();
            var payer = CorporationId.of("payer-" + n++);
            if (d.taxable() && shares != null && shares.trustBeneficiallyInterested()) {
                persons.add(trust(payer));
            }
        }
        return persons;
    }

    private static Shareholdings shareholdings(
            CorporationId payer, CorporationId holder, CorporateTaxCase.PayerShares shares) {
        var shareClasses = new ArrayList<ShareClass>();
        shareClasses.add(ShareClass.builder()
                .id(VOTING)
                .voting(true)
                .common(true)
                .issuedShares(shares.votingIssued())
                .fairMarketValuePerShare(UnitPrice.of(shares.votingValue()))
                .build());
        if (shares.otherIssued().signum() > 0) {
            shareClasses.add(ShareClass.builder()
                    .id(OTHER)
                    .issuedShares(shares.otherIssued())
                    .fairMarketValuePerShare(UnitPrice.of(shares.otherValue()))
                    .build());
        }
        var shareholders = new ArrayList<Shareholding>();
        holding(shareholders, holder, VOTING, shares.votingOwned());
        holding(shareholders, RELATED, VOTING, shares.votingOwnedByRelated());
        holding(shareholders, trust(payer), VOTING, shares.votingOwnedByTrust());
        holding(
                shareholders,
                OTHERS,
                VOTING,
                shares.votingIssued()
                        .subtract(shares.votingOwned())
                        .subtract(shares.votingOwnedByRelated())
                        .subtract(shares.votingOwnedByTrust()));
        holding(shareholders, holder, OTHER, shares.otherOwned());
        holding(shareholders, OTHERS, OTHER, shares.otherIssued().subtract(shares.otherOwned()));
        return Shareholdings.builder()
                .corporationId(payer)
                .shareClasses(shareClasses)
                .shareholders(shareholders)
                .build();
    }

    private static void holding(
            List<Shareholding> shareholders, PartyId holder, ShareClassId shareClass, BigDecimal shares) {
        if (shares.signum() > 0) {
            shareholders.add(Shareholding.builder()
                    .holderId(holder)
                    .shareClassId(shareClass)
                    .shares(shares)
                    .build());
        }
    }

    private static PayerYear payer(InvestmentIncomeModel.ConnectedPayer payer) {
        return PayerYear.builder()
                .taxableDividendsPaid(money(payer.taxableDividendsPaid()))
                .eligibleDividendsPaid(money(payer.eligibleDividendsPaid()))
                .eligibleDividendRefund(money(payer.eligibleDividendRefund()))
                .nonEligibleDividendRefund(money(payer.nonEligibleDividendRefund()))
                .additionalNonEligibleDividendRefund(money(payer.additionalNonEligibleDividendRefund()))
                .build();
    }

    // Groups (3) and (4): the dividends paid, the notional accounts' openings and last year's dividends off them.

    private static Dividends dividendsPaid(CorporateTaxCase c) {
        var facts = c.investmentIncome();
        return Dividends.builder()
                .capital(money(sum(c.capitalDividendAccount().events().stream()
                        .filter(CapitalDividendAccountModel.CapitalDividendPaid.class::isInstance)
                        .map(e -> ((CapitalDividendAccountModel.CapitalDividendPaid) e).amount())
                        .toList())))
                .eligible(money(facts.eligibleDividendsPaid()))
                .nonEligible(money(facts.taxableDividendsPaid().subtract(facts.eligibleDividendsPaid())))
                .build();
    }

    /** The CDA's opening as Schedule 89's components: the account, and each of its parts on its own. */
    private static Opening.OpeningBuilder notionalAccounts(CorporateTaxCase c, Opening.OpeningBuilder opening) {
        var facts = c.investmentIncome();
        var grip = c.generalRateIncomePool();
        var cda = c.capitalDividendAccount().opening();
        BigDecimal account = sum(
                        cda.netGains().max(BigDecimal.ZERO),
                        cda.capitalDividendsReceived(),
                        cda.netInsuranceProceeds().max(BigDecimal.ZERO))
                .subtract(cda.capitalDividendsPaid());
        return opening.notional(NotionalAccounts.builder()
                        .grip(money(grip.gripPrior()))
                        .eligibleRdtoh(money(facts.erdtohPrior()))
                        .nonEligibleRdtoh(money(facts.nerdtohPrior()))
                        .cda(money(account))
                        .cdaNetGains(money(cda.netGains()))
                        .cdaLifeInsurance(money(cda.netInsuranceProceeds()))
                        .cdaCapitalDividendsReceived(money(cda.capitalDividendsReceived()))
                        .cdaCapitalDividendsPaid(money(cda.capitalDividendsPaid()))
                        .build())
                .eligibleDividendsPaid(money(grip.eligibleDividendsPaidPrior()))
                .excessiveEligibleDividendDesignations(money(grip.excessiveDesignationsPrior()))
                .dividendRefundFromEligibleRdtoh(money(facts.eligibleRefundPrior()))
                .dividendRefundFromNonEligibleRdtoh(money(facts.nonEligibleRefundPrior()));
    }

    /**
     * The account's events by day, as Schedule 89's Part 2B has them: the case's dispositions' gains (whose total is
     * the statements' capital gains, the case's rule), its capital dividends received and paid.
     */
    private static List<CdaDay> capitalDividendAccountDays(CorporateTaxCase c) {
        var days = new java.util.ArrayList<CdaDay>();
        for (var event : c.capitalDividendAccount().events()) {
            var day = CdaDay.builder().date(event.date());
            switch (event) {
                case CapitalDividendAccountModel.Disposition d ->
                    days.add(day.capitalGains(money(d.gain())).build());
                case CapitalDividendAccountModel.GiftedDisposition g -> {
                    if (g.dated()) {
                        days.add(day.giftedSecuritiesCapitalGains(money(g.gain()))
                                .build());
                    }
                }
                case CapitalDividendAccountModel.CapitalDividendReceived r ->
                    days.add(day.capitalDividendsReceived(money(r.amount())).build());
                case CapitalDividendAccountModel.CapitalDividendPaid p ->
                    days.add(day.capitalDividendsPaid(money(p.amount()))
                            .separateDividend(p.separateDividend())
                            .build());
                // The engine's own: the parent's Part 2A row from the subsidiary's return.
                case CapitalDividendAccountModel.InsuranceProceeds _,
                        CapitalDividendAccountModel.FromWoundUpSubsidiary _ -> {}
            }
        }
        return days;
    }

    /** Schedule 53's Part 2: the case's years before, the first to the third. */
    private static List<T2Schedule53PriorYear> futureTaxConsequences(CorporateTaxCase c) {
        var years = c.generalRateIncomePool().priorYears();
        var rows = new java.util.ArrayList<T2Schedule53PriorYear>();
        for (int i = 0; i < years.size(); i++) {
            var y = years.get(i);
            rows.add(T2Schedule53PriorYear.builder()
                    .yearsBefore(i + 1)
                    .taxableIncomeBefore(money(y.taxableIncomeBefore()))
                    .smallBusinessIncomeBefore(money(y.smallBusinessIncomeBefore()))
                    .aggregateInvestmentIncomeBefore(money(y.aggregateInvestmentIncomeBefore()))
                    .taxableIncomeAfter(money(y.taxableIncomeAfter()))
                    .smallBusinessIncomeAfter(money(y.smallBusinessIncomeAfter()))
                    .aggregateInvestmentIncomeAfter(money(y.aggregateInvestmentIncomeAfter()))
                    .build());
        }
        return rows;
    }

    /** Each policy's proceeds and its adjusted cost basis, on the day of the death. */
    private static List<CorporateLifeInsurance> lifeInsurance(CorporateTaxCase c) {
        return c.capitalDividendAccount().events().stream()
                .filter(CapitalDividendAccountModel.InsuranceProceeds.class::isInstance)
                .map(e -> (CapitalDividendAccountModel.InsuranceProceeds) e)
                .map(e -> CorporateLifeInsurance.builder()
                        .date(e.date())
                        .proceeds(money(e.proceeds()))
                        .adjustedCostBasis(money(e.adjustedCostBasis()))
                        .build())
                .toList();
    }

    private static @Nullable T2Schedule6Parts schedule6(Schedule6.@Nullable Parts parts) {
        return parts == null
                ? null
                : T2Schedule6Parts.builder()
                        .shares(money(parts.shares()))
                        .realEstate(money(parts.realEstate()))
                        .bonds(money(parts.bonds()))
                        .otherProperties(money(parts.otherProperties()))
                        .build();
    }

    /** The engine's {@code T2_SCHEDULE_7} is the model's {@code SCHEDULE_7}. */
    private static String key(FormAmount amount) {
        return amount.form().name().replaceFirst("^T2_", "") + "." + amount.line();
    }

    private static BigDecimal sum(BigDecimal... amounts) {
        return sum(List.of(amounts));
    }

    private static BigDecimal sum(List<BigDecimal> amounts) {
        return amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @JsonSerialize(using = ExactMoney.Writer.class)
    private abstract static class ExactMoney {
        static final class Writer extends StdSerializer<Money> {
            Writer() {
                super(Money.class);
            }

            @Override
            public void serialize(Money value, JsonGenerator generator, SerializationContext context) {
                generator.writeNumber(value.amount());
            }
        }
    }

    @JsonSerialize(using = ExactRate.Writer.class)
    private abstract static class ExactRate {
        static final class Writer extends StdSerializer<Rate> {
            Writer() {
                super(Rate.class);
            }

            @Override
            public void serialize(Rate value, JsonGenerator generator, SerializationContext context) {
                generator.writeNumber(value.value());
            }
        }
    }

    /**
     * A vintage's year of origin, the k-th taxation year before this one, by its last day (TaxationYears); past the year
     * ends given, a full year before the oldest of them each year further, a key the request refuses as the model does.
     */
    private static LocalDate yearOfOrigin(CorporateTaxCase c, int k) {
        return NetCapitalLosses.lossYear(c, k);
    }

    /**
     * Last year's net capital loss, keyed by the opening's last day (a mechanical mapping of the case's year before),
     * and each earlier loss year's at its own rate, by its last day.
     */
    private static Map<LocalDate, Money> netCapitalLosses(CorporateTaxCase c) {
        var losses = c.losses();
        LocalDate lastEnd = c.taxYearStart().minusDays(1);
        BigDecimal lastRate = c.inclusionRateOn(lastEnd);
        BigDecimal last = losses.capitalLosses().subtract(losses.capitalLossesCarriedBack());
        var byYear = new TreeMap<LocalDate, Money>(capitalLossMap(lastEnd, money(last.multiply(lastRate))));
        losses.earlierNetCapitalLosses()
                .forEach(l -> byYear.merge(yearOfOrigin(c, l.yearsBefore()), money(l.amount()), Money::plus));
        return byYear;
    }

    /**
     * The subsidiary's net capital losses, each by the last day of the corporation's year it is deemed of (s. 88(1.2)),
     * at the cent: the row names no rate, each at the one in force for its year (one half, as the case draws them).
     */
    private static Map<LocalDate, Money> woundUpNetCapitalLosses(CorporateTaxCase c) {
        var byYear = new TreeMap<LocalDate, Money>();
        c.losses()
                .netCapitalLossesTransferred()
                .forEach(l -> byYear.merge(yearOfOrigin(c, l.yearsBefore()), money(l.amount()), Money::plus));
        return byYear;
    }

    /** The model's figure as a request read from JSON takes it: at the cent, half up (a half of losses, say). */
    private static Map<LocalDate, Money> capitalLossMap(LocalDate lossYear, Money amount) {
        return amount.isPositive() ? Map.of(lossYear, amount) : Map.of();
    }

    private static Money money(BigDecimal amount) {
        return Money.of(amount.setScale(2, RoundingMode.HALF_UP));
    }

    private static String cents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
