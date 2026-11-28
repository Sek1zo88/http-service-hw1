package app.handler;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import app.exception.BusinessRuleException;
import app.exception.NotFoundException;
import app.exception.PayloadTooLargeException;
import tools.jackson.databind.json.JsonMapper;

public abstract class BaseHandler implements HttpHandler {
    private static final int MAX_BODY_BYTES = 64 * 1024;
    private static final int BUFFER_SIZE = 4096;

    protected final JsonMapper mapper = JsonMapper.builder().build();

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            try {
                handleRequest(exchange);
            } catch (NotFoundException e) {
                sendError(exchange, 404, e.getMessage());
            } catch (BusinessRuleException e) {
                sendError(exchange, 409, e.getMessage());
            } catch (PayloadTooLargeException e) {
                sendError(exchange, 413, e.getMessage());
            } catch (IllegalArgumentException e) {
                sendError(exchange, 400, "Некорректный запрос: " + e.getMessage());
            } catch (Exception e) {
                System.err.println("Ошибка сервера: " + e.getMessage());
                sendError(exchange, 500, "Внутренняя ошибка сервера");
            }
        }
    }

    protected abstract void handleRequest(HttpExchange exchange) throws Exception;

    protected void sendJson(HttpExchange exchange, int statusCode, Object body) throws IOException {
        byte[] bytes = mapper.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    protected void sendNoContent(HttpExchange exchange) throws IOException {
        exchange.sendResponseHeaders(204, -1);
    }

    protected void sendMethodNotAllowed(HttpExchange exchange, String allowedMethods) throws IOException {
        exchange.getResponseHeaders().set("Allow", allowedMethods);
        sendError(exchange, 405, "Метод не поддерживается");
    }

    protected void sendError(HttpExchange exchange, int statusCode, String message) throws IOException {
        sendJson(exchange, statusCode, Map.of("error", message));
    }

    protected Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> params = new HashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return params;
        }

        for (String param : rawQuery.split("&")) {
            if (param.isEmpty()) {
                continue;
            }
            String[] pair = param.split("=", 2);
            String key = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
            String value = pair.length > 1
                    ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8)
                    : "";
            params.put(key, value);
        }
        return params;
    }

    protected <T> T parseBody(HttpExchange exchange, Class<T> clazz) throws IOException {
        validateContentLength(exchange);
        byte[] bodyBytes = readBodyWithLimit(exchange.getRequestBody());

        if (bodyBytes.length == 0) {
            throw new IllegalArgumentException("Тело запроса не может быть пустым");
        }

        try {
            T obj = mapper.readValue(bodyBytes, clazz);
            if (obj == null) {
                throw new IllegalArgumentException("Тело запроса пустое или некорректное");
            }
            return obj;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Некорректный формат JSON: " + e.getMessage());
        }
    }

    private void validateContentLength(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Content-Length");
        if (header == null) {
            return;
        }

        long contentLength;
        try {
            contentLength = Long.parseLong(header.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Некорректный заголовок Content-Length");
        }

        if (contentLength < 0) {
            throw new IllegalArgumentException("Заголовок Content-Length не может быть отрицательным");
        }
        if (contentLength > MAX_BODY_BYTES) {
            throw new PayloadTooLargeException(
                    "Размер тела запроса превышает лимит в " + MAX_BODY_BYTES + " байт");
        }
    }

    private byte[] readBodyWithLimit(InputStream input) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[BUFFER_SIZE];
        int totalBytes = 0;
        int bytesRead;

        while ((bytesRead = input.read(chunk)) != -1) {
            totalBytes += bytesRead;
            if (totalBytes > MAX_BODY_BYTES) {
                throw new PayloadTooLargeException(
                        "Размер тела запроса превышает лимит в " + MAX_BODY_BYTES + " байт");
            }
            buffer.write(chunk, 0, bytesRead);
        }

        return buffer.toByteArray();
    }
}