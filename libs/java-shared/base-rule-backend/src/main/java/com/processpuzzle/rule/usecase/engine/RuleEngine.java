package com.processpuzzle.rule.usecase.engine;

import com.processpuzzle.core.quantity.ExchangeRateProvider;
import com.processpuzzle.core.quantity.UnitCatalogProvider;
import org.graalvm.polyglot.*;
import org.graalvm.polyglot.io.IOAccess;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sandboxed evaluator for ProcessPuzzle Constraint Language (PPCL) expressions, backed by
 * GraalJS. A PPCL rule is a single JS expression evaluated against one entity, e.g.:
 *
 * <pre>{@code entity.lineItems.every(li => li.quantity > 0)}</pre>
 *
 * <h2>Design notes</h2>
 * <ul>
 *   <li><b>One shared {@link Engine}</b> for the whole application. GraalVM caches compiled
 *       code at the Engine level, so re-evaluating the same {@link Source} in different
 *       Contexts is cheap even though each Context gets its own {@link Value}.</li>
 *   <li><b>One {@link Context} per thread.</b> Context is not thread-safe — only one thread
 *       may execute in a given Context at a time. A ThreadLocal Context (one per request
 *       thread in a typical Spring Boot deployment) avoids contention without needing a
 *       full pooling library for this PoC.</li>
 *   <li><b>{@link Source} objects are cached centrally and re-evaluated per-thread.</b> The
 *       compiled {@link Value} produced by evaluating a rule's Source cannot be shared
 *       across Contexts/threads, but the Source itself is immutable and cheap to re-eval
 *       thanks to the shared Engine's code cache — so each thread lazily compiles its own
 *       Value the first time it needs a given rule, and reuses it only while the registered
 *       Source identity is unchanged.</li>
 *   <li><b>HostAccess.NONE / IOAccess.NONE</b> mean rule expressions have no path to real
 *       Java objects, the filesystem, threads, or processes — only pure JS computation over
 *       whatever {@link EntityProxy} explicitly exposes.</li>
 *   <li><b>A statement limit</b> defends against accidental or malicious runaway expressions
 *       (e.g. an unbounded loop), independent of the read-only/no-host-access sandboxing.</li>
 *   <li><b>Caches are keyed by {@link RuleKey}</b>, i.e. by ({@code orgKey}, {@code ruleId}) and
 *       never by the bare rule id: rule ids are unique only within an organization, so a bare-id
 *       cache would let one tenant's expression be evaluated for another.</li>
 *   <li><b>Units are the organization's.</b> {@code qty()}, {@code money()} and {@code dims()} read units in the catalog of
 *       the organization whose rule is evaluating (its own units, if it added any), set on the thread's
 *       {@link MeasureBindings} before each evaluation; the compiled rule is the same whichever it is. So are the exchange
 *       rates {@code money(...).to(...)} converts at.</li>
 * </ul>
 *
 */
@Service
public class RuleEngine implements AutoCloseable {
    private final Engine engine;
    private final Map<RuleKey, Source> ruleSources = new ConcurrentHashMap<>();
    private final ThreadLocal<ThreadContext> threadContext;
    private final UnitCatalogProvider catalogs;
    private final ExchangeRateProvider rates;

    /** An engine that knows only the standard units and no exchange rates. */
    public RuleEngine() {
        this(UnitCatalogProvider.standardOnly(), ExchangeRateProvider.noRates());
    }

    @Autowired
    public RuleEngine(ObjectProvider<UnitCatalogProvider> catalogs, ObjectProvider<ExchangeRateProvider> rates) {
        this(catalogs.getIfAvailable(UnitCatalogProvider::standardOnly), rates.getIfAvailable(ExchangeRateProvider::noRates));
    }

    RuleEngine(UnitCatalogProvider catalogs) {
        this(catalogs, ExchangeRateProvider.noRates());
    }

    RuleEngine(UnitCatalogProvider catalogs, ExchangeRateProvider rates) {
        this.catalogs = catalogs;
        this.rates = rates;
        this.engine = Engine.newBuilder("js")
                // Expected on a stock JDK (no Graal JIT compiler installed) — see README.
                // Rule expressions are short and infrequent, so interpreted-mode is fine for
                // this PoC; revisit only if benchmarking shows evaluation is a bottleneck.
                .option("engine.WarnInterpreterOnly", "false")
                .build();
        this.threadContext = ThreadLocal.withInitial(this::newThreadContext);
    }

    private ThreadContext newThreadContext() {
        Context context = Context.newBuilder("js")
                .engine(engine)
                .allowHostAccess(HostAccess.NONE)
                .allowIO(IOAccess.NONE)
                .allowCreateThread(false)
                .allowCreateProcess(false)
                .allowNativeAccess(false)
                .resourceLimits(ResourceLimits.newBuilder()
                        .statementLimit(50_000, null)
                        .build())
                .build();
        MeasureBindings bindings = new MeasureBindings();
        bindings.install(context);
        return new ThreadContext(context, bindings);
    }

    /**
     * Registers (and compiles a cacheable Source for) a named rule. The expression is
     * wrapped as a single-argument function, {@code (entity) => (<expression>)}, so it can
     * be compiled once and executed many times against different entity instances.
     */
    public void registerRule(RuleKey key, String expression) {
        ruleSources.put(key, source(key, wrap(expression)));
    }

    private static String wrap(String expression) {
        // Strict mode ensures that failed writes to the read-only EntityProxy surface as a
        // catchable TypeError instead of silently no-op'ing (sloppy-mode [[Set]] behavior).
        return "(entity) => { 'use strict'; return (" + expression + "); }";
    }

    private static Source source(RuleKey key, String wrapped) {
        return Source.newBuilder("js", wrapped, key.asSourceName())
                .buildLiteral();
    }

    /**
     * Evaluates a previously-registered rule against the given entity data. Expects the
     * rule expression to resolve to a boolean. Each call uses the source snapshot read at its
     * start; an already-running evaluation may finish while a new revision is registered.
     */
    public boolean evaluate(RuleKey key, Map<String, Object> entityData) {
        Source source = ruleSources.get(key);
        if (source == null) {
            throw new IllegalArgumentException("Rule not registered: " + key);
        }
        return evaluateSource(key, source, entityData, key.orgKey());
    }

    /**
     * Evaluates an expression from the caller's database snapshot without publishing it as a
     * registration. A transaction can see its own pending edits, or an older committed revision
     * than another request; neither may replace the expression used by other transactions.
     */
    public boolean evaluate(RuleKey key, String expression, Map<String, Object> entityData) {
        return evaluate(key, expression, entityData, key.orgKey());
    }

    /**
     * As {@link #evaluate(RuleKey, String, Map)}, but reading units and exchange rates from {@code unitsOrgKey}'s
     * catalog rather than the rule owner's. A platform rule belongs to no tenant, yet {@code qty()} and
     * {@code money()} in it must mean what they mean to the tenant whose object it is judging.
     */
    public boolean evaluate(RuleKey key, String expression, Map<String, Object> entityData, String unitsOrgKey) {
        String wrapped = wrap(expression);
        CompiledRule cached = threadContext.get().ruleFunctions.get(key);
        Source snapshot = cached != null && cached.source().getCharacters().toString().equals(wrapped)
                ? cached.source() : source(key, wrapped);
        return evaluateSource(key, snapshot, entityData, unitsOrgKey);
    }

    private boolean evaluateSource(RuleKey key, Source source, Map<String, Object> entityData, String unitsOrgKey) {
        ThreadContext tc = threadContext.get();
        CompiledRule compiled = tc.ruleFunctions.compute(key, (k, cached) ->
                cached != null && cached.source() == source
                        ? cached : new CompiledRule(source, tc.context.eval(source)));
        tc.bindings.useCatalog(catalogs.forOrganization(unitsOrgKey));
        tc.bindings.useRates(rates.forOrganization(unitsOrgKey));
        Value result = compiled.function().execute(EntityProxy.wrap(entityData));
        return result.asBoolean();
    }

    /**
     * Removes a rule so it can no longer be evaluated. Used when a persisted
     * RuleDefinition is deleted, or disabled, via the CRUD API.
     *
     * <p>Note: a thread that already lazily compiled this rule's Value keeps its own copy
     * in {@code ThreadContext.ruleFunctions} until that thread happens to evict/recreate its
     * context. Evaluations by registered key fail while the source is absent; re-registration refreshes a
     * stale compiled entry on its next use. An evaluation already holding a source snapshot
     * may finish even if the rule is removed concurrently. Caller-supplied database snapshots
     * are evaluated independently of registration.
     */
    public void unregisterRule(RuleKey key) {
        ruleSources.remove(key);
    }

    public boolean isRegistered(RuleKey key) {
        return ruleSources.containsKey(key);
    }

    @Override
    public void close() {
        // Note: in a real multi-threaded deployment you'd need to track and close every
        // thread's Context, not just the calling thread's. A request-scoped or pooled
        // Context strategy (rather than raw ThreadLocal) makes lifecycle cleanup easier —
        // worth revisiting once this moves past PoC stage.
        threadContext.get().context.close();
        engine.close();
    }

    private record CompiledRule(Source source, Value function) {
    }

    private static final class ThreadContext {
        final Context context;
        final MeasureBindings bindings;
        final Map<RuleKey, CompiledRule> ruleFunctions = new ConcurrentHashMap<>();

        ThreadContext(Context context, MeasureBindings bindings) {
            this.context = context;
            this.bindings = bindings;
        }
    }
}
