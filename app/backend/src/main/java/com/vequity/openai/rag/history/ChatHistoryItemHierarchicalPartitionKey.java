package com.vequity.openai.rag.history;

import lombok.Data;

@Data
public abstract class ChatHistoryItemHierarchicalPartitionKey {
    private String entraOid;
    private String sessionId;
}
