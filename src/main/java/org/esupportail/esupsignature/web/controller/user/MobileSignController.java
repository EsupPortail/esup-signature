package org.esupportail.esupsignature.web.controller.user;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.service.utils.sign.MobileSignTokenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;

@Controller
public class MobileSignController {

    private static final Logger logger = LoggerFactory.getLogger(MobileSignController.class);
    
    private final MobileSignTokenService mobileSignTokenService;
    private final GlobalProperties globalProperties;

    public MobileSignController(MobileSignTokenService mobileSignTokenService,
                                  GlobalProperties globalProperties) {
        this.mobileSignTokenService = mobileSignTokenService;
        this.globalProperties = globalProperties;
    }

}
