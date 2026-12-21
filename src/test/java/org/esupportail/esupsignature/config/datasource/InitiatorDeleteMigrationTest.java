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

class InitiatorDeleteMigrationTest {
    @Test
    void preservesExistingDataAndCanBeReapplied() throws Exception {
        JDBCDataSource jdbcDataSource = new JDBCDataSource();
        jdbcDataSource.setUrl("jdbc:hsqldb:mem:" + UUID.randomUUID() + ";sql.syntax_pgs=true");
        ClassPathResource migration = new ClassPathResource("db/migration/V2.0.0.5__workflow_initiator_delete.sql");
        try (Connection connection = jdbcDataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("create table user_account (id bigint primary key)");
            statement.execute("create table workflow (id bigint primary key)");
            statement.execute("create table sign_book (id bigint primary key)");
            statement.execute("create table sign_request (id bigint primary key)");
            statement.execute("insert into workflow values (1)");
            statement.execute("insert into sign_book values (1)");
            statement.execute("insert into sign_request values (1)");
            ScriptUtils.executeSqlScript(connection, migration);
            try (ResultSet result = statement.executeQuery("select allow_delete_by_initiator from workflow where id = 1")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getBoolean(1)).isFalse();
            }
            for (String table : new String[]{"sign_book", "sign_request"}) {
                try (ResultSet result = statement.executeQuery("select initiate_by_id from " + table + " where id = 1")) {
                    assertThat(result.next()).isTrue();
                    assertThat(result.getObject(1)).isNull();
                }
            }
            statement.execute("update workflow set allow_delete_by_initiator = true where id = 1");
            ScriptUtils.executeSqlScript(connection, migration);
            try (ResultSet result = statement.executeQuery("select allow_delete_by_initiator from workflow where id = 1")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getBoolean(1)).isTrue();
            }
        }
    }
}
