package app.handler;

import java.util.Map;

import com.sun.net.httpserver.HttpExchange;

import app.domain.Client;
import app.service.GymService;

public class ClientHandler extends BaseHandler {
    private final GymService gymService;

    public ClientHandler(GymService gymService) {
        this.gymService = gymService;
    }

    @Override
    protected void handleRequest(HttpExchange exchange) throws Exception {
        String method = exchange.getRequestMethod();
        String[] parts = exchange.getRequestURI().getPath().split("/", -1);

        if (parts.length < 2 || !"clients".equals(parts[1])) {
            sendError(exchange, 404, "Ресурс не найден");
            return;
        }

        if (parts.length == 2) {
            handleCollection(exchange, method);
            return;
        }

        if (parts.length == 3 && !parts[2].isBlank()) {
            handleItem(exchange, method, parts[2]);
            return;
        }

        if (parts.length == 4 && !parts[2].isBlank() && "book".equals(parts[3])) {
            handleBooking(exchange, method, parts[2]);
            return;
        }

        sendError(exchange, 404, "Ресурс не найден");
    }

    private void handleCollection(HttpExchange exchange, String method) throws Exception {
        switch (method) {
            case "POST" -> {
                Client client = parseBody(exchange, Client.class);
                Client created = gymService.createClient(client);
                sendJson(exchange, 201, created);
            }
            case "GET" -> {
                Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
                sendJson(exchange, 200, gymService.getClients(params.get("type")));
            }
            default -> sendMethodNotAllowed(exchange, "GET, POST");
        }
    }

    private void handleItem(HttpExchange exchange, String method, String id) throws Exception {
        switch (method) {
            case "GET" -> sendJson(exchange, 200, gymService.getClient(id));
            case "PUT" -> {
                Client client = parseBody(exchange, Client.class);
                Client updated = gymService.updateClient(id, client);
                sendJson(exchange, 200, updated);
            }
            case "DELETE" -> {
                gymService.deleteClient(id);
                sendNoContent(exchange);
            }
            default -> sendMethodNotAllowed(exchange, "GET, PUT, DELETE");
        }
    }

    private void handleBooking(HttpExchange exchange, String method, String clientId) throws Exception {
        if (!"POST".equals(method)) {
            sendMethodNotAllowed(exchange, "POST");
            return;
        }

        Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
        String trainerId = params.get("trainerId");
        if (trainerId == null || trainerId.isBlank()) {
            throw new IllegalArgumentException("Параметр trainerId обязателен");
        }

        gymService.bookSession(clientId, trainerId);
        sendJson(exchange, 200, Map.of("message", "Успешно записан на тренировку"));
    }
}