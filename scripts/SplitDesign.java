import java.io.BufferedReader;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 설계서 탭 마크다운을 작업 단위 파일로 나누고 docs/design/INDEX.md를 만든다.
 * 원본은 Claude Docs 'LUFILT 시스템 설계서'다. 이 프로그램이 만든 파일은 직접 고치지 않는다.
 *
 * 사용법 (저장소 루트에서, JDK 21 이상)
 *   1. 설계서 문서 메뉴에서 탭을 Markdown으로 내보내 docs/design/_export/에 넣는다 (파일 이름은 상관없음)
 *   2. java scripts/SplitDesign.java
 */
public class SplitDesign {

    static final Path ROOT = Path.of("").toAbsolutePath();
    static final Path OUT_DIR = ROOT.resolve("docs").resolve("design");
    static final Path EXPORT_DIR = OUT_DIR.resolve("_export");
    static final String GENERATED_MARK = "<!-- generated: scripts/SplitDesign.java -->";
    static final Set<String> CLEANABLE_MARKS = Set.of(GENERATED_MARK, "<!-- generated: scripts/split_design.py -->");

    /** 제목 줄이 heading과 같거나 'heading + 공백'으로 시작하면 그 줄부터 새 파일. 첫 항목(heading null)은 탭 맨 앞부터 */
    record Marker(String heading, String name) {}

    /** 탭은 첫 줄 제목(title)으로 찾고, 없으면 내보낸 파일 이름(exportName)으로 찾는다 */
    record Tab(String exportName, String title, String tabName, List<Marker> markers) {}

    record Chunk(String name, List<String> lines) {}

    record Row(String name, String tabName, String summary, long bytes) {}

    record Work(String work, List<String> files) {}

    static Marker m(String heading, String name) {
        return new Marker(heading, name);
    }

    static final List<Tab> TABS = List.of(
            new Tab("Tab 1.md", "# LUFILT 시스템 설계서", "본문", List.of(
                    m(null, "core-1-architecture"),
                    m("## 2.", "core-2.1-endpoints"),
                    m("### 2.2", "core-2.2-sse-security"),
                    m("## 3.", "core-3.1-erd-tables"),
                    m("### 3.3", "core-3.3-db-rules"),
                    m("### 3.4", "core-3.4-integrity"),
                    m("### 3.5", "core-3.5-retention"),
                    m("### 3.6", "core-3.6-db-load"),
                    m("## 4.", "core-4-plan"))),
            new Tab("아키텍처 상세.md", "# 아키텍처 상세", "아키텍처 상세", List.of(
                    m(null, "arch-1.3-stack-infra"),
                    m("## 1.4", "arch-1.4-round-flow"),
                    m("## 1.5", "arch-1.5-kafka"),
                    m("## 1.6", "arch-1.6-failure"),
                    m("## 1.7", "arch-1.7-redis"),
                    m("## 1.8", "arch-1.8-studio"),
                    m("## 1.9", "arch-1.9-credit-payment"),
                    m("## 1.10", "arch-1.10-code-structure"),
                    m("## 1.11", "arch-1.11-service-integration"))),
            new Tab("판정 알고리즘.md", "# 판정 알고리즘", "판정 알고리즘", List.of(
                    m(null, "algo-1-3-refine-match-ad"),
                    m("## 4.", "algo-4-9-scoring-state"),
                    m("## 10.", "algo-10-14-forecast-policy"))),
            new Tab("API 상세.md", "# API 상세", "API 상세", List.of(
                    m(null, "api-1-2-common-errors"),
                    m("## 3.", "api-3-models"),
                    m("### Studio 초안 구조", "api-3-studio-draft"),
                    m("### 인증", "api-3-auth"),
                    m("### 회원과 채널 정보", "api-3-members"),
                    m("### 트렌드와 주제", "api-3-trends"),
                    m("### 관심 목록과 알림", "api-3-watchlist"),
                    m("### 프로젝트와 참고 영상", "api-3-projects"),
                    m("### AI 생성", "api-3-ai"),
                    m("### 크레딧과 결제", "api-3-billing"),
                    m("### 외부 연동", "api-3-webhooks"),
                    m("### 운영", "api-3-admin"),
                    m("### 1차 이후", "api-3-later"),
                    m("## 4.", "api-4-examples"),
                    m("## 5.", "api-5-sse"))),
            new Tab("테스트.md", "# 테스트", "테스트", List.of(m(null, "test-cases"))),
            new Tab("배포 설정 가이드.md", "# 배포 설정 가이드", "배포 설정 가이드", List.of(m(null, "deploy-guide"))));

    /** INDEX의 작업별 바로가기 */
    static final List<Work> WORK_MAP = List.of(
            new Work("수집 (lufilt-pipeline)", List.of("arch-1.4-round-flow", "arch-1.5-kafka", "core-3.5-retention")),
            new Work("정제, 판정 (lufilt-pipeline)", List.of("algo-1-3-refine-match-ad", "algo-4-9-scoring-state", "arch-1.4-round-flow")),
            new Work("전망, 검증", List.of("algo-10-14-forecast-policy")),
            new Work("Kafka 발행, 소비, 복구", List.of("arch-1.5-kafka")),
            new Work("서비스 간 연동, 내부 API, 정책 플래그", List.of("arch-1.11-service-integration", "algo-10-14-forecast-policy")),
            new Work("트렌드 조회 API", List.of("api-3-trends", "api-3-models", "core-3.6-db-load", "arch-1.11-service-integration")),
            new Work("회원, 인증", List.of("api-3-auth", "api-3-members", "core-2.2-sse-security")),
            new Work("관심 목록, 알림, SSE", List.of("api-3-watchlist", "api-5-sse")),
            new Work("프로젝트", List.of("api-3-projects", "api-3-studio-draft")),
            new Work("Studio (LLM)", List.of("arch-1.8-studio", "api-3-ai", "api-3-studio-draft")),
            new Work("크레딧, 결제", List.of("arch-1.9-credit-payment", "api-3-billing", "api-3-webhooks")),
            new Work("코드 구조, 계층, DB 접근", List.of("arch-1.10-code-structure")),
            new Work("운영 API", List.of("api-3-admin", "arch-1.11-service-integration")),
            new Work("공통 응답, 오류 코드", List.of("api-1-2-common-errors")),
            new Work("DB 변경", List.of("core-3.3-db-rules", "core-3.4-integrity", "core-3.5-retention", "core-3.6-db-load")),
            new Work("장애 대응", List.of("arch-1.6-failure", "arch-1.7-redis")),
            new Work("배포, 인프라", List.of("arch-1.3-stack-infra", "deploy-guide")),
            new Work("테스트 작성", List.of("test-cases")),
            new Work("일정, 범위", List.of("core-4-plan", "core-1-architecture")));

    /** UTF-8로 읽고 BOM을 떼고 줄바꿈을 \n으로 맞춘다(Windows에서 내보낸 CRLF 파일 대비) */
    static String readText(Path p) throws IOException {
        String s = Files.readString(p, StandardCharsets.UTF_8);
        if (s.startsWith("﻿")) {
            s = s.substring(1);
        }
        return s.replace("\r\n", "\n").replace('\r', '\n');
    }

    /** 줄 끝 \n을 남긴 채 줄로 나눈다 */
    static List<String> splitKeepEnds(String text) {
        List<String> lines = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                lines.add(text.substring(start, i + 1));
                start = i + 1;
            }
        }
        if (start < text.length()) {
            lines.add(text.substring(start));
        }
        return lines;
    }

    static boolean isFence(String line) {
        String s = line.stripLeading();
        return s.startsWith("```") || s.startsWith("~~~");
    }

    static String headingOf(String line) {
        String s = line.endsWith("\n") ? line.substring(0, line.length() - 1) : line;
        if (!s.startsWith("#")) {
            return null;
        }
        int level = 0;
        while (level < s.length() && s.charAt(level) == '#') {
            level++;
        }
        return level <= 6 && s.length() > level && s.charAt(level) == ' ' ? s : null;
    }

    static boolean matches(String heading, String marker) {
        return heading.equals(marker) || heading.startsWith(marker + " ");
    }

    /** 마커 순서대로 나눈다. 코드 블록 안의 '#' 줄은 제목으로 보지 않는다 */
    static List<Chunk> splitTab(String text, List<Marker> markers, String tabLabel) {
        List<Chunk> chunks = new ArrayList<>();
        chunks.add(new Chunk(markers.get(0).name(), new ArrayList<>()));
        List<Marker> pending = new ArrayList<>(markers.subList(1, markers.size()));
        boolean inFence = false;
        for (String line : splitKeepEnds(text)) {
            if (isFence(line)) {
                inFence = !inFence;
            }
            String heading = inFence ? null : headingOf(line);
            if (heading != null) {
                for (int i = 0; i < pending.size(); i++) {
                    Marker mk = pending.get(i);
                    if (mk.heading() != null && matches(heading, mk.heading())) {
                        for (Marker skipped : pending.subList(0, i)) {
                            warnMissing(tabLabel, skipped);
                        }
                        pending = new ArrayList<>(pending.subList(i + 1, pending.size()));
                        chunks.add(new Chunk(mk.name(), new ArrayList<>()));
                        break;
                    }
                }
            }
            chunks.get(chunks.size() - 1).lines().add(line);
        }
        for (Marker mk : pending) {
            warnMissing(tabLabel, mk);
        }
        return chunks.stream().filter(c -> !String.join("", c.lines()).isBlank()).toList();
    }

    static void warnMissing(String tabLabel, Marker mk) {
        System.err.println("경고: " + tabLabel + "에서 '" + mk.heading() + "' 제목을 못 찾아 " + mk.name() + " 파일을 만들지 않음");
    }

    /** 파일에 든 제목들로 한 줄 요약을 만든다 */
    static String summary(List<String> lines) {
        List<String> heads = new ArrayList<>();
        boolean inFence = false;
        for (String line : lines) {
            if (isFence(line)) {
                inFence = !inFence;
                continue;
            }
            String h = inFence ? null : headingOf(line);
            if (h != null) {
                int i = 0;
                while (i < h.length() && h.charAt(i) == '#') {
                    i++;
                }
                heads.add(h.substring(i).strip());
            }
        }
        if (heads.isEmpty()) {
            return "";
        }
        String text = heads.size() == 1
                ? heads.get(0)
                : heads.get(0) + ": " + String.join(", ", heads.subList(1, heads.size()));
        return truncate(text, 120);
    }

    static String truncate(String text, int limit) {
        if (text.codePointCount(0, text.length()) <= limit) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, limit - 3)) + "...";
    }

    static String kb(long bytes, int scale) {
        return new BigDecimal(bytes).divide(BigDecimal.valueOf(1024)).setScale(scale, RoundingMode.HALF_EVEN).toPlainString();
    }

    static List<Path> markdownFiles(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".md"))
                    .sorted((a, b) -> a.getFileName().toString().compareTo(b.getFileName().toString()))
                    .toList();
        }
    }

    static void cleanOldOutputs() throws IOException {
        for (Path p : markdownFiles(OUT_DIR)) {
            String first;
            try (BufferedReader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                first = r.readLine();
            } catch (IOException e) {
                continue;
            }
            if (first != null && CLEANABLE_MARKS.contains(first.strip())) {
                Files.delete(p);
            }
        }
    }

    /** 내보낸 파일을 첫 제목 줄로 탭에 맞춘다. 제목이 없으면 파일 이름으로 맞춘다 */
    static Map<String, Path> findExports() throws IOException {
        Map<String, Path> byTitle = new LinkedHashMap<>();
        for (Path p : markdownFiles(EXPORT_DIR)) {
            for (String line : readText(p).split("\n")) {
                if (!line.isBlank()) {
                    byTitle.putIfAbsent(line.strip(), p);
                    break;
                }
            }
        }
        Map<String, Path> found = new LinkedHashMap<>();
        for (Tab tab : TABS) {
            if (byTitle.containsKey(tab.title())) {
                found.put(tab.exportName(), byTitle.get(tab.title()));
                continue;
            }
            Path byName = resolveOrNull(EXPORT_DIR, tab.exportName());
            if (byName != null && Files.isRegularFile(byName)) {
                found.put(tab.exportName(), byName);
            }
        }
        return found;
    }

    /** 시스템 로캘이 한글 파일 이름을 다루지 못하면(Linux LANG=C 등) 이름으로 찾기를 건너뛴다 */
    static Path resolveOrNull(Path dir, String name) {
        try {
            return dir.resolve(name);
        } catch (InvalidPathException e) {
            return null;
        }
    }

    public static void main(String[] args) throws IOException {
        if (!Files.isDirectory(EXPORT_DIR)) {
            System.err.println("내보낸 탭 폴더가 없음: " + EXPORT_DIR + " (저장소 루트에서 실행했는지 확인)");
            System.exit(1);
        }
        Files.createDirectories(OUT_DIR);
        cleanOldOutputs();
        Map<String, Path> exports = findExports();

        List<Row> rows = new ArrayList<>();
        Set<String> written = new LinkedHashSet<>();
        List<String> missingTabs = new ArrayList<>();
        for (Tab tab : TABS) {
            Path src = exports.get(tab.exportName());
            if (src == null) {
                missingTabs.add(tab.tabName());
                continue;
            }
            for (Chunk c : splitTab(readText(src), tab.markers(), tab.exportName())) {
                String body = String.join("", c.lines()).stripTrailing() + "\n";
                String header = GENERATED_MARK + "\n"
                        + "<!-- 원본: Claude Docs 'LUFILT 시스템 설계서' / " + tab.tabName()
                        + " 탭. 직접 고치지 말고 원본을 고친 뒤 다시 생성 -->\n\n";
                Files.writeString(OUT_DIR.resolve(c.name() + ".md"), header + body, StandardCharsets.UTF_8);
                rows.add(new Row(c.name(), tab.tabName(), summary(c.lines()), body.getBytes(StandardCharsets.UTF_8).length));
                written.add(c.name());
            }
        }

        List<String> index = new ArrayList<>(List.of(
                GENERATED_MARK,
                "# 설계 문서 색인",
                "",
                "- 원본: Claude Docs 'LUFILT 시스템 설계서'. 이 폴더는 탭을 나눈 사본이라 직접 고치지 않음",
                "- 읽는 법: 전체를 읽지 말고 아래에서 작업에 맞는 파일만 열 것. 표, API, 용어는 먼저 "
                        + "`grep -rn \"<키워드>\" docs/design/`",
                "- DB 표는 `docs/design/schema-map.md`에서 찾고, `db/migration/V1__init.sql`은 그 표 부분만 읽음",
                "- 그림(ERD, 구성도)은 원본 문서에만 있음"));
        if (!missingTabs.isEmpty()) {
            index.add("- 아직 내보내지 않은 탭: " + String.join(", ", missingTabs) + " (`docs/design/_export/`에 넣고 다시 실행)");
        }
        index.addAll(List.of("", "## 작업별 바로가기", "", "| 작업 | 먼저 볼 파일 |", "| --- | --- |"));
        for (Work w : WORK_MAP) {
            List<String> cells = w.files().stream()
                    .map(n -> written.contains(n) ? "[" + n + "](" + n + ".md)" : n + " (없음)")
                    .toList();
            index.add("| " + w.work() + " | " + String.join(", ", cells) + " |");
        }
        index.addAll(List.of("", "## 파일 목록", "", "| 파일 | 탭 | 내용 | 크기 |", "| --- | --- | --- | --- |"));
        for (Row r : rows) {
            index.add("| [" + r.name() + "](" + r.name() + ".md) | " + r.tabName() + " | "
                    + r.summary().replace('|', '/') + " | " + kb(r.bytes(), 1) + "KB |");
        }
        Files.writeString(OUT_DIR.resolve("INDEX.md"), String.join("\n", index) + "\n", StandardCharsets.UTF_8);

        long total = rows.stream().mapToLong(Row::bytes).sum();
        long max = rows.stream().mapToLong(Row::bytes).max().orElse(0);
        System.out.println("파일 " + rows.size() + "개, 합계 " + kb(total, 0) + "KB, 가장 큰 파일 " + kb(max, 1) + "KB");
        if (!missingTabs.isEmpty()) {
            System.out.println("내보내지 않은 탭: " + String.join(", ", missingTabs));
        }
    }
}
