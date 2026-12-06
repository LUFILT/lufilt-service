import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * db/migration/V*__*.sql의 CREATE TABLE, VIEW를 읽어 docs/design/schema-map.md를 만든다.
 * DB 없이 파일만 읽는다. ALTER TABLE로 바뀐 내용은 반영하지 않는다(표 위치를 찾는 색인 용도).
 *
 * 사용법 (저장소 루트에서, JDK 21 이상): java scripts/SchemaMap.java
 */
public class SchemaMap {

    static final Path ROOT = Path.of("").toAbsolutePath();
    static final Path MIGRATION_DIR = ROOT.resolve("db").resolve("migration");
    static final Path OUT = ROOT.resolve("docs").resolve("design").resolve("schema-map.md");
    static final String GENERATED_MARK = "<!-- generated: scripts/SchemaMap.java -->";

    static final Map<String, String> OWNER = Map.of(
            "collection", "collector",
            "discovery", "worker", "signal", "worker", "analysis", "worker",
            "query", "api", "account", "api", "admin", "api", "billing", "api");
    static final String MESSAGING_SCHEMAS = "collection, analysis, account";

    // 이름에 숫자가 들어갈 수 있음 (예: topic_daily_v1, n_7d)
    static final String NAME = "[a-z_][a-z0-9_]*";
    static final Pattern CREATE_TABLE = Pattern.compile("^\\s*CREATE TABLE (%1\\$I|" + NAME + ")\\.(" + NAME + ")\\s*\\(");
    static final Pattern CREATE_VIEW = Pattern.compile("^CREATE VIEW (" + NAME + ")\\.(" + NAME + ")");
    static final Pattern GRANT_VIEW = Pattern.compile("GRANT SELECT ON (.+?) TO (.+?);", Pattern.DOTALL);
    static final Pattern INLINE_PK = Pattern.compile("^\\s*(" + NAME + ")\\s+.*\\bPRIMARY KEY\\b");
    static final Pattern TABLE_PK = Pattern.compile("PRIMARY KEY \\(([^)]*)\\)");
    static final Pattern VERSION = Pattern.compile("^V(\\d+)__");

    record TableRow(String name, String owner, String pk, String location, String description) {}

    record ViewRow(String name, String location) {}

    static String readText(Path p) throws IOException {
        String s = Files.readString(p, StandardCharsets.UTF_8);
        if (s.startsWith("﻿")) {
            s = s.substring(1);
        }
        return s.replace("\r\n", "\n").replace('\r', '\n');
    }

    static long version(Path p) {
        Matcher m = VERSION.matcher(p.getFileName().toString());
        return m.lookingAt() ? Long.parseLong(m.group(1)) : 1_000_000_000L;
    }

    static List<Path> migrationFiles() throws IOException {
        if (!Files.isDirectory(MIGRATION_DIR)) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(MIGRATION_DIR)) {
            return s.filter(p -> {
                        String n = p.getFileName().toString();
                        return Files.isRegularFile(p) && n.startsWith("V") && n.contains("__") && n.endsWith(".sql");
                    })
                    .sorted(Comparator.comparingLong(SchemaMap::version).thenComparing(p -> p.getFileName().toString()))
                    .toList();
        }
    }

    static String beforeComment(String line) {
        int i = line.indexOf("--");
        return i < 0 ? line : line.substring(0, i);
    }

    static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == c) {
                n++;
            }
        }
        return n;
    }

    /** CREATE 줄 바로 위 주석 묶음의 첫 줄. 구역 머리(=== 줄) 안의 글은 쓰지 않는다 */
    static String commentAbove(List<String> lines, int idx) {
        LinkedList<String> block = new LinkedList<>();
        for (int j = idx - 1; j >= 0 && lines.get(j).stripLeading().startsWith("--"); j--) {
            block.addFirst(lines.get(j).strip());
        }
        int lastRule = -1;
        for (int k = 0; k < block.size(); k++) {
            if (block.get(k).startsWith("-- ===")) {
                lastRule = k;
            }
        }
        if (lastRule + 1 >= block.size()) {
            return "";
        }
        String first = block.get(lastRule + 1);
        int s = 0;
        while (s < first.length() && (first.charAt(s) == '-' || first.charAt(s) == ' ')) {
            s++;
        }
        return first.substring(s).strip();
    }

    /** 괄호 깊이로 CREATE TABLE 문이 끝나는 줄을 찾는다(주석 안 괄호는 무시) */
    static int tableEnd(List<String> lines, int start) {
        int depth = 0;
        for (int k = start; k < lines.size(); k++) {
            String code = beforeComment(lines.get(k));
            depth += count(code, '(') - count(code, ')');
            if (depth <= 0 && (k > start || code.contains(";"))) {
                return k;
            }
        }
        return start;
    }

    static String shorten(String text, int limit) {
        String t = text.replace('|', '/');
        if (t.codePointCount(0, t.length()) <= limit) {
            return t;
        }
        return t.substring(0, t.offsetByCodePoints(0, limit - 3)) + "...";
    }

    static String primaryKey(List<String> lines, int from, int to) {
        for (int k = from; k <= to; k++) {
            String code = beforeComment(lines.get(k));
            Matcher t = TABLE_PK.matcher(code);
            if (t.find() && !INLINE_PK.matcher(code.replace(t.group(0), "")).lookingAt()) {
                return String.join(", ", Arrays.stream(t.group(1).split(",")).map(String::strip).toList());
            }
            Matcher p = INLINE_PK.matcher(code);
            if (p.lookingAt()) {
                return p.group(1);
            }
        }
        return "";
    }

    public static void main(String[] args) throws IOException {
        List<Path> files = migrationFiles();
        if (files.isEmpty()) {
            System.err.println("마이그레이션 파일이 없음: " + MIGRATION_DIR + " (저장소 루트에서 실행했는지 확인)");
            System.exit(1);
        }

        List<TableRow> tables = new ArrayList<>();
        List<ViewRow> views = new ArrayList<>();
        Map<String, Set<String>> readers = new HashMap<>();
        for (Path path : files) {
            String rel = ROOT.relativize(path).toString().replace('\\', '/');
            String text = readText(path);
            List<String> lines = Arrays.asList(text.split("\n"));
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                Matcher m = CREATE_TABLE.matcher(line);
                if (m.lookingAt()) {
                    String schema = m.group(1);
                    String name = m.group(2);
                    int end = tableEnd(lines, i);
                    String inline = line.contains("--") ? line.substring(line.indexOf("--") + 2).strip() : "";
                    String desc = inline.isEmpty() ? commentAbove(lines, i) : inline;
                    boolean messaging = schema.equals("%1$I");
                    tables.add(new TableRow(
                            messaging ? "(" + MESSAGING_SCHEMAS + ")." + name : schema + "." + name,
                            messaging ? "각 서비스" : OWNER.getOrDefault(schema, "?"),
                            primaryKey(lines, i + 1, end),
                            rel + ":" + (i + 1) + "-" + (end + 1),
                            shorten(desc, 70)));
                    continue;
                }
                Matcher v = CREATE_VIEW.matcher(line);
                if (v.lookingAt()) {
                    views.add(new ViewRow(v.group(1) + "." + v.group(2), rel + ":" + (i + 1)));
                }
            }
            Matcher g = GRANT_VIEW.matcher(text);
            while (g.find()) {
                List<String> roles = Arrays.stream(g.group(2).split(","))
                        .map(r -> r.strip().replace("lufilt_", ""))
                        .toList();
                for (String target : g.group(1).replace("\n", " ").split(",")) {
                    readers.computeIfAbsent(target.strip(), k -> new TreeSet<>()).addAll(roles);
                }
            }
        }

        List<String> out = new ArrayList<>(List.of(
                GENERATED_MARK,
                "# DB 표 색인",
                "",
                "- `db/migration`의 CREATE 문에서 만든 색인. 표 정의는 '위치'의 줄 범위만 읽을 것",
                "- 서비스: 그 표를 쓰는 서비스. 다른 서비스는 아래 뷰로만 읽음",
                "- ALTER로 바뀐 내용은 반영하지 않음. 마이그레이션을 추가하면 `java scripts/SchemaMap.java`로 다시 생성",
                "",
                "## 표",
                "",
                "| 표 | 서비스 | 기본 키 | 위치 | 설명 |",
                "| --- | --- | --- | --- | --- |"));
        for (TableRow t : tables) {
            out.add("| " + t.name() + " | " + t.owner() + " | " + t.pk() + " | " + t.location() + " | " + t.description() + " |");
        }
        out.addAll(List.of("", "## 다른 서비스가 읽는 뷰", "", "| 뷰 | 읽는 서비스 | 위치 |", "| --- | --- | --- |"));
        for (ViewRow v : views) {
            Set<String> who = readers.getOrDefault(v.name(), Set.of());
            out.add("| " + v.name() + " | " + (who.isEmpty() ? "-" : String.join(", ", who)) + " | " + v.location() + " |");
        }
        Files.createDirectories(OUT.getParent());
        Files.writeString(OUT, String.join("\n", out) + "\n", StandardCharsets.UTF_8);
        System.out.println("표 " + tables.size() + "개, 뷰 " + views.size() + "개 → " + ROOT.relativize(OUT).toString().replace('\\', '/'));
    }
}
