package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Portable doorway and worktop proposal rebuilt from the original scene by both projects. */
final class HumanScaleRevision {
    private static final String WIDTH_FORMAT = "fraynix.human-scale-revision-v1";
    private static final String WORKTOP_FORMAT = "fraynix.human-scale-revision-v2";
    private static final String ALTERNATIVE_FORMAT = "fraynix.human-scale-revision-v3";
    private static final String DIRECTIONAL_FORMAT = "fraynix.human-scale-revision-v4";
    private static final String MARGIN_FORMAT = "fraynix.human-scale-revision-v5";
    private static final String MARGIN_SEARCH_FORMAT = "fraynix.human-scale-revision-v6";
    private static final String COMPARISON_FORMAT = "fraynix.human-scale-worktop-comparison-v1";
    private static final String MARGIN_COMPARISON_FORMAT = "fraynix.human-scale-worktop-comparison-v2";
    private static final String MARGIN_SEARCH_COMPARISON_FORMAT = "fraynix.human-scale-worktop-comparison-v3";
    private static final int SEARCH_STEPS = 5;
    private static final String LEFT = "human-study-left";
    private static final String RIGHT = "human-study-right";
    private static final String HEADER = "human-study-header";
    private static final double EPS = 1e-6;

    record Edit(double width, Double worktopX, Double requestedX, boolean directional,
                MinimumMargins minimums, boolean searchFarther) {
        String format() {
            if (searchFarther) return MARGIN_SEARCH_FORMAT;
            if (minimums != null) return MARGIN_FORMAT;
            if (directional) return DIRECTIONAL_FORMAT;
            if (requestedX != null) return ALTERNATIVE_FORMAT;
            return worktopX == null ? WIDTH_FORMAT : WORKTOP_FORMAT;
        }

        Edit asComparison() {
            return new Edit(width, worktopX, requestedX, directional, minimums, minimums != null);
        }
    }

    record MinimumMargins(BigDecimal floorM, BigDecimal obstacleM) {
        static MinimumMargins read(JSONObject value) {
            SpatialScene.keys(value, "floorM", "obstacleM");
            return new MinimumMargins(limit(value, "floorM"), limit(value, "obstacleM"));
        }

        private static BigDecimal limit(JSONObject value, String key) {
            SpatialScene.number(value, key, 0, 40);
            var amount = value.getBigDecimal(key).stripTrailingZeros();
            if (amount.scale() > 3)
                throw new IllegalArgumentException("Set minimum margins in whole millimetres.");
            return amount;
        }

        JSONObject json() {
            return new JSONObject().put("floorM", floorM).put("obstacleM", obstacleM);
        }
    }

    private record Search(Review review, int checked) {}
    private record ComparisonStart(Review exact, HumanScaleWorktop.Occupied occupied, JSONObject reason) {}

    record Review(JSONObject proposal, JSONObject before, JSONObject after, JSONObject candidate, JSONObject worktop) {
        JSONObject details(JSONObject row) {
            if (worktop != null) row.put("worktop", worktop);
            if (proposal.has("alternative")) {
                var alternative = proposal.getJSONObject("alternative");
                row.put("alternative", alternative);
                if (!proposal.has("minimumMargins") && alternative.has("floorMarginM"))
                    row.put("obstacleGap", HumanScaleWorktop.obstacleGap(candidate));
            }
            if (proposal.has("minimumMargins")) {
                var measured = proposal.getJSONObject("measuredMargins");
                row.put("minimumMargins", proposal.getJSONObject("minimumMargins"))
                        .put("floorMarginM", measured.getBigDecimal("floorM"))
                        .put("obstacleGap", measured.getJSONObject("obstacleGap"));
            }
            return row;
        }

        JSONObject summary() {
            var row = details(new JSONObject().put("proposal", proposal).put("before", before).put("after", after));
            if (proposal.has("minimumMargins")) {
                String block = approvalBlock(this);
                if (!block.isEmpty()) row.put("approvalBlock", block);
            }
            return row;
        }
    }

    private HumanScaleRevision() {}

    static String approvalBlock(Review review) {
        for (Object blocker : review.after().getJSONArray("nativeBlockers")) {
            if (SpatialHumanScale.WORKTOP.equals(blocker)) return "Worktop still blocks the tested path.";
        }
        if (review.worktop() != null && "blocked".equals(review.after().getString("status")))
            return "The revised passage is still blocked.";
        return marginBlock(review.proposal());
    }

    private static String marginBlock(JSONObject proposal) {
        if (!proposal.has("minimumMargins")) return "";
        var limits = MinimumMargins.read(proposal.getJSONObject("minimumMargins"));
        var actual = proposal.getJSONObject("measuredMargins");
        var reasons = new ArrayList<String>(2);
        addShortfall(reasons, "floor", actual.getBigDecimal("floorM"), limits.floorM());
        addShortfall(reasons, "obstacle", actual.getJSONObject("obstacleGap").getBigDecimal("lowerBoundM"), limits.obstacleM());
        if (!reasons.isEmpty()) return "Below required margins · " + String.join(" · ", reasons) + ".";
        return "";
    }

    private static void addShortfall(List<String> reasons, String label, BigDecimal actual, BigDecimal required) {
        if (actual.compareTo(required) < 0)
            reasons.add(label + " " + centimetres(actual) + " (minimum " + centimetres(required) + ")");
    }

    private static String centimetres(BigDecimal metres) {
        return metres.movePointRight(2).stripTrailingZeros().toPlainString() + " cm";
    }

    static Review offer(JSONObject parent, JSONObject handoff, Edit edit, boolean findAlternative, Path nativeDir) throws Exception {
        if (findAlternative && edit.worktopX() == null)
            throw new IllegalArgumentException("Set a worktop target before looking for an alternative.");
        try {
            return measure(parent, handoff, edit, null, nativeDir);
        } catch (HumanScaleWorktop.Occupied occupied) {
            if (!findAlternative) throw occupied;
            // Preserve the nearest-position mode's higher-X tiebreak.
            var result = search(parent, handoff, edit, occupiedReason(parent, occupied), new int[]{1, -1}, false, nativeDir);
            if (result.review() != null) return result.review();
            throw exhausted(occupied, result.checked());
        }
    }

    static List<Review> comparePlacements(JSONObject parent, JSONObject handoff, Edit requested, Path nativeDir)
            throws Exception {
        if (requested.worktopX() == null)
            throw new IllegalArgumentException("Set a worktop target before comparing nearby positions.");
        var start = startComparison(parent, handoff, requested, nativeDir);
        if (start.reason() == null) return qualifyingComparison(List.of(start.exact()), requested.minimums());
        var reviews = new ArrayList<Review>(2);
        int checked = 0;
        for (int direction : new int[]{-1, 1}) {
            var result = search(parent, handoff, requested, start.reason(), new int[]{direction}, true, nativeDir);
            checked += result.checked();
            if (result.review() != null) reviews.add(result.review());
        }
        if (!reviews.isEmpty()) return qualifyingComparison(reviews, requested.minimums());
        if (start.occupied() != null) throw exhausted(start.occupied(), checked);
        return qualifyingComparison(List.of(start.exact()), requested.minimums());
    }

    private static ComparisonStart startComparison(JSONObject parent, JSONObject handoff, Edit requested, Path nativeDir)
            throws Exception {
        try {
            var exact = measure(parent, handoff, requested, null, nativeDir);
            String shortfall = marginBlock(exact.proposal());
            var reason = requested.searchFarther() && !shortfall.isEmpty() && !"blocked".equals(exact.after().getString("status"))
                    ? new JSONObject().put("requestedShortfall", shortfall) : null;
            return new ComparisonStart(exact, null, reason);
        } catch (HumanScaleWorktop.Occupied occupied) {
            return new ComparisonStart(null, occupied, occupiedReason(parent, occupied));
        }
    }

    private static JSONObject occupiedReason(JSONObject parent, HumanScaleWorktop.Occupied occupied) {
        return new JSONObject().put("occupiedBy", occupied.sourceId)
                .put("occupiedLabel", object(parent, occupied.sourceId).getString("label"));
    }

    private static List<Review> qualifyingComparison(List<Review> options, MinimumMargins minimums) {
        if (minimums == null || options.stream().anyMatch(review -> approvalBlock(review).isEmpty())) return options;
        var reasons = options.stream()
                .map(option -> "X " + metres(option.worktop().getDouble("toXM")) + " m · " + approvalBlock(option))
                .toList();
        boolean searched = options.stream().anyMatch(option -> option.proposal().has("alternative") &&
                option.proposal().getJSONObject("alternative").has("searchChecks"));
        String bounds = searched ? " within 50 cm" : "";
        throw new IllegalArgumentException("No position meets the required floor and obstacle margins" + bounds + ". " +
                String.join(" ", reasons));
    }

    private static IllegalArgumentException exhausted(HumanScaleWorktop.Occupied occupied, int checked) {
        return new IllegalArgumentException(occupied.getMessage()
                + " No clear lateral alternative within 0.50 m after " + checked + " checks.");
    }

    private static Search search(JSONObject parent, JSONObject handoff, Edit requested,
                                 JSONObject reason, int[] directions, boolean directional, Path nativeDir)
            throws Exception {
        BigDecimal center = BigDecimal.valueOf(requested.worktopX());
        int checked = 0;
        Review firstBelowMinimum = null;
        for (int distance = 1; distance <= SEARCH_STEPS; distance++) {
            for (int direction : directions) {
                double x = center.add(BigDecimal.valueOf((long) direction * distance, 1)).doubleValue();
                if (Math.abs(x) > 20 || HumanScaleWorktop.isOriginalX(parent, x)) continue;
                var edit = new Edit(requested.width(), x, requested.worktopX(), directional,
                        requested.minimums(), requested.searchFarther());
                var alternate = WorldFrames.copy(reason).put("requestedXM", requested.worktopX()).put("candidatesChecked", ++checked);
                try {
                    var review = measure(parent, handoff, edit, alternate, nativeDir);
                    if (!"clear".equals(review.after().getString("status"))) continue;
                    if (!requested.searchFarther()) return new Search(review, checked);
                    if (approvalBlock(review).isEmpty())
                        return new Search(withSearchEvidence(review, checked, firstBelowMinimum), checked);
                    if (firstBelowMinimum == null) firstBelowMinimum = review;
                } catch (HumanScaleWorktop.Occupied | HumanScaleWorktop.OutsideFloor unavailable) {
                    // Each candidate has an independent destination check.
                }
            }
        }
        return new Search(firstBelowMinimum == null ? null : withSearchEvidence(firstBelowMinimum, checked, null), checked);
    }

    private static Review withSearchEvidence(Review review, int checked, Review firstBelowMinimum) {
        var proposal = WorldFrames.copy(review.proposal());
        var alternative = proposal.getJSONObject("alternative").put("searchChecks", checked);
        if (firstBelowMinimum != null)
            alternative.put("nearestBelowMinimum", new JSONObject()
                    .put("xM", firstBelowMinimum.worktop().getDouble("toXM"))
                    .put("reason", approvalBlock(firstBelowMinimum)));
        proposal.remove("sha256");
        return new Review(HumanScaleHandoff.seal(proposal), review.before(), review.after(), review.candidate(), review.worktop());
    }

    static Review replay(JSONObject parent, JSONObject handoff, JSONObject proposal, Path nativeDir) throws Exception {
        var edit = edit(proposal);
        if (edit.requestedX() == null) return measure(parent, handoff, edit, null, nativeDir);
        var requested = new Edit(edit.width(), edit.requestedX(), null, false, edit.minimums(), edit.searchFarther());
        if (!edit.directional()) return offer(parent, handoff, requested, true, nativeDir);
        var start = startComparison(parent, handoff, requested, nativeDir);
        if (start.reason() != null) {
            int direction = edit.worktopX() < edit.requestedX() ? -1 : 1;
            var result = search(parent, handoff, requested, start.reason(), new int[]{direction}, true, nativeDir);
            if (result.review() != null) return result.review();
        }
        throw new IllegalArgumentException("Fresh native replay differs from the proposed revision.");
    }

    private static Review measure(JSONObject parent, JSONObject handoff, Edit edit, JSONObject alternative,
                                  Path nativeDir) throws Exception {
        String text = revisedSource(parent, edit);
        String sourceHash = MeasurementStore.hash(text);
        String id = candidateId(edit, handoff.getString("sha256"), sourceHash);
        var candidate = SpatialScene.parse(text, id);
        var measured = HumanScaleHandoff.portable(SpatialHumanScale.measure(candidate, nativeDir, edit.worktopX() != null));
        var proposal = new JSONObject().put("format", edit.format())
                .put("handoffSha256", handoff.getString("sha256")).put("sourceSha256", handoff.getString("sourceSha256"))
                .put("sourceSceneId", handoff.getString("sourceSceneId")).put("recipientSceneId", HumanScaleHandoff.sceneId(handoff))
                .put("widthM", edit.width()).put("revisedSourceSha256", sourceHash).put("measured", measured);
        JSONObject worktop = null;
        if (edit.worktopX() != null) {
            proposal.put("worktopXM", edit.worktopX());
            worktop = new JSONObject().put("fromXM", HumanScaleWorktop.x(parent)).put("toXM", edit.worktopX());
        }
        JSONObject placement = null;
        if (edit.minimums() != null) {
            placement = measuredMargins(candidate);
            proposal.put("minimumMargins", edit.minimums().json());
            proposal.put("measuredMargins", placement);
        }
        if (alternative != null) {
            if (edit.directional())
                alternative.put("floorMarginM", placement == null ?
                        HumanScaleWorktop.floorMargin(candidate) : placement.getBigDecimal("floorM"));
            proposal.put("alternative", alternative);
        }
        return new Review(HumanScaleHandoff.seal(proposal), handoff.getJSONObject("expected"), measured, candidate, worktop);
    }

    private static JSONObject measuredMargins(JSONObject candidate) {
        return new JSONObject().put("floorM", HumanScaleWorktop.floorMargin(candidate))
                .put("obstacleGap", HumanScaleWorktop.obstacleGap(candidate));
    }

    static void verifyApprovedMargins(JSONObject scene, JSONObject proposal) {
        if (proposal.has("minimumMargins") &&
                (!measuredMargins(scene).similar(proposal.getJSONObject("measuredMargins")) || !marginBlock(proposal).isEmpty()))
            throw new IllegalStateException("The worktop placement no longer meets its exact approved margins.");
    }

    record Transfer(JSONObject bundle, List<JSONObject> proposals) {}

    static Transfer parseTransfer(String text) {
        if (text.getBytes(StandardCharsets.UTF_8).length > 16_384)
            throw new IllegalArgumentException("Choose a doorway proposal or comparison up to 16 KiB.");
        var value = new JSONObject(text);
        String format = value.optString("format");
        if (!List.of(COMPARISON_FORMAT, MARGIN_COMPARISON_FORMAT, MARGIN_SEARCH_COMPARISON_FORMAT).contains(format)) {
            check(value);
            if (edit(value).directional() || edit(value).minimums() != null)
                throw new IllegalArgumentException("Import the full worktop comparison for this proposal.");
            return new Transfer(null, List.of(value));
        }
        SpatialScene.keys(value, "format", "proposals", "sha256");
        var options = value.getJSONArray("proposals");
        if (options.isEmpty() || options.length() > 2 || !HumanScaleHandoff.checksumMatches(value))
            throw new IllegalArgumentException("The worktop comparison checksum or placement count is invalid.");
        var proposals = new ArrayList<JSONObject>(options.length());
        for (int i = 0; i < options.length(); i++) {
            var proposal = options.getJSONObject(i);
            check(proposal);
            var edit = edit(proposal);
            if (!format.equals(comparisonFormat(edit)) || edit.minimums() == null && !edit.directional())
                throw new IllegalArgumentException("The worktop comparison format differs from its proposals.");
            proposals.add(proposal);
        }
        return new Transfer(value, proposals);
    }

    static JSONObject comparisonPayload(List<Review> reviews) {
        var primary = reviews.getFirst().proposal();
        var edit = edit(primary);
        if (!edit.directional() && edit.minimums() == null) return primary;
        return HumanScaleHandoff.seal(new JSONObject().put("format", comparisonFormat(edit))
                .put("proposals", new JSONArray(reviews.stream().map(Review::proposal).toList())));
    }

    private static String comparisonFormat(Edit edit) {
        if (edit.searchFarther()) return MARGIN_SEARCH_COMPARISON_FORMAT;
        return edit.minimums() == null ? COMPARISON_FORMAT : MARGIN_COMPARISON_FORMAT;
    }

    static List<Review> verifyTransfer(JSONObject parent, JSONObject handoff, Transfer transfer, Path nativeDir)
            throws Exception {
        if (transfer.bundle() == null) return List.of();
        for (var proposal : transfer.proposals()) bind(handoff, proposal);
        var edit = edit(transfer.proposals().getFirst());
        var requested = new Edit(edit.width(), edit.requestedX() == null ? edit.worktopX() : edit.requestedX(),
                null, false, edit.minimums(), edit.searchFarther());
        var reviews = comparePlacements(parent, handoff, requested, nativeDir);
        if (!comparisonPayload(reviews).getString("sha256").equals(transfer.bundle().getString("sha256")))
            throw new IllegalArgumentException("Fresh native replay differs from the full worktop comparison.");
        return reviews;
    }

    static void check(JSONObject value) {
        SpatialScene.keys(value, "format", "handoffSha256", "sourceSha256", "sourceSceneId", "recipientSceneId",
                "widthM", "worktopXM", "alternative", "minimumMargins", "measuredMargins", "revisedSourceSha256", "measured", "sha256");
        var edit = edit(value);
        if (edit.searchFarther() && edit.minimums() == null)
            throw new IllegalArgumentException("Searching farther needs the original minimum margins.");
        if (edit.directional() && edit.requestedX() == null)
            throw new IllegalArgumentException("A directional proposal needs the original worktop target.");
        if (edit.requestedX() != null) {
            var alternative = value.getJSONObject("alternative");
            if (edit.searchFarther()) {
                checkSearchEvidence(alternative);
                SpatialScene.number(alternative, "floorMarginM", 0, 100);
            } else if (edit.directional()) {
                SpatialScene.keys(alternative, "requestedXM", "occupiedBy", "occupiedLabel", "candidatesChecked", "floorMarginM");
                SpatialScene.number(alternative, "floorMarginM", 0, 100);
            } else {
                SpatialScene.keys(alternative, "requestedXM", "occupiedBy", "occupiedLabel", "candidatesChecked");
            }
            if (!edit.searchFarther() || !alternative.has("requestedShortfall")) {
                SpatialScene.text(alternative, "occupiedBy", 80);
                SpatialScene.text(alternative, "occupiedLabel", 100);
            }
            double checks = SpatialScene.number(alternative, "candidatesChecked", 1, edit.directional() ? SEARCH_STEPS : 2 * SEARCH_STEPS);
            if (checks != Math.rint(checks) || edit.worktopX() == null ||
                    Math.abs(edit.worktopX() - edit.requestedX()) > .50 + EPS ||
                    Math.abs(edit.worktopX() - edit.requestedX()) < EPS)
                throw new IllegalArgumentException("Invalid worktop alternative scope.");
        }
        if (!edit.format().equals(value.getString("format")))
            throw new IllegalArgumentException("Doorway proposal format differs from its declared edit scope.");
        if (edit.minimums() != null) {
            if (edit.worktopX() == null) throw new IllegalArgumentException("A margin proposal needs a worktop position.");
            var measured = value.getJSONObject("measuredMargins");
            SpatialScene.keys(measured, "floorM", "obstacleGap");
            SpatialScene.number(measured, "floorM", 0, 100);
            var gap = measured.getJSONObject("obstacleGap");
            SpatialScene.keys(gap, "lowerBoundM", "partId", "partLabel", "obstacleId", "obstacleLabel");
            SpatialScene.number(gap, "lowerBoundM", 0, 100);
            for (String key : List.of("partId", "obstacleId")) SpatialScene.text(gap, key, 80);
            for (String key : List.of("partLabel", "obstacleLabel")) SpatialScene.text(gap, key, 100);
        } else if (value.has("measuredMargins")) {
            throw new IllegalArgumentException("Measured margins require a matching margin proposal.");
        }
        for (String key : new String[]{"handoffSha256", "sourceSha256", "revisedSourceSha256", "sha256"}) {
            if (!value.getString(key).matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("The doorway proposal checksum is invalid.");
        }
        for (String key : new String[]{"sourceSceneId", "recipientSceneId"}) {
            String id = value.getString(key);
            if (!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException("The doorway proposal identity is invalid.");
        }
        HumanScaleHandoff.shape(value.getJSONObject("measured"));
        if (!HumanScaleHandoff.checksumMatches(value)) throw new IllegalArgumentException("The doorway proposal checksum differs.");
    }

    private static void checkSearchEvidence(JSONObject alternative) {
        SpatialScene.keys(alternative, "requestedXM", "occupiedBy", "occupiedLabel", "requestedShortfall",
                "candidatesChecked", "floorMarginM", "searchChecks", "nearestBelowMinimum");
        if (alternative.has("requestedShortfall")) {
            if (alternative.has("occupiedBy") || alternative.has("occupiedLabel"))
                throw new IllegalArgumentException("The worktop search can only have one reason to begin.");
            SpatialScene.text(alternative, "requestedShortfall", 240);
        }
        double checked = SpatialScene.number(alternative, "searchChecks", 1, SEARCH_STEPS);
        if (checked != Math.rint(checked) || checked < alternative.getDouble("candidatesChecked"))
            throw new IllegalArgumentException("The worktop search count is invalid.");
        if (alternative.has("nearestBelowMinimum")) {
            var closer = alternative.getJSONObject("nearestBelowMinimum");
            SpatialScene.keys(closer, "xM", "reason");
            SpatialScene.number(closer, "xM", -20, 20);
            SpatialScene.text(closer, "reason", 240);
        }
    }

    static Edit edit(JSONObject value) {
        double width = SpatialScene.number(value, "widthM", .60, 2.60);
        Double worktopX = value.has("worktopXM") ? SpatialScene.number(value, "worktopXM", -20, 20) : null;
        Double requested = value.has("alternative") ?
                SpatialScene.number(value.getJSONObject("alternative"), "requestedXM", -20, 20) : null;
        var minimums = value.has("minimumMargins") ? MinimumMargins.read(value.getJSONObject("minimumMargins")) : null;
        boolean directional = DIRECTIONAL_FORMAT.equals(value.optString("format")) || requested != null && minimums != null;
        return new Edit(width, worktopX, requested, directional, minimums, MARGIN_SEARCH_FORMAT.equals(value.optString("format")));
    }

    static void bind(JSONObject handoff, JSONObject proposal) {
        if (!handoff.getString("sha256").equals(proposal.getString("handoffSha256")) ||
                !handoff.getString("sourceSha256").equals(proposal.getString("sourceSha256")) ||
                !handoff.getString("sourceSceneId").equals(proposal.getString("sourceSceneId")) ||
                !HumanScaleHandoff.sceneId(handoff).equals(proposal.getString("recipientSceneId")))
            throw new IllegalArgumentException("This doorway proposal belongs to another handoff or scene.");
    }

    static void compare(Review replay, JSONObject proposal) {
        if (!replay.proposal().getString("sha256").equals(proposal.getString("sha256")))
            throw new IllegalArgumentException("Fresh native replay differs from the proposed revision.");
    }

    static String candidateId(Edit edit, String handoffSha256, String sourceSha256) {
        String identity = edit.format() + ":" + handoffSha256 + ":" + sourceSha256;
        if (edit.requestedX() != null) identity += ":" + metres(edit.requestedX());
        if (edit.minimums() != null)
            identity += ":" + edit.minimums().floorM().toPlainString() + ":" + edit.minimums().obstacleM().toPlainString();
        return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8)).toString();
    }

    static String revisedSource(JSONObject parent, Edit edit) {
        var source = new JSONObject(parent.getString("sourceText"));
        if (!"m".equals(source.getString("units")) || source.has("translationAnimation"))
            throw new IllegalArgumentException("Doorway revisions require a static scene authored in metres.");
        var left = object(source, LEFT);
        var right = object(source, RIGHT);
        var header = object(source, HEADER);
        for (var body : new JSONObject[]{left, right, header}) {
            if (body.has("visualMesh"))
                throw new IllegalArgumentException("Doorway revisions require plain box jambs and header.");
        }
        double original = x(right, "position") - x(right, "size")/2 - x(left, "position") - x(left, "size")/2;
        double delta = edit.width() - original;
        if (Math.abs(delta) < EPS && edit.worktopX() == null)
            throw new IllegalArgumentException("Choose a different doorway width.");
        if (Math.abs(delta) >= EPS) {
            left.getJSONArray("position").put(0, x(left, "position") - delta/2);
            right.getJSONArray("position").put(0, x(right, "position") + delta/2);
            header.getJSONArray("size").put(0, x(header, "size") + delta);
        }
        String title = "Doorway revision · " + metres(edit.width()) + " m";
        if (edit.worktopX() != null) {
            HumanScaleWorktop.relocate(source, edit.worktopX());
            title += " · Worktop X " + metres(edit.worktopX()) + " m";
        }
        source.put("title", title);
        return source.toString();
    }

    private static String metres(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    static JSONObject object(JSONObject scene, String id) {
        for (Object raw : scene.getJSONArray("objects")) {
            var body = (JSONObject) raw;
            if (id.equals(body.getString("sourceId"))) return body;
        }
        throw new IllegalArgumentException("The original doorway geometry is missing.");
    }

    private static double x(JSONObject body, String field) {
        return body.getJSONArray(field).getDouble(0);
    }
}
