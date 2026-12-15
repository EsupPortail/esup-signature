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

class WorkflowAutoReplayMigrationTest {

    @Test
    void migrationPreservesExistingWorkflowsAndConfiguredDelayWhenReapplied() throws Exception {
        JDBCDataSource jdbcDataSource = new JDBCDataSource();
        jdbcDataSource.setUrl("jdbc:hsqldb:mem:" + UUID.randomUUID() + ";sql.syntax_pgs=true");
        ClassPathResource classPathResource = new ClassPathResource("db/migration/V2.0.0.3__workflow_auto_replay.sql");
        try (Connection connection = jdbcDataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("create table workflow (id bigint primary key)");
            statement.execute("insert into workflow values (1)");
            ScriptUtils.executeSqlScript(connection, classPathResource);
            try (ResultSet resultSet = statement.executeQuery("select nb_days_before_auto_replay from workflow where id = 1")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getObject(1)).isNull();
            }
            statement.execute("update workflow set nb_days_before_auto_replay = 7 where id = 1");
            ScriptUtils.executeSqlScript(connection, classPathResource);
            try (ResultSet resultSet = statement.executeQuery("select nb_days_before_auto_replay from workflow where id = 1")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getInt(1)).isEqualTo(7);
            }
        }
    }
}
