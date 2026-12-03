package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Phase 18: Offline NLE Animatic & Multi-Track Cutlist Studio + SHA-256 Production Bundle Packager.
 *
 * Compiles any PrevisStudioV2 project into:
 *  1. An interactive 24fps Multi-Track NLE Animatic Player (V1 Video Beats, V2 Camera Rig,
 *     A1 Dialogue Cues, A2 Procedural Offline WebAudio Foley/SFX) with SMPTE timecode HUD,
 *     real-time audio meter, and 1-click CMX 3600 .edl / JSON export.
 *  2. A SHA-256 signed Multi-Studio & Project NOMAD offline production bundle folder
 *     (previs.json, storyboard.html, cutlist.html, timeline.edl, video-studio-recipe.json,
 *     nomad-production-bible.md, manifest.json) under runtime-v2/bundles/<bundleId>/.
 */
final class CutlistStudioV2 {
    static final String BUNDLE_FORMAT = "fraynix.studio-bundle-v1";
    static final int FPS = 24;

    private final Path bundlesDir;
    private final PrevisStudioV2 previs;
    private final PrevisStudioV2.ArtifactPublisher artifactPublisher;
    private final EventStreamBus eventBus;

    CutlistStudioV2(Path project,
                    PrevisStudioV2 previs,
                    PrevisStudioV2.ArtifactPublisher artifactPublisher,
                    EventStreamBus eventBus) throws IOException {
        this.bundlesDir = project.resolve("runtime-v2").resolve("bundles");
        Files.createDirectories(this.bundlesDir);
        this.previs = previs;
        this.artifactPublisher = artifactPublisher;
        this.eventBus = eventBus;
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "cutlist.compile",
            "previs",
            "Compile a saved 3D Previs project into an interactive 24fps NLE Animatic & Multi-Track Cutlist Studio (V1 Video, V2 Camera, A1 Dialogue, A2 Procedural WebAudio Foley) plus genuine CMX 3600 .edl text, and open it on the Creation Canvas.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"projectId":{"type":"string","description":"Optional previs projectId; omits to use latest saved previs project."},"recipe":{"type":"string","description":"Target studio recipe (cartoon-director, story-short, comic-strip, 8bit, explainer)"},"fps":{"type":"integer","minimum":12,"maximum":60}},"additionalProperties":false}
                """),
            this::compileCutlist
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "studio.exportBundle",
            "previs",
            "Package a saved 3D Previs project into a SHA-256 signed offline Multi-Studio & Project NOMAD production bundle folder containing previs.json, storyboard.html, cutlist.html, timeline.edl, video-studio-recipe.json, nomad-production-bible.md, and manifest.json.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("""
                {"type":"object","properties":{"projectId":{"type":"string","description":"Optional previs projectId; omits to use latest saved previs project."},"recipe":{"type":"string","description":"Target fraymus-video-studio recipe"},"stereo":{"type":"boolean","description":"Render 2-channel stereo foley-mix.wav inside the bundle (default false)."}},"additionalProperties":false}
                """),
            this::exportBundle
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "studio.listBundles",
            "previs",
            "List saved SHA-256 signed offline Multi-Studio & Project NOMAD production bundles.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}"),
            args -> listBundles()
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "studio.verifyBundle",
            "previs",
            "Cryptographically verify every file and the canonical SHA-256 manifest digest inside a saved offline production bundle.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"bundleId\":{\"type\":\"string\"}},\"required\":[\"bundleId\"],\"additionalProperties\":false}"),
            this::verifyBundle
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "studio.exportZip",
            "previs",
            "Verify a SHA-256 production bundle (refusing tampered bundles) and package all 11 files into a deterministic, self-contained portable .zip archive using pure Java ZipOutputStream.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("""
                {"type":"object","properties":{"bundleId":{"type":"string","description":"Optional existing bundleId; omits to export latest previs first."},"projectId":{"type":"string"},"recipe":{"type":"string"},"stereo":{"type":"boolean"}},"additionalProperties":false}
                """),
            this::exportZip
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "studio.importZip",
            "previs",
            "Verify and import a portable Fraynix production .zip archive (enforcing zip-slip guards, per-file SHA-256 checks, and canonical manifest digest verification), restoring both the bundle folder and the editable Previs project onto the Creation Canvas.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("""
                {"type":"object","properties":{"zipPath":{"type":"string","description":"Absolute local path to a portable Fraynix bundle .zip archive."},"restorePrevis":{"type":"boolean","description":"Restore previs.json into PrevisStudioV2 and open on Creation Canvas (default true)."}},"required":["zipPath"],"additionalProperties":false}
                """),
            this::importZip
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "studio.dispatchBundle",
            "previs",
            "Dispatch a saved (or freshly exported) SHA-256 production bundle over loopback (127.0.0.1 only) to running local Project NOMAD FlatNotes (:8085) and fraymus-video-studio (:8790), gracefully preserving offline bundle artifacts when services are stopped.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("""
                {"type":"object","properties":{"bundleId":{"type":"string","description":"Optional existing bundleId; omits to export latest previs first."},"projectId":{"type":"string"},"recipe":{"type":"string"},"flatNotesUrl":{"type":"string","description":"Optional loopback URL (default http://127.0.0.1:8085)"},"videoStudioUrl":{"type":"string","description":"Optional loopback URL (default http://127.0.0.1:8790)"}},"additionalProperties":false}
                """),
            this::dispatchBundle
        ));
    }

    synchronized JSONObject compileCutlist(JSONObject input) throws Exception {
        String projectId = resolveOrCreateProjectId(input);
        String recipe = input == null ? "cartoon-director" : input.optString("recipe", "cartoon-director").trim();
        if (recipe.isEmpty()) recipe = "cartoon-director";
        int fps = input == null ? FPS : Math.max(12, Math.min(60, input.optInt("fps", FPS)));

        JSONObject proj = previs.read(projectId).getJSONObject("project");
        String edl = generateCmx3600Edl(proj, fps);
        JSONObject timeline = buildTimelineJson(proj, recipe, fps);
        String html = renderCutlistStudioHtml(proj, timeline, edl, recipe, fps);
        String sha = WorkspaceFsTools.sha256(html.getBytes(StandardCharsets.UTF_8));

        JSONObject artifact = new JSONObject();
        if (artifactPublisher != null) {
            JSONObject saved = artifactPublisher.publishHtml("Cutlist NLE · " + proj.getString("title"), html);
            if (saved != null) artifact = saved;
        }
        if (eventBus != null) {
            eventBus.publish("agency.v2.cutlist", new JSONObject()
                .put("projectId", projectId)
                .put("title", proj.getString("title"))
                .put("fps", fps)
                .put("shotCount", proj.getJSONArray("shots").length())
                .put("artifactId", artifact.optString("id", ""))
                .put("sha256", sha));
        }

        return new JSONObject()
            .put("ok", true)
            .put("projectId", projectId)
            .put("title", proj.getString("title"))
            .put("recipe", recipe)
            .put("fps", fps)
            .put("totalSec", timeline.getDouble("totalSec"))
            .put("shotCount", proj.getJSONArray("shots").length())
            .put("edl", edl)
            .put("edlSha256", WorkspaceFsTools.sha256(edl.getBytes(StandardCharsets.UTF_8)))
            .put("cutlistSha256", sha)
            .put("timeline", timeline)
            .put("artifact", artifact);
    }

    synchronized JSONObject exportBundle(JSONObject input) throws Exception {
        String projectId = resolveOrCreateProjectId(input);
        String recipe = input == null ? "cartoon-director" : input.optString("recipe", "cartoon-director").trim();
        if (recipe.isEmpty()) recipe = "cartoon-director";
        boolean stereo = input != null && input.optBoolean("stereo", false);

        JSONObject proj = previs.read(projectId).getJSONObject("project");
        String bundleId = "bndl-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID().toString().substring(0, 6);
        Path dir = bundlesDir.resolve(bundleId);
        Files.createDirectories(dir);

        String previsJson = proj.toString(2);
        String storyboardHtml = StoryboardExporterV2.renderStoryboardHtml(proj, recipe);
        String edlText = generateCmx3600Edl(proj, FPS);
        JSONObject timeline = buildTimelineJson(proj, recipe, FPS);
        String cutlistHtml = renderCutlistStudioHtml(proj, timeline, edlText, recipe, FPS);
        JSONObject brief = previs.exportBrief(new JSONObject().put("projectId", projectId).put("recipe", recipe));
        String videoRecipeJson = brief.toString(2);
        String nomadBibleMd = renderNomadProductionBible(proj, timeline, edlText, recipe, bundleId);
        String srtText = generateSrtSubtitles(timeline);
        String csvText = generateShotlistCsv(proj, timeline);
        String blenderPy = generateBlenderAssemblyScript(proj, timeline, FPS);

        JSONObject filesMap = new JSONObject();
        writeBundleFile(dir, "previs.json", previsJson, filesMap);
        writeBundleFile(dir, "storyboard.html", storyboardHtml, filesMap);
        writeBundleFile(dir, "cutlist.html", cutlistHtml, filesMap);
        writeBundleFile(dir, "timeline.edl", edlText, filesMap);
        writeBundleFile(dir, "subtitles.srt", srtText, filesMap);
        writeBundleFile(dir, "shotlist.csv", csvText, filesMap);
        writeBundleFile(dir, "assemble-blender.py", blenderPy, filesMap);
        OfflineAudioRendererV2.RenderedStem wavStem = OfflineAudioRendererV2.synthesizeTimelineWav(timeline, stereo);
        writeBundleBytes(dir, "foley-mix.wav", wavStem.wavBytes, filesMap);
        writeBundleFile(dir, "video-studio-recipe.json", videoRecipeJson, filesMap);
        writeBundleFile(dir, "nomad-production-bible.md", nomadBibleMd, filesMap);

        JSONObject manifestCore = new JSONObject()
            .put("format", BUNDLE_FORMAT)
            .put("bundleId", bundleId)
            .put("projectId", projectId)
            .put("title", proj.getString("title"))
            .put("genre", proj.optString("genre", "film"))
            .put("aspect", proj.optString("aspect", "16:9"))
            .put("recipe", recipe)
            .put("fps", FPS)
            .put("audioChannels", wavStem.channels)
            .put("totalSec", timeline.getDouble("totalSec"))
            .put("shotCount", proj.getJSONArray("shots").length())
            .put("files", filesMap);
        String bundleSha = WorldFrames.hash(manifestCore);

        JSONObject manifest = new JSONObject(manifestCore.toString())
            .put("bundleSha256", bundleSha)
            .put("bundleDir", dir.toAbsolutePath().toString())
            .put("createdAt", Instant.now().toString())
            .put("studioHandoffs", new JSONObject()
                .put("fraymusVideoStudio", "POST http://127.0.0.1:8790/api/render with video-studio-recipe.json")
                .put("projectNomadFlatNotes", "Import nomad-production-bible.md into http://127.0.0.1:8085")
                .put("blenderAssembly", "Run: blender --python assemble-blender.py (auto-loads foley-mix.wav in VSE)")
                .put("nleImport", "Import timeline.edl (CMX 3600, 24fps) + subtitles.srt + shotlist.csv into Blender VSE, DaVinci Resolve, or Kdenlive"));

        Path manifestPath = dir.resolve("manifest.json");
        Path tmp = dir.resolve("manifest." + UUID.randomUUID() + ".tmp");
        Files.writeString(tmp, manifest.toString(2), StandardCharsets.UTF_8);
        Files.move(tmp, manifestPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);

        if (eventBus != null) {
            eventBus.publish("agency.v2.bundle", new JSONObject()
                .put("bundleId", bundleId)
                .put("projectId", projectId)
                .put("title", proj.getString("title"))
                .put("bundleSha256", bundleSha)
                .put("fileCount", filesMap.length()));
        }

        return new JSONObject()
            .put("ok", true)
            .put("bundle", manifest);
    }

    synchronized JSONObject listBundles() throws IOException {
        List<JSONObject> rows = new ArrayList<>();
        if (Files.isDirectory(bundlesDir)) {
            try (Stream<Path> s = Files.list(bundlesDir)) {
                for (Path p : s.filter(Files::isDirectory).toList()) {
                    Path mf = p.resolve("manifest.json");
                    if (Files.isRegularFile(mf)) {
                        try {
                            JSONObject m = new JSONObject(Files.readString(mf, StandardCharsets.UTF_8));
                            String bid = m.optString("bundleId", p.getFileName().toString());
                            Path zipCandidate = bundlesDir.resolve(bid + ".zip");
                            rows.add(new JSONObject()
                                .put("bundleId", bid)
                                .put("projectId", m.optString("projectId", ""))
                                .put("title", m.optString("title", "Untitled"))
                                .put("recipe", m.optString("recipe", ""))
                                .put("shotCount", m.optInt("shotCount", 0))
                                .put("totalSec", m.optDouble("totalSec", 0.0))
                                .put("audioChannels", m.optInt("audioChannels", 1))
                                .put("bundleSha256", m.optString("bundleSha256", ""))
                                .put("bundleDir", p.toAbsolutePath().toString())
                                .put("hasZip", Files.isRegularFile(zipCandidate))
                                .put("zipPath", Files.isRegularFile(zipCandidate) ? zipCandidate.toAbsolutePath().toString() : "")
                                .put("createdAt", m.optString("createdAt", "")));
                        } catch (Exception ignored) { }
                    }
                }
            }
        }
        rows.sort(Comparator.comparing((JSONObject o) -> o.optString("createdAt", "")).reversed());
        JSONArray arr = new JSONArray();
        for (JSONObject r : rows) arr.put(r);
        return new JSONObject().put("ok", true).put("bundles", arr).put("count", arr.length());
    }

    synchronized JSONObject verifyBundle(JSONObject input) throws IOException {
        String bundleId = input == null ? "" : input.optString("bundleId", "").trim();
        if (!bundleId.matches("bndl-[0-9]+-[a-f0-9]{6}")) {
            throw new IllegalArgumentException("Invalid bundleId: " + bundleId);
        }
        Path dir = bundlesDir.resolve(bundleId);
        Path mf = dir.resolve("manifest.json");
        if (!Files.isRegularFile(mf)) throw new IllegalArgumentException("Bundle manifest not found: " + bundleId);
        JSONObject manifest = new JSONObject(Files.readString(mf, StandardCharsets.UTF_8));
        JSONObject filesObj = manifest.optJSONObject("files") != null ? manifest.getJSONObject("files") : new JSONObject();

        List<String> keys = new ArrayList<>(filesObj.keySet());
        Collections.sort(keys);
        JSONArray results = new JSONArray();
        int verifiedFiles = 0;
        int failedFiles = 0;
        for (String name : keys) {
            if (name.contains("/") || name.contains("\\") || name.contains("..")) {
                failedFiles++;
                results.put(new JSONObject().put("file", name).put("status", "invalid_name"));
                continue;
            }
            JSONObject spec = filesObj.getJSONObject(name);
            long expBytes = spec.optLong("bytes", -1L);
            String expSha = spec.optString("sha256", "");
            Path f = dir.resolve(name);
            if (!Files.isRegularFile(f)) {
                failedFiles++;
                results.put(new JSONObject().put("file", name).put("status", "missing")
                    .put("expectedBytes", expBytes).put("expectedSha256", expSha));
                continue;
            }
            byte[] data = Files.readAllBytes(f);
            String actualSha = WorkspaceFsTools.sha256(data);
            boolean sizeOk = (expBytes < 0 || data.length == expBytes);
            boolean shaOk = expSha.equals(actualSha);
            String status = (!shaOk) ? "hash_mismatch" : (!sizeOk ? "size_mismatch" : "ok");
            if ("ok".equals(status)) verifiedFiles++;
            else failedFiles++;
            results.put(new JSONObject()
                .put("file", name)
                .put("status", status)
                .put("expectedBytes", expBytes)
                .put("actualBytes", data.length)
                .put("expectedSha256", expSha)
                .put("actualSha256", actualSha));
        }

        // Canonical manifest digest verification (WorldFrames.hash)
        JSONObject core = new JSONObject()
            .put("format", manifest.optString("format", BUNDLE_FORMAT))
            .put("bundleId", manifest.optString("bundleId", bundleId))
            .put("projectId", manifest.optString("projectId", ""))
            .put("title", manifest.optString("title", ""))
            .put("genre", manifest.optString("genre", "film"))
            .put("aspect", manifest.optString("aspect", "16:9"))
            .put("recipe", manifest.optString("recipe", ""))
            .put("fps", manifest.optInt("fps", FPS))
            .put("totalSec", manifest.optDouble("totalSec", 0.0))
            .put("shotCount", manifest.optInt("shotCount", 0))
            .put("files", filesObj);
        if (manifest.has("audioChannels")) {
            core.put("audioChannels", manifest.getInt("audioChannels"));
        }
        String expectedBundleSha = manifest.optString("bundleSha256", "");
        String actualBundleSha = WorldFrames.hash(core);
        boolean manifestDigestValid = !expectedBundleSha.isEmpty() && expectedBundleSha.equals(actualBundleSha);
        boolean valid = (failedFiles == 0) && manifestDigestValid;

        return new JSONObject()
            .put("ok", true)
            .put("valid", valid)
            .put("bundleId", bundleId)
            .put("title", manifest.optString("title", ""))
            .put("verifiedFiles", verifiedFiles)
            .put("failedFiles", failedFiles)
            .put("totalFiles", keys.size())
            .put("manifestDigestValid", manifestDigestValid)
            .put("expectedBundleSha256", expectedBundleSha)
            .put("actualBundleSha256", actualBundleSha)
            .put("results", results);
    }

    synchronized JSONObject exportZip(JSONObject input) throws Exception {
        String bundleId = input == null ? "" : input.optString("bundleId", "").trim();
        if (bundleId.isEmpty()) {
            JSONObject exp = exportBundle(input == null ? new JSONObject() : input);
            bundleId = exp.getJSONObject("bundle").getString("bundleId");
        }
        JSONObject verification = verifyBundle(new JSONObject().put("bundleId", bundleId));
        if (!verification.getBoolean("valid")) {
            throw new IllegalStateException("Refused to package tampered or incomplete bundle " + bundleId
                + " (failedFiles=" + verification.getInt("failedFiles")
                + ", manifestDigestValid=" + verification.getBoolean("manifestDigestValid") + ")");
        }

        Path dir = bundlesDir.resolve(bundleId);
        JSONObject manifest = new JSONObject(Files.readString(dir.resolve("manifest.json"), StandardCharsets.UTF_8));
        JSONObject filesObj = manifest.getJSONObject("files");
        List<String> names = new ArrayList<>(filesObj.keySet());
        names.add("manifest.json");
        Collections.sort(names);

        long entryTimeMs = 0L;
        try {
            String created = manifest.optString("createdAt", "");
            if (!created.isEmpty()) entryTimeMs = Instant.parse(created).toEpochMilli();
        } catch (Exception ignored) { }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            zos.setLevel(Deflater.DEFAULT_COMPRESSION);
            for (String name : names) {
                Path src = dir.resolve(name);
                byte[] bytes = Files.readAllBytes(src);
                ZipEntry ze = new ZipEntry(bundleId + "/" + name);
                ze.setTime(entryTimeMs);
                zos.putNextEntry(ze);
                zos.write(bytes);
                zos.closeEntry();
            }
        }
        byte[] zipBytes = baos.toByteArray();
        String zipSha = WorkspaceFsTools.sha256(zipBytes);
        String zipFileName = bundleId + ".zip";
        Path zipPath = bundlesDir.resolve(zipFileName);
        Path tmp = bundlesDir.resolve(bundleId + "." + UUID.randomUUID() + ".zip.tmp");
        Files.write(tmp, zipBytes);
        Files.move(tmp, zipPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);

        JSONArray entryArr = new JSONArray();
        for (String name : names) entryArr.put(bundleId + "/" + name);

        JSONObject res = new JSONObject()
            .put("ok", true)
            .put("bundleId", bundleId)
            .put("title", manifest.optString("title", ""))
            .put("zipFileName", zipFileName)
            .put("zipPath", zipPath.toAbsolutePath().toString())
            .put("zipBytes", zipBytes.length)
            .put("zipSha256", zipSha)
            .put("entryCount", names.size())
            .put("entries", entryArr)
            .put("verified", true);

        if (eventBus != null) {
            eventBus.publish("agency.v2.bundle.zip", new JSONObject()
                .put("bundleId", bundleId)
                .put("title", manifest.optString("title", ""))
                .put("zipFileName", zipFileName)
                .put("zipBytes", zipBytes.length)
                .put("zipSha256", zipSha));
        }
        return res;
    }

    /** Phase 24: Cryptographically verifies and imports a portable .zip production archive. */
    synchronized JSONObject importZip(JSONObject input) throws Exception {
        String rawPath = input == null ? "" : input.optString("zipPath", "").trim();
        if (rawPath.isEmpty()) throw new IllegalArgumentException("zipPath is required");
        boolean restorePrevis = input == null || input.optBoolean("restorePrevis", true);
        Path zipFile = Path.of(rawPath).toAbsolutePath().normalize();
        if (!Files.isRegularFile(zipFile)) throw new IllegalArgumentException("ZIP archive not found: " + zipFile);

        final long MAX_TOTAL_BYTES = 32L * 1024L * 1024L;
        final int MAX_ENTRIES = 32;
        long totalBytes = 0L;
        Map<String, byte[]> extracted = new LinkedHashMap<>();

        try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zipFile), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                if (extracted.size() >= MAX_ENTRIES) {
                    throw new IllegalArgumentException("ZIP archive exceeds maximum allowed entry count (" + MAX_ENTRIES + ")");
                }
                String name = entry.getName().replace('\\', '/');
                if (name.startsWith("/") || name.contains("..")) {
                    throw new IllegalArgumentException("Refused unsafe ZIP entry path (zip-slip): " + name);
                }
                // Accept either "<bundleId>/<file>" or flat "<file>"
                String[] parts = name.split("/");
                if (parts.length > 2) {
                    throw new IllegalArgumentException("Refused nested ZIP entry path: " + name);
                }
                String leaf = parts[parts.length - 1];
                if (leaf.isEmpty() || leaf.contains("..")) {
                    throw new IllegalArgumentException("Refused invalid ZIP entry filename: " + name);
                }
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int n;
                while ((n = zis.read(chunk)) > 0) {
                    totalBytes += n;
                    if (totalBytes > MAX_TOTAL_BYTES) {
                        throw new IllegalArgumentException("ZIP archive exceeds 32 MB offline extraction limit");
                    }
                    buf.write(chunk, 0, n);
                }
                extracted.put(leaf, buf.toByteArray());
                zis.closeEntry();
            }
        }

        byte[] manifestBytes = extracted.get("manifest.json");
        if (manifestBytes == null) {
            throw new IllegalArgumentException("ZIP archive is missing manifest.json");
        }
        JSONObject manifest = new JSONObject(new String(manifestBytes, StandardCharsets.UTF_8));
        if (!BUNDLE_FORMAT.equals(manifest.optString("format", ""))) {
            throw new IllegalArgumentException("Unsupported bundle format: " + manifest.optString("format", ""));
        }
        JSONObject filesObj = manifest.optJSONObject("files");
        if (filesObj == null || filesObj.isEmpty()) {
            throw new IllegalArgumentException("Bundle manifest contains no files table");
        }

        // Verify every file's byte length & SHA-256 in memory BEFORE writing anything to disk
        List<String> keys = new ArrayList<>(filesObj.keySet());
        Collections.sort(keys);
        for (String fname : keys) {
            if (fname.contains("/") || fname.contains("\\") || fname.contains("..")) {
                throw new IllegalArgumentException("Unsafe filename in manifest: " + fname);
            }
            byte[] actual = extracted.get(fname);
            if (actual == null) {
                throw new IllegalStateException("Tampered/incomplete ZIP archive: missing file " + fname);
            }
            JSONObject spec = filesObj.getJSONObject(fname);
            long expBytes = spec.optLong("bytes", -1L);
            String expSha = spec.optString("sha256", "");
            if (expBytes >= 0 && actual.length != expBytes) {
                throw new IllegalStateException("Tampered ZIP archive: size mismatch for " + fname);
            }
            String actualSha = WorkspaceFsTools.sha256(actual);
            if (!expSha.equals(actualSha)) {
                throw new IllegalStateException("Tampered ZIP archive: SHA-256 mismatch for " + fname);
            }
        }

        // Verify canonical manifest digest (WorldFrames.hash)
        String rawBundleId = manifest.optString("bundleId", "").trim();
        String expectedSha = manifest.optString("bundleSha256", "").trim();
        JSONObject core = new JSONObject()
            .put("format", manifest.optString("format", BUNDLE_FORMAT))
            .put("bundleId", rawBundleId)
            .put("projectId", manifest.optString("projectId", ""))
            .put("title", manifest.optString("title", ""))
            .put("genre", manifest.optString("genre", "film"))
            .put("aspect", manifest.optString("aspect", "16:9"))
            .put("recipe", manifest.optString("recipe", ""))
            .put("fps", manifest.optInt("fps", FPS))
            .put("totalSec", manifest.optDouble("totalSec", 0.0))
            .put("shotCount", manifest.optInt("shotCount", 0))
            .put("files", filesObj);
        if (manifest.has("audioChannels")) {
            core.put("audioChannels", manifest.getInt("audioChannels"));
        }
        String actualBundleSha = WorldFrames.hash(core);
        if (expectedSha.isEmpty() || !expectedSha.equals(actualBundleSha)) {
            throw new IllegalStateException("Tampered ZIP archive: canonical manifest SHA-256 mismatch");
        }

        // Choose safe destination bundleId (mint fresh ID if already exists locally so nothing is clobbered)
        String destBundleId = rawBundleId.matches("bndl-[0-9]+-[a-f0-9]{6}")
            ? rawBundleId
            : ("bndl-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID().toString().substring(0, 6));
        if (Files.exists(bundlesDir.resolve(destBundleId))) {
            destBundleId = "bndl-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID().toString().substring(0, 6);
        }
        Path destDir = bundlesDir.resolve(destBundleId);
        Files.createDirectories(destDir);
        for (String fname : keys) {
            Files.write(destDir.resolve(fname), extracted.get(fname));
        }

        // Persist updated manifest (with canonical digest preserved if bundleId stayed same, or recomputed for fresh ID)
        JSONObject storedCore = new JSONObject(core.toString()).put("bundleId", destBundleId);
        String storedSha = WorldFrames.hash(storedCore);
        JSONObject storedManifest = new JSONObject(manifest.toString())
            .put("bundleId", destBundleId)
            .put("bundleSha256", storedSha)
            .put("bundleDir", destDir.toAbsolutePath().toString())
            .put("importedFromZip", zipFile.getFileName().toString())
            .put("importedAt", Instant.now().toString());
        Files.writeString(destDir.resolve("manifest.json"), storedManifest.toString(2), StandardCharsets.UTF_8);

        JSONObject restoredPrevis = new JSONObject();
        if (restorePrevis && extracted.containsKey("previs.json")) {
            JSONObject rawProj = new JSONObject(new String(extracted.get("previs.json"), StandardCharsets.UTF_8));
            restoredPrevis = previs.importProject(rawProj);
        }

        JSONObject out = new JSONObject()
            .put("ok", true)
            .put("verified", true)
            .put("bundleId", destBundleId)
            .put("sourceBundleId", rawBundleId)
            .put("title", manifest.optString("title", "Imported Bundle"))
            .put("verifiedFiles", keys.size())
            .put("bundleSha256", storedSha)
            .put("bundleDir", destDir.toAbsolutePath().toString())
            .put("project", restoredPrevis.optJSONObject("project") != null ? restoredPrevis.getJSONObject("project") : new JSONObject())
            .put("artifact", restoredPrevis.optJSONObject("artifact") != null ? restoredPrevis.getJSONObject("artifact") : new JSONObject());

        if (eventBus != null) {
            eventBus.publish("agency.v2.bundle.imported", new JSONObject()
                .put("bundleId", destBundleId)
                .put("title", out.getString("title"))
                .put("verifiedFiles", keys.size())
                .put("projectId", out.getJSONObject("project").optString("projectId", "")));
        }
        return out;
    }

    private String resolveOrCreateProjectId(JSONObject input) throws Exception {
        String projectId = input == null ? "" : input.optString("projectId", "").trim();
        if (!projectId.isEmpty()) return projectId;
        JSONArray projects = previs.list().optJSONArray("projects");
        if (projects != null && !projects.isEmpty()) {
            return projects.getJSONObject(0).getString("projectId");
        }
        JSONObject created = previs.create(new JSONObject()
            .put("title", "Solar Outpost Chase")
            .put("genre", "film")
            .put("aspect", "16:9")
            .put("renderTier", "480p_proxy"));
        return created.getJSONObject("project").getString("projectId");
    }

    private static void writeBundleFile(Path dir, String name, String content, JSONObject filesMap) throws IOException {
        writeBundleBytes(dir, name, content.getBytes(StandardCharsets.UTF_8), filesMap);
    }

    private static void writeBundleBytes(Path dir, String name, byte[] bytes, JSONObject filesMap) throws IOException {
        Files.write(dir.resolve(name), bytes);
        filesMap.put(name, new JSONObject()
            .put("bytes", bytes.length)
            .put("sha256", WorkspaceFsTools.sha256(bytes)));
    }

    synchronized JSONObject dispatchBundle(JSONObject input) throws Exception {
        String bundleId = input == null ? "" : input.optString("bundleId", "").trim();
        JSONObject manifest;
        Path dir;
        if (bundleId.isEmpty()) {
            JSONObject exp = exportBundle(input == null ? new JSONObject() : input);
            manifest = exp.getJSONObject("bundle");
            bundleId = manifest.getString("bundleId");
            dir = Path.of(manifest.getString("bundleDir"));
        } else {
            if (!bundleId.matches("bndl-[0-9]+-[a-f0-9]{6}")) {
                throw new IllegalArgumentException("Invalid bundleId: " + bundleId);
            }
            dir = bundlesDir.resolve(bundleId);
            Path mf = dir.resolve("manifest.json");
            if (!Files.isRegularFile(mf)) throw new IllegalArgumentException("Bundle not found: " + bundleId);
            manifest = new JSONObject(Files.readString(mf, StandardCharsets.UTF_8));
        }

        String flatNotesUrl = sanitizeLoopbackUrl(input == null ? "" : input.optString("flatNotesUrl", ""), "http://127.0.0.1:8085");
        String videoStudioUrl = sanitizeLoopbackUrl(input == null ? "" : input.optString("videoStudioUrl", ""), "http://127.0.0.1:8790");

        String bibleMd = Files.readString(dir.resolve("nomad-production-bible.md"), StandardCharsets.UTF_8);
        String recipeJson = Files.readString(dir.resolve("video-studio-recipe.json"), StandardCharsets.UTF_8);
        String title = manifest.optString("title", "Fraynix Production");

        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(900)).build();

        JSONObject nomadResult = dispatchJsonPost(client, flatNotesUrl + "/api/notes",
            new JSONObject().put("title", "Fraynix Bible · " + title + " (" + bundleId + ")").put("content", bibleMd),
            dir.resolve("nomad-production-bible.md"));

        JSONObject videoResult = dispatchJsonPost(client, videoStudioUrl + "/api/render",
            new JSONObject().put("bundleId", bundleId).put("title", title).put("recipePayload", new JSONObject(recipeJson)),
            dir.resolve("video-studio-recipe.json"));

        JSONObject dispatchReport = new JSONObject()
            .put("ok", true)
            .put("bundleId", bundleId)
            .put("title", title)
            .put("bundleSha256", manifest.optString("bundleSha256", ""))
            .put("bundleDir", dir.toAbsolutePath().toString())
            .put("nomadFlatNotes", nomadResult)
            .put("fraymusVideoStudio", videoResult)
            .put("dispatchedAt", Instant.now().toString());

        if (eventBus != null) {
            eventBus.publish("agency.v2.dispatch", dispatchReport);
        }
        return dispatchReport;
    }

    static String sanitizeLoopbackUrl(String raw, String fallback) {
        String candidate = (raw == null || raw.isBlank()) ? fallback : raw.trim();
        URI uri = URI.create(candidate);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!("http".equals(scheme) || "https".equals(scheme))) {
            throw new IllegalArgumentException("Dispatch URL must use http/https: " + candidate);
        }
        if (!("127.0.0.1".equals(host) || "localhost".equals(host) || "::1".equals(host))) {
            throw new IllegalArgumentException("Refused non-loopback dispatch target: " + candidate);
        }
        return candidate.endsWith("/") ? candidate.substring(0, candidate.length() - 1) : candidate;
    }

    private static JSONObject dispatchJsonPost(HttpClient client, String url, JSONObject body, Path localFallback) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(1200))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
                .build();
            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            boolean ok = resp.statusCode() >= 200 && resp.statusCode() < 300;
            return new JSONObject()
                .put("status", ok ? "dispatched" : "http_" + resp.statusCode())
                .put("httpStatus", resp.statusCode())
                .put("endpoint", url)
                .put("localArtifact", localFallback.toAbsolutePath().toString());
        } catch (Exception e) {
            return new JSONObject()
                .put("status", "offline_saved")
                .put("endpoint", url)
                .put("reason", e.getClass().getSimpleName())
                .put("localArtifact", localFallback.toAbsolutePath().toString());
        }
    }

    static JSONObject buildTimelineJson(JSONObject proj, String recipe, int fps) {
        JSONArray shots = proj.optJSONArray("shots") != null ? proj.getJSONArray("shots") : new JSONArray();
        JSONArray tracks = new JSONArray();
        double cursor = 0.0;
        String[] defaultFoley = { "footsteps_gravel", "whoosh_pass", "dock_ambient_sting", "synth_pulse" };
        for (int i = 0; i < shots.length(); i++) {
            JSONObject s = shots.getJSONObject(i);
            double dur = Math.max(1.0, Math.min(12.0, s.optDouble("durationSec", 5.0)));
            double start = cursor;
            double end = cursor + dur;
            cursor = end;
            String cam = s.optString("camera", "director");
            String notes = s.optString("notes", "Locked blocking segment.");
            String foley = s.optString("foley", defaultFoley[i % defaultFoley.length]);
            String dialogue = s.optString("dialogue", notes);
            tracks.put(new JSONObject()
                .put("index", i + 1)
                .put("title", s.optString("title", "Shot " + (i + 1)))
                .put("camera", cam)
                .put("startSec", round2(start))
                .put("endSec", round2(end))
                .put("durationSec", round2(dur))
                .put("recIn", formatSmpte(start + 3600.0, fps))
                .put("recOut", formatSmpte(end + 3600.0, fps))
                .put("dialogue", dialogue)
                .put("foley", foley)
                .put("notes", notes));
        }
        return new JSONObject()
            .put("title", proj.optString("title", "Untitled Production"))
            .put("recipe", recipe)
            .put("fps", fps)
            .put("totalSec", round2(cursor))
            .put("totalSmpte", formatSmpte(cursor, fps))
            .put("clips", tracks);
    }

    static String generateCmx3600Edl(JSONObject proj, int fps) {
        String title = proj.optString("title", "FRAYNIX_CUT").toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_ -]", "");
        if (title.isEmpty()) title = "FRAYNIX_CUT";
        JSONArray shots = proj.optJSONArray("shots") != null ? proj.getJSONArray("shots") : new JSONArray();
        StringBuilder sb = new StringBuilder();
        sb.append("TITLE: ").append(title).append("\n");
        sb.append("FCM: NON-DROP FRAME\n\n");
        double recCursor = 3600.0; // standard 01:00:00:00 record start
        for (int i = 0; i < shots.length(); i++) {
            JSONObject s = shots.getJSONObject(i);
            double dur = Math.max(1.0, Math.min(12.0, s.optDouble("durationSec", 5.0)));
            String srcIn = formatSmpte(0.0, fps);
            String srcOut = formatSmpte(dur, fps);
            String recIn = formatSmpte(recCursor, fps);
            String recOut = formatSmpte(recCursor + dur, fps);
            recCursor += dur;
            String cam = s.optString("camera", "director").toUpperCase(Locale.ROOT);
            String clipTitle = s.optString("title", "Shot " + (i + 1)).replace('\n', ' ');
            sb.append(String.format(Locale.US, "%03d  AX       V     C        %s %s %s %s\n",
                i + 1, srcIn, srcOut, recIn, recOut));
            sb.append("* FROM CLIP NAME: ").append(clipTitle).append(" [").append(cam).append("]\n");
            String notes = s.optString("notes", "").replace('\n', ' ').trim();
            if (!notes.isEmpty()) {
                sb.append("* COMMENT: ").append(notes).append("\n");
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    static String formatSmpte(double seconds, int fps) {
        long totalFrames = Math.max(0L, Math.round(seconds * fps));
        long ff = totalFrames % fps;
        long totalSec = totalFrames / fps;
        long ss = totalSec % 60;
        long mm = (totalSec / 60) % 60;
        long hh = totalSec / 3600;
        return String.format(Locale.US, "%02d:%02d:%02d:%02d", hh, mm, ss, ff);
    }

    static String formatSrtTime(double seconds) {
        long msTotal = Math.max(0L, Math.round(seconds * 1000.0));
        long ms = msTotal % 1000;
        long sTotal = msTotal / 1000;
        long ss = sTotal % 60;
        long mm = (sTotal / 60) % 60;
        long hh = sTotal / 3600;
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hh, mm, ss, ms);
    }

    static String generateSrtSubtitles(JSONObject timeline) {
        JSONArray clips = timeline.optJSONArray("clips") != null ? timeline.getJSONArray("clips") : new JSONArray();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < clips.length(); i++) {
            JSONObject c = clips.getJSONObject(i);
            String line = c.optString("dialogue", c.optString("notes", c.optString("title", "Beat " + (i + 1)))).trim();
            sb.append(i + 1).append("\n")
                .append(formatSrtTime(c.optDouble("startSec", 0.0)))
                .append(" --> ")
                .append(formatSrtTime(c.optDouble("endSec", 5.0))).append("\n")
                .append(line).append("\n\n");
        }
        return sb.toString();
    }

    static String generateShotlistCsv(JSONObject proj, JSONObject timeline) {
        JSONArray clips = timeline.optJSONArray("clips") != null ? timeline.getJSONArray("clips") : new JSONArray();
        StringBuilder sb = new StringBuilder();
        sb.append("Beat,Title,Camera,StartSec,EndSec,DurationSec,RecIn,RecOut,Foley,Dialogue,Notes\n");
        for (int i = 0; i < clips.length(); i++) {
            JSONObject c = clips.getJSONObject(i);
            sb.append(c.optInt("index", i + 1)).append(",")
                .append(csvEsc(c.optString("title", ""))).append(",")
                .append(csvEsc(c.optString("camera", "director"))).append(",")
                .append(String.format(Locale.US, "%.2f", c.optDouble("startSec", 0.0))).append(",")
                .append(String.format(Locale.US, "%.2f", c.optDouble("endSec", 0.0))).append(",")
                .append(String.format(Locale.US, "%.2f", c.optDouble("durationSec", 0.0))).append(",")
                .append(csvEsc(c.optString("recIn", ""))).append(",")
                .append(csvEsc(c.optString("recOut", ""))).append(",")
                .append(csvEsc(c.optString("foley", ""))).append(",")
                .append(csvEsc(c.optString("dialogue", ""))).append(",")
                .append(csvEsc(c.optString("notes", ""))).append("\n");
        }
        return sb.toString();
    }

    private static String csvEsc(String s) {
        String v = s == null ? "" : s.replace("\r", " ").replace("\n", " ");
        if (v.contains(",") || v.contains("\"")) {
            return "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }

    static String generateBlenderAssemblyScript(JSONObject proj, JSONObject timeline, int fps) {
        JSONObject env = proj.optJSONObject("environment") != null ? proj.getJSONObject("environment") : new JSONObject();
        double w = env.optDouble("widthM", 12.0);
        double d = env.optDouble("depthM", 8.0);
        JSONArray props = env.optJSONArray("props") != null ? env.getJSONArray("props") : new JSONArray();
        JSONArray cast = proj.optJSONArray("cast") != null ? proj.getJSONArray("cast") : new JSONArray();
        JSONArray shots = proj.optJSONArray("shots") != null ? proj.getJSONArray("shots") : new JSONArray();
        StringBuilder py = new StringBuilder();
        py.append("# Fraynix Agent Workspace — Offline Blender 3.x/4.x Scene & VSE Assembly Script\n");
        py.append("# Run via: blender --python assemble-blender.py\n");
        py.append("import bpy, os\n\n");
        py.append("bpy.ops.wm.read_factory_settings(use_empty=True)\n");
        py.append("scene = bpy.context.scene\n");
        py.append("scene.render.fps = ").append(fps).append("\n");
        py.append("scene.frame_start = 1\n");
        int endFrame = Math.max(24, (int) Math.round(timeline.optDouble("totalSec", 10.0) * fps));
        py.append("scene.frame_end = ").append(endFrame).append("\n\n");
        py.append("# Floor Stage\n");
        py.append(String.format(Locale.US, "bpy.ops.mesh.primitive_plane_add(size=1.0, location=(%.2f, %.2f, 0.0))\n", w / 2.0, d / 2.0));
        py.append(String.format(Locale.US, "floor = bpy.context.active_object; floor.name = 'Stage_Floor'; floor.scale = (%.2f, %.2f, 1.0)\n\n", w, d));
        py.append("# Props\n");
        for (int i = 0; i < props.length(); i++) {
            JSONObject p = props.getJSONObject(i);
            String pname = p.optString("name", "Prop_" + i).replace("'", "");
            py.append(String.format(Locale.US,
                "bpy.ops.mesh.primitive_cube_add(size=1.0, location=(%.2f, %.2f, %.2f))\n" +
                "obj = bpy.context.active_object; obj.name = '%s'; obj.scale = (%.2f, %.2f, %.2f)\n",
                p.optDouble("x", 2.0), p.optDouble("z", 2.0), p.optDouble("h", 1.0) / 2.0,
                pname, p.optDouble("w", 1.0), p.optDouble("d", 1.0), p.optDouble("h", 1.0)));
        }
        py.append("\n# Pillar Cast Actors\nactors = {}\n");
        for (int i = 0; i < cast.length(); i++) {
            JSONObject a = cast.getJSONObject(i);
            String aid = a.optString("id", "actor_" + i).replace("'", "");
            String aname = a.optString("name", aid).replace("'", "");
            double h = a.optDouble("heightM", 1.75);
            py.append(String.format(Locale.US,
                "bpy.ops.mesh.primitive_cylinder_add(radius=0.28, depth=%.2f, location=(1.0, 1.0, %.2f))\n" +
                "act = bpy.context.active_object; act.name = '%s'; actors['%s'] = act\n",
                h, h / 2.0, aname, aid));
        }
        py.append("\n# 24fps Keyframed Blocking & Timeline Camera Markers\n");
        int fCursor = 1;
        for (int i = 0; i < shots.length(); i++) {
            JSONObject s = shots.getJSONObject(i);
            int fDur = Math.max(fps, (int) Math.round(s.optDouble("durationSec", 5.0) * fps));
            int fEnd = fCursor + fDur;
            String mName = ("B" + (i + 1) + "_" + s.optString("camera", "director")).replace("'", "");
            py.append(String.format(Locale.US, "scene.timeline_markers.new('%s', frame=%d)\n", mName, fCursor));
            JSONArray moves = s.optJSONArray("actorMoves");
            if (moves != null) {
                for (int m = 0; m < moves.length(); m++) {
                    JSONObject mv = moves.getJSONObject(m);
                    String aid = mv.optString("actorId", "").replace("'", "");
                    JSONArray from = mv.optJSONArray("from");
                    JSONArray to = mv.optJSONArray("to");
                    if (from != null && to != null && from.length() >= 2 && to.length() >= 2) {
                        py.append(String.format(Locale.US,
                            "if '%s' in actors:\n" +
                            "    a = actors['%s']\n" +
                            "    a.location.x, a.location.y = %.2f, %.2f; a.keyframe_insert('location', frame=%d)\n" +
                            "    a.location.x, a.location.y = %.2f, %.2f; a.keyframe_insert('location', frame=%d)\n",
                            aid, aid, from.getDouble(0), from.getDouble(1), fCursor, to.getDouble(0), to.getDouble(1), fEnd));
                    }
                }
            }
            fCursor = fEnd;
        }
        py.append("\n# Attach offline foley-mix.wav in Blender VSE if present\n");
        py.append("wav_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'foley-mix.wav')\n");
        py.append("if os.path.isfile(wav_path):\n");
        py.append("    scene.sequence_editor_create()\n");
        py.append("    scene.sequence_editor.sequences.new_sound('Fraynix_Foley', wav_path, channel=1, frame_start=1)\n");
        py.append("print('Fraynix Blender assembly complete:', scene.frame_end, 'frames')\n");
        return py.toString();
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    static String renderNomadProductionBible(JSONObject proj, JSONObject timeline, String edl, String recipe, String bundleId) {
        StringBuilder md = new StringBuilder();
        md.append("# Production Bible — ").append(proj.optString("title", "Untitled Production")).append("\n\n");
        md.append("- **Bundle ID**: `").append(bundleId).append("`\n");
        md.append("- **Previs Project ID**: `").append(proj.optString("projectId", "")).append("`\n");
        md.append("- **Genre / Aspect / Tier**: `").append(proj.optString("genre", "film"))
            .append("` · `").append(proj.optString("aspect", "16:9"))
            .append("` · `").append(proj.optString("renderTier", "480p_proxy")).append("`\n");
        md.append("- **Target Video Studio Recipe**: `").append(recipe).append("`\n");
        md.append("- **Runtime**: `").append(String.format(Locale.US, "%.1fs", timeline.optDouble("totalSec", 0.0)))
            .append("` (`").append(timeline.optString("totalSmpte", "00:00:00:00")).append("` @ ")
            .append(timeline.optInt("fps", FPS)).append("fps)\n\n");

        md.append("## Pillar Cast Sheet\n\n");
        JSONArray cast = proj.optJSONArray("cast") != null ? proj.getJSONArray("cast") : new JSONArray();
        for (int i = 0; i < cast.length(); i++) {
            JSONObject c = cast.getJSONObject(i);
            md.append("- **").append(c.optString("name", c.optString("id", "Actor"))).append("** (`")
                .append(c.optString("role", "actor")).append("`, ")
                .append(String.format(Locale.US, "%.2fm", c.optDouble("heightM", 1.7)))
                .append(", color `").append(c.optString("color", "#2dd4bf")).append("`)\n");
        }

        md.append("\n## Multi-Track Shot Cutlist\n\n");
        md.append("| # | Beat | Camera | Rec In | Rec Out | Foley Cue | Notes |\n");
        md.append("| --- | --- | --- | --- | --- | --- | --- |\n");
        JSONArray clips = timeline.optJSONArray("clips") != null ? timeline.getJSONArray("clips") : new JSONArray();
        for (int i = 0; i < clips.length(); i++) {
            JSONObject cl = clips.getJSONObject(i);
            md.append("| ").append(cl.optInt("index", i + 1))
                .append(" | ").append(cl.optString("title", "").replace("|", "/"))
                .append(" | `").append(cl.optString("camera", "director"))
                .append("` | `").append(cl.optString("recIn", ""))
                .append("` | `").append(cl.optString("recOut", ""))
                .append("` | `").append(cl.optString("foley", ""))
                .append("` | ").append(cl.optString("notes", "").replace("|", "/")).append(" |\n");
        }

        md.append("\n## CMX 3600 Edit Decision List (`timeline.edl`)\n\n```text\n")
            .append(edl.trim()).append("\n```\n");
        return md.toString();
    }

    static String renderCutlistStudioHtml(JSONObject proj, JSONObject timeline, String edl, String recipe, int fps) {
        String title = esc(proj.optString("title", "Untitled Production"));
        String safeProjJson = proj.toString().replace("</", "<\\/");
        String safeTimelineJson = timeline.toString().replace("</", "<\\/");
        String safeEdlJson = JSONObject.quote(edl).replace("</", "<\\/");

        return """
            <!doctype html>
            <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>NLE Cutlist Studio ·\s""" + title + """
            </title>
            <style>
            *{box-sizing:border-box}
            body{margin:0;background:#0b131b;color:#e7f2f6;font:13px/1.4 system-ui;display:flex;flex-direction:column;height:100vh;overflow:hidden}
            header{display:flex;align-items:center;justify-content:space-between;gap:10px;padding:10px 16px;background:#111d29;border-bottom:1px solid #22384b;flex-wrap:wrap}
            header h1{margin:0;font-size:15px;color:#9be4d3}
            .pills{display:flex;gap:7px;align-items:center;flex-wrap:wrap}
            .pill{padding:3px 9px;border-radius:99px;background:#172a3a;border:1px solid #2a495e;color:#9be4d3;font-size:11.5px;font-weight:600}
            button{background:#182c3d;color:#e7f2f6;border:1px solid #2c4c63;border-radius:7px;padding:5px 11px;cursor:pointer;font:600 12px system-ui}
            button:hover{background:#203c52}
            button.primary{background:#197367;border-color:#29a495;color:#fff}
            button.active{background:#235e78;border-color:#5cc6e8}
            .top-split{display:grid;grid-template-columns:1.55fr 1fr;gap:10px;padding:10px 14px;flex:1;min-height:0}
            .monitor-card{background:#091017;border:1px solid #22384b;border-radius:10px;display:flex;flex-direction:column;overflow:hidden}
            .mon-head{display:flex;justify-content:space-between;align-items:center;padding:6px 10px;background:#111d29;border-bottom:1px solid #1e3344;font-size:11.5px}
            .tc{font-family:ui-monospace,Consolas,monospace;color:#fcd34d;font-weight:700;font-size:13px;letter-spacing:.05em}
            #stage{width:100%;flex:1;display:block;min-height:0}
            .subtitle-bar{padding:7px 12px;background:#0e1923;border-top:1px solid #1d3142;color:#d6f5ec;font-size:12px;display:flex;justify-content:space-between;align-items:center;gap:10px}
            .meter-wrap{display:flex;align-items:center;gap:6px;font-size:11px;color:#8cb0c2}
            .meter{width:76px;height:8px;background:#142330;border-radius:99px;overflow:hidden;border:1px solid #243e52}
            .meter-fill{height:100%;width:22%;background:linear-gradient(90deg,#2dd4bf,#fcd34d,#fb7185);transition:width 80ms linear}
            .inspector{background:#111d29;border:1px solid #22384b;border-radius:10px;padding:10px 12px;display:flex;flex-direction:column;gap:8px;overflow:auto}
            .inspector h2{margin:0;font-size:12.5px;color:#9be4d3;text-transform:uppercase;letter-spacing:.04em}
            .cue-field{display:flex;flex-direction:column;gap:3px}
            .cue-field label{font-size:11px;color:#8eb1c4}
            .cue-field input,.cue-field select{background:#0b141c;color:#e7f2f6;border:1px solid #274055;border-radius:6px;padding:5px 8px;font:12px system-ui}
            .edl-box{background:#081017;border:1px solid #1e3244;border-radius:7px;padding:8px;font:11px/1.35 ui-monospace,Consolas,monospace;color:#a9d8cc;white-space:pre;overflow:auto;flex:1;min-height:90px}
            .timeline-dock{background:#101b26;border-top:1px solid #243c50;padding:8px 14px 10px;display:flex;flex-direction:column;gap:6px}
            .transport{display:flex;align-items:center;gap:8px;flex-wrap:wrap}
            .tracks{position:relative;display:flex;flex-direction:column;gap:5px;padding:6px 0;user-select:none}
            .track-row{display:grid;grid-template-columns:86px 1fr;align-items:center;gap:8px}
            .track-label{font-size:11px;font-weight:700;color:#8eb4c7;text-align:right;padding-right:4px}
            .track-lane{position:relative;height:28px;background:#0a121a;border:1px solid #1f3344;border-radius:6px;display:flex;overflow:hidden;cursor:pointer}
            .clip{height:100%;padding:0 8px;display:flex;align-items:center;justify-content:space-between;font-size:11px;font-weight:600;border-right:1px solid #0b131b;overflow:hidden;white-space:nowrap;text-overflow:ellipsis}
            .clip.v1{background:#194b54;color:#d6faf2}.clip.v1.sel{background:#1f776a;outline:1.5px solid #9be4d3;outline-offset:-1.5px}
            .clip.v2{background:#1e3554;color:#bae6fd}
            .clip.a1{background:#3b2d54;color:#e9d5ff}
            .clip.a2{background:#4d3519;color:#fde68a}
            .playhead{position:absolute;top:0;bottom:0;left:94px;width:2px;background:#fb7185;pointer-events:none;box-shadow:0 0 8px #fb7185}
            </style></head><body>
            <header>
              <h1>Offline NLE Animatic &amp; Cutlist Studio ·\s""" + title + """
              </h1>
              <div class="pills">
                <span class="pill">""" + fps + " FPS" + """
                </span>
                <span class="pill">""" + esc(proj.optString("aspect", "16:9")) + """
                </span>
                <span class="pill">Recipe:\s""" + esc(recipe) + """
                </span>
                <span id="dirty-pill" class="pill" style="display:none;background:#4d2f12;border-color:#f59e0b;color:#fde68a">Unsaved cue edits · click Save Canvas</span>
                <button id="btn-rec-mux" class="primary">Record Muxed WebM</button>
                <button id="btn-edl">Export CMX 3600 .edl</button>
                <button id="btn-srt">Export .srt</button>
                <button id="btn-json">Export JSON</button>
              </div>
            </header>
            <script id="fraynix-live-state" type="application/json">{}</script>
            <section class="top-split">
              <div class="monitor-card">
                <div class="mon-head">
                  <span id="mon-shot">BEAT 1 · DIRECTOR</span>
                  <span id="mon-tc" class="tc">01:00:00:00</span>
                </div>
                <canvas id="stage" width="800" height="390"></canvas>
                <div class="subtitle-bar">
                  <span id="sub-line">Ready</span>
                  <div class="meter-wrap"><span>FOLEY</span><div class="meter"><div id="vu-fill" class="meter-fill"></div></div></div>
                </div>
              </div>
              <aside class="inspector">
                <h2>Selected Beat Cue Inspector</h2>
                <div class="cue-field"><label>Dialogue / Narration Line</label><input id="inp-dialogue" type="text"></div>
                <div class="cue-field"><label>Procedural Offline Foley SFX</label>
                  <select id="sel-foley">
                    <option value="footsteps_gravel">Footsteps (Gravel / Alley)</option>
                    <option value="whoosh_pass">Camera Whoosh / Pass</option>
                    <option value="dock_ambient_sting">Dock Harbor Sting</option>
                    <option value="synth_pulse">Tension Synth Pulse</option>
                    <option value="alarm_klaxon">Sci-Fi Alarm Klaxon</option>
                    <option value="rain_ambience">Rain &amp; Window Ambience</option>
                    <option value="door_slam">Heavy Airlock / Door Slam</option>
                    <option value="crowd_murmur">Market / Cafe Crowd Murmur</option>
                  </select>
                </div>
                <div style="display:flex;gap:6px">
                  <button id="btn-audition">Audition Foley SFX</button>
                  <button id="btn-mute">Audio: ON</button>
                </div>
                <h2>CMX 3600 EDL Preview</h2>
                <pre id="edl-pre" class="edl-box"></pre>
              </aside>
            </section>
            <section class="timeline-dock">
              <div class="transport">
                <button id="btn-play" class="primary">Play Animatic</button>
                <button id="btn-prev">Prev Beat</button>
                <button id="btn-next">Next Beat</button>
                <span id="dur-label" style="margin-left:auto;color:#93b6c9;font-size:12px"></span>
              </div>
              <div class="tracks" id="tracks-wrap">
                <div class="track-row"><div class="track-label">V1 VIDEO</div><div class="track-lane" id="lane-v1"></div></div>
                <div class="track-row"><div class="track-label">V2 CAMERA</div><div class="track-lane" id="lane-v2"></div></div>
                <div class="track-row"><div class="track-label">A1 DIALOGUE</div><div class="track-lane" id="lane-a1"></div></div>
                <div class="track-row"><div class="track-label">A2 FOLEY</div><div class="track-lane" id="lane-a2"></div></div>
                <div class="playhead" id="playhead"></div>
              </div>
            </section>
            <script>
            const P = """ + safeProjJson + """
            ;
            const TL = """ + safeTimelineJson + """
            ;
            const EDL_TEXT = """ + safeEdlJson + """
            ;
            const FPS = """ + fps + """
            ;
            const canvas = document.getElementById('stage');
            const ctx = canvas.getContext('2d');
            const edlPre = document.getElementById('edl-pre');
            const inpDialogue = document.getElementById('inp-dialogue');
            const selFoley = document.getElementById('sel-foley');
            const vuFill = document.getElementById('vu-fill');
            let playSec = 1.6;
            let playing = false;
            let muted = false;
            let lastTs = 0;
            let lastBeatTriggered = -1;
            let audioCtx = null;
            let mediaDest = null;

            function smpte(sec) {
              const tf = Math.max(0, Math.round((sec + 3600) * FPS));
              const ff = tf % FPS, s = Math.floor(tf / FPS);
              const pad = n => String(n).padStart(2, '0');
              return `${pad(Math.floor(s/3600))}:${pad(Math.floor((s%3600)/60))}:${pad(s%60)}:${pad(ff)}`;
            }

            function activeClipIdx() {
              for (let i = 0; i < TL.clips.length; i++) {
                if (playSec >= TL.clips[i].startSec && playSec < TL.clips[i].endSec) return i;
              }
              return Math.max(0, TL.clips.length - 1);
            }

            function ensureAudio() {
              audioCtx = audioCtx || new (window.AudioContext || window.webkitAudioContext)();
              if (audioCtx.state === 'suspended') { audioCtx.resume().catch(() => {}); }
              mediaDest = mediaDest || audioCtx.createMediaStreamDestination();
              return audioCtx;
            }

            function triggerFoley(kind) {
              if (muted) return;
              try {
                const ctxA = ensureAudio();
                const now = ctxA.currentTime;
                const osc = ctxA.createOscillator();
                const gain = ctxA.createGain();
                if (kind === 'footsteps_gravel') {
                  osc.type = 'triangle'; osc.frequency.setValueAtTime(110, now); osc.frequency.exponentialRampToValueAtTime(48, now + 0.14);
                  gain.gain.setValueAtTime(0.22, now); gain.gain.exponentialRampToValueAtTime(0.001, now + 0.16);
                } else if (kind === 'whoosh_pass') {
                  osc.type = 'sawtooth'; osc.frequency.setValueAtTime(220, now); osc.frequency.exponentialRampToValueAtTime(520, now + 0.25);
                  gain.gain.setValueAtTime(0.14, now); gain.gain.exponentialRampToValueAtTime(0.001, now + 0.28);
                } else if (kind === 'dock_ambient_sting') {
                  osc.type = 'sine'; osc.frequency.setValueAtTime(196, now); osc.frequency.linearRampToValueAtTime(146.8, now + 0.45);
                  gain.gain.setValueAtTime(0.18, now); gain.gain.exponentialRampToValueAtTime(0.001, now + 0.48);
                } else if (kind === 'alarm_klaxon') {
                  osc.type = 'sawtooth'; osc.frequency.setValueAtTime(660, now); osc.frequency.linearRampToValueAtTime(440, now + 0.35);
                  gain.gain.setValueAtTime(0.18, now); gain.gain.exponentialRampToValueAtTime(0.001, now + 0.38);
                } else if (kind === 'door_slam') {
                  osc.type = 'triangle'; osc.frequency.setValueAtTime(92, now); osc.frequency.exponentialRampToValueAtTime(28, now + 0.24);
                  gain.gain.setValueAtTime(0.32, now); gain.gain.exponentialRampToValueAtTime(0.001, now + 0.26);
                } else if (kind === 'rain_ambience' || kind === 'crowd_murmur') {
                  osc.type = 'sine'; osc.frequency.setValueAtTime(kind === 'rain_ambience' ? 420 : 185, now);
                  gain.gain.setValueAtTime(0.09, now); gain.gain.exponentialRampToValueAtTime(0.001, now + 0.42);
                } else {
                  osc.type = 'square'; osc.frequency.setValueAtTime(330, now); osc.frequency.exponentialRampToValueAtTime(165, now + 0.2);
                  gain.gain.setValueAtTime(0.12, now); gain.gain.exponentialRampToValueAtTime(0.001, now + 0.22);
                }
                osc.connect(gain); gain.connect(ctxA.destination); if (mediaDest) gain.connect(mediaDest);
                osc.start(now); osc.stop(now + 0.5);
              } catch {}
            }

            function renderLanes() {
              const total = Math.max(1, TL.totalSec);
              const idx = activeClipIdx();
              const lanes = { v1: document.getElementById('lane-v1'), v2: document.getElementById('lane-v2'), a1: document.getElementById('lane-a1'), a2: document.getElementById('lane-a2') };
              Object.values(lanes).forEach(el => el.replaceChildren());
              TL.clips.forEach((c, i) => {
                const pct = ((c.durationSec / total) * 100).toFixed(3) + '%';
                const mk = (cls, text) => {
                  const d = document.createElement('div');
                  d.className = 'clip ' + cls + (i === idx && cls === 'v1' ? ' sel' : '');
                  d.style.width = pct;
                  d.textContent = text;
                  d.onclick = () => { playSec = c.startSec + 0.05; syncInspector(); draw(); };
                  return d;
                };
                lanes.v1.append(mk('v1', `${i+1}. ${c.title} (${c.durationSec}s)`));
                lanes.v2.append(mk('v2', String(c.camera || 'director').toUpperCase()));
                lanes.a1.append(mk('a1', c.dialogue || c.notes));
                lanes.a2.append(mk('a2', 'SFX · ' + c.foley));
              });
              const laneW = lanes.v1.getBoundingClientRect().width || 600;
              document.getElementById('playhead').style.left = (94 + Math.min(1, playSec / total) * laneW) + 'px';
              document.getElementById('dur-label').textContent = `${playSec.toFixed(1)}s / ${TL.totalSec.toFixed(1)}s · ${TL.clips.length} beats · ${FPS}fps`;
            }

            function syncInspector() {
              const c = TL.clips[activeClipIdx()];
              if (!c) return;
              inpDialogue.value = c.dialogue || '';
              selFoley.value = c.foley || 'footsteps_gravel';
            }

            function draw() {
              const idx = activeClipIdx();
              const clip = TL.clips[idx] || TL.clips[0];
              const shot = P.shots[idx] || P.shots[0];
              const localT = clip ? Math.max(0, Math.min(1, (playSec - clip.startSec) / Math.max(0.1, clip.durationSec))) : 0;
              const W = canvas.width, H = canvas.height;
              ctx.fillStyle = '#091119'; ctx.fillRect(0, 0, W, H);
              // Subtle 16:9 rule-of-thirds viewfinder guides
              ctx.strokeStyle = 'rgba(155,228,211,0.09)'; ctx.lineWidth = 1;
              for (let g = 1; g <= 2; g++) {
                ctx.beginPath(); ctx.moveTo(W*g/3, 0); ctx.lineTo(W*g/3, H); ctx.stroke();
                ctx.beginPath(); ctx.moveTo(0, H*g/3); ctx.lineTo(W, H*g/3); ctx.stroke();
              }
              const ew = P.environment?.widthM || 12, ed = P.environment?.depthM || 8;
              const pad = 42, sc = Math.min((W - pad*2)/ew, (H - pad*2)/ed);
              const ox = (W - ew*sc)/2, oz = (H - ed*sc)/2;
              ctx.strokeStyle = '#254257'; ctx.lineWidth = 1.5; ctx.strokeRect(ox, oz, ew*sc, ed*sc);
              for (const pr of (P.environment?.props || [])) {
                const px = ox + (pr.x - pr.w/2)*sc, pz = oz + (pr.z - pr.d/2)*sc;
                ctx.fillStyle = pr.color || '#64748b'; ctx.globalAlpha = 0.78;
                ctx.fillRect(px, pz, pr.w*sc, pr.d*sc); ctx.globalAlpha = 1;
                ctx.strokeStyle = 'rgba(255,255,255,0.28)'; ctx.strokeRect(px, pz, pr.w*sc, pr.d*sc);
                ctx.fillStyle = '#e7f2f6'; ctx.font = '600 11px system-ui'; ctx.textAlign = 'center';
                ctx.fillText(pr.name || 'Prop', ox + pr.x*sc, oz + pr.z*sc + 4);
              }
              for (const mv of (shot?.actorMoves || [])) {
                const actor = (P.cast || []).find(a => a.id === mv.actorId) || { name: mv.actorId, color: '#2dd4bf' };
                const sx = ox + mv.from[0]*sc, sz = oz + mv.from[1]*sc;
                const ex = ox + mv.to[0]*sc, ez = oz + mv.to[1]*sc;
                const ax = sx + (ex - sx)*localT, az = sz + (ez - sz)*localT;
                ctx.strokeStyle = actor.color || '#2dd4bf'; ctx.setLineDash([6,4]); ctx.lineWidth = 2;
                ctx.beginPath(); ctx.moveTo(sx, sz); ctx.lineTo(ex, ez); ctx.stroke(); ctx.setLineDash([]);
                ctx.fillStyle = actor.color || '#2dd4bf';
                ctx.beginPath(); ctx.arc(ax, az, 12, 0, Math.PI*2); ctx.fill();
                ctx.strokeStyle = '#fff'; ctx.lineWidth = 2; ctx.stroke();
                ctx.fillStyle = '#fff'; ctx.font = '700 12px system-ui'; ctx.textAlign = 'left';
                ctx.fillText(actor.name || mv.actorId, ax + 16, az + 4);
              }
              // Safe frame + camera HUD corner
              ctx.strokeStyle = 'rgba(252,211,77,0.35)'; ctx.lineWidth = 1; ctx.strokeRect(14, 14, W-28, H-28);
              document.getElementById('mon-shot').textContent = `BEAT ${idx+1}/${TL.clips.length} · ${(clip?.camera || 'director').toUpperCase()} · ${clip?.title || ''}`;
              document.getElementById('mon-tc').textContent = smpte(playSec);
              document.getElementById('sub-line').textContent = clip?.dialogue || clip?.notes || '';
              vuFill.style.width = (playing ? (28 + Math.round(52 * Math.abs(Math.sin(playSec * 9)))) : 18) + '%';
              renderLanes();
            }

            function tick(now) {
              if (!playing) return;
              const dt = (now - lastTs) / 1000; lastTs = now;
              playSec += dt;
              if (playSec >= TL.totalSec) playSec = 0;
              const idx = activeClipIdx();
              if (idx !== lastBeatTriggered) {
                lastBeatTriggered = idx;
                syncInspector();
                triggerFoley(TL.clips[idx]?.foley || 'footsteps_gravel');
              }
              draw();
              requestAnimationFrame(tick);
            }

            document.getElementById('btn-play').onclick = () => {
              playing = !playing;
              document.getElementById('btn-play').textContent = playing ? 'Pause Animatic' : 'Play Animatic';
              if (playing) { lastTs = performance.now(); lastBeatTriggered = -1; requestAnimationFrame(tick); }
            };
            document.getElementById('btn-prev').onclick = () => {
              const i = Math.max(0, activeClipIdx() - 1);
              playSec = TL.clips[i].startSec + 0.05; syncInspector(); draw();
            };
            document.getElementById('btn-next').onclick = () => {
              const i = Math.min(TL.clips.length - 1, activeClipIdx() + 1);
              playSec = TL.clips[i].startSec + 0.05; syncInspector(); draw();
            };
            let liveEdlText = EDL_TEXT;
            function rebuildLiveEdl() {
              const title = String(P.title || 'FRAYNIX_CUT').toUpperCase().replace(/[^A-Z0-9_ -]/g, '') || 'FRAYNIX_CUT';
              const lines = [`TITLE: ${title}`, 'FCM: NON-DROP FRAME', ''];
              let rec = 0;
              TL.clips.forEach((c, i) => {
                const dur = Math.max(1, Math.min(12, Number(c.durationSec || 5)));
                const num = String(i + 1).padStart(3, '0');
                lines.push(`${num}  AX       V     C        ${smpte(0 - 3600)} ${smpte(dur - 3600)} ${smpte(rec)} ${smpte(rec + dur)}`);
                lines.push(`* FROM CLIP NAME: ${c.title || ('Shot ' + (i + 1))} [${String(c.camera || 'director').toUpperCase()}]`);
                if (c.dialogue) lines.push(`* COMMENT: ${c.dialogue} | FOLEY=${c.foley || 'footsteps_gravel'}`);
                lines.push('');
                rec += dur;
              });
              liveEdlText = lines.join('\\n');
              edlPre.textContent = liveEdlText;
            }
            function syncLiveState(markDirty) {
              TL.clips.forEach((c, i) => {
                if (P.shots && P.shots[i]) {
                  P.shots[i].dialogue = c.dialogue || '';
                  P.shots[i].foley = c.foley || 'footsteps_gravel';
                }
              });
              const el = document.getElementById('fraynix-live-state');
              if (el) el.textContent = JSON.stringify({ kind: 'cutlist', projectId: P.projectId, title: P.title, environment: P.environment, cast: P.cast, shots: P.shots });
              const dp = document.getElementById('dirty-pill');
              if (dp && markDirty) dp.style.display = 'inline-block';
            }
            inpDialogue.oninput = () => {
              const c = TL.clips[activeClipIdx()]; if (c) { c.dialogue = inpDialogue.value; rebuildLiveEdl(); syncLiveState(true); draw(); }
            };
            selFoley.onchange = () => {
              const c = TL.clips[activeClipIdx()]; if (c) { c.foley = selFoley.value; rebuildLiveEdl(); syncLiveState(true); draw(); }
            };
            document.getElementById('btn-audition').onclick = () => triggerFoley(selFoley.value);
            document.getElementById('btn-mute').onclick = () => {
              muted = !muted;
              document.getElementById('btn-mute').textContent = muted ? 'Audio: MUTED' : 'Audio: ON';
            };
            function download(name, mime, text) {
              const b = new Blob([text], { type: mime });
              const u = URL.createObjectURL(b);
              const a = document.createElement('a'); a.href = u; a.download = name; a.click();
              setTimeout(() => URL.revokeObjectURL(u), 1000);
            }
            document.getElementById('btn-edl').onclick = () => download((P.projectId || 'fraynix') + '.edl', 'text/plain', liveEdlText);
            document.getElementById('btn-srt').onclick = () => {
              const pad = (n, w = 2) => String(n).padStart(w, '0');
              const srtT = sec => { const ms = Math.max(0, Math.round(sec * 1000)); const s = Math.floor(ms / 1000); return `${pad(Math.floor(s/3600))}:${pad(Math.floor((s%3600)/60))}:${pad(s%60)},${pad(ms%1000, 3)}`; };
              const text = TL.clips.map((c, i) => `${i+1}\\n${srtT(c.startSec)} --> ${srtT(c.endSec)}\\n${c.dialogue || c.notes || c.title}\\n`).join('\\n');
              download((P.projectId || 'fraynix') + '.srt', 'text/plain', text);
            };
            document.getElementById('btn-json').onclick = () => download((P.projectId || 'fraynix') + '-cutlist.json', 'application/json', JSON.stringify(TL, null, 2));
            document.getElementById('btn-rec-mux').onclick = () => {
              if (!window.MediaRecorder || !canvas.captureStream) return;
              const btn = document.getElementById('btn-rec-mux');
              ensureAudio();
              const vStream = canvas.captureStream(FPS);
              const tracks = [...vStream.getVideoTracks(), ...(mediaDest ? mediaDest.stream.getAudioTracks() : [])];
              const mixed = new MediaStream(tracks);
              const chunks = [];
              const rec = new MediaRecorder(mixed, { mimeType: MediaRecorder.isTypeSupported('video/webm;codecs=vp8,opus') ? 'video/webm;codecs=vp8,opus' : 'video/webm' });
              rec.ondataavailable = e => { if (e.data && e.data.size) chunks.push(e.data); };
              rec.onstop = () => {
                btn.textContent = 'Record Muxed WebM';
                const u = URL.createObjectURL(new Blob(chunks, { type: 'video/webm' }));
                const a = document.createElement('a'); a.href = u; a.download = (P.projectId || 'animatic') + '-muxed.webm'; a.click();
                setTimeout(() => URL.revokeObjectURL(u), 1500);
              };
              btn.textContent = 'Recording Muxed...';
              playSec = 0; playing = true; lastTs = performance.now(); lastBeatTriggered = -1;
              rec.start();
              requestAnimationFrame(tick);
              setTimeout(() => { playing = false; document.getElementById('btn-play').textContent = 'Play Animatic'; if (rec.state !== 'inactive') rec.stop(); }, Math.min(60000, Math.round(TL.totalSec * 1000) + 250));
            };

            edlPre.textContent = liveEdlText;
            syncLiveState(false);
            syncInspector();
            draw();
            window.addEventListener('resize', renderLanes);
            </script></body></html>
            """;
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
