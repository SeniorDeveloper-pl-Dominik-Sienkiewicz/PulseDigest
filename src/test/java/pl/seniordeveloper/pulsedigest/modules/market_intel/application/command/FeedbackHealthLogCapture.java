package pl.seniordeveloper.pulsedigest.modules.market_intel.application.command;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.filter.Filter;
import ch.qos.logback.core.read.ListAppender;
import ch.qos.logback.core.spi.FilterReply;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** Captures the processor's events for one run independently of the console formatter. */
final class FeedbackHealthLogCapture implements AutoCloseable {

    private final String jobId;
    private final String previousJobId = MDC.get("jobId");
    private final Logger logger = (Logger) LoggerFactory.getLogger(GenerateMarketReportProcessor.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    FeedbackHealthLogCapture(String jobId) {
        this.jobId = jobId;
        appender.addFilter(new Filter<>() {
            @Override
            public FilterReply decide(ILoggingEvent event) {
                // Snapshot the MDC at emission time, while the originating thread owns it.
                event.prepareForDeferredProcessing();
                return jobId.equals(event.getMDCPropertyMap().get("jobId")) ? FilterReply.ACCEPT : FilterReply.DENY;
            }
        });
        appender.start();
        logger.addAppender(appender);
        MDC.put("jobId", jobId);
    }

    void assertSanitizedFailure() {
        assertThat(appender.list).filteredOn(event -> Level.ERROR.equals(event.getLevel())).singleElement()
                .satisfies(event -> {
                    assertThat(event.getMessage()).isEqualTo("Feedback health");
                    assertThat(event.getMDCPropertyMap()).containsEntry("jobId", jobId);
                    assertThat(event.getThrowableProxy()).isNull();
                    assertThat(event.getKeyValuePairs()).extracting(field -> field.key, field -> field.value)
                            .containsExactlyInAnyOrder(tuple("status", "ERROR"), tuple("lookbackDays", 30),
                                    tuple("errorType", "IllegalStateException"));
                });
        assertThat(appender.list).filteredOn(event -> "Feedback health".equals(event.getMessage())).hasSize(1);
        assertThat(appender.list).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain("private-details", "Error during report generation");
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Override
    public void close() {
        logger.detachAppender(appender);
        appender.stop();
        if (previousJobId == null) {
            MDC.remove("jobId");
        } else {
            MDC.put("jobId", previousJobId);
        }
    }
}
