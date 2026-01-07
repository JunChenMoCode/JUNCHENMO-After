package com.jcm.mcp.mcp;

import com.fasterxml.jackson.databind.JsonNode;

public class McpTool {
    private final String serverId;
    private final String originalName;
    private final String exposedName;
    private final String description;
    private final JsonNode inputSchema;

    public McpTool(String serverId, String originalName, String exposedName, String description, JsonNode inputSchema) {
        this.serverId = serverId;
        this.originalName = originalName;
        this.exposedName = exposedName;
        this.description = description;
        this.inputSchema = inputSchema;
    }

    public String getServerId() {
        return serverId;
    }

    public String getOriginalName() {
        return originalName;
    }

    public String getExposedName() {
        return exposedName;
    }

    public String getDescription() {
        return description;
    }

    public JsonNode getInputSchema() {
        return inputSchema;
    }
}

