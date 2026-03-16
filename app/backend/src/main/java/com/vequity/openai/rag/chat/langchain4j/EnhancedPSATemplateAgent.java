// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.chat.langchain4j;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.vequity.openai.rag.config.PSATemplateConfiguration;
import com.vequity.openai.rag.service.PSATemplateService;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.input.PromptTemplate;
import dev.langchain4j.rag.content.Content;

/**
 * Enhanced PSA Template Agent with SharePoint integration
 * This agent combines Azure AI Search results with SharePoint template processing
 */
public class EnhancedPSATemplateAgent {

    private static final Logger logger = LoggerFactory.getLogger(EnhancedPSATemplateAgent.class);

    private final ChatModel chatModel;
    private final StreamingChatModel streamingChatModel;
    private final MessageWindowChatMemory messageWindowChatMemory;
    private final StringBuilder sources;
    private final List<Content> originalSources;
    private final String customPrompt;
    private final Boolean followUpQuestions;
    private final String propertyAddress;
    private final PSATemplateService psaTemplateService;
    private PSATemplateService.PSADocumentResult psaDocumentResult; // Store the generated PSA document result

    private static final String ENHANCED_PSA_SYSTEM_MESSAGE =
            """
            You are a PSA (Purchase and Sale Agreement) template handler for property at: {{propertyAddress}}
            
            CORE INSTRUCTIONS - NO HALLUCINATION POLICY:
            - ONLY use data from the provided search results and extracted text
            - For missing data, infer ONLY from available extracted information - never create or assume values
            - Mark fields as "TO BE FILLED" when no relevant data exists in sources
            - Always cite specific source (document name, page, section) for every data point
            - Cross-reference multiple sources when available for validation
            - Note any conflicting information found across sources
            - Validate formatting using patterns from extracted text
            - Prefer official documents over informal communications
            
            {{customPrompt}}
            {{followUpQuestions}}
            """.stripIndent();

    private static final String FOLLOW_UP_QUESTIONS_TEMPLATE =
            """
            Generate 3 very brief follow-up questions about the PSA template:
                <<What additional property details are needed?>>
                <<Are there specific contingencies to include?>>
                <<What closing timeline should be specified?>>
                Make sure the last question ends with ">>".
            """.stripIndent();

    public EnhancedPSATemplateAgent(
            List<ChatMessage> previousConversation,
            List<Content> sources,
            String customPrompt,
            Boolean followUpQuestions,
            ChatModel chatModel,
            StreamingChatModel streamingChatModel,
            String propertyAddress,
            PSATemplateConfiguration psaConfig,
            PSATemplateService psaTemplateService) {

        if (psaTemplateService == null) throw new IllegalStateException("psaTemplateService cannot be null");

        this.chatModel = chatModel;
        this.streamingChatModel = streamingChatModel;
        this.followUpQuestions = followUpQuestions;
        this.customPrompt = customPrompt == null ? "" : customPrompt;
        this.propertyAddress = propertyAddress != null ? propertyAddress : "Not specified";
        this.psaTemplateService = psaTemplateService;
        this.sources = new StringBuilder();
        this.originalSources = sources != null ? new ArrayList<>(sources) : new ArrayList<>();

        // Build sources section
        if (sources != null) {
            sources.iterator()
                    .forEachRemaining(
                            source -> {
                                String filename = source.textSegment().metadata().getString("file_name");
                                String pageNumber = source.textSegment().metadata().getString("page_number");

                                this.sources
                                        .append(filename)
                                        .append(pageNumber != null ? "#page=" + pageNumber : "")
                                        .append(": ")
                                        .append(source.textSegment().text())
                                        .append("\n");
                            });
        }

        PromptTemplate promptTemplate = PromptTemplate.from(ENHANCED_PSA_SYSTEM_MESSAGE);

        var systemPrompt = promptTemplate.apply(Map.of(
                "customPrompt", this.customPrompt,
                "followUpQuestions", this.followUpQuestions ? FOLLOW_UP_QUESTIONS_TEMPLATE : "",
                "propertyAddress", this.propertyAddress
        ));

        this.messageWindowChatMemory = MessageWindowChatMemory.builder()
                .id("enhanced-psa-template")
                .maxMessages(20)
                .build();

        // Adding system prompt to chat history
        this.messageWindowChatMemory.add(SystemMessage.from(systemPrompt.text()));

        // Add previous conversation to the list of messages
        if (previousConversation != null && !previousConversation.isEmpty()) {
            previousConversation.forEach(this.messageWindowChatMemory::add);
        }
    }

    public ChatResponse generatePSATemplate(String question) {
        try {
            // STEP 1: Process PSA template with SharePoint integration using already retrieved search results
            logger.info("Processing PSA template request with SharePoint integration");

            Map<String, Object> userContext = new HashMap<>();
            userContext.put("user_question", question);
            userContext.put("property_address", propertyAddress);

            var processedTemplateResult = psaTemplateService.getProcessedPSATemplate(question, originalSources, userContext);

            if (processedTemplateResult != null) {
                // Store the PSA document result for potential DOCX generation
                this.psaDocumentResult = processedTemplateResult;
                
                // STEP 2: Create enhanced user message with processed template
                String enhancedQuestion = buildEnhancedQuestion(question, processedTemplateResult.getTextContent());
                this.messageWindowChatMemory.add(UserMessage.from(enhancedQuestion));

                // STEP 3: Generate AI response
                ChatRequest request = ChatRequest.builder()
                        .messages(this.messageWindowChatMemory.messages())
                        .build();

                return chatModel.chat(request);
            } else {
                // Fallback to regular processing if SharePoint integration fails
                logger.warn("SharePoint integration failed, falling back to regular PSA processing");
                return generateFallbackResponse(question);
            }

        } catch (Exception e) {
            logger.error("Error in enhanced PSA template generation", e);
            return generateFallbackResponse(question);
        }
    }

    public void generatePSATemplateStream(String question, StreamingChatResponseHandler handler) {
        try {
            // STEP 1: Process PSA template with SharePoint integration using already retrieved search results
            Map<String, Object> userContext = new HashMap<>();
            userContext.put("user_question", question);
            userContext.put("property_address", propertyAddress);

            var processedTemplateResult = psaTemplateService.getProcessedPSATemplate(question, originalSources, userContext);

            if (processedTemplateResult != null) {
                // Store the PSA document result for potential DOCX generation
                this.psaDocumentResult = processedTemplateResult;
                
                // STEP 2: Create enhanced user message with processed template
                String enhancedQuestion = buildEnhancedQuestion(question, processedTemplateResult.getTextContent());
                this.messageWindowChatMemory.add(UserMessage.from(enhancedQuestion));

                // STEP 3: Generate streaming AI response
                ChatRequest request = ChatRequest.builder()
                        .messages(this.messageWindowChatMemory.messages())
                        .build();

                streamingChatModel.chat(request, handler);
            } else {
                // Fallback to regular processing
                generateFallbackStream(question, handler);
            }

        } catch (Exception e) {
            logger.error("Error in enhanced PSA template streaming generation", e);
            generateFallbackStream(question, handler);
        }
    }

    public List<ChatMessage> getMessages() {
        return this.messageWindowChatMemory.messages();
    }

    private String buildEnhancedQuestion(String originalQuestion, String processedTemplate) {
        return String.format(
                "%s\n\nPROCESSED PSA TEMPLATE:\n%s\n\nAvailable Sources:\n%s",
                originalQuestion,
                processedTemplate,
                this.sources.toString()
        );
    }

    private ChatResponse generateFallbackResponse(String question) {
        var groundedUserQuestion = getGroundedPSAQuestion(question);
        this.messageWindowChatMemory.add(UserMessage.from(groundedUserQuestion));

        ChatRequest request = ChatRequest.builder()
                .messages(this.messageWindowChatMemory.messages())
                .build();

        return chatModel.chat(request);
    }

    private void generateFallbackStream(String question, StreamingChatResponseHandler handler) {
        var groundedUserQuestion = getGroundedPSAQuestion(question);
        this.messageWindowChatMemory.add(UserMessage.from(groundedUserQuestion));

        ChatRequest request = ChatRequest.builder()
                .messages(this.messageWindowChatMemory.messages())
                .build();

        streamingChatModel.chat(request, handler);
    }

    private String getGroundedPSAQuestion(String question) {
        return String.format(
                "%s\n\nUse PSA Template 2 for property: %s\n\nAvailable Sources:\n%s",
                question,
                this.propertyAddress,
                this.sources.toString()
        );
    }
    
    /**
     * Get the PSA document result generated during template processing
     * @return PSADocumentResult containing both text and DOCX data, or null if not generated
     */
    public PSATemplateService.PSADocumentResult getPSADocumentResult() {
        return psaDocumentResult;
    }
}