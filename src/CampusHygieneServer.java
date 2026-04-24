import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class CampusHygieneServer {
    private static final int DEFAULT_PORT = 8080;
    private static final Path WEB_ROOT = Path.of("web").toAbsolutePath().normalize();

    private static final List<Area> areas = new ArrayList<>();
    private static final List<CheckRecord> records = new ArrayList<>();
    private static final AtomicInteger areaIdGen = new AtomicInteger(1000);
    private static final AtomicInteger recordIdGen = new AtomicInteger(5000);

    public static void main(String[] args) throws IOException {
        int port = resolvePort(args);
        seedData();

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api/areas", new AreasHandler());
        server.createContext("/api/records", new RecordsHandler());
        server.createContext("/api/summary", new SummaryHandler());
        server.createContext("/", new StaticFileHandler());

        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        System.out.println("校园卫生管理系统已启动: http://localhost:" + port);
    }

    private static int resolvePort(String[] args) {
        if (args != null && args.length > 0) {
            int argPort = parseIntSafe(args[0]);
            if (argPort > 0) {
                return argPort;
            }
        }
        String envPort = System.getenv("PORT");
        int parsed = parseIntSafe(envPort == null ? "" : envPort);
        return parsed > 0 ? parsed : DEFAULT_PORT;
    }

    private static void seedData() {
        Area a1 = new Area(areaIdGen.incrementAndGet(), "教学楼A一层走廊", "教学楼A", "良好", 92, LocalDate.now().minusDays(1).toString());
        Area a2 = new Area(areaIdGen.incrementAndGet(), "食堂后厨", "学生食堂", "待整改", 71, LocalDate.now().toString());
        Area a3 = new Area(areaIdGen.incrementAndGet(), "宿舍3号楼公共区", "宿舍区", "优秀", 96, LocalDate.now().minusDays(2).toString());
        areas.add(a1);
        areas.add(a2);
        areas.add(a3);

        records.add(new CheckRecord(
                recordIdGen.incrementAndGet(), a1.id, "王老师", LocalDate.now().minusDays(1).toString(), "地面少量纸屑", 92, true
        ));
        records.add(new CheckRecord(
                recordIdGen.incrementAndGet(), a2.id, "李老师", LocalDate.now().toString(), "排水沟有异味", 71, false
        ));
    }

    static class AreasHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            if ("GET".equalsIgnoreCase(method)) {
                sendJson(exchange, 200, areaListJson());
                return;
            }

            if ("POST".equalsIgnoreCase(method)) {
                Map<String, String> form = parseForm(exchange.getRequestBody());
                String name = form.getOrDefault("name", "").trim();
                String building = form.getOrDefault("building", "").trim();
                String status = form.getOrDefault("status", "待检查").trim();
                int score = parseIntSafe(form.getOrDefault("score", "0"));

                if (name.isEmpty() || building.isEmpty()) {
                    sendJson(exchange, 400, "{\"message\":\"name/building 不能为空\"}");
                    return;
                }

                synchronized (areas) {
                    Area area = new Area(areaIdGen.incrementAndGet(), name, building, status, score, LocalDate.now().toString());
                    areas.add(area);
                }
                sendJson(exchange, 201, "{\"message\":\"新增区域成功\"}");
                return;
            }

            if ("DELETE".equalsIgnoreCase(method)) {
                Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
                int id = parseIntSafe(query.getOrDefault("id", "0"));
                synchronized (areas) {
                    areas.removeIf(a -> a.id == id);
                }
                synchronized (records) {
                    records.removeIf(r -> r.areaId == id);
                }
                sendJson(exchange, 200, "{\"message\":\"删除成功\"}");
                return;
            }

            sendJson(exchange, 405, "{\"message\":\"方法不支持\"}");
        }
    }

    static class RecordsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            if ("GET".equalsIgnoreCase(method)) {
                sendJson(exchange, 200, recordListJson());
                return;
            }

            if ("POST".equalsIgnoreCase(method)) {
                Map<String, String> form = parseForm(exchange.getRequestBody());
                int areaId = parseIntSafe(form.getOrDefault("areaId", "0"));
                String inspector = form.getOrDefault("inspector", "").trim();
                String issue = form.getOrDefault("issue", "").trim();
                int cleanScore = parseIntSafe(form.getOrDefault("cleanScore", "0"));
                boolean rectified = "true".equalsIgnoreCase(form.getOrDefault("rectified", "false"));

                Area area = null;
                synchronized (areas) {
                    for (Area a : areas) {
                        if (a.id == areaId) {
                            area = a;
                            break;
                        }
                    }
                }
                if (area == null) {
                    sendJson(exchange, 400, "{\"message\":\"区域不存在\"}");
                    return;
                }
                if (inspector.isEmpty()) {
                    sendJson(exchange, 400, "{\"message\":\"inspector 不能为空\"}");
                    return;
                }

                synchronized (records) {
                    records.add(new CheckRecord(
                            recordIdGen.incrementAndGet(),
                            areaId,
                            inspector,
                            LocalDate.now().toString(),
                            issue,
                            cleanScore,
                            rectified
                    ));
                }
                synchronized (areas) {
                    area.cleanScore = cleanScore;
                    area.lastCheckDate = LocalDate.now().toString();
                    area.status = rectified ? "已整改" : (cleanScore >= 85 ? "良好" : "待整改");
                }

                sendJson(exchange, 201, "{\"message\":\"新增检查记录成功\"}");
                return;
            }

            sendJson(exchange, 405, "{\"message\":\"方法不支持\"}");
        }
    }

    static class SummaryHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            int totalAreas;
            int totalRecords;
            int highScore;
            int pendingRectify;
            synchronized (areas) {
                totalAreas = areas.size();
                highScore = (int) areas.stream().filter(a -> a.cleanScore >= 90).count();
                pendingRectify = (int) areas.stream().filter(a -> "待整改".equals(a.status)).count();
            }
            synchronized (records) {
                totalRecords = records.size();
            }
            String json = "{"
                    + "\"totalAreas\":" + totalAreas + ","
                    + "\"totalRecords\":" + totalRecords + ","
                    + "\"highScore\":" + highScore + ","
                    + "\"pendingRectify\":" + pendingRectify
                    + "}";
            sendJson(exchange, 200, json);
        }
    }

    static class StaticFileHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String requestPath = exchange.getRequestURI().getPath();
            if (requestPath.equals("/")) {
                requestPath = "/index.html";
            }

            Path file = WEB_ROOT.resolve(requestPath.substring(1)).normalize();
            if (!file.startsWith(WEB_ROOT) || !Files.exists(file) || Files.isDirectory(file)) {
                sendText(exchange, 404, "404 Not Found", "text/plain; charset=utf-8");
                return;
            }

            String contentType = contentType(file.getFileName().toString());
            byte[] data = Files.readAllBytes(file);
            Headers headers = exchange.getResponseHeaders();
            headers.set("Content-Type", contentType);
            exchange.sendResponseHeaders(200, data.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(data);
            }
        }
    }

    private static String areaListJson() {
        StringBuilder sb = new StringBuilder("[");
        synchronized (areas) {
            for (int i = 0; i < areas.size(); i++) {
                Area a = areas.get(i);
                if (i > 0) {
                    sb.append(",");
                }
                sb.append("{")
                        .append("\"id\":").append(a.id).append(",")
                        .append("\"name\":\"").append(jsonEscape(a.name)).append("\",")
                        .append("\"building\":\"").append(jsonEscape(a.building)).append("\",")
                        .append("\"status\":\"").append(jsonEscape(a.status)).append("\",")
                        .append("\"cleanScore\":").append(a.cleanScore).append(",")
                        .append("\"lastCheckDate\":\"").append(jsonEscape(a.lastCheckDate)).append("\"")
                        .append("}");
            }
        }
        sb.append("]");
        return sb.toString();
    }

    private static String recordListJson() {
        List<CheckRecord> copy;
        synchronized (records) {
            copy = new ArrayList<>(records);
        }
        copy.sort(Comparator.comparing((CheckRecord r) -> r.date).reversed());

        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < copy.size(); i++) {
            CheckRecord r = copy.get(i);
            if (i > 0) {
                sb.append(",");
            }
            sb.append("{")
                    .append("\"id\":").append(r.id).append(",")
                    .append("\"areaId\":").append(r.areaId).append(",")
                    .append("\"inspector\":\"").append(jsonEscape(r.inspector)).append("\",")
                    .append("\"date\":\"").append(jsonEscape(r.date)).append("\",")
                    .append("\"issue\":\"").append(jsonEscape(r.issue)).append("\",")
                    .append("\"cleanScore\":").append(r.cleanScore).append(",")
                    .append("\"rectified\":").append(r.rectified)
                    .append("}");
        }
        sb.append("]");
        return sb.toString();
    }

    private static Map<String, String> parseForm(InputStream body) throws IOException {
        String raw = new String(body.readAllBytes(), StandardCharsets.UTF_8);
        return parseQuery(raw);
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> result = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return result;
        }
        String[] pairs = rawQuery.split("&");
        for (String pair : pairs) {
            if (pair.isBlank()) {
                continue;
            }
            String[] kv = pair.split("=", 2);
            String key = urlDecode(kv[0]);
            String value = kv.length > 1 ? urlDecode(kv[1]) : "";
            result.put(key, value);
        }
        return result;
    }

    private static String urlDecode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static int parseIntSafe(String input) {
        try {
            return Integer.parseInt(input);
        } catch (Exception ex) {
            return 0;
        }
    }

    private static String jsonEscape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        sendText(exchange, status, json, "application/json; charset=utf-8");
    }

    private static void sendText(HttpExchange exchange, int status, String content, String contentType) throws IOException {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String contentType(String fileName) {
        if (fileName.endsWith(".html")) return "text/html; charset=utf-8";
        if (fileName.endsWith(".css")) return "text/css; charset=utf-8";
        if (fileName.endsWith(".js")) return "application/javascript; charset=utf-8";
        return "application/octet-stream";
    }

    static class Area {
        int id;
        String name;
        String building;
        String status;
        int cleanScore;
        String lastCheckDate;

        Area(int id, String name, String building, String status, int cleanScore, String lastCheckDate) {
            this.id = id;
            this.name = name;
            this.building = building;
            this.status = status;
            this.cleanScore = cleanScore;
            this.lastCheckDate = lastCheckDate;
        }
    }

    static class CheckRecord {
        int id;
        int areaId;
        String inspector;
        String date;
        String issue;
        int cleanScore;
        boolean rectified;

        CheckRecord(int id, int areaId, String inspector, String date, String issue, int cleanScore, boolean rectified) {
            this.id = id;
            this.areaId = areaId;
            this.inspector = inspector;
            this.date = date;
            this.issue = issue;
            this.cleanScore = cleanScore;
            this.rectified = rectified;
        }
    }
}
