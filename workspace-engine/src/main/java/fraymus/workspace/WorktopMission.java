package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** Local Chat intake and checked checkpoints for worktop reviews. SpatialStore owns placement and approval. */
final class WorktopMission {
    private static final String DISTANCE = "([+-]?(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+))\\s*" +
            "(mm|cm|m|millimet(?:er|re)s?|centimet(?:er|re)s?|met(?:er|re)s?)\\b";
    private static final String BETWEEN = "\\s*(?:[:=]|(?:of|is|to|at)\\s+)?\\s*";
    private static final String DOOR = "(?:doorway|door opening)(?:\\s+(?:clear\\s+)?width|\\s+clear)?";
    private static final String FLOOR = "(?:floor margin|(?:the\\s+)?floor edge|floor clearance)";
    private static final String OBSTACLE = "(?:(?:nearby\\s+)?obstacles?|obstacle (?:gap|margin|clearance))";
    private static final Pattern AMBIGUOUS = Pattern.compile("\\b(?:or|between|either)\\b", Pattern.CASE_INSENSITIVE);

    private record Field(String key, String label, double low, double high, boolean millimetres, List<Pattern> patterns) {}

    private static final List<Field> FIELDS = List.of(
            field("worktopXM", "worktop X position", -20, 20, false, "\\bx\\b"+BETWEEN+DISTANCE),
            field("widthM", "doorway width", .60, 2.60, false, "\\b"+DOOR+BETWEEN+DISTANCE,
                    DISTANCE+"\\s*(?:wide\\s+)?(?:doorway|door opening)\\b"),
            field("floorM", "minimum floor margin", 0, 40, true, "\\b"+FLOOR+BETWEEN+DISTANCE,
                    DISTANCE+"\\s*(?:(?:from|to|of)\\s+)?"+FLOOR+"\\b"),
            field("obstacleM", "minimum obstacle gap", 0, 40, true,
                    "\\bobstacle (?:gap|margin|clearance)"+BETWEEN+DISTANCE,
                    DISTANCE+"\\s*(?:(?:from|to|of)\\s+)?"+OBSTACLE+"\\b"));

    private final Path directory;

    WorktopMission(Path project) {
        directory = project.resolve("spatial/worktop-missions");
    }

    private static Field field(String key, String label, double low, double high, boolean millimetres, String... patterns) {
        return new Field(key, label, low, high, millimetres,
                java.util.Arrays.stream(patterns).map(expression -> Pattern.compile(expression, Pattern.CASE_INSENSITIVE)).toList());
    }

    static JSONObject begin(String text) {
        return new JSONObject().put("id", UUID.randomUUID().toString()).put("request", text)
                .put("requestedAt", Instant.now().toString()).put("phase", "clarification")
                .put("parameters", new JSONObject()).put("answers", new JSONArray());
    }

    static void intake(JSONObject mission, String text) {
        var parameters = mission.getJSONObject("parameters");
        boolean ambiguous = AMBIGUOUS.matcher(text).find();
        for (var field : FIELDS) {
            var values = new LinkedHashSet<BigDecimal>();
            for (var pattern : field.patterns()) {
                var matcher = pattern.matcher(text.replace('−', '-'));
                while (matcher.find()) values.add(metres(matcher.group(1), matcher.group(2)));
            }
            if (values.isEmpty()) continue;
            var value = values.iterator().next();
            if (ambiguous || values.size() > 1 || value.compareTo(BigDecimal.valueOf(field.low())) < 0 ||
                    value.compareTo(BigDecimal.valueOf(field.high())) > 0 || field.millimetres() && value.scale() > 3)
                parameters.remove(field.key());
            else parameters.put(field.key(), value);
        }
    }

    private static BigDecimal metres(String text, String unit) {
        var value = new BigDecimal(text);
        String units = unit.toLowerCase(Locale.ROOT);
        if (units.equals("mm") || units.startsWith("milli")) return value.movePointLeft(3).stripTrailingZeros();
        if (units.equals("cm") || units.startsWith("centi")) return value.movePointLeft(2).stripTrailingZeros();
        return value.stripTrailingZeros();
    }

    static String question(JSONObject mission) {
        var missing = new ArrayList<String>();
        var parameters = mission.getJSONObject("parameters");
        for (var field : FIELDS) if (!parameters.has(field.key())) missing.add(field.label());
        String source = mission.has("source") ? "" : "Select the original human-scale scene in Spatial.";
        String values = missing.isEmpty() ? "" : "Give one value with units for " + String.join(", ", missing) + ".";
        return (source + " " + values).trim();
    }

    static HumanScaleRevision.Edit edit(JSONObject mission) {
        var parameters = mission.getJSONObject("parameters");
        return HumanScaleRevision.edit(new JSONObject().put("worktopXM", parameters.get("worktopXM"))
                .put("widthM", parameters.get("widthM")).put("minimumMargins",
                        new JSONObject().put("floorM", parameters.get("floorM")).put("obstacleM", parameters.get("obstacleM"))))
                .asComparison();
    }

    static String approvalBlock(HumanScaleRevision.Review option) {
        String block = HumanScaleRevision.approvalBlock(option);
        return block.isEmpty() && !"clear".equals(option.after().getString("status"))
                ? "This worktop mission requires a clear pedestrian passage." : block;
    }

    JSONObject latest() throws Exception {
        var path = directory.resolve("latest.json");
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return null;
        return read(AgentFiles042.loadChecked(path).getString("id"));
    }

    JSONObject read(String id) throws Exception {
        var record = AgentFiles042.loadChecked(file(id));
        if (!id.equals(record.getString("id"))) throw new IllegalStateException("The saved worktop mission identity changed.");
        return record;
    }

    void save(JSONObject mission) throws Exception {
        String id = mission.getString("id");
        AgentFiles042.saveChecked(file(id), mission);
    }

    void markLatest(JSONObject mission) throws Exception {
        AgentFiles042.saveChecked(directory.resolve("latest.json"), new JSONObject().put("id", mission.getString("id")));
    }

    private Path file(String id) {
        if (!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException("Invalid worktop mission identity.");
        return directory.resolve(id + ".json");
    }
}
