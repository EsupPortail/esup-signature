package org.esupportail.esupsignature.web.log;

import java.util.concurrent.atomic.AtomicLong;

import jakarta.servlet.http.HttpServletRequest;
import org.esupportail.esupsignature.dto.ui.global.UiErrorDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;

@RequestMapping("/log")
@Controller
public class ClientLoggerController {

    private static final Logger logger = LoggerFactory.getLogger(ClientLoggerController.class);

    private final AtomicLong lastOversizedPayloadErrorTime = new AtomicLong();

    @PostMapping(consumes = {"application/json"})
    public ResponseEntity<Boolean> log(@RequestBody UiErrorDto jsonClientSideError, HttpServletRequest httpServletRequest) {
        long contentLength = httpServletRequest.getContentLengthLong();
        String message = jsonClientSideError.getMsg();
        if (message != null && message.contains(" | ")) {
            message = message.substring(0, message.indexOf(" | "));
        }
        boolean resizeObserverNotification = "ResizeObserver loop completed with undelivered notifications.".equals(message)
                || "ResizeObserver loop limit exceeded".equals(message);
        long maximumLength = 65536;
        if (resizeObserverNotification) {
            if (contentLength > maximumLength) {
                logger.debug("Client-side ResizeObserver payload is too large ({} bytes); details omitted", contentLength);
            } else {
                logger.debug("Client-side ResizeObserver notification : {}", jsonClientSideError);
            }
        } else if (contentLength > maximumLength) {
            long currentTime = System.currentTimeMillis();
            long previousTime = lastOversizedPayloadErrorTime.get();
            if (currentTime - previousTime >= 300000
                    && lastOversizedPayloadErrorTime.compareAndSet(previousTime, currentTime)) {
                logger.error("Client-side error payload is too large ({} bytes); details omitted", contentLength);
            } else {
                logger.debug("Client-side error payload is too large ({} bytes); details omitted", contentLength);
            }
        } else {
            logger.error("Client-side error occurred : {}", jsonClientSideError);
        }
        return new ResponseEntity<>(true, HttpStatus.OK);
    }

}
