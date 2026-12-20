package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** PUL-13–20. Offline aggregate worksheet, independent of the delivery process. */
final class EditionInsights {
    private static final int MAX_BYTES = 1_048_576;
    private static final int MIN_EDITIONS = 5;
    private static final Pattern LABEL = Pattern.compile("[a-z][a-z0-9_-]{0,47}");
    private static final Pattern COUNT = Pattern.compile("0|[1-9][0-9]{0,7}");
    private static final String UNKNOWN = "NA";

    private final Set<String> importedItems = new HashSet<>();
    private final List<Edition> editions = new ArrayList<>();
    private final Map<String, Section> sections = new TreeMap<>();

    private record Edition(LocalDate date, String config, boolean delivered, int cents, boolean reviewed,
                           Set<String> topics, Set<String> technologies, Map<String, Map<String, String>> claims) {
    }

    private record Section(int weight, int up, int down) {
        Section voted(String vote) {
            return switch (vote) {
                case "up" -> new Section(weight, up + 1, down);
                case "down" -> new Section(weight, up, down + 1);
                case "none" -> this;
                default -> throw new IllegalArgumentException();
            };
        }

        int rated() {
            return up + down;
        }

        double score() {
            return (double) up / rated();
        }
    }

    static void main() {
        try {
            byte[] data = System.in.readNBytes(MAX_BYTES + 1);
            require(data.length <= MAX_BYTES);
            System.out.print(render(new String(data, StandardCharsets.UTF_8)));
        } catch (IllegalArgumentException ex) {
            System.err.println("Invalid edition worksheet. Check row types, counts and chronology.");
            System.exit(2);
        } catch (IOException ex) {
            System.err.println("Worksheet read failed: " + ex.getClass().getSimpleName());
            System.exit(1);
        }
    }

    static String render(String input) {
        EditionInsights report = new EditionInsights();
        input.lines().forEach(report::accept);
        require(!report.editions.isEmpty());
        report.validateLast();
        return report.summary();
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw new IllegalArgumentException();
        }
    }

    private static String label(String value) {
        require(LABEL.matcher(value).matches());
        return value;
    }

    private static int count(String value) {
        require(COUNT.matcher(value).matches());
        return Integer.parseInt(value);
    }

    private void accept(String line) {
        require(line.length() <= 512);
        String[] fields = line.split("\t", -1);
        if (fields[0].equals("E")) {
            edition(fields);
            return;
        }
        require(!editions.isEmpty() && editions.getLast().delivered());
        Edition current = editions.getLast();
        switch (fields[0]) {
            case "I", "X" -> {
                final boolean imported = fields[0].equals("X");
                require(fields.length == (imported ? 7 : 6));
                if (imported) {
                    require(importedItems.add(label(fields[6])));
                }
                final boolean newTopic = current.topics().add(label(fields[2]));
                require(newTopic || imported);
                current.technologies().add(label(fields[3]));
                String section = label(fields[1]);
                int weight = count(fields[5]);
                require(weight >= 1 && weight <= 5);
                Section previous = sections.getOrDefault(section, new Section(weight, 0, 0));
                require(previous.weight() == weight);
                sections.put(section, previous.voted(fields[4]));
            }
            case "C" -> {
                require(fields.length == 4 && Set.of("yes", "no").contains(fields[3]));
                Map<String, String> origins = current.claims().computeIfAbsent(label(fields[1]), key -> new HashMap<>());
                require(origins.putIfAbsent(label(fields[2]), fields[3]) == null);
            }
            default -> throw new IllegalArgumentException();
        }
    }

    private void validateLast() {
        Edition last = editions.getLast();
        require(!last.delivered() || !last.topics().isEmpty());
    }

    private void edition(String[] fields) {
        require(fields.length == 9 && editions.size() < 366 && fields[1].length() == 10);
        LocalDate date;
        try {
            date = LocalDate.parse(fields[1]);
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Invalid UTC date", ex);
        }
        if (!editions.isEmpty()) {
            validateLast();
            Edition previous = editions.getLast();
            require(date.isAfter(previous.date()));
            if (!previous.delivered() || !previous.config().equals(fields[2])) {
                sections.clear();
            }
        }
        require(Set.of("delivered", "failed", "skipped").contains(fields[3]));
        int cents = observed(fields[4]);
        int total = observed(fields[5]);
        int correct = observed(fields[6]);
        int wrong = observed(fields[7]);
        int uncertain = observed(fields[8]);
        require(total < 0 || Math.max(correct, 0) + Math.max(wrong, 0) + Math.max(uncertain, 0) <= total);
        boolean reviewed = total > 0 && correct == total && wrong == 0 && uncertain == 0;
        editions.add(new Edition(date, label(fields[2]), fields[3].equals("delivered"), cents, reviewed,
                new TreeSet<>(), new HashSet<>(), new TreeMap<>()));
    }

    private static int observed(String value) {
        return value.equals(UNKNOWN) ? -1 : count(value);
    }

    private String summary() {
        Edition latest = editions.getLast();
        List<Edition> cohort = editions.reversed().stream()
                .takeWhile(e -> e.delivered() && e.config().equals(latest.config())).toList();
        boolean ready = cohort.size() >= MIN_EDITIONS && cohort.stream().allMatch(Edition::reviewed);
        StringBuilder out = new StringBuilder("review ").append(ready ? "READY " : "HOLD ").append(cohort.size()).append('\n');
        if (cohort.isEmpty()) {
            return out.append("comparison NA\n").toString();
        }
        out.append("through ").append(latest.date()).append(' ').append(latest.config()).append('\n');
        feedback(out, sections, cohort);
        topics(out, cohort);
        for (Edition edition : cohort) {
            edition.claims().forEach((key, origins) -> {
                if (origins.containsValue("yes") && origins.containsValue("no")) {
                    out.append("conflict ").append(key).append(' ').append(edition.date()).append('\n');
                }
            });
        }
        for (int days : List.of(7, 30, 90)) {
            technologies(out, cohort, days);
        }
        return out.toString();
    }

    private static void feedback(StringBuilder out, Map<String, Section> ratings, List<Edition> cohort) {
        ratings.entrySet().stream().sorted(Comparator.comparingDouble((Map.Entry<String, Section> entry) ->
                entry.getValue().rated() == 0 ? -1 : entry.getValue().score()).reversed()).forEach(entry -> {
                    Section votes = entry.getValue();
                    out.append("section ").append(entry.getKey()).append(' ').append(ratio(votes.up(), votes.rated())).append('\n');
                });
        String order = ratings.entrySet().stream().filter(entry -> entry.getValue().rated() > 0)
                .sorted(Comparator.comparingDouble((Map.Entry<String, Section> entry) ->
                        entry.getValue().weight() * entry.getValue().score()).reversed())
                .map(Map.Entry::getKey).collect(Collectors.joining(" "));
        out.append("simulation ").append(order.isEmpty() ? UNKNOWN : order).append('\n');
        long useful = ratings.values().stream().mapToLong(Section::up).sum();
        String cost = UNKNOWN;
        if (useful > 0 && cohort.stream().allMatch(e -> e.cents() >= 0)) {
            long cents = cohort.stream().mapToLong(Edition::cents).sum();
            cost = BigDecimal.valueOf(cents, 2).divide(BigDecimal.valueOf(useful), 4, RoundingMode.HALF_UP).toPlainString();
        }
        out.append("usd_per_useful ").append(cost).append('\n');
    }

    private static void topics(StringBuilder out, List<Edition> cohort) {
        Set<String> current = cohort.getFirst().topics();
        if (cohort.size() < 2) {
            out.append("comparison NA\n");
        } else {
            Set<String> previous = cohort.get(1).topics();
            difference(out, "added", current, previous);
            difference(out, "removed", previous, current);
        }
        for (String topic : current) {
            List<Edition> matches = cohort.stream().filter(e -> e.topics().contains(topic)).toList();
            long streak = cohort.stream().takeWhile(e -> e.topics().contains(topic)).count();
            out.append("topic ").append(topic).append(' ').append(matches.size()).append(' ').append(streak)
                    .append(' ').append(matches.getLast().date()).append('\n');
        }
    }

    private static void difference(StringBuilder out, String name, Set<String> left, Set<String> right) {
        Set<String> changes = new TreeSet<>(left);
        changes.removeAll(right);
        out.append(name).append(' ').append(changes.isEmpty() ? "-" : String.join(" ", changes)).append('\n');
    }

    private static String ratio(int numerator, int denominator) {
        return denominator == 0 ? UNKNOWN : numerator + "/" + denominator;
    }

    private static void technologies(StringBuilder out, List<Edition> cohort, int days) {
        LocalDate end = cohort.getFirst().date();
        Map<String, Integer> current = new TreeMap<>();
        Map<String, Integer> prior = new TreeMap<>();
        int recent = 0;
        int previous = 0;
        for (Edition edition : cohort) {
            if (edition.date().isAfter(end.minusDays(days))) {
                recent++;
                edition.technologies().forEach(key -> current.merge(key, 1, Integer::sum));
            } else if (edition.date().isAfter(end.minusDays(2L * days))) {
                previous++;
                edition.technologies().forEach(key -> prior.merge(key, 1, Integer::sum));
            }
        }
        Set<String> keys = new TreeSet<>(current.keySet());
        keys.addAll(prior.keySet());
        for (String key : keys) {
            out.append("technology ").append(days).append(' ').append(key).append(' ')
                    .append(ratio(current.getOrDefault(key, 0), recent)).append(' ')
                    .append(ratio(prior.getOrDefault(key, 0), previous)).append('\n');
        }
    }
}
