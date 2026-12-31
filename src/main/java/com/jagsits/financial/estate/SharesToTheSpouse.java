package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeathCalculator.AtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The holdings passing to the spouse or a spouse trust (s. 70(6), (6.2)): who can take them, what they leave out, and
 * the number elected. A holding whose {@code passesTo} is refused takes a spouse holding's rules as given (R0,
 * docs/testing.md) and is read as the estate's ({@link SharesAtDeathRequest#passesToTheEstate}) in R1, the rules for an
 * estate holding then its, each field R0 names read as not given.
 */
@Documented
@Constraint(validatedBy = SharesToTheSpouse.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface SharesToTheSpouse {

    String message() default "must pass as the law allows";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    String NO_ROLLOVER =
            "must be left out: only shares passing to the spouse or a spouse trust roll over (s. 70(6)," + " (6.2))";

    String NOT_WOUND_UP = "must be left out: shares passing to the spouse aren't wound up";

    String NOT_THE_ESTATES = "must be left out: the estate never holds shares passing to the spouse";

    class Validator implements ConstraintValidator<SharesToTheSpouse, SharesAtDeathRequest> {

        /**
         * Why {@code holding}'s passing to the spouse or a spouse trust is refused, on its {@code passesTo}: no spouse to
         * take it, the spouse dying in the request too, or a corporation the request winds up. Empty where it isn't, or
         * where the holding passes to the estate (SUCCESSOR and CHILD_OR_GRANDCHILD refused apart).
         */
        @SuppressWarnings("ConstantValue")
        static Optional<String> spouseRefused(SharesAtDeathRequest request, Holding holding) {
            if (!holding.passesToTheSpouse() || holding.getHolderId() == null || holding.getCorporationId() == null) {
                return Optional.empty();
            }
            var spouse = spouseOf(request.getFinalReturns(), holding.getHolderId());
            if (spouse.isEmpty()) {
                return Optional.of("no spouse in finalReturns to take them");
            }
            if (request.getHoldings().stream()
                    .anyMatch(h -> h != null && spouse.get().equals(h.getHolderId()))) {
                return Optional.of("send each death on its own request, the first's recipientCost the second's"
                        + " sharesAdjustedCostBase");
            }
            if (woundUp(request, holding.getCorporationId())) {
                return Optional.of(
                        "send it on a request of its own: the estate's wind-up would wind up the spouse's shares"
                                + " too, as another holder's, which this request can't cost");
            }
            return Optional.empty();
        }

        /** The deceased's spouse in the year (PersonalTaxRequest.spouseInTheYear): the other of the two. */
        @SuppressWarnings("ConstantValue")
        static Optional<PersonId> spouseOf(@Nullable PersonalTaxRequest returns, PersonId deceased) {
            if (returns == null
                    || returns.getPeople() == null
                    || returns.getPeople().stream().anyMatch(p -> p == null || p.getId() == null)
                    || !returns.spouseInTheYear(deceased)) {
                return Optional.empty();
            }
            return returns.getPeople().stream()
                    .map(PersonalTaxRequest.Taxpayer::getId)
                    .filter(id -> !id.equals(deceased))
                    .findFirst();
        }

        /**
         * Whether the request winds the corporation up: one of the request's corporations, or one a holding passing to the
         * estate as given names.
         */
        @SuppressWarnings("ConstantValue")
        private static boolean woundUp(SharesAtDeathRequest request, CorporationId corporation) {
            return (request.getCorporations() != null
                            && request.getCorporations().stream()
                                    .anyMatch(c -> c != null && corporation.equals(c.getId())))
                    || request.getHoldings().stream()
                            .anyMatch(h ->
                                    h != null && !h.passesToTheSpouse() && corporation.equals(h.getCorporationId()));
        }

        /** The deceased's corporation as it stood immediately before their death: their atDeaths entry's, else atDeath's. */
        static Optional<CorporateTaxYear> asStood(SharesAtDeathRequest request, Holding holding) {
            return request.atDeathOf(holding.getHolderId()).map(AtDeath::getCorporations).stream()
                    .flatMap(List::stream)
                    .filter(c -> c != null && holding.getCorporationId().equals(c.getId()))
                    .findFirst();
        }

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getHoldings() == null || request.getFinalReturns() == null) {
                return true;
            }
            var errors = new ArrayList<ValidationError>();
            var holdings = request.getHoldings();
            var pools = new HashSet<Pool>();
            Map<PersonId, Holding> firstOfTheDeceased = new HashMap<>();
            Map<PersonId, Holding> firstToTheSpouse = new HashMap<>();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                if (holding == null || holding.getHolderId() == null || holding.getCorporationId() == null) {
                    continue;
                }
                String at = "holdings[" + i + "].";
                var passesTo = holding.getPassesTo();
                if (passesTo == PassesTo.SUCCESSOR || passesTo == PassesTo.CHILD_OR_GRANDCHILD) {
                    errors.add(ValidationError.of(
                            at + "passesTo",
                            "must be ESTATE, SPOUSE or SPOUSE_TRUST: shares have no successor holder, and a child's"
                                    + " are the estate's case (s. 70(9)'s farm rollover is out of scope)"));
                }
                if (!holding.passesToTheSpouse()) {
                    estates(holding, at, errors);
                    continue;
                }
                // R0, the request as given: the holding passes to the spouse, its passing refused or not.
                var asGiven = new ArrayList<ValidationError>();
                var refused = spouseRefused(request, holding);
                refused.ifPresent(message -> asGiven.add(ValidationError.of(at + "passesTo", message)));
                leftOut(holding, at, asGiven);
                elected(holding, at, asGiven);
                electedDividends(holding, at, asGiven);
                oldShareDividends(holding, at, asGiven);
                residence(holding, firstOfTheDeceased, firstToTheSpouse, at, asGiven);
                var pool = Pool.builder()
                        .deceased(holding.getHolderId())
                        .corporation(holding.getCorporationId())
                        .shareClass(holding.findShareClassId().orElse(null))
                        .build();
                if (!pools.add(pool)) {
                    asGiven.add(ValidationError.of(
                            at + "shareClassId", "one class's shares are one pool (s. 47(1)): one holding"));
                }
                valued(request, holding, at, asGiven);
                errors.addAll(asGiven);
                if (refused.isPresent()) {
                    // R1: its passing refused, the estate's, each field R0 names read as not given.
                    var named = new HashSet<String>();
                    asGiven.forEach(e -> named.add(e.field()));
                    var asTheEstates = new ArrayList<ValidationError>();
                    estates(holding, at, asTheEstates);
                    asTheEstates.stream()
                            .filter(e -> !named.contains(e.field()))
                            .forEach(errors::add);
                }
            }
            if (errors.isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            errors.forEach(violations::at);
            return false;
        }

        /** A holding passing to the estate rolls nothing over: the rollover's facts left out. */
        private static void estates(Holding holding, String at, List<ValidationError> errors) {
            if (holding.findSubsection70_5ElectedShares().isPresent()) {
                errors.add(ValidationError.of(at + "subsection70_5ElectedShares", NO_ROLLOVER));
            }
            if (!holding.isVestedIndefeasibly()) {
                errors.add(ValidationError.of(at + "vestedIndefeasibly", NO_ROLLOVER));
            }
            if (holding.findResidentInCanadaImmediatelyBeforeDeath().isPresent()) {
                errors.add(ValidationError.of(at + "residentInCanadaImmediatelyBeforeDeath", NO_ROLLOVER));
            }
            if (holding.findSpouseResidentInCanadaImmediatelyBeforeDeath().isPresent()) {
                errors.add(ValidationError.of(at + "spouseResidentInCanadaImmediatelyBeforeDeath", NO_ROLLOVER));
            }
            if (holding.findElectedSharesCapitalDividendsReceived().isPresent()) {
                errors.add(ValidationError.of(at + "electedSharesCapitalDividendsReceived", NO_ROLLOVER));
            }
            if (holding.findElectedSharesTaxableDividendsReceived().isPresent()) {
                errors.add(ValidationError.of(at + "electedSharesTaxableDividendsReceived", NO_ROLLOVER));
            }
            if (holding.findShareClassId().isPresent()) {
                errors.add(ValidationError.of(
                        at + "shareClassId",
                        "must be left out: the estate's holding is all the deceased's shares of the corporation, its"
                                + " fixed classes in fixedClaimShares"));
            }
            if (positive(holding.getOldShareCapitalDividendsReceived())) {
                errors.add(ValidationError.of(at + "oldShareCapitalDividendsReceived", OLD_SHARES_ON_FIXED_CLAIMS));
            }
            if (positive(holding.getOldShareTaxableDividendsReceived())) {
                errors.add(ValidationError.of(at + "oldShareTaxableDividendsReceived", OLD_SHARES_ON_FIXED_CLAIMS));
            }
            if (holding.findOldShareAdjustedCostBase().isPresent()) {
                errors.add(ValidationError.of(at + "oldShareAdjustedCostBase", OLD_SHARES_ON_FIXED_CLAIMS));
            }
        }

        private static final String OLD_SHARES_ON_FIXED_CLAIMS =
                "must be left out: on an estate holding, old shares' dividends and cost belong on fixedClaimShares";

        /** On a spouse holding, old shares' dividends require oldShareAdjustedCostBase (s. 112(7)(b)). */
        private static void oldShareDividends(Holding holding, String at, List<ValidationError> errors) {
            boolean oldDividends = positive(holding.getOldShareCapitalDividendsReceived())
                    || positive(holding.getOldShareTaxableDividendsReceived());
            if (oldDividends && holding.findOldShareAdjustedCostBase().isEmpty()) {
                errors.add(ValidationError.of(
                        at + "oldShareAdjustedCostBase",
                        "must be given with oldShareCapitalDividendsReceived or oldShareTaxableDividendsReceived"
                                + " (s. 112(7)(b))"));
            }
        }

        /** What only a wind-up reads, left out of shares passing to the spouse. */
        @SuppressWarnings("ConstantValue")
        private static void leftOut(Holding holding, String at, List<ValidationError> errors) {
            if (holding.findPayoutShare().isPresent()) {
                errors.add(ValidationError.of(
                        at + "payoutShare",
                        "must be left out: shares passing to the spouse are counted by number, shares and"
                                + " issuedShares"));
            }
            if (holding.findWay().isPresent()) {
                errors.add(ValidationError.of(at + "way", NOT_WOUND_UP));
            }
            if (holding.findPipeline().isPresent()) {
                errors.add(ValidationError.of(at + "pipeline", NOT_WOUND_UP));
            }
            if (holding.findDistributions().isPresent()) {
                errors.add(ValidationError.of(at + "distributions", NOT_WOUND_UP));
            }
            if (holding.findFiftyPercentSolutionCapitalDividend().isPresent()) {
                errors.add(ValidationError.of(at + "fiftyPercentSolutionCapitalDividend", NOT_WOUND_UP));
            }
            if (holding.findSharesPaidUpCapital().isPresent()) {
                errors.add(ValidationError.of(at + "sharesPaidUpCapital", NOT_WOUND_UP));
            }
            if (holding.getFixedClaimShares() != null
                    && !holding.getFixedClaimShares().isEmpty()) {
                errors.add(ValidationError.of(
                        at + "fixedClaimShares",
                        NOT_WOUND_UP + " (a fixed class is a holding of its own, naming its class)"));
            }
            if (holding.getWindUpHolderIds() != null
                    && !holding.getWindUpHolderIds().isEmpty()) {
                errors.add(ValidationError.of(at + "windUpHolderIds", NOT_WOUND_UP));
            }
            if (positive(holding.getCapitalDividendsReceivedByTheEstate())) {
                errors.add(ValidationError.of(at + "capitalDividendsReceivedByTheEstate", NOT_THE_ESTATES));
            }
            if (positive(holding.getTaxableDividendsReceivedByTheEstate())) {
                errors.add(ValidationError.of(at + "taxableDividendsReceivedByTheEstate", NOT_THE_ESTATES));
            }
        }

        @SuppressWarnings("ConstantValue")
        private static boolean positive(@Nullable Money amount) {
            return amount != null && amount.isPositive();
        }

        /** The number elected: of the holding's shares by number, at most them, whole unless it's all of them. */
        private static void elected(Holding holding, String at, List<ValidationError> errors) {
            var elected = holding.findSubsection70_5ElectedShares().orElse(null);
            if (elected == null) {
                return;
            }
            String path = at + "subsection70_5ElectedShares";
            var shares = holding.findShares().orElse(null);
            if (shares == null) {
                errors.add(ValidationError.of(path, "a number of shares needs the holding's shares by number"));
                return;
            }
            if (elected.compareTo(shares) > 0) {
                errors.add(ValidationError.of(path, "must be at most the holding's shares"));
            } else if (elected.compareTo(shares) < 0 && !isWhole(elected)) {
                errors.add(ValidationError.of(
                        path,
                        "must be a whole number of shares, or all of them: the election is share by share (s. 248(1)"
                                + " \"property\")"));
            }
        }

        /**
         * The dividends received on the shares elected (s. 112(3)(a), "on the share"): of the holding's, all of them
         * where every share is elected, and only where some are and s. 70(6) applies (else none are named, or every
         * share is deemed sold at its value).
         */
        private static void electedDividends(Holding holding, String at, List<ValidationError> errors) {
            electedDividends(
                    holding,
                    holding.findElectedSharesCapitalDividendsReceived().orElse(null),
                    holding.getCapitalDividendsReceived(),
                    at + "electedSharesCapitalDividendsReceived",
                    "capitalDividendsReceived",
                    errors);
            electedDividends(
                    holding,
                    holding.findElectedSharesTaxableDividendsReceived().orElse(null),
                    holding.getTaxableDividendsReceived(),
                    at + "electedSharesTaxableDividendsReceived",
                    "taxableDividendsReceived",
                    errors);
        }

        @SuppressWarnings("ConstantValue")
        private static void electedDividends(
                Holding holding,
                @Nullable Money onTheElected,
                @Nullable Money received,
                String path,
                String receivedField,
                List<ValidationError> errors) {
            if (onTheElected == null) {
                return;
            }
            var elected = holding.findSubsection70_5ElectedShares().orElse(null);
            if (!holding.rollsOver()) {
                errors.add(ValidationError.of(
                        path, "must be left out: s. 70(6) doesn't apply, every share deemed sold at its value"));
            } else if (elected == null || elected.signum() == 0) {
                errors.add(ValidationError.of(path, "must be left out: no share is elected"));
            } else if (received == null) {
                // Refused on its own path (@NotNull).
            } else if (onTheElected.isGreaterThan(received)) {
                errors.add(ValidationError.of(path, "must be at most the holding's " + receivedField));
            } else if (holding.findShares()
                            .filter(n -> n.compareTo(elected) == 0)
                            .isPresent()
                    && !onTheElected.equals(received)) {
                errors.add(ValidationError.of(
                        path, "must be the holding's " + receivedField + ": every share is elected"));
            }
        }

        private static boolean isWhole(BigDecimal number) {
            return number.signum() == 0 || number.stripTrailingZeros().scale() <= 0;
        }

        /**
         * One death, one residence: the deceased's on each of their holdings passing to the spouse or a spouse trust
         * the same, the spouse's on each passing to the spouse; left out of one passing to a spouse trust (s. 70(6)(b)
         * doesn't read it).
         */
        private static void residence(
                Holding holding,
                Map<PersonId, Holding> firstOfTheDeceased,
                Map<PersonId, Holding> firstToTheSpouse,
                String at,
                List<ValidationError> errors) {
            String message =
                    "one death, one residence: must be as on the deceased's first holding passing to the" + " spouse";
            var earlier = firstOfTheDeceased.putIfAbsent(holding.getHolderId(), holding);
            if (earlier != null
                    && !Objects.equals(
                            earlier.findResidentInCanadaImmediatelyBeforeDeath().orElse(true),
                            holding.findResidentInCanadaImmediatelyBeforeDeath().orElse(true))) {
                errors.add(ValidationError.of(at + "residentInCanadaImmediatelyBeforeDeath", message));
            }
            if (holding.getPassesTo() != PassesTo.SPOUSE) {
                if (holding.findSpouseResidentInCanadaImmediatelyBeforeDeath().isPresent()) {
                    errors.add(ValidationError.of(
                            at + "spouseResidentInCanadaImmediatelyBeforeDeath",
                            "must be left out: a spouse trust's rollover doesn't read the spouse's residence, s."
                                    + " 70(6)(b)"));
                }
                return;
            }
            var earlierToTheSpouse = firstToTheSpouse.putIfAbsent(holding.getHolderId(), holding);
            if (earlierToTheSpouse != null
                    && !Objects.equals(
                            earlierToTheSpouse
                                    .findSpouseResidentInCanadaImmediatelyBeforeDeath()
                                    .orElse(true),
                            holding.findSpouseResidentInCanadaImmediatelyBeforeDeath()
                                    .orElse(true))) {
                errors.add(ValidationError.of(at + "spouseResidentInCanadaImmediatelyBeforeDeath", message));
            }
        }

        /**
         * Shares deemed sold at their value (elected, or not rolling over) need it: given, or the corporation as it
         * stood immediately before the death, its class named where its wind-up gives classes.
         */
        @SuppressWarnings("ConstantValue")
        private static void valued(
                SharesAtDeathRequest request, Holding holding, String at, List<ValidationError> errors) {
            if (holding.findSharesFairMarketValue().isPresent() || !request.givesItsCorporations()) {
                return;
            }
            var stood = asStood(request, holding);
            if (stood.isEmpty()) {
                boolean atValue = !holding.rollsOver()
                        || holding.findSubsection70_5ElectedShares()
                                .filter(n -> n.signum() > 0)
                                .isPresent();
                if (atValue) {
                    errors.add(ValidationError.of(
                            at + "sharesFairMarketValue",
                            "give sharesFairMarketValue or the corporations as they stood: the shares' value at"
                                    + " death"));
                }
                return;
            }
            var classes =
                    stood.get().findWindUp().map(WindUpYear::getShareClasses).orElse(List.of());
            if (classes.isEmpty()) {
                return;
            }
            var named = holding.findShareClassId().orElse(null);
            if (named == null) {
                errors.add(ValidationError.of(
                        at + "shareClassId", "must not be null: the corporation's wind-up gives its share classes"));
            } else if (classes.stream().noneMatch(k -> named.equals(k.getId()))) {
                errors.add(ValidationError.of(
                        at + "shareClassId", "must name one of the corporation's windUp.shareClasses"));
            } else {
                listed(stood.get(), holding, named, at, errors);
            }
        }

        /**
         * The class's value is the deceased's part of it in the wind-up as it stood (their shares of the class in its
         * otherShareholders), and the elected shares' part of it is taken over the holding's shares: the wind-up must
         * list them, at the holding's number.
         */
        @SuppressWarnings("ConstantValue")
        private static void listed(
                CorporateTaxYear stood, Holding holding, ShareClassId named, String at, List<ValidationError> errors) {
            String deceased = holding.getHolderId().value();
            var listed = stood.findWindUp().map(WindUpYear::getOtherShareholders).orElse(List.of()).stream()
                    .filter(o -> o != null
                            && o.getHolderId() != null
                            && deceased.equals(o.getHolderId().value()))
                    .flatMap(o -> o.getHoldings().stream())
                    .filter(h -> h != null && named.equals(h.getShareClassId()) && h.getShares() != null)
                    .map(WindUpYear.SharesOfAClass::getShares)
                    .reduce(BigDecimal::add);
            if (listed.isEmpty()) {
                errors.add(ValidationError.of(
                        at + "shareClassId",
                        "must be a class the corporation's windUp.otherShareholders as it stood list the deceased's"
                                + " shares of"));
            } else if (holding.findShares()
                    .filter(n -> n.compareTo(listed.get()) != 0)
                    .isPresent()) {
                errors.add(ValidationError.of(
                        at + "shares",
                        "must be the deceased's shares of the class in the corporation's windUp.otherShareholders as"
                                + " it stood"));
            }
        }
    }

    /** One deceased's shares of one class of one corporation: one s. 47(1) pool. */
    @lombok.Builder
    record Pool(
            PersonId deceased,
            CorporationId corporation,
            @Nullable ShareClassId shareClass) {}
}
