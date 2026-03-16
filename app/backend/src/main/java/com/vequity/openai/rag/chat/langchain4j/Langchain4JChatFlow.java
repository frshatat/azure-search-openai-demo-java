// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.chat.langchain4j;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.azure.core.credential.TokenCredential;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vequity.openai.rag.approaches.RAGOptions;
import com.vequity.openai.rag.common.ResponseMessageUtils;
import com.vequity.openai.rag.model.ChatAppResponse;
import com.vequity.openai.rag.security.LoggedUser;
import com.vequity.openai.rag.security.LoggedUserService;
import com.vequity.openai.rag.service.AzureAISearchService;
import com.vequity.openai.rag.service.PSATemplateService;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.content.retriever.azure.search.AzureAiSearchContentRetriever;
import dev.langchain4j.rag.content.retriever.azure.search.AzureAiSearchQueryType;
import dev.langchain4j.rag.query.Query;
import dev.langchain4j.store.embedding.filter.Filter;
import static dev.langchain4j.store.embedding.filter.MetadataFilterBuilder.metadataKey;

/**
 * Simple chat-read-retrieve-read java implementation, using the Cognitive Search and OpenAI APIs
 * directly. It first calls OpenAI to generate a search keyword for the chat history and then answer
 * to the last chat question. Several cognitive search retrieval options are available: Text,
 * Vector, Hybrid. When Hybrid and Vector are selected an additional call to OpenAI is required to
 * generate embeddings vector for the chat extracted keywords.
 */
@Component
public class Langchain4JChatFlow {

    private static final Logger LOGGER = LoggerFactory.getLogger(Langchain4JChatFlow.class);
    private final ObjectMapper objectMapper;
    private final LoggedUserService loggedUserService;
    private final ChatModel chatModel;
    private final StreamingChatModel streamingChatModel;
    private final EmbeddingModel embeddingModel;
    private final TokenCredential tokenCredential;
    private final PSATemplateService psaTemplateService;

    private final AzureAISearchService azureAISearchService;
    
    // Store the last PSA document result for access after streaming
    private EnhancedPSATemplateAgent lastPSAAgent;

    @Value("${azureai.search.service}")
    String searchServiceName;

    @Value("${azureai.search.index}")
    String indexName;

    @Value("${openai.embedding.dimension}")
    int dimensions;

    @Value("${app.enableGlobalDocumentAccess:true}")
    boolean enableGlobalDocumentAccess;

    public Langchain4JChatFlow(
            ChatModel chatModel,
            EmbeddingModel embeddingModel,
            ObjectMapper objectMapper,
            LoggedUserService loggedUserService,
            StreamingChatModel streamingChatModel,
            TokenCredential tokenCredential,
            PSATemplateService psaTemplateService,
            AzureAISearchService azureAISearchService) {
        this.chatModel = chatModel;
        this.embeddingModel = embeddingModel;
        this.objectMapper = objectMapper;
        this.loggedUserService = loggedUserService;
        this.streamingChatModel = streamingChatModel;
        this.tokenCredential = tokenCredential;
        this.psaTemplateService = psaTemplateService;
        this.azureAISearchService = azureAISearchService;
    }

    /**
     * @param conversationHistory the chat history messages, including the last question or conversation
     * @param options the RAG options to configure the retrieval and response generation
     * @return
     */

    public ChatAppResponse run(List<ChatMessage> conversationHistory, RAGOptions options) {

        String userId = this.loggedUserService.getLoggedUser().entraId();

        // STEP 1: Extract keywords from the chat history to use for retrieval.
        var extractKeywordsAssistant = new ExtractKeywordsAgent(this.chatModel, conversationHistory);
        var keywords = extractKeywordsAssistant.extractKeywords();
        LOGGER.info("Extracted keywords for retrieval: {}", keywords);

        // STEP 2: Check if this is a PSA template request
        UserMessage userQuestion = (UserMessage)conversationHistory.get(conversationHistory.size() - 1);
        boolean isPSARequest = psaTemplateService.isPSATemplateRequest(userQuestion.singleText());
        final String propertyAddress;
        if (isPSARequest) {
            propertyAddress = psaTemplateService.extractPropertyAddress(userQuestion.singleText());
            LOGGER.info("PSA template request detected. Property address: {}", propertyAddress);
        } else {
            propertyAddress = null;
        }

        // STEP 3: Retrieve relevant documents using keywords extracted from the chat history.
        ContentRetriever contentRetriever = azureAISearchService.buildContentRetriever(options, userId);
        var retrievedSources = contentRetriever.retrieve(Query.from(keywords));

        // Filter sources for PSA requests to only include property-related documents
        final var sources = isPSARequest ?
            retrievedSources.stream()
                .filter(source -> {
                    String filename = source.textSegment().metadata().getString("file_name");
                    java.util.Map<String, String> metadata = new java.util.HashMap<>();
                    source.textSegment().metadata().toMap().forEach((k, v) ->
                        metadata.put(k, v != null ? v.toString() : null));
                    return psaTemplateService.isPropertyRelatedDocument(filename, metadata, propertyAddress);
                })
                .collect(java.util.stream.Collectors.toList()) : retrievedSources;

        LOGGER.info("Total {} sources retrieved (after filtering)", sources.size());

        // STEP 4: Generate a contextual and content specific answer using the search results and chat history
        conversationHistory.remove(conversationHistory.size() - 1);

        if (isPSARequest) {
            // Use enhanced PSA template agent with SharePoint integration
            var enhancedPSATemplateAgent = new EnhancedPSATemplateAgent(
                    conversationHistory,
                    sources,
                    options.getPromptTemplate(),
                    options.isSuggestFollowupQuestions(),
                    this.chatModel,
                    this.streamingChatModel,
                    propertyAddress,
                    psaTemplateService.getPSAConfig(),
                    psaTemplateService
            );
            // Store the agent for later access to PSA document result
            this.lastPSAAgent = enhancedPSATemplateAgent;
            
            var chatResponse = enhancedPSATemplateAgent.generatePSATemplate(userQuestion.singleText());

            LOGGER.info(
                    "PSA Template completion generated with Input Tokens[{}], Completions Tokens[{}], Total Tokens[{}]",
                    chatResponse.tokenUsage().inputTokenCount(),
                    chatResponse.tokenUsage().outputTokenCount(),
                    chatResponse.tokenUsage().totalTokenCount());

            return ResponseMessageUtils.buildChatResponse(enhancedPSATemplateAgent.getMessages(),
                    options, sources, chatResponse, keywords);
        } else {
            // Use standard answer question agent for regular questions
            var answerQuestionAgent = new AnswerQuestionAgent(
                    conversationHistory,
                    sources,
                    options.getPromptTemplate(),
                    options.isSuggestFollowupQuestions(),
                    this.chatModel,
                    this.streamingChatModel
            );
            var chatResponse = answerQuestionAgent.answerQuestion(userQuestion.singleText(), options);

            LOGGER.info(
                    "Chat completion generated with Input Tokens[{}], Completions Tokens[{}], Total Tokens[{}]",
                    chatResponse.tokenUsage().inputTokenCount(),
                    chatResponse.tokenUsage().outputTokenCount(),
                    chatResponse.tokenUsage().totalTokenCount());

            return ResponseMessageUtils.buildChatResponse(answerQuestionAgent.getMessages(),
                    options, sources, chatResponse, keywords);
        }
    }



    public void runStreaming(
            List<ChatMessage> conversationHistory,
            RAGOptions options,
            OutputStream outputStream) {

        String userId = this.loggedUserService.getLoggedUser().entraId();

        // STEP 1: Extract keywords from the chat history to use for retrieval.
        var extractKeywordsAssistant = new ExtractKeywordsAgent(this.chatModel, conversationHistory);
        var keywords = extractKeywordsAssistant.extractKeywords();
        LOGGER.info("Extracted keywords for retrieval: {}", keywords);

        // STEP 2: Check if this is a PSA template request
        UserMessage userQuestion = (UserMessage)conversationHistory.get(conversationHistory.size() - 1);
        boolean isPSARequest = psaTemplateService.isPSATemplateRequest(userQuestion.singleText());
        ContentRetriever contentRetriever;
        List<Content> retrievedSourcesStream;
        final String propertyAddress;
        if (isPSARequest) {
            propertyAddress = psaTemplateService.extractPropertyAddress(userQuestion.singleText());
            LOGGER.info("PSA template request detected. Property address: {}", propertyAddress);
            contentRetriever = buildContentRetriever(options, userId);
            retrievedSourcesStream = contentRetriever.retrieve(Query.from(keywords));
        } else {
            propertyAddress = null;
            // STEP 3: Retrieve relevant documents using keywords extracted from the chat history.
            contentRetriever = buildContentRetriever(options, userId);
            retrievedSourcesStream = contentRetriever.retrieve(Query.from(keywords));
        }

        // Filter sources for PSA requests to only include property-related documents
        final var sources = isPSARequest ?
            retrievedSourcesStream.stream()
                .filter(source -> {
                    String filename = source.textSegment().metadata().getString("file_name");
                    java.util.Map<String, String> metadata = new java.util.HashMap<>();
                    source.textSegment().metadata().toMap().forEach((k, v) ->
                        metadata.put(k, v != null ? v.toString() : null));
                    return psaTemplateService.isPropertyRelatedDocument(filename, metadata, propertyAddress);
                })
                .collect(java.util.stream.Collectors.toList()) : retrievedSourcesStream;

        LOGGER.info("Total {} sources retrieved (after filtering)", sources.size());

        // STEP 4: Generate a contextual and content specific answer using the search results and chat history
        conversationHistory.remove(conversationHistory.size() - 1);

        if (isPSARequest) {
            // Use enhanced PSA template agent with SharePoint integration
            var enhancedPSATemplateAgent = new EnhancedPSATemplateAgent(
                    conversationHistory,
                    retrievedSourcesStream,
                    options.getPromptTemplate(),
                    options.isSuggestFollowupQuestions(),
                    this.chatModel,
                    this.streamingChatModel,
                    propertyAddress,
                    psaTemplateService.getPSAConfig(),
                    psaTemplateService
            );
            // Store the agent for later access to PSA document result
            this.lastPSAAgent = enhancedPSATemplateAgent;

            var streamingResponseHandler = new StreamingChatResponseHandler() {
                private int index = 0;
                @Override
                public void onPartialResponse(String partialResponse) {
                    ChatAppResponse chatAppResponse;
                    if (index == 0)
                      chatAppResponse = ResponseMessageUtils.buildDelta0(options, sources, partialResponse);
                     else
                      chatAppResponse = ResponseMessageUtils.buildDelta(partialResponse);

                     index++;

                    try {
                        String value = objectMapper.writeValueAsString(chatAppResponse) + "\n";
                        outputStream.write(value.getBytes());
                        outputStream.flush();
                    } catch (Exception e) {
                        LOGGER.warn("Error while trying to send delta PSA response to the stream", e);
                    }
                }

                @Override
                public void onCompleteResponse(ChatResponse chatResponse) {
                   var chatAppResponse = ResponseMessageUtils.buildDeltaComplete(enhancedPSATemplateAgent.getMessages(),
                            options, sources, chatResponse, keywords);

                    try {
                        String value = objectMapper.writeValueAsString(chatAppResponse) + "\n";
                        outputStream.write(value.getBytes());
                        outputStream.flush();
                    } catch (IOException e) {
                        LOGGER.warn("Error while trying to send last PSA response to the stream", e);
                    }
                }

                @Override
                public void onError(Throwable error) {
                    throw new RuntimeException("Error during PSA streaming response", error);
                }
            };

            enhancedPSATemplateAgent.generatePSATemplateStream(userQuestion.singleText(), streamingResponseHandler);
        } else {
            // Use standard answer question agent for regular questions
            var answerQuestionAgent = new AnswerQuestionAgent(
                    conversationHistory,
                    sources,
                    options.getPromptTemplate(),
                    options.isSuggestFollowupQuestions(),
                    this.chatModel,
                    this.streamingChatModel
            );

        var streamingResponseHandler = new StreamingChatResponseHandler() {
            private int index = 0;
            @Override
            public void onPartialResponse(String partialResponse) {

                ChatAppResponse chatAppResponse;
                if (index == 0)
                  chatAppResponse = ResponseMessageUtils.buildDelta0(options, sources, partialResponse);
                 else
                  chatAppResponse = ResponseMessageUtils.buildDelta(partialResponse);

                 index++;

                try {
                    String value = objectMapper.writeValueAsString(chatAppResponse) + "\n";
                    outputStream.write(value.getBytes());
                    outputStream.flush();
                } catch (Exception e) {
                    LOGGER.warn("Error while trying to send delta chat response to the stream",e);
                }
            }

            @Override
            public void onCompleteResponse(ChatResponse chatResponse) {
               var chatAppResponse = ResponseMessageUtils.buildDeltaComplete(answerQuestionAgent.getMessages()
                        , options, sources,chatResponse,keywords);

                try {
                    String value = objectMapper.writeValueAsString(chatAppResponse) + "\n";
                    outputStream.write(value.getBytes());
                    outputStream.flush();
                } catch (IOException e) {
                    LOGGER.warn("Error while trying to send last chat response to the stream",e);
                }
            }

            @Override
            public void onError(Throwable error) {
                // Implement error handling here
                throw new RuntimeException("Error during streaming response", error);
            }

            };

            answerQuestionAgent.answerQuestionStream(userQuestion.singleText(), options, streamingResponseHandler);
        }
    }


    private ContentRetriever buildContentRetriever(RAGOptions options, String userId) {
        LoggedUser currentUser = loggedUserService.getLoggedUser();
        LOGGER.info("Building ContentRetriever - userId: '{}', user: '{}', globalAccess: {}, excludeCategory: '{}'",
                userId, currentUser.username(), enableGlobalDocumentAccess, options.getExcludeCategory());

        AzureAiSearchQueryType queryType;

        switch (options.getRetrievalMode())
        {
            case text:
                queryType = AzureAiSearchQueryType.FULL_TEXT;
                break;
            case hybrid:
                if(options.isSemanticRanker())
                    queryType = AzureAiSearchQueryType.HYBRID_WITH_RERANKING;
                else
                    queryType = AzureAiSearchQueryType.HYBRID;
                break;
            case vectors:
                queryType = AzureAiSearchQueryType.VECTOR;
                break;
            default:
                throw new IllegalArgumentException("Unsupported retrieval mode: " + options.getRetrievalMode());
        }

        String endpoint = "https://%s.search.windows.net".formatted(searchServiceName);

        var builder = AzureAiSearchContentRetriever.builder()
                .endpoint(endpoint)
                .indexName(this.indexName)
                .tokenCredential(this.tokenCredential)
                .embeddingModel(this.embeddingModel)
                .maxResults(options.getTop())
                .minScore(options.getMinimumSearchScore())
                .queryType(queryType)
                .dimensions(this.dimensions)
                .createOrUpdateIndex(false);

        // Apply filtering logic based on SharePoint permissions and global access settings
        var filterExpression = buildSecurityFilter(currentUser, options.getExcludeCategory());
        if (filterExpression != null) {
            builder.filter(filterExpression);
        }

        return builder.build();
    }

    private Filter buildSecurityFilter(LoggedUser currentUser, String excludeCategory) {
        Filter categoryFilter = null;

        // Build category exclusion filter if specified
        if (excludeCategory != null && !excludeCategory.isEmpty()) {
            categoryFilter = metadataKey("category").isNotEqualTo(excludeCategory);
            LOGGER.info("Category filter applied: exclude '{}'", excludeCategory);
        }

        // Build permission filter based on global access and SharePoint permissions
        if (enableGlobalDocumentAccess) {
            LOGGER.info("Global access enabled - no SharePoint permission filtering applied");
            // With global access, we only apply category filtering
            return categoryFilter;
        } else {
            // Apply SharePoint permission-based filtering
            Filter permissionFilter = buildSharePointPermissionFilter(currentUser);

            // Combine permission and category filters
            if (permissionFilter != null && categoryFilter != null) {
                LOGGER.info("Applying both SharePoint permission and category filters");
                return permissionFilter.and(categoryFilter);
            } else if (permissionFilter != null) {
                LOGGER.info("Applying SharePoint permission filter only");
                return permissionFilter;
            } else if (categoryFilter != null) {
                LOGGER.info("Applying category filter only (no permission restrictions)");
                return categoryFilter;
            } else {
                LOGGER.info("No filters applied");
                return null;
            }
        }
    }

    private Filter buildSharePointPermissionFilter(LoggedUser currentUser) {
        if (currentUser == null) {
            LOGGER.warn("No logged user found - applying restrictive filter");
            // Return a filter that matches no documents for security
            return metadataKey("sharepoint_permissions").isEqualTo("__NO_ACCESS__");
        }

        // Build filter to check if user has access based on SharePoint permissions
        // The sharepoint_permissions field should contain roles/groups that have access
        // We'll check if the user's role, username, or email matches any of the permissions

        String userRole = currentUser.role();
        String userName = currentUser.username();
        String userEmail = currentUser.mail();

        LOGGER.info("Building SharePoint permission filter for user: '{}', role: '{}', email: '{}'",
                userName, userRole, userEmail);

        // Create OR conditions for different permission matching scenarios
        Filter roleFilter = null;
        Filter usernameFilter = null;
        Filter emailFilter = null;

        // Check if user's role has access
        if (userRole != null && !userRole.isEmpty() && !userRole.equals("generic")) {
            roleFilter = metadataKey("sharepoint_permissions").isEqualTo(userRole);
        }

        // Check if user's username has access
        if (userName != null && !userName.isEmpty()) {
            usernameFilter = metadataKey("sharepoint_permissions").isEqualTo(userName);
        }

        // Check if user's email has access
        if (userEmail != null && !userEmail.isEmpty() && !userEmail.equals(userName)) {
            emailFilter = metadataKey("sharepoint_permissions").isEqualTo(userEmail);
        }

        // Combine filters with OR logic - user has access if any of their identifiers match
        Filter combinedFilter = null;
        if (roleFilter != null) {
            combinedFilter = roleFilter;
        }
        if (usernameFilter != null) {
            combinedFilter = (combinedFilter != null) ? combinedFilter.or(usernameFilter) : usernameFilter;
        }
        if (emailFilter != null) {
            combinedFilter = (combinedFilter != null) ? combinedFilter.or(emailFilter) : emailFilter;
        }

        if (combinedFilter != null) {
            LOGGER.info("SharePoint permission filter created with OR conditions for role/username/email");
        } else {
            LOGGER.warn("No valid user identifiers found - applying restrictive filter");
            combinedFilter = metadataKey("sharepoint_permissions").isEqualTo("__NO_ACCESS__");
        }

        return combinedFilter;
    }
    
    /**
     * Get the PSA document result from the last PSA request processing
     * @return PSADocumentResult if available, null otherwise
     */
    public PSATemplateService.PSADocumentResult getLastPSADocumentResult() {
        if (lastPSAAgent != null) {
            return lastPSAAgent.getPSADocumentResult();
        }
        return null;
    }
}