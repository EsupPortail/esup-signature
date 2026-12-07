package org.esupportail.esupsignature.web.log;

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

    @PostMapping(consumes = {"application/json"})
    public ResponseEntity<Boolean> log(@RequestBody UiErrorDto jsonClientSideError, HttpServletRequest httpServletRequest) {
        long contentLength = httpServletRequest.getContentLengthLong();
        long maximumLength = 1000;
        if (jsonClientSideError.getMsg() != null && jsonClientSideError.getMsg().startsWith("ResizeObserver loop")) {
            maximumLength = 16384;
        }
        if (contentLength > maximumLength) {
            logger.error("Client-side error payload is too large ({} bytes); details omitted", contentLength);
        } else {
            logger.error("Client-side error occurred : {}", jsonClientSideError);
        }
        return new ResponseEntity<>(true, HttpStatus.OK);
    }

}
