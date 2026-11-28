package app.handler;

import java.util.Map;

import com.sun.net.httpserver.HttpExchange;

import app.domain.Trainer;
import app.service.GymService;

public class TrainerHandler extends BaseHandler {
    private final GymService gymService;

    public TrainerHandler(GymService gymService) {
        this.gymService = gymService;
    }

    @Override
    protected void handleRequest(HttpExchange exchange) throws Exception {
        String method = exchange.getRequestMethod();
        String[] parts = exchange.getRequestURI().getPath().split("/", -1);

        if (parts.length < 2 || !"trainers".equals(parts[1])) {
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

        sendError(exchange, 404, "Ресурс не найден");
    }

    private void handleCollection(HttpExchange exchange, String method) throws Exception {
        switch (method) {
            case "POST" -> {
                Trainer trainer = parseBody(exchange, Trainer.class);
                Trainer created = gymService.createTrainer(trainer);
                sendJson(exchange, 201, created);
            }
            case "GET" -> {
                Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
                sendJson(exchange, 200, gymService.getTrainers(params.get("specialty")));
            }
            default -> sendMethodNotAllowed(exchange, "GET, POST");
        }
    }

    private void handleItem(HttpExchange exchange, String method, String id) throws Exception {
        switch (method) {
            case "GET" -> sendJson(exchange, 200, gymService.getTrainer(id));
            case "PUT" -> {
                Trainer trainer = parseBody(exchange, Trainer.class);
                Trainer updated = gymService.updateTrainer(id, trainer);
                sendJson(exchange, 200, updated);
            }
            case "DELETE" -> {
                gymService.deleteTrainer(id);
                sendNoContent(exchange);
            }
            default -> sendMethodNotAllowed(exchange, "GET, PUT, DELETE");
        }
    }
}