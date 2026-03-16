// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.chat.langchain4j;

import java.util.List;

import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.vequity.openai.rag.model.ChatAppRequest;
import com.vequity.openai.rag.model.ChatAppRequestContext;
import com.vequity.openai.rag.model.ChatAppRequestOverrides;
import com.vequity.openai.rag.service.PSATemplateService;

/**
 * Test class for PSA DOCX generation functionality
 */
@WebMvcTest(ChatController.class)
@AutoConfigureMockMvc(addFilters = false)
@ImportAutoConfiguration(exclude = {
    SecurityAutoConfiguration.class,
    SecurityFilterAutoConfiguration.class,
    OAuth2ResourceServerAutoConfiguration.class
})
public class PSADocxGenerationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private Langchain4JChatFlow langchain4JChatFlow;

    @MockBean
    private PSATemplateService psaTemplateService;

    @Test
    public void testPSADocumentRequest() throws Exception {
        // Mock PSA template service to detect PSA request
        when(psaTemplateService.isPSATemplateRequest(any(String.class))).thenReturn(true);
        
        // Create a sample PSA request
        ChatAppRequest request = createPSARequest();
        
        // Test streaming endpoint
        mockMvc.perform(post("/api/chat/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createRequestJson()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", MediaType.APPLICATION_NDJSON_VALUE));
    }

    @Test
    public void testDocumentDownload() throws Exception {
        // Test document download endpoint
        mockMvc.perform(get("/api/chat/download/test-doc-id"))
                .andExpect(status().isNotFound()); // Should return 404 for non-existent document
    }

    @Test
    public void testRegularChatRequest() throws Exception {
        // Mock PSA template service to NOT detect PSA request
        when(psaTemplateService.isPSATemplateRequest(any(String.class))).thenReturn(false);
        
        // Test regular chat request
        mockMvc.perform(post("/api/chat/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createRegularRequestJson()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", MediaType.APPLICATION_NDJSON_VALUE));
    }

    private String createRequestJson() {
        return """
            {
                "messages": [
                    {
                        "content": "I need a PSA document for 123 Main Street",
                        "role": "user"
                    }
                ],
                "context": {
                    "overrides": {
                        "retrieval_mode": "hybrid",
                        "semantic_ranker": true,
                        "semantic_captions": true,
                        "suggest_followup_questions": false,
                        "exclude_category": "",
                        "prompt_template": "",
                        "top": 5,
                        "minimum_reranker_score": 0.0,
                        "minimum_search_score": 0.0
                    }
                }
            }
            """;
    }

    private String createRegularRequestJson() {
        return """
            {
                "messages": [
                    {
                        "content": "What are the current mortgage rates?",
                        "role": "user"
                    }
                ],
                "context": {
                    "overrides": {
                        "retrieval_mode": "hybrid",
                        "semantic_ranker": true,
                        "semantic_captions": true,
                        "suggest_followup_questions": false,
                        "exclude_category": "",
                        "prompt_template": "",
                        "top": 5,
                        "minimum_reranker_score": 0.0,
                        "minimum_search_score": 0.0
                    }
                }
            }
            """;
    }

    private ChatAppRequest createPSARequest() {
        com.vequity.openai.rag.model.ResponseMessage  message = 
            new com.vequity.openai.rag.model.ResponseMessage(
                "I need a PSA document for 123 Main Street", 
                com.vequity.openai.rag.model.ResponseMessage.ChatRole.USER);
        
        ChatAppRequestOverrides overrides = new ChatAppRequestOverrides(
            com.vequity.openai.rag.approaches.RetrievalMode.hybrid,
            true, true, "", 5, 0.0f, "", "", "", false, false, false, 0.0f, 0.0f
        );
        
        ChatAppRequestContext context = new ChatAppRequestContext(overrides);
        
        return new ChatAppRequest(List.of(message), context, true, "rag");
    }
}