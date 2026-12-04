package org.esupportail.esupsignature.service.interfaces.listsearch.impl;

import org.esupportail.esupsignature.config.GlobalProperties;
import org.esupportail.esupsignature.service.extdb.ExtDbService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class SympaUserListTest {

    @Test
    void supplementaryUnicodeCharacterCannotMatchUtf8SympaColumns() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        SympaUserList sympaUserList = new SympaUserList(mock(ExtDbService.class), mock(GlobalProperties.class));
        ReflectionTestUtils.setField(sympaUserList, "jdbcTemplate", jdbcTemplate);

        assertTrue(sympaUserList.getListOfLists("test😀").isEmpty());
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    void supportedUnicodeSearchStillUsesTheOriginalQuery() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        SympaUserList sympaUserList = new SympaUserList(mock(ExtDbService.class), mock(GlobalProperties.class));
        ReflectionTestUtils.setField(sympaUserList, "jdbcTemplate", jdbcTemplate);

        sympaUserList.getListOfLists("école");

        verify(jdbcTemplate).query(
                anyString(),
                any(RowCallbackHandler.class),
                eq("%école%"),
                eq("%école%")
        );
    }
}
