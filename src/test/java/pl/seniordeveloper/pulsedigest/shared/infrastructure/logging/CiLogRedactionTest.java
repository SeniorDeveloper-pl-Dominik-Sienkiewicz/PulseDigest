package pl.seniordeveloper.pulsedigest.shared.infrastructure.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.classic.util.LogbackMDCAdapter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.core.env.Environment;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** The CI run log is public, so it is rendered here exactly as {@code application-ci.yaml} configures it. */
class CiLogRedactionTest {

    private static final String PRIVATE_DETAIL = "Failing row contains (synthetic-reader-hypothesis)";

    @Test
    void keepsTheStackOfANestedCauseButNotItsMessage() throws IOException {
        IllegalStateException failure = new IllegalStateException("Could not persist reader profile",
                new IllegalArgumentException(PRIVATE_DETAIL));
        failure.addSuppressed(new UnsupportedOperationException(PRIVATE_DETAIL));

        String rendered = renderInCi(failure);

        assertThat(rendered)
                .contains("Reader profile unavailable: Could not persist reader profile")
                .contains(IllegalArgumentException.class.getName())
                .contains("keepsTheStackOfANestedCauseButNotItsMessage")
                .doesNotContain(PRIVATE_DETAIL);
    }

    private static String renderInCi(Exception failure) throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        new YamlPropertySourceLoader().load("ci", new ClassPathResource("application-ci.yaml"))
                .forEach(environment.getPropertySources()::addFirst);
        LoggerContext context = new LoggerContext();
        context.setMDCAdapter(new LogbackMDCAdapter());
        context.putObject(Environment.class.getName(), environment);
        StructuredLogEncoder encoder = new StructuredLogEncoder();
        encoder.setContext(context);
        encoder.setFormat(environment.getRequiredProperty("logging.structured.format.console"));
        encoder.start();
        LoggingEvent event = new LoggingEvent(CiLogRedactionTest.class.getName(), context.getLogger("test"),
                Level.WARN, "Reader profile unavailable: {}", failure, new Object[] {failure.getMessage()});
        return new String(encoder.encode(event), StandardCharsets.UTF_8);
    }
}
