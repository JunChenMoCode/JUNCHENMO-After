package com.jcm.mcp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jcm.mcp.deepseek.DeepSeekClient;
import com.jcm.mcp.mcp.McpTool;
import com.jcm.mcp.mcp.McpToolCallResult;
import com.jcm.mcp.mcp.McpToolRegistry;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class McpChatService {

    private final ObjectMapper objectMapper;
    private final DeepSeekClient deepSeekClient;
    private final McpToolRegistry toolRegistry;
    private final Map<String, List<ObjectNode>> sessions = new ConcurrentHashMap<>();

    public McpChatService(ObjectMapper objectMapper, DeepSeekClient deepSeekClient, McpToolRegistry toolRegistry) {
        this.objectMapper = objectMapper;
        this.deepSeekClient = deepSeekClient;
        this.toolRegistry = toolRegistry;
    }

    public String chat(String userInput, String sessionId) {
        List<ObjectNode> messageList = sessionId == null || sessionId.isBlank()
                ? new ArrayList<>()
                : sessions.computeIfAbsent(sessionId, k -> Collections.synchronizedList(new ArrayList<>()));

        synchronized (messageList) {
            messageList.add(message("user", userInput));

            ArrayNode tools = buildTools();
            for (int i = 0; i < 6; i++) {
                ArrayNode messages = objectMapper.createArrayNode();
                for (ObjectNode m : messageList) {
                    messages.add(m);
                }

                JsonNode response = deepSeekClient.chatCompletions(messages, tools);
                JsonNode choiceMessage = response.path("choices").path(0).path("message");
                ObjectNode assistant = objectMapper.createObjectNode();
                assistant.put("role", "assistant");
                if (!choiceMessage.path("content").isMissingNode() && !choiceMessage.path("content").isNull()) {
                    assistant.put("content", choiceMessage.path("content").asText());
                }
                if (choiceMessage.has("tool_calls")) {
                    assistant.set("tool_calls", choiceMessage.get("tool_calls"));
                }
                messageList.add(assistant);

                JsonNode toolCalls = choiceMessage.get("tool_calls");
                if (toolCalls == null || !toolCalls.isArray() || toolCalls.size() == 0) {
                    return assistant.path("content").asText("");
                }

                for (JsonNode toolCall : toolCalls) {
                    String toolCallId = toolCall.path("id").asText();
                    String toolName = toolCall.path("function").path("name").asText();
                    String argumentsText = toolCall.path("function").path("arguments").asText("{}");
                    JsonNode arguments;
                    try {
                        arguments = objectMapper.readTree(argumentsText);
                    } catch (Exception e) {
                        arguments = objectMapper.createObjectNode();
                    }
                    McpToolCallResult toolResult = toolRegistry.callTool(toolName, arguments);
                    ObjectNode toolMsg = objectMapper.createObjectNode();
                    toolMsg.put("role", "tool");
                    toolMsg.put("tool_call_id", toolCallId);
                    toolMsg.put("content", toolResult.getRawResult() == null ? "" : toolResult.getRawResult().toString());
                    messageList.add(toolMsg);
                }
            }

            ObjectNode last = messageList.get(messageList.size() - 1);
            return last.path("content").asText("");
        }
    }

    private ArrayNode buildTools() {
        ArrayNode tools = objectMapper.createArrayNode();
        for (McpTool tool : toolRegistry.listTools()) {
            ObjectNode toolNode = objectMapper.createObjectNode();
            toolNode.put("type", "function");
            ObjectNode fn = objectMapper.createObjectNode();
            fn.put("name", tool.getExposedName());
            if (tool.getDescription() != null) {
                fn.put("description", tool.getDescription());
            }
            JsonNode schema = tool.getInputSchema();
            if (schema == null || schema.isNull()) {
                ObjectNode emptySchema = objectMapper.createObjectNode();
                emptySchema.put("type", "object");
                emptySchema.set("properties", objectMapper.createObjectNode());
                fn.set("parameters", emptySchema);
            } else {
                fn.set("parameters", schema);
            }
            toolNode.set("function", fn);
            tools.add(toolNode);
        }
        return tools;
    }

    private ObjectNode message(String role, String content) {
        ObjectNode msg = objectMapper.createObjectNode();
        msg.put("role", role);
        msg.put("content", content);
        return msg;
    }
}

