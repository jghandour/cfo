package com.jagsits.financial;

import static com.jagsits.financial.RuleScopes.BASE;
import static com.jagsits.financial.RuleScopes.PLANNING;
import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaFieldAccess;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.Instruction;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.ArrayLoadInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.ConvertInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.NewMultiArrayInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.NewPrimitiveArrayInstruction;
import java.lang.classfile.instruction.NewReferenceArrayInstruction;
import java.lang.classfile.instruction.OperatorInstruction;
import java.lang.classfile.instruction.StackInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.constant.DirectMethodHandleDesc;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Guards year-end snapshotting in {@code planning}: every concrete class that implements {@code snapshot()} has a
 * matching {@code restore(...)} (or {@code fromSnapshot(...)}), every owned mutable field it holds is saved and
 * restored (or explicitly reset in {@code restore(...)} / at the start of every year), and
 * {@code DefaultYearRunner$YearSnapshot} consumes every field it captures.
 */
@Tag("rules")
class SnapshotCompletenessRulesTest {

    /**
     * Pure memoization caches keyed by immutable values (keeping entries across a restore only avoids recomputation).
     */
    private static final Set<String> NON_ROLLED_BACK_TYPES = Set.of(
            "com.github.benmanes.caffeine.cache.Cache",
            BASE + ".planning.common.RequestCache",
            PLANNING + ".corporation.projector.CorporateCaches",
            PLANNING + ".projection.HouseholdTax$ReturnsCache");

    /**
     * Fields intentionally not rolled back on a year restore:
     * <ul>
     *   <li>Monotonic cache-invalidation counters and pure memoization maps keyed by immutable inputs.</li>
     *   <li>Late-bound run-setup callbacks/flags wired once before the year loop starts.</li>
     *   <li>Cross-round state updated only between full rounds, never during {@code stepYear(...)}.</li>
     * </ul>
     */
    private static final Set<String> NON_ROLLED_BACK_FIELDS = Set.of(
            // Pure memoization maps, lazy immutable sets, and monotonic cache-busting version counter
            PLANNING + ".household.projector.FhsaRoomBook.openingCache",
            PLANNING + ".household.projector.TfsaRoomBook.limitsCache",
            PLANNING + ".investment.TradeRecord.publishedVersion",
            PLANNING + ".projection.DependantReturns.dependantIds",
            // Late-bound run-setup wiring (set once before the year loop begins)
            PLANNING + ".projection.LockstepFunding.drawnSoFar",
            PLANNING + ".projection.LockstepFunding.receivedIn",
            PLANNING + ".projection.RunningPlan.corporations",
            PLANNING + ".shareholder.FreezeRedemptionTracker.excluded",
            PLANNING + ".shareholder.FreezeRedemptionTracker.keepsTheYearBefore",
            PLANNING + ".shareholder.FreezeRedemptionTracker.netAssetsOnDay",
            PLANNING + ".shareholder.FreezeRedemptionTracker.receivedOnShares",
            // Cross-round state updated only at round end, never during stepYear(...)
            PLANNING + ".projection.trust.TrustDividendsPaid.funding",
            PLANNING + ".projection.trust.TrustDividendsPaid.paid");

    /**
     * Ephemeral cached incremental runs and per-day/per-year quote caches on {@code OpenYear} intentionally dropped by
     * {@code save()} and replayed cleanly from {@code prepared} and {@code carried}.
     */
    private static final Set<String> OPEN_YEAR_EPHEMERAL_CACHES = Set.of(
            "advanced",
            "quoteBase",
            "dayRunOn",
            "dayRun",
            "dayZeroCdaBelow",
            "dayZeroCashSurplus",
            "dayRealized",
            "dayRealizedBase",
            "yearRealized",
            "yearRealizedBase",
            "yearRealizedDay",
            "yearRealizedPublishedVersion");

    /**
     * Run-context references re-bound by {@code CorporationState.restorePrepared(...)} and lazy memoization caches
     * intentionally not stored in {@code CorporationState$Prepared$Saved}.
     */
    private static final Set<String> PREPARED_EPHEMERAL_OR_CONTEXT_FIELDS =
            Set.of("timeline", "market", "instalmentsCache", "accrualsCache");

    private static final Set<String> MUTATING_COLLECTION_METHODS = Set.of(
            "add",
            "addAll",
            "addFirst",
            "addLast",
            "put",
            "putAll",
            "putIfAbsent",
            "compute",
            "computeIfAbsent",
            "computeIfPresent",
            "merge",
            "remove",
            "removeAll",
            "removeFirst",
            "removeLast",
            "removeIf",
            "retainAll",
            "replace",
            "replaceAll",
            "clear",
            "set",
            "push",
            "pop",
            "offer",
            "poll");

    /**
     * Every concrete class in {@code planning} that declares {@code snapshot()} also declares a matching
     * {@code restore(...)} or {@code fromSnapshot(...)} taking that snapshot type (except {@code DividendElections},
     * whose snapshot is consumed by {@code settleInYear} and {@code restorePrefix}).
     */
    @Test
    void everySnapshottedClassHasMatchingRestore() {
        var classes = ImportedClasses.main();
        var violations = new TreeSet<String>();
        for (var c : classes) {
            if (!c.getPackageName().startsWith(PLANNING)
                    || c.isInterface()
                    || c.getModifiers().contains(JavaModifier.ABSTRACT)
                    || isSnapshotCarrierDto(c)) {
                continue;
            }
            var snapMethod = findSnapshotMethod(c);
            var restoreMethod = findRestoreMethod(c);
            if (snapMethod != null && restoreMethod == null) {
                if (c.getName().equals(PLANNING + ".projection.DividendElections")) {
                    continue;
                }
                violations.add(c.getName() + " declares snapshot() without restore(...) or fromSnapshot(...)");
            } else if (snapMethod == null && restoreMethod != null) {
                if (!restoreMethod.getRawParameterTypes().getFirst().equals(c)) {
                    violations.add(c.getName() + " declares restore(...) without snapshot()");
                }
            } else if (snapMethod != null && restoreMethod != null) {
                var snapType = snapMethod.getRawReturnType();
                var restoreParam = restoreMethod.getRawParameterTypes().getFirst();
                if (!snapType.isAssignableTo(restoreParam.reflect()) && !restoreParam.equals(snapType)) {
                    violations.add(c.getName()
                            + ": snapshot() returns "
                            + snapType.getSimpleName()
                            + " but "
                            + restoreMethod.getName()
                            + "() takes "
                            + restoreParam.getSimpleName());
                }
            }
        }
        assertThat(violations)
                .as("planning classes with mismatched snapshot()/restore(...) methods")
                .isEmpty();
    }

    /**
     * Every owned mutable field (non-final field written outside init/restore, or owned mutable collection/map
     * constructed in {@code <init>} and mutated outside init/restore) on a concrete snapshotted class in
     * {@code planning} is either saved in {@code snapshot()} and restored in {@code restore(...)}, explicitly reset in
     * {@code restore(...)}, or reset at the start of every year in {@code beginYear(...)}.
     */
    @Test
    void everyMutableFieldInSnapshottedClassesIsSavedAndRestored() {
        var classes = ImportedClasses.main();
        var snapshottedClasses = new HashSet<JavaClass>();
        for (var c : classes) {
            if (c.getPackageName().startsWith(PLANNING)
                    && !c.isInterface()
                    && !c.getModifiers().contains(JavaModifier.ABSTRACT)
                    && !isSnapshotCarrierDto(c)
                    && findSnapshotMethod(c) != null
                    && findRestoreMethod(c) != null) {
                snapshottedClasses.add(c);
            }
        }
        assertThat(snapshottedClasses).as("snapshotted classes in planning").hasSizeGreaterThanOrEqualTo(20);

        var violations = new TreeSet<String>();
        for (var c : snapshottedClasses) {
            var snapMethod = findSnapshotMethod(c);
            var restoreMethod = findRestoreMethod(c);
            if (snapMethod == null || restoreMethod == null) {
                continue;
            }

            var readInSnapshot = accessedFieldsIn(c, snapMethod, JavaFieldAccess.AccessType.GET);
            var accessedInRestore = accessedFieldsIn(c, restoreMethod, null);
            var writtenOutsideInit = fieldsWrittenOutsideInitAndRestore(c, restoreMethod);
            var ownedConstructedCollections = fieldsConstructedInInit(c);
            var mutatedCollections = collectionFieldsMutatedOutsideInitAndRestore(c, restoreMethod);
            var resetInBeginYear = fieldsResetAtStartOfYear(c);

            for (var field : c.getFields()) {
                if (field.getModifiers().contains(JavaModifier.STATIC)
                        || field.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                    continue;
                }
                if (NON_ROLLED_BACK_TYPES.contains(field.getRawType().getName())
                        || NON_ROLLED_BACK_FIELDS.contains(c.getName() + "." + field.getName())) {
                    continue;
                }
                boolean isNonFinalMutated = !field.getModifiers().contains(JavaModifier.FINAL)
                        && writtenOutsideInit.contains(field.getName());
                boolean isOwnedMutatedCollection = ownedConstructedCollections.contains(field.getName())
                        && mutatedCollections.contains(field.getName())
                        && (field.getRawType().isAssignableTo(Collection.class)
                                || field.getRawType().isAssignableTo(Map.class));
                if (!isNonFinalMutated && !isOwnedMutatedCollection) {
                    continue;
                }
                if (resetInBeginYear.contains(field.getName())) {
                    continue;
                }
                if (!accessedInRestore.contains(field.getName())) {
                    violations.add(c.getName()
                            + "."
                            + field.getName()
                            + " is mutable but not accessed in "
                            + restoreMethod.getName()
                            + "()");
                } else if (!readInSnapshot.contains(field.getName())
                        && !isResetInMethod(c, restoreMethod.getName(), field.getName())) {
                    violations.add(c.getName() + "." + field.getName() + " is mutable but not read in snapshot()");
                }
            }
        }
        assertThat(violations)
                .as("mutable fields missing from snapshot()/restore(...)")
                .isEmpty();

        var stale = new TreeSet<String>();
        for (var entry : NON_ROLLED_BACK_FIELDS) {
            int dot = entry.lastIndexOf('.');
            var className = entry.substring(0, dot);
            var fieldName = entry.substring(dot + 1);
            if (!classes.contain(className)
                    || classes.get(className).tryGetField(fieldName).isEmpty()) {
                stale.add(entry);
            }
        }
        assertThat(stale).as("stale NON_ROLLED_BACK_FIELDS entries").isEmpty();
    }

    /**
     * Every field of {@code DefaultYearRunner$YearSnapshot} is read when restoring a snapshot (or by
     * {@code DefaultYearRunner} directly for {@code elections} and {@code afterPlan}).
     */
    @Test
    void everyYearSnapshotFieldIsConsumedOnRestore() {
        var classes = ImportedClasses.main();
        var runner = classes.get(PLANNING + ".projection.DefaultYearRunner");
        var yearSnapshot = classes.get(PLANNING + ".projection.DefaultYearRunner$YearSnapshot");

        var readByRunner = new HashSet<String>();
        for (var owner : classes) {
            if (!owner.equals(runner) && !owner.getName().startsWith(runner.getName() + "$")) {
                continue;
            }
            if (owner.equals(yearSnapshot)) {
                continue;
            }
            for (var method : owner.getMethods()) {
                if (method.getName().equals("captureSnapshot")) {
                    continue;
                }
                for (var access : method.getFieldAccesses()) {
                    if (access.getTargetOwner().equals(yearSnapshot)
                            && access.getAccessType() == JavaFieldAccess.AccessType.GET) {
                        readByRunner.add(access.getName());
                    }
                }
            }
        }

        var unread = new TreeSet<String>();
        for (var field : yearSnapshot.getFields()) {
            if (field.getModifiers().contains(JavaModifier.STATIC)
                    || field.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                continue;
            }
            if (!readByRunner.contains(field.getName())) {
                unread.add("YearSnapshot." + field.getName());
            }
        }
        assertThat(unread)
                .as("DefaultYearRunner$YearSnapshot fields never read on restore")
                .isEmpty();
    }

    /**
     * Every field of {@code DividendElections$ElectionsSnapshot} is read by {@code DividendElections} outside
     * {@code snapshot()}/{@code prefixSnapshot()} (e.g. {@code settleInYear} / {@code restorePrefix}).
     */
    @Test
    void everyDividendElectionsSnapshotFieldIsConsumed() {
        var classes = ImportedClasses.main();
        var elections = classes.get(PLANNING + ".projection.DividendElections");
        var snap = classes.get(PLANNING + ".projection.DividendElections$ElectionsSnapshot");
        var readFields = new HashSet<String>();
        for (var method : elections.getMethods()) {
            var name = method.getName();
            if (name.equals("snapshot") || name.equals("prefixSnapshot")) {
                continue;
            }
            for (var access : method.getFieldAccesses()) {
                if (access.getTargetOwner().equals(snap) && access.getAccessType() == JavaFieldAccess.AccessType.GET) {
                    readFields.add(access.getName());
                }
            }
            for (var call : method.getMethodCallsFromSelf()) {
                if (call.getTargetOwner().equals(snap)) {
                    readFields.add(call.getName());
                }
            }
        }
        var unread = new TreeSet<String>();
        for (var field : snap.getFields()) {
            if (field.getModifiers().contains(JavaModifier.STATIC)
                    || field.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                continue;
            }
            if (!readFields.contains(field.getName())) {
                unread.add("ElectionsSnapshot." + field.getName());
            }
        }
        assertThat(unread)
                .as("DividendElections$ElectionsSnapshot fields never read on restore/settle")
                .isEmpty();
    }

    /**
     * {@code OpenYear} and {@code CorporationState$Prepared} use {@code save()}/{@code fromSaved(...)} and
     * {@code save()}/{@code restorePrepared(...)} across calendar-year boundaries: every non-ephemeral field is saved
     * and restored, and every field of their {@code Saved} carriers is consumed on restore.
     */
    @Test
    void openYearAndPreparedSaveAndRestoreAreComplete() {
        var classes = ImportedClasses.main();
        var openYear = classes.get(PLANNING + ".corporation.projector.OpenYear");
        var openYearSaved = classes.get(PLANNING + ".corporation.projector.OpenYear$Saved");
        var openYearSave = openYear.getMethod("save");
        var openYearFromSaved = openYear.getMethods().stream()
                .filter(m -> m.getOwner().equals(openYear) && m.getName().equals("fromSaved"))
                .findFirst()
                .orElseThrow();

        var corpState = classes.get(PLANNING + ".corporation.projector.CorporationState");
        var prepared = classes.get(PLANNING + ".corporation.projector.CorporationState$Prepared");
        var preparedSaved = classes.get(PLANNING + ".corporation.projector.CorporationState$Prepared$Saved");
        var preparedSave = prepared.getMethod("save");
        var restorePrepared = corpState.getMethods().stream()
                .filter(m -> m.getOwner().equals(corpState) && m.getName().equals("restorePrepared"))
                .findFirst()
                .orElseThrow();

        var violations = new TreeSet<String>();
        checkSaveRestoreCompleteness(
                openYear, openYearSaved, openYearSave, openYearFromSaved, OPEN_YEAR_EPHEMERAL_CACHES, violations);
        checkSaveRestoreCompleteness(
                prepared,
                preparedSaved,
                preparedSave,
                restorePrepared,
                PREPARED_EPHEMERAL_OR_CONTEXT_FIELDS,
                violations);
        assertThat(violations)
                .as("OpenYear / CorporationState.Prepared save/restore completeness violations")
                .isEmpty();
    }

    private static void checkSaveRestoreCompleteness(
            JavaClass owner,
            JavaClass savedCarrier,
            JavaMethod saveMethod,
            JavaMethod restoreMethod,
            Set<String> excludedFields,
            Set<String> violations) {
        var readInSave = accessedFieldsIn(owner, saveMethod, JavaFieldAccess.AccessType.GET);
        var setInRestore = accessedFieldsIn(owner, restoreMethod, JavaFieldAccess.AccessType.SET);

        for (var field : owner.getFields()) {
            if (field.getModifiers().contains(JavaModifier.STATIC)
                    || field.getModifiers().contains(JavaModifier.SYNTHETIC)
                    || excludedFields.contains(field.getName())) {
                continue;
            }
            if (!readInSave.contains(field.getName())) {
                violations.add(owner.getSimpleName() + "." + field.getName() + " is not read in save()");
            }
            if (!setInRestore.contains(field.getName())) {
                violations.add(owner.getSimpleName()
                        + "."
                        + field.getName()
                        + " is not restored in "
                        + restoreMethod.getName()
                        + "()");
            }
        }
        for (var excluded : excludedFields) {
            if (owner.tryGetField(excluded).isEmpty()) {
                violations.add("stale excluded field " + owner.getSimpleName() + "." + excluded);
            }
        }

        var readFromSaved = new HashSet<String>();
        for (var access : restoreMethod.getFieldAccesses()) {
            if (access.getTargetOwner().equals(savedCarrier)
                    && access.getAccessType() == JavaFieldAccess.AccessType.GET) {
                readFromSaved.add(access.getName());
            }
        }
        for (var field : savedCarrier.getFields()) {
            if (field.getModifiers().contains(JavaModifier.STATIC)
                    || field.getModifiers().contains(JavaModifier.SYNTHETIC)) {
                continue;
            }
            if (!readFromSaved.contains(field.getName())) {
                violations.add(savedCarrier.getSimpleName()
                        + "."
                        + field.getName()
                        + " is never read in "
                        + restoreMethod.getName()
                        + "()");
            }
        }
    }

    /** Immutable record carrier DTO whose {@code snapshot()} method is simply the getter for a {@code snapshot} field. */
    private static boolean isSnapshotCarrierDto(JavaClass c) {
        return c.isRecord() && c.tryGetField("snapshot").isPresent();
    }

    private static @Nullable JavaMethod findSnapshotMethod(JavaClass c) {
        return c.getMethods().stream()
                .filter(m -> m.getOwner().equals(c)
                        && m.getName().equals("snapshot")
                        && m.getRawParameterTypes().isEmpty()
                        && m.getRawReturnType().getSimpleName().endsWith("Snapshot"))
                .findFirst()
                .orElse(null);
    }

    private static @Nullable JavaMethod findRestoreMethod(JavaClass c) {
        return c.getMethods().stream()
                .filter(m -> m.getOwner().equals(c)
                        && ((m.getName().equals("restore")
                                        && !m.getRawParameterTypes().isEmpty())
                                || (m.getName().equals("fromSnapshot")
                                        && m.getRawParameterTypes().size() == 1)))
                .findFirst()
                .orElse(null);
    }

    /**
     * Fields of {@code owner} accessed directly by {@code entry}, by synthetic lambdas generated inside it, or
     * transitively by helper methods/constructors in the same top-level class.
     */
    private static Set<String> accessedFieldsIn(
            JavaClass owner, JavaMethod entry, JavaFieldAccess.@Nullable AccessType requiredType) {
        var topLevel = topLevelName(owner);
        var queue = new ArrayDeque<JavaCodeUnit>();
        var visited = new HashSet<JavaCodeUnit>();
        var fields = new HashSet<String>();
        queue.add(entry);
        visited.add(entry);
        String lambdaPrefix = "lambda$" + entry.getName() + "$";
        for (var m : owner.getMethods()) {
            if (m.getOwner().equals(owner) && m.getName().startsWith(lambdaPrefix) && visited.add(m)) {
                queue.add(m);
            }
        }
        while (!queue.isEmpty()) {
            var unit = queue.removeFirst();
            for (var access : unit.getFieldAccesses()) {
                if (access.getTargetOwner().equals(owner)
                        && (requiredType == null || access.getAccessType() == requiredType)) {
                    fields.add(access.getName());
                }
            }
            for (var call : unit.getMethodCallsFromSelf()) {
                var targetOwner = call.getTargetOwner();
                if (!topLevelName(targetOwner).equals(topLevel)) {
                    continue;
                }
                call.getTarget().resolveMember().ifPresent(resolved -> {
                    if (visited.add(resolved)) {
                        queue.add(resolved);
                    }
                    String nestedLambdaPrefix = "lambda$" + resolved.getName() + "$";
                    for (var m : resolved.getOwner().getMethods()) {
                        if (m.getOwner().equals(resolved.getOwner())
                                && m.getName().startsWith(nestedLambdaPrefix)
                                && visited.add(m)) {
                            queue.add(m);
                        }
                    }
                });
            }
            for (var ctorCall : unit.getConstructorCallsFromSelf()) {
                if (ctorCall.getTargetOwner().equals(owner)) {
                    ctorCall.getTarget().resolveMember().ifPresent(resolved -> {
                        if (visited.add(resolved)) {
                            queue.add(resolved);
                        }
                    });
                }
            }
        }
        return fields;
    }

    private static Set<String> fieldsWrittenOutsideInitAndRestore(JavaClass owner, JavaMethod restoreMethod) {
        var written = new HashSet<String>();
        for (var unit : owner.getCodeUnits()) {
            if (unit.isConstructor() || isInitOrRestoreMethod(unit.getName(), restoreMethod.getName())) {
                continue;
            }
            for (var access : unit.getFieldAccesses()) {
                if (access.getTargetOwner().equals(owner) && access.getAccessType() == JavaFieldAccess.AccessType.SET) {
                    written.add(access.getName());
                }
            }
        }
        return written;
    }

    /**
     * Fields initialized in {@code <init>} from a freshly constructed {@code java.util.*} collection/map (rather than
     * borrowed from a constructor parameter or getter on an injected config object).
     */
    private static Set<String> fieldsConstructedInInit(JavaClass owner) {
        var model = parseClassFile(owner);
        if (model == null) {
            return Set.of();
        }
        var constructed = new HashSet<String>();
        var ownerInternal = owner.getName().replace('.', '/');
        for (var method : model.methods()) {
            if (!method.methodName().equalsString("<init>")) {
                continue;
            }
            var codeOpt = method.code();
            if (codeOpt.isEmpty()) {
                continue;
            }
            var insns = codeOpt.get().elementList().stream()
                    .filter(Instruction.class::isInstance)
                    .map(Instruction.class::cast)
                    .toList();
            for (int i = 1; i < insns.size(); i++) {
                if (!(insns.get(i) instanceof FieldInstruction fi)
                        || fi.opcode() != Opcode.PUTFIELD
                        || !fi.owner().asInternalName().equals(ownerInternal)) {
                    continue;
                }
                // Walk back a short window before PUTFIELD for NEW java/util/... + INVOKESPECIAL <init>.
                if (insns.get(i - 1) instanceof InvokeInstruction inv
                        && inv.name().stringValue().equals("<init>")
                        && inv.owner().asInternalName().startsWith("java/util/")) {
                    for (int j = Math.max(0, i - 6); j < i - 1; j++) {
                        if (insns.get(j) instanceof NewObjectInstruction noi
                                && noi.className()
                                        .asInternalName()
                                        .equals(inv.owner().asInternalName())) {
                            constructed.add(fi.name().stringValue());
                            break;
                        }
                    }
                }
            }
        }
        return constructed;
    }

    /**
     * Collection/Map fields of {@code owner} that are mutated by a method of {@code owner} (including synthetic
     * {@code lambda$...} methods and method references) outside constructors and {@code restore(...)}.
     */
    private static Set<String> collectionFieldsMutatedOutsideInitAndRestore(JavaClass owner, JavaMethod restoreMethod) {
        var model = parseClassFile(owner);
        if (model == null) {
            return Set.of();
        }
        var ownerInternal = owner.getName().replace('.', '/');
        var methodsByName = new HashMap<String, MethodModel>();
        for (var method : model.methods()) {
            methodsByName.put(method.methodName().stringValue(), method);
        }
        var mutated = new HashSet<String>();
        for (var method : model.methods()) {
            var name = method.methodName().stringValue();
            if (isInitOrRestoreMethod(name, restoreMethod.getName())) {
                continue;
            }
            var codeOpt = method.code();
            if (codeOpt.isEmpty()) {
                continue;
            }
            var insns = codeOpt.get().elementList().stream()
                    .filter(Instruction.class::isInstance)
                    .map(Instruction.class::cast)
                    .toList();
            for (int i = 0; i < insns.size(); i++) {
                if (!(insns.get(i) instanceof FieldInstruction fi)
                        || fi.opcode() != Opcode.GETFIELD
                        || !fi.owner().asInternalName().equals(ownerInternal)) {
                    continue;
                }
                if (fieldMutatedAfterGetField(insns, i, ownerInternal, methodsByName)) {
                    mutated.add(fi.name().stringValue());
                }
            }
        }
        return mutated;
    }

    private static boolean isInitOrRestoreMethod(String methodName, String restoreName) {
        return methodName.equals("<init>")
                || methodName.startsWith("lambda$new$")
                || methodName.contains("$new$")
                || methodName.equals(restoreName)
                || methodName.startsWith("lambda$" + restoreName + "$")
                || methodName.contains("$" + restoreName + "$");
    }

    /**
     * Tracks the number of operand-stack slots sitting above the {@code GETFIELD} result at {@code getFieldIndex} (as
     * well as local-variable aliases when the field is stored via {@code ASTORE}) so mutating calls on that exact
     * receiver (including via {@code INVOKEDYNAMIC} method references or capturing lambdas) are detected even when
     * argument evaluation invokes helper methods, constructs objects, or uses 2-slot {@code long}/{@code double}
     * values.
     */
    private static boolean fieldMutatedAfterGetField(
            java.util.List<Instruction> insns,
            int getFieldIndex,
            String ownerInternal,
            Map<String, MethodModel> methodsByName) {
        int above = 0;
        for (int j = getFieldIndex + 1; j < insns.size(); j++) {
            var next = insns.get(j);
            if (next instanceof StoreInstruction store
                    && above == 0
                    && store.typeKind().slotSize() == 1) {
                return localSlotMutated(insns, j + 1, store.slot(), ownerInternal, methodsByName);
            }
            if (next instanceof InvokeInstruction inv) {
                int paramSlots = parameterSlotCount(inv.typeSymbol());
                boolean isStatic = inv.opcode() == Opcode.INVOKESTATIC;
                int consumed = paramSlots + (isStatic ? 0 : 1);
                if (above < consumed) {
                    return !isStatic
                            && above == paramSlots
                            && inv.owner().asInternalName().startsWith("java/util/")
                            && MUTATING_COLLECTION_METHODS.contains(inv.name().stringValue());
                }
                int pushed = returnSlotCount(inv.typeSymbol());
                above = above - consumed + pushed;
            } else if (next instanceof InvokeDynamicInstruction indy) {
                int paramSlots = parameterSlotCount(indy.typeSymbol());
                if (above < paramSlots) {
                    return indyMutatesCapturedCollection(indy, ownerInternal, methodsByName);
                }
                above = above - paramSlots + returnSlotCount(indy.typeSymbol());
            } else {
                above = stackDelta(next, above);
                if (above < 0) {
                    return false;
                }
            }
        }
        return false;
    }

    private static boolean localSlotMutated(
            java.util.List<Instruction> insns,
            int fromIndex,
            int slot,
            String ownerInternal,
            Map<String, MethodModel> methodsByName) {
        for (int k = fromIndex; k < insns.size(); k++) {
            var insn = insns.get(k);
            if (insn instanceof StoreInstruction store && store.slot() == slot) {
                return false;
            }
            if (insn instanceof LoadInstruction load
                    && load.slot() == slot
                    && fieldMutatedAfterGetField(insns, k, ownerInternal, methodsByName)) {
                return true;
            }
        }
        return false;
    }

    private static int parameterSlotCount(java.lang.constant.MethodTypeDesc type) {
        int slots = 0;
        for (int i = 0; i < type.parameterCount(); i++) {
            String desc = type.parameterType(i).descriptorString();
            slots += (desc.equals("J") || desc.equals("D")) ? 2 : 1;
        }
        return slots;
    }

    private static int returnSlotCount(java.lang.constant.MethodTypeDesc type) {
        String desc = type.returnType().descriptorString();
        if (desc.equals("V")) {
            return 0;
        }
        return (desc.equals("J") || desc.equals("D")) ? 2 : 1;
    }

    private static int fieldSlotCount(String descriptor) {
        return (descriptor.equals("J") || descriptor.equals("D")) ? 2 : 1;
    }

    private static boolean indyMutatesCapturedCollection(
            InvokeDynamicInstruction indy, String ownerInternal, Map<String, MethodModel> methodsByName) {
        String ownerDesc = "L" + ownerInternal + ";";
        for (var arg : indy.bootstrapArgs()) {
            if (!(arg instanceof DirectMethodHandleDesc mh)) {
                continue;
            }
            var targetOwnerDesc = mh.owner().descriptorString();
            var targetName = mh.methodName();
            if (targetOwnerDesc.startsWith("Ljava/util/") && MUTATING_COLLECTION_METHODS.contains(targetName)) {
                return true;
            }
            if (targetOwnerDesc.equals(ownerDesc) && targetName.startsWith("lambda$")) {
                var lambdaMethod = methodsByName.get(targetName);
                if (lambdaMethod != null && methodMutatesAnyCollection(lambdaMethod)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean methodMutatesAnyCollection(MethodModel method) {
        var codeOpt = method.code();
        if (codeOpt.isEmpty()) {
            return false;
        }
        for (var element : codeOpt.get().elementList()) {
            if (element instanceof InvokeInstruction inv
                    && inv.owner().asInternalName().startsWith("java/util/")
                    && MUTATING_COLLECTION_METHODS.contains(inv.name().stringValue())) {
                return true;
            }
        }
        return false;
    }

    /** Returns updated {@code above} slot-count, or {@code -1} if control flow / receiver consumption ends the walk. */
    private static int stackDelta(Instruction insn, int above) {
        return switch (insn) {
            case LoadInstruction l -> above + l.typeKind().slotSize();
            case ConstantInstruction c -> above + c.typeKind().slotSize();
            case NewObjectInstruction _ -> above + 1;
            case NewPrimitiveArrayInstruction _, NewReferenceArrayInstruction _ -> above == 0 ? -1 : above;
            case ConvertInstruction c -> {
                int from = c.fromType().slotSize();
                yield above < from ? -1 : above - from + c.toType().slotSize();
            }
            case NewMultiArrayInstruction m -> above < m.dimensions() ? -1 : above - m.dimensions() + 1;
            case TypeCheckInstruction tc -> tc.opcode() == Opcode.CHECKCAST ? above : (above == 0 ? -1 : above);
            case ArrayLoadInstruction a ->
                above < 2 ? -1 : above - 2 + a.typeKind().slotSize();
            case OperatorInstruction op -> {
                int w = op.typeKind().slotSize();
                yield switch (op.opcode()) {
                    case INEG, LNEG, FNEG, DNEG -> above < w ? -1 : above;
                    case ARRAYLENGTH -> above == 0 ? -1 : above;
                    case LSHL, LSHR, LUSHR -> above < 3 ? -1 : above - 1;
                    case LCMP, DCMPL, DCMPG -> above < 4 ? -1 : above - 3;
                    case FCMPL, FCMPG -> above < 2 ? -1 : above - 1;
                    default -> above < 2 * w ? -1 : above - w;
                };
            }
            case StackInstruction s ->
                switch (s.opcode()) {
                    case DUP -> above == 0 ? -1 : above + 1;
                    case DUP2 -> above < 2 ? -1 : above + 2;
                    case POP -> above == 0 ? -1 : above - 1;
                    case POP2 -> above < 2 ? -1 : above - 2;
                    default -> -1;
                };
            case FieldInstruction f -> {
                int w = fieldSlotCount(f.typeSymbol().descriptorString());
                yield switch (f.opcode()) {
                    case GETSTATIC -> above + w;
                    case GETFIELD -> above == 0 ? -1 : above - 1 + w;
                    case PUTSTATIC -> above < w ? -1 : above - w;
                    case PUTFIELD -> above < w + 1 ? -1 : above - (w + 1);
                    default -> -1;
                };
            }
            case StoreInstruction s -> {
                int w = s.typeKind().slotSize();
                yield above < w ? -1 : above - w;
            }
            default -> -1;
        };
    }

    /**
     * In-year transient fields that are unconditionally overwritten or cleared inside {@code beginYear(...)} /
     * {@code startYear(...)} on {@code owner} or its enclosing class.
     */
    private static Set<String> fieldsResetAtStartOfYear(JavaClass owner) {
        var reset = new HashSet<String>();
        var scopes = new java.util.ArrayList<JavaClass>();
        scopes.add(owner);
        owner.getEnclosingClass().ifPresent(scopes::add);
        for (var scope : scopes) {
            for (var m : scope.getMethods()) {
                if (!m.getOwner().equals(scope)) {
                    continue;
                }
                var name = m.getName();
                if (!name.equals("beginYear") && !name.equals("startYear")) {
                    continue;
                }
                for (var access : m.getFieldAccesses()) {
                    if (access.getTargetOwner().equals(owner)) {
                        if (access.getAccessType() == JavaFieldAccess.AccessType.SET
                                || isResetInMethod(scope, name, access.getName())) {
                            reset.add(access.getName());
                        }
                    }
                }
            }
        }
        return reset;
    }

    /**
     * Transient state explicitly reset in {@code methodName} via {@code field.clear()} or {@code field = null/0/false}.
     */
    private static boolean isResetInMethod(JavaClass owner, String methodName, String fieldName) {
        var model = parseClassFile(owner);
        if (model == null) {
            return false;
        }
        var ownerInternal = owner.getName().replace('.', '/');
        for (var method : model.methods()) {
            if (!method.methodName().equalsString(methodName)) {
                continue;
            }
            var codeOpt = method.code();
            if (codeOpt.isEmpty()) {
                continue;
            }
            var insns = codeOpt.get().elementList().stream()
                    .filter(Instruction.class::isInstance)
                    .map(Instruction.class::cast)
                    .toList();
            for (int i = 0; i < insns.size(); i++) {
                if (!(insns.get(i) instanceof FieldInstruction fi)
                        || !fi.owner().asInternalName().equals(ownerInternal)
                        || !fi.name().stringValue().equals(fieldName)) {
                    continue;
                }
                if (fi.opcode() == Opcode.GETFIELD
                        && i + 1 < insns.size()
                        && insns.get(i + 1) instanceof InvokeInstruction inv
                        && inv.name().stringValue().equals("clear")) {
                    return true;
                }
                if (fi.opcode() == Opcode.PUTFIELD && i >= 1) {
                    var prev = insns.get(i - 1).opcode();
                    if (prev == Opcode.ACONST_NULL || prev == Opcode.ICONST_0 || prev == Opcode.LCONST_0) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static java.lang.classfile.@Nullable ClassModel parseClassFile(JavaClass owner) {
        var resource = owner.getName().replace('.', '/') + ".class";
        try (var stream = owner.reflect().getClassLoader().getResourceAsStream(resource)) {
            if (stream == null) {
                return null;
            }
            return ClassFile.of().parse(stream.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String topLevelName(JavaClass c) {
        var name = c.getName();
        int dollar = name.indexOf('$');
        return dollar >= 0 ? name.substring(0, dollar) : name;
    }
}
