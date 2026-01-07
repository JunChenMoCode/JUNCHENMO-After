package com.jcm.mcp.mcp;

import com.fasterxml.jackson.databind.JsonNode;

public class McpToolCallResult {
    private final JsonNode rawResult;

    public McpToolCallResult(JsonNode rawResult) {
        this.rawResult = rawResult;
    }

    public JsonNode getRawResult() {
        return rawResult;
    }
}

