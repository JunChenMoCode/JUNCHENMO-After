package com.jcm.mcp.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jcm.mcp.config.McpProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class McpToolRegistry {

    private static final Logger log = LoggerFactory.getLogger(McpToolRegistry.class);

    private final ObjectMapper objectMapper;
    private final McpProperties properties;
    private final Map<String, StdioMcpClient> clients = new LinkedHashMap<>();
    private final Map<String, McpTool> toolsByExposedName = new LinkedHashMap<>();

    public McpToolRegistry(ObjectMapper objectMapper, McpProperties properties) {
        this.objectMapper = objectMapper;
        this.properties = properties;
        init();
    }

    public List<McpTool> listTools() {
        return new ArrayList<>(toolsByExposedName.values());
    }

    public McpToolCallResult callTool(String exposedName, JsonNode arguments) {
        McpTool tool = toolsByExposedName.get(exposedName);
        if (tool == null) {
            throw new IllegalArgumentException("Unknown tool: " + exposedName);
        }
        StdioMcpClient client = clients.get(tool.getServerId());
        if (client == null) {
            throw new IllegalStateException("MCP server not available: " + tool.getServerId());
        }
        JsonNode result = client.callTool(tool.getOriginalName(), arguments, Duration.ofSeconds(60));
        return new McpToolCallResult(result);
    }

    private void init() {
        if (properties.getServers() == null || properties.getServers().isEmpty()) {
            return;
        }

        for (Map.Entry<String, McpProperties.Server> entry : properties.getServers().entrySet()) {
            String serverId = entry.getKey();
            McpProperties.Server server = entry.getValue();
            try {
                StdioMcpClient client = startClient(serverId, server);
                clients.put(serverId, client);
                registerTools(serverId, client);
            } catch (Exception e) {
                log.warn("MCP server init failed: {}", serverId, e);
            }
        }
    }

    private StdioMcpClient startClient(String serverId, McpProperties.Server server) {
        List<String> command = new ArrayList<>();
        command.add(server.getCommand());
        if (server.getArgs() != null) {
            command.addAll(server.getArgs());
        }

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        if (server.getEnv() != null) {
            pb.environment().putAll(server.getEnv());
        }

        try {
            Process process = pb.start();
            StdioMcpClient client = new StdioMcpClient(objectMapper, process);
            client.initialize("2024-11-05");
            return client;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to start MCP server: " + serverId, e);
        }
    }

    private void registerTools(String serverId, StdioMcpClient client) {
        JsonNode result = client.listTools(Duration.ofSeconds(20));
        JsonNode tools = result == null ? null : result.get("tools");
        if (tools == null || !tools.isArray()) {
            return;
        }
        for (JsonNode tool : tools) {
            String name = tool.path("name").asText(null);
            if (name == null || name.isBlank()) {
                continue;
            }
            String exposedName = serverId + "__" + name;
            String description = tool.path("description").asText(null);
            JsonNode inputSchema = tool.get("inputSchema");
            toolsByExposedName.put(exposedName, new McpTool(serverId, name, exposedName, description, inputSchema));
        }
    }

    @PreDestroy
    public void close() {
        for (StdioMcpClient client : clients.values()) {
            try {
                client.close();
            } catch (Exception ignored) {
            }
        }
        clients.clear();
        toolsByExposedName.clear();
    }
}
