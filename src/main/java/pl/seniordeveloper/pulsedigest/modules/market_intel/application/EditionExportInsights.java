package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** PUL-21–27: joins alias-only local exports and evaluates evidence without bootstrapping Spring. */
final class EditionExportInsights {
    private static final int MAX_BYTES = 1_048_576;
    private static final String NA = "NA";

    private EditionExportInsights() {
    }

    record Edition(String alias, LocalDate date, String config, String status, int cents,
                           int expected, int correct, int wrong, int uncertain) {
        boolean delivered() {
            return status.equals("delivered");
        }
    }

    record Item(String edition, String alias, String section, String topic, String technology,
                        String source, String origin, String claim, String position, String novelty,
                        String assessment, int weight) {
    }

    record Vote(LocalDate date, String choice) {
    }

    record Data(List<Edition> editions, Map<String, List<Item>> items, Map<String, Vote> votes) {
        List<Item> items(Edition edition) {
            return items.getOrDefault(edition.alias(), List.of());
        }
    }

    record Count(int up, int total) {
        Count add(boolean positive) {
            return new Count(up + (positive ? 1 : 0), total + 1);
        }

        String ratio() {
            return total == 0 ? NA : up + "/" + total;
        }
    }

    static void main(String[] args) {
        try {
            if (args.length == 7) {
                require(args[0].equals("--plan") || args[0].equals("--html"));
                final Data data = importData(read(args[1]), read(args[2]), read(args[3]));
                final String proposal = plan(data, read(args[4]), args[5], args[6]);
                System.out.print(args[0].equals("--plan") ? proposal : html(data, proposal));
                return;
            }
            require(args.length == 4 || args.length == 5);
            if (args.length == 4) {
                final boolean html = args[0].equals("--html");
                require(html || args[0].equals("--worksheet"));
                final String editions = read(args[1]);
                final String items = read(args[2]);
                final String votes = read(args[3]);
                System.out.print(html ? html(editions, items, votes) : worksheet(editions, items, votes));
            } else {
                System.out.print(report(read(args[0]), read(args[1]), read(args[2]), args[3], args[4]));
            }
        } catch (IllegalArgumentException ex) {
            System.err.println("Invalid local exports or report parameters.");
            System.exit(2);
        } catch (IOException ex) {
            System.err.println("Export read failed: " + ex.getClass().getSimpleName());
            System.exit(1);
        }
    }

    private static String read(String path) throws IOException {
        try (var stream = Files.newInputStream(Path.of(path))) {
            byte[] bytes = stream.readNBytes(MAX_BYTES + 1);
            require(bytes.length <= MAX_BYTES);
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    static String plan(String editions, String items, String votes, String candidates, String cutoff, String price) {
        return plan(importData(editions, items, votes), candidates, cutoff, price);
    }

    private static String plan(Data data, String candidates, String cutoff, String price) {
        final LocalDate scheduled = date(cutoff);
        require(scheduled.isAfter(data.editions().getLast().date()));
        final Set<String> ids = data.items().values().stream().flatMap(List::stream).map(Item::alias).collect(Collectors.toSet());
        final Map<String, Integer> weights = new HashMap<>();
        final List<Item> pool = new ArrayList<>();
        final Map<String, Integer> tokens = new HashMap<>();
        for (String[] row : rows(candidates, 9)) {
            final Item item = new Item(NA, alias(row[0]), alias(row[1]), alias(row[2]), NA, alias(row[3]),
                    optionalAlias(row[4]), alias(row[5]), choice(row[6], "yes", "no"), NA, NA, number(row[7]));
            require(ids.add(item.alias()) && item.weight() >= 1 && item.weight() <= 5);
            final Integer weight = weights.putIfAbsent(item.section(), item.weight());
            require(weight == null || weight == item.weight());
            final int size = number(row[8]);
            require(size > 0);
            tokens.put(item.alias(), size);
            pool.add(item);
        }
        claims(pool);
        return EditorialReplay.plan(data, scheduled, pool, tokens, usd(price));
    }

    static String html(String editions, String items, String votes) {
        return html(importData(editions, items, votes), "");
    }

    private static String html(Data data, String proposal) {
        final var sources = new StringBuilder();
        final var quality = new StringBuilder();
        final var replay = new StringBuilder();
        sources(sources, data);
        comparisons(quality, data);
        EditorialReplay.compare(replay, data);
        return EditorialReportBuilder.render(data, quality.toString(), sources.toString(), replay.toString(), proposal);
    }

    static String worksheet(String editions, String items, String votes) {
        return worksheet(importData(editions, items, votes));
    }

    static String report(String editions, String items, String votes, String budget, String remaining) {
        final Data data = importData(editions, items, votes);
        final int scheduled = number(remaining);
        require(scheduled >= 0 && scheduled <= 31);
        final StringBuilder out = new StringBuilder();
        trends(out, data);
        sources(out, data);
        simulation(out, data);
        EditorialReplay.compare(out, data);
        recurrence(out, data);
        budget(out, data, usd(budget), scheduled);
        comparisons(out, data);
        return out.toString();
    }

    private static BigDecimal usd(String budget) {
        require(budget.matches("(?:0|[1-9][0-9]{0,7})(?:\\.[0-9]{1,2})?"));
        return new BigDecimal(budget).setScale(2);
    }

    private static Data importData(String editions, String items, String votes) {
        final Map<String, Edition> byAlias = new HashMap<>();
        for (String[] row : rows(editions, 9)) {
            final Edition edition = new Edition(alias(row[0]), date(row[1]), alias(row[2]),
                    choice(row[3], "delivered", "failed", "skipped"), number(row[4]), number(row[5]),
                    number(row[6]), number(row[7]), number(row[8]));
            require(edition.expected() < 0 || Math.max(0, edition.correct()) + Math.max(0, edition.wrong())
                    + Math.max(0, edition.uncertain()) <= edition.expected());
            require(byAlias.putIfAbsent(edition.alias(), edition) == null);
        }
        require(!byAlias.isEmpty() && byAlias.size() <= 366);
        final List<Edition> sorted = byAlias.values().stream().sorted(Comparator.comparing(Edition::date)).toList();
        require(sorted.stream().map(Edition::date).distinct().count() == sorted.size());
        final Map<String, Item> byItem = new HashMap<>();
        final Map<String, List<Item>> grouped = new HashMap<>();
        final Map<String, Integer> weights = new HashMap<>();
        for (String[] row : rows(items, 12)) {
            final Item item = new Item(alias(row[0]), alias(row[1]), alias(row[2]), alias(row[3]), alias(row[4]),
                    alias(row[5]), optionalAlias(row[6]), optionalAlias(row[7]), choice(row[8], "yes", "no", NA),
                    choice(row[9], "new", "same", NA), choice(row[10], "correct", "wrong", NA), number(row[11]));
            final Edition edition = byAlias.get(item.edition());
            require(edition != null && edition.delivered() && item.weight() >= 1 && item.weight() <= 5);
            require(item.claim().equals(NA) == item.position().equals(NA));
            require(byItem.putIfAbsent(item.alias(), item) == null);
            final Integer weight = weights.putIfAbsent(edition.config() + ":" + item.section(), item.weight());
            require(weight == null || weight == item.weight());
            grouped.computeIfAbsent(item.edition(), key -> new ArrayList<>()).add(item);
        }
        require(sorted.stream().allMatch(e -> e.delivered() == grouped.containsKey(e.alias())));
        grouped.values().forEach(EditionExportInsights::claims);
        final Map<String, Vote> ratings = new HashMap<>();
        for (String[] row : rows(votes, 3)) {
            final Item item = byItem.get(alias(row[0]));
            final Vote vote = new Vote(date(row[1]), choice(row[2], "up", "down"));
            require(item != null && !vote.date().isBefore(byAlias.get(item.edition()).date()));
            require(ratings.putIfAbsent(item.alias(), vote) == null);
        }
        return new Data(sorted, grouped, ratings);
    }

    private static List<String[]> rows(String input, int columns) {
        require(input.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES);
        return input.lines().map(line -> {
            require(line.length() <= 512);
            final String[] fields = line.split("\t", -1);
            require(fields.length == columns);
            return fields;
        }).toList();
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw new IllegalArgumentException();
        }
    }

    private static String alias(String value) {
        require(value.matches("[a-z][a-z0-9_-]{0,47}"));
        return value;
    }

    private static String optionalAlias(String value) {
        return value.equals(NA) ? NA : alias(value);
    }

    private static String choice(String value, String... allowed) {
        require(List.of(allowed).contains(value));
        return value;
    }

    private static int number(String value) {
        require(value.equals(NA) || value.matches("0|[1-9][0-9]{0,7}"));
        return value.equals(NA) ? -1 : Integer.parseInt(value);
    }

    private static LocalDate date(String value) {
        require(value.length() == 10);
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Invalid UTC date", ex);
        }
    }

    private static String observed(int value) {
        return value < 0 ? NA : Integer.toString(value);
    }

    private static String worksheet(Data data) {
        final StringBuilder out = new StringBuilder();
        for (Edition e : data.editions()) {
            out.append(String.join("\t", "E", e.date().toString(), e.config(), e.status(), observed(e.cents()),
                    observed(e.expected()), observed(e.correct()), observed(e.wrong()), observed(e.uncertain()))).append('\n');
            for (Item item : data.items(e)) {
                final Vote vote = data.votes().get(item.alias());
                out.append(String.join("\t", "X", item.section(), item.topic(), item.technology(),
                        vote == null ? "none" : vote.choice(), Integer.toString(item.weight()), item.alias())).append('\n');
            }
            claims(data.items(e)).forEach((claim, origins) -> origins.forEach((origin, position) ->
                    out.append(String.join("\t", "C", claim, origin, position)).append('\n')));
        }
        require(out.toString().getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES);
        return out.toString();
    }

    private static void trends(StringBuilder out, Data data) {
        final LocalDate end = data.editions().getLast().date();
        for (int days : List.of(7, 30, 90)) {
            final List<Edition> current = window(data, end.minusDays(days), end);
            final List<Edition> prior = window(data, end.minusDays(2L * days), end.minusDays(days));
            final Map<String, Integer> currentCounts = topicCounts(data, current);
            final Map<String, Integer> priorCounts = topicCounts(data, prior);
            final Set<String> topics = new TreeSet<>(currentCounts.keySet());
            topics.addAll(priorCounts.keySet());
            for (String topic : topics) {
                final Count recent = new Count(currentCounts.getOrDefault(topic, 0), current.size());
                final Count previous = new Count(priorCounts.getOrDefault(topic, 0), prior.size());
                out.append("topic-window ").append(days).append(' ').append(topic).append(' ')
                        .append(recent.ratio()).append(' ').append(previous.ratio()).append(' ')
                        .append(direction(recent, previous)).append('\n');
            }
        }
    }

    private static List<Edition> window(Data data, LocalDate start, LocalDate end) {
        return data.editions().stream().filter(e -> e.delivered() && e.date().isAfter(start) && !e.date().isAfter(end)).toList();
    }

    private static Map<String, Integer> topicCounts(Data data, List<Edition> editions) {
        final Map<String, Integer> counts = new HashMap<>();
        for (Edition edition : editions) {
            data.items(edition).stream().map(Item::topic).distinct().forEach(topic -> counts.merge(topic, 1, Integer::sum));
        }
        return counts;
    }

    private static String direction(Count recent, Count previous) {
        if (recent.total() == 0 || previous.total() == 0) {
            return NA;
        }
        final int comparison = Long.compare((long) recent.up() * previous.total(), (long) previous.up() * recent.total());
        return comparison == 0 ? "stable" : comparison > 0 ? "rising" : "falling";
    }

    private static void sources(StringBuilder out, Data data) {
        final Map<String, Count> usefulness = new TreeMap<>();
        final Map<String, Count> reliability = new TreeMap<>();
        final Set<String> sources = new TreeSet<>();
        for (Edition edition : data.editions()) {
            final List<Item> items = data.items(edition);
            final Map<String, Map<String, String>> propositions = claims(items);
            for (Item item : items) {
                sources.add(item.source());
                final Vote vote = data.votes().get(item.alias());
                if (vote != null) {
                    add(usefulness, item.source(), vote.choice().equals("up"));
                }
                if (!item.assessment().equals(NA)) {
                    add(reliability, item.source(), item.assessment().equals("correct"));
                } else if (corroborated(item, propositions.getOrDefault(item.claim(), Map.of()))) {
                    add(reliability, item.source(), true);
                }
            }
        }
        for (String source : sources) {
            out.append("source ").append(source).append(' ').append(ratio(usefulness, source)).append(' ')
                    .append(ratio(reliability, source)).append('\n');
        }
    }

    static Map<String, Map<String, String>> claims(List<Item> items) {
        final Map<String, Map<String, String>> propositions = new TreeMap<>();
        for (Item item : items) {
            if (!item.claim().equals(NA) && !item.origin().equals(NA)) {
                final Map<String, String> origins = propositions.computeIfAbsent(item.claim(), key -> new TreeMap<>());
                final String previous = origins.putIfAbsent(item.origin(), item.position());
                require(previous == null || previous.equals(item.position()));
            }
        }
        return propositions;
    }

    static boolean corroborated(Item item, Map<String, String> origins) {
        return !item.origin().equals(NA) && origins.size() >= 2
                && origins.values().stream().allMatch(item.position()::equals);
    }

    private static void add(Map<String, Count> counts, String key, boolean positive) {
        counts.compute(key, (k, count) -> (count == null ? new Count(0, 0) : count).add(positive));
    }

    private static String ratio(Map<String, Count> counts, String key) {
        return counts.getOrDefault(key, new Count(0, 0)).ratio();
    }

    private static void simulation(StringBuilder out, Data data) {
        final List<Item> past = new ArrayList<>();
        final Map<String, String> configs = data.editions().stream().collect(Collectors.toMap(Edition::alias, Edition::config));
        for (Edition edition : data.editions()) {
            final Map<String, Count> history = new HashMap<>();
            for (Item item : past) {
                final Vote vote = data.votes().get(item.alias());
                if (configs.get(item.edition()).equals(edition.config()) && vote != null && vote.date().isBefore(edition.date())) {
                    add(history, item.section(), vote.choice().equals("up"));
                }
            }
            final Map<String, Integer> weights = new TreeMap<>();
            data.items(edition).forEach(item -> weights.put(item.section(), item.weight()));
            final String order = weights.keySet().stream().filter(history::containsKey)
                    .sorted(Comparator.comparingDouble((String key) -> (double) weights.get(key) * history.get(key).up()
                            / history.get(key).total()).reversed()).collect(Collectors.joining(" "));
            if (edition.delivered()) {
                out.append("simulation ").append(edition.alias()).append(' ').append(order.isEmpty() ? NA : order).append('\n');
                final String profile = weights.keySet().stream().sorted(Comparator.comparingInt(weights::get).reversed())
                        .collect(Collectors.joining(" "));
                out.append("profile ").append(edition.alias()).append(' ').append(profile).append('\n');
            }
            past.addAll(data.items(edition));
        }
    }

    private static void recurrence(StringBuilder out, Data data) {
        final Edition last = data.editions().getLast();
        final Set<String> topics = new TreeSet<>();
        data.items(last).forEach(item -> topics.add(item.topic()));
        for (String topic : topics) {
            final List<Edition> streak = data.editions().reversed().stream().takeWhile(e -> data.items(e).stream()
                    .anyMatch(item -> item.topic().equals(topic))).toList();
            if (streak.size() >= 3) {
                final List<Item> repeated = streak.subList(0, 2).stream().flatMap(e -> data.items(e).stream())
                        .filter(item -> item.topic().equals(topic)).toList();
                final String status = repeated.stream().anyMatch(item -> item.novelty().equals("new")) ? "new"
                        : repeated.stream().anyMatch(item -> item.novelty().equals(NA)) ? NA : "repeat";
                out.append("recurrence ").append(topic).append(' ').append(status).append('\n');
            }
        }
    }

    private static void budget(StringBuilder out, Data data, BigDecimal limit, int remaining) {
        final Edition last = data.editions().getLast();
        final List<Edition> month = data.editions().stream().filter(e -> YearMonth.from(e.date())
                .equals(YearMonth.from(last.date()))).toList();
        final List<Edition> comparable = month.stream().filter(e -> e.delivered() && e.config().equals(last.config())).toList();
        if (month.stream().anyMatch(e -> e.cents() < 0) || comparable.size() < 2) {
            out.append("budget NA NA ").append(limit).append(" NA\n");
            return;
        }
        final BigDecimal known = BigDecimal.valueOf(month.stream().mapToLong(Edition::cents).sum(), 2);
        final BigDecimal forecast = known.add(BigDecimal.valueOf(comparable.stream().mapToLong(Edition::cents).sum(), 2)
                .multiply(BigDecimal.valueOf(remaining)).divide(BigDecimal.valueOf(comparable.size()), 2, RoundingMode.HALF_UP));
        final int comparison = forecast.compareTo(limit);
        out.append("budget ").append(known).append(' ').append(forecast).append(' ').append(limit).append(' ')
                .append(comparison == 0 ? "AT_LIMIT" : comparison > 0 ? "OVER" : "UNDER").append('\n');
    }

    private static void comparisons(StringBuilder out, Data data) {
        final Map<String, List<Edition>> configs = new TreeMap<>();
        for (Edition edition : data.editions()) {
            configs.computeIfAbsent(edition.config(), key -> new ArrayList<>()).add(edition);
            quality(out, "edition " + edition.alias(), List.of(edition), data);
        }
        configs.forEach((config, editions) -> quality(out, "config " + config, editions, data));
    }

    private static void quality(StringBuilder out, String key, List<Edition> editions, Data data) {
        final long delivered = editions.stream().filter(Edition::delivered).count();
        final List<Vote> votes = editions.stream().flatMap(e -> data.items(e).stream()).map(item -> data.votes().get(item.alias()))
                .filter(v -> v != null).toList();
        final long useful = votes.stream().filter(v -> v.choice().equals("up")).count();
        final boolean unknown = editions.stream().filter(Edition::delivered).anyMatch(e -> e.expected() < 0 || e.correct() < 0);
        final long total = editions.stream().filter(Edition::delivered).mapToLong(Edition::expected).sum();
        final long correct = editions.stream().filter(Edition::delivered).mapToLong(Edition::correct).sum();
        out.append(key).append(' ').append(delivered).append('/').append(editions.size()).append(' ')
                .append(votes.isEmpty() ? NA : useful + "/" + votes.size()).append(' ')
                .append(unknown || total == 0 ? NA : correct + "/" + total).append('\n');
    }
}
