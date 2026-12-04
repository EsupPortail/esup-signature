package org.esupportail.esupsignature;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class ExpectedErrorLogsExtensionTest {

    @Test
    void capturesExpectedErrorsRestoresLoggingAndReplaysDiagnosticsOnFailure() {
        Logger logger = (Logger) LoggerFactory.getLogger(ExpectedErrorLogsExtensionTest.class);
        Logger parent = (Logger) LoggerFactory.getLogger("org.esupportail.esupsignature");
        boolean previousAdditivity = logger.isAdditive();
        boolean previousParentAdditivity = parent.isAdditive();
        ListAppender<ILoggingEvent> output = new ListAppender<>();
        output.start();
        parent.addAppender(output);
        parent.setAdditive(false);
        logger.setAdditive(true);
        ExpectedErrorLogsExtension extension = new ExpectedErrorLogsExtension(ExpectedErrorLogsExtensionTest.class);
        try {
            extension.beforeEach(null);
            try {
                logger.error("Simulated unavailability", new IOException("unavailable"));
                assertThat(output.list).isEmpty();
            } finally {
                extension.afterEach(null);
            }
            assertThat(logger.isAdditive()).isTrue();
            extension.testFailed(null, new AssertionError("Failed assertion"));
            assertThat(output.list).singleElement().satisfies(event -> {
                assertThat(event.getFormattedMessage()).isEqualTo("Simulated unavailability");
                assertThat(event.getThrowableProxy().getClassName()).isEqualTo(IOException.class.getName());
            });
            output.list.clear();
            extension.beforeEach(null);
            extension.afterEach(null);
            extension.testFailed(null, new AssertionError("Another failed assertion"));
            assertThat(output.list).isEmpty();
        } finally {
            logger.setAdditive(previousAdditivity);
            parent.setAdditive(previousParentAdditivity);
            parent.detachAppender(output);
            output.stop();
        }
    }
}
