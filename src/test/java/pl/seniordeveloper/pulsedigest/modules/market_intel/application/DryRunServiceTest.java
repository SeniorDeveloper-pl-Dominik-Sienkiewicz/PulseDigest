package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.error.MarketIntelError;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.EditionArchivePort;

import java.io.IOException;
import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DryRunServiceTest {

    @Test
    void committedSampleIsRenderedAndArchived() {
        var archive = mock(EditionArchivePort.class);
        var mapper = new ObjectMapper().registerModule(new JavaTimeModule());

        assertThat(new DryRunService(mapper, archive).render().getValue()).isNull();
        verify(archive).archive(any(), any());
    }

    @Test
    void unreadableSampleCannotBeArchived() throws IOException {
        var mapper = mock(ObjectMapper.class);
        var archive = mock(EditionArchivePort.class);
        when(mapper.readTree(any(InputStream.class))).thenThrow(new IOException("synthetic failure"));

        assertThat(new DryRunService(mapper, archive).render().getError())
                .isInstanceOf(MarketIntelError.DryRunFailed.class);
        verifyNoInteractions(archive);
    }
}
