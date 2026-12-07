package com.oussamabenberkane.espritlivre.web.rest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.oussamabenberkane.espritlivre.domain.enumeration.SearchTermState;
import com.oussamabenberkane.espritlivre.service.SearchInsightsService;
import com.oussamabenberkane.espritlivre.service.SearchLogService;
import com.oussamabenberkane.espritlivre.service.SearchSynonymService;
import com.oussamabenberkane.espritlivre.service.dto.search.SearchInsights.Badge;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Request/response contract of the Recherches endpoints (standalone MockMvc, services mocked).
 */
@ExtendWith(MockitoExtension.class)
class SearchLogResourceTest {

    @Mock
    private SearchLogService searchLogService;

    @Mock
    private SearchInsightsService insightsService;

    @Mock
    private SearchSynonymService synonymService;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new SearchLogResource(searchLogService, insightsService, synonymService)).build();
    }

    @Test
    void updateStatus_termWithSlashAndApostrophe() throws Exception {
        mvc
            .perform(
                put("/api/admin/search-logs/terms/status")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"term\":\"l'étranger / camus\",\"status\":\"IGNORED\"}")
            )
            .andExpect(status().isNoContent());

        verify(insightsService).updateStatus(eq("l'étranger / camus"), eq(SearchTermState.IGNORED), eq(null), any());
    }

    @Test
    void badge_returnsCountObject() throws Exception {
        when(insightsService.badge()).thenReturn(new Badge(7));

        mvc.perform(get("/api/admin/search-logs/badge")).andExpect(status().isOk()).andExpect(jsonPath("$.count").value(7));
    }
}
