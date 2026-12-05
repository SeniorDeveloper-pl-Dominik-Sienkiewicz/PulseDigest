package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.LabAnnouncement;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.CncfProjectUpdate;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ConferenceTalk;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.GithubRepo;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.HackerNewsPost;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.HuggingFaceModel;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.JepUpdate;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ProductHuntPost;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RadarEntry;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RedditPost;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ResearchPaper;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.SourceDisablePolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RawCounts;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ResearchResult;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.RssItem;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SecurityAdvisory;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SocialPost;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SourceFetchReport;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.SoftwareRelease;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.Tweet;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.WebSearchHit;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.policy.ResearchPolicy;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.MarketIntelligencePort;
import pl.seniordeveloper.pulsedigest.shared.async.AsyncQualifiers;
import pl.seniordeveloper.pulsedigest.shared.util.UrlCanonicalizer;

import java.time.LocalDateTime;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Stream;

@Slf4j
@RequiredArgsConstructor
@Service
public class MarketResearchService {

    private static final Duration SOURCE_TIMEOUT = Duration.ofSeconds(90);

    private final MarketIntelligencePort intelligencePort;
    private final ResearchPolicy researchPolicy;
    @Qualifier(AsyncQualifiers.DATA_FETCH_EXECUTOR)
    private final Executor taskExecutor;
    private final SourceDisablePolicy sourceDisablePolicy;

    public ResearchResult fetchAndFilter() {
        log.info("Starting market research data gathering...");

        CompletableFuture<FetchOutcome<Tweet>> futureInfluencer =
                fetchSource("Twitter/X influencer", intelligencePort::fetchInfluencerTweets);
        CompletableFuture<FetchOutcome<Tweet>> futureTopic =
                fetchSource("Twitter/X topic", intelligencePort::fetchTopicTweets);
        CompletableFuture<FetchOutcome<Tweet>> futureAnthropic =
                fetchSource("Twitter/X Anthropic", intelligencePort::fetchAnthropicTweets);
        CompletableFuture<FetchOutcome<HackerNewsPost>> futureHn =
                fetchSource("Hacker News", intelligencePort::fetchTopDiscussions);
        CompletableFuture<FetchOutcome<GithubRepo>> futureGh =
                fetchSource("GitHub", intelligencePort::fetchTrendingRepos);
        CompletableFuture<FetchOutcome<RssItem>> futureRss =
                fetchSource("RSS", intelligencePort::fetchRssItems);
        CompletableFuture<FetchOutcome<RedditPost>> futureReddit =
                fetchSource("Reddit", intelligencePort::fetchRedditPosts);
        CompletableFuture<FetchOutcome<ResearchPaper>> futurePapers =
                fetchSource("arXiv", intelligencePort::fetchLatestPapers);
        CompletableFuture<FetchOutcome<SoftwareRelease>> futureReleases =
                fetchSource("GitHub Releases", intelligencePort::fetchLatestReleases);
        CompletableFuture<FetchOutcome<HuggingFaceModel>> futureHf =
                fetchSource("Hugging Face", intelligencePort::fetchTrendingModels);
        CompletableFuture<FetchOutcome<ProductHuntPost>> futurePh =
                fetchSource("Product Hunt", intelligencePort::fetchProductLaunches);
        CompletableFuture<FetchOutcome<SecurityAdvisory>> futureAdvisories =
                fetchSource("Security Advisories", intelligencePort::fetchSecurityAdvisories);
        CompletableFuture<FetchOutcome<JepUpdate>> futureJep =
                fetchSource("OpenJDK JEP", intelligencePort::fetchJepUpdates);
        CompletableFuture<FetchOutcome<CncfProjectUpdate>> futureCncf =
                fetchSource("CNCF Landscape", intelligencePort::fetchCncfLandscapeChanges);
        CompletableFuture<FetchOutcome<RadarEntry>> futureRadar =
                fetchSource("Tech Radar", intelligencePort::fetchTechRadarEntries);
        CompletableFuture<FetchOutcome<ConferenceTalk>> futureTalks =
                fetchSource("Conference Talks", intelligencePort::fetchConferenceTalks);
        CompletableFuture<FetchOutcome<SocialPost>> futureSocial =
                fetchSource("Social", intelligencePort::fetchSocialPosts);
        CompletableFuture<FetchOutcome<LabAnnouncement>> futureAnnouncements =
                fetchSource("Lab Announcements", intelligencePort::fetchLabAnnouncements);
        CompletableFuture<FetchOutcome<WebSearchHit>> futureWebSearch =
                fetchSource("Web Search", intelligencePort::fetchWebSearchHits);

        CompletableFuture.allOf(futureInfluencer, futureTopic, futureAnthropic, futureHn, futureGh,
                futureRss, futureReddit, futurePapers, futureReleases,
                futureHf, futurePh, futureAdvisories,
                futureJep, futureCncf, futureRadar, futureTalks, futureSocial,
                futureAnnouncements, futureWebSearch).join();

        FetchOutcome<Tweet> influencer = futureInfluencer.join();
        FetchOutcome<Tweet> topic = futureTopic.join();
        FetchOutcome<Tweet> anthropic = futureAnthropic.join();
        FetchOutcome<HackerNewsPost> hn = futureHn.join();
        FetchOutcome<GithubRepo> gh = futureGh.join();
        FetchOutcome<RssItem> rss = futureRss.join();
        FetchOutcome<RedditPost> reddit = futureReddit.join();
        FetchOutcome<ResearchPaper> papers = futurePapers.join();
        FetchOutcome<SoftwareRelease> releases = futureReleases.join();
        FetchOutcome<HuggingFaceModel> hf = futureHf.join();
        FetchOutcome<ProductHuntPost> ph = futurePh.join();
        FetchOutcome<SecurityAdvisory> advisories = futureAdvisories.join();
        FetchOutcome<JepUpdate> jep = futureJep.join();
        FetchOutcome<CncfProjectUpdate> cncf = futureCncf.join();
        FetchOutcome<RadarEntry> radar = futureRadar.join();
        FetchOutcome<ConferenceTalk> talks = futureTalks.join();
        FetchOutcome<SocialPost> social = futureSocial.join();
        FetchOutcome<LabAnnouncement> announcements = futureAnnouncements.join();
        FetchOutcome<WebSearchHit> webSearch = futureWebSearch.join();

        List<Tweet> rawInfluencer = influencer.items();
        List<Tweet> rawTopic = topic.items();
        List<Tweet> rawAnthropic = anthropic.items();
        List<HackerNewsPost> rawHn = hn.items();
        List<GithubRepo> rawGh = gh.items();
        List<RssItem> rawRss = rss.items();
        List<RedditPost> rawReddit = reddit.items();
        List<ResearchPaper> rawPapers = papers.items();
        List<SoftwareRelease> rawReleases = releases.items();
        List<HuggingFaceModel> rawHf = hf.items();
        List<ProductHuntPost> rawPh = ph.items();
        List<SecurityAdvisory> rawAdvisories = advisories.items();
        List<JepUpdate> rawJep = jep.items();
        List<CncfProjectUpdate> rawCncf = cncf.items();
        List<RadarEntry> rawRadar = radar.items();
        List<ConferenceTalk> rawTalks = talks.items();
        List<SocialPost> rawSocial = social.items();
        List<LabAnnouncement> rawAnnouncements = announcements.items();
        List<WebSearchHit> rawWebSearch = webSearch.items();
        List<SourceFetchReport> sourceFetchReports = Stream.of(
                        influencer.report(), topic.report(), anthropic.report(), hn.report(), gh.report(),
                        rss.report(), reddit.report(), papers.report(), releases.report(), hf.report(), ph.report(),
                        advisories.report(), jep.report(), cncf.report(),
                        radar.report(), talks.report(), social.report(), announcements.report(),
                        webSearch.report())
                .toList();

        Set<String> authorityUsernames = Set.copyOf(researchPolicy.authorityUsernames());
        int minLikes = researchPolicy.minLikes();
        int daysBack = researchPolicy.daysBack();
        ZonedDateTime cutoff = ZonedDateTime.now(ZoneOffset.UTC).minusDays(daysBack);

        // Authority accounts get relaxed relevance check — their signal-to-noise is high by definition
        List<Tweet> filteredAuthority = Stream.concat(rawInfluencer.stream(), rawAnthropic.stream())
                .filter(t -> isFromAuthority(t, authorityUsernames))
                .filter(t -> t.likeCount() >= minLikes)
                .filter(t -> isRecent(t.createdAt(), cutoff))
                .toList();

        // All other tracked accounts — apply relevance keyword filter
        List<Tweet> filteredTracked = Stream.concat(rawInfluencer.stream(), rawAnthropic.stream())
                .filter(t -> !isFromAuthority(t, authorityUsernames))
                .filter(t -> t.likeCount() >= minLikes)
                .filter(t -> isRecent(t.createdAt(), cutoff))
                .filter(this::isRelevant)
                .toList();

        List<Tweet> filteredTopic = rawTopic.stream()
                .filter(t -> t.likeCount() >= minLikes)
                .filter(t -> isRecent(t.createdAt(), cutoff))
                .toList();

        List<Tweet> finalTweets = Stream.concat(
                        Stream.concat(filteredAuthority.stream(), filteredTracked.stream()),
                        filteredTopic.stream())
                .distinct()
                .sorted((a, b) -> Integer.compare(b.likeCount(), a.likeCount()))
                .limit(40)
                .toList();

        return new ResearchResult(
                finalTweets,
                rawHn.stream().map(MarketResearchService::canonicalize).toList(),
                rawGh.stream().map(MarketResearchService::canonicalize).toList(),
                rawRss.stream().map(MarketResearchService::canonicalize).toList(),
                rawReddit.stream().map(MarketResearchService::canonicalize).toList(),
                rawPapers.stream().map(MarketResearchService::canonicalize).toList(),
                rawReleases.stream().map(MarketResearchService::canonicalize).toList(),
                rawHf.stream().map(MarketResearchService::canonicalize).toList(),
                rawPh.stream().map(MarketResearchService::canonicalize).toList(),
                rawAdvisories.stream().map(MarketResearchService::canonicalize).toList(),
                rawJep.stream().map(MarketResearchService::canonicalize).toList(),
                rawCncf.stream().map(MarketResearchService::canonicalize).toList(),
                rawRadar.stream().map(MarketResearchService::canonicalize).toList(),
                rawTalks.stream().map(MarketResearchService::canonicalize).toList(),
                rawAnnouncements.stream().map(MarketResearchService::canonicalize).toList(),
                rawSocial.stream().map(MarketResearchService::canonicalize).toList(),
                rawWebSearch.stream().map(MarketResearchService::canonicalize).toList(),
                LocalDateTime.now(ZoneOffset.UTC),
                RawCounts.builder()
                        .tweets(rawInfluencer.size() + rawTopic.size() + rawAnthropic.size())
                        .hackerNews(rawHn.size())
                        .github(rawGh.size())
                        .rss(rawRss.size())
                        .reddit(rawReddit.size())
                        .build(),
                sourceFetchReports
        );
    }

    private <T> CompletableFuture<FetchOutcome<T>> fetchSource(String sourceName, Supplier<List<T>> supplier) {
        // N27. One short-circuit for sixteen sources, because every fetch goes through here. A
        // disabled source costs nothing — no call, no timeout budget, no prompt slot — and still
        // leaves a report, so the footer can say it is off rather than letting it vanish.
        if (sourceDisablePolicy.isDisabled(sourceName)) {
            log.info("{} is disabled by configuration — not fetched", sourceName);
            return CompletableFuture.completedFuture(
                    new FetchOutcome<>(List.of(), SourceFetchReport.disabled(sourceName)));
        }
        Instant start = Instant.now();
        return CompletableFuture.supplyAsync(supplier, taskExecutor)
                .orTimeout(SOURCE_TIMEOUT.toSeconds(), TimeUnit.SECONDS)
                .handle((items, throwable) -> {
                    long elapsed = Duration.between(start, Instant.now()).toMillis();
                    if (throwable != null) {
                        String message = rootMessage(throwable);
                        log.warn("{} fetch failed after {}ms: {}", sourceName, elapsed, message);
                        return new FetchOutcome<>(
                                List.of(),
                                SourceFetchReport.failed(sourceName, elapsed, message));
                    }
                    List<T> safeItems = items != null ? items : List.of();
                    return new FetchOutcome<>(
                            safeItems,
                            SourceFetchReport.success(sourceName, safeItems.size(), elapsed));
                });
    }

    private static String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) {
            current = current.getCause();
        }
        return current.getMessage() != null ? current.getMessage() : current.getClass().getSimpleName();
    }

    private record FetchOutcome<T>(List<T> items, SourceFetchReport report) {
    }

    // ── URL canonicalization at the source boundary ──────────────────────────
    // Strip tracking params (utm_*, fbclid, etc.) zaraz po fetchu, zanim cokolwiek
    // dalej w pipeline zobaczy URL. Tweet pomijamy — record nie ma pola url.

    private static HackerNewsPost canonicalize(HackerNewsPost p) {
        return new HackerNewsPost(p.title(), UrlCanonicalizer.canonicalize(p.url()), p.points());
    }

    private static GithubRepo canonicalize(GithubRepo r) {
        return new GithubRepo(r.name(), r.description(), r.stars(), UrlCanonicalizer.canonicalize(r.url()));
    }

    private static RssItem canonicalize(RssItem r) {
        return new RssItem(r.title(), UrlCanonicalizer.canonicalize(r.url()), r.description(), r.feedName());
    }

    private static RedditPost canonicalize(RedditPost r) {
        return new RedditPost(r.title(), UrlCanonicalizer.canonicalize(r.url()), r.score(), r.subreddit());
    }

    private static ResearchPaper canonicalize(ResearchPaper p) {
        return new ResearchPaper(p.arxivId(), p.title(), p.abstractText(), p.authors(),
                UrlCanonicalizer.canonicalize(p.url()), p.primaryCategory(), p.publishedAt());
    }

    private static SoftwareRelease canonicalize(SoftwareRelease r) {
        return new SoftwareRelease(r.repoFullName(), r.version(), r.releaseNotesExcerpt(),
                UrlCanonicalizer.canonicalize(r.url()), r.releasedAt());
    }

    private static HuggingFaceModel canonicalize(HuggingFaceModel m) {
        return new HuggingFaceModel(m.id(), m.author(), m.downloads(), m.likes(),
                m.lastModified(), m.pipelineTag(), UrlCanonicalizer.canonicalize(m.url()));
    }

    private static ProductHuntPost canonicalize(ProductHuntPost p) {
        return new ProductHuntPost(p.name(), p.tagline(), UrlCanonicalizer.canonicalize(p.url()),
                p.votesCount(), p.topics(), p.createdAt());
    }

    private static SecurityAdvisory canonicalize(SecurityAdvisory a) {
        return new SecurityAdvisory(a.ghsaId(), a.summary(), a.severity(), a.publishedAt(),
                a.affectedEcosystems(), UrlCanonicalizer.canonicalize(a.url()), a.affectedPackages());
    }

    private static JepUpdate canonicalize(JepUpdate j) {
        return new JepUpdate(j.jepId(), j.title(), j.status(), j.updatedAt(),
                UrlCanonicalizer.canonicalize(j.url()));
    }

    private static CncfProjectUpdate canonicalize(CncfProjectUpdate c) {
        return new CncfProjectUpdate(c.projectName(), c.category(), c.status(), c.description(),
                UrlCanonicalizer.canonicalize(c.url()), c.updatedAt());
    }

    private static RadarEntry canonicalize(RadarEntry r) {
        return new RadarEntry(r.name(), r.ring(), r.quadrant(), r.description(),
                UrlCanonicalizer.canonicalize(r.url()));
    }

    private static ConferenceTalk canonicalize(ConferenceTalk t) {
        return new ConferenceTalk(t.title(), t.channelName(), t.conferenceName(),
                UrlCanonicalizer.canonicalize(t.url()), t.publishedAt(), t.viewCount());
    }

    private static LabAnnouncement canonicalize(LabAnnouncement a) {
        return new LabAnnouncement(a.title(), UrlCanonicalizer.canonicalize(a.url()),
                a.summary(), a.source(), a.publishedAt());
    }

    private static SocialPost canonicalize(SocialPost p) {
        return new SocialPost(p.network(), p.author(), p.text(),
                UrlCanonicalizer.canonicalize(p.url()), p.likeCount());
    }

    private static WebSearchHit canonicalize(WebSearchHit h) {
        return new WebSearchHit(h.title(), UrlCanonicalizer.canonicalize(h.url()),
                h.queryLabel(), h.pool(), h.snippet(), h.publishedAt(), h.provider());
    }

    private boolean isFromAuthority(Tweet tweet, Set<String> authorities) {
        if (authorities.isEmpty()) {
            return true;
        }
        String username = tweet.authorUsername().toLowerCase();
        return authorities.stream().anyMatch(auth -> auth.toLowerCase().equals(username));
    }

    private boolean isRecent(String createdAt, ZonedDateTime cutoff) {
        if (createdAt == null || createdAt.isBlank()) {
            return true;
        }
        try {
            ZonedDateTime tweetTime = ZonedDateTime.parse(createdAt, DateTimeFormatter.ISO_DATE_TIME);
            return tweetTime.isAfter(cutoff);
        } catch (Exception _) {
            return true;
        }
    }

    private boolean isRelevant(Tweet tweet) {
        if (tweet.text() == null) {
            return false;
        }
        String lower = tweet.text().toLowerCase();
        return researchPolicy.relevanceKeywords().stream().anyMatch(lower::contains);
    }
}
