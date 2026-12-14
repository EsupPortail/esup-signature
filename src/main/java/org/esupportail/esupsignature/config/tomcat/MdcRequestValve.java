package org.esupportail.esupsignature.config.tomcat;

import jakarta.servlet.ServletException;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ValveBase;
import org.esupportail.esupsignature.service.utils.logging.MDCFilter;
import org.slf4j.MDC;

import java.io.IOException;
import java.util.Map;

public class MdcRequestValve extends ValveBase {

    public MdcRequestValve() {
        super(true);
    }

    @Override
    public void invoke(Request request, Response response) throws IOException, ServletException {
        Map<String, String> previousContext = MDC.getCopyOfContextMap();
        Object previousManaged = request.getAttribute(MDCFilter.MANAGED_ATTRIBUTE);
        MDC.clear();
        request.setAttribute(MDCFilter.MANAGED_ATTRIBUTE, Boolean.TRUE);
        try {
            Object userId = request.getAttribute(MDCFilter.USER_ID_ATTRIBUTE);
            if (userId instanceof String name) {
                MDC.put("userId", name);
            }
            getNext().invoke(request, response);
        } finally {
            request.setAttribute(MDCFilter.MANAGED_ATTRIBUTE, previousManaged);
            MDC.clear();
            if (previousContext != null) {
                MDC.setContextMap(previousContext);
            }
        }
    }
}
