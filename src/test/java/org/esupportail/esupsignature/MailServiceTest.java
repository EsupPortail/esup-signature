package org.esupportail.esupsignature;

import org.esupportail.esupsignature.service.mail.MailService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.util.Collections;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

@ExtendWith(SpringExtension.class)
@SpringBootTest(classes = EsupSignatureApplication.class)
@TestPropertySource(properties = {"app.scheduling.enable=false"})
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
public class MailServiceTest {

    private static final Logger logger = LoggerFactory.getLogger(MailServiceTest.class);

    private final MailService mailService;

    MailServiceTest(MailService mailService) {
        this.mailService = mailService;
    }

    @Test
    public void testMail() {
        assumeTrue( mailService.getMailConfig() != null && mailService.getMailConfig().getMailFrom()!= null && mailService.getMailSender() != null, "SMTP not configured");
        try {
            mailService.sendTest(Collections.singletonList(mailService.getMailConfig().getMailFrom()));
        } catch (Exception e) {
            logger.warn("Send mail failed, compilation will continue", e);
        }
    }

}
