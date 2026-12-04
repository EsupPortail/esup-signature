package org.esupportail.esupsignature;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.TestWatcher;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/** Keeps deliberately triggered logs available for diagnosis when a test fails. */
public class ExpectedErrorLogsExtension implements BeforeEachCallback, AfterEachCallback, TestWatcher {

    private final List<Capture> captures = new ArrayList<>();

    public ExpectedErrorLogsExtension(Class<?>... sources) {
        for (Class<?> source : sources) {
            captures.add(new Capture((Logger) LoggerFactory.getLogger(source)));
        }
    }

    @Override
    public void beforeEach(ExtensionContext context) {
        for (Capture capture : captures) {
            capture.previousAdditivity = capture.logger.isAdditive();
            capture.appender.list.clear();
            capture.appender.start();
            capture.logger.addAppender(capture.appender);
            capture.logger.setAdditive(false);
        }
    }

    @Override
    public void afterEach(ExtensionContext context) {
        for (Capture capture : captures) {
            capture.logger.setAdditive(capture.previousAdditivity);
            capture.logger.detachAppender(capture.appender);
            capture.appender.stop();
        }
    }

    @Override
    public void testFailed(ExtensionContext context, Throwable cause) {
        for (Capture capture : captures) {
            for (ILoggingEvent event : capture.appender.list) {
                capture.logger.callAppenders(event);
            }
        }
    }

    private static class Capture {
        private final Logger logger;
        private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
        private boolean previousAdditivity;

        private Capture(Logger logger) {
            this.logger = logger;
        }
    }
}
