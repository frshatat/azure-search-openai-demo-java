package com.vequity.openai.indexer.service.dataverse.model;

import java.util.HashMap;
import java.util.Map;
import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import lombok.Builder.Default;

/**
 * Simple Dataverse entity model.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DataverseEntity {

    private String tableName;
    private String id;
    @Default
    private Map<String, Object> attributes = new HashMap<>();

    public DataverseEntity(String tableName) {
        this.tableName = tableName;
    }

    // Utility methods (Lombok handles getters/setters)
    public Object getAttribute(String key) {
        return attributes.get(key);
    }

    public String getAttributeAsString(String key) {
        Object value = attributes.get(key);
        return value != null ? value.toString() : null;
    }
}