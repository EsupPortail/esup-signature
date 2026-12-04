package org.esupportail.esupsignature.config.sms;

import org.esupportail.esupsignature.service.interfaces.sms.SmsService;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Locale;

@Configuration
public class SmsConfig {

    private final SmsProperties smsProperties;
    private final GlobalProperties globalProperties;
    private final MessageSource messageSource;
    private final List<SmsService> smsServices;

    public SmsConfig(SmsProperties smsProperties, GlobalProperties globalProperties, MessageSource messageSource,
                     List<SmsService> smsServices) {
        this.smsProperties = smsProperties;
        this.globalProperties = globalProperties;
        this.messageSource = messageSource;
        this.smsServices = smsServices;
    }

    @Bean
    public SmsService smsService() {
        if (Boolean.TRUE.equals(globalProperties.getSmsRequired())
                && (!Boolean.TRUE.equals(smsProperties.getEnableSms()) || "EMAIL".equals(smsProperties.getServiceName()))) {
            throw new IllegalStateException(messageSource.getMessage("otp.config.smsRequired", null, Locale.FRENCH));
        }
        if(smsProperties.getEnableSms()) {
            for (SmsService smsService : smsServices) {
                if (smsService.getName().equals(smsProperties.getServiceName())) {
                    return smsService;
                }
            }
        }
        if (Boolean.TRUE.equals(globalProperties.getSmsRequired())) {
            throw new IllegalStateException(messageSource.getMessage("otp.config.smsRequired", null, Locale.FRENCH));
        }
        return null;
    }

}
