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
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

public class CampusHygieneServer {
    private static final int DEFAULT_PORT = 8080;
    private static final Path WEB_ROOT = Path.of("web").toAbsolutePath().normalize();

    private static final List<Area> areas = new ArrayList<>();
    private static final List<CheckRecord> records = new ArrayList<>();
    private static final List<Issue> issues = new ArrayList<>();
    private static final List<ScoreItem> scoreItems = new ArrayList<>();
    private static final List<DeductionDetail> deductionDetails = new ArrayList<>();
    
    private static final AtomicInteger areaIdGen = new AtomicInteger(1000);
    private static final AtomicInteger recordIdGen = new AtomicInteger(5000);
    private static final AtomicInteger issueIdGen = new AtomicInteger(8000);
    private static final AtomicInteger scoreItemIdGen = new AtomicInteger(2000);
    private static final AtomicInteger deductionIdGen = new AtomicInteger(9000);

    public static void main(String[] args) throws IOException {
        int port = resolvePort(args);
        seedData();

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api/areas", new AreasHandler());
        server.createContext("/api/records", new RecordsHandler());
        server.createContext("/api/summary", new SummaryHandler());
        server.createContext("/api/issues", new IssuesHandler());
        server.createContext("/api/score-items", new ScoreItemsHandler());
        server.createContext("/api/deductions", new DeductionsHandler());
        server.createContext("/api/stats", new StatsHandler());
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
        Area a1 = new Area(areaIdGen.incrementAndGet(), "教学楼A一层走廊", "教学楼A", "良好", 92, LocalDate.now().minusDays(1).toString(), "教室", "高一(1)班");
        Area a2 = new Area(areaIdGen.incrementAndGet(), "食堂后厨", "学生食堂", "待整改", 71, LocalDate.now().toString(), "食堂", "");
        Area a3 = new Area(areaIdGen.incrementAndGet(), "宿舍3号楼公共区", "宿舍区", "优秀", 96, LocalDate.now().minusDays(2).toString(), "宿舍", "");
        Area a4 = new Area(areaIdGen.incrementAndGet(), "教学楼B二层教室", "教学楼B", "良好", 88, LocalDate.now().minusDays(3).toString(), "教室", "高一(2)班");
        areas.add(a1);
        areas.add(a2);
        areas.add(a3);
        areas.add(a4);

        records.add(new CheckRecord(
                recordIdGen.incrementAndGet(), a1.id, "王老师", LocalDate.now().minusDays(1).toString(), "地面少量纸屑", 92, true
        ));
        records.add(new CheckRecord(
                recordIdGen.incrementAndGet(), a2.id, "李老师", LocalDate.now().toString(), "排水沟有异味", 71, false
        ));
        records.add(new CheckRecord(
                recordIdGen.incrementAndGet(), a4.id, "张老师", LocalDate.now().minusDays(3).toString(), "黑板槽有灰尘", 88, true
        ));

        issues.add(new Issue(
                issueIdGen.incrementAndGet(), a2.id, "排水沟异味严重，需要清理", "李老师", "张后勤",
                LocalDate.now().plusDays(3).toString(), "待整改", LocalDate.now().toString(), null, null, null
        ));

        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "教室", "地面卫生", 25, 0.25));
        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "教室", "桌面整洁", 25, 0.25));
        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "教室", "黑板清洁", 20, 0.20));
        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "教室", "门窗卫生", 15, 0.15));
        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "教室", "走廊卫生", 15, 0.15));

        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "宿舍", "床铺整洁", 30, 0.30));
        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "宿舍", "地面卫生", 25, 0.25));
        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "宿舍", "物品摆放", 25, 0.25));
        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "宿舍", "卫生间", 20, 0.20));

        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "食堂", "食品卫生", 35, 0.35));
        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "食堂", "厨房清洁", 30, 0.30));
        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "食堂", "餐厅卫生", 20, 0.20));
        scoreItems.add(new ScoreItem(scoreItemIdGen.incrementAndGet(), "食堂", "餐具消毒", 15, 0.15));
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
                String areaType = form.getOrDefault("areaType", "教室").trim();
                String className = form.getOrDefault("className", "").trim();
                int score = parseIntSafe(form.getOrDefault("score", "0"));

                if (name.isEmpty() || building.isEmpty()) {
                    sendJson(exchange, 400, "{\"message\":\"name/building 不能为空\"}");
                    return;
                }

                synchronized (areas) {
                    Area area = new Area(areaIdGen.incrementAndGet(), name, building, status, score, LocalDate.now().toString(), areaType, className);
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
                synchronized (issues) {
                    issues.removeIf(i -> i.areaId == id);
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
                Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
                String areaIdStr = query.getOrDefault("areaId", "");
                if (!areaIdStr.isEmpty()) {
                    int areaId = parseIntSafe(areaIdStr);
                    sendJson(exchange, 200, recordListJsonByArea(areaId));
                    return;
                }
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

                int newRecordId;
                synchronized (records) {
                    newRecordId = recordIdGen.incrementAndGet();
                    records.add(new CheckRecord(
                            newRecordId,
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

                if (!issue.isEmpty() && !rectified) {
                    synchronized (issues) {
                        issues.add(new Issue(
                                issueIdGen.incrementAndGet(),
                                areaId,
                                issue,
                                inspector,
                                "",
                                LocalDate.now().plusDays(7).toString(),
                                "待指派",
                                LocalDate.now().toString(),
                                null,
                                null,
                                null
                        ));
                    }
                }

                sendJson(exchange, 201, "{\"message\":\"新增检查记录成功\",\"recordId\":" + newRecordId + "}");
                return;
            }

            sendJson(exchange, 405, "{\"message\":\"方法不支持\"}");
        }
    }

    static class IssuesHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            
            if ("GET".equalsIgnoreCase(method)) {
                Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
                String idStr = query.getOrDefault("id", "");
                if (!idStr.isEmpty()) {
                    int id = parseIntSafe(idStr);
                    synchronized (issues) {
                        for (Issue issue : issues) {
                            if (issue.id == id) {
                                sendJson(exchange, 200, issueToJson(issue));
                                return;
                            }
                        }
                    }
                    sendJson(exchange, 404, "{\"message\":\"问题不存在\"}");
                    return;
                }
                sendJson(exchange, 200, issueListJson());
                return;
            }

            if ("POST".equalsIgnoreCase(method)) {
                if (path.equals("/api/issues")) {
                    Map<String, String> form = parseForm(exchange.getRequestBody());
                    int areaId = parseIntSafe(form.getOrDefault("areaId", "0"));
                    String description = form.getOrDefault("description", "").trim();
                    String creator = form.getOrDefault("creator", "").trim();
                    String responsible = form.getOrDefault("responsible", "").trim();
                    String deadline = form.getOrDefault("deadline", "").trim();

                    if (areaId == 0 || description.isEmpty() || creator.isEmpty()) {
                        sendJson(exchange, 400, "{\"message\":\"areaId/description/creator 不能为空\"}");
                        return;
                    }

                    String status = responsible.isEmpty() ? "待指派" : "待整改";
                    synchronized (issues) {
                        issues.add(new Issue(
                                issueIdGen.incrementAndGet(),
                                areaId,
                                description,
                                creator,
                                responsible,
                                deadline.isEmpty() ? LocalDate.now().plusDays(7).toString() : deadline,
                                status,
                                LocalDate.now().toString(),
                                null,
                                null,
                                null
                        ));
                    }
                    sendJson(exchange, 201, "{\"message\":\"创建问题成功\"}");
                    return;
                }

                if (path.startsWith("/api/issues/assign")) {
                    Map<String, String> form = parseForm(exchange.getRequestBody());
                    int id = parseIntSafe(form.getOrDefault("id", "0"));
                    String responsible = form.getOrDefault("responsible", "").trim();
                    String deadline = form.getOrDefault("deadline", "").trim();

                    if (id == 0 || responsible.isEmpty()) {
                        sendJson(exchange, 400, "{\"message\":\"id/responsible 不能为空\"}");
                        return;
                    }

                    synchronized (issues) {
                        for (Issue issue : issues) {
                            if (issue.id == id) {
                                issue.responsible = responsible;
                                if (!deadline.isEmpty()) {
                                    issue.deadline = deadline;
                                }
                                issue.status = "待整改";
                                sendJson(exchange, 200, "{\"message\":\"指派成功\"}");
                                return;
                            }
                        }
                    }
                    sendJson(exchange, 404, "{\"message\":\"问题不存在\"}");
                    return;
                }

                if (path.startsWith("/api/issues/update-images")) {
                    Map<String, String> form = parseForm(exchange.getRequestBody());
                    int id = parseIntSafe(form.getOrDefault("id", "0"));
                    String beforeImages = form.getOrDefault("beforeImages", "").trim();
                    String afterImages = form.getOrDefault("afterImages", "").trim();

                    if (id == 0) {
                        sendJson(exchange, 400, "{\"message\":\"id 不能为空\"}");
                        return;
                    }

                    synchronized (issues) {
                        for (Issue issue : issues) {
                            if (issue.id == id) {
                                if (!beforeImages.isEmpty()) {
                                    issue.beforeImages = beforeImages;
                                }
                                if (!afterImages.isEmpty()) {
                                    issue.afterImages = afterImages;
                                    issue.status = "待验收";
                                }
                                sendJson(exchange, 200, "{\"message\":\"图片更新成功\"}");
                                return;
                            }
                        }
                    }
                    sendJson(exchange, 404, "{\"message\":\"问题不存在\"}");
                    return;
                }

                if (path.startsWith("/api/issues/accept")) {
                    Map<String, String> form = parseForm(exchange.getRequestBody());
                    int id = parseIntSafe(form.getOrDefault("id", "0"));
                    boolean passed = "true".equalsIgnoreCase(form.getOrDefault("passed", "true"));
                    String comment = form.getOrDefault("comment", "").trim();

                    if (id == 0) {
                        sendJson(exchange, 400, "{\"message\":\"id 不能为空\"}");
                        return;
                    }

                    synchronized (issues) {
                        for (Issue issue : issues) {
                            if (issue.id == id) {
                                issue.status = passed ? "已通过" : "整改中";
                                issue.acceptedAt = LocalDate.now().toString();
                                if (!comment.isEmpty()) {
                                    issue.acceptComment = comment;
                                }
                                if (passed) {
                                    synchronized (areas) {
                                        for (Area area : areas) {
                                            if (area.id == issue.areaId) {
                                                area.status = "良好";
                                                break;
                                            }
                                        }
                                    }
                                }
                                sendJson(exchange, 200, "{\"message\":\"验收完成\"}");
                                return;
                            }
                        }
                    }
                    sendJson(exchange, 404, "{\"message\":\"问题不存在\"}");
                    return;
                }

                sendJson(exchange, 404, "{\"message\":\"路径不存在\"}");
                return;
            }

            if ("DELETE".equalsIgnoreCase(method)) {
                Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
                int id = parseIntSafe(query.getOrDefault("id", "0"));
                synchronized (issues) {
                    issues.removeIf(i -> i.id == id);
                }
                sendJson(exchange, 200, "{\"message\":\"删除成功\"}");
                return;
            }

            sendJson(exchange, 405, "{\"message\":\"方法不支持\"}");
        }
    }

    static class ScoreItemsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            
            if ("GET".equalsIgnoreCase(method)) {
                Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
                String areaType = query.getOrDefault("areaType", "");
                if (!areaType.isEmpty()) {
                    sendJson(exchange, 200, scoreItemsJsonByType(areaType));
                    return;
                }
                sendJson(exchange, 200, scoreItemsJson());
                return;
            }

            if ("POST".equalsIgnoreCase(method)) {
                Map<String, String> form = parseForm(exchange.getRequestBody());
                String areaType = form.getOrDefault("areaType", "教室").trim();
                String name = form.getOrDefault("name", "").trim();
                int maxScore = parseIntSafe(form.getOrDefault("maxScore", "0"));
                double weight = parseDoubleSafe(form.getOrDefault("weight", "0"));

                if (name.isEmpty() || maxScore <= 0) {
                    sendJson(exchange, 400, "{\"message\":\"name/maxScore 不能为空或无效\"}");
                    return;
                }

                synchronized (scoreItems) {
                    scoreItems.add(new ScoreItem(
                            scoreItemIdGen.incrementAndGet(),
                            areaType,
                            name,
                            maxScore,
                            weight
                    ));
                }
                sendJson(exchange, 201, "{\"message\":\"新增评分项成功\"}");
                return;
            }

            if ("DELETE".equalsIgnoreCase(method)) {
                Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
                int id = parseIntSafe(query.getOrDefault("id", "0"));
                synchronized (scoreItems) {
                    scoreItems.removeIf(s -> s.id == id);
                }
                sendJson(exchange, 200, "{\"message\":\"删除成功\"}");
                return;
            }

            sendJson(exchange, 405, "{\"message\":\"方法不支持\"}");
        }
    }

    static class DeductionsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            
            if ("GET".equalsIgnoreCase(method)) {
                Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
                String recordIdStr = query.getOrDefault("recordId", "");
                if (!recordIdStr.isEmpty()) {
                    int recordId = parseIntSafe(recordIdStr);
                    sendJson(exchange, 200, deductionsJsonByRecord(recordId));
                    return;
                }
                sendJson(exchange, 200, deductionsJson());
                return;
            }

            if ("POST".equalsIgnoreCase(method)) {
                Map<String, String> form = parseForm(exchange.getRequestBody());
                int recordId = parseIntSafe(form.getOrDefault("recordId", "0"));
                int scoreItemId = parseIntSafe(form.getOrDefault("scoreItemId", "0"));
                int deductedScore = parseIntSafe(form.getOrDefault("deductedScore", "0"));
                String reason = form.getOrDefault("reason", "").trim();

                if (recordId == 0 || scoreItemId == 0) {
                    sendJson(exchange, 400, "{\"message\":\"recordId/scoreItemId 不能为空\"}");
                    return;
                }

                synchronized (deductionDetails) {
                    deductionDetails.add(new DeductionDetail(
                            deductionIdGen.incrementAndGet(),
                            recordId,
                            scoreItemId,
                            deductedScore,
                            reason
                    ));
                }
                sendJson(exchange, 201, "{\"message\":\"新增扣分明细成功\"}");
                return;
            }

            if ("DELETE".equalsIgnoreCase(method)) {
                Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
                int id = parseIntSafe(query.getOrDefault("id", "0"));
                synchronized (deductionDetails) {
                    deductionDetails.removeIf(d -> d.id == id);
                }
                sendJson(exchange, 200, "{\"message\":\"删除成功\"}");
                return;
            }

            sendJson(exchange, 405, "{\"message\":\"方法不支持\"}");
        }
    }

    static class StatsHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            if (!"GET".equalsIgnoreCase(method)) {
                sendJson(exchange, 405, "{\"message\":\"方法不支持\"}");
                return;
            }

            String path = exchange.getRequestURI().getPath();
            Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());

            if (path.equals("/api/stats/by-building")) {
                sendJson(exchange, 200, statsByBuilding());
                return;
            }

            if (path.equals("/api/stats/by-date")) {
                String startDate = query.getOrDefault("startDate", LocalDate.now().minusDays(30).toString());
                String endDate = query.getOrDefault("endDate", LocalDate.now().toString());
                sendJson(exchange, 200, statsByDate(startDate, endDate));
                return;
            }

            if (path.equals("/api/stats/by-class")) {
                sendJson(exchange, 200, statsByClass());
                return;
            }

            if (path.equals("/api/stats/issue-summary")) {
                sendJson(exchange, 200, issueSummary());
                return;
            }

            sendJson(exchange, 404, "{\"message\":\"路径不存在\"}");
        }
    }

    static class SummaryHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            int totalAreas;
            int totalRecords;
            int highScore;
            int pendingRectify;
            int pendingIssues;
            synchronized (areas) {
                totalAreas = areas.size();
                highScore = (int) areas.stream().filter(a -> a.cleanScore >= 90).count();
                pendingRectify = (int) areas.stream().filter(a -> "待整改".equals(a.status)).count();
            }
            synchronized (records) {
                totalRecords = records.size();
            }
            synchronized (issues) {
                pendingIssues = (int) issues.stream().filter(i -> !"已通过".equals(i.status)).count();
            }
            String json = "{"
                    + "\"totalAreas\":" + totalAreas + ","
                    + "\"totalRecords\":" + totalRecords + ","
                    + "\"highScore\":" + highScore + ","
                    + "\"pendingRectify\":" + pendingRectify + ","
                    + "\"pendingIssues\":" + pendingIssues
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
                sb.append(areaToJson(a));
            }
        }
        sb.append("]");
        return sb.toString();
    }

    private static String areaToJson(Area a) {
        return "{"
                + "\"id\":" + a.id + ","
                + "\"name\":\"" + jsonEscape(a.name) + "\","
                + "\"building\":\"" + jsonEscape(a.building) + "\","
                + "\"status\":\"" + jsonEscape(a.status) + "\","
                + "\"cleanScore\":" + a.cleanScore + ","
                + "\"lastCheckDate\":\"" + jsonEscape(a.lastCheckDate) + "\","
                + "\"areaType\":\"" + jsonEscape(a.areaType) + "\","
                + "\"className\":\"" + jsonEscape(a.className) + "\""
                + "}";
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
            sb.append(recordToJson(r));
        }
        sb.append("]");
        return sb.toString();
    }

    private static String recordListJsonByArea(int areaId) {
        List<CheckRecord> copy;
        synchronized (records) {
            copy = records.stream()
                    .filter(r -> r.areaId == areaId)
                    .sorted(Comparator.comparing((CheckRecord r) -> r.date).reversed())
                    .collect(Collectors.toList());
        }

        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < copy.size(); i++) {
            CheckRecord r = copy.get(i);
            if (i > 0) {
                sb.append(",");
            }
            sb.append(recordToJson(r));
        }
        sb.append("]");
        return sb.toString();
    }

    private static String recordToJson(CheckRecord r) {
        return "{"
                + "\"id\":" + r.id + ","
                + "\"areaId\":" + r.areaId + ","
                + "\"inspector\":\"" + jsonEscape(r.inspector) + "\","
                + "\"date\":\"" + jsonEscape(r.date) + "\","
                + "\"issue\":\"" + jsonEscape(r.issue) + "\","
                + "\"cleanScore\":" + r.cleanScore + ","
                + "\"rectified\":" + r.rectified
                + "}";
    }

    private static String issueListJson() {
        List<Issue> copy;
        synchronized (issues) {
            copy = new ArrayList<>(issues);
        }
        copy.sort(Comparator.comparing((Issue i) -> i.createdAt).reversed());

        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < copy.size(); i++) {
            Issue issue = copy.get(i);
            if (i > 0) {
                sb.append(",");
            }
            sb.append(issueToJson(issue));
        }
        sb.append("]");
        return sb.toString();
    }

    private static String issueToJson(Issue i) {
        return "{"
                + "\"id\":" + i.id + ","
                + "\"areaId\":" + i.areaId + ","
                + "\"description\":\"" + jsonEscape(i.description) + "\","
                + "\"creator\":\"" + jsonEscape(i.creator) + "\","
                + "\"responsible\":\"" + jsonEscape(i.responsible) + "\","
                + "\"deadline\":\"" + jsonEscape(i.deadline) + "\","
                + "\"status\":\"" + jsonEscape(i.status) + "\","
                + "\"createdAt\":\"" + jsonEscape(i.createdAt) + "\","
                + "\"beforeImages\":\"" + jsonEscape(i.beforeImages) + "\","
                + "\"afterImages\":\"" + jsonEscape(i.afterImages) + "\","
                + "\"acceptedAt\":\"" + jsonEscape(i.acceptedAt) + "\","
                + "\"acceptComment\":\"" + jsonEscape(i.acceptComment) + "\""
                + "}";
    }

    private static String scoreItemsJson() {
        StringBuilder sb = new StringBuilder("[");
        synchronized (scoreItems) {
            for (int i = 0; i < scoreItems.size(); i++) {
                ScoreItem s = scoreItems.get(i);
                if (i > 0) {
                    sb.append(",");
                }
                sb.append(scoreItemToJson(s));
            }
        }
        sb.append("]");
        return sb.toString();
    }

    private static String scoreItemsJsonByType(String areaType) {
        StringBuilder sb = new StringBuilder("[");
        synchronized (scoreItems) {
            boolean first = true;
            for (ScoreItem s : scoreItems) {
                if (s.areaType.equals(areaType)) {
                    if (!first) {
                        sb.append(",");
                    }
                    sb.append(scoreItemToJson(s));
                    first = false;
                }
            }
        }
        sb.append("]");
        return sb.toString();
    }

    private static String scoreItemToJson(ScoreItem s) {
        return "{"
                + "\"id\":" + s.id + ","
                + "\"areaType\":\"" + jsonEscape(s.areaType) + "\","
                + "\"name\":\"" + jsonEscape(s.name) + "\","
                + "\"maxScore\":" + s.maxScore + ","
                + "\"weight\":" + s.weight
                + "}";
    }

    private static String deductionsJson() {
        StringBuilder sb = new StringBuilder("[");
        synchronized (deductionDetails) {
            for (int i = 0; i < deductionDetails.size(); i++) {
                DeductionDetail d = deductionDetails.get(i);
                if (i > 0) {
                    sb.append(",");
                }
                sb.append(deductionToJson(d));
            }
        }
        sb.append("]");
        return sb.toString();
    }

    private static String deductionsJsonByRecord(int recordId) {
        StringBuilder sb = new StringBuilder("[");
        synchronized (deductionDetails) {
            boolean first = true;
            for (DeductionDetail d : deductionDetails) {
                if (d.recordId == recordId) {
                    if (!first) {
                        sb.append(",");
                    }
                    sb.append(deductionToJson(d));
                    first = false;
                }
            }
        }
        sb.append("]");
        return sb.toString();
    }

    private static String deductionToJson(DeductionDetail d) {
        return "{"
                + "\"id\":" + d.id + ","
                + "\"recordId\":" + d.recordId + ","
                + "\"scoreItemId\":" + d.scoreItemId + ","
                + "\"deductedScore\":" + d.deductedScore + ","
                + "\"reason\":\"" + jsonEscape(d.reason) + "\""
                + "}";
    }

    private static String statsByBuilding() {
        Map<String, BuildingStats> statsMap = new HashMap<>();
        synchronized (areas) {
            for (Area a : areas) {
                BuildingStats bs = statsMap.computeIfAbsent(a.building, k -> new BuildingStats(k));
                bs.totalAreas++;
                bs.totalScore += a.cleanScore;
                if (a.cleanScore >= 90) bs.highScoreCount++;
                if ("待整改".equals(a.status)) bs.pendingCount++;
            }
        }

        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (BuildingStats bs : statsMap.values()) {
            if (!first) sb.append(",");
            sb.append("{")
              .append("\"building\":\"").append(jsonEscape(bs.building)).append("\",")
              .append("\"totalAreas\":").append(bs.totalAreas).append(",")
              .append("\"avgScore\":").append(bs.totalAreas > 0 ? String.format("%.1f", bs.totalScore * 1.0 / bs.totalAreas) : "0").append(",")
              .append("\"highScoreCount\":").append(bs.highScoreCount).append(",")
              .append("\"pendingCount\":").append(bs.pendingCount)
              .append("}");
            first = false;
        }
        sb.append("]");
        return sb.toString();
    }

    private static String statsByDate(String startDate, String endDate) {
        Map<String, DateStats> statsMap = new HashMap<>();
        synchronized (records) {
            for (CheckRecord r : records) {
                if (r.date.compareTo(startDate) >= 0 && r.date.compareTo(endDate) <= 0) {
                    DateStats ds = statsMap.computeIfAbsent(r.date, k -> new DateStats(k));
                    ds.totalRecords++;
                    ds.totalScore += r.cleanScore;
                }
            }
        }

        List<DateStats> sorted = statsMap.values().stream()
                .sorted(Comparator.comparing(d -> d.date))
                .collect(Collectors.toList());

        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < sorted.size(); i++) {
            DateStats ds = sorted.get(i);
            if (i > 0) sb.append(",");
            sb.append("{")
              .append("\"date\":\"").append(jsonEscape(ds.date)).append("\",")
              .append("\"totalRecords\":").append(ds.totalRecords).append(",")
              .append("\"avgScore\":").append(ds.totalRecords > 0 ? String.format("%.1f", ds.totalScore * 1.0 / ds.totalRecords) : "0")
              .append("}");
        }
        sb.append("]");
        return sb.toString();
    }

    private static String statsByClass() {
        Map<String, ClassStats> statsMap = new HashMap<>();
        synchronized (areas) {
            for (Area a : areas) {
                if (a.className != null && !a.className.isEmpty()) {
                    ClassStats cs = statsMap.computeIfAbsent(a.className, k -> new ClassStats(k));
                    cs.totalAreas++;
                    cs.totalScore += a.cleanScore;
                    if (a.cleanScore >= 90) cs.highScoreCount++;
                }
            }
        }

        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (ClassStats cs : statsMap.values()) {
            if (!first) sb.append(",");
            sb.append("{")
              .append("\"className\":\"").append(jsonEscape(cs.className)).append("\",")
              .append("\"totalAreas\":").append(cs.totalAreas).append(",")
              .append("\"avgScore\":").append(cs.totalAreas > 0 ? String.format("%.1f", cs.totalScore * 1.0 / cs.totalAreas) : "0").append(",")
              .append("\"highScoreCount\":").append(cs.highScoreCount)
              .append("}");
            first = false;
        }
        sb.append("]");
        return sb.toString();
    }

    private static String issueSummary() {
        int total = 0, pendingAssign = 0, pendingRectify = 0, pendingAccept = 0, passed = 0, inProgress = 0;
        synchronized (issues) {
            total = issues.size();
            for (Issue i : issues) {
                switch (i.status) {
                    case "待指派": pendingAssign++; break;
                    case "待整改": pendingRectify++; break;
                    case "待验收": pendingAccept++; break;
                    case "已通过": passed++; break;
                    case "整改中": inProgress++; break;
                }
            }
        }
        return "{"
                + "\"total\":" + total + ","
                + "\"pendingAssign\":" + pendingAssign + ","
                + "\"pendingRectify\":" + pendingRectify + ","
                + "\"pendingAccept\":" + pendingAccept + ","
                + "\"inProgress\":" + inProgress + ","
                + "\"passed\":" + passed
                + "}";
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

    private static double parseDoubleSafe(String input) {
        try {
            return Double.parseDouble(input);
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
        String areaType;
        String className;

        Area(int id, String name, String building, String status, int cleanScore, String lastCheckDate, String areaType, String className) {
            this.id = id;
            this.name = name;
            this.building = building;
            this.status = status;
            this.cleanScore = cleanScore;
            this.lastCheckDate = lastCheckDate;
            this.areaType = areaType;
            this.className = className;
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

    static class Issue {
        int id;
        int areaId;
        String description;
        String creator;
        String responsible;
        String deadline;
        String status;
        String createdAt;
        String beforeImages;
        String afterImages;
        String acceptedAt;
        String acceptComment;

        Issue(int id, int areaId, String description, String creator, String responsible, String deadline, String status, String createdAt, String beforeImages, String afterImages, String acceptedAt) {
            this.id = id;
            this.areaId = areaId;
            this.description = description;
            this.creator = creator;
            this.responsible = responsible;
            this.deadline = deadline;
            this.status = status;
            this.createdAt = createdAt;
            this.beforeImages = beforeImages;
            this.afterImages = afterImages;
            this.acceptedAt = acceptedAt;
        }
    }

    static class ScoreItem {
        int id;
        String areaType;
        String name;
        int maxScore;
        double weight;

        ScoreItem(int id, String areaType, String name, int maxScore, double weight) {
            this.id = id;
            this.areaType = areaType;
            this.name = name;
            this.maxScore = maxScore;
            this.weight = weight;
        }
    }

    static class DeductionDetail {
        int id;
        int recordId;
        int scoreItemId;
        int deductedScore;
        String reason;

        DeductionDetail(int id, int recordId, int scoreItemId, int deductedScore, String reason) {
            this.id = id;
            this.recordId = recordId;
            this.scoreItemId = scoreItemId;
            this.deductedScore = deductedScore;
            this.reason = reason;
        }
    }

    static class BuildingStats {
        String building;
        int totalAreas = 0;
        int totalScore = 0;
        int highScoreCount = 0;
        int pendingCount = 0;
        BuildingStats(String building) { this.building = building; }
    }

    static class DateStats {
        String date;
        int totalRecords = 0;
        int totalScore = 0;
        DateStats(String date) { this.date = date; }
    }

    static class ClassStats {
        String className;
        int totalAreas = 0;
        int totalScore = 0;
        int highScoreCount = 0;
        ClassStats(String className) { this.className = className; }
    }
}
