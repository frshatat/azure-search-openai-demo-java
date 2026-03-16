// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vequity.openai.rag.config.PSATemplateConfiguration;
import com.vequity.openai.rag.proxy.SharePointService;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.V;

/**
 * Service to handle PSA template detection, property address matching logic,
 * and SharePoint template processing
 */
@Service
public class PSATemplateService {

    private static final Logger logger = LoggerFactory.getLogger(PSATemplateService.class);

    /**
     * AI Service interface for data extraction
     */
    interface DataExtractionService {
        @dev.langchain4j.service.UserMessage("""
        {{prompt}}
        """)
        String extractData(@V("prompt") String prompt);
    }

    private final PSATemplateConfiguration psaConfig;
    private final SharePointService sharePointService;
    private final ChatModel chatModel;
    private final ObjectMapper objectMapper;

    @Autowired
    public PSATemplateService(PSATemplateConfiguration psaConfig,
                              SharePointService sharePointService,
                              ChatModel chatModel,
                              ObjectMapper objectMapper) {
        this.psaConfig = psaConfig;
        this.sharePointService = sharePointService;
        this.chatModel = chatModel;
        this.objectMapper = objectMapper;
    }

    /**
     * Determines if the user request is asking for a PSA template
     * @param userMessage The user's message/question
     * @return true if PSA template is requested
     */
    public boolean isPSATemplateRequest(String userMessage) {
        if (userMessage == null || userMessage.trim().isEmpty()) {
            return false;
        }

        String lowerMessage = userMessage.toLowerCase();
        return Arrays.stream(psaConfig.getPsaRequestKeywords())
                .anyMatch(keyword -> lowerMessage.contains(keyword.toLowerCase()));
    }

    /**
     * Checks if a document contains property address information in metadata or filename
     * @param filename The document filename
     * @param metadata The document metadata (can be null)
     * @param propertyAddress The property address to match against (optional)
     * @return true if document is property-related
     */
    public boolean isPropertyRelatedDocument(String filename, java.util.Map<String, String> metadata, String propertyAddress) {
        if (!psaConfig.isEnableStrictPropertyMatching()) {
            return true; // If strict matching is disabled, allow all documents
        }

        // Check filename patterns
        if (filename != null && containsPropertyInfo(filename, propertyAddress)) {
            return true;
        }

        // Check metadata fields for property address information
        if (metadata != null) {
            for (String field : psaConfig.getPropertyAddressFields()) {
                String fieldValue = metadata.get(field);
                if (fieldValue != null && containsPropertyInfo(fieldValue, propertyAddress)) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Extracts property address from user message or context
     * @param userMessage The user's message
     * @return extracted property address or null if not found
     */
    public String extractPropertyAddress(String userMessage) {
        if (userMessage == null) {
            return null;
        }

        // Basic regex patterns to extract addresses
        // This can be enhanced with more sophisticated address parsing
        String[] addressPatterns = {
                "\\b\\d+\\s+[A-Za-z\\s]+(?:Street|St|Avenue|Ave|Road|Rd|Boulevard|Blvd|Drive|Dr|Lane|Ln|Court|Ct|Circle|Cir|Way)\\b",
                "(?:property(?:\\s+(?:at|located|on))?\\s*:?\\s*)([^,\\.\\n]+)",
                "(?:address(?:\\s*:)?\\s*)([^,\\.\\n]+)"
        };

        for (String pattern : addressPatterns) {
            Pattern p = Pattern.compile(pattern, Pattern.CASE_INSENSITIVE);
            java.util.regex.Matcher m = p.matcher(userMessage);
            if (m.find()) {
                return m.group(m.groupCount() > 0 ? 1 : 0).trim();
            }
        }

        return null;
    }

    /**
     * Gets the PSA template configuration for template retrieval
     * @return PSA template configuration
     */
    public PSATemplateConfiguration getPSAConfig() {
        return psaConfig;
    }



    private String generatePSAFilename(String propertyAddress) {
        String timestamp = java.time.LocalDateTime.now().format(
            java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        if (propertyAddress != null && !propertyAddress.trim().isEmpty()) {
            // Clean up address for filename
            String cleanAddress = propertyAddress.replaceAll("[^a-zA-Z0-9\\s-]", "")
                .replaceAll("\\s+", "_")
                .substring(0, Math.min(50, propertyAddress.length()));
            return String.format("PSA_%s_%s.docx", cleanAddress, timestamp);
        }
        return String.format("PSA_Document_%s.docx", timestamp);
    }

    /**
     * Result class for PSA document generation
     */
    public static class PSADocumentResult {
        private final byte[] docxBytes;
        private final String filename;
        private final String message;
        private final String textContent;

        public PSADocumentResult(byte[] docxBytes, String filename, String message, String textContent) {
            this.docxBytes = docxBytes;
            this.filename = filename;
            this.message = message;
            this.textContent = textContent;
        }

        public byte[] getDocxBytes() {
            return docxBytes;
        }

        public String getFilename() {
            return filename;
        }

        public String getMessage() {
            return message;
        }
        
        public String getTextContent() {
            return textContent;
        }
        
        public boolean hasDocxBytes() {
            return docxBytes != null && docxBytes.length > 0;
        }
    }

    /**
     * Retrieves and processes PSA template from SharePoint with intelligent data injection
     * Uses already retrieved search results for property data processing
     * @param userMessage The user's message/request
     * @param searchResults Already retrieved search results from ContentRetriever
     * @param userContext Additional context information
     * @return PSADocumentResult containing both text and DOCX versions, or null if template not found
     */
    public PSADocumentResult getProcessedPSATemplate(String userMessage, List<Content> searchResults, Map<String, Object> userContext) {
        try {
            logger.info("Processing PSA template request with provided search results");

            // Extract property address from user message
            String propertyAddress = extractPropertyAddress(userMessage);
            if (propertyAddress == null) {
                logger.warn("No property address found in user message. PSA template processing may be limited.");
            }

            // STEP 1: Convert search results to JSON format for AI processing
            String searchResultsJson = convertSearchResultsToJson(searchResults);
            logger.info("Processing {} search results ({} characters of data)",
                    searchResults != null ? searchResults.size() : 0,
                    searchResultsJson != null ? searchResultsJson.length() : 0);

            // STEP 2: Retrieve template (could be DOCX or text). For now assume raw textual template.
            InputStream templateStream = sharePointService.getTemplateDocument(psaConfig.getDefaultTemplateId());
            if (templateStream == null) {
                logger.error("Failed to retrieve PSA template from SharePoint: {}", psaConfig.getDefaultTemplateId());
                return null;
            }

            // Read bytes (to allow multiple passes if needed)
            byte[] templateBytes = templateStream.readAllBytes();
            boolean isDocx = isDocxFile(templateBytes);
            String templateContent;
            if (isDocx) {
                templateContent = extractDocxFullText(templateBytes);
                logger.info("Retrieved DOCX PSA template ({} chars aggregated text)", templateContent.length());
            } else {
                templateContent = new String(templateBytes, StandardCharsets.UTF_8);
                logger.info("Retrieved text PSA template ({} characters)", templateContent.length());
            }

            // STEP 3: Extract placeholders dynamically from template text
            List<String> placeholders = extractTemplatePlaceholders(templateContent);
            logger.info("Detected {} placeholders (list suppressed)", placeholders.size());
            if (placeholders.isEmpty()) {
                logger.warn("No placeholders detected in template; returning original template content");
                String filename = generatePSAFilename(propertyAddress);
                String message = "Template processed (no placeholders found)";
                if (isDocx) {
                    return new PSADocumentResult(templateBytes, filename, message, templateContent);
                } else {
                    return new PSADocumentResult(null, filename, message, templateContent);
                }
            }

            // STEP 4: Build AI prompt and get field map
            String aiPrompt = buildDynamicFieldExtractionPrompt(userMessage, searchResultsJson, placeholders, userContext);
            DataExtractionService extractionService = AiServices.create(DataExtractionService.class, chatModel);
            String aiResponse = extractionService.extractData(aiPrompt);
            logger.debug("AI placeholder extraction raw response ({} chars)", aiResponse != null ? aiResponse.length() : 0);
            Map<String, String> aiFieldMap = parseAIFieldMap(aiResponse, placeholders);

            // STEP 6: Inject values and create result
            String filename = generatePSAFilename(propertyAddress);
            String message = String.format("PSA document processed successfully for property: %s", 
                propertyAddress != null ? propertyAddress : "Unknown");
                
            if (isDocx) {
                byte[] replacedDocx = replaceDocxPlaceholders(templateBytes, aiFieldMap);
                String replacedText = extractDocxFullText(replacedDocx);
                logger.info("Processed DOCX PSA template with {} resolved fields", aiFieldMap.size());
                return new PSADocumentResult(replacedDocx, filename, message, replacedText);
            } else {
                String mergedText = injectValues(templateContent, aiFieldMap);
                logger.info("Processed text PSA template with {} resolved fields", aiFieldMap.size());
                // For text templates, we don't have DOCX bytes
                return new PSADocumentResult(null, filename, message, mergedText);
            }

        } catch (IOException e) {
            logger.error("Error reading PSA template from SharePoint", e);
            return null;
        } catch (RuntimeException e) {
            logger.error("Error processing PSA template with provided search results", e);
            return null;
        }
    }

    /**
     * Convert search results from ContentRetriever to JSON format for AI processing
     * @param searchResults Already retrieved search results from ContentRetriever
     * @return JSON string representation of search results
     */
    private String convertSearchResultsToJson(List<Content> searchResults) {
        try {
            if (searchResults == null || searchResults.isEmpty()) {
                logger.warn("No search results provided for PSA template processing");
                return "[]";
            }

            List<Map<String, Object>> resultList = new ArrayList<>();

            for (Content content : searchResults) {
                Map<String, Object> resultMap = new HashMap<>();

                // Extract content text
                resultMap.put("content", content.textSegment().text());

                // Extract metadata
                var metadata = content.textSegment().metadata();
                if (metadata != null) {
                    // Add common metadata fields
                    if (metadata.getString("file_name") != null) {
                        resultMap.put("file_name", metadata.getString("file_name"));
                    }
                    if (metadata.getString("metadata_title") != null) {
                        resultMap.put("metadata_title", metadata.getString("metadata_title"));
                    }
                    if (metadata.getString("metadata_author") != null) {
                        resultMap.put("metadata_author", metadata.getString("metadata_author"));
                    }
                    if (metadata.getString("url") != null) {
                        resultMap.put("url", metadata.getString("url"));
                    }
                }

                resultList.add(resultMap);
            }

            logger.debug("Converted {} search results to JSON format", resultList.size());
            return objectMapper.writeValueAsString(resultList);

        } catch (JsonProcessingException e) {
            logger.error("Error converting search results to JSON", e);
            return "[]";
        }
    }



    private boolean containsPropertyInfo(String text, String propertyAddress) {
        if (text == null) {
            return false;
        }

        String lowerText = text.toLowerCase();

        // Check if specific property address is mentioned
        if (propertyAddress != null && !propertyAddress.trim().isEmpty()) {
            String lowerAddress = propertyAddress.toLowerCase();
            if (lowerText.contains(lowerAddress)) {
                return true;
            }

            // Check for partial address matches (street names, numbers, etc.)
            String[] addressParts = lowerAddress.split("\\s+");
            int matchCount = 0;
            for (String part : addressParts) {
                if (part.length() > 2 && lowerText.contains(part)) {
                    matchCount++;
                }
            }
            // If more than half of address parts match, consider it related
            if (matchCount > addressParts.length / 2) {
                return true;
            }
        }

        // Check filename patterns for generic property indicators
        for (String pattern : psaConfig.getPropertyFilenamePatterns()) {
            String regex = pattern.replace("*", ".*").toLowerCase();
            if (lowerText.matches(regex)) {
                return true;
            }
        }

        return false;
    }
    // ===================== New dynamic placeholder flow helpers =====================

    private List<String> extractTemplatePlaceholders(String templateContent) {
        Set<String> set = new HashSet<>();
        if (templateContent == null) return List.of();
        Pattern p = Pattern.compile("\\{\\{([^}]+)\\}\\}");
        java.util.regex.Matcher m = p.matcher(templateContent);
        while (m.find()) {
            String name = m.group(1).trim();
            if (!name.isEmpty()) set.add(name);
        }
        return new ArrayList<>(set);
    }

    private String buildDynamicFieldExtractionPrompt(String userMessage,
                                                     String searchResultsJson,
                                                     List<String> placeholders,
                                                     Map<String, Object> userContext) {
        StringBuilder sb = new StringBuilder();
        sb.append("Extract data ONLY from provided sources. Return minified JSON mapping each of these ")
                .append(placeholders.size())
                .append(" field names to their extracted values. Use 'TO BE FILLED' when data not found in sources. Do not assume or create values. Dates: 'Month D, YYYY'. Money: prefix with $. No commentary, no markdown, no extra keys.\n");
        sb.append("User message (truncated): ");
        if (userMessage != null) sb.append(userMessage, 0, Math.min(userMessage.length(), 400));
        sb.append("\nSearch results JSON (truncated): \n");
        if (searchResultsJson != null) {
            sb.append(searchResultsJson);
        }
        sb.append("\nContext: ");
        if (userContext != null && !userContext.isEmpty()) {
            userContext.forEach((k,v)-> sb.append(k).append('=').append(v).append(';'));
        }
        sb.append("\nField names (comma separated, DO NOT echo this list back, just use as keys): ");
        // Provide as a compact comma-separated list so model knows required keys without printing them in final output
        for (int i=0;i<placeholders.size();i++){ if(i>0) sb.append(','); sb.append(placeholders.get(i)); }
        sb.append("\nJSON only: ");
        return sb.toString();
    }

    private Map<String, String> parseAIFieldMap(String aiResponse, List<String> placeholders) {
        Map<String, String> map = new HashMap<>();
        if (aiResponse == null) return map;
        try {
            JsonNode node = objectMapper.readTree(aiResponse.trim());
            if (node.isObject()) {
                node.fields().forEachRemaining(e -> map.put(e.getKey(), e.getValue().asText()));
            }
        } catch (JsonProcessingException ex) {
            logger.warn("AI response not valid JSON: {}", ex.getMessage());
        }
        // ensure only expected placeholders
        if (!placeholders.isEmpty()) {
            map.keySet().retainAll(new HashSet<>(placeholders));
        }
        return map;
    }

    private String defaultValueFor(String placeholder) {
        // Could be customized per placeholder type in the future
        return "TO BE FILLED";
    }

    private String injectValues(String templateContent, Map<String, String> values) {
        Pattern p = Pattern.compile("\\{\\{([^}]+)\\}\\}");
        java.util.regex.Matcher m = p.matcher(templateContent);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String key = m.group(1).trim();
            String replacement = values.getOrDefault(key, defaultValueFor(key));
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    // ===================== DOCX Helpers =====================
    private boolean isDocxFile(byte[] bytes) {
        // DOCX is a ZIP file: starts with PK (0x50 0x4B)
        return bytes != null && bytes.length > 4 && bytes[0] == 'P' && bytes[1] == 'K';
    }

    private String extractDocxFullText(byte[] docxBytes) {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(docxBytes))) {
            StringBuilder sb = new StringBuilder();
            for (XWPFParagraph p : doc.getParagraphs()) {
                sb.append(p.getText()).append('\n');
            }
            for (XWPFTable table : doc.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    for (XWPFTableCell cell : row.getTableCells()) {
                        for (XWPFParagraph p : cell.getParagraphs()) {
                            sb.append(p.getText()).append('\n');
                        }
                    }
                }
            }
            return sb.toString();
        } catch (IOException e) {
            logger.error("Failed to extract DOCX text", e);
            return "";
        }
    }

    private byte[] replaceDocxPlaceholders(byte[] docxBytes, Map<String, String> values) {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(docxBytes))) {
            replaceInParagraphs(doc.getParagraphs(), values);
            for (XWPFTable table : doc.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    for (XWPFTableCell cell : row.getTableCells()) {
                        replaceInParagraphs(cell.getParagraphs(), values);
                    }
                }
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            doc.write(baos);
            return baos.toByteArray();
        } catch (IOException e) {
            logger.error("Failed to replace DOCX placeholders", e);
            return docxBytes; // fallback original
        }
    }

    private void replaceInParagraphs(List<XWPFParagraph> paragraphs, Map<String, String> values) {
        Pattern placeholderPattern = Pattern.compile("\\{\\{([^}]+)\\}\\}");
        for (XWPFParagraph paragraph : paragraphs) {
            String original = paragraph.getText();
            if (original == null || original.isEmpty()) continue;
            java.util.regex.Matcher m = placeholderPattern.matcher(original);
            boolean found = false;
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                found = true;
                String key = m.group(1).trim();
                String replacement = values.getOrDefault(key, defaultValueFor(key));
                m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(replacement));
            }
            if (found) {
                m.appendTail(sb);
                // collapse runs and set new text
                List<XWPFRun> runs = paragraph.getRuns();
                for (int i = runs.size() - 1; i >= 1; i--) {
                    paragraph.removeRun(i);
                }
                if (runs.isEmpty()) {
                    paragraph.createRun();
                }
                runs = paragraph.getRuns();
                runs.get(0).setText(sb.toString(), 0);
            }
        }
    }
}