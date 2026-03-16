package com.vequity.openai.rag.service;

import com.azure.core.credential.TokenCredential;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vequity.openai.rag.approaches.RAGOptions;
import com.vequity.openai.rag.chat.langchain4j.Langchain4JChatFlow;
import com.vequity.openai.rag.security.LoggedUser;
import com.vequity.openai.rag.security.LoggedUserService;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.content.retriever.azure.search.AzureAiSearchContentRetriever;
import dev.langchain4j.rag.content.retriever.azure.search.AzureAiSearchQueryType;
import dev.langchain4j.store.embedding.filter.Filter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import static dev.langchain4j.store.embedding.filter.MetadataFilterBuilder.metadataKey;

@Service
public class AzureAISearchService {

    private static final Logger LOGGER = LoggerFactory.getLogger(AzureAISearchService.class);
    private final LoggedUserService loggedUserService;
    private final EmbeddingModel embeddingModel;
    private final TokenCredential tokenCredential;
    @Value("${azureai.search.service}")
    String searchServiceName;

    @Value("${azureai.search.index}")
    String indexName;

    @Value("${openai.embedding.dimension}")
    int dimensions;

    @Value("${app.enableGlobalDocumentAccess:true}")
    boolean enableGlobalDocumentAccess;

    public AzureAISearchService(
            EmbeddingModel embeddingModel,
            LoggedUserService loggedUserService,
            TokenCredential tokenCredential) {
        this.embeddingModel = embeddingModel;
        this.loggedUserService = loggedUserService;
        this.tokenCredential = tokenCredential;
    }



    public ContentRetriever buildContentRetriever(RAGOptions options, String userId) {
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
}
