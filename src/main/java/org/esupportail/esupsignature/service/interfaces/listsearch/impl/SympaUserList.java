package org.esupportail.esupsignature.service.interfaces.listsearch.impl;

import jakarta.annotation.PostConstruct;
import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.exception.EsupSignatureRuntimeException;
import org.esupportail.esupsignature.service.extdb.ExtDbService;
import org.esupportail.esupsignature.service.interfaces.listsearch.UserList;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "extdb.datasources.userListDataSource.name", havingValue = "sympa")
public class SympaUserList implements UserList {

    private JdbcTemplate jdbcTemplate;

    private final ExtDbService extDbService;

    private final GlobalProperties globalProperties;

    public SympaUserList(ExtDbService extDbService, GlobalProperties globalProperties) {
        this.extDbService = extDbService;
        this.globalProperties = globalProperties;
    }

    @PostConstruct
    public void initJdbcTemplate() {
        this.jdbcTemplate = extDbService.getJdbcTemplateByName("userListDataSource");
    }

    public boolean testConnection() throws SQLException {
        DataSource dataSource = jdbcTemplate.getDataSource();
        if (dataSource == null) {
            return false;
        }
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.setQueryTimeout(1);
            try (ResultSet resultSet = statement.executeQuery(
                    "select user_subscriber from subscriber_table where 1 = 0")) {
                return resultSet.getMetaData().getColumnCount() == 1;
            }
        }
    }

    @Override
    public String getName() {
        return "sympa";
    }

    @Override
    public List<String> getUsersEmailFromList(String listName) throws DataAccessException {
        List<String> userEmails = new ArrayList<>();
        if(listName.contains(globalProperties.getDomain())) {
            String listNameWithoutDomain = listName.split("@")[0];
            jdbcTemplate.query("select user_subscriber from subscriber_table where list_subscriber = ?", (ResultSet rs) -> {
                        userEmails.add(rs.getString("user_subscriber"));
                        while (rs.next()) {
                            userEmails.add(rs.getString("user_subscriber"));
                        }
                    },
                    listNameWithoutDomain
            );
        }
        return userEmails;
    }

    @Override
    public List<String> getUsersEmailFromAliases(String listName) throws DataAccessException, EsupSignatureRuntimeException {
        return new ArrayList<>();
    }

    @Override
    public List<Map.Entry<String, String>> getListOfLists(String search) {
        List<Map.Entry<String, String>> listNames = new ArrayList<>();
        if (search.codePoints().anyMatch(codePoint -> codePoint > Character.MAX_VALUE)) {
            return listNames;
        }
        String pattern = "%" + search + "%";
        jdbcTemplate.query(
                "select distinct concat(name_list, '@', robot_list) as list_name, subject_list " + "from list_table " + "where searchkey_list like ? or name_list like ?",
                (ResultSet rs) -> {
                    listNames.add(new AbstractMap.SimpleEntry<>(rs.getString("list_name"), rs.getString("subject_list")));
                    while (rs.next()) {
                        listNames.add(new AbstractMap.SimpleEntry<>(rs.getString("list_name"), rs.getString("subject_list")));
                    }
                },
                pattern,
                pattern
        );

        return listNames;
    }
}
