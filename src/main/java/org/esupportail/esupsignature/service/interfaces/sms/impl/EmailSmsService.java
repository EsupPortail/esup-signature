package org.esupportail.esupsignature.service.interfaces.sms.impl;

import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.interfaces.sms.SmsService;
import org.esupportail.esupsignature.service.mail.MailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class EmailSmsService implements SmsService {

    private static final Logger logger = LoggerFactory.getLogger(EmailSmsService.class);

    private final MailService mailService;

    public EmailSmsService(MailService mailService) {
        this.mailService = mailService;
    }

    @Override
    public String getName() {
        return "EMAIL";
    }

    @Override
    public void sendSms(String userEmail, String phoneNumber, String message) throws EsupSignatureRuntimeException {
        try {
            mailService.sendMailCode(userEmail, message);
        } catch (Exception e) {
            logger.error("Failed to send code via email for phone number: {}", phoneNumber, e);
            throw new EsupSignatureRuntimeException("Failed to send code via email", e);
        }
    }

    @Override
    public boolean testSms() {
        return mailService != null;
    }
}
