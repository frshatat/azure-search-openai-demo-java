// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.chat.langchain4j;

import com.vequity.openai.rag.config.PSATemplateConfiguration;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.input.PromptTemplate;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;


import java.util.List;
import java.util.Map;

/**
 * Specialized agent for handling PSA template requests with property-specific data injection
 */
public class PSATemplateAgent {

    private final ChatModel chatModel;
    private final StreamingChatModel streamingChatModel;
    private final MessageWindowChatMemory messageWindowChatMemory;
    private final StringBuilder sources;
    private final String customPrompt;
    private final Boolean followUpQuestions;
    private final String propertyAddress;

    private static final String PSA_TEMPLATE_SYSTEM_MESSAGE =
            """
            Assistant is a specialized PSA (Purchase and Sale Agreement) template handler for real estate professionals.
            
            When PSA Template 2 is requested, you must:
            1. Use ONLY the PSA Template 2 document as the base template
            2. Extract property-specific information from documents that contain the requested property address
            3. Fill template fields with data from property-related documents only
            4. DO NOT use information from unrelated properties or documents
            5. If specific field data is not found in the property documents, leave the field blank or indicate "TO BE FILLED"
            6. Always cite the source document for each piece of information used
            
            Property Address: {{propertyAddress}}
            Template: {{templateId}}
            
            Be precise and only use data that matches the requested property. Do not hallucinate or use generic information.
            
            {{customPrompt}}
            {{followUpQuestions}}
            """.stripIndent();

    private static final String FOLLOW_UP_QUESTIONS_TEMPLATE =
            """
            Generate 3 very brief follow-up questions specifically about the PSA template completion:
                <<What additional property details are needed for the PSA?>>
                <<Are there specific contingencies to include for this property?>>
                <<What closing date should be specified in the PSA?>>
                Make sure the last question ends with ">>".
            """.stripIndent();

    public PSATemplateAgent(
            List<ChatMessage> previousConversation,
            List<Content> sources,
            String customPrompt,
            Boolean followUpQuestions,
            ChatModel chatModel,
            StreamingChatModel streamingChatModel,
            String propertyAddress,
            PSATemplateConfiguration psaConfig) {

        if (sources == null) throw new IllegalStateException("sources cannot be null");

        this.chatModel = chatModel;
        this.streamingChatModel = streamingChatModel;
        this.followUpQuestions = followUpQuestions;
        this.customPrompt = customPrompt == null ? "" : customPrompt;
        this.propertyAddress = propertyAddress != null ? propertyAddress : "Not specified";
        this.sources = new StringBuilder();

        // Build sources section with emphasis on property-related content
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

        PromptTemplate promptTemplate = PromptTemplate.from(PSA_TEMPLATE_SYSTEM_MESSAGE);

        var systemPrompt = promptTemplate.apply(Map.of(
                "customPrompt", this.customPrompt,
                "followUpQuestions", this.followUpQuestions ? FOLLOW_UP_QUESTIONS_TEMPLATE : "",
                "propertyAddress", this.propertyAddress,
                "templateId", psaConfig.getDefaultTemplateId()
        ));

        this.messageWindowChatMemory = MessageWindowChatMemory.builder()
                .id("psa-template")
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
        var groundedUserQuestion = getGroundedPSAQuestion(question);
        this.messageWindowChatMemory.add(UserMessage.from(groundedUserQuestion));

        ChatRequest request = ChatRequest.builder()
                .messages(this.messageWindowChatMemory.messages())
                .build();

        return chatModel.chat(request);
    }

    public void generatePSATemplateStream(String question, StreamingChatResponseHandler handler) {
        var groundedUserQuestion = getGroundedPSAQuestion(question);
        this.messageWindowChatMemory.add(UserMessage.from(groundedUserQuestion));

        ChatRequest request = ChatRequest.builder()
                .messages(this.messageWindowChatMemory.messages())
                .build();

        streamingChatModel.chat(request, handler);
    }

    public List<ChatMessage> getMessages() {
        return this.messageWindowChatMemory.messages();
    }

    private String getGroundedPSAQuestion(String question) {
        String psaQuestionPrompt = """
                {{question}}
                
                Please use PSA Template 2 and fill it with information specific to the property at: {{propertyAddress}}
                
                Available Sources (use only property-related documents):
                {{sources}}
                
                Instructions:
                - Only use data from documents related to the specified property address
                - If property-specific data is not available, indicate "TO BE FILLED" for that field
                - Include source citations for all information used
                - Do not use generic or unrelated property information
                """.stripIndent();

        return PromptTemplate
                .from(psaQuestionPrompt)
                .apply(Map.of(
                        "question", question,
                        "propertyAddress", this.propertyAddress,
                        "sources", this.sources.toString()))
                .text();
    }
}