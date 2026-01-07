package com.jcm.mcp.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

public class StdioMcpClient implements AutoCloseable {

    private final ObjectMapper objectMapper;
    private final Process process;
    private final BufferedWriter stdin;
    private final BufferedReader stdout;
    private final ExecutorService readerExecutor;
    private final AtomicLong idGenerator = new AtomicLong(1);
    private final Map<Long, CompletableFuture<JsonNode>> inFlight = new ConcurrentHashMap<>();

    public StdioMcpClient(ObjectMapper objectMapper, Process process) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.process = Objects.requireNonNull(process, "process");
        this.stdin = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        this.stdout = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        this.readerExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "mcp-stdio-reader");
            t.setDaemon(true);
            return t;
        });
        this.readerExecutor.submit(this::readLoop);
    }

    public void initialize(String protocolVersion) {
        ObjectNode params = objectMapper.createObjectNode();
        params.put("protocolVersion", protocolVersion);
        params.set("capabilities", objectMapper.createObjectNode());
        ObjectNode clientInfo = objectMapper.createObjectNode();
        clientInfo.put("name", "jcm-mcp");
        clientInfo.put("version", "0.0.1-SNAPSHOT");
        params.set("clientInfo", clientInfo);
        request("initialize", params, Duration.ofSeconds(20));

        ObjectNode initialized = objectMapper.createObjectNode();
        initialized.put("jsonrpc", "2.0");
        initialized.put("method", "notifications/initialized");
        send(initialized);
    }

    public JsonNode listTools(Duration timeout) {
        ObjectNode params = objectMapper.createObjectNode();
        return request("tools/list", params, timeout);
    }

    public JsonNode callTool(String name, JsonNode arguments, Duration timeout) {
        ObjectNode params = objectMapper.createObjectNode();
        params.put("name", name);
        if (arguments == null || arguments.isNull()) {
            params.set("arguments", objectMapper.createObjectNode());
        } else {
            params.set("arguments", arguments);
        }
        return request("tools/call", params, timeout);
    }

    private JsonNode request(String method, JsonNode params, Duration timeout) {
        long id = idGenerator.getAndIncrement();
        CompletableFuture<JsonNode> future = new CompletableFuture<>();
        inFlight.put(id, future);

        ObjectNode req = objectMapper.createObjectNode();
        req.put("jsonrpc", "2.0");
        req.put("id", id);
        req.put("method", method);
        if (params != null) {
            req.set("params", params);
        }
        send(req);

        try {
            return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            inFlight.remove(id);
            throw new IllegalStateException("MCP request timeout: " + method, e);
        } catch (Exception e) {
            inFlight.remove(id);
            throw new IllegalStateException("MCP request failed: " + method, e);
        }
    }

    private void send(ObjectNode json) {
        try {
            String line = objectMapper.writeValueAsString(json);
            synchronized (stdin) {
                stdin.write(line);
                stdin.newLine();
                stdin.flush();
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to send MCP message", e);
        }
    }

    private void readLoop() {
        try {
            String line;
            while ((line = stdout.readLine()) != null) {
                JsonNode msg;
                try {
                    msg = objectMapper.readTree(line);
                } catch (Exception ignored) {
                    continue;
                }

                JsonNode idNode = msg.get("id");
                if (idNode == null || idNode.isNull()) {
                    continue;
                }
                long id = idNode.isNumber() ? idNode.asLong() : Long.parseLong(idNode.asText());
                CompletableFuture<JsonNode> future = inFlight.remove(id);
                if (future == null) {
                    continue;
                }
                if (msg.has("error")) {
                    future.completeExceptionally(new IllegalStateException(msg.get("error").toString()));
                } else {
                    future.complete(msg.get("result"));
                }
            }
        } catch (IOException e) {
            for (CompletableFuture<JsonNode> f : inFlight.values()) {
                f.completeExceptionally(e);
            }
            inFlight.clear();
        }
    }

    @Override
    public void close() {
        try {
            stdin.close();
        } catch (IOException ignored) {
        }
        try {
            stdout.close();
        } catch (IOException ignored) {
        }
        readerExecutor.shutdownNow();
        try {
            readerExecutor.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        process.destroy();
        try {
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}

