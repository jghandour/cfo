# Code

How the code is written: the rules every Java change follows, main code and tests. AGENTS.md points here; these rules
bind as its do. The package rules are in docs/architecture.md, the pages' in docs/ui.md, the tests' in docs/testing.md.

`ConventionRulesTest` (ArchUnit) enforces what the build can of the rules below.

## General

- Refactor and reuse what exists before creating a new module, type or file.
- No TODO comments or placeholder code unless asked for.
- Small, modular, pure functions, strongly typed, with errors handled explicitly.
- Less code of our own over a few percent of speed: look for waste (work repeated, objects rebuilt) before hand-written
  performance code, and remove performance code whose measured gain is within noise.

## Spring

- No component scanning. The application class uses `@SpringBootConfiguration` + `@EnableAutoConfiguration` and only
  `@Import`s configuration classes.
- Each package that has beans gets a public `@Configuration(proxyBeanMethods = false)` class named `*BeanConfig` (e.g.
  `BudgetBeanConfig`) that creates them with `@Bean` methods.
- Configs form a hierarchy: `CfoApplication` `@Import`s only the top-level configs, and each config `@Import`s the
  configs it depends on.
- Every bean with logic is a public interface plus a package-private `Default*` implementation (`BudgetProjector` →
  `DefaultBudgetProjector`), even when only its own package uses it today. A calculator with elections has a pure
  `Default*` and an `Electing*` over it (docs/architecture.md, `corporate`). Web components (controllers, exception
  handlers) are package-private classes with no interface.
- Nothing is public that only its own package uses (types and members alike), except what a framework reaches by
  reflection: bean interfaces and the types their methods return (a JDK proxy of the bean, `ProjectionCountsTest`'s,
  fails on one it can't reach), getters Jackson reads, nested result types `FormAmounts` reads, and the constraint
  validators `META-INF/services` loads. A member only `FormAmounts` reads (by its form line) is `unused` to the
  compiler; its suppression takes no comment.
- No `@Service`/`@Component`/`@Autowired`; use constructor injection via the `@Bean` method's parameters.
- A constructor that only assigns its parameters to fields, in a bean or any other class, is Lombok's
  `@RequiredArgsConstructor` (`access` when it differs from the class's): its parameters are the final fields in
  declaration order, so a reordered field reorders every caller's arguments (same-typed ones swap silently). A
  constructor that computes anything stays written out.
- Calculation code has no Spring dependencies but Spring's concurrency utilities (`core.task`'s `AsyncTaskExecutor`,
  `util.function`'s `SingletonSupplier`), used instead of hand-written ones, and every cache is Caffeine's but
  `RequestCache` (docs/architecture.md, Caches); only `*BeanConfig` classes and web classes touch the rest of Spring.
- A cache's field says it is one, so a search finds every cache and none is mistaken for state: `cache` (`CACHE` when
  static), or at least ending in it, what it holds first (`marginalRatesCache`, `COMPOUNDED_CACHE`), as a class with
  more than one needs. That holds for each of the three kinds (docs/architecture.md, Caches), the third a plain map
  (`eventsCache`, `chosenCache`); a map that accumulates (totals, a year's flows) is state, named for what it holds.
  `ConventionRulesTest` checks the names of the first two kinds; the third's are kept by hand.

## Value classes

- Names use CRA's term where CRA (or the statute) has one (`TFSA_DOLLAR_LIMIT`, `TFSA_ROOM`; the OAS recovery threshold,
  not "clawback"), so they read as the notice of assessment and My Account do; where CRA's term would collide with
  another, the clearer name, with CRA's term in the page's label. A concept CRA has no term for (a plan's own rule,
  `BALANCE`) gets a plain name, not a CRA-sounding one.
- One type per concept: before adding a type, look for one that models the same thing, or a core of it to hold. The
  pairs that stay two are in docs/architecture.md, with why.
- A value an interface returns or takes (a result, a request), used only by it and its callers in at most two packages,
  is nested in the interface (`GisCalculator.GisResponse`, `YearStep.YearContext`); its implementations see it without
  an import. It moves to the top level when it spreads further, to `common` when other verticals share it. Mutable state
  (ledgers, books) and reference-file classes stay top-level.
- What's read from JSON (requests, reference files) is a Lombok class, `@Value @With @Builder(toBuilder = true)` and
  built with the builder (a request also `@Jacksonized`, no `@Singular`: collection and map defaults use
  `@Builder.Default` with `List.of()`/`Set.of()`/`Map.of()`; `DefaultReferenceData` freezes every reference file's
  collections and maps on load): hierarchies share fields, normalization fills fields in place behind `findX()`/`getX()`
  (`@Getter(AccessLevel.NONE)`), and defaults are `@Builder.Default`. No other class uses Lombok `@Value`, `@With`, or
  `@Builder`/`@SuperBuilder` (`ConventionRulesTest` checks it: every non-JSON value type is a record). What's built
  complete inside the engine is a record: flows, results, value types, response rows, internal keys. Every record has
  Lombok's `@Builder(toBuilder = true)` (Lombok for builders and copies, not RecordBuilder) and is built through it,
  components by name, not with its canonical constructor; a static factory that names a meaning (`Warning.of`,
  `Normalized.of`, a `NONE` constant) is built with the builder too. Compact constructors check required components
  (`Objects.requireNonNull`) and copy collections (`List.copyOf`, `Set.copyOf`; a map keeps its order, `Maps.copyOf` /
  `Maps.copyOfSorted`, `Maps.copyOfIdentity` for identity-keyed maps); the builder runs them, and `ConventionRulesTest`
  checks every record (an internal record component that intentionally skips copying—shared mutable state or a transient
  read-once parameter record—marks why with `@SharedMutable`). Build a record complete, not then filled with `with`; a
  component only a later step can work out (a second run, the group's totals) goes unchecked, with a comment naming the
  step. Defaults are a `builder()` that presets them. A component that needs explaining (a source, a unit, when it's
  empty) gets a `@param` line in the record's Javadoc; one its name already explains gets none, and a record whose
  components all explain themselves has no `@param` lines.
- A copy changes what differs through `toBuilder()` or `@With` (on a record too), never a constructor or builder that
  repeats every field. A polymorphic base declares `public abstract XBuilder<?, ?> toBuilder();`, which each kind's
  `@SuperBuilder(toBuilder = true)` fills in, so any kind copies without a switch (`Account`, `Income`,
  `LifeInsurancePolicy`).
- Variants are a sealed interface with record implementations, switched on exhaustively with pattern matching
  (`PlanDate`), not a kind enum with `isX()` checks; behaviour that differs by variant lives on the type. Avoid
  `instanceof`: a question whose answer differs by kind is a method each kind answers, or an exhaustive switch; keep it
  only where no type can own the answer (framework exceptions, unresolved input). Switches on `Investment.Type` and
  `DistributionHandling` in `planning` are exhaustive, and no package switches over another package's flow kinds (ask
  the flow instead).
- Behaviour a user chooses (how a sale is shared, a named strategy, a rule's variant) is the strategy pattern by
  default: an interface with one implementation per choice, picked once where the choice is read (an exhaustive switch
  in a factory, or the choice's own subtype), never an `if` or `switch` on the choice inside the calculation
  (`planning.investment.TradingRule`: `ByValueRule`, `GainOrderRule`, picked by each `Trading` subtype). A choice with
  attributes of its own is polymorphic (`_type`, each subtype its attributes); one without is an enum the factory maps.
- An enum of what something is is a `Type` (`Income.Type`, `IncomePayment.Type`), never a `Kind`; nested in what it
  types, unless several types share it (`common.DividendType`). A request enum that offers a type's values plus a choice
  the engine makes for it (AUTO) is a `<Type>Selector` (`DividendTypeSelector`), mapped to the type it selects; the
  engine works with the type.
- Polymorphic request types (a JSON `_type` picks the subclass, as in every polymorphic type, request, response or
  reference file, so it never clashes with a field of the type's own: `@JsonTypeInfo(use = NAME, property = "_type")` +
  `@JsonSubTypes` on the sealed base, one subclass per `_type`, each answering `getType()` from its constant,
  `@JsonIgnore`d since `_type` says it; never a field holding the discriminator) can't use `@Value`/`@Builder`: they use
  `@Getter`, `@FieldDefaults(makeFinal = true, level = PRIVATE)`, `@EqualsAndHashCode`, `@ToString`,
  `@SuperBuilder(toBuilder = true)` and `@Jacksonized` (no `@With`: a copy goes through the base's `toBuilder()`). No
  type has a default: `_type` is always written. Each subtype takes only its own fields. The errors a missing or unknown
  type or a field of another kind gives: docs/api.md, Errors and warnings.

## Nullability

- Non-null by default. Design absence out first: empty collections, zero (`Money.ZERO`, `Rate.ZERO`), sealed subtypes
  instead of fields that apply only to some variants, a sentinel where one reads naturally.
- `Optional<T>` only as a method's return value or a local variable, for what is genuinely optional, such as an end
  date; `findX(...)` returns one, and where the value must exist (after validation) a `getX(...)` delegates to
  `findX(...).orElseThrow(...)`, never `find...().orElseThrow()` inline. Never a field, record component, constructor or
  method parameter: what is genuinely absent is stored as a JSpecify `@Nullable` field (or component) and read through a
  `findX` returning `Optional` (`CorporateFlow.Dividend.findRecipient`; a Lombok field gets
  `@Getter(AccessLevel.NONE)`).
- Null only at the edges: request fields a user may leave out (the engine resolves them to defaults before calculating),
  response fields left out (an empty one mapped to null when the response is built), `@Nullable` storage behind a
  `findX`, and `@Nullable` at framework or third-party boundaries. No `requireNonNullElse(…, ZERO)` inside the engine.
- NullAway enforces it for the packages `@NullMarked` in their `package-info.java` (`OnlyNullMarked`): every main
  package (`ConventionRulesTest` fails one without it); test packages need none. Only `IdResolution`, which runs on
  unvalidated input, is `@NullUnmarked`. Request fields a user may leave out are `@Nullable`. A map lookup is never
  `get` and a dereference: `getOrDefault(key, Money.ZERO)` where an absent key means none, else a lookup that throws
  (`ledger(id)`, `person(id)`, or `common.Maps.getRequired` for a map built for the keys asked of it).

## Tests

How a test's Java is written (what the tests check: docs/testing.md):

- AssertJ through `implements WithAssertions` (no static `Assertions` imports), and JsonUnit's `assertThatJson` for JSON
  comparisons.
- A test lives in the package of what it tests: a calculator's published examples, form lines, requests, unit tests and
  reference model in its own test package (`personal.benefit.cpp`, `payroll`), so a calculator's tests never depend on
  `planning` (`TestPackageRulesTest`). What the calculators' tests share is `common.testing` (`PublishedExamples`,
  `ScenarioJson`); `app` keeps the projection's, the application's and the pages' tests. A test that starts the
  application uses `@SpringBootTest(classes = CfoApplication.class)`, the application class being the one `app` type a
  calculator's test may name.
- A test's helpers are shared, not copied. Each calculator's test package offers two classes, the only ones another
  package's tests use of it: `<Calculator>TestUtils` (`CapitalPropertyTestUtils`: the calculator and its normalizer
  wired without Spring, the builders of a request's parts, the casts its cases start from), and, where an orchestrator's
  test needs the calculator stood in for, `<Calculator>TestDouble`. A helper a second test class needs moves to the
  calculator's `TestUtils` in that commit, never a second private copy; a test class keeps only what it alone uses. What
  is the same for every calculator is `common.testing`'s: `TestUtils` (`money`, `day`), `PublishedExamples`,
  `ScenarioJson`. A case reads as its facts: the lines that differ from a cast, so its working can be checked against
  it. A class of the tests named `Test...` or `Stub...` is a test (`...Test`) or `common.testing`'s `TestUtils`: a
  helper is named for what it helps, `<Thing>TestUtils` (`ReferenceDataTestUtils`, `PlanningTestUtils`);
  `TestPackageRulesTest` checks it.
- The properties' runner (`common.specification.property`; docs/testing.md, Reference models: the comparison) reaches a
  `@Provide` method by its name (`@ForAll("cases")`): it looks `unused` to the compiler, and its suppression takes no
  comment. A parameter with no provider named is a boolean or an enum alone.

## Methods

- Code reads like a book, one clear line at a time, so it can be seen to be correct. Each method works at one level of
  abstraction: either a short list of steps, each a call named for what it works out, or the arithmetic of one step,
  never both (no simple sum beside a call to a complicated method, then another sum of the two). No method takes more
  than six parameters (excluding constructors and `@Bean` methods; use a private helper class or a record per step
  instead).
- A calculator's top method reads as the law's or the form's steps, named as they are (`contributoryPeriod`, `dropOuts`,
  `averageRatio`, `adjustment`), so it can be checked line by line against the statute; the arithmetic is in the steps
  below it.

## Comments and Javadoc

- A comment stays only if it adds value a reader can't get from the code: a rule's source (the ITA section, the CRA form
  and line, the reference file), why a choice was made, a non-obvious unit, rounding or edge case, an invariant, and in
  a reference model a reading of the law (docs/testing.md, Reference models). Never words for their own sake: no
  restating the code, the names or the stored statutes (`src/test/resources/law/`: the section cited is enough), no
  narrating what follows, no reason a doc already gives once (a suppression these rules explain, such as a reference
  file's `ClassCanBeRecord`, takes no comment). Javadoc on public calculator and API types only when it says that much.
- Javadoc only where it adds real clarity: what a reader couldn't get from the name, signature and code (a rule's
  source, a unit, an edge case, why). A Javadoc that only describes is deleted, not written, and none is written for
  completeness: not every type, method, field or `@param` gets one.
- Nothing that restates a name, a signature or the next line; no `@param`/`@return` that only names the parameter or
  result, section dividers, change history ("now", "no longer", "was") or commented-out code. A better name beats a
  comment.
- One line where one line will do; a paragraph only for a rule that needs it.
- Keep comments clean in any file you touch, tests, scripts and the pom included (`tools/comments/same-code.py` proves a
  comment-only change left the code as it was).

## Model

- Normalizing (what and why: docs/architecture.md, Normalizing in place and Validation): each vertical normalizes its
  own part with a `<Entity>Normalizer`; one that adds something returns `Normalized<T>` (the value and what was added,
  reported as warnings). What other verticals supply is a parameter, not a shared context. A field normalization fills
  has a `findX()` and a `getX()` that throws until it's filled. No controller has `@Valid`.
- All request validation is Jakarta Bean Validation; don't write hand-rolled validator classes. The one exception: a
  rule on a figure the calculation itself works from the request, which a validator would have to repeat the calculation
  to check, is refused where it's worked, an `InvalidRequestException` on the request's field, all of the rule's errors
  together (the payroll calculator's group remuneration rules are such). What the request alone decides stays a
  constraint (`@HighestDaysCoverMembers`). What a validator may read: docs/architecture.md, Validation. Field rules use
  the standard annotations. Cross-field rules are custom constraints in `validation/`: one annotation per rule, with its
  `ConstraintValidator` nested inside it, placed on the narrowest type that holds the needed data (e.g.
  `@RetiresBeforeLifeExpectancy` on `Taxpayer`, `@KnownPersonReferences` on `ProjectionRequest`). `@PlanReference` (a
  field's id naming one of the plan's) is the exception: its validator is registered in `META-INF/services`, not nested
  in its annotation, because the model can't depend on validation. An existence check inside a recursive walk (the
  events' in `KnownEventReferences`) stays in its validator.
- Report each violation on the offending field so paths read like `accounts[1].ownerId` through
  `common.validation.Violations` (`at(message, "accounts", i, "ownerId")`), a list's index after the list's name; a path
  names fields as JSON does (`accounts[1]._type`: `common.validation.JsonPropertyNames`). Bean Validation's
  `addPropertyNode("accounts").addPropertyNode("ownerId").inIterable().atIndex(i)` is the same path, its index written
  on the node after the list (a migration that keeps the builder's order gives `accounts.ownerId[1]`; an `invalid-*`
  scenario per indexed path is what catches it, and `-Dscenarios.update=true` re-records those scenarios too, so their
  diff is read before it's kept). Validators return true for nulls they depend on; `@NotNull` reports those. A validator
  runs before validation, so a required field it reads may still be null: its `ConstantValue` suppression on that check
  takes no comment.
- An amount that goes on (or comes from) a government form, slip or statement names its line:
  `@FormLine(form = Form.T1, line = "26000")` (CRA's five-digit code where there is one, else the form's own line, box
  or label), on result components and on the request fields that take one; a type two forms use lists both, and the
  component holding it says which (`@OnForm`). A line the engine doesn't hold on its own becomes a component of the
  result, written whether the page shows it or not (docs/api.md, Shaped by the government's forms), never a value
  derived for the view.
- Every amount a calculator or the projection returns says what it is (`ResultSourcesTest`): a form line (`@FormLine`),
  an official figure no form shows with the statute or regulation that defines it
  (`@Statute(act = Act.INCOME_TAX_ACT, section = "157(1)")`: a balance CRA keeps, an instalment, a benefit's rate; one
  each jurisdiction's own statute defines is `@StatuteByJurisdiction`, the statute on each jurisdiction's rules; one
  each jurisdiction's own form has a line for is `@FormLineByJurisdiction`, the `@FormLine` on each jurisdiction's
  rules, with the precision they share; one whose line or statute each value names beside it is `@NamedBy`, the
  component naming it: an election made, `elections[].election`), or the planner's own (`@Planner`: a rate of tax,
  what's left after tax, a comparison, a break-even: an output, never a request's input). A request's amount, rate or
  factor says what it is too (docs/api.md, The OpenAPI spec): its form line, else its statute, else `@Given`, a figure
  the request gives that no form or statute defines (a balance from the household's own records, an assumption, a share
  or a limit the planner chooses), which is no result's source. The projection books tax from form lines and statute
  figures, never from a planning figure. A flow's amount is money moving, the planner's; what it pays (an instalment, a
  balance, probate) is named on the row that reports the year's amount.
- Never concatenate user input into a message template; pass it as a parameter (`Violations.parameter`,
  `addMessageParameter`), enforced by `ConventionRulesTest.validatorsPassConstantTemplatesToViolations`. Nested request
  DTO fields (directly or inside a collection or map) carry `@Valid` so Bean Validation cascades into them
  (`requestDtosValidateNestedObjects`; outer requests wrapping `ProjectionRequest` omit `@Valid` on `plan` because
  `PlanNormalizer` validates it separately).
- Ids are strong types, one per kind (`common/id/`: `PersonId`, `AccountId`, `CorporationId`, `IncomeId`, ...; a
  `StringId`, itself a `StrongType`), never `String`: equal when the same kind with equal values, JSON the bare string
  (also as map keys). A reference that may name more than one kind is a sealed interface (`PartyId`: person or
  corporation; `FundingSourceId`: account or corporation; `BudgetItemId`: expense or transfer), branched on with pattern
  matching. JSON can't say which kind a bare string is, so it reads as an `UnresolvedId` until the projection's
  `IdResolution` resolves it against the plan, before validation; one left unresolved names nothing in the plan and
  validation reports it. `@NotBlank` on an id checks its string and passes a null, so a required id is also `@NotNull`.
  Composite keys inside the code are small private key classes, never concatenated strings.
- The JSON mapper is configured once, in `common.Json`: Spring's mapper gets it through `WebBeanConfig`'s customizer,
  reference data and tests use `Json.mapper()`. A type's own serialization is on the type (`Money`'s `@JsonValue`: a
  `Money` writes its cents, trailing zeros stripped). Unknown fields are rejected everywhere (requests and reference
  files). What a response leaves out, how decimals are written, errors and warnings: docs/api.md.

### Utilities

- Before writing a helper, look in Spring (`org.springframework.util`, `core.task`), commons-lang3 and
  commons-collections4 and the JDK; whether to take a library, or narrow a rule that blocks one rather than copy it, is
  the owner's call: ask.
- Where nulls remain (the edges, unconverted code), a default is the JDK's `Objects.requireNonNullElse` (or
  `requireNonNullElseGet` for one worked out only when needed), not `ObjectUtils.getIfNull`. Other null-safe checks are
  Apache commons-lang3 and commons-collections4 instead of hand-written ones: `ObjectUtils.allNull`,
  `Strings.CS.equals`/`removeStart`, `CollectionUtils.isEmpty`/`isNotEmpty`, and string handling through `StringUtils`
  (`lowerCase`, `upperCase`, `isBlank`, ...), not the JDK's `toLowerCase(Locale.ROOT)`. Avoid their deprecated forms
  (`defaultIfNull`, `StringUtils.equals`).
- Static-import the utility methods whose names read on their own: `Objects` (`requireNonNull`, `requireNonNullElse`,
  `requireNonNullElseGet`), `Collectors`, `Comparator` (`comparing`, `naturalOrder`, ...), `Collections`
  (`unmodifiableMap`, ...), `Function.identity`, `CollectionUtils`, `ObjectUtils`, `StringUtils` and `Maps.getRequired`,
  unless the class declares a method of the same name. Factories and names that need their class stay qualified:
  `List.of`, `Map.of`, `Optional.of`, `Stream.of`, `BigDecimal.valueOf`, `Money.of`, `Rate.of`, `Years.between`,
  `Math.min`, `Objects.equals`.

### Reference data

- Tax rates, thresholds and plan tables live as JSON under `src/main/resources/reference/` (see its README), never as
  constants in code. Each file cites its sources and has a `status`.
- Add a year by adding files, not code. A province is its files and its own strategies (AGENTS.md, Provinces;
  docs/architecture.md, Calculators match CRA). Values come from primary sources (CRA, OSFI, FSRA, provincial budgets),
  extracted from the source text; TaxTips.ca is a cross-check only.
- Read by the `common.reference.ReferenceData` bean. Each file is one class, a `ReferenceFile` (`status`, `sources`,
  `notes`), read strictly; other users derive from it rather than reading part of the file. Its classes are
  `@Value @Builder` without `@Jacksonized`, read through their constructor, so a field the file leaves out fails at load
  as well as one it misspells: what has no value is written out (`null` for a `@Nullable` field, `[]`, `0`).
  `DefaultReferenceData` wraps every deserialized collection and map in an unmodifiable view on load, so shared
  reference files cannot mutate. Only `*BeanConfig` classes use it: they pass the parsed tables to the calculators'
  constructors (or an `of(...)` factory), so calculation code never reads files.
- Every file is named by the table it is: a year file is found by pattern
  (`byYear(ReferenceTable.of(PERSONAL_TAX, FEDERAL), "tax/personal/{year}/federal.json", ...)`, a `ByYear`; no year is
  written in code), any other is `read` the same way (an `Undated`). A result says which tables it read, from the tables
  themselves: the calculator takes the `ByYear`'s `used(year)` for the years it read, or the `Undated`'s `used()` (a
  `TablesUsed` component, or a `tablesUsed(year)` beside a lookup that returns a plain value), and a result made from
  others adds theirs (`ConventionRulesTest.calculatorsReportAllTablesUsed` checks every calculator reports all held
  reference-data fields and table-bearing collaborators in `tablesUsed(Year)`); how a projection reports them:
  docs/architecture.md, Tables a result read. A projection year uses its own year's file, or the latest earlier one
  grown with plan inflation (a request or a plan for a year before the first is refused, docs/model/conventions.md): a
  table with indexed amounts is an `Indexable` read through `IndexedByYear`, which hands each year its table already
  indexed (its amounts before rounding × the years' factors since, rounded once by the table's rule), so calculations
  never scale amounts by a factor themselves. Files published together must have the same years
  (`ByYear.requireSameYears`), or the app won't start.

### Lookups

- `find` where absence is a normal case, `get` where the value must exist (see Nullability). On a type Jackson reads or
  writes, a `getX()` that throws is `@JsonIgnore`: otherwise it's taken for a property and throws while a response is
  written. It hides only the getter; the field or component is still read and written.

### Money and dates

- A `BigDecimal` is never made from a `double` or `float` (`new BigDecimal(double)`, `BigDecimal.valueOf(double)`): from
  a `String` or a `long`. Error Prone's `BigDecimalLiteralDouble` and `ConventionRulesTest` refuse it, tests included.
- All amounts are CAD. Amounts are `common.Money` (whole cents on a `long`), rates (returns, tax rates, inflation,
  yields, shares) `common.Rate`, factors (inflation indices, compounding, fractions of a year, index ratios, the CPP
  adjustment) `common.Factor`, all serialized as bare numbers; not JSR 354 `MonetaryAmount` (32× slower in the spike).
  What a request amount means (`startDate` dollars, annual unless beside a `frequency`): docs/api.md. A `Money` read
  from JSON on a property with `@FormLine`s is rounded half up to the line's precision as it is read
  (`FormMoneyDeserializer`, the finer of its lines'; a `@FormLineByJurisdiction` gives the precision its jurisdictions'
  lines share, each jurisdiction's `@FormLine` agreeing with it, `ProvincialRulesTest`), so the calculators receive
  amounts as the form has them written (the rule: docs/model/conventions.md, A form's precision).
- A name says its type (docs/api.md, Values), in Java too. The test of which type: amount × rate is a piece of the
  amount (tax, yields, a share), amount × factor is the amount restated (an inflation index, compounding, an index
  ratio, pro-rating, the CPP adjustment).
- What one unit is worth (a share's fair market value) is a `UnitPrice`, finer than a cent, not a `Money`: a number of
  units times it (`valueOf`) is the only way back to money, a worth over its units (`per`) the way to one.
- `Money` is whole cents, on a long: what a line writes and the books hold. Adding, subtracting, comparing, rounding to
  an increment and multiplying by a whole number keep it `Money`, exactly. `Money.of` takes an amount in whole cents and
  refuses a finer one: nothing is rounded quietly. Multiplying by a rate or factor, dividing and pro-rating give a
  `WorkingMoney`.
- A formula's working figure is a `WorkingMoney`, unrounded (`WorkingMoney.SCALE`, 10 decimals, each product and
  quotient rounded half-even back to it): a chain the law works unrounded (the T4127's A to T2 / P, an indexed amount
  "as if it were not rounded") is carried in it from `money.toWorking()`, never in `BigDecimal`, and is made money once
  by `toMoney(precision, mode)` where the law or the form rounds, in its direction (`toMoney(Precision.CENTS,
  RoundingMode.HALF_UP)` for a booked amount no line rounds otherwise). It's never on a request or response, nor written
  (its serializer throws): what a calculator takes and gives is `Money` (docs/testing.md, A calculator, complete, 8). A
  reference table's amounts before rounding are working figures too, read from its file's `unrounded` block
  (`common.reference.Unrounded`), each at the path the table names it by (`Amounts`).
- A share that is a quotient of amounts (a part over its whole, a share of a share, what a placing gives each part) is a
  `Ratio`, exact (whole numbers over whole numbers), until a line writes what it shares: `Money.times(Ratio)` rounds
  once, at the cent, half up (`WorkingMoney.times(Ratio)` once, to the working figure's scale, where it feeds another
  formula). Amounts that are each their own exact share, split at the cent together, are
  `Money.atTheCent(amounts, shares)` (the largest remainder worked exactly, docs/model/conventions.md); an exact amount
  in dollars (`Ratio.inDollars`, a sum of exact parts) is written by `Money.ofDollars`, or made a working figure by
  `WorkingMoney.ofDollars`; and a response or request shows an exact share as a `Rate` by `Rate.of(Ratio)`. A share
  worked as a `WorkingMoney` or a `Rate` is cut at each step, and an amount it gives exactly half a cent from a line's
  cent can fall under it.
- All amount arithmetic goes through `Money`, `WorkingMoney` and `Ratio`, never on its `amount()`, and an amount shared
  by others is shared by them as figures (`Money.sharedAmongByFigures`, `sharedAtTheCentByFigures`), never by weights
  built from their amounts (`ConventionRulesTest`: no `Money.amount()` outside `common`, and a working figure's leaves
  only by `toMoney`). The one allowance is the narrowest method or constructor that reads it for what isn't amount
  arithmetic and says so, `@ReadsTheAmount("why")` (search variables, fitted points, counts, or plain weights; a lambda
  in it counts as it, and a method reference `Money::amount` is a read). A message's figure is `Money`'s own
  (`inWholeDollars`, `asWritten`), as are a count of cents or steps (`cents`, `wholeSteps`); an amount shared by exact
  weights is `sharedAmongByRatios`, and by exact shares of it, what they leave of one unshared and losing every tie,
  `sharedByExactShares` (a holding's `shares` of `issuedShares`, never a rounded rate). `Rate` and `Factor` are kept at
  their scale (`Rate.SCALE`, 16) on `BigDecimal` (with a cached unscaled `long` fast path), set in `of`. A fraction the
  Act gives (38 1/3% = 23/60) is a `Fraction` (numerator and denominator, as the reference file keeps it): an amount
  times it is times the numerator, divided by the denominator once, never times a 16-digit `Rate`. `Money.MC`
  (DECIMAL64) is for ratios and search variables. Search variables stay plain `BigDecimal`; a part of a count of shares
  or units over a whole of them is an exact `Ratio`: `Units.ratioTo` where the engine holds the whole as `Units`,
  `Ratio.of(part, whole)` where the count stays the request's `BigDecimal`. The engine rounds an amount where a rule or
  a form line does (`Money.roundedTo`), each line at its `Form`'s `Precision` (a line of another form's on its
  `FormLine`), by docs/model/conventions.md, A form's precision, which also governs a figure carried into the next
  year's request and what stays a working figure until it becomes money (unit figures, rates, the amounts the law
  defines before rounding, the plan's later-year estimates). The API writes amounts to the cent (`Money`'s
  `@JsonValue`), and the page only formats them.
- Whether an amount is there (a flow booked, a draw made, a payment due, a row shown) is whether it's a cent or more:
  `Money.isZero`, `isPositive`, `isNegative`; a working figure is there where it writes as a cent or more
  (`toMoney(Precision.CENTS, RoundingMode.HALF_UP).isPositive()`). A rate isn't an amount: `Rate.isPositive` is exact.
- A value type validates as itself: a plain `@NotNull` checks the field, and the standard constraints it takes
  (`@PositiveOrZero`, `@DecimalMin`, ...) have validators nested in the type (`Money.PositiveOrZeroValidator`; `Years`
  for `Year`, `Id` for the ids), registered in `META-INF/services/jakarta.validation.ConstraintValidator`. A constraint
  a type doesn't have yet gets its validator there, never a value extractor.
- Nominal vs real (the shape: docs/api.md, Responses): the real instance is derived by `common.Deflatable.deflate`: each
  type's, by hand, through `toBuilder()`, deflating its amounts and nested results down to `Money.deflate` (nominal ÷
  inflation index) and leaving the rest alone. The pair is `planning.common.NominalAndReal` (`each` for rows, `amounts`
  for a map), a plain record: no custom serializer and no reflection; the page's `pick` takes one side. Use these terms,
  not "today's dollars".
- A taxation year is a `common.TaxYear` (its first and last days, ITA s. 249(1)), whoever's it is: a corporation's
  fiscal period or short closing year, a person's and a trust's calendar year (`TaxYear.calendar`), an estate's year
  from the death's anniversary (`EstateIncomeTaxRequest.taxYear`). State kept by taxation year (loss and carry-back
  ledgers, reassessments, what a year filed) is keyed by it, a taxpayer's years in the order of their last days; a
  July-to-June benefit year is a `BenefitYear`. `java.time.Year` is for what is a calendar year in itself: the `ByYear`
  reference tables, the market's calendar returns, a payroll's year, and a form's four-digit year in a request or
  response. Such state kept among taxation-year state says so on its field (`@ByCalendarYear("why")`).
  `TimeKeyRulesTest` checks it.
- Calendar years are `java.time.Year`, never `int` (parameters, fields, map keys, request and response fields). JSON is
  a bare number (a string as a map key). Compare with `equals`/`isBefore`/`isAfter`, years apart with `Years.between`;
  ages and counts of years stay `int`. In a format string a year is `%s`.
- A date written out is written as text, `LocalDate.parse("2026-03-31")`; one built from values uses `of`. Main code
  writes out no date: one the law or a form fixes comes from reference data, the year's own days from the `Year`
  (`year.atDay(year.length())`). `ConventionRulesTest` checks it.
- When a flow happens and how an account grows between dates are modelling conventions: docs/model/conventions.md.
