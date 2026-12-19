package com.processpuzzle.ai.analysis;

import com.processpuzzle.ai.assistant.ArgumentHash;
import com.processpuzzle.ai.assistant.AssistantAuditLog;
import com.processpuzzle.core.analysis.Analysis;
import com.processpuzzle.core.analysis.AnalysisProvider;
import com.processpuzzle.core.analysis.AnalysisRequest;
import com.processpuzzle.core.analysis.Finding;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * The read-only tools the model uses to read an analysis, for one conversation turn. The analysis is computed on the
 * first call and kept for the turn, so the provider's pre-processing runs at most once however many tools the model
 * calls. Each call counts against the turn's cap and is written to the audit trail with a hash of its arguments.
 *
 * <p>The caller is the one the turn started with and is never an argument: the model cannot ask for another
 * person's analysis. Text a provider took from user data is flattened to one line and clipped before the model reads
 * it, so a crafted value cannot add lines that look like instructions.
 */
public class AnalysisTools {

    static final int DEFAULT_LIMIT = 10;
    static final int MAX_LIMIT = 20;
    static final int MAX_TEXT = 300;
    static final int MAX_DETAIL_ENTRIES = 30;

    private final AnalysisProvider provider;
    private final AnalysisRequest request;
    private final int maxCalls;
    private final AssistantAuditLog audit;
    private final AtomicInteger calls = new AtomicInteger();
    private Analysis analysis;

    public AnalysisTools(AnalysisProvider provider, AnalysisRequest request, int maxCalls, AssistantAuditLog audit) {
        this.provider = provider;
        this.request = request;
        this.maxCalls = maxCalls;
        this.audit = audit;
    }

    /** The tool calls the turn has made so far, refused and stopped ones included. */
    public int toolCalls() {
        return calls.get();
    }

    @Tool(name = "get_summary", description = "The headline facts of the analysis, the categories of its findings with "
            + "their counts, and what the data could not tell. Call this first.")
    public String getSummary() {
        return guarded("get_summary", () -> {
            Analysis result = analysis();
            StringBuilder text = new StringBuilder("Summary:\n");
            new TreeMap<>(result.summary()).forEach((key, value) -> text.append("- ").append(line(key)).append(": ")
                .append(line(value)).append('\n'));
            text.append("Findings: ").append(result.findings().size()).append('\n');
            result.findings().stream().collect(Collectors.groupingBy(Finding::category, TreeMap::new, Collectors.counting()))
                .forEach((category, count) -> text.append("- category ").append(line(category)).append(": ")
                    .append(count).append('\n'));
            text.append("Limitations:\n");
            if (result.limitations().isEmpty()) {
                text.append("- none reported\n");
            }
            result.limitations().forEach(limit -> text.append("- ").append(line(limit)).append('\n'));
            return text.toString();
        });
    }

    @Tool(name = "list_findings", description = "The findings, most important first, one per line with id, category, "
            + "severity, size and title. Optionally only one category.")
    public String listFindings(@ToolParam(description = "Only this category; omit for all", required = false) String category,
                               @ToolParam(description = "How many to return, at most 20; default 10", required = false) Integer limit) {
        return guarded("list_findings", () -> {
            int count = limit == null ? DEFAULT_LIMIT : Math.max(1, Math.min(limit, MAX_LIMIT));
            List<Finding> selected = analysis().findings().stream()
                .filter(finding -> category == null || category.isBlank() || finding.category().equalsIgnoreCase(category.strip()))
                .toList();
            if (selected.isEmpty()) {
                return "No findings" + (category == null || category.isBlank() ? "." : " in category '" + line(category) + "'.");
            }
            StringBuilder text = new StringBuilder("Showing %d of %d findings:\n".formatted(Math.min(count, selected.size()), selected.size()));
            selected.stream().limit(count).forEach(finding -> text.append("- ").append(summary(finding)).append('\n'));
            return text.toString();
        }, category, String.valueOf(limit));
    }

    @Tool(name = "get_finding", description = "Everything known about one finding: cause, size, when, who it concerns "
            + "and the numbers behind it.")
    public String getFinding(@ToolParam(description = "The finding's id, as list_findings shows it") String id) {
        return guarded("get_finding", () -> {
            Optional<Finding> found = analysis().findings().stream().filter(finding -> finding.id().equals(id)).findFirst();
            return found.map(AnalysisTools::describe).orElse("No finding with id '" + line(id) + "'.");
        }, id);
    }

    private Analysis analysis() {
        if (analysis == null) {
            analysis = provider.analyze(request);
        }
        return analysis;
    }

    private String guarded(String tool, Supplier<String> action, String... arguments) {
        String hash = ArgumentHash.of(arguments);
        if (calls.incrementAndGet() > maxCalls) {
            audit(tool, hash, "stopped-limit");
            return "Stop: this turn reached its limit of %d tool calls. Answer with what you have.".formatted(maxCalls);
        }
        try {
            String text = action.get();
            audit(tool, hash, "ok");
            return text;
        } catch (IllegalArgumentException e) {
            audit(tool, hash, "refused");
            return "Refused: " + line(e.getMessage());
        }
    }

    private void audit(String tool, String hash, String outcome) {
        audit.toolCall(new AssistantAuditLog.ToolCall(Instant.now(), request.principal(), request.organization(),
            provider.id() + "." + tool, hash, outcome));
    }

    private static String summary(Finding finding) {
        return "id=%s | %s | %s | %s | %s".formatted(line(finding.id()), line(finding.category()),
            finding.severity().name().toLowerCase(Locale.ROOT), impact(finding.impact()), line(finding.title()));
    }

    private static String describe(Finding finding) {
        StringBuilder text = new StringBuilder(summary(finding)).append('\n');
        text.append("cause: ").append(finding.cause() == null ? "unknown" : line(finding.cause())).append('\n');
        text.append("from: ").append(finding.from() == null ? "-" : finding.from()).append('\n');
        text.append("to: ").append(finding.to() == null ? "-" : finding.to()).append('\n');
        text.append("concerns: ").append(finding.subjectIds().stream().map(AnalysisTools::line).collect(Collectors.joining(", ")))
            .append('\n');
        Map<String, String> detail = new TreeMap<>(finding.detail());
        detail.entrySet().stream().limit(MAX_DETAIL_ENTRIES)
            .forEach(entry -> text.append("- ").append(line(entry.getKey())).append(": ").append(line(entry.getValue())).append('\n'));
        return text.toString();
    }

    private static String impact(Finding.Impact impact) {
        return impact == null ? "unsized" : "%s %s".formatted(trim(impact.value()), line(impact.unit()));
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value);
    }

    /** One line of at most {@value #MAX_TEXT} characters: control characters and line breaks become spaces. */
    static String line(String text) {
        if (text == null) {
            return "";
        }
        String flat = text.replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
        return flat.length() <= MAX_TEXT ? flat : flat.substring(0, MAX_TEXT) + "...";
    }
}
