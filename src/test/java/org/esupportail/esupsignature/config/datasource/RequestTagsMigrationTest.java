package org.esupportail.esupsignature.config.datasource;

import org.hsqldb.jdbc.JDBCDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RequestTagsMigrationTest {
    @Test
    void additiveMigrationPreservesWorkflowAssociationsAndCanBeReapplied() throws Exception {
        JDBCDataSource dataSource = new JDBCDataSource();
        dataSource.setUrl("jdbc:hsqldb:mem:" + UUID.randomUUID() + ";sql.syntax_pgs=true");
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("create table tag (id bigint primary key, parent_tag_id bigint)");
            statement.execute("create table sign_book (id bigint primary key)");
            statement.execute("create table workflow_tags (workflow_id bigint, tags_id bigint)");
            statement.execute("insert into tag values (1, null)");
            statement.execute("insert into workflow_tags values (10, 1)");
            ByteArrayResource migration = MigrationTestSupport.section("request_tags");
            ScriptUtils.executeSqlScript(connection, migration);
            ScriptUtils.executeSqlScript(connection, MigrationTestSupport.section("tag_parent_index"));
            ScriptUtils.executeSqlScript(connection, migration);
            ScriptUtils.executeSqlScript(connection, MigrationTestSupport.section("tag_parent_index"));
            try (ResultSet rows = statement.executeQuery("select available_for_requests from tag where id = 1")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getBoolean(1)).isFalse();
            }
            try (ResultSet rows = statement.executeQuery("select tags_id from workflow_tags where workflow_id = 10")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(1L);
            }
            statement.execute("insert into sign_book values (20)");
            statement.execute("insert into sign_book_tags values (20, 1)");
            try (ResultSet rows = statement.executeQuery("select tags_id from sign_book_tags where sign_book_id = 20")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getLong(1)).isEqualTo(1L);
            }
        }
    }
}
