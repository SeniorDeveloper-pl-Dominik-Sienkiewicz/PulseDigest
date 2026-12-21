package pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import pl.seniordeveloper.pulsedigest.shared.util.UrlCanonicalizer;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * One edition: the editorial lead, the day's top three insights, the scored items and the signals
 * carrying their cross-source assessment.
 *
 * <p>Every {@code withX} copies through the private {@code Builder} below and names only the
 * component it replaces. Until N58 each one restated the full canonical constructor call,
 * so adding a component meant changing every wither, and an argument in the wrong position was
 * a silent bug rather than a compile error — several components are {@code List}s and {@code Set}s
 * the compiler will accept in each other's places. Adding a component now touches the record header,
 * the builder and the four-argument convenience constructor's delegation, and nothing else; the last
 * two both fail to compile until they are updated.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ReportData(
        @JsonProperty("email_preview") String emailPreview,
        String editorial,
        @JsonProperty("top_insights") List<String> topInsights,
        List<DigestItem> items,
        List<Signal> signals,
        @JsonProperty("weekly_recap") WeeklyRecap weeklyRecap,
        @JsonProperty("radar_accuracy") RadarAccuracy radarAccuracy,
        @JsonProperty("reader_profile") ReaderProfile readerProfile,
        @JsonProperty("dependency_releases") List<DependencyRelease> dependencyReleases,
        @JsonProperty("stack_affecting_urls") Set<String> stackAffectingUrls,
        @JsonProperty("calibration") Calibration calibration,
        @JsonProperty("eol_notices") List<EolNotice> eolNotices,
        @JsonProperty("saved_backlog") SavedBacklog savedBacklog,
        @JsonProperty("silent_sources") List<SourceIntake> silentSources,
        @JsonProperty("reading_budget") ReadingBudget readingBudget,
        @JsonProperty("calls_for_papers") List<CallForPapers> callsForPapers,
        @JsonProperty("regulatory_deadlines") List<RegulatoryDeadline> regulatoryDeadlines,
        @JsonProperty("stack_vulnerabilities") List<StackVulnerability> stackVulnerabilities,
        EditionProvenance provenance,
        @JsonIgnore Map<String, ExtractedArticle> extractedArticles
) {

    public ReportData {
        dependencyReleases = dependencyReleases != null ? List.copyOf(dependencyReleases) : List.of();
        stackAffectingUrls = stackAffectingUrls != null ? Set.copyOf(stackAffectingUrls) : Set.of();
        eolNotices = eolNotices != null ? List.copyOf(eolNotices) : List.of();
        silentSources = silentSources != null ? List.copyOf(silentSources) : List.of();
        callsForPapers = callsForPapers != null ? List.copyOf(callsForPapers) : List.of();
        regulatoryDeadlines = regulatoryDeadlines != null ? List.copyOf(regulatoryDeadlines) : List.of();
        stackVulnerabilities = stackVulnerabilities != null ? List.copyOf(stackVulnerabilities) : List.of();
        extractedArticles = extractedArticles != null ? Map.copyOf(extractedArticles) : Map.of();
    }

    /**
     * The shape the synthesis model returns: the four fields the LLM actually produces. Everything
     * else on this record is derived by the pipeline afterwards, so this is the one convenience
     * constructor that survived the F15 cull — it has a production caller, which is the whole test.
     *
     * <p>Its {@code this(...)} delegation is the one place besides the builder that still enumerates
     * every component, and it cannot be routed through the builder: {@code this(...)} has to be the
     * constructor's delegation and takes the components themselves, not an object carrying them. A
     * new component therefore needs a default added here too — but the compiler says so,
     * because the arity no longer matches.
     */
    public ReportData(String emailPreview, String editorial, List<String> topInsights, List<DigestItem> items) {
        this(emailPreview, editorial, topInsights, items, List.of(), null, null, null, List.of(),
                Set.of(), null, List.of(), null, List.of(), null, List.of(), List.of(), List.of(), null, Map.of());
    }

    public ReportData withSignals(List<Signal> newSignals) {
        return copy(builder -> builder.signals = newSignals);
    }

    /** Copy of this report carrying the Thursday "week in signals" block. */
    public ReportData withWeeklyRecap(WeeklyRecap recap) {
        return copy(builder -> builder.weeklyRecap = recap);
    }

    /** Copy of this report carrying the predictive radar's published hit rate. */
    public ReportData withRadarAccuracy(RadarAccuracy accuracy) {
        return copy(builder -> builder.radarAccuracy = accuracy);
    }

    /** Copy of this report carrying the reader model that shaped it — shown in the footer. */
    public ReportData withReaderProfile(ReaderProfile profile) {
        return copy(builder -> builder.readerProfile = profile);
    }

    /**
     * Copy of this report carrying the reader's own outdated dependencies (N07).
     *
     * <p>Rendered deterministically: these lines are a registry lookup against a build file, not
     * something the model should be asked to summarise or allowed to reword.
     */
    public ReportData withDependencyReleases(List<DependencyRelease> releases) {
        return copy(builder -> builder.dependencyReleases = releases);
    }

    /**
     * Copy of this report with a different editorial.
     *
     * <p>Replaced a five-argument constructor that the emergency-marker path used to rebuild the
     * report from parts. That constructor silently dropped every component it did not name — which
     * happened to be harmless where it was called, and would not have stayed harmless as the record
     * grew. A wither cannot drop anything.
     */
    public ReportData withEditorial(String newEditorial) {
        return copy(builder -> builder.editorial = newEditorial);
    }

    /** Copy of this report with a different item list — what the self-critique returns (N23). */
    public ReportData withItems(List<DigestItem> newItems) {
        return copy(builder -> builder.items = newItems);
    }

    /** Copy of this report carrying the conference deadlines still open (N09). */
    public ReportData withCallsForPapers(List<CallForPapers> calls) {
        return copy(builder -> builder.callsForPapers = calls);
    }

    /** Copy of this report naming the prompt and model that produced it (N26). */
    public ReportData withProvenance(EditionProvenance editionProvenance) {
        return copy(builder -> builder.provenance = editionProvenance);
    }

    /** Copy of this report carrying the deep-fetch metadata used by the post-synthesis quality gate. */
    public ReportData withExtractedArticles(Map<String, ExtractedArticle> articles) {
        return copy(builder -> builder.extractedArticles = articles);
    }

    /** Copy of this report carrying what it costs to read (N04). */
    public ReportData withReadingBudget(ReadingBudget budget) {
        return copy(builder -> builder.readingBudget = budget);
    }

    /** Copy of this report naming the sources that have gone quiet (N27). */
    public ReportData withSilentSources(List<SourceIntake> sources) {
        return copy(builder -> builder.silentSources = sources);
    }

    /** Copy of this report carrying what the reader saved and has not voted on since (N05). */
    public ReportData withSavedBacklog(SavedBacklog backlog) {
        return copy(builder -> builder.savedBacklog = backlog);
    }

    /** Copy of this report carrying the end-of-life dates due a line this edition (N08). */
    public ReportData withEolNotices(List<EolNotice> notices) {
        return copy(builder -> builder.eolNotices = notices);
    }

    /** Copy of this report carrying the regulatory deadlines due a line this edition. */
    public ReportData withRegulatoryDeadlines(List<RegulatoryDeadline> deadlines) {
        return copy(builder -> builder.regulatoryDeadlines = deadlines);
    }

    /** Copy of this report carrying deterministic stack vulnerabilities and patch versions. */
    public ReportData withStackVulnerabilities(List<StackVulnerability> vulnerabilities) {
        return copy(builder -> builder.stackVulnerabilities = vulnerabilities);
    }

    /** Copy of this report carrying the 🔴 hit rate the reader's own votes produced (N12). */
    public ReportData withCalibration(Calibration newCalibration) {
        return copy(builder -> builder.calibration = newCalibration);
    }

    /**
     * Copy of this report knowing which of its items name a dependency the reader ships (N06).
     *
     * <p>A set of URLs rather than a flag on the item: an advisory reaches the digest as something
     * the model wrote, and its link is the only field that still says which advisory it was.
     */
    public ReportData withStackAffectingUrls(Set<String> urls) {
        return copy(builder -> builder.stackAffectingUrls = urls);
    }

    /**
     * Safety-net canonicalization after synthesis: strips tracking parameters from item URLs, in
     * case one reached the model with them attached. Returns {@code this} when there was nothing to
     * change, so an untouched report keeps its identity.
     */
    public ReportData withCanonicalizedUrls() {
        if (items == null || items.isEmpty()) {
            return this;
        }
        List<DigestItem> cleaned = items.stream()
                .map(i -> new DigestItem(
                        i.title(),
                        UrlCanonicalizer.canonicalize(i.url()),
                        i.source(), i.category(), i.type(),
                        i.score(), i.engagementScore(), i.summary(), i.whyItMatters(), i.topicKey(),
                        i.signal(), i.action(), i.contentVerified()))
                .toList();
        return copy(builder -> builder.items = cleaned);
    }

    /**
     * Re-joins each item with the trusted metadata of the prompt item carrying the same canonical URL.
     * The model's echoed {@code source} and {@code engagement_score} are overwritten, and any item
     * whose URL was never in the prompt — a hallucination, or an exfiltration attempt riding on a
     * successful prompt injection — is dropped.
     */
    public ReportData withRejoinedMetadata(Map<String, PromptItemMeta> inputMeta) {
        if (items == null || items.isEmpty()) {
            return this;
        }
        List<DigestItem> rejoined = items.stream()
                .map(item -> rejoin(item, inputMeta))
                .filter(Objects::nonNull)
                .toList();
        return copy(builder -> builder.items = rejoined);
    }

    private static DigestItem rejoin(DigestItem item, Map<String, PromptItemMeta> inputMeta) {
        if (item.url() == null || item.url().isBlank()) {
            return null;
        }
        String canonical = UrlCanonicalizer.canonicalize(item.url());
        PromptItemMeta meta = inputMeta.get(canonical);
        if (meta == null) {
            return null;
        }
        return new DigestItem(item.title(), canonical, meta.source(), item.category(), item.type(),
                item.score(), meta.engagementScore(), item.summary(), item.whyItMatters(), item.topicKey(),
                item.signal(), item.action(), item.contentVerified());
    }

    private ReportData copy(Consumer<Builder> update) {
        final Builder builder = new Builder(this);
        update.accept(builder);
        return builder.build();
    }

    /**
     * Mutable intermediate for the withers: the only place that still spells out the canonical
     * constructor's arguments in order.
     *
     * <p>{@code build()} goes through that constructor rather than assigning the record's fields, so
     * the compact constructor's {@code List.copyOf} and null-to-empty normalisation runs on every
     * copy and no mutable collection reaches a component. The class is private and so is
     * {@code copy()}: the mutable intermediate never escapes to a caller. A new component needs
     * one field, one copy assignment and a constructor argument here; its wither names the field
     * directly without defining an additional setter.
     */
    private static final class Builder {

        private String emailPreview;
        private String editorial;
        private List<String> topInsights;
        private List<DigestItem> items;
        private List<Signal> signals;
        private WeeklyRecap weeklyRecap;
        private RadarAccuracy radarAccuracy;
        private ReaderProfile readerProfile;
        private List<DependencyRelease> dependencyReleases;
        private Set<String> stackAffectingUrls;
        private Calibration calibration;
        private List<EolNotice> eolNotices;
        private SavedBacklog savedBacklog;
        private List<SourceIntake> silentSources;
        private ReadingBudget readingBudget;
        private List<CallForPapers> callsForPapers;
        private List<RegulatoryDeadline> regulatoryDeadlines;
        private List<StackVulnerability> stackVulnerabilities;
        private EditionProvenance provenance;
        private Map<String, ExtractedArticle> extractedArticles;

        private Builder(ReportData source) {
            this.emailPreview = source.emailPreview();
            this.editorial = source.editorial();
            this.topInsights = source.topInsights();
            this.items = source.items();
            this.signals = source.signals();
            this.weeklyRecap = source.weeklyRecap();
            this.radarAccuracy = source.radarAccuracy();
            this.readerProfile = source.readerProfile();
            this.dependencyReleases = source.dependencyReleases();
            this.stackAffectingUrls = source.stackAffectingUrls();
            this.calibration = source.calibration();
            this.eolNotices = source.eolNotices();
            this.savedBacklog = source.savedBacklog();
            this.silentSources = source.silentSources();
            this.readingBudget = source.readingBudget();
            this.callsForPapers = source.callsForPapers();
            this.regulatoryDeadlines = source.regulatoryDeadlines();
            this.stackVulnerabilities = source.stackVulnerabilities();
            this.provenance = source.provenance();
            this.extractedArticles = source.extractedArticles();
        }

        private ReportData build() {
            return new ReportData(emailPreview, editorial, topInsights, items, signals, weeklyRecap,
                    radarAccuracy, readerProfile, dependencyReleases, stackAffectingUrls, calibration,
                    eolNotices, savedBacklog, silentSources, readingBudget, callsForPapers,
                    regulatoryDeadlines, stackVulnerabilities, provenance, extractedArticles);
        }

    }
}
