package org.esupportail.esupsignature.config.fs;

import org.esupportail.esupsignature.service.interfaces.fs.opencmis.CmisAccessImpl;
import org.esupportail.esupsignature.service.interfaces.fs.smb.SmbAccessImpl;
import org.esupportail.esupsignature.service.interfaces.fs.vfs.VfsAccessImpl;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;

import java.util.Properties;

@Configuration
public class FsConfig {

	private final FsProperties fsProperties;

	public FsConfig(FsProperties fsProperties) {
		this.fsProperties = fsProperties;
	}

	@Bean
	@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
	@ConditionalOnProperty({"fs.smb-login"})
	public SmbAccessImpl smbAccessImpl(){
		return new SmbAccessImpl(fsProperties.getSmbTestUri(), smbProperties(), fsProperties.getSmbLogin(),
				fsProperties.getSmbPassword(), fsProperties.getSmbDomain());
	}

	public Properties smbProperties(){
		Properties properties = new Properties();
		properties.put("jsmb.resolveOrder", "DNS,BCAST");
		properties.put("jsmb.encoding", "UTF8");
		properties.put("jsmb.smb.client.disablePlainTextPasswords", "true");
		properties.put("jsmb.smb.client.responseTimeout", "40000");
		return properties;
	
	}
	
	@Bean
	@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
	@ConditionalOnProperty("fs.vfs-test-uri")
	public VfsAccessImpl vfsAccessImpl(){
		return new VfsAccessImpl(fsProperties.getVfsTestUri());
	}

	@Bean
	@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
	@ConditionalOnProperty("fs.cmis-test-uri")
	public CmisAccessImpl cmisAccessImpl(){
		return new CmisAccessImpl(fsProperties.getCmisTestUri(), fsProperties.getCmisLogin(),
				fsProperties.getCmisPassword(), fsProperties.getCmisRespositoryId());
	}

}
