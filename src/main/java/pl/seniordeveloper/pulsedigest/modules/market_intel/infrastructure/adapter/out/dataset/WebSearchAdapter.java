package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.dataset;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.WebSearchHit;
import pl.seniordeveloper.pulsedigest.shared.async.AsyncQualifiers;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.config.WebSearchProperties;
import pl.seniordeveloper.pulsedigest.shared.infrastructure.http.QuotaErrors;
import pl.seniordeveloper.pulsedigest.shared.util.UrlCanonicalizer;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

/**
 * Fetches recent web search hits in parallel from Tavily and Gemini Google Search Grounding.
 * Degrades gracefully when one or both API keys are missing; fails the source only when all
 * configured providers fail.
 */
@Slf4j
@Service
public class WebSearchAdapter {

    private final WebSearchProperties properties;
    private final TavilySearchClient tavilyClient;
    private final GeminiGroundedSearchClient geminiClient;
    private final Executor taskExecutor;
    private final Clock clock;

    @Autowired
    public WebSearchAdapter(
            WebSearchProperties properties,
            ObjectMapper objectMapper,
            @Qualifier(AsyncQualifiers.DATA_FETCH_EXECUTOR) Executor taskExecutor) {
        this(
                properties,
                new TavilySearchClient(properties, objectMapper),
                new GeminiGroundedSearchClient(properties, objectMapper),
                taskExecutor,
                Clock.systemUTC());
    }

    WebSearchAdapter(
            WebSearchProperties properties,
            TavilySearchClient tavilyClient,
            GeminiGroundedSearchClient geminiClient,
            Executor taskExecutor,
            Clock clock) {
        this.properties = properties;
        this.tavilyClient = tavilyClient;
        this.geminiClient = geminiClient;
        this.taskExecutor = taskExecutor;
        this.clock = clock;
    }

    public List<WebSearchHit> fetchWebSearchHits() {
        if (!properties.enabled() || properties.queries().isEmpty()) {
            log.info("Web Search is disabled or has no queries configured — skipping");
            return List.of();
        }
        boolean tavilyReady = properties.tavily().isConfigured();
        boolean geminiReady = properties.gemini().isConfigured();
        if (!tavilyReady && !geminiReady) {
            log.info("Web Search: neither TAVILY_API_KEY nor GEMINI_API_KEY is set — skipping");
            return List.of();
        }

        List<CompletableFuture<ProviderOutcome>> futures = new ArrayList<>();
        if (tavilyReady) {
            futures.add(runProvider("Tavily", tavilyClient::searchAll));
        } else {
            log.info("Web Search: TAVILY_API_KEY missing — skipping Tavily");
        }
        if (geminiReady) {
            futures.add(runProvider("Gemini Grounding", geminiClient::searchAll));
        } else {
            log.info("Web Search: GEMINI_API_KEY missing — skipping Gemini Grounding");
        }

        CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();

        List<WebSearchHit> rawHits = new ArrayList<>();
        int failedCount = 0;
        Exception lastError = null;
        for (CompletableFuture<ProviderOutcome> future : futures) {
            ProviderOutcome outcome = future.join();
            if (outcome.error() != null) {
                failedCount++;
                lastError = outcome.error();
            } else {
                rawHits.addAll(outcome.hits());
            }
        }

        if (failedCount == futures.size()) {
            throw new IllegalStateException("All configured Web Search providers failed; last: "
                    + (lastError != null ? lastError.getMessage() : "unknown"), lastError);
        }

        Instant cutoff = clock.instant().minus(Duration.ofDays(properties.lookbackDays()));
        Map<String, WebSearchHit> deduplicated = new LinkedHashMap<>();
        for (WebSearchHit hit : rawHits) {
            if (hit.url() == null || hit.url().isBlank()) {
                continue;
            }
            if (hit.publishedAt() == null || hit.publishedAt().isBefore(cutoff)) {
                continue;
            }
            String canonicalUrl = UrlCanonicalizer.canonicalize(hit.url());
            deduplicated.putIfAbsent(canonicalUrl, new WebSearchHit(
                    hit.title(), canonicalUrl, hit.queryLabel(), hit.pool(),
                    hit.snippet(), hit.publishedAt(), hit.provider()));
        }
        List<WebSearchHit> result = List.copyOf(deduplicated.values());
        log.info("Web Search: {} raw hits -> {} fresh deduplicated hits (lookback {}d)",
                rawHits.size(), result.size(), properties.lookbackDays());
        return result;
    }

    private CompletableFuture<ProviderOutcome> runProvider(String name, Supplier<List<WebSearchHit>> call) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return new ProviderOutcome(call.get(), null);
            } catch (Exception e) {
                QuotaErrors.rethrowIfQuota(e);
                log.warn("Web Search provider {} failed: {}", name, e.getMessage(), e);
                return new ProviderOutcome(List.of(), e);
            }
        }, taskExecutor);
    }

    private record ProviderOutcome(List<WebSearchHit> hits, Exception error) {
    }
}
