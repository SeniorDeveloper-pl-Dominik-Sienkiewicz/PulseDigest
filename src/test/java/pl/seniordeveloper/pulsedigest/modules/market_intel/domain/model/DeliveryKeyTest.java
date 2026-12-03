package pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeliveryKeyTest {

    private static final LocalDate EDITION = LocalDate.of(2026, 12, 3);

    @Test
    void theThreeFactoriesProduceTheirFr5KeyShapes() {
        assertThat(DeliveryKey.digest(EDITION).value()).isEqualTo("2026-12-03/digest");
        assertThat(DeliveryKey.failureAlert(EDITION, "job-42").value()).isEqualTo("2026-12-03/alert/job-42");
        assertThat(DeliveryKey.retrospective(LocalDate.of(2026, 9, 4), EDITION).value())
                .isEqualTo("2026-09-04..2026-12-03/retrospective");
    }

    @Test
    void aNullEmptyOrBlankKeyIsRefused() {
        assertThatThrownBy(() -> new DeliveryKey(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DeliveryKey("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DeliveryKey("   ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aKeyOf257CharactersIsRefused() {
        assertThatThrownBy(() -> new DeliveryKey("k".repeat(257))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aKeyOf256CharactersIsAccepted() {
        assertThat(new DeliveryKey("k".repeat(256)).value()).hasSize(256);
    }
}
