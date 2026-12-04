package org.esupportail.esupsignature.service.extdb;

import org.esupportail.esupsignature.config.extdb.ExtDbConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;

@Service
public class ExtDbService {

    private static final Logger logger = LoggerFactory.getLogger(ExtDbService.class);

    private final ExtDbConfig extDbConfig;

    public ExtDbService(ExtDbConfig extDbConfig) {
        this.extDbConfig = extDbConfig;
    }

    public DataSource getDataSourceByName(String name) {
        DataSourceProperties dataSourceProperties = extDbConfig.getExtDbProperties().getDataSources().get(name);
        logger.info("initialize db " + name + " with driver " + extDbConfig.getExtDbProperties().getDataSources().get(name).getDriverClassName());
        return dataSourceProperties.initializeDataSourceBuilder().build();
    }

    public JdbcTemplate getJdbcTemplateByName(String name) {
        return new JdbcTemplate(getDataSourceByName(name));
    }

}
