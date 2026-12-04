package org.esupportail.esupsignature.config.datasource;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.env.Environment;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Read-only compatibility checks shared by the diagnostic and the Flyway strategy. */
public class MigrationPrecheck {
    private static final ResourceBundle MESSAGES = ResourceBundle.getBundle("i18n.messages", Locale.ROOT);
    private static final Pattern TABLE = Pattern.compile("CREATE TABLE (\\w+)\\s*\\((.*?)\\n\\);", Pattern.DOTALL);
    private static final Pattern COLUMN = Pattern.compile("^\\s+(\\w+)\\s+(BIGINT|BOOLEAN|BYTEA|FLOAT|INTEGER|OID|SMALLINT|REAL|TEXT|TIMESTAMP|VARCHAR)\\b", Pattern.MULTILINE);
    private static final Set<String> OPTIONAL_TABLES = Set.of("revinfo", "revchanges", "dss_client_device",
            "dss_client_pairing_code", "config", "config_mapping_filters_groups", "config_mapping_groups_roles");
    private static final String STATUSES = "'uploading','draft','pending','checked','signed','refused','expired','deleted','completed','exported','archived','cleaned'";

    public Report inspect(Connection connection, Environment environment) throws SQLException {
        String schema = environment.getProperty("ESUP_MIGRATION_SCHEMA");
        if (schema == null) {
            schema = environment.getProperty("spring.flyway.default-schema");
        }
        if (schema == null) {
            List<String> schemas = Binder.get(environment).bind("spring.flyway.schemas", Bindable.listOf(String.class))
                    .orElse(List.of());
            if (!schemas.isEmpty()) {
                schema = schemas.get(0);
            }
        }
        String historyTable = environment.getProperty("ESUP_MIGRATION_HISTORY_TABLE");
        if (historyTable == null) {
            historyTable = environment.getProperty("spring.flyway.table", "flyway_schema_history");
        }
        Report report = inspect(connection, schema, historyTable);
        if (!environment.getProperty("spring.flyway.enabled", Boolean.class, true)) {
            report.error("flywayDisabled");
        }
        return report;
    }

    public Report inspect(Connection connection, String schema, String historyTable) throws SQLException {
        connection.setReadOnly(true);
        connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
        connection.setAutoCommit(false);
        try {
            // PostgreSQL schema lookup can start a transaction when auto-commit is disabled.
            // Configure read-only mode and isolation before issuing that first query.
            if (schema == null) {
                schema = connection.getSchema();
            }
            connection.setSchema(schema);
            return inspectSnapshot(connection, schema, historyTable);
        } finally {
            connection.rollback();
        }
    }

    private Report inspectSnapshot(Connection connection, String schema, String historyTable) throws SQLException {
        Report report = new Report();
        Map<String, Map<String, String>> tables = columns(connection, schema);
        if (tables.isEmpty()) {
            report.warning("empty");
            return report;
        }
        if (tables.containsKey(historyTable.toLowerCase(Locale.ROOT))) {
            if (!tables.get(historyTable.toLowerCase(Locale.ROOT)).containsKey("version") || !tables.get(historyTable.toLowerCase(Locale.ROOT)).containsKey("success")) {
                report.error("history");
                return report;
            }
            // Applied V2 databases are handled by Flyway's own validation, not legacy checks.
            if (count(connection, "SELECT count(*) FROM " + quote(schema) + "." + quote(historyTable)
                    + " WHERE success = true AND version = '2.0.0'") > 0) {
                report.warning("managed");
                return report;
            }
        }
        checkSchema(tables, report);
        checkMigrationColumns(tables, report);
        if (!report.getErrors().isEmpty()) {
            return report;
        }
        checkUpgrade(connection, tables, tables.containsKey(historyTable.toLowerCase(Locale.ROOT)), report);
        for (String table : List.of("data", "sign_book", "sign_request")) {
            checkCount(connection, report, true, "status", table,
                    "SELECT count(*) FROM " + table + " WHERE status IS NOT NULL AND status NOT IN (" + STATUSES + ")");
        }
        checkCount(connection, report, true, "userType", "user_account",
                "SELECT count(*) FROM user_account WHERE user_type IS NOT NULL AND user_type NOT IN ('ldap','shib','external','system','group','oidc','azuread')");
        checkMappings(connection, tables, report);
        checkCount(connection, report, false, "deletion", "sign_book",
                "SELECT count(*) FROM sign_book WHERE deleted = true AND update_date IS NULL");
        checkCount(connection, report, false, "legacyDeletion", "sign_book",
                "SELECT count(*) FROM sign_book WHERE status = 'deleted' AND (deleted IS NULL OR deleted = false)");
        checkCount(connection, report, false, "future", "sign_book",
                "SELECT count(*) FROM sign_book WHERE create_date > LOCALTIMESTAMP OR update_date > LOCALTIMESTAMP OR end_date > LOCALTIMESTAMP");
        checkCount(connection, report, false, "future", "action",
                "SELECT count(*) FROM action WHERE date > LOCALTIMESTAMP");
        checkCount(connection, report, false, "future", "log",
                "SELECT count(*) FROM log WHERE log_date > LOCALTIMESTAMP");
        checkActivity(connection, tables, report);
        checkCount(connection, report, false, "favorites", "user_ui_params",
                "SELECT count(*) FROM user_ui_params p CROSS JOIN LATERAL regexp_split_to_table(p.ui_params, ',') item(value) "
                        + "WHERE p.ui_params_key IN (7, 8) AND NOT EXISTS (SELECT 1 FROM workflow w WHERE p.ui_params_key = 7 "
                        + "AND w.id::numeric = CASE WHEN item.value ~ '^[+-]?0*[0-9]{1,19}$' THEN item.value::numeric END) "
                        + "AND NOT EXISTS (SELECT 1 FROM form f WHERE p.ui_params_key = 8 "
                        + "AND f.id::numeric = CASE WHEN item.value ~ '^[+-]?0*[0-9]{1,19}$' THEN item.value::numeric END)");
        return report;
    }

    private void checkActivity(Connection connection, Map<String, Map<String, String>> tables, Report report) throws SQLException {
        try {
            String migration = new ClassPathResource("db/migration/V2.0.0__migrate_to_v2.sql")
                    .getContentAsString(StandardCharsets.UTF_8);
            int start = migration.indexOf("WITH activity AS (");
            int end = migration.indexOf("UPDATE sign_book sb", start);
            String activity = migration.substring(start, end);
            for (String column : List.of("occurred_at", "scope_type", "outcome", "event_type")) {
                if (!tables.get("log").containsKey(column)) {
                    String replacement = "NULL::text";
                    if (column.equals("occurred_at")) {
                        replacement = "NULL::timestamp";
                    }
                    activity = activity.replace("l." + column, replacement);
                }
            }
            checkCount(connection, report, false, "activity", "sign_book", activity
                    + "SELECT count(*) FROM backfill JOIN sign_book sb ON sb.id = backfill.id "
                    + "WHERE sb.status IN ('uploading','draft','pending','checked','signed') "
                    + "AND NOT coalesce(sb.deleted, sb.status = 'deleted', false) "
                    + "AND (backfill.activity_date < sb.update_date "
                    + "OR (sb.update_date IS NOT NULL AND backfill.activity_date IS NULL))");
        } catch (IOException e) {
            throw new IllegalStateException(message("resource"), e);
        }
    }

    private void checkSchema(Map<String, Map<String, String>> tables, Report report) {
        String baseline;
        try {
            baseline = new ClassPathResource("db/migration/V1.37.20__hibernate_schema_baseline.sql")
                    .getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(message("resource"), e);
        }
        Matcher tableMatcher = TABLE.matcher(baseline);
        while (tableMatcher.find()) {
            String table = tableMatcher.group(1);
            if (!tables.containsKey(table)) {
                if (!OPTIONAL_TABLES.contains(table)) {
                    report.error("table", table);
                }
                continue;
            }
            Matcher columnMatcher = COLUMN.matcher(tableMatcher.group(2));
            while (columnMatcher.find()) {
                String column = columnMatcher.group(1);
                String actualType = tables.get(table).get(column);
                if (actualType == null) {
                    if (!table.equals("config") || !column.equals("hide_wizard_workflow")) {
                        report.error("column", table + "." + column);
                    }
                } else if (!compatibleType(columnMatcher.group(2), actualType)) {
                    report.error("type", table + "." + column, columnMatcher.group(2), actualType);
                }
            }
        }
        // Optional source tables must still be readable when present.
        for (String table : List.of("mapping_filters_groups", "mapping_groups_roles")) {
            if (tables.containsKey(table)) {
                String value = "query";
                if (table.equals("mapping_groups_roles")) {
                    value = "role";
                }
                for (String column : List.of("groupe", value)) {
                    if (!tables.get(table).containsKey(column)) {
                        report.error("column", table + "." + column);
                    }
                }
            }
        }
    }

    private void checkMigrationColumns(Map<String, Map<String, String>> tables, Report report) {
        try {
            String migration = new ClassPathResource("db/migration/V2.0.0__migrate_to_v2.sql")
                    .getContentAsString(StandardCharsets.UTF_8);
            // Local patches may already have created additive V2 structures.
            Matcher createdTable = Pattern.compile("CREATE TABLE IF NOT EXISTS (\\w+)\\s*\\((.*?)\\n\\);", Pattern.DOTALL).matcher(migration);
            while (createdTable.find()) {
                String table = createdTable.group(1);
                if (tables.containsKey(table)) {
                    Matcher column = COLUMN.matcher(createdTable.group(2));
                    while (column.find()) {
                        String actualType = tables.get(table).get(column.group(1));
                        if (actualType == null) {
                            report.error("column", table + "." + column.group(1));
                        } else if (!compatibleType(column.group(2), actualType)) {
                            report.error("type", table + "." + column.group(1), column.group(2), actualType);
                        }
                    }
                }
            }
            Matcher addedColumn = Pattern.compile("ALTER TABLE (\\w+)\\s+ADD COLUMN IF NOT EXISTS (\\w+) (\\w+)").matcher(migration);
            while (addedColumn.find()) {
                Map<String, String> columns = tables.get(addedColumn.group(1));
                if (columns != null && columns.containsKey(addedColumn.group(2))
                        && !compatibleType(addedColumn.group(3), columns.get(addedColumn.group(2)))) {
                    report.error("type", addedColumn.group(1) + "." + addedColumn.group(2),
                            addedColumn.group(3), columns.get(addedColumn.group(2)));
                }
            }
            Matcher matcher = Pattern.compile("ALTER TABLE (\\w+) ADD COLUMN (?!IF\\b)(\\w+)").matcher(migration);
            while (matcher.find()) {
                Map<String, String> columns = tables.get(matcher.group(1));
                if (columns != null && columns.containsKey(matcher.group(2))) {
                    report.error("existingColumn", matcher.group(1) + "." + matcher.group(2));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException(message("resource"), e);
        }
    }

    private boolean compatibleType(String expected, String actual) {
        return switch (expected) {
            case "VARCHAR", "TEXT" -> Set.of("varchar", "text", "character varying").contains(actual);
            case "BIGINT" -> Set.of("int8", "bigint").contains(actual);
            case "INTEGER" -> Set.of("int4", "integer").contains(actual);
            case "SMALLINT" -> Set.of("int2", "smallint").contains(actual);
            case "BOOLEAN" -> Set.of("bool", "boolean").contains(actual);
            case "TIMESTAMP" -> Set.of("timestamp", "timestamp without time zone").contains(actual);
            case "REAL" -> Set.of("float4", "real").contains(actual);
            case "FLOAT" -> Set.of("float4", "float8", "real", "double precision").contains(actual);
            default -> expected.equalsIgnoreCase(actual);
        };
    }

    private void checkUpgrade(Connection connection, Map<String, Map<String, String>> tables,
                              boolean hasHistory, Report report) throws SQLException {
        if (hasHistory && count(connection, "SELECT count(*) FROM appli_version") == 0
                && count(connection, "SELECT count(*) FROM (SELECT id FROM user_account UNION ALL SELECT id FROM sign_book "
                + "UNION ALL SELECT id FROM sign_request UNION ALL SELECT id FROM document "
                + "UNION ALL SELECT id FROM workflow UNION ALL SELECT id FROM form LIMIT 1) business_data") == 0) {
            report.warning("noUpgradeHistory");
            return;
        }
        Map<String, String> columns = tables.get("appli_version");
        if (!columns.containsKey("marker_key") || !columns.containsKey("application_version")
                || !columns.containsKey("prepared_at")) {
            report.error("upgradeMissing");
            return;
        }
        List<String> versions = new ArrayList<>();
        boolean complete = true;
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT application_version, prepared_at FROM appli_version "
                     + "WHERE marker_key = 'v2_ready_from_1_37_35'")) {
            while (resultSet.next()) {
                String version = resultSet.getString(1);
                versions.add(version);
                if (version == null || version.isBlank() || resultSet.getTimestamp(2) == null) {
                    complete = false;
                }
            }
        }
        if (versions.size() != 1 || !complete) {
            report.error("upgradeMissing");
            return;
        }
        String version = versions.get(0);
        Matcher matcher = Pattern.compile("^(\\d+)\\.(\\d+)\\.(\\d+)(?:-[A-Za-z0-9.-]+)?$").matcher(version);
        if (!matcher.matches()) {
            report.error("upgrade", version);
            return;
        }
        try {
            int major = Integer.parseInt(matcher.group(1));
            int minor = Integer.parseInt(matcher.group(2));
            int patch = Integer.parseInt(matcher.group(3));
            if (major != 1 || minor != 37 || patch < 35) {
                report.error("upgrade", version);
            } else {
                report.warning("upgradeMarker", version);
            }
        } catch (NumberFormatException e) {
            report.error("upgrade", version);
        }
    }

    private void checkMappings(Connection connection, Map<String, Map<String, String>> tables, Report report) throws SQLException {
        if (tables.containsKey("config")) {
            checkCount(connection, report, true, "config", "config", "SELECT greatest(count(*) - 1, 0) FROM config");
        }
        for (String table : List.of("mapping_filters_groups", "mapping_groups_roles")) {
            if (!tables.containsKey(table)) {
                continue;
            }
            String value = "query";
            if (table.equals("mapping_groups_roles")) {
                value = "role";
            }
            checkCount(connection, report, true, "mappingNull", table,
                    "SELECT count(*) FROM " + table + " WHERE groupe IS NULL OR " + value + " IS NULL");
            checkCount(connection, report, true, "mappingConflict", table,
                    "SELECT count(*) FROM (SELECT groupe FROM " + table
                            + " GROUP BY groupe HAVING count(DISTINCT " + value + ") > 1) conflicts");
            String destination = "config_" + table;
            if (tables.containsKey(destination)) {
                checkCount(connection, report, true, "mappingExisting", table,
                        "SELECT count(*) FROM " + table + " legacy JOIN " + destination
                                + " current_mapping ON current_mapping." + table + "_key = legacy.groupe"
                                + " AND current_mapping.config_id = (SELECT min(id) FROM config)"
                                + " WHERE current_mapping." + table + " IS DISTINCT FROM legacy." + value);
            }
        }
    }

    private void checkCount(Connection connection, Report report, boolean blocking, String key, String source, String sql) throws SQLException {
        long count = count(connection, sql);
        if (count > 0) {
            if (blocking) {
                report.error(key, source, count);
            } else {
                report.warning(key, source, count);
            }
        }
    }

    private long count(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getLong(1);
        }
    }

    private Map<String, Map<String, String>> columns(Connection connection, String schema) throws SQLException {
        Map<String, Map<String, String>> tables = new HashMap<>();
        DatabaseMetaData databaseMetaData = connection.getMetaData();
        try (ResultSet resultSet = databaseMetaData.getColumns(connection.getCatalog(), schema, null, null)) {
            while (resultSet.next()) {
                // JDBC schema arguments are patterns: exclude similarly named schemas.
                if (schema.equals(resultSet.getString("TABLE_SCHEM"))) {
                    tables.computeIfAbsent(resultSet.getString("TABLE_NAME").toLowerCase(Locale.ROOT), key -> new HashMap<>())
                            .put(resultSet.getString("COLUMN_NAME").toLowerCase(Locale.ROOT), resultSet.getString("TYPE_NAME").toLowerCase(Locale.ROOT));
                }
            }
        }
        return tables;
    }

    static String quote(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    static String message(String key, Object... arguments) {
        return MessageFormat.format(MESSAGES.getString("migration.precheck." + key), arguments);
    }

    public static class Report {
        private final List<String> errors = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();

        public List<String> getErrors() {
            return List.copyOf(errors);
        }

        public List<String> getWarnings() {
            return List.copyOf(warnings);
        }

        private void error(String key, Object... arguments) {
            errors.add(message(key, arguments));
        }

        private void warning(String key, Object... arguments) {
            warnings.add(message(key, arguments));
        }

        public void requireCompatible() {
            if (!errors.isEmpty()) {
                throw new IllegalStateException(message("blocked") + "\n" + String.join("\n", errors));
            }
        }
    }
}
