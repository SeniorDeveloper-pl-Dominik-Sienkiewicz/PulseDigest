package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.QualityGatePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DigestItem;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ExtractedArticle;
import pl.seniordeveloper.pulsedigest.shared.util.UrlCanonicalizer;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Deterministic post-synthesis quality gate.
 *
 * <p>Drops items whose deep-fetched origin returned 404/410 or whose {@code WebSearch/*} article
 * carries a verified {@code publishedAt} older than the configured lookback window, and logs
 * edition balance metrics before scoring.
 */
@Slf4j
@Service
public class EditionQualityGateService {

    private static final int MIN_TARGET_ITEMS = 5;
    private static final Set<String> TECH_CATEGORIES = Set.of(
            "Java/JVM", "AI/LLM", "Cloud/DevOps", "Architecture", "Research", "Open Source", "Releases");
    private static final Set<String> MARKET_REGULATORY_CATEGORIES = Set.of(
            "Regulatory/PL-EU", "Market/B2B");

    private final QualityGatePolicy policy;
    private final Clock clock;

    @Autowired
    public EditionQualityGateService(QualityGatePolicy policy) {
        this(policy, Clock.systemUTC());
    }

    EditionQualityGateService(QualityGatePolicy policy, Clock clock) {
        this.policy = policy;
        this.clock = clock;
    }

    public List<DigestItem> apply(List<DigestItem> items, Map<String, ExtractedArticle> extractedArticles) {
        if (items == null || items.isEmpty()) {
            log.info("quality-gate kept=0/0 dropped=0 tech=0 market_regulatory=0 empty_slots={} summary_words=0",
                    MIN_TARGET_ITEMS);
            return items;
        }
        Map<String, ExtractedArticle> meta = extractedArticles != null ? extractedArticles : Map.of();
        Instant webSearchCutoff = clock.instant().minus(Duration.ofDays(policy.webSearchLookbackDays()));

        List<DigestItem> kept = new ArrayList<>(items.size());
        for (DigestItem item : items) {
            String canonicalUrl = item.url() != null ? UrlCanonicalizer.canonicalize(item.url()) : "";
            ExtractedArticle extracted = meta.get(canonicalUrl);
            if (extracted != null && extracted.isDeadLink()) {
                log.info("quality-gate dropped reason=dead_url status={} url={}",
                        extracted.httpStatus(), canonicalUrl);
                continue;
            }
            if (isWebSearch(item.source()) && extracted != null && extracted.publishedAt() != null
                    && extracted.publishedAt().isBefore(webSearchCutoff)) {
                log.info("quality-gate dropped reason=stale_date published_at={} url={}",
                        extracted.publishedAt(), canonicalUrl);
                continue;
            }
            kept.add(item);
        }

        logMetrics(kept, items.size());
        return List.copyOf(kept);
    }

    private static void logMetrics(List<DigestItem> kept, int totalInput) {
        int techCount = 0;
        int marketRegulatoryCount = 0;
        int summaryWords = 0;
        for (DigestItem item : kept) {
            String category = item.category();
            if (category != null && TECH_CATEGORIES.contains(category)) {
                techCount++;
            } else if (category != null && MARKET_REGULATORY_CATEGORIES.contains(category)) {
                marketRegulatoryCount++;
            }
            summaryWords += countWords(item.summary());
        }
        int emptySlots = Math.max(0, MIN_TARGET_ITEMS - kept.size());
        log.info("quality-gate kept={}/{} dropped={} tech={} market_regulatory={} empty_slots={} summary_words={}",
                kept.size(), totalInput, totalInput - kept.size(),
                techCount, marketRegulatoryCount, emptySlots, summaryWords);
    }

    private static boolean isWebSearch(String source) {
        return source != null && source.startsWith("WebSearch");
    }

    private static int countWords(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return text.trim().split("\\s+").length;
    }
}
