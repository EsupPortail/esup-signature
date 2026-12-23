package org.esupportail.esupsignature.config.datasource;

import org.hsqldb.jdbc.JDBCDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CertificateTitleMigrationTest {

    @Test
    void migrationPreservesExistingCertificatesAndTitlesWhenReapplied() throws Exception {
        JDBCDataSource jdbcDataSource = new JDBCDataSource();
        jdbcDataSource.setUrl("jdbc:hsqldb:mem:" + UUID.randomUUID() + ";sql.syntax_pgs=true");
        ClassPathResource classPathResource = new ClassPathResource("db/migration/V2.0.0.6__certificate_title.sql");
        try (Connection connection = jdbcDataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("create table certificat (id bigint primary key)");
            statement.execute("insert into certificat values (1)");
            ScriptUtils.executeSqlScript(connection, classPathResource);
            try (ResultSet resultSet = statement.executeQuery("select title from certificat where id = 1")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getObject(1)).isNull();
            }
            statement.execute("update certificat set title = 'Hello' where id = 1");
            ScriptUtils.executeSqlScript(connection, classPathResource);
            try (ResultSet resultSet = statement.executeQuery("select title from certificat where id = 1")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getString(1)).isEqualTo("Hello");
            }
        }
    }
}
