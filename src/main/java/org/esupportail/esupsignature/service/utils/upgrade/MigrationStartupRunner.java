package org.esupportail.esupsignature.service.utils.upgrade;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

@Component
public class MigrationStartupRunner implements CommandLineRunner {
    private final ApplicationContext applicationContext;
    private final GlobalProperties globalProperties;
    private final UpgradeService upgradeService;
    private final V2PreparationService v2PreparationService;

    public MigrationStartupRunner(ApplicationContext applicationContext, GlobalProperties globalProperties,
                                  UpgradeService upgradeService, V2PreparationService v2PreparationService) {
        this.applicationContext = applicationContext;
        this.globalProperties = globalProperties;
        this.upgradeService = upgradeService;
        this.v2PreparationService = v2PreparationService;
    }

	@Override
	public void run(String... args) throws Exception {
		System.setProperty("org.bouncycastle.rsa.max_mr_tests", globalProperties.getBouncycastelMaxMrTests().toString());
		boolean upgrade = globalProperties.getAutoUpgrade();
		boolean close = false;
		for(String arg : args) {
			if("upgrade".equals(arg)) {
				upgrade = true;
				close = true;
				break;
			}
		}
		if(upgrade) {
			upgradeService.launch();
            upgradeService.resumeAuditChecksums();
		}
        v2PreparationService.prepareAtStartup();
        if(close) {
            System.exit(SpringApplication.exit(applicationContext));
        }
	}

}
