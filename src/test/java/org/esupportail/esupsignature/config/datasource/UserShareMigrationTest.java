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

class UserShareMigrationTest {
    @Test
    void migrationPreservesLegacyBehaviorAndExplicitChoiceWhenReapplied() throws Exception {
        JDBCDataSource jdbcDataSource = new JDBCDataSource();
        jdbcDataSource.setUrl("jdbc:hsqldb:mem:" + UUID.randomUUID() + ";sql.syntax_pgs=true");
        try (Connection connection = jdbcDataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("create table user_share (id bigint primary key)");
            statement.execute("insert into user_share values (1)");
            ByteArrayResource byteArrayResource = MigrationTestSupport.section("share_previous_signbooks");
            ScriptUtils.executeSqlScript(connection, byteArrayResource);
            try (ResultSet resultSet = statement.executeQuery("select include_previous_sign_books from user_share where id = 1")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getBoolean(1)).isFalse();
                assertThat(resultSet.wasNull()).isFalse();
            }
            statement.execute("update user_share set include_previous_sign_books = true where id = 1");
            ScriptUtils.executeSqlScript(connection, byteArrayResource);
            try (ResultSet resultSet = statement.executeQuery("select include_previous_sign_books from user_share where id = 1")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getBoolean(1)).isTrue();
            }
        }
    }
}
