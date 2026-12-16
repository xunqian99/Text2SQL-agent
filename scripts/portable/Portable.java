import java.awt.Desktop;
import java.io.*;
import java.net.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.sql.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import org.postgresql.PGConnection;

/** Windows single-user distribution. All runtime state is local to the extracted copy. */
public final class Portable {
    private static final Path STATE = Path.of("state");
    private static final Path DB = STATE.resolve("pgdata");
    private static final Path STOP = STATE.resolve("stop");
    private static final Path READY = STATE.resolve("initialized");
    private static final Path URL_FILE = STATE.resolve("address.txt");
    private static final String PG = "runtime/postgres/bin/";
    private static final String LOCAL = "127.0.0.1";
    private static final Path LOG = STATE.resolve("setup.log");
    private static final String ADMIN = "demo_owner";
    private static final String READER = "text2sql_ro";
    private Process application;
    private int dbPort;
    private boolean startedPg;

    public static void main(String[] args) throws Exception {
        boolean stop = List.of(args).contains("--stop");
        boolean browse = !List.of(args).contains("--no-browser");
        Files.createDirectories(STATE);
        try (var channel = FileChannel.open(STATE.resolve("instance.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.tryLock()) {
            if (lock == null) {
                if (stop) {
                    Files.writeString(STOP, "stop");
                    System.out.println("已请求停止。首次导入期间请等待当前步骤结束。");
                } else if (Files.exists(URL_FILE)) {
                    open(Files.readString(URL_FILE), browse);
                } else {
                    System.out.println("系统正在启动，请稍候。");
                }
                return;
            }
            if (stop) {
                System.out.println("当前目录没有运行中的工作台。");
                return;
            }
            var app = new Portable();
            Files.deleteIfExists(STOP);
            Files.deleteIfExists(URL_FILE);
            Runtime.getRuntime().addShutdownHook(new Thread(app::shutdown));
            try {
                app.run(browse);
            } catch (Exception e) {
                try (var out = new PrintStream(Files.newOutputStream(LOG, StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND), true, StandardCharsets.UTF_8)) {
                    e.printStackTrace(out);
                }
                System.err.println("启动失败。请检查 state 目录的 setup.log、postgres.log 和 app.log。");
                throw e;
            } finally {
                app.shutdown();
            }
        }
    }

    private static void open(String address, boolean browse) {
        if (!address.matches("http://127[.]0[.]0[.]1:[0-9]{1,5}/")) return;
        System.out.println("工作台已就绪  " + address);
        if (browse) {
            try { Desktop.getDesktop().browse(URI.create(address)); }
            catch (Exception e) { System.out.println("请手动打开以上地址。"); }
        }
    }

    private static int port(int preferred) throws IOException {
        for (int candidate : new int[]{preferred, 0}) {
            try (var socket = new ServerSocket(candidate, 1, InetAddress.getByName(LOCAL))) {
                return socket.getLocalPort();
            } catch (BindException ignored) { }
        }
        throw new IOException("无法分配本地端口");
    }

    private static String secret(String file) throws IOException {
        Path key = STATE.resolve(file);
        if (!Files.exists(key)) {
            byte[] bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            Files.writeString(key, HexFormat.of().formatHex(bytes), StandardOpenOption.CREATE_NEW);
        }
        String value = Files.readString(key).strip();
        if (!value.matches("[a-f0-9]{64}")) throw new IOException("演示库凭据损坏");
        return value;
    }

    private static int pg(String... command) throws Exception {
        command[0] = Path.of(PG, command[0] + ".exe").toAbsolutePath().toString();
        var builder = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(LOG.toFile()));
        builder.environment().keySet().removeIf(k -> k.startsWith("PG") || k.startsWith("AGENT_"));
        builder.environment().put("PATH", Path.of("runtime/java/bin").toAbsolutePath()
                + ";" + System.getenv("PATH"));
        return builder.start().waitFor();
    }

    private String jdbc(String name) {
        return "jdbc:postgresql://" + LOCAL + ":" + dbPort + "/" + name + "?connectTimeout=5";
    }

    // initdb embeds a path in its bootstrap SQL. Windows legacy file encodings and
    // a UTF-8 cluster disagree on Chinese directory names. Only the bootstrap
    // templates need an ASCII path, and only during initialization.
    private static int initialize(Path next) throws Exception {
        Path share = Path.of("runtime/postgres/share").toAbsolutePath();
        var ascii = StandardCharsets.US_ASCII.newEncoder();
        Path templates = share;
        var staged = new ArrayList<Path>();
        try {
            if (!ascii.canEncode(share.toString())) {
                Path temp = Path.of(System.getProperty("java.io.tmpdir"));
                if (!ascii.canEncode(temp.toString())) temp = Path.of(System.getenv("SystemRoot"), "Temp");
                templates = Files.createTempDirectory(temp, "text2sql-pg-");
                try (var entries = Files.list(share)) {
                    for (Path file : entries.filter(Files::isRegularFile).toList()) {
                        staged.add(Files.copy(file, templates.resolve(file.getFileName())));
                    }
                }
            }
            return pg("initdb", "-D", next.toString(), "-U", ADMIN, "--pwfile=state/setup.key",
                    "-L", templates.toString(), "-A", "scram-sha-256", "--locale=C", "-E", "UTF8");
        } finally {
            for (Path file : staged) Files.deleteIfExists(file);
            if (!templates.equals(share)) Files.deleteIfExists(templates);
        }
    }

    private void startDatabase() throws Exception {
        if (!Files.exists(DB)) {
            System.out.println("[1/3] 正在创建独立的本地数据库。");
            secret("setup.key");
            Path next = STATE.resolve("new-" + UUID.randomUUID());
            if (initialize(next) != 0) {
                throw new IOException("数据库初始化失败");
            }
            Files.move(next, DB);
        }
        // A launcher terminated by Windows may leave its own cluster running.
        if (Files.isRegularFile(DB.resolve("postmaster.pid"))
                && pg("pg_ctl", "status", "-D", DB.toString()) == 0) {
            // Line 2 is a path in the Windows code page. Read bytes losslessly
            // and interpret only PostgreSQL's ASCII port number on line 4.
            try (var lines = Files.lines(DB.resolve("postmaster.pid"), StandardCharsets.ISO_8859_1)) {
                String value = lines.skip(3).findFirst().orElseThrow(() -> new IOException("缺少演示库端口"));
                if (!value.matches("[0-9]{1,5}") || Integer.parseInt(value) < 1 || Integer.parseInt(value) > 65535)
                    throw new IOException("演示库端口无效");
                dbPort = Integer.parseInt(value);
            }
            startedPg = true;
            return;
        }
        dbPort = port(25432);
        if (pg("pg_ctl", "start", "-w", "-t", "75", "-D", DB.toString(), "-l",
                "state/postgres.log", "-o", "-p " + dbPort + " -h " + LOCAL
                        + " -c jit=off -c timezone=Asia/Shanghai") != 0) {
            throw new IOException("数据库启动失败");
        }
        startedPg = true;
    }

    private static String sql(ZipFile seed, String file) throws IOException {
        try (var stream = seed.getInputStream(seed.getEntry(file))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8)
                    .replace("\uFEFF", "").replaceAll("(?m)^\\\\set ON_ERROR_STOP on\\s*", "");
        }
    }

    private void populate(String password) throws Exception {
        String owner = secret("setup.key");
        try (var db = DriverManager.getConnection(jdbc("postgres"), ADMIN, owner);
             var stmt = db.createStatement()) {
            try (var rs = stmt.executeQuery("SELECT 1 FROM pg_database WHERE datname='olist'")) {
                if (!rs.next()) stmt.execute("CREATE DATABASE olist");
            }
        }
        try (var seed = new ZipFile("lib/seed.zip");
             var db = DriverManager.getConnection(jdbc("olist"), ADMIN, owner);
             var stmt = db.createStatement()) {
            db.setAutoCommit(false);
            try {
                // Detect the small crash window after commit but before the ready file.
                try (var rs = stmt.executeQuery("SELECT to_regrole('text2sql_ro') IS NOT NULL")) {
                    rs.next();
                    if (rs.getBoolean(1)) return;
                }
                stmt.execute(sql(seed, "01_olist_schema.sql"));
                var copy = db.unwrap(PGConnection.class).getCopyAPI();
                var match = Pattern.compile("(?ms)^COPY ([^;]+?)FROM '/data/olist/([a-z_]+\\.csv)' (WITH [^;]+);")
                        .matcher(sql(seed, "02_load_olist.sql"));
                int count = 0;
                while (match.find()) {
                    String file = match.group(2);
                    try (var in = seed.getInputStream(seed.getEntry(file))) {
                        copy.copyIn("COPY " + match.group(1) + "FROM STDIN " + match.group(3), in);
                    }
                    System.out.println("  已导入 " + (++count) + "/9  " + file);
                }
                if (count != 9) throw new IOException("数据文件清单有误");
                stmt.execute("ANALYZE");
                stmt.execute(sql(seed, "03_extend_schema.sql"));
                stmt.execute(sql(seed, "04_seed_extend.sql"));
                stmt.execute("REVOKE CREATE ON SCHEMA public FROM PUBLIC");
                // Password is generated locally and checked to be exactly 64 hex characters.
                stmt.execute("CREATE ROLE " + READER + " LOGIN PASSWORD '" + password + "'");
                stmt.execute("GRANT USAGE ON SCHEMA public TO " + READER);
                stmt.execute("GRANT SELECT ON ALL TABLES IN SCHEMA public TO " + READER);
                stmt.execute("ALTER ROLE " + READER + " SET default_transaction_read_only=on");
                db.commit();
            } catch (Exception e) {
                db.rollback();
                throw e;
            }
        }
    }

    private void checkData(String password) throws Exception {
        try (var db = DriverManager.getConnection(jdbc("olist"), READER, password);
             var s = db.createStatement();
             var rs = s.executeQuery("""
                     SELECT count(*), bool_or(has_table_privilege(oid,'INSERT,UPDATE,DELETE,TRUNCATE')),
                         (SELECT count(*) FROM orders),
                         (SELECT count(*) FROM orders WHERE order_purchase_timestamp >= DATE '2018-01-01'
                                                      AND order_purchase_timestamp < DATE '2019-01-01')
                     FROM pg_class WHERE relnamespace='public'::regnamespace AND relkind='r'
                     """)) {
            rs.next();
            if (rs.getInt(1) != 37 || rs.getBoolean(2) || rs.getInt(3) != 99441 || rs.getInt(4) != 54011)
                throw new SQLException("演示数据或只读权限校验失败");
        }
        Files.writeString(READY, "ok");
        Files.deleteIfExists(STATE.resolve("setup.key"));
    }

    private void run(boolean browse) throws Exception {
        startDatabase();
        String password = secret("reader.key");
        if (!Files.exists(READY)) {
            System.out.println("[2/3] 首次导入演示数据，请保留本窗口。");
            populate(password);
        }
        checkData(password);
        if (Files.exists(STOP)) return;
        int webPort = port(18085);
        String url = "http://" + LOCAL + ":" + webPort + "/";
        System.out.println("[3/3] 已验证 37 张业务表、99,441 笔订单和只读权限，正在启动工作台。");
        var builder = new ProcessBuilder("runtime/java/bin/java.exe", "-Xmx640m", "-Dfile.encoding=UTF-8",
                "-jar", "lib/text2sql.jar", "--spring.config.location=classpath:/,file:./etc/",
                "--spring.profiles.active=local,demo", "--spring.web.resources.static-locations=file:./web/",
                "--server.address=" + LOCAL, "--server.port=" + webPort,
                "--spring.datasource.url=" + jdbc("olist"), "--spring.datasource.username=" + READER,
                "--agent.eval.enabled=false", "--agent.persistence.enabled=false",
                "--agent.observability.dir=state/calls");
        var env = builder.environment();
        env.keySet().removeIf(k -> k.startsWith("SPRING_") || (k.startsWith("AGENT_") && !k.equals("AGENT_LLM_API_KEY")));
        env.put("SPRING_DATASOURCE_PASSWORD", password);
        application = builder.redirectErrorStream(true).redirectOutput(STATE.resolve("app.log").toFile()).start();
        for (int i = 0; i < 180 && application.isAlive(); i++) {
            if (Files.exists(STOP)) return;
            var c = (HttpURLConnection) URI.create(url + "api/health").toURL().openConnection(Proxy.NO_PROXY);
            try {
                c.setConnectTimeout(500);
                c.setReadTimeout(3000);
                try (var in = c.getInputStream()) {
                    if (new String(in.readAllBytes(), StandardCharsets.UTF_8).contains("\"schemaAvailable\":true")) {
                        Files.writeString(URL_FILE, url);
                        open(url, browse);
                        System.out.println("请保留本窗口。演示结束后双击 Stop.cmd。");
                        while (!Files.exists(STOP) && application.isAlive()) Thread.sleep(350);
                        if (!application.isAlive()) throw new IOException("应用已退出");
                        return;
                    }
                }
            } catch (IOException starting) {
                // A connection refusal is expected during Spring startup.
            } finally {
                c.disconnect();
            }
            Thread.sleep(500);
        }
        throw new IOException("应用未就绪，请检查 state/app.log");
    }

    private synchronized void shutdown() {
        try {
            Files.deleteIfExists(URL_FILE);
            if (application != null && application.isAlive()) {
                application.destroy();
                if (!application.waitFor(5, TimeUnit.SECONDS)) application.destroyForcibly();
            }
            if (startedPg) {
                if (pg("pg_ctl", "stop", "-D", DB.toString(), "-m", "fast", "-w", "-t", "30") != 0)
                    throw new IOException("请检查 state/postgres.log");
                startedPg = false;
                System.out.println("本地演示已停止。");
            }
        } catch (Exception e) {
            System.err.println("停止时发生错误 " + e.getMessage());
        }
    }
}
