package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import pl.seniordeveloper.pulsedigest.modules.market_intel.application.EditionExportInsights.Count;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.EditionExportInsights.Data;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.EditionExportInsights.Item;

/** PUL-32: only evidence available before a simulated issue can affect its order. */
final class EditorialReplay {
    private static final int SLOTS = 5;
    private static final double UPDATE = 0.4;
    private static final String NA = "NA";
    private final Map<String, Set<String>> history = new HashMap<>();
    private final Map<String, Count> evidence = new HashMap<>();
    private final List<Item> published = new ArrayList<>();

    record Ranked(Item item, double novelty, double usefulness, double quality) {
        double score(boolean usefulFirst) {
            return (usefulFirst ? 20 * novelty + 55 * usefulness : 40 * novelty + 35 * usefulness) + 25 * quality;
        }
    }

    static void compare(StringBuilder out, Data data) {
        final EditorialReplay replay = new EditorialReplay();
        for (var edition : data.editions()) {
            if (edition.delivered()) {
                final var pool = data.items(edition);
                final var ranked = replay.rank(data, edition.date(), pool);
                out.append("replay ").append(edition.alias()).append(' ').append(pool.size())
                        .append(" balanced ").append(order(ranked, false))
                        .append(" useful ").append(order(ranked, true)).append('\n');
                replay.publish(pool);
            }
        }
    }

    private static String order(List<Ranked> ranked, boolean usefulFirst) {
        final var selection = select(ranked, usefulFirst);
        return selection.isEmpty() ? NA : selection.stream().map(r -> r.item().alias()).collect(Collectors.joining(","));
    }

    static List<Ranked> select(List<Ranked> ranked, boolean usefulFirst) {
        final Set<String> topics = new HashSet<>();
        return ranked.stream().filter(r -> r.novelty() > 0)
                .sorted(Comparator.comparingDouble((Ranked r) -> r.score(usefulFirst)).reversed()
                        .thenComparing(r -> r.item().alias()))
                .filter(r -> topics.add(r.item().topic())).limit(SLOTS).toList();
    }

    void publish(List<Item> pool) {
        final var claims = EditionExportInsights.claims(pool);
        for (Item item : pool) {
            history.computeIfAbsent(item.topic(), key -> new HashSet<>()).add(item.claim());
            final var origins = claims.getOrDefault(item.claim(), Map.of());
            if (!item.origin().equals(NA) && origins.size() >= 2) {
                add(evidence, item.source(), EditionExportInsights.corroborated(item, origins));
            }
        }
        published.addAll(pool);
    }

    private static void add(Map<String, Count> counts, String key, boolean positive) {
        counts.put(key, counts.getOrDefault(key, new Count(0, 0)).add(positive));
    }

    private static double rate(Map<String, Count> counts, String key) {
        final Count count = counts.get(key);
        return count == null ? 0.5 : (double) count.up() / count.total();
    }

    List<Ranked> rank(Data data, LocalDate cutoff, List<Item> pool) {
        final Map<String, Count> votes = new HashMap<>();
        for (Item item : published) {
            final var vote = data.votes().get(item.alias());
            if (vote != null && vote.date().isBefore(cutoff)) {
                add(votes, item.section(), vote.choice().equals("up"));
            }
        }
        final Map<String, Set<String>> positions = new HashMap<>();
        pool.forEach(i -> positions.computeIfAbsent(i.claim(), key -> new HashSet<>()).add(i.position()));
        return pool.stream().map(item -> {
            final var known = history.get(item.topic());
            final boolean repeated = known != null && (item.claim().equals(NA) || known.contains(item.claim()));
            final boolean disputed = positions.get(item.claim()).size() > 1;
            final double novelty = repeated || disputed ? 0 : known == null ? 1 : UPDATE;
            final double usefulness = (item.weight() / 5.0 + 2 * rate(votes, item.section())) / 3;
            return new Ranked(item, novelty, usefulness, rate(evidence, item.source()));
        }).toList();
    }
}
