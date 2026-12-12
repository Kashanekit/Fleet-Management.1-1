package fleet;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;

public final class FleetApp {
    private final FleetService service;
    FleetApp(FleetService service) { this.service=service; }
    public static void main(String[] args) throws Exception {
        Path path=Path.of("config.properties");
        if (Files.notExists(path)) Files.copy(Path.of("config.properties.example"),path);
        Properties config=new Properties();
        try (var in=Files.newInputStream(path)) { config.load(in); }
        if (!config.getProperty("db.url", "").startsWith("jdbc:h2:file:"))
            throw new IllegalArgumentException("Требуется файловая БД H2 (jdbc:h2:file:...).");
        Database db=new Database(config);
        // Не запускаем HTTP-сервер, пока база не готова.
        db.initialize();
        System.getLogger("fleet").log(System.Logger.Level.INFO,"H2: таблицы готовы.");
        if (args.length==1 && args[0].equals("--init")) return;
        if (args.length==1 && args[0].equals("--demo")) {
            db.demo(); return;
        }
        if (args.length!=0) throw new IllegalArgumentException("Допустимые параметры: --init, --demo");
        var app=new FleetApp(new FleetService(new FleetDao(db)));
        int port=Integer.parseInt(config.getProperty("port","8080"));
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",port),0);
        server.createContext("/",app::handle);
        server.start();
        System.getLogger("fleet").log(System.Logger.Level.INFO,"http://127.0.0.1:"+port);
    }
    private void handle(HttpExchange ex) throws IOException {
        try {
            String path=ex.getRequestURI().getPath(), method=ex.getRequestMethod();
            if (method.equals("GET") && path.equals("/")) resource(ex,"index.html","text/html");
            else if (method.equals("GET") && path.equals("/style.css")) resource(ex,"style.css","text/css");
            else if (method.equals("GET") && path.equals("/app.js")) resource(ex,"app.js","text/javascript");
            else if (method.equals("GET") && path.equals("/api/summary")) send(ex,200,"text/html",summary());
            else if (path.startsWith("/api/")) {
                String[] parts=path.split("/");
                if (parts.length<3 || parts.length>4) throw new EntityNotFoundException("Страница не найдена.");
                Section section=Section.parse(parts[2]);
                if (method.equals("GET") && parts.length==3) {
                    send(ex,200,"text/html",rows(section,params(ex.getRequestURI().getRawQuery())));
                } else if (method.equals("GET") && parts.length==4 && parts[3].equals("options") && (section==Section.CARS || section==Section.DRIVERS)) {
                    send(ex,200,"text/html",options(section));
                } else if (method.equals("POST") && parts.length==4 && (parts[3].equals("save") || parts[3].equals("delete"))) {
                    String origin=ex.getRequestHeaders().getFirst("Origin");
                    if (origin!=null && !origin.equals("http://127.0.0.1:"+ex.getLocalAddress().getPort())) {
                        send(ex,403,"text/plain","Запрос запрещён. Используйте адрес 127.0.0.1."); return;
                    }
                    String type=ex.getRequestHeaders().getFirst("Content-Type");
                    if (type==null || !type.startsWith("application/x-www-form-urlencoded")) throw new ValidationException("Неверный формат формы.");
                    byte[] body=ex.getRequestBody().readNBytes(8193);
                    if (body.length>8192) throw new ValidationException("Слишком большой запрос.");
                    var p=params(new String(body,StandardCharsets.UTF_8));
                    if (parts[3].equals("save")) service.save(section,p); else service.delete(section,p);
                    send(ex,200,"text/plain","Изменения сохранены.");
                } else send(ex,405,"text/plain","Метод не поддерживается.");
            } else throw new EntityNotFoundException("Страница не найдена.");
        } catch (ValidationException | IllegalArgumentException e) {
            send(ex,400,"text/plain",e instanceof ValidationException ? e.getMessage() : "Некорректные параметры.");
        } catch (EntityNotFoundException e) { send(ex,404,"text/plain",e.getMessage()); }
        catch (DataAccessException e) {
            System.getLogger("fleet").log(System.Logger.Level.WARNING,e.getMessage(),e);
            send(ex,409,"text/plain",e.getMessage());
        } catch (RuntimeException e) {
            System.getLogger("fleet").log(System.Logger.Level.ERROR,"Ошибка обработки запроса",e);
            send(ex,500,"text/plain","Внутренняя ошибка приложения.");
        } finally { ex.close(); }
    }
    private String rows(Section section,Map<String,String> p) {
        StringBuilder html=new StringBuilder();
        for (Row row:service.find(section,p)) {
            html.append("<tr><td>").append(row.id()).append("</td>");
            for (int i=0;i<row.values().size();i++) {
                Object value=row.values().get(i);
                String raw=value==null ? "" : value.toString();
                boolean relation=(section==Section.CARS && i==6) || ((section==Section.FINES || section==Section.FUEL) && i==0);
                String display=relation ? (row.related()==null ? "Не назначен" : row.related()+" (#"+raw+")") : raw;
                html.append("<td data-value=\"").append(h(raw)).append("\">").append(h(display)).append("</td>");
            }
            if (section==Section.CARS) {
                ServiceStatus status=ServiceStatus.of((LocalDate)row.values().get(5));
                html.append("<td><span class=\"status ").append(status.name().toLowerCase(Locale.ROOT)).append("\">").append(status.label).append("</span></td>");
            }
            html.append("<td class='actions'><button data-edit>Изменить</button> <button data-delete>Удалить</button></td></tr>");
        }
        return html.isEmpty() ? "<tr><td colspan='10'>Нет записей</td></tr>" : html.toString();
    }
    private String options(Section section) {
        StringBuilder html=new StringBuilder();
        for (Row row:service.find(section,Map.of())) {
            Object label=section==Section.DRIVERS ? row.values().getFirst() : row.values().get(1)+" — "+row.values().getFirst();
            html.append("<option value=\"").append(row.id()).append("\">").append(h(label.toString())).append("</option>");
        }
        return html.toString();
    }
    private String summary() {
        var values=service.summary().values();
        String[] labels={"Водители","Автомобили","ТО просрочено","ТО в ближайшие 30 дней","Штрафы, BYN","Топливо, BYN"};
        StringBuilder html=new StringBuilder();
        for (int i=0;i<labels.length;i++) html.append("<article><small>").append(labels[i]).append("</small><strong>").append(h(values.get(i).toString())).append("</strong></article>");
        return html.toString();
    }
    private static Map<String,String> params(String source) {
        Map<String,String> result=new HashMap<>();
        if (source==null || source.isEmpty()) return result;
        for (String pair:source.split("&")) {
            String[] parts=pair.split("=",2);
            result.put(URLDecoder.decode(parts[0],StandardCharsets.UTF_8),parts.length==2 ? URLDecoder.decode(parts[1],StandardCharsets.UTF_8) : "");
        }
        return result;
    }
    private static String h(String s) { return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;"); }
    private static void resource(HttpExchange ex,String name,String type) throws IOException {
        try (var in=FleetApp.class.getResourceAsStream("/static/"+name)) {
            if (in==null) throw new EntityNotFoundException("Файл не найден.");
            send(ex,200,type,new String(in.readAllBytes(),StandardCharsets.UTF_8));
        }
    }
    private static void send(HttpExchange ex,int status,String type,String text) throws IOException {
        byte[] bytes=text.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type",type+"; charset=UTF-8");
        ex.getResponseHeaders().set("Cache-Control","no-store");
        ex.getResponseHeaders().set("X-Content-Type-Options","nosniff");
        ex.sendResponseHeaders(status,bytes.length);
        try (var out=ex.getResponseBody()) { out.write(bytes); }
    }
}
