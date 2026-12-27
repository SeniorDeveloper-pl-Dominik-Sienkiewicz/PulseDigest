package pl.seniordeveloper.pulsedigest.shared.infrastructure.logging;

import org.springframework.boot.logging.StackTracePrinter;
import org.springframework.boot.logging.StandardStackTracePrinter;

import java.io.IOException;

/**
 * Prints the exception types and frames of a whole cause chain, and none of the messages.
 *
 * <p>The run log of this repository is public. A nested message can quote a rejected database row or
 * a provider's response body, which the wrapping exception was written to keep out. The message a
 * log statement chooses to print is unaffected. Named by {@code application-ci.yaml}.
 */
public final class MessageFreeStackTracePrinter implements StackTracePrinter {

    private static final StackTracePrinter DELEGATE = StandardStackTracePrinter.rootLast()
            .withFormatter(throwable -> throwable.getClass().getName());

    @Override
    public void printStackTrace(Throwable throwable, Appendable out) throws IOException {
        DELEGATE.printStackTrace(throwable, out);
    }
}
