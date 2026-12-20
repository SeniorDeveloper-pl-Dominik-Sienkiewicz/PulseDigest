package pl.seniordeveloper.pulsedigest.modules.market_intel.application;

import org.junit.jupiter.api.Test;
import pl.seniordeveloper.pulsedigest.modules.market_intel.application.error.MarketIntelError;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ArchivedEdition;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ArchiveSitePort;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out.ReportHistoryPort;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ArchivePublishServiceTest {

    private final ReportHistoryPort history = mock(ReportHistoryPort.class);
    private final ArchiveSitePort site = mock(ArchiveSitePort.class);
    private final ArchivePublishService service = new ArchivePublishService(history, site);

    @Test
    void emptyHistoryCannotOverwriteTheArchive() {
        when(history.archivedEditions(90)).thenReturn(List.of());

        assertThat(service.publish(90).getError()).isEqualTo(new MarketIntelError.ArchiveEmpty(90));
        verifyNoInteractions(site);
    }

    @Test
    void nonemptyHistoryIsWrittenAndCounted() {
        var editions = List.of(mock(ArchivedEdition.class));
        when(history.archivedEditions(90)).thenReturn(editions);

        assertThat(service.publish(90).getValue()).isEqualTo(1);
        verify(site).write(editions);
    }
}
