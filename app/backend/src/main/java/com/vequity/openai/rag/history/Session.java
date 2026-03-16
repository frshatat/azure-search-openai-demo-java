package com.vequity.openai.rag.history;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class Session extends ChatHistoryItem {
    private String title;
    private Long timestamp;
}
