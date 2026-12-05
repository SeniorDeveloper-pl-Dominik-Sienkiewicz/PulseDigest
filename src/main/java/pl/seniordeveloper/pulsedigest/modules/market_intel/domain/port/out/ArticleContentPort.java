package pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out;

import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ExtractedArticle;

import java.util.Optional;

/** Fetches and extracts readable article text and publication metadata for shortlisted URLs. */
public interface ArticleContentPort {

    Optional<ExtractedArticle> fetch(String url);
}
