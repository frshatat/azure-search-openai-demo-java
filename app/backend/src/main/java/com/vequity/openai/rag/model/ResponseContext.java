// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;


@JsonInclude(JsonInclude.Include.NON_NULL)
public record ResponseContext(ResponseDataPoint data_points,List<ResponseThought> thoughts, List<String> followup_questions) {}

