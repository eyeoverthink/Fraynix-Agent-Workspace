package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Phase 10: Exposes Fraynix's verified 3D Environment, Floor-Plan, Height-Layer,
 * parametric room builder, and built-in sample library as first-class Agency v2 tools.
 */
final class SpatialAgencyToolsV2 {
    private final Path project;
    private final EnvironmentStore environments;
    private final EnvironmentFloorPlan floorPlans;
    private final EnvironmentHeightLayers heightLayers;
    private final AgencyPermissionPolicy policy;
    private final EventStreamBus eventBus;

    SpatialAgencyToolsV2(Path project,
                         EnvironmentStore environments,
                         EnvironmentFloorPlan floorPlans,
                         EnvironmentHeightLayers heightLayers,
                         AgencyPermissionPolicy policy,
                         EventStreamBus eventBus) {
        this.project = project;
        this.environments = environments;
        this.floorPlans = floorPlans;
        this.heightLayers = heightLayers;
        this.policy = policy;
        this.eventBus = eventBus;
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "env.inspect",
            "spatial",
            "Inspect the active or specified 3D GLB environment (nodes, meshes, markers, size).",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject()
                .put("type", "object")
                .put("properties", new JSONObject()
                    .put("id", new JSONObject().put("type", "string").put("description", "Optional 64-hex environment ID; omits to inspect active environment."))),
            args -> {
                JSONObject req = new JSONObject();
                String id = args.optString("id", "").trim();
                if (!id.isEmpty()) req.put("id", id);
                JSONObject cat = environments.open(req, false);
                if (!cat.has("id")) {
                    return new JSONObject().put("ok", true).put("loaded", false)
                        .put("message", "No 3D environment is currently loaded. Use env.createRoom, env.samplesLoad, or env.importGlb.");
                }
                return new JSONObject().put("ok", true).put("loaded", true).put("environment", cat);
            }
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "env.createRoom",
            "spatial",
            "Generate a verified parametric 3D room GLB with exterior walls, doorways, and optional interior partitions, and activate it in the 3D viewport.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject()
                .put("type", "object")
                .put("properties", new JSONObject()
                    .put("name", new JSONObject().put("type", "string").put("description", "Room label (e.g. studio-6x4)"))
                    .put("widthM", new JSONObject().put("type", "number").put("description", "Room width along X in metres (1.5..40, default 6.0)"))
                    .put("depthM", new JSONObject().put("type", "number").put("description", "Room depth along Z in metres (1.5..40, default 4.5)"))
                    .put("wallHeightM", new JSONObject().put("type", "number").put("description", "Wall height in metres (0.5..12, default 2.6)"))
                    .put("wallThicknessM", new JSONObject().put("type", "number").put("description", "Wall thickness in metres (0.1..0.6, default 0.2)"))
                    .put("cellM", new JSONObject().put("type", "number").put("description", "Grid cell size in metres (0.05..0.5, default 0.1)"))
                    .put("doorways", new JSONObject().put("type", "array").put("description", "Optional doorways: [{wall:'north'|'south'|'east'|'west', offsetM, widthM}]"))
                    .put("partitions", new JSONObject().put("type", "array").put("description", "Optional interior walls: [{axis:'x'|'z', posM, startM, endM, doorwayOffsetM, doorwayWidthM}]"))),
            this::createRoom
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "env.floorplanCut",
            "spatial",
            "Slice the active (or specified) 3D environment GLB horizontally at heightM into a verified 2D floor plan grid and SVG.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject()
                .put("type", "object")
                .put("properties", new JSONObject()
                    .put("id", new JSONObject().put("type", "string").put("description", "Optional environment ID"))
                    .put("heightM", new JSONObject().put("type", "number").put("description", "Cut height in metres (default 1.2)"))
                    .put("cellM", new JSONObject().put("type", "number").put("description", "Grid cell size in metres (default 0.10)"))),
            args -> {
                JSONObject req = new JSONObject()
                    .put("heightM", args.optDouble("heightM", 1.2))
                    .put("cellM", args.optDouble("cellM", 0.10));
                String id = args.optString("id", "").trim();
                if (!id.isEmpty()) req.put("id", id);
                JSONObject cut = floorPlans.section(req);
                return new JSONObject()
                    .put("ok", true)
                    .put("id", cut.getString("id"))
                    .put("heightM", cut.getDouble("heightM"))
                    .put("grid", cut.getJSONObject("plan").getJSONObject("grid"))
                    .put("occupiedCells", cut.getInt("occupiedCells"))
                    .put("closedEdges", cut.getInt("closedEdges"))
                    .put("openEdges", cut.getInt("openEdges"))
                    .put("svgBytes", cut.optString("svg", "").length());
            }
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "env.extrudePlan",
            "spatial",
            "Build and activate a verified 3D room GLB from a workspace floor-plan PNG (with widthM) or fraynix.floor-plan-v1 JSON file.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject()
                .put("type", "object")
                .put("properties", new JSONObject()
                    .put("path", new JSONObject().put("type", "string").put("description", "Workspace path to .png wall mask or .json floor plan"))
                    .put("widthM", new JSONObject().put("type", "number").put("description", "Full PNG width in metres (required for .png)"))
                    .put("wallHeightM", new JSONObject().put("type", "number").put("description", "Extruded wall height in metres (default 2.6)")))
                .put("required", new JSONArray().put("path")),
            args -> {
                Path p = policy.resolveScopedPath(args.getString("path"), false);
                byte[] bytes = Files.readAllBytes(p);
                JSONObject req = new JSONObject()
                    .put("filename", p.getFileName().toString())
                    .put("base64", Base64.getEncoder().encodeToString(bytes))
                    .put("wallHeightM", args.optDouble("wallHeightM", 2.6));
                if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) {
                    if (!args.has("widthM")) throw new IllegalArgumentException("widthM is required for PNG floor plans.");
                    req.put("widthM", args.getDouble("widthM"));
                }
                JSONObject built = floorPlans.build(req);
                environments.activate(new JSONObject().put("id", built.getString("id")));
                publishEnvironmentEvent("extrude_plan", built.getString("id"), p.getFileName().toString());
                return new JSONObject().put("ok", true).put("result", built);
            }
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "env.heightLayers",
            "spatial",
            "Analyze vertical wall/door/window height bands of the active or specified 3D environment GLB.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject()
                .put("type", "object")
                .put("properties", new JSONObject()
                    .put("id", new JSONObject().put("type", "string").put("description", "Optional environment ID"))
                    .put("boundsM", new JSONObject().put("type", "array").put("description", "Ascending cut boundaries in metres, e.g. [0.2, 0.9, 2.0, 2.5]"))
                    .put("cellM", new JSONObject().put("type", "number").put("description", "Cell size in metres (default 0.10)"))),
            args -> {
                JSONObject req = new JSONObject().put("cellM", args.optDouble("cellM", 0.10));
                String id = args.optString("id", "").trim();
                if (id.isEmpty()) {
                    JSONObject active = environments.open(new JSONObject(), false);
                    if (!active.has("id")) throw new IllegalArgumentException("No active 3D environment. Load or create a room first.");
                    id = active.getString("id");
                }
                req.put("id", id);
                JSONArray bounds = args.optJSONArray("boundsM");
                if (bounds == null || bounds.length() < 2) {
                    bounds = new JSONArray().put(0.2).put(0.95).put(2.0).put(2.5);
                }
                req.put("boundsM", bounds);
                JSONObject report = heightLayers.analyze(req);
                report.remove("diagrams");
                return new JSONObject().put("ok", true).put("audit", report);
            }
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "env.importGlb",
            "spatial",
            "Import a verified self-contained binary glTF 2.0 (.glb) file from an allowed workspace folder and activate it.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject()
                .put("type", "object")
                .put("properties", new JSONObject()
                    .put("path", new JSONObject().put("type", "string").put("description", "Path to .glb file inside an allowed workspace root")))
                .put("required", new JSONArray().put("path")),
            args -> {
                Path p = policy.resolveScopedPath(args.getString("path"), false);
                byte[] bytes = Files.readAllBytes(p);
                JSONObject imported = environments.importFile(new JSONObject()
                    .put("filename", p.getFileName().toString())
                    .put("base64", Base64.getEncoder().encodeToString(bytes)));
                environments.activate(new JSONObject().put("id", imported.getString("id")));
                publishEnvironmentEvent("import_glb", imported.getString("id"), p.getFileName().toString());
                return new JSONObject().put("ok", true).put("environment", imported);
            }
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "env.samplesList",
            "spatial",
            "List built-in local sample GLBs, floor-plan masks/JSONs, and desk recording mission files available for instant loading.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject().put("type", "object").put("properties", new JSONObject()),
            args -> listSamples()
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "env.samplesLoad",
            "spatial",
            "Load a built-in sample GLB or floor-plan into the active 3D Environment by sample id.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject()
                .put("type", "object")
                .put("properties", new JSONObject()
                    .put("sampleId", new JSONObject().put("type", "string").put("description", "Sample ID from env.samplesList (e.g. recording-studio, two-room-pavilion, door-window-source, two-room-mask)")))
                .put("required", new JSONArray().put("sampleId")),
            this::loadSample
        ));
    }

    /** Parametric room -> fraynix.floor-plan-v1 -> verified GLB in EnvironmentStore. */
    JSONObject createRoom(JSONObject args) throws Exception {
        String name = args.optString("name", "parametric-room").trim();
        if (name.isEmpty()) name = "parametric-room";
        double widthM = clamp(args.optDouble("widthM", 6.0), 1.5, 40.0);
        double depthM = clamp(args.optDouble("depthM", 4.5), 1.5, 40.0);
        double wallHeightM = clamp(args.optDouble("wallHeightM", 2.6), 0.5, 12.0);
        double cellM = clamp(args.optDouble("cellM", 0.10), 0.05, 0.50);
        double wallThicknessM = clamp(args.optDouble("wallThicknessM", Math.max(0.20, cellM * 2)), cellM, 0.80);

        int cols = Math.max(6, Math.min(512, (int) Math.round(widthM / cellM)));
        int rows = Math.max(6, Math.min(512, (int) Math.round(depthM / cellM)));
        int thick = Math.max(1, Math.min(Math.min(cols, rows) / 3, (int) Math.round(wallThicknessM / cellM)));

        BitSet[] grid = new BitSet[rows];
        for (int z = 0; z < rows; z++) grid[z] = new BitSet(cols);

        // Exterior walls
        for (int t = 0; t < thick; t++) {
            grid[t].set(0, cols);
            grid[rows - 1 - t].set(0, cols);
        }
        for (int z = 0; z < rows; z++) {
            grid[z].set(0, thick);
            grid[z].set(cols - thick, cols);
        }

        // Carve exterior doorways (default: one 1.1m south doorway if none provided)
        JSONArray doorways = args.optJSONArray("doorways");
        if (doorways == null) {
            doorways = new JSONArray().put(new JSONObject()
                .put("wall", "south")
                .put("offsetM", widthM / 2.0)
                .put("widthM", Math.min(1.1, widthM * 0.35)));
        }
        int carvedDoors = 0;
        for (int i = 0; i < doorways.length(); i++) {
            JSONObject d = doorways.optJSONObject(i);
            if (d == null) continue;
            String wall = d.optString("wall", "south").toLowerCase(Locale.ROOT).trim();
            double dWidth = clamp(d.optDouble("widthM", 1.0), cellM * 2, Math.max(widthM, depthM) * 0.6);
            int halfW = Math.max(1, (int) Math.round((dWidth / 2.0) / cellM));
            if ("north".equals(wall) || "south".equals(wall)) {
                double off = d.optDouble("offsetM", widthM / 2.0);
                int cx = (int) Math.round(off / cellM);
                int x0 = Math.max(thick, cx - halfW);
                int x1 = Math.min(cols - thick, cx + halfW);
                if (x1 > x0) {
                    for (int t = 0; t < thick; t++) {
                        int z = "north".equals(wall) ? t : (rows - 1 - t);
                        grid[z].clear(x0, x1);
                    }
                    carvedDoors++;
                }
            } else if ("west".equals(wall) || "east".equals(wall)) {
                double off = d.optDouble("offsetM", depthM / 2.0);
                int cz = (int) Math.round(off / cellM);
                int z0 = Math.max(thick, cz - halfW);
                int z1 = Math.min(rows - thick, cz + halfW);
                if (z1 > z0) {
                    int xStart = "west".equals(wall) ? 0 : (cols - thick);
                    for (int z = z0; z < z1; z++) {
                        grid[z].clear(xStart, xStart + thick);
                    }
                    carvedDoors++;
                }
            }
        }

        // Optional interior partitions
        JSONArray partitions = args.optJSONArray("partitions");
        int partitionCount = 0;
        if (partitions != null) {
            for (int i = 0; i < partitions.length(); i++) {
                JSONObject part = partitions.optJSONObject(i);
                if (part == null) continue;
                String axis = part.optString("axis", "z").toLowerCase(Locale.ROOT).trim();
                if ("z".equals(axis)) {
                    // Wall running along Z at fixed X = posM
                    int px = clampInt((int) Math.round(part.optDouble("posM", widthM / 2.0) / cellM), thick, cols - thick - thick);
                    int z0 = clampInt((int) Math.round(part.optDouble("startM", 0) / cellM), thick, rows - thick);
                    int z1 = clampInt((int) Math.round(part.optDouble("endM", depthM) / cellM), z0 + 1, rows - thick);
                    for (int z = z0; z < z1; z++) grid[z].set(px, Math.min(cols - thick, px + thick));
                    if (part.has("doorwayWidthM") && part.optDouble("doorwayWidthM", 0) > 0) {
                        double dw = clamp(part.optDouble("doorwayWidthM", 1.0), cellM * 2, depthM * 0.6);
                        int cz = (int) Math.round(part.optDouble("doorwayOffsetM", (z0 + z1) * cellM / 2.0) / cellM);
                        int hw = Math.max(1, (int) Math.round((dw / 2.0) / cellM));
                        for (int z = Math.max(z0, cz - hw); z < Math.min(z1, cz + hw); z++) {
                            grid[z].clear(px, Math.min(cols - thick, px + thick));
                        }
                    }
                    partitionCount++;
                } else if ("x".equals(axis)) {
                    // Wall running along X at fixed Z = posM
                    int pz = clampInt((int) Math.round(part.optDouble("posM", depthM / 2.0) / cellM), thick, rows - thick - thick);
                    int x0 = clampInt((int) Math.round(part.optDouble("startM", 0) / cellM), thick, cols - thick);
                    int x1 = clampInt((int) Math.round(part.optDouble("endM", widthM) / cellM), x0 + 1, cols - thick);
                    for (int z = pz; z < Math.min(rows - thick, pz + thick); z++) grid[z].set(x0, x1);
                    if (part.has("doorwayWidthM") && part.optDouble("doorwayWidthM", 0) > 0) {
                        double dw = clamp(part.optDouble("doorwayWidthM", 1.0), cellM * 2, widthM * 0.6);
                        int cx = (int) Math.round(part.optDouble("doorwayOffsetM", (x0 + x1) * cellM / 2.0) / cellM);
                        int hw = Math.max(1, (int) Math.round((dw / 2.0) / cellM));
                        for (int z = pz; z < Math.min(rows - thick, pz + thick); z++) {
                            grid[z].clear(Math.max(x0, cx - hw), Math.min(x1, cx + hw));
                        }
                    }
                    partitionCount++;
                }
            }
        }

        // Serialize as fraynix.floor-plan-v1 JSON
        JSONArray rowsJson = new JSONArray();
        for (int z = 0; z < rows; z++) {
            JSONArray spans = new JSONArray();
            BitSet row = grid[z];
            for (int first = row.nextSetBit(0); first >= 0; first = row.nextSetBit(row.nextClearBit(first))) {
                spans.put(first).put(row.nextClearBit(first));
            }
            rowsJson.put(spans);
        }
        JSONObject planJson = new JSONObject()
            .put("format", "fraynix.floor-plan-v1")
            .put("grid", new JSONObject()
                .put("width", cols)
                .put("depth", rows)
                .put("originXM", 0.0)
                .put("originZM", 0.0)
                .put("cellM", cellM))
            .put("rows", rowsJson);

        byte[] planBytes = planJson.toString().getBytes(StandardCharsets.UTF_8);
        String safeFile = name.replaceAll("[^a-zA-Z0-9._-]", "-") + ".json";
        JSONObject built = floorPlans.build(new JSONObject()
            .put("filename", safeFile)
            .put("base64", Base64.getEncoder().encodeToString(planBytes))
            .put("wallHeightM", wallHeightM));
        environments.activate(new JSONObject().put("id", built.getString("id")));
        publishEnvironmentEvent("create_room", built.getString("id"), name);
        return new JSONObject()
            .put("ok", true)
            .put("id", built.getString("id"))
            .put("name", name)
            .put("widthM", cols * cellM)
            .put("depthM", rows * cellM)
            .put("wallHeightM", wallHeightM)
            .put("cellM", cellM)
            .put("doorwaysCarved", carvedDoors)
            .put("partitionsAdded", partitionCount)
            .put("wallMeshes", built.getInt("wallMeshes"))
            .put("verifiedCells", built.getInt("verifiedCells"))
            .put("occupiedCells", built.getInt("occupiedCells"));
    }

    /** Discovers bundled sample assets from repo docs/readmes or ~/.fraynix-agent-workspace/samples. */
    JSONObject listSamples() {
        Map<String, SampleEntry> catalog = discoverSamples();
        JSONArray items = new JSONArray();
        for (SampleEntry e : catalog.values()) {
            items.put(new JSONObject()
                .put("id", e.id)
                .put("title", e.title)
                .put("kind", e.kind)
                .put("filename", e.path.getFileName().toString())
                .put("path", e.path.toString())
                .put("bytes", e.bytes)
                .put("defaultWidthM", e.defaultWidthM)
                .put("notes", e.notes));
        }
        return new JSONObject().put("ok", true).put("samples", items);
    }

    JSONObject loadSample(JSONObject input) throws Exception {
        String id = input.optString("sampleId", input.optString("id", "")).trim();
        if (id.isEmpty()) throw new IllegalArgumentException("sampleId is required.");
        SampleEntry entry = discoverSamples().get(id);
        if (entry == null) throw new IllegalArgumentException("Unknown sampleId: " + id);

        byte[] bytes = Files.readAllBytes(entry.path);
        String filename = entry.path.getFileName().toString();
        if ("glb".equals(entry.kind)) {
            JSONObject imported = environments.importFile(new JSONObject()
                .put("filename", filename)
                .put("base64", Base64.getEncoder().encodeToString(bytes)));
            environments.activate(new JSONObject().put("id", imported.getString("id")));
            publishEnvironmentEvent("sample_glb", imported.getString("id"), entry.title);
            return new JSONObject().put("ok", true).put("sampleId", id).put("kind", "glb").put("environment", imported);
        }
        if ("floorplan_png".equals(entry.kind) || "floorplan_json".equals(entry.kind)) {
            JSONObject req = new JSONObject()
                .put("filename", filename)
                .put("base64", Base64.getEncoder().encodeToString(bytes))
                .put("wallHeightM", input.optDouble("wallHeightM", 2.6));
            if ("floorplan_png".equals(entry.kind)) {
                req.put("widthM", input.optDouble("widthM", entry.defaultWidthM > 0 ? entry.defaultWidthM : 8.0));
            }
            JSONObject built = floorPlans.build(req);
            environments.activate(new JSONObject().put("id", built.getString("id")));
            publishEnvironmentEvent("sample_floorplan", built.getString("id"), entry.title);
            return new JSONObject().put("ok", true).put("sampleId", id).put("kind", entry.kind).put("result", built);
        }
        if ("desk_setup".equals(entry.kind)) {
            return new JSONObject().put("ok", true).put("sampleId", id).put("kind", "desk_setup")
                .put("filename", filename)
                .put("setup", new JSONObject(new String(bytes, StandardCharsets.UTF_8)));
        }
        return new JSONObject().put("ok", true).put("sampleId", id).put("kind", entry.kind)
            .put("filename", filename).put("path", entry.path.toString()).put("bytes", bytes.length);
    }

    private Map<String, SampleEntry> discoverSamples() {
        List<Path> roots = new ArrayList<>();
        String envRoot = System.getenv("FRAYNIX_REPO_ROOT");
        if (envRoot != null && !envRoot.isBlank()) roots.add(Path.of(envRoot));
        Path cwd = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
        roots.add(cwd);
        if (cwd.getParent() != null) roots.add(cwd.getParent());
        String home = System.getProperty("user.home", "");
        if (!home.isBlank()) {
            roots.add(Path.of(home, ".fraynix-agent-workspace", "samples"));
            roots.add(Path.of(home, "Fraynix-Agent-Workspace"));
        }
        if (project != null && project.getParent() != null && project.getParent().getParent() != null) {
            roots.add(project.getParent().getParent().resolve("samples"));
        }

        Map<String, SampleEntry> out = new LinkedHashMap<>();
        addIfFound(out, roots, "recording-studio", "Recording Studio (Desk Mission GLB)", "glb", 0,
            "Room model for the Edition 263 desk recording mission",
            "1-desk-recording-mission/recording-studio.glb", "docs/readmes/263/recording-studio.glb");
        addIfFound(out, roots, "two-room-pavilion", "Two-Room Pavilion (GLB)", "glb", 0,
            "Clean two-room architecture model with doorway for 2D floor-plan slicing",
            "3-room-glbs/two-room-pavilion.glb", "docs/readmes/260/two-room-pavilion.glb");
        addIfFound(out, roots, "door-window-source", "Door & Window Room (Height Layers GLB)", "glb", 0,
            "Room with doorway and window transitions for vertical height-layer analysis",
            "3-room-glbs/door-window-source.glb", "docs/readmes/262/door-window-source.glb");
        addIfFound(out, roots, "image-workshop", "Workshop Interior (GLB)", "glb", 0,
            "Detailed workshop room model for clearance and inspection workflows",
            "3-room-glbs/image-workshop.glb", "docs/readmes/251/image-workshop.glb");
        addIfFound(out, roots, "two-room-mask", "Two-Room Floor Plan Mask (PNG, 8m)", "floorplan_png", 8.0,
            "8m-wide wall mask PNG ready for Floor plan -> 3D extrusion",
            "2-floor-plans/two-room-mask.png", "docs/readmes/261/two-room-mask.png");
        addIfFound(out, roots, "two-room-plan", "Two-Room Floor Plan Grid (JSON)", "floorplan_json", 8.0,
            "Scaled fraynix.floor-plan-v1 JSON grid",
            "2-floor-plans/two-room-plan.json", "docs/readmes/261/two-room-plan.json");
        addIfFound(out, roots, "studio-setup", "Studio Desk Mission Setup (JSON)", "desk_setup", 0,
            "7 fit + 2 held-out landmarks and calendar availability for recording-studio.glb (anchor frame 8)",
            "1-desk-recording-mission/studio-setup.json", "docs/readmes/263/studio-setup.json");
        addIfFound(out, roots, "studio-observation", "Studio 10s Footage (WebM)", "video", 0,
            "10-second studio clip matching recording-studio.glb and studio-setup.json",
            "1-desk-recording-mission/studio-observation.webm", "docs/readmes/263/studio-observation.webm");
        return out;
    }

    private static void addIfFound(Map<String, SampleEntry> out, List<Path> roots,
                                   String id, String title, String kind, double defaultWidthM, String notes,
                                   String... relPaths) {
        for (Path root : roots) {
            if (root == null) continue;
            for (String rel : relPaths) {
                Path candidate = root.resolve(rel).normalize();
                if (Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) {
                    try {
                        long size = Files.size(candidate);
                        out.put(id, new SampleEntry(id, title, kind, candidate, size, defaultWidthM, notes));
                        return;
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    private void publishEnvironmentEvent(String action, String envId, String label) {
        if (eventBus != null) {
            eventBus.publish("agency.v2.environment", new JSONObject()
                .put("action", action)
                .put("environmentId", envId)
                .put("label", label));
        }
    }

    private static double clamp(double v, double lo, double hi) {
        if (!Double.isFinite(v)) return lo;
        return Math.max(lo, Math.min(hi, v));
    }

    private static int clampInt(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private record SampleEntry(String id, String title, String kind, Path path, long bytes, double defaultWidthM, String notes) {}
}
