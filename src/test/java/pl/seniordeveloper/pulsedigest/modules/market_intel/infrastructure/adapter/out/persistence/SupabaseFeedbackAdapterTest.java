package pl.seniordeveloper.pulsedigest.modules.market_intel.infrastructure.adapter.out.persistence;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.env.MockEnvironment;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SupabaseFeedbackAdapterTest {

    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class);
    private final SupabaseFeedbackAdapter adapter = new SupabaseFeedbackAdapter(jdbc);
    private final Logger logger = (Logger) LoggerFactory.getLogger(SupabaseFeedbackAdapter.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void setUp() {
        MDC.put("jobId", "feedback-test-run");
        appender.start();
        logger.addAppender(appender);
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(statement.param(any(OffsetDateTime.class))).thenReturn(statement);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        appender.stop();
        MDC.remove("jobId");
    }

    @Test
    void reportsSuccessfulZeroVotesWhenNoFeedbackRowsExist() {
        returnRows(List.of());

        assertThat(adapter.netVotesBySource(10)).isEmpty();
        assertHealth("READ", 0L);
    }

    @Test
    void countsBalancedVotesWithoutLoggingSourceLabels() throws SQLException {
        returnRows(List.of(row("private-source", 0, 2)));

        assertThat(adapter.netVotesBySource(10)).containsExactlyEntriesOf(Map.of("private-source", 0));
        assertHealth("READ", 2L);
        assertThat(appender.list).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain("private-source");
            assertThat(event.getKeyValuePairs()).allSatisfy(field -> assertThat(field.value).isNotEqualTo("private-source"));
        });
    }

    @Test
    void countsVotesWithoutASourceWhileKeepingThemOutOfScoring() throws SQLException {
        returnRows(List.of(row(null, 1, 1), row("source", 0, 0)));

        assertThat(adapter.netVotesBySource(10)).containsExactlyEntriesOf(Map.of("source", 0));
        assertHealth("READ", 1L);
    }

    @Test
    void leavesReadFailureToThePipelineWithoutInventingAZeroCount() {
        when(statement.param(any(OffsetDateTime.class))).thenThrow(new DataAccessResourceFailureException("private-details"));

        assertThatThrownBy(() -> adapter.netVotesBySource(10)).isInstanceOf(DataAccessResourceFailureException.class);
        assertThat(appender.list).isEmpty();
        assertThat(appender.list).allSatisfy(event -> assertThat(event.getFormattedMessage()).doesNotContain("private-details"));
    }

    @SuppressWarnings("unchecked")
    private void returnRows(List<ResultSet> rows) {
        when(statement.<Object>query(any(RowMapper.class))).thenAnswer(invocation -> {
            RowMapper<Object> mapper = invocation.getArgument(0);
            JdbcClient.MappedQuerySpec<Object> query = mock(JdbcClient.MappedQuerySpec.class);
            List<Object> mapped = new java.util.ArrayList<>();
            for (ResultSet row : rows) {
                mapped.add(mapper.mapRow(row, mapped.size()));
            }
            when(query.list()).thenReturn(mapped);
            return query;
        });
    }

    private static ResultSet row(String source, int netVotes, long voteCount) throws SQLException {
        ResultSet row = mock(ResultSet.class);
        when(row.getString("source")).thenReturn(source);
        when(row.getInt("net_votes")).thenReturn(netVotes);
        when(row.getLong("vote_count")).thenReturn(voteCount);
        return row;
    }

    private void assertHealth(String status, long voteCount) {
        assertThat(appender.list).filteredOn(event -> event.getMessage().equals("Feedback health"))
                .singleElement().satisfies(event -> {
                    assertThat(event.getKeyValuePairs()).anySatisfy(field -> {
                        assertThat(field.key).isEqualTo("status");
                        assertThat(field.value).isEqualTo(status);
                    });
                    assertThat(event.getKeyValuePairs()).anySatisfy(field -> {
                        assertThat(field.key).isEqualTo("voteCount");
                        assertThat(field.value).isEqualTo(voteCount);
                    });
                    var context = new LoggerContext();
                    context.putObject(Environment.class.getName(), new MockEnvironment());
                    var encoder = new StructuredLogEncoder();
                    encoder.setContext(context);
                    encoder.setFormat("ecs");
                    encoder.start();
                    try {
                        String json = new String(encoder.encode(event), StandardCharsets.UTF_8);
                        assertThat(json).contains("\"status\":\"" + status + "\"", "\"voteCount\":" + voteCount,
                                        "\"jobId\":\"feedback-test-run\"").doesNotContain("private-source");
                    } finally {
                        encoder.stop();
                        context.stop();
                    }
                });
    }
}
