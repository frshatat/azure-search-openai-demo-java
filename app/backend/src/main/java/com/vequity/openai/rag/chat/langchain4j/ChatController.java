// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.chat.langchain4j;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import com.vequity.openai.rag.approaches.RAGOptions;
import com.vequity.openai.rag.common.ChatGPTUtils;
import com.vequity.openai.rag.model.ChatAppRequest;
import com.vequity.openai.rag.model.ChatAppResponse;
import com.vequity.openai.rag.service.PSATemplateService;

import dev.langchain4j.data.message.ChatMessage;

/**
 * Controller providing the api to chat with the RAG model.The APPLICATION_NDJSON_VALUE based API is used for streaming the response.
 * Streaming works only with RAG implementation based on plain java Open AI client sdk. Semantic Kernel doesn't support streaming yet
 */
@RestController
public class ChatController {

    private static final Logger LOGGER = LoggerFactory.getLogger(ChatController.class);

    private final Langchain4JChatFlow langchain4JChatApproach;
    private final PSATemplateService psaTemplateService;
    
    // In-memory store for generated documents (in production, use proper storage like Azure Blob Storage)
    private final Map<String, byte[]> documentStore = new ConcurrentHashMap<>();
    private final Map<String, String> documentMetadata = new ConcurrentHashMap<>();

    public ChatController(Langchain4JChatFlow langchain4JChatApproach, PSATemplateService psaTemplateService) {
        this.langchain4JChatApproach = langchain4JChatApproach;
        this.psaTemplateService = psaTemplateService;
    }


    @PostMapping(value = "/api/chat/stream", produces = MediaType.APPLICATION_NDJSON_VALUE)
    public ResponseEntity<StreamingResponseBody> chatStream(
            @RequestBody ChatAppRequest chatRequest,
            @RequestParam(value = "session_state", required = false) String sessionState) {

        sessionState = getOrCreateSessionState(sessionState);

        LOGGER.info("Received request for async chat api with message {}", chatRequest.messages());

        if (chatRequest.messages() == null || chatRequest.messages().isEmpty()) {
            LOGGER.warn("history cannot be null in Chat request");
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(null);
        }

        var ragOptions = RAGOptions.builder()
                .retrievialMode(chatRequest.context().overrides().retrieval_mode().name())
                .semanticRanker(chatRequest.context().overrides().semantic_ranker())
                .semanticCaptions(chatRequest.context().overrides().semantic_captions())
                .suggestFollowupQuestions(chatRequest.context().overrides().suggest_followup_questions())
                .excludeCategory(chatRequest.context().overrides().exclude_category())
                .promptTemplate(chatRequest.context().overrides().prompt_template())
                .top(chatRequest.context().overrides().top())
                .minimumRerankerScore(chatRequest.context().overrides().minimum_reranker_score())
                .minimumSearchScore(chatRequest.context().overrides().minimum_search_score())
                .threadId(sessionState)
                .build();

        List<ChatMessage> messages = ChatGPTUtils.convertToLangchain4J(chatRequest.messages());
        
        // Check if this is a PSA document request
        String userMessage = chatRequest.messages().get(chatRequest.messages().size() - 1).content();
        boolean isPSARequest = psaTemplateService.isPSATemplateRequest(userMessage);
        
        if (isPSARequest) {
            LOGGER.info("PSA document request detected, creating enhanced streaming response");
            
            final String finalSessionState = sessionState;
            StreamingResponseBody response = output -> {
                try {
                    // First, run the regular streaming response which will handle PSA document generation
                    langchain4JChatApproach.runStreaming(messages, ragOptions, output);
                    
                    // Then check if PSA document was generated and provide download link
                    generatePSADocumentDownloadInfo(output, finalSessionState);
                } catch (Exception e) {
                    LOGGER.error("Error generating PSA streaming response", e);
                    throw new RuntimeException("Failed to generate PSA response", e);
                }
            };
            
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_NDJSON).body(response);
        } else {
            // Regular streaming response
            StreamingResponseBody response =
                    output -> langchain4JChatApproach.runStreaming(messages, ragOptions, output);

            return ResponseEntity.ok().contentType(MediaType.APPLICATION_NDJSON).body(response);
        }
    }
    
    private void generatePSADocumentDownloadInfo(java.io.OutputStream output, String sessionState) throws IOException {
        
        try {
            // Get the PSA document result from the Langchain4JChatFlow
            PSATemplateService.PSADocumentResult docResult = langchain4JChatApproach.getLastPSADocumentResult();
            
            if (docResult != null && docResult.hasDocxBytes()) {
                // Store the document for download
                String documentId = UUID.randomUUID().toString();
                documentStore.put(documentId, docResult.getDocxBytes());
                documentMetadata.put(documentId, docResult.getFilename());
                
                String docInfo = """
                    
                    📄 **PSA Document Generated**
                    
                    Your PSA document has been generated and is ready for download.
                    
                    [Download %s](/api/chat/download/%s)
                    """.formatted(docResult.getFilename(), documentId);
                
                ChatAppResponse finalResponse = new ChatAppResponse(
                    new com.vequity.openai.rag.model.ResponseMessage(docInfo, 
                        com.vequity.openai.rag.model.ResponseMessage.ChatRole.ASSISTANT),
                    null, null, null, sessionState
                );
                
                String finalMessage = new com.fasterxml.jackson.databind.ObjectMapper()
                    .writeValueAsString(finalResponse) + "\n";
                output.write(finalMessage.getBytes());
                output.flush();
                
                LOGGER.info("PSA document generated and stored with ID: {}", documentId);
            } else {
                LOGGER.info("No PSA document was generated or document has no DOCX bytes");
            }
            
        } catch (Exception e) {
            LOGGER.error("Error generating PSA document during streaming", e);
            // Send error message to stream
            String errorMessage = """
                
                ⚠️ **Error generating PSA document**
                
                Please try again or contact support.
                """;
            ChatAppResponse errorResponse = new ChatAppResponse(
                new com.vequity.openai.rag.model.ResponseMessage(errorMessage,
                    com.vequity.openai.rag.model.ResponseMessage.ChatRole.ASSISTANT),
                null, null, null, sessionState
            );
            
            String errorJson = new com.fasterxml.jackson.databind.ObjectMapper()
                .writeValueAsString(errorResponse) + "\n";
            output.write(errorJson.getBytes());
            output.flush();
        }
    }
    
    @GetMapping("/api/chat/download/{documentId}")
    public ResponseEntity<byte[]> downloadDocument(@PathVariable String documentId) {
        byte[] documentBytes = documentStore.get(documentId);
        String filename = documentMetadata.get(documentId);
        
        if (documentBytes == null) {
            LOGGER.warn("Document not found for ID: {}", documentId);
            return ResponseEntity.notFound().build();
        }
        
        LOGGER.info("Serving document download for ID: {}, filename: {}", documentId, filename);
        
        // Clean up after download (optional - you might want to keep documents longer)
        documentStore.remove(documentId);
        documentMetadata.remove(documentId);
        
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"));
        headers.setContentDispositionFormData("attachment", filename != null ? filename : "PSA_Document.docx");
        headers.setContentLength(documentBytes.length);
        
        return new ResponseEntity<>(documentBytes, headers, HttpStatus.OK);
    }


    @PostMapping(value = "/api/chat", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ChatAppResponse> chat(@RequestBody ChatAppRequest chatRequest,
                   @RequestParam(value = "session_state", required = false) String sessionState) {
        sessionState = getOrCreateSessionState(sessionState);

        LOGGER.info("Received request for sync chat api with message {}", chatRequest.messages());

        var ragOptions = RAGOptions.builder()
                .retrievialMode(chatRequest.context().overrides().retrieval_mode().name())
                .semanticRanker(chatRequest.context().overrides().semantic_ranker())
                .semanticCaptions(chatRequest.context().overrides().semantic_captions())
                .suggestFollowupQuestions(chatRequest.context().overrides().suggest_followup_questions())
                .excludeCategory(chatRequest.context().overrides().exclude_category())
                .promptTemplate(chatRequest.context().overrides().prompt_template())
                .top(chatRequest.context().overrides().top())
                .minimumRerankerScore(chatRequest.context().overrides().minimum_reranker_score())
                .minimumSearchScore(chatRequest.context().overrides().minimum_search_score())
                .threadId(sessionState)
                .build();


        List<ChatMessage> messages = ChatGPTUtils.convertToLangchain4J(chatRequest.messages());

        // Detect if this is a PSA request (same logic as streaming)
        String userMessage = chatRequest.messages().get(chatRequest.messages().size() - 1).content();
        boolean isPSARequest = psaTemplateService.isPSATemplateRequest(userMessage);

        ChatAppResponse chatResponse = langchain4JChatApproach.run(messages, ragOptions);

        if (isPSARequest) {
            PSATemplateService.PSADocumentResult docResult = langchain4JChatApproach.getLastPSADocumentResult();
            if (docResult != null) {
                try {
                    // Store DOCX or text content for later download
                    String documentId = UUID.randomUUID().toString();
                    byte[] bytesToStore;
                    String filename;
                    if (docResult.hasDocxBytes()) {
                        bytesToStore = docResult.getDocxBytes();
                        filename = docResult.getFilename() != null ? docResult.getFilename() : "PSA_Document.docx";
                    } else if (docResult.getTextContent() != null) {
                        bytesToStore = docResult.getTextContent().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                        filename = (docResult.getFilename() != null ? docResult.getFilename().replaceFirst("\\.docx$", "") : "PSA_Document") + ".txt";
                    } else {
                        bytesToStore = null;
                        filename = null;
                    }

                    if (bytesToStore != null) {
                        documentStore.put(documentId, bytesToStore);
                        documentMetadata.put(documentId, filename);
                        LOGGER.info("Stored PSA document for sync endpoint with ID {} and filename {}", documentId, filename);

                        String linkMessage = """
                                📄 **PSA Document Generated**\n\nYour PSA document has been generated and is ready for download.\n\n[Download %s](/api/chat/download/%s)
                                """.formatted(filename, documentId);

                        ChatAppResponse linkResponse = new ChatAppResponse(
                                new com.vequity.openai.rag.model.ResponseMessage(linkMessage, com.vequity.openai.rag.model.ResponseMessage.ChatRole.ASSISTANT),
                                chatResponse.context(),
                                null,
                                null,
                                sessionState);
                        return ResponseEntity.ok(linkResponse);
                    } else {
                        LOGGER.warn("PSA document result had no content to store; returning original chat response");
                    }
                } catch (Exception e) {
                    LOGGER.error("Failed to prepare PSA download link response", e);
                }
            } else {
                LOGGER.warn("PSA request but no PSADocumentResult available after run()");
            }
        }

        return ResponseEntity.ok(chatResponse);
    }

    private String getOrCreateSessionState(String sessionState) {
        if (sessionState == null || sessionState.isEmpty()) {
            String newSessionState = UUID.randomUUID().toString();
            LOGGER.info("Generated new session_state: {}", newSessionState);
            return newSessionState;
        } else {
            LOGGER.info("Received session_state: {}", sessionState);
            return sessionState;
        }
    }

}
