package pl.seniordeveloper.pulsedigest.modules.market_intel.domain.port.out;

import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.DeliveryKey;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ReportData;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.EmailDeliveryReceipt;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.QuotaAlert;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.ResearchResult;
import pl.seniordeveloper.pulsedigest.modules.market_intel.domain.model.Retrospective;

/**
 * Output port for delivering generated reports.
 *
 * <p>Every send carries a {@link DeliveryKey}. The provider uses it as the send's idempotency key:
 * a repeat of the same send with the same key within the provider's window (24 h for Resend) is
 * recognised as the message already accepted rather than delivered again, so an HTTP retry after a
 * lost response, or a rerun of the same edition, cannot put a second copy in the inbox.
 */
public interface EmailDeliveryPort {

    /** Sends one edition's digest, keyed by {@link DeliveryKey#digest}. */
    EmailDeliveryReceipt send(ReportData report, ResearchResult research, DeliveryKey key);

    /**
     * Sends a standalone alert email when the digest could not be produced at all (e.g. the LLM
     * provider ran out of credits, or every data source was rate-limited), so the recipient still
     * learns which account to top up. Keyed by {@link DeliveryKey#failureAlert}, so one failed run
     * sends one alert.
     */
    EmailDeliveryReceipt sendQuotaAlert(QuotaAlert alert, DeliveryKey key);

    /**
     * Sends the quarterly retrospective (N20). A separate method rather than another shape of
     * {@code send}: it carries no research, no scoring and no feedback links, and pretending it is
     * an edition would mean passing three arguments that have no meaning for it. Keyed by
     * {@link DeliveryKey#retrospective}, so one window is sent once.
     */
    EmailDeliveryReceipt sendRetrospective(Retrospective retrospective, DeliveryKey key);
}
