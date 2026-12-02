package fraymus.workspace;

import org.json.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Source-qualified imports and bounded native manipulation receipts, isolated from the ramp lab. */
public final class SpatialStore implements AutoCloseable {
    private final SpatialCarryStore carries;
    private final TileWorkshop library;
    private final SpatialPlacement placements, recipientEdits;
    private final PlacementExchange exchange;
    private final RecipientMissionStore recipientMissions;
    private final HumanScaleReturns humanScaleReturns;
    private final WorktopMission worktopMissions;
    private final WorktopMissionArchive worktopArchives;
    private final WorktopRevisionPackage worktopRevisionPackages;
    private final Map<String,ImageSceneAssembly.Plan> verifiedTiltPlans = new HashMap<>();
    final HeightStudyStore heightStudies;
    private final Path file,nativeDir;private final LinkedHashMap<String,JSONObject> scenes=new LinkedHashMap<>(),runs=new LinkedHashMap<>();
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"spatial-native-owner");t.setDaemon(true);return t;});
    private final AtomicBoolean cancelled=new AtomicBoolean();private String active="";private JSONObject current;private volatile boolean closed;
    public SpatialStore(Path project) throws Exception { this(project, new TileWorkshop(project)); }
    SpatialStore(Path project, TileWorkshop library) throws Exception {this.library=library;recipientMissions=new RecipientMissionStore(project);worktopMissions=new WorktopMission(project);worktopArchives=new WorktopMissionArchive(project);worktopRevisionPackages=new WorktopRevisionPackage(project);placements=new SpatialPlacement(project);recipientEdits=new SpatialPlacement(project,"recipient-edits");exchange=new PlacementExchange(project);carries=new SpatialCarryStore(project);heightStudies=new HeightStudyStore(project);file=project.resolve("spatial/state.json");humanScaleReturns=new HumanScaleReturns(file.resolveSibling("human-scale-returns"));nativeDir=project.resolve("native");if(Files.exists(file)){var data=new JSONObject(Files.readString(file));for(Object raw:data.getJSONArray("scenes")){var s=(JSONObject)raw;validateDefinition(s);scenes.put(s.getString("id"),s);}for(Object raw:data.getJSONArray("runs")){var r=(JSONObject)raw;if(Set.of("executing","prepared").contains(r.getString("status")))r.put("status","interrupted").put("reason","Process ended; resume creates a separate native attempt from the immutable import");runs.put(r.getString("id"),r);}persist();}}
    private static JSONObject copy(JSONObject x){return new JSONObject(x.toString());}
    private Path glbFile(String id) {
        if (!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException("Invalid spatial import identity.");
        return file.resolveSibling("glb-sources").resolve(id+".glb");
    }
    private static void validateDefinition(JSONObject scene) {
        var parsed=SpatialScene.parse(scene.getString("sourceText"),scene.getString("id"));
        for (String key:parsed.keySet()) if (!new JSONObject().put("v",parsed.get(key)).similar(new JSONObject().put("v",scene.get(key))))
            throw new IllegalStateException("Spatial source/definition integrity failed: "+key);
    }
    private static JSONObject findSourceBody(JSONObject scene, String sourceId) {
        for (Object raw : scene.getJSONArray("objects")) {
            var body = (JSONObject) raw;
            if (sourceId.equals(body.getString("sourceId"))) return body;
        }
        throw new IllegalStateException("The edited prop is missing.");
    }

    private Path reconstructionSource(String id) {
        if (!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException("Invalid reconstruction identity.");
        return file.resolveSibling("reconstruction-sources").resolve(id+".json");
    }

    private void verifyReconstructionSource(String id,String expected) throws Exception {
        Path original=reconstructionSource(id);
        if (!Files.isRegularFile(original,LinkOption.NOFOLLOW_LINKS) || Files.size(original)>SpatialReconstruction.LIMIT
                || !MapDefinition.sha(Files.readAllBytes(original)).equals(expected))
            throw new IllegalStateException("The original silhouette package changed or is unavailable.");
    }

    private void validate(JSONObject scene) {
        validateDefinition(scene);
        if (scene.has("imageAssembly")) validateImageAssembly(scene);
        if (scene.has("humanScaleHandoff")) HumanScaleHandoff.checkBinding(scene,scene.getJSONObject("humanScaleHandoff"));
        if (scene.has("worktopOrigin")) validateWorktopOrigin(scene);
        else if (scene.has("humanScaleRevision")) validateHumanScaleRevision(scene);
        if (scene.has("reconstruction")) {
            try {
                var proof=scene.getJSONObject("reconstruction");
                verifyReconstructionSource(scene.getString("id"),proof.getString("sourceSha256"));
                if (!WorldFrames.hash(proof).equals(scene.getString("reconstructionSha256"))
                        || !proof.getString("definitionSha256").equals(MeasurementStore.hash(scene.getString("sourceText"))))
                    throw new IllegalStateException("The reconstruction receipt or definition changed.");
                if ("sprite-library".equals(proof.optString("viewSource")))
                    library.verifyRegisteredViews(proof.getJSONObject("views"));
            } catch (Exception error) {
                throw new IllegalStateException("Cannot recheck the original visual reconstruction.",error);
            }
        }
        if (scene.has("meshEdit")) {
            var proof = scene.getJSONObject("meshEdit");
            var body = findSourceBody(scene, proof.getString("sourceId"));
            if (!proof.getString("definitionSha256").equals(MeasurementStore.hash(scene.getString("sourceText")))
                    || !body.getString("visualMesh").equals(proof.getString("meshSha256"))
                    || !body.getJSONArray("size").similar(proof.getJSONArray("colliderSizeM"))) {
                throw new IllegalStateException("The saved extrusion disagrees with its scene definition.");
            }
            var receipt = WorldFrames.copy(proof);
            receipt.remove("definitionSha256");
            String id = UUID.nameUUIDFromBytes(("mesh-extrusion:" + WorldFrames.hash(receipt))
                    .getBytes(StandardCharsets.UTF_8)).toString();
            if (!id.equals(scene.getString("id"))) throw new IllegalStateException("The saved extrusion receipt changed.");
        }
        if (scene.has("meshQualification")) validateMeshQualification(scene);
        if (scene.has("heightStudy")) {
            try {
                var original=heightStudies.boundDefinition(scene.getJSONObject("heightStudy"));
                if (!original.similar(new JSONObject(scene.getString("sourceText"))))
                    throw new IllegalStateException("The measured collider definition changed.");
            } catch (Exception error) {
                throw new IllegalStateException("Cannot recheck the original height study.",error);
            }
        }
        if (scene.has("propCopy")) {
            var receipt=scene.getJSONObject("propCopy");
            var review=receipt.getJSONObject("review");
            var parent=scenes.get(review.getJSONObject("source").getString("sceneId"));
            if (parent==null || !SpatialPropCopy.binding(parent).similar(review.getJSONObject("source")))
                throw new IllegalStateException("The original prop scene changed.");
            if (!WorldFrames.hash(receipt).equals(scene.getString("propCopySha256"))
                    || !WorldFrames.hash(review).equals(receipt.getString("approvalSha256"))
                    || !receipt.getJSONObject("verify").similar(receipt.getJSONObject("replay")))
                throw new IllegalStateException("The reviewed prop copy contact receipt changed.");
            String expected=WorldFrames.hash(SpatialPropCopy.definition(parent,review));
            if (!expected.equals(WorldFrames.hash(new JSONObject(scene.getString("sourceText")))))
                throw new IllegalStateException("The reviewed prop copy geometry changed.");
            // A copy can be used as a source for another copy. Each link must precede it.
            if (!Instant.parse(parent.getString("importedAt")).isBefore(Instant.parse(scene.getString("importedAt"))))
                throw new IllegalStateException("Invalid prop copy ancestry.");
            validate(parent);
        }
        if (scene.has("propPlacement")) {
            var receipt = scene.getJSONObject("propPlacement");
            var review = receipt.getJSONObject("review");
            String id = receipt.getString("reviewId");
            var parent = scenes.get(review.getJSONObject("source").getString("sceneId"));
            if (parent == null || !Instant.parse(parent.getString("importedAt")).isBefore(Instant.parse(scene.getString("importedAt"))))
                throw new IllegalStateException("The placement source scene is unavailable.");
            if (!WorldFrames.hash(receipt).equals(scene.getString("propPlacementSha256"))
                    || !scene.getString("id").equals(SpatialPlacement.sceneId(id))
                    || !receipt.getJSONObject("measured").optBoolean("passed")
                    || !receipt.getJSONObject("measured").similar(receipt.getJSONObject("repeat")))
                throw new IllegalStateException("The placement collision receipt changed.");
            try {
                if (!placements.approved(id) || !placements.readReview(id).similar(review)
                        || !SpatialPlacement.definition(parent,review).similar(new JSONObject(scene.getString("sourceText"))))
                    throw new IllegalStateException("The exact approved scene or review changed.");
            } catch (Exception error) {
                throw new IllegalStateException("Cannot recheck the approved placement.",error);
            }
            validate(parent);
        }
        if (scene.has("levelPlacement")) validateLevelPlacement(scene);
        if (scene.has("recipientBranch")) validateRecipient(scene);
        if (scene.has("glbSha256")) {
            try {
                Path original=glbFile(scene.getString("id"));
                if (!Files.isRegularFile(original,LinkOption.NOFOLLOW_LINKS) || Files.size(original)>SpatialGlb.LIMIT)
                    throw new IllegalStateException("The original GLB source is unavailable.");
                byte[] bytes=Files.readAllBytes(original);
                if (!MapDefinition.sha(bytes).equals(scene.getString("glbSha256"))
                        || !SpatialGlb.importScene(bytes).similar(new JSONObject(scene.getString("sourceText"))))
                    throw new IllegalStateException("The original GLB source changed.");
            } catch (Exception problem) {
                throw new IllegalStateException("Cannot recheck the original GLB source.",problem);
            }
        }
    }
    private void validateMeshQualification(JSONObject scene) {
        var proof = scene.getJSONObject("meshQualification");
        try {
            var original = olderScene(scene,proof,"original");
            var edited = olderScene(scene,proof,"edited");
            String id = scene.getString("id"), hash = WorldFrames.hash(proof);
            if (!id.equals(SpatialMeshQualification.sceneId(hash)) || !hash.equals(scene.getString("meshQualificationSha256"))
                    || !scene.getString("sourceText").equals(edited.getString("sourceText"))
                    || !SpatialPropCopy.binding(original).similar(proof.getJSONObject("original"))
                    || !SpatialPropCopy.binding(edited).similar(proof.getJSONObject("edited"))
                    || !findSourceBody(scene,proof.getString("sourceId")).getString("visualMesh").equals(proof.getString("meshSha256")))
                throw new IllegalStateException("The qualified revision or its ancestry changed.");
            SpriteWorkshop.read(meshWitness(id), SpatialMeshQualification.MAX_CAPTURE_BYTES, proof.getString("captureSha256"));
            validate(original);
            validate(edited);
        } catch (Exception error) {
            throw new IllegalStateException("Cannot recheck the edited mesh and its retained witness.",error);
        }
    }

    private Path meshWitness(String id) {
        return file.resolveSibling("mesh-qualification-sources").resolve(id+".json");
    }

    private void validateLevelPlacement(JSONObject scene) {
        var receipt = scene.getJSONObject("levelPlacement");
        var review = receipt.getJSONObject("review");
        String id = receipt.getString("reviewId");
        try {
            if (!WorldFrames.hash(receipt).equals(scene.getString("levelPlacementSha256"))
                    || !scene.getString("id").equals(SpatialLevelPlacement.sceneId(id))
                    || !placements.approved(id) || !placements.readReview(id).similar(review)
                    || !receipt.getJSONObject("measured").getBoolean("passed")
                    || !receipt.getJSONObject("measured").getBoolean("playerEnvelopeClear")
                    || !receipt.getJSONObject("measured").similar(receipt.getJSONObject("repeat")))
                throw new IllegalStateException("The saved level contact receipt changed.");
            var parent = olderScene(scene, review, "source");
            var destination = olderScene(scene, review, "destination");
            if (!SpatialLevelPlacement.definition(parent,destination,review)
                    .similar(new JSONObject(scene.getString("sourceText"))))
                throw new IllegalStateException("The approved level edit changed.");
            SpatialLevelPlacement.playable(scene,review);
            validate(parent);
            validate(destination);
        } catch (Exception error) {
            throw new IllegalStateException("Cannot recheck the approved level placement.",error);
        }
    }

    private void validateRecipient(JSONObject scene) {
        var link = scene.getJSONObject("recipientBranch");
        try {
            int revision = scene.getInt("recipientRevision");
            if (revision == 0) {
                var replay = scene.getJSONObject("recipientBaseReplay");
                var bundle = exchange.checkForkSource(link.getString("archiveSha256"),replay);
                if (!scene.getString("id").equals(link.getString("rootId"))
                        || !RecipientLevelEdit.provenance(bundle,replay).similar(link)
                        || !scene.getString("sourceText").equals(bundle.scene().getString("sourceText")))
                    throw new IllegalStateException("The editable copy differs from its original archive.");
                return;
            }
            var receipt = scene.getJSONObject("recipientEdit");
            var review = receipt.getJSONObject("review");
            var parent = olderScene(scene,review,"parent");
            String reviewId = receipt.getString("reviewId");
            if (!scene.getString("id").equals(RecipientLevelEdit.revisionId(reviewId))
                    || !WorldFrames.hash(receipt).equals(scene.getString("recipientEditSha256"))
                    || revision != parent.getInt("recipientRevision")+1
                    || !parent.getJSONObject("recipientBranch").similar(link)
                    || !recipientEdits.approved(reviewId) || !recipientEdits.readReview(reviewId).similar(review)
                    || !receipt.getJSONObject("measured").getBoolean("passed")
                    || !receipt.getJSONObject("measured").getBoolean("playerEnvelopeClear")
                    || !receipt.getJSONObject("measured").similar(receipt.getJSONObject("repeat"))
                    || !RecipientLevelEdit.definition(parent,review).similar(new JSONObject(scene.getString("sourceText"))))
                throw new IllegalStateException("The reviewed local edit or receipt changed.");
            SpatialLevelPlacement.playable(scene,review,RecipientLevelEdit.propKey(review));
            validate(parent);
        } catch (Exception error) {
            throw new IllegalStateException("Cannot recheck the recipient branch and its attached evidence.",error);
        }
    }

    private JSONObject olderScene(JSONObject scene, JSONObject review, String role) {
        var dependency = scenes.get(review.getJSONObject(role).getString("sceneId"));
        if (dependency == null || !Instant.parse(dependency.getString("importedAt"))
                .isBefore(Instant.parse(scene.getString("importedAt"))))
            throw new IllegalStateException("Invalid scene ancestry: " + role);
        return dependency;
    }

    private synchronized void persist() throws Exception {Files.createDirectories(file.getParent());var temp=file.resolveSibling("state.pending.json");Files.writeString(temp,new JSONObject().put("scenes",new JSONArray(scenes.values())).put("runs",new JSONArray(runs.values())).toString(),StandardCharsets.UTF_8);try{Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}}
    public synchronized JSONObject importScene(String text) throws Exception {
        available();
        if (scenes.size()>=32) throw new IllegalStateException("Spatial import history limit reached (32)");
        return retainScene(SpatialScene.parse(text,UUID.randomUUID().toString()).put("importedAt",Instant.now().toString()));
    }
    synchronized JSONObject createHumanScale(JSONObject input) throws Exception {
        available();
        if (scenes.size()>=32) throw new IllegalStateException("Spatial import history limit reached (32)");
        var definition=SpatialHumanScale.design(input);
        var scene=SpatialScene.parse(definition.toString(),UUID.randomUUID().toString())
                .put("importedAt",Instant.now().toString());
        var report=SpatialHumanScale.measure(scene,nativeDir);
        retainScene(scene);
        return new JSONObject().put("sceneId",scene.getString("id")).put("report",report);
    }

    synchronized JSONObject recheckHumanScale(JSONObject input) throws Exception {
        SpatialScene.keys(input,"id");
        return HumanScaleHandoff.replay(read(input.getString("id")),nativeDir);
    }

    synchronized JSONObject importHumanScaleHandoff(JSONObject input) throws Exception {
        available();
        SpatialScene.keys(input,"text");
        var bundle=HumanScaleHandoff.parse(input.getString("text"));
        String id=HumanScaleHandoff.sceneId(bundle);
        var scene=scenes.containsKey(id)?read(id):
                SpatialScene.parse(bundle.getString("sceneText"),id).put("humanScaleHandoff",bundle)
                        .put("importedAt",Instant.now().toString());
        HumanScaleHandoff.checkBinding(scene,scene.getJSONObject("humanScaleHandoff"));
        var report=HumanScaleHandoff.replay(scene,nativeDir);
        if (!scenes.containsKey(id)) {
            if (scenes.size()>=32) throw new IllegalStateException("Spatial import history limit reached (32)");
            retainScene(scene);
        }
        return new JSONObject().put("sceneId",id).put("report",report);
    }

    synchronized JSONObject exportHumanScaleHandoff(JSONObject input,boolean receipt) throws Exception {
        SpatialScene.keys(input,"id");
        var scene=read(input.getString("id"));
        var original=scene.optJSONObject("humanScaleHandoff");
        if (receipt && original==null) throw new IllegalArgumentException("Import and replay a handoff before exporting a receipt.");
        var report=HumanScaleHandoff.replay(scene,nativeDir);
        var value=receipt?HumanScaleHandoff.receipt(scene,report):
                original==null?HumanScaleHandoff.issue(scene,report):original;
        return HumanScaleHandoff.download(value);
    }

    synchronized JSONObject acceptHumanScaleReturn(JSONObject input) throws Exception {
        SpatialScene.keys(input,"id","text");
        var receipt=HumanScaleHandoff.parseReceipt(input.getString("text"));
        return humanScaleReturns.accept(senderHandoff(read(input.getString("id"))),receipt);
    }

    synchronized JSONObject reviewHumanScaleReturns(JSONObject input) throws Exception {
        SpatialScene.keys(input,"id");
        var scene=read(input.getString("id"));
        if (!humanScaleReturns.exists(scene.getString("id"))) return new JSONObject().put("returns",new JSONArray());
        return humanScaleReturns.review(senderHandoff(scene));
    }

    private JSONObject senderHandoff(JSONObject scene) throws Exception {
        if (scene.has("humanScaleHandoff"))
            throw new IllegalArgumentException("Select the original sender scene to review returns.");
        return HumanScaleHandoff.issue(scene,HumanScaleHandoff.replay(scene,nativeDir));
    }

    synchronized JSONObject worktopMissionChat(JSONObject input) throws Exception {
        SpatialScene.keys(input, "mode", "text", "sceneId");
        String mode = input.getString("mode");
        String text = SpatialScene.text(input, "text", 600);
        if (!Set.of("start", "answer", "resume").contains(mode))
            throw new IllegalArgumentException("Choose a worktop request, answer or resume.");

        var mission = "start".equals(mode) ? WorktopMission.begin(text) : worktopMissions.latest();
        if (mission == null) return new JSONObject();
        if (!"clarification".equals(mission.getString("phase")))
            return "answer".equals(mode) ? new JSONObject() : showWorktopMission(mission);
        if ("answer".equals(mode)) {
            var replies = mission.getJSONArray("answers");
            if (replies.length() >= 24) throw new IllegalStateException("Start a new worktop mission to add more answers.");
            replies.put(text);
        }
        if (!"resume".equals(mode)) WorktopMission.intake(mission, text);

        var source = mission.optJSONObject("source");
        var selected = input.optString("sceneId");
        if (source == null && !selected.isBlank()) {
            var scene = read(selected);
            try {
                var handoff = senderHandoff(scene);
                mission.put("source", new JSONObject().put("id", selected).put("title", scene.getString("title"))
                        .put("sourceSha256", scene.getString("sourceSha256"))
                        .put("handoffSha256", handoff.getString("sha256"))
                        .put("worktopPackageSha256", worktopPackageSha(scene)));
            } catch (IllegalArgumentException unsuitable) {
                // The clarification keeps the typed values while waiting for a verified original.
            }
        }
        String question = WorktopMission.question(mission);
        mission.put("question", question);
        worktopMissions.save(mission);
        if ("start".equals(mode)) worktopMissions.markLatest(mission);
        if (!question.isEmpty()) return mission;

        var scene = boundWorktopScene(mission);
        var handoff = boundWorktopHandoff(mission, scene);
        List<HumanScaleRevision.Review> options;
        try {
            options = HumanScaleRevision.comparePlacements(scene, handoff, WorktopMission.edit(mission), nativeDir);
        } catch (IllegalArgumentException refused) {
            return refuseWorktopMission(mission, refused.getMessage());
        }
        if (options.stream().noneMatch(option -> WorktopMission.approvalBlock(option).isEmpty()))
            return refuseWorktopMission(mission, "No worktop option leaves a clear pedestrian passage.");
        mission.remove("question");
        mission.put("phase", "review").put("comparison", HumanScaleRevision.comparisonPayload(options));
        worktopMissions.save(mission);
        return worktopMissionReview(mission, options);
    }

    synchronized JSONObject latestWorktopMission(JSONObject input) throws Exception {
        SpatialScene.keys(input, "id");
        var mission = input.has("id") ? worktopMissions.read(input.getString("id")) : worktopMissions.latest();
        return mission == null ? new JSONObject() : showWorktopMission(mission);
    }

    synchronized JSONObject approveWorktopMission(JSONObject input) throws Exception {
        SpatialScene.keys(input, "id", "sha256");
        var mission = worktopMissions.read(input.getString("id"));
        if (!"review".equals(mission.getString("phase")))
            throw new IllegalStateException("Verify a worktop comparison before approving a placement.");
        var scene = boundWorktopScene(mission);
        var options = replayWorktopMission(mission, scene);
        String selected = input.getString("sha256");
        var choice = options.stream().filter(option -> selected.equals(option.proposal().getString("sha256")))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Approve an exact option in this worktop mission."));
        String block = WorktopMission.approvalBlock(choice);
        if (!block.isEmpty()) throw new IllegalStateException(block);
        var approval = mission.optJSONObject("approval");
        if (approval != null && !selected.equals(approval.getString("sha256")))
            throw new IllegalStateException("This worktop mission already has a different exact approval.");
        for (var prior : scenes.values()) {
            var revision = prior.optJSONObject("humanScaleRevision");
            if (revision != null && scene.getString("id").equals(revision.optString("sourceSceneId")) &&
                    !selected.equals(revision.optString("sha256")))
                throw new IllegalStateException("This source already has a different approved doorway revision.");
        }
        String existingId = approvedDoorwayScene(choice);
        if (existingId != null && scene.has("worktopOrigin") && !mission.getString("id").equals(
                scenes.get(existingId).getJSONObject("worktopLocalApproval").getString("missionId")))
            throw new IllegalStateException("This exact edit is already approved in another local worktop mission.");
        boolean needsScene = existingId == null;
        if (needsScene) {
            available();
            if (scenes.size() >= 32) throw new IllegalStateException("Spatial import history limit reached (32)");
        }
        if (approval == null) {
            mission.put("approval", new JSONObject().put("sha256", selected).put("approvedAt", Instant.now().toString()));
            worktopMissions.save(mission);
        }
        if (needsScene) {
            var candidate = choice.candidate().put("humanScaleRevision", choice.proposal())
                    .put("importedAt", Instant.now().toString());
            if (scene.has("worktopOrigin"))
                candidate.put("worktopOrigin", scene.getJSONObject("worktopOrigin"))
                        .put("worktopLocalApproval", localWorktopApproval(mission));
            retainScene(candidate);
        }
        return worktopMissionReview(mission, options);
    }

    synchronized JSONObject exportWorktopMission(JSONObject input) throws Exception {
        SpatialScene.keys(input, "id");
        var mission = worktopMissions.read(input.getString("id"));
        if (!"review".equals(mission.getString("phase")) || !mission.has("approval"))
            throw new IllegalStateException("Approve and save the worktop scene before exporting its package.");
        var source = boundWorktopScene(mission);
        if (source.has("worktopOrigin"))
            throw new IllegalStateException("This recipient revision keeps its evidence in the local worktop review.");
        var handoff = boundWorktopHandoff(mission, source);
        var options = replayWorktopMission(mission, source, handoff);
        String selected = mission.getJSONObject("approval").getString("sha256");
        var choice = options.stream().filter(option -> selected.equals(option.proposal().getString("sha256")))
                .findFirst().orElseThrow(() -> new IllegalStateException("The recorded choice is outside the verified comparison."));
        String revisedId = approvedDoorwayScene(choice);
        if (revisedId == null || !WorktopMission.approvalBlock(choice).isEmpty())
            throw new IllegalStateException("Approve and save the worktop scene before exporting its package.");
        HumanScaleHandoff.replay(read(revisedId), nativeDir);
        return WorktopMissionArchive.issue(mission, handoff, revisedId);
    }

    synchronized JSONObject replayWorktopArchive(JSONObject input) throws Exception {
        SpatialScene.keys(input, "text");
        return worktopArchives.replay(input.has("text") ? input.getString("text") : null, nativeDir);
    }

    synchronized JSONObject forkWorktopArchive(JSONObject input) throws Exception {
        SpatialScene.keys(input, "sha256");
        available();
        var fork = worktopArchives.fork(input.getString("sha256"), nativeDir);
        return retainWorktopCopy(fork.candidate(), fork.origin());
    }

    synchronized JSONObject copyForwardedWorktop(JSONObject input) throws Exception {
        SpatialScene.keys(input, "sha256");
        available();
        var fork = worktopRevisionPackages.checkout(input.getString("sha256"), nativeDir);
        return retainWorktopCopy(fork.scene(), fork.origin());
    }

    private JSONObject retainWorktopCopy(JSONObject candidate, JSONObject origin) throws Exception {
        var existing = scenes.get(candidate.getString("id"));
        if (existing != null) {
            if (!origin.similar(existing.optJSONObject("worktopOrigin")))
                throw new IllegalStateException("The editable copy differs from the original evidence.");
            return read(existing.getString("id"));
        }
        if (scenes.size() >= 32) throw new IllegalStateException("Spatial import history limit reached (32)");
        return retainScene(candidate.put("worktopOrigin", origin).put("importedAt", Instant.now().toString()));
    }

    synchronized JSONObject exportWorktopRevisionPackage(JSONObject input) throws Exception {
        SpatialScene.keys(input, "id");
        var current = read(input.getString("id"));
        if (!current.has("worktopLocalApproval"))
            throw new IllegalStateException("Open a locally approved worktop revision before exporting its package.");
        String archiveSha = worktopPackageSha(current);
        var origin = current.getJSONObject("worktopOrigin");
        String rootId = origin.getString("rootId");
        var steps = new ArrayList<JSONObject>();
        while (!rootId.equals(current.getString("id"))) {
            var revision = current.getJSONObject("humanScaleRevision");
            var mission = worktopMissions.read(current.getJSONObject("worktopLocalApproval").getString("missionId"));
            var parent = scenes.get(revision.getString("sourceSceneId"));
            steps.addFirst(WorktopRevisionPackage.step(mission, parent, current.getString("id")));
            current = parent;
        }
        if (origin.optBoolean("forwarded"))
            return WorktopRevisionPackage.forward(worktopRevisionPackages.evidence(archiveSha), steps, nativeDir);
        return WorktopRevisionPackage.issue(worktopArchives.evidence(archiveSha), steps, nativeDir);
    }

    synchronized JSONObject replayWorktopRevisionPackage(JSONObject input) throws Exception {
        SpatialScene.keys(input, "text");
        return worktopRevisionPackages.replay(input.has("text") ? input.getString("text") : null, nativeDir);
    }

    synchronized JSONObject replayWorktopOrigin(JSONObject input) throws Exception {
        SpatialScene.keys(input, "id");
        var scene = read(input.getString("id"));
        var origin = scene.optJSONObject("worktopOrigin");
        if (origin == null || origin.optBoolean("forwarded"))
            throw new IllegalArgumentException("Open an editable worktop copy with attached original mission evidence.");
        return worktopArchives.replayOrigin(origin.getString("packageSha256"), nativeDir);
    }

    synchronized JSONObject replayForwardedOrigin(JSONObject input) throws Exception {
        SpatialScene.keys(input, "id");
        var scene = read(input.getString("id"));
        var origin = scene.optJSONObject("worktopOrigin");
        if (origin == null || !origin.optBoolean("forwarded"))
            throw new IllegalArgumentException("Open an editable worktop copy with attached forwarded evidence.");
        return worktopRevisionPackages.replayOrigin(origin.getString("packageSha256"), nativeDir);
    }

    private static String worktopPackageSha(JSONObject scene) {
        return scene.has("worktopOrigin") ? scene.getJSONObject("worktopOrigin").getString("packageSha256") : null;
    }

    private static JSONObject localWorktopApproval(JSONObject mission) {
        return copy(mission.getJSONObject("approval")).put("missionId", mission.getString("id"));
    }

    private void validateWorktopOrigin(JSONObject scene) {
        var origin = scene.getJSONObject("worktopOrigin");
        String archiveSha = origin.getString("packageSha256");
        boolean forwarded = origin.optBoolean("forwarded");
        var head = forwarded ? WorktopRevisionPackage.tip(worktopRevisionPackages.evidence(archiveSha)) :
                worktopArchives.evidence(archiveSha);
        String rootId = forwarded ? WorktopRevisionPackage.checkoutId(archiveSha) : WorktopMissionArchive.forkId(archiveSha);
        var root = scenes.get(rootId);
        var recorded = head.getJSONObject("approval");
        if (root == null || !origin.getString("rootId").equals(root.getString("id")) ||
                !origin.similar(root.optJSONObject("worktopOrigin")) ||
                !recorded.similar(origin.getJSONObject("recordedApproval")) ||
                !head.getString("revisedSceneId").equals(origin.getString("originalSceneId")) ||
                !root.getString("sourceSha256").equals(origin.getString("originalSourceSha256")) ||
                root.has("humanScaleRevision") || root.has("worktopLocalApproval"))
            throw new IllegalStateException("The editable worktop copy differs from the original package.");
        boolean originalChoice = false;
        for (Object item : head.getJSONObject("comparison").getJSONArray("proposals")) {
            var proposal = (JSONObject) item;
            if (recorded.getString("sha256").equals(proposal.getString("sha256")))
                originalChoice = root.getString("sourceSha256").equals(proposal.getString("revisedSourceSha256"));
        }
        if (!originalChoice) throw new IllegalStateException("The editable copy no longer matches the recorded choice.");
        validateDefinition(root);
        var current = scene;
        for (int depth = 0; !current.getString("id").equals(root.getString("id")); depth++) {
            if (depth >= 32 || !origin.similar(current.optJSONObject("worktopOrigin")))
                throw new IllegalStateException("The local worktop revision chain differs from its attached evidence.");
            validateHumanScaleRevision(current);
            var approval = current.getJSONObject("worktopLocalApproval");
            var proposal = current.getJSONObject("humanScaleRevision");
            var parent = scenes.get(proposal.getString("sourceSceneId"));
            try {
                var mission = worktopMissions.read(approval.getString("missionId"));
                var source = mission.getJSONObject("source");
                if (!"review".equals(mission.getString("phase")) ||
                        !localWorktopApproval(mission).similar(approval) ||
                        !proposal.getString("sha256").equals(approval.getString("sha256")) ||
                        !parent.getString("id").equals(source.getString("id")) ||
                        !parent.getString("sourceSha256").equals(source.getString("sourceSha256")) ||
                        !archiveSha.equals(source.optString("worktopPackageSha256")))
                    throw new IllegalStateException("The fresh local worktop approval differs from this revision.");
            } catch (Exception error) {
                throw new IllegalStateException("The fresh local worktop approval is missing or changed.", error);
            }
            current = parent;
        }
    }

    private JSONObject showWorktopMission(JSONObject mission) throws Exception {
        var scene = mission.has("source") ? boundWorktopScene(mission) : null;
        if (!"review".equals(mission.getString("phase"))) return mission;
        return worktopMissionReview(mission, replayWorktopMission(mission, scene));
    }

    private JSONObject refuseWorktopMission(JSONObject mission, String reason) throws Exception {
        mission.remove("question");
        mission.put("phase", "refused").put("reason", reason);
        worktopMissions.save(mission);
        return mission;
    }

    private JSONObject boundWorktopScene(JSONObject mission) {
        var source = mission.getJSONObject("source");
        var scene = read(source.getString("id"));
        if (!source.getString("sourceSha256").equals(scene.getString("sourceSha256")) ||
                !Objects.equals(source.optString("worktopPackageSha256", null), worktopPackageSha(scene)))
            throw new IllegalStateException("The selected scene changed since this worktop mission was bound.");
        return scene;
    }

    private JSONObject boundWorktopHandoff(JSONObject mission, JSONObject scene) throws Exception {
        var handoff = senderHandoff(scene);
        if (!mission.getJSONObject("source").getString("handoffSha256").equals(handoff.getString("sha256")))
            throw new IllegalStateException("The verified scene measurements changed since this worktop mission was bound.");
        return handoff;
    }

    private List<HumanScaleRevision.Review> replayWorktopMission(JSONObject mission, JSONObject scene) throws Exception {
        return replayWorktopMission(mission, scene, boundWorktopHandoff(mission, scene));
    }

    private List<HumanScaleRevision.Review> replayWorktopMission(JSONObject mission, JSONObject scene, JSONObject handoff)
            throws Exception {
        var transfer = HumanScaleRevision.parseTransfer(mission.getJSONObject("comparison").toString());
        return HumanScaleRevision.verifyTransfer(scene, handoff, transfer, nativeDir);
    }

    private JSONObject worktopMissionReview(JSONObject mission, List<HumanScaleRevision.Review> options) {
        var rows = new JSONArray();
        var approval = mission.optJSONObject("approval");
        String selected = approval == null ? "" : approval.getString("sha256");
        boolean committed = false;
        for (var option : options) {
            boolean chosen = option.proposal().getString("sha256").equals(selected);
            String sceneId = chosen ? approvedDoorwayScene(option) : null;
            committed |= sceneId != null;
            var row = option.summary().put("status", sceneId != null ? "approved" : "pending");
            row.remove("before");
            String block = WorktopMission.approvalBlock(option);
            if (!chosen && !selected.isEmpty()) {
                row.put("status", "not-chosen");
                if (block.isEmpty()) block = "Another exact option was approved for this mission.";
            }
            if (!block.isEmpty()) row.put("approvalBlock", block);
            if (sceneId != null) row.put("sceneId", sceneId);
            rows.put(row);
        }
        return copy(mission).put("phase", committed ? "approved" : "review")
                .put("review", new JSONObject().put("status", committed ? "approved" : "pending")
                        .put("before", options.getFirst().before()).put("proposals", rows));
    }

    synchronized JSONObject offerHumanScaleRevision(JSONObject input) throws Exception {
        SpatialScene.keys(input,"id","widthM","worktopXM","findAlternative","compareAlternatives","minimumMargins");
        var source=read(input.getString("id"));
        var handoff=source.optJSONObject("humanScaleHandoff");
        if (handoff==null) throw new IllegalArgumentException("Open a verified recipient handoff before proposing a revision.");
        HumanScaleHandoff.replay(source,nativeDir);
        boolean findAlternative=input.has("findAlternative") && input.getBoolean("findAlternative");
        boolean compare=input.has("compareAlternatives") && input.getBoolean("compareAlternatives");
        if (findAlternative && compare)
            throw new IllegalArgumentException("Choose either the nearest position or compare both directions.");
        var edit=HumanScaleRevision.edit(input);
        if (edit.minimums() != null && !compare)
            throw new IllegalArgumentException("Use the worktop comparison to apply minimum margins.");
        if (compare) {
            var options=HumanScaleRevision.comparePlacements(source,handoff,edit.asComparison(),nativeDir);
            var payload=HumanScaleRevision.comparisonPayload(options);
            return new JSONObject().put("before",options.getFirst().before())
                    .put("proposals",new JSONArray(options.stream().map(HumanScaleRevision.Review::summary).toList()))
                    .put("comparison",payload.has("proposals")).put("download",HumanScaleHandoff.download(payload));
        }
        var review=HumanScaleRevision.offer(source,handoff,edit,findAlternative,nativeDir);
        return review.summary().put("download",HumanScaleHandoff.download(review.proposal()));
    }

    private static void requireSenderProposalChannel(JSONObject scene) {
        if (scene.has("worktopOrigin"))
            throw new IllegalArgumentException("Use Chat to measure a new recipient worktop edit and approve it locally.");
    }

    synchronized JSONObject stageHumanScaleRevision(JSONObject input) throws Exception {
        SpatialScene.keys(input, "id", "text");
        var source = read(input.getString("id"));
        requireSenderProposalChannel(source);
        var transfer = HumanScaleRevision.parseTransfer(input.getString("text"));
        var handoff = senderHandoff(source);
        var proposals = doorwayProposals(source);
        int previousCount = proposals.size();
        for (var proposal : transfer.proposals()) proposals.putIfAbsent(proposal.getString("sha256"), proposal);
        boolean duplicate = previousCount == proposals.size();
        if (proposals.size() > HumanScaleRevisionLedger.LIMIT)
            throw new IllegalStateException("This doorway already has 32 retained proposals.");
        var checked = new HashMap<String, HumanScaleRevision.Review>();
        for (var review : HumanScaleRevision.verifyTransfer(source, handoff, transfer, nativeDir))
            checked.put(review.proposal().getString("sha256"), review);
        var report = replayDoorwayProposals(source, handoff, proposals.values(), null, checked);
        if (!duplicate)
            HumanScaleRevisionLedger.save(revisionReviewFile(source.getString("id")), proposals.values());
        return report.put("duplicate", duplicate);
    }

    synchronized JSONObject reviewHumanScaleRevision(JSONObject input, boolean approval) throws Exception {
        if (approval) SpatialScene.keys(input, "id", "sha256");
        else SpatialScene.keys(input, "id");
        var source = read(input.getString("id"));
        requireSenderProposalChannel(source);
        var proposals = doorwayProposals(source);
        if (proposals.isEmpty()) {
            if (approval) throw new IllegalArgumentException("Import and review a doorway proposal first.");
            return new JSONObject().put("status", "empty").put("proposals", new JSONArray());
        }
        String selected = approval ? input.getString("sha256") : null;
        if (approval && !proposals.containsKey(selected))
            throw new IllegalArgumentException("Approve an exact retained doorway proposal.");
        return replayDoorwayProposals(source, senderHandoff(source), proposals.values(), selected, Map.of());
    }

    private Map<String, JSONObject> doorwayProposals(JSONObject source) throws Exception {
        String sourceId = source.getString("id");
        var proposals = HumanScaleRevisionLedger.load(revisionReviewFile(sourceId));
        // A committed scene is the durable approval. Include older approvals even if a
        // single-proposal checkpoint written by Edition 290 was later replaced.
        for (var scene : scenes.values()) {
            var approved = scene.optJSONObject("humanScaleRevision");
            if (approved == null || !sourceId.equals(approved.optString("sourceSceneId"))) continue;
            validate(scene);
            proposals.putIfAbsent(approved.getString("sha256"), approved);
        }
        return proposals;
    }

    private JSONObject replayDoorwayProposals(JSONObject source, JSONObject handoff, Collection<JSONObject> proposals,
                                             String selected, Map<String, HumanScaleRevision.Review> checked) throws Exception {
        var reviews = new ArrayList<HumanScaleRevision.Review>();
        HumanScaleRevision.Review choice = null;
        boolean hasApproval = false;
        for (var proposal : proposals) {
            String digest = proposal.getString("sha256");
            HumanScaleRevision.bind(handoff, proposal);
            var replay = checked.get(digest);
            if (replay == null) replay = HumanScaleRevision.replay(source, handoff, proposal, nativeDir);
            HumanScaleRevision.compare(replay, proposal);
            reviews.add(replay);
            if (digest.equals(selected)) choice = replay;
            hasApproval |= approvedDoorwayScene(replay) != null;
        }
        if (choice != null && approvedDoorwayScene(choice) == null) {
            if (hasApproval) throw new IllegalStateException("This source already has an approved doorway revision.");
            String obstruction = HumanScaleRevision.approvalBlock(choice);
            if (!obstruction.isEmpty()) throw new IllegalStateException(obstruction);
            available();
            if (scenes.size() >= 32) throw new IllegalStateException("Spatial import history limit reached (32)");
            retainScene(choice.candidate().put("humanScaleRevision", choice.proposal()).put("importedAt", Instant.now().toString()));
            hasApproval = true;
        }
        var rows = new JSONArray();
        for (var review : reviews) {
            String sceneId = approvedDoorwayScene(review);
            var row = new JSONObject().put("proposal", review.proposal()).put("after", review.after())
                    .put("status", sceneId != null ? "approved" : hasApproval ? "not-chosen" : "pending");
            if (sceneId != null) row.put("sceneId", sceneId);
            String obstruction = HumanScaleRevision.approvalBlock(review);
            if (!obstruction.isEmpty() && sceneId == null) row.put("approvalBlock", obstruction);
            rows.put(review.details(row));
        }
        return new JSONObject().put("status", hasApproval ? "approved" : "pending")
                .put("before", handoff.getJSONObject("expected")).put("proposals", rows);
    }

    private String approvedDoorwayScene(HumanScaleRevision.Review review) {
        String id = review.candidate().getString("id");
        var existing = scenes.get(id);
        if (existing == null) return null;
        if (!review.proposal().similar(existing.optJSONObject("humanScaleRevision")))
            throw new IllegalStateException("The existing doorway revision differs from the reviewed proposal.");
        var parent = scenes.get(review.proposal().getString("sourceSceneId"));
        if (parent != null && parent.has("worktopOrigin")) validate(existing);
        return id;
    }

    private void validateHumanScaleRevision(JSONObject scene) {
        var proposal=scene.getJSONObject("humanScaleRevision");
        HumanScaleRevision.check(proposal);
        var parent=scenes.get(proposal.getString("sourceSceneId"));
        var edit=HumanScaleRevision.edit(proposal);
        if (parent==null || !parent.getString("sourceSha256").equals(proposal.getString("sourceSha256")) ||
                !scene.getString("sourceSha256").equals(proposal.getString("revisedSourceSha256")) ||
                !scene.getString("id").equals(HumanScaleRevision.candidateId(edit,proposal.getString("handoffSha256"),scene.getString("sourceSha256"))) ||
                !scene.getString("sourceText").equals(HumanScaleRevision.revisedSource(parent,edit)))
            throw new IllegalStateException("The saved doorway revision differs from its protected source.");
        validateDefinition(parent);
        if (parent.has("worktopOrigin") && (!parent.getJSONObject("worktopOrigin").similar(scene.optJSONObject("worktopOrigin")) ||
                !scene.has("worktopLocalApproval")))
            throw new IllegalStateException("A recipient worktop revision needs its attached evidence and a fresh local approval.");
    }

    private Path revisionReviewFile(String sourceId) {
        return file.resolveSibling("human-scale-reviews").resolve(sourceId+".json");
    }

    synchronized void retainAisleEdit(JSONObject candidate, JSONObject binding) throws Exception {
        available();
        String id = candidate.getString("id");
        if (scenes.containsKey(id)) {
            var existing = read(id);
            if (!candidate.getString("sourceSha256").equals(existing.getString("sourceSha256")) ||
                    !binding.similar(existing.optJSONObject("loadingAisle")))
                throw new IllegalStateException("The existing aisle revision differs from the checked edit.");
            return;
        }
        if (scenes.size() >= 32) throw new IllegalStateException("Spatial import history limit reached (32)");
        retainScene(copy(candidate).put("importedAt", Instant.now().toString()).put("loadingAisle",binding));
    }
    private record MeshChange(JSONObject definition, JSONObject evidence, String previewSha256, String encoded) {}

    synchronized JSONObject previewMesh(JSONObject input) {
        SpatialScene.keys(input, "id", "objectId", "triangle", "distanceM", "mode", "index", "edge", "deltaM", "refreshCollider");
        var edit = meshChange(input);
        return new JSONObject().put("previewSha256", edit.previewSha256)
                .put("evidence", edit.evidence).put("visualMesh", edit.encoded);
    }

    synchronized JSONObject saveMesh(JSONObject input) throws Exception {
        SpatialScene.keys(input, "id", "objectId", "triangle", "distanceM", "previewSha256", "mode", "index", "edge", "deltaM", "refreshCollider");
        available();
        var edit = meshChange(input);
        if (!edit.previewSha256.equals(input.getString("previewSha256"))) {
            throw new IllegalArgumentException("Preview the current face or component and its settings before saving.");
        }
        String definition = edit.definition.toString();
        String id = UUID.nameUUIDFromBytes(("mesh-extrusion:" + edit.previewSha256).getBytes(StandardCharsets.UTF_8)).toString();
        if (scenes.containsKey(id)) return read(id);
        if (scenes.size() >= 32) throw new IllegalStateException("Spatial import history limit reached (32)");
        var scene = SpatialScene.parse(definition, id)
                .put("importedAt", Instant.now().toString())
                .put("meshEdit", edit.evidence.put("definitionSha256", MeasurementStore.hash(definition)));
        return retainScene(scene);
    }

    synchronized JSONObject qualifyMesh(JSONObject input) throws Exception {
        SpatialScene.keys(input,"id","objectId","view","elevationDeg");
        available();
        int elevation = (int)SpatialScene.number(input,"elevationDeg",0,60);
        if ((elevation != 0 && elevation != 60) || elevation != input.getDouble("elevationDeg"))
            throw new IllegalArgumentException("Choose a level or 60° elevated witness.");
        var edited = read(input.getString("id"));
        var edit = edited.optJSONObject("meshEdit");
        if (edit == null) throw new IllegalArgumentException("Select a saved mesh edit before qualifying.");
        var original = read(edit.getString("sceneId"));
        var reconstruction = original.optJSONObject("reconstruction");
        if (reconstruction == null || reconstruction.has("viewSource")
                || !BrowserViewTrace.POLICY.equals(reconstruction.optString("policy")))
            throw new IllegalArgumentException("Save a direct edit of an original registered browser reconstruction first.");
        byte[] originals = SpriteWorkshop.read(reconstructionSource(original.getString("id")),
                SpatialReconstruction.LIMIT,reconstruction.getString("sourceSha256"));
        byte[] witness = input.getJSONObject("view").toString().getBytes(StandardCharsets.UTF_8);
        if (witness.length > SpatialMeshQualification.MAX_CAPTURE_BYTES)
            throw new IllegalArgumentException("Choose a browser witness up to 1.2 MB.");
        var proof = SpatialMeshQualification.check(original,edited,input.getString("objectId"),originals,witness,elevation);
        String hash = WorldFrames.hash(proof), id = SpatialMeshQualification.sceneId(hash);
        if (scenes.containsKey(id)) return read(id);
        if (scenes.size() >= 32) throw new IllegalStateException("Spatial import history limit reached (32)");
        var scene = SpatialScene.parse(edited.getString("sourceText"),id)
                .put("importedAt",Instant.now().toString()).put("meshQualification",proof)
                .put("meshQualificationSha256",hash);
        Path target = meshWitness(id);
        Files.createDirectories(target.getParent());
        if (Files.exists(target,LinkOption.NOFOLLOW_LINKS))
            SpriteWorkshop.read(target,SpatialMeshQualification.MAX_CAPTURE_BYTES,proof.getString("captureSha256"));
        else SpriteWorkshop.replace(target,witness);
        return retainScene(scene);
    }

    synchronized JSONObject undoMesh(JSONObject input) {
        SpatialScene.keys(input, "id");
        available();
        var edited = read(input.getString("id"));
        var receipt = edited.optJSONObject("meshEdit");
        if (receipt == null) throw new IllegalArgumentException("This scene has no saved mesh edit to undo.");
        var parent = read(receipt.getString("sceneId"));
        var body = findSourceBody(parent, receipt.getString("sourceId"));
        if (!parent.getString("sourceSha256").equals(receipt.getString("sourceSha256"))
                || !body.getString("visualMesh").equals(receipt.getString("sourceMeshSha256"))) {
            throw new IllegalStateException("The previous mesh version changed.");
        }
        return parent;
    }

    private MeshChange meshChange(JSONObject input) {
        var parent = read(input.getString("id"));
        requireStandardEditor(parent);
        var body = SpatialScene.object(parent, input.getString("objectId"));
        if (!body.has("visualMesh")) throw new IllegalArgumentException("Select a triangle prop first.");
        var source = SpatialGlb.asset(parent, body);
        String mode = input.optString("mode", "extrude");
        boolean refresh = mode.equals("fit") || input.has("refreshCollider") && input.getBoolean("refreshCollider");
        var result = switch (mode) {
            case "extrude" -> SpatialFaceExtrusion.apply(source,
                    SpatialMeshComponents.integer(input, "triangle", source.indices().length / 3 - 1),
                    SpatialScene.number(input, "distanceM", .001, 1));
            case "fit" -> new SpatialFaceExtrusion.Result(source, new JSONObject().put("mode", "fit")
                    .put("sourceMeshSha256", source.key()).put("triangles", source.indices().length / 3));
            default -> SpatialMeshComponents.move(source, input);
        };
        var mesh = result.mesh();
        var proof = result.evidence().put("sceneId", parent.getString("id"))
                .put("sourceSha256", parent.getString("sourceSha256")).put("objectId", body.getString("id"))
                .put("sourceId", body.getString("sourceId")).put("colliderSizeM", body.getJSONArray("size"));
        var definition = new JSONObject(parent.getString("sourceText"));
        var assets = definition.getJSONObject("visualMeshes");
        String previous = body.getString("visualMesh");
        if (refresh) {
            var fit = SpatialMeshComponents.fit(mesh);
            var shift = ObserverGeometry.rotate(fit.center(), body.getJSONArray("rotation"), false);
            var target = findSourceBody(definition, body.getString("sourceId"));
            moveCentre(target, "position", shift);
            target.put("size", new JSONArray(fit.size()));
            var timeline = definition.optJSONObject("translationAnimation");
            var keys = timeline == null ? null : timeline.getJSONObject("tracks").optJSONArray(body.getString("sourceId"));
            if (keys != null) for (Object raw : keys) moveCentre((JSONObject) raw, "positionM", shift);
            proof.put("colliderSizeM", target.getJSONArray("size")).put("colliderCentreShiftM", new JSONArray(shift));
            mesh = fit.mesh();
        }
        String updated = mesh.key();
        proof.put("meshSha256", updated);
        String previewSha256 = WorldFrames.hash(proof);
        boolean stillUsed = false;
        for (Object raw : definition.getJSONArray("objects")) {
            var object = (JSONObject) raw;
            if (object.getString("sourceId").equals(body.getString("sourceId"))) object.put("visualMesh", updated);
            else if (previous.equals(object.optString("visualMesh"))) stillUsed = true;
        }
        if (!stillUsed) assets.remove(previous);
        String encoded = mesh.encoded();
        assets.put(updated, encoded);
        String title = definition.getString("title");
        String suffix = mode.equals("extrude") ? " · extruded" : mode.equals("fit") ? " · collider fit" : " · mesh edit";
        definition.put("title", title.substring(0, Math.min(120-suffix.length(), title.length())) + suffix);
        var provenance = definition.getJSONObject("source");
        String note = (mode.equals("extrude") ? "Planar extrusion" : "Mesh "+mode)+" from scene SHA-256 " + parent.getString("sourceSha256") + ". " + provenance.getString("note");
        provenance.put("note", note.substring(0, Math.min(1000, note.length())));
        if (refresh) SpatialScene.parse(definition.toString(), parent.getString("id"));
        return new MeshChange(definition, proof, previewSha256, result.mesh().encoded());
    }

    private static void moveCentre(JSONObject object, String key, double[] shift) {
        object.put(key, new JSONArray(ObserverGeometry.add(ObserverGeometry.v(object.getJSONArray(key)), shift)));
    }

    synchronized JSONObject previewAnimation(JSONObject input) {
        SpatialScene.keys(input,"id","sourceId","keys");
        var scene=read(input.getString("id"));
        var animation=input.has("keys") ? TranslationTimeline.edit(scene,input.getString("sourceId"),input.getJSONArray("keys"))
                : scene.getJSONObject("translationAnimation");
        return TranslationTimeline.sample(animation);
    }

    synchronized JSONObject saveAnimation(JSONObject input) throws Exception {
        SpatialScene.keys(input,"id","sourceId","keys");
        var parent=read(input.getString("id"));
        requireStandardEditor(parent);
        var animation=TranslationTimeline.edit(parent,input.getString("sourceId"),input.getJSONArray("keys"));
        var definition=new JSONObject(parent.getString("sourceText")).put("translationAnimation",animation);
        var source=definition.getJSONObject("source");
        String note="Translation timeline from scene SHA-256 "+parent.getString("sourceSha256")+". "+source.getString("note");
        source.put("note",note.substring(0,Math.min(1000,note.length())));
        String title=definition.getString("title");
        if (!parent.has("translationAnimation")) definition.put("title",title.substring(0,Math.min(105,title.length()))+" · animation");
        return importScene(definition.toString());
    }

    public synchronized JSONObject importGlb(byte[] bytes) throws Exception {
        available();
        if (scenes.size()>=32) throw new IllegalStateException("Spatial import history limit reached (32)");
        String sha=MapDefinition.sha(bytes);
        String id=UUID.randomUUID().toString();
        var scene=SpatialScene.parse(SpatialGlb.importScene(bytes).toString(),id)
                .put("importedAt",Instant.now().toString()).put("glbSha256",sha);
        Path source=glbFile(id);
        Files.createDirectories(source.getParent());
        Files.write(source,bytes,StandardOpenOption.CREATE_NEW);
        try { return retainScene(scene); }
        catch (Exception error) {
            try { Files.deleteIfExists(source); }
            catch (Exception cleanup) { error.addSuppressed(cleanup); }
            throw error;
        }
    }
    synchronized JSONObject reviewCarry(JSONObject input) throws Exception {
        available();
        return carries.review(read(input.getString("sceneId")),input);
    }

    synchronized JSONObject readCarry(JSONObject input) throws Exception {
        SpatialScene.keys(input,"sceneId","id");
        return carries.read(read(input.getString("sceneId")),input.getString("id"));
    }

    synchronized JSONObject latestCarry() throws Exception {
        var reference=carries.latestReference();
        return reference.isEmpty()?reference:readCarry(reference);
    }

    synchronized JSONObject approveCarry(JSONObject input) throws Exception {
        available();
        return carries.approve(read(input.getString("sceneId")),input);
    }

    synchronized JSONObject reviewProp(JSONObject args) {
        available();
        var parent=read(args.getString("sceneId"));
        requireStandardEditor(parent);
        var review=SpatialPropCopy.review(parent,args);
        return new JSONObject().put("review",review).put("approvalSha256",WorldFrames.hash(review));
    }
    synchronized JSONObject copyProp(JSONObject input) throws Exception {
        SpatialScene.keys(input,"args","approvalSha256");
        var args=input.getJSONObject("args");
        var parent=read(args.getString("sceneId"));
        requireStandardEditor(parent);
        var review=SpatialPropCopy.review(parent,args);
        String digest=WorldFrames.hash(review);
        if (!digest.equals(input.getString("approvalSha256")))
            throw new IllegalStateException("Approve the exact selected prop, source and transform.");
        String id=UUID.nameUUIDFromBytes(("spatial-prop-copy-v1:"+digest).getBytes(StandardCharsets.UTF_8)).toString();
        if (scenes.containsKey(id)) return read(id);
        available();
        if (scenes.size()>=32) throw new IllegalStateException("Spatial import history limit reached (32)");
        var scene=SpatialScene.parse(SpatialPropCopy.definition(parent,review).toString(),id);
        var checked=SpatialPropCopy.verifyNative(scene,review,nativeDir);
        var replay=SpatialPropCopy.verifyNative(scene,review,nativeDir);
        if (!checked.similar(replay)) throw new IllegalStateException("The independent native collision replay differs.");
        var receipt=new JSONObject().put("review",review).put("approvalSha256",digest).put("verify",checked).put("replay",replay);
        return retainScene(scene.put("importedAt",Instant.now().toString()).put("propCopy",receipt)
                .put("propCopySha256",WorldFrames.hash(receipt)));
    }

    synchronized JSONObject openPlacementExchange(JSONObject input) throws Exception {
        return exchange.open(input);
    }

    synchronized JSONObject latestPlacementExchange(JSONObject input) throws Exception {
        return exchange.latest(input);
    }

    synchronized JSONObject replayPlacementExchange(JSONObject input) throws Exception {
        available();
        return exchange.replay(input);
    }

    synchronized JSONObject comparePlacementColliders(JSONObject input, boolean sweep) throws Exception {
        available();
        return exchange.compareCollider(input,sweep);
    }

    synchronized JSONObject readRecipientEvidence(JSONObject input) throws Exception {
        SpatialScene.keys(input,"sceneId");
        var scene = read(input.getString("sceneId"));
        var link = scene.getJSONObject("recipientBranch");
        var root = scenes.get(link.getString("rootId"));
        return exchange.attached(link.getString("archiveSha256"),root.getJSONObject("recipientBaseReplay"));
    }

    synchronized JSONObject forkPlacementExchange(JSONObject input) throws Exception {
        SpatialScene.keys(input,"id","replaySha256");
        available();
        var checked = exchange.forkSource(input.getString("id"),input.getString("replaySha256"));
        var link = RecipientLevelEdit.provenance(checked.bundle(),checked.replay());
        String root = link.getString("rootId");
        if (scenes.containsKey(root)) return read(recipientHead(root));
        requireRecipientSpace();
        return retainScene(RecipientLevelEdit.root(checked.bundle(),checked.replay(),Instant.now().toString()));
    }

    synchronized JSONObject reviewRecipientEdit(JSONObject input) throws Exception {
        available();
        var parent = currentRecipient(input.getString("sceneId"));
        var review = RecipientLevelEdit.plan(parent,input);
        var candidate = RecipientLevelEdit.candidate(parent,review,WorldFrames.hash(review));
        SpatialLevelPlacement.playable(candidate,review,RecipientLevelEdit.propKey(review));
        String id = recipientEdits.saveReview(review,"latest-"+parent.getString("id"));
        return recipientEditStatus(id,review,candidate);
    }

    synchronized JSONObject latestRecipientEdit(JSONObject input) throws Exception {
        SpatialScene.keys(input,"sceneId");
        var parent = read(input.getString("sceneId"));
        String root = parent.getJSONObject("recipientBranch").getString("rootId");
        String head = recipientHead(root);
        if (!head.equals(parent.getString("id"))) return new JSONObject().put("status","superseded").put("sceneId",head);
        String id = recipientEdits.latestId("latest-"+head);
        if (id.isEmpty()) return new JSONObject();
        var review = recipientEdits.readReview(id);
        return recipientEditStatus(id,review,RecipientLevelEdit.candidate(parent,review,id));
    }

    synchronized JSONObject recipientRoutingTarget(String sceneId) throws Exception {
        if (sceneId.isEmpty()) return new JSONObject();
        var parent = read(sceneId);
        if (!parent.has("recipientBranch")) return new JSONObject();
        var target = new JSONObject().put("sceneId",sceneId).put("sceneTitle",parent.getString("title"));
        var status = latestRecipientEdit(new JSONObject().put("sceneId",sceneId));
        if ("review".equals(status.optString("status")) && status.getJSONObject("review").has("collider"))
            target.put("reviewId",status.getString("reviewId")).put("collider",status.getJSONObject("review").getJSONObject("collider"));
        return target;
    }

    synchronized JSONObject startRecipientMission(JSONObject input) throws Exception {
        return startRecipientMission(input,null);
    }

    synchronized JSONObject startRecipientMission(JSONObject input, JSONObject routing) throws Exception {
        SpatialScene.keys(input,"reviewId","request");
        available();
        String id = input.getString("reviewId");
        var review = recipientEdits.readReview(id);
        if (!review.has("collider")) throw new IllegalArgumentException("Choose a collider size review.");
        var parent = currentRecipient(review.getJSONObject("parent").getString("sceneId"));
        requireCurrentRecipientReview(id,parent);
        if (recipientEdits.approved(id)) throw new IllegalStateException("Choose a collider review that is still pending approval.");
        if (routing != null && !recipientRoutingTarget(parent.getString("id")).similar(routing.getJSONObject("target")))
            throw new IllegalStateException("The routed collider proposal changed before comparison.");
        recipientMissions.start(id,parent,review,SpatialScene.text(input,"request",300),routing);
        return compareRecipientEdit(new JSONObject().put("reviewId",id));
    }

    synchronized JSONObject latestRecipientMission(JSONObject input) throws Exception {
        SpatialScene.keys(input);
        var mission = recipientMissions.latest();
        if (mission == null) return new JSONObject();
        String id = mission.getString("reviewId");
        var review = recipientEdits.readReview(id);
        var parent = read(mission.getString("parentSceneId"));
        if (!mission.getJSONObject("parent").similar(SpatialPropCopy.binding(parent))
                || !mission.getJSONObject("review").similar(review))
            throw new IllegalStateException("The mission source or saved review changed.");
        var candidate = RecipientLevelEdit.candidate(parent,review,id);
        var result = WorldFrames.copy(mission);
        var comparison = result.optJSONObject("comparison");
        if (comparison != null && recipientSweep(id,review,parent,candidate).validated(comparison,true) == null)
            throw new IllegalStateException("The mission comparison changed.");
        result.put("sceneTitle",parent.getString("title"));
        var approval = result.optJSONObject("approval");
        boolean approved = recipientEdits.approved(id);
        if (approval != null)
            result.put("approvalConfirmed",approved && comparison != null
                    && id.equals(approval.getString("reviewId"))
                    && comparison.getString("sha256").equals(approval.getString("comparisonSha256")));
        String revision = RecipientLevelEdit.revisionId(id);
        if (scenes.containsKey(revision)) {
            var committed = read(revision);
            result.put("revision",new JSONObject().put("sceneId",revision)
                    .put("receiptSha256",committed.getString("recipientEditSha256"))
                    .put("receipt",committed.getJSONObject("recipientEdit")));
        } else if (!parent.getString("id").equals(recipientHead(parent.getJSONObject("recipientBranch").getString("rootId")))
                || !id.equals(recipientEdits.latestId("latest-"+parent.getString("id")))) {
            result.put("superseded",true);
        }
        var export = result.optJSONObject("export");
        if (export != null) {
            boolean exact = result.optBoolean("approvalConfirmed") && result.has("revision")
                    && revision.equals(export.getString("sceneId"));
            result.put("exportAvailable",exact && recipientMissions.available(id,export));
        }
        return result;
    }

    synchronized JSONObject exportRecipientMission(JSONObject input) throws Exception {
        SpatialScene.keys(input,"reviewId");
        available();
        String id = input.getString("reviewId");
        var mission = recipientMissions.read(id);
        if (mission == null) throw new IllegalArgumentException("Choose a saved collider mission.");
        var comparison = mission.optJSONObject("comparison");
        var approval = mission.optJSONObject("approval");
        if (comparison == null || approval == null || !recipientEdits.approved(id)
                || !comparison.getString("sha256").equals(approval.getString("comparisonSha256")))
            throw new IllegalStateException("Approve the verified comparison in this mission before exporting.");
        var review = recipientEdits.readReview(id);
        var parent = read(mission.getString("parentSceneId"));
        var candidate = RecipientLevelEdit.candidate(parent,review,id);
        if (!mission.getJSONObject("parent").similar(SpatialPropCopy.binding(parent))
                || !mission.getJSONObject("review").similar(review) || !id.equals(approval.getString("reviewId"))
                || recipientSweep(id,review,parent,candidate).validated(comparison,true) == null)
            throw new IllegalStateException("The mission evidence changed.");
        String sceneId = RecipientLevelEdit.revisionId(id);
        if (!scenes.containsKey(sceneId)) throw new IllegalStateException("Run the approved native checks before exporting.");
        var data = exportRecipientRevision(new JSONObject().put("sceneId",sceneId));
        return recipientMissions.export(id,data);
    }

    synchronized JSONObject compareRecipientEdit(JSONObject input) throws Exception {
        SpatialScene.keys(input,"reviewId");
        available();
        String id = input.getString("reviewId");
        var review = recipientEdits.readReview(id);
        if (!review.has("collider")) throw new IllegalArgumentException("Choose a collider size review.");
        var parent = currentRecipient(review.getJSONObject("parent").getString("sceneId"));
        requireCurrentRecipientReview(id,parent);
        var candidate = RecipientLevelEdit.candidate(parent,review,id);
        var comparison = recipientSweep(id,review,parent,candidate).run(nativeDir,true);
        recipientMissions.compared(id,comparison);
        SpriteWorkshop.replace(recipientSweepPath(id),comparison.toString().getBytes(StandardCharsets.UTF_8));
        return recipientEditStatus(id,review,candidate);
    }

    private ColliderApproachSweep recipientSweep(String id, JSONObject review, JSONObject parent, JSONObject candidate) {
        return new ColliderApproachSweep(ColliderApproachComparison.draft(parent,candidate,review,id));
    }

    private Path recipientSweepPath(String id) {
        return file.resolveSibling("recipient-edits").resolve(id+".sweep.json");
    }

    private void requireCurrentRecipientReview(String id, JSONObject parent) throws Exception {
        if (!id.equals(recipientEdits.latestId("latest-"+parent.getString("id"))))
            throw new IllegalStateException("This review was replaced. Open the current preview before comparing or approving its evidence.");
    }

    synchronized JSONObject approveRecipientEdit(JSONObject input) throws Exception {
        SpatialScene.keys(input,"reviewId","approvalSha256","comparisonSha256");
        available();
        String id = input.getString("reviewId");
        if (!id.equals(input.getString("approvalSha256")))
            throw new IllegalArgumentException("Approve the exact saved local edit.");
        var review = recipientEdits.readReview(id);
        String revision = RecipientLevelEdit.revisionId(id);
        if (scenes.containsKey(revision)) return recipientEditStatus(id,review,read(revision));
        var parent = currentRecipient(review.getJSONObject("parent").getString("sceneId"));
        var candidate = RecipientLevelEdit.candidate(parent,review,id);
        SpatialLevelPlacement.playable(candidate,review,RecipientLevelEdit.propKey(review));
        if (input.has("comparisonSha256")) {
            requireCurrentRecipientReview(id,parent);
            var evidence = review.has("collider") ? recipientSweep(id,review,parent,candidate).read(recipientSweepPath(id),true) : null;
            if (evidence == null || !input.getString("comparisonSha256").equals(evidence.getString("sha256")))
                throw new IllegalStateException("The selected comparison changed. Run it again before approving with its evidence.");
            recipientMissions.approve(id,evidence);
        }
        recipientEdits.approve(id);
        return recipientEditStatus(id,review,candidate);
    }

    synchronized JSONObject runRecipientEdit(JSONObject input) throws Exception {
        SpatialScene.keys(input,"reviewId");
        available();
        String id = input.getString("reviewId");
        var review = recipientEdits.readReview(id);
        if (!recipientEdits.approved(id))
            throw new IllegalStateException("Approve this exact local edit before running it.");
        String revision = RecipientLevelEdit.revisionId(id);
        if (scenes.containsKey(revision)) return recipientEditStatus(id,review,read(revision));
        var parent = currentRecipient(review.getJSONObject("parent").getString("sceneId"));
        var candidate = RecipientLevelEdit.candidate(parent,review,id);
        requireRecipientSpace();
        String prop = RecipientLevelEdit.propKey(review);
        var verified = SpatialLevelPlacement.verifyNative(candidate,review,nativeDir,prop);
        var repeat = SpatialLevelPlacement.verifyNative(candidate,review,nativeDir,prop);
        if (!verified.similar(repeat)) throw new IllegalStateException("The independent local edit runs did not agree.");
        var receipt = new JSONObject().put("reviewId",id).put("review",review).put("measured",verified).put("repeat",repeat);
        var saved = retainScene(RecipientLevelEdit.commit(candidate,parent,receipt,Instant.now().toString()));
        return recipientEditStatus(id,review,saved);
    }

    synchronized JSONObject exportRecipientRevision(JSONObject input) throws Exception {
        SpatialScene.keys(input,"sceneId");
        var head = read(input.getString("sceneId"));
        if (!head.has("recipientEdit")) throw new IllegalStateException("Complete a verified local edit before exporting a revision.");
        var stages = new ArrayList<JSONObject>();
        var root = head;
        while (root.has("recipientEdit")) {
            var receipt = root.getJSONObject("recipientEdit");
            stages.add(new JSONObject().put("approvalSha256",receipt.getString("reviewId"))
                    .put("receiptSha256",root.getString("recipientEditSha256")).put("receipt",receipt)
                    .put("importedAt",root.getString("importedAt")));
            root = olderScene(root,receipt.getJSONObject("review"),"parent");
        }
        Collections.reverse(stages);
        String archive = root.getJSONObject("recipientBranch").getString("archiveSha256");
        return RecipientRevisionExchange.export(head,root,exchange.archiveBytes(archive),new JSONArray(stages));
    }

    private JSONObject recipientEditStatus(String id, JSONObject review, JSONObject scene) throws Exception {
        var result = new JSONObject().put("reviewId",id).put("review",review)
                .put("layout",SpatialLevelPlacement.playable(scene,review,RecipientLevelEdit.propKey(review)));
        var mission = recipientMissions.read(id);
        if (mission != null && mission.has("approval")) result.put("missionId",id);
        if (scene.has("recipientEdit")) return result.put("status","verified").put("sceneId",scene.getString("id"))
                .put("receipt",scene.getJSONObject("recipientEdit")).put("receiptSha256",scene.getString("recipientEditSha256"));
        Path path = recipientSweepPath(id);
        if (review.has("collider") && Files.exists(path,LinkOption.NOFOLLOW_LINKS)) {
            var parent = scenes.get(review.getJSONObject("parent").getString("sceneId"));
            var evidence = recipientSweep(id,review,parent,scene).read(path,true);
            if (evidence == null) result.put("comparisonUnavailable",true);
            else result.put("comparison",evidence);
        }
        return result.put("status",recipientEdits.approved(id) ? "approved" : "review");
    }

    private String recipientHead(String root) {
        String current = root;
        for (var scene : scenes.values()) {
            var receipt = scene.optJSONObject("recipientEdit");
            if (receipt != null && current.equals(receipt.getJSONObject("review").getJSONObject("parent").getString("sceneId")))
                current = scene.getString("id");
        }
        return current;
    }

    private JSONObject currentRecipient(String id) {
        var scene = read(id);
        var link = scene.optJSONObject("recipientBranch");
        if (link == null) throw new IllegalArgumentException("Choose a recipient copy of a replayed authored level.");
        if (!id.equals(recipientHead(link.getString("rootId"))))
            throw new IllegalStateException("A newer local revision exists. Review the edit on that revision.");
        return scene;
    }

    private void requireRecipientSpace() {
        if (scenes.size() >= 32) throw new IllegalStateException("Spatial import history limit reached (32)");
    }

    private static void requireStandardEditor(JSONObject scene) {
        if (scene.has("recipientBranch"))
            throw new IllegalStateException("Use the reviewed local pose editor for this recipient copy.");
    }

    synchronized JSONObject reviewPlacement(JSONObject input) throws Exception {
        available();
        var source = read(input.getString("sceneId"));
        var review = SpatialPlacement.plan(source,input);
        return placementStatus(placements.saveReview(review));
    }

    synchronized JSONObject reviewLevelPlacement(JSONObject input) throws Exception {
        available();
        var source = read(input.getString("sceneId"));
        var destination = currentPlacementDestination(input.getString("destinationId"));
        var review = SpatialLevelPlacement.plan(source,destination,input);
        return placementStatus(placements.saveReview(review));
    }

    private JSONObject currentPlacementDestination(String id) {
        for (var scene : scenes.values()) {
            var saved = scene.optJSONObject("levelPlacement");
            if (saved != null && id.equals(saved.getJSONObject("review").getJSONObject("destination").getString("sceneId")))
                throw new IllegalStateException("This destination already has a newer reviewed revision. Select that revision and review again.");
        }
        var destination = read(id);
        requireStandardEditor(destination);
        return destination;
    }

    private boolean levelPlacement(JSONObject review) {
        return SpatialLevelPlacement.FORMAT.equals(review.getString("format"));
    }

    private String placementSceneId(JSONObject review, String id) {
        return levelPlacement(review) ? SpatialLevelPlacement.sceneId(id) : SpatialPlacement.sceneId(id);
    }

    private JSONObject placementDefinition(JSONObject source, JSONObject review) {
        if (!levelPlacement(review)) return SpatialPlacement.definition(source,review);
        var destination = currentPlacementDestination(review.getJSONObject("destination").getString("sceneId"));
        return SpatialLevelPlacement.definition(source,destination,review);
    }

    private JSONObject verifyPlacement(JSONObject scene, JSONObject review) throws Exception {
        return levelPlacement(review) ? SpatialLevelPlacement.verifyNative(scene,review,nativeDir)
                : SpatialPlacement.verifyNative(scene,review,nativeDir);
    }

    synchronized JSONObject latestPlacement(JSONObject input) throws Exception {
        SpatialScene.keys(input);
        String id = placements.latestId();
        return id.isEmpty() ? new JSONObject() : placementStatus(id);
    }

    synchronized JSONObject approvePlacement(JSONObject input) throws Exception {
        available();
        SpatialScene.keys(input, "reviewId", "approvalSha256");
        String id = input.getString("reviewId");
        if (!id.equals(input.getString("approvalSha256")))
            throw new IllegalArgumentException("Approve the exact saved placement review.");
        var review = placements.readReview(id);
        if (scenes.containsKey(placementSceneId(review,id))) return placementStatus(id);
        var source = read(review.getJSONObject("source").getString("sceneId"));
        placementDefinition(source,review);
        placements.approve(id);
        return placementStatus(id);
    }

    synchronized JSONObject runPlacement(JSONObject input) throws Exception {
        available();
        SpatialScene.keys(input, "reviewId");
        String id = input.getString("reviewId");
        var review = placements.readReview(id);
        if (!placements.approved(id)) throw new IllegalStateException("Approve this placement before running contact trials.");
        String sceneId = placementSceneId(review,id);
        if (scenes.containsKey(sceneId)) return placementStatus(id);
        if (scenes.size()>=32) throw new IllegalStateException("Spatial import history limit reached (32)");
        var parent = read(review.getJSONObject("source").getString("sceneId"));
        var scene = SpatialScene.parse(placementDefinition(parent,review).toString(),sceneId);
        var measured = verifyPlacement(scene,review);
        var repeat = verifyPlacement(scene,review);
        if (!measured.similar(repeat)) throw new IllegalStateException("The independent native contact repeat differs.");
        var receipt = new JSONObject().put("reviewId",id).put("review",review).put("measured",measured).put("repeat",repeat);
        String key = levelPlacement(review) ? "levelPlacement" : "propPlacement";
        retainScene(scene.put("importedAt",Instant.now().toString()).put(key,receipt)
                .put(key+"Sha256",WorldFrames.hash(receipt)));
        return placementStatus(id);
    }

    synchronized JSONObject replayPlacement(JSONObject input) throws Exception {
        available();
        SpatialScene.keys(input, "reviewId");
        String id = input.getString("reviewId");
        var review = placements.readReview(id);
        var scene = read(placementSceneId(review,id));
        var original = scene.getJSONObject(levelPlacement(review) ? "levelPlacement" : "propPlacement");
        var fresh = verifyPlacement(scene,review);
        if (!fresh.similar(original.getJSONObject("measured"))) throw new IllegalStateException("Native placement replay differs.");
        return placementStatus(id).put("replayed",true);
    }

    synchronized JSONObject exportPlacement(JSONObject input) throws Exception {
        SpatialScene.keys(input, "reviewId", "kind");
        String id = input.getString("reviewId");
        var status = placementStatus(id);
        if (!"verified".equals(status.getString("status"))) throw new IllegalStateException("Verify the collision before exporting.");
        var scene = read(status.getString("sceneId"));
        if (scene.has("levelPlacement")) {
            String kind = input.getString("kind");
            String destinationText = null;
            if ("evidence".equals(kind)) {
                var destination = status.getJSONObject("review").getJSONObject("destination");
                destinationText = read(destination.getString("sceneId")).getString("sourceText");
            }
            return SpatialLevelPlacement.export(scene,kind,destinationText);
        }
        if (input.has("kind")) throw new IllegalArgumentException("The contact deck exports a collision bundle.");
        var source = read(status.getJSONObject("review").getJSONObject("source").getString("sceneId"));
        return SpatialPlacement.bundle(scene, source);
    }

    private JSONObject placementStatus(String id) throws Exception {
        var review = placements.readReview(id);
        var result = new JSONObject().put("reviewId",id).put("review",review)
                .put("status",placements.approved(id) ? "approved" : "review");
        String key = placementSceneId(review,id);
        if (levelPlacement(review) && !scenes.containsKey(key)) {
            var source = read(review.getJSONObject("source").getString("sceneId"));
            var preview = SpatialScene.parse(placementDefinition(source,review).toString(),key);
            result.put("layout",SpatialLevelPlacement.playable(preview,review));
        }
        if (scenes.containsKey(key)) {
            var scene = read(key);
            if (levelPlacement(review)) result.put("layout",SpatialLevelPlacement.playable(scene,review));
            String receipt = levelPlacement(review) ? "levelPlacement" : "propPlacement";
            result.put("status","verified").put("sceneId",key)
                    .put("evidence",scene.getJSONObject(receipt))
                    .put("evidenceSha256",scene.getString(receipt+"Sha256"));
        }
        return result;
    }

    synchronized JSONObject reconstruct(byte[] source) throws Exception {
        return retainReconstruction(source,SpatialReconstruction.POLICY);
    }

    private Path assemblyImage(String id, boolean witness) {
        return file.resolveSibling("image-assemblies").resolve(UUID.fromString(id)+(witness?".witness.png":".png"));
    }

    private Path assemblyGuide(String id) {
        return assemblyImage(id,false).resolveSibling(UUID.fromString(id)+".guide.png");
    }

    private Path assemblyAdditional(String id) {
        return assemblyImage(id,false).resolveSibling(UUID.fromString(id)+".additional.png");
    }

    private boolean assemblySource(JSONObject scene) {
        var proof = scene.optJSONObject("reconstruction");
        return proof!=null && !scene.has("imageAssembly") && BrowserViewTrace.POLICY.equals(proof.optString("policy"));
    }

    private JSONObject readAssemblySource(String id) {
        var source = scenes.get(id);
        if (source==null || !assemblySource(source))
            throw new IllegalArgumentException("Choose an existing image model checked against a separate view.");
        return read(id);
    }

    synchronized JSONArray imageAssemblyAssets() {
        var result = new JSONArray();
        for (var scene : scenes.values()) if (assemblySource(scene))
            result.put(new JSONObject().put("id",scene.getString("id")).put("title",scene.getString("title"))
                    .put("sizeM",scene.getJSONArray("objects").getJSONObject(1).getJSONArray("size")));
        return result;
    }

    synchronized JSONObject createImageAssembly(JSONObject input) throws Exception {
        SpatialScene.keys(input,"layoutPng","guidePng","additionalPng","witnessPng","title","widthM","props","recoverYaw","cameraAngles","additionalCamera","cleanOccludedMask");
        available();
        var png = SpriteWorkshop.decode(input.getString("layoutPng"),ImageSceneAssembly.PNG_LIMIT);
        byte[] witness = input.has("witnessPng")
                ? SpriteWorkshop.decode(input.getString("witnessPng"),ImageSceneAssembly.PNG_LIMIT) : null;
        byte[] guide = input.has("guidePng")
                ? SpriteWorkshop.decode(input.getString("guidePng"),ImageSceneAssembly.PNG_LIMIT) : null;
        byte[] additional = input.has("additionalPng")
                ? SpriteWorkshop.decode(input.getString("additionalPng"),ImageSceneAssembly.PNG_LIMIT) : null;
        var plan = ImageSceneAssembly.plan(new JSONObject(input,"title","widthM","props","recoverYaw","cameraAngles","additionalCamera","cleanOccludedMask"),
                png,guide,additional,witness,this::readAssemblySource);
        String id = plan.id();
        if (scenes.containsKey(id)) return read(id);
        if (scenes.size()>=32) throw new IllegalStateException("Spatial import history limit reached (32)");
        var scene = SpatialScene.parse(plan.definition().toString(),id);
        boolean verifyRotation = input.has("recoverYaw") || guide!=null;
        boolean refinedTilt = input.has("cleanOccludedMask");
        var measured = ImageSceneAssembly.verify(scene,nativeDir,verifyRotation,guide!=null,refinedTilt);
        var repeat = ImageSceneAssembly.verify(scene,nativeDir,verifyRotation,guide!=null,refinedTilt);
        if (!measured.similar(repeat)) throw new IllegalStateException("The repeated native floor checks disagree.");
        var receipt = new JSONObject().put("binding",plan.binding()).put("measured",measured).put("repeat",repeat);
        retainAssemblyImage(assemblyImage(id,false),png);
        if (witness!=null) retainAssemblyImage(assemblyImage(id,true),witness);
        if (guide!=null) retainAssemblyImage(assemblyGuide(id),guide);
        if (additional!=null) retainAssemblyImage(assemblyAdditional(id),additional);
        var saved = retainScene(scene.put("importedAt",Instant.now().toString()).put("imageAssembly",receipt)
                .put("imageAssemblySha256",WorldFrames.hash(receipt)));
        if (guide!=null) verifiedTiltPlans.put(id,plan);
        return saved;
    }

    private void retainAssemblyImage(Path path, byte[] bytes) throws Exception {
        Files.createDirectories(path.getParent());
        if (Files.exists(path,LinkOption.NOFOLLOW_LINKS))
            SpriteWorkshop.read(path,ImageSceneAssembly.PNG_LIMIT,MapDefinition.sha(bytes));
        else SpriteWorkshop.replace(path,bytes);
    }

    private void validateImageAssembly(JSONObject scene) {
        try {
            var receipt = scene.getJSONObject("imageAssembly");
            var binding = receipt.getJSONObject("binding");
            String id = scene.getString("id");
            var png = SpriteWorkshop.read(assemblyImage(id,false),ImageSceneAssembly.PNG_LIMIT,
                    binding.getString("layoutSha256"));
            var registration = binding.optJSONObject("registration");
            byte[] witness = registration!=null
                    ? SpriteWorkshop.read(assemblyImage(id,true),ImageSceneAssembly.PNG_LIMIT,
                        registration.getString("witnessSha256")) : null;
            byte[] guide = registration!=null && registration.has("guideSha256")
                    ? SpriteWorkshop.read(assemblyGuide(id),ImageSceneAssembly.PNG_LIMIT,registration.getString("guideSha256")) : null;
            byte[] additional = registration!=null && registration.has("additionalSha256")
                    ? SpriteWorkshop.read(assemblyAdditional(id),ImageSceneAssembly.PNG_LIMIT,registration.getString("additionalSha256")) : null;
            var plan = guide==null?null:verifiedTiltPlans.get(id);
            if (plan==null) plan=ImageSceneAssembly.plan(binding.getJSONObject("input"),png,guide,additional,witness,this::readAssemblySource);
            else for (Object value : plan.binding().getJSONArray("props")) {
                var expected = ((JSONObject)value).getJSONObject("source");
                var original = readAssemblySource(expected.getString("sceneId"));
                if (!SpatialPropCopy.binding(original).similar(expected))
                    throw new IllegalStateException("A fitted prop's original model or images changed.");
            }
            if (!plan.id().equals(id) || !plan.binding().similar(binding)
                    || !plan.definition().similar(new JSONObject(scene.getString("sourceText")))
                    || !WorldFrames.hash(receipt).equals(scene.getString("imageAssemblySha256"))
                    || !receipt.getJSONArray("measured").similar(receipt.getJSONArray("repeat")))
                throw new IllegalStateException("The image-layout definition or measured evidence changed.");
            if (guide!=null) verifiedTiltPlans.put(id,plan);
        } catch (Exception error) {
            throw new IllegalStateException("Cannot recheck the layout PNG, registered views, source images and assembled scene.",error);
        }
    }

    synchronized JSONObject replayImageAssembly(JSONObject input) throws Exception {
        SpatialScene.keys(input,"id");
        available();
        var scene = read(input.getString("id"));
        var receipt = scene.getJSONObject("imageAssembly");
        var binding = receipt.getJSONObject("binding");
        var registration = binding.optJSONObject("registration");
        boolean releaseTilt = registration!=null && registration.has("guideSha256");
        boolean verifyRotation = binding.getJSONObject("input").has("recoverYaw") || releaseTilt;
        var local = ImageSceneAssembly.verify(scene,nativeDir,verifyRotation,releaseTilt,
                binding.getJSONObject("input").has("cleanOccludedMask"));
        if (!local.similar(receipt.getJSONArray("measured")))
            throw new IllegalStateException("The fresh native support check differs from the retained evidence.");
        return new JSONObject().put("id",scene.getString("id")).put("matched",true).put("measured",local);
    }

    synchronized JSONObject traceBrowser(byte[] source) throws Exception {
        return retainReconstruction(source,BrowserShapeTrace.FORMAT);
    }

    synchronized JSONObject traceBrowserForPlacement(byte[] bytes) throws Exception {
        available();
        if (bytes.length == 0 || bytes.length > SpatialReconstruction.LIMIT)
            throw new IllegalArgumentException("Choose a silhouette set up to 1.2 MB.");
        String format = new JSONObject(new String(bytes, StandardCharsets.UTF_8)).optString("format");
        if (!Set.of(BrowserViewTrace.FORMAT, BrowserViewTrace.FORMAT_ELEVATED).contains(format))
            throw new IllegalArgumentException("Placement needs registered browser views and a separate held-out view.");
        var source = traceBrowser(bytes);
        var binding = browserPlacementBinding(source);
        placements.saveBrowserSource(binding);
        return binding;
    }

    synchronized JSONObject resumeBrowserPlacement(JSONObject input) throws Exception {
        SpatialScene.keys(input);
        var saved = placements.latestBrowserSource();
        if (saved.isEmpty()) return saved;
        var source = read(saved.getJSONObject("source").getString("sceneId"));
        if (!browserPlacementBinding(source).similar(saved))
            throw new IllegalStateException("The saved browser placement source no longer matches the original reconstruction.");
        return saved;
    }

    private static JSONObject browserPlacementBinding(JSONObject source) {
        var reference = SpatialLevelPlacement.browserReference(source);
        if (reference == null) throw new IllegalStateException("A verified browser reconstruction is required.");
        String hash = source.getJSONObject("reconstruction").getString("meshSha256");
        for (Object raw : source.getJSONArray("objects")) {
            var body = (JSONObject) raw;
            if (hash.equals(body.optString("visualMesh")) && body.getDouble("massKg") > 0)
                return new JSONObject().put("source", SpatialPropCopy.binding(source))
                        .put("objectId", body.getString("id")).put("meshSha256", hash).put("reference", reference);
        }
        throw new IllegalStateException("The checked browser mesh is missing.");
    }

    synchronized JSONObject traceLibrary(JSONObject input) throws Exception {
        var original = library.registeredViews(input);
        return retainReconstruction(original.toString().getBytes(StandardCharsets.UTF_8), BrowserViewTrace.FORMAT_LIBRARY);
    }

    private JSONObject retainReconstruction(byte[] source, String format) throws Exception {
        if (source.length==0 || source.length>SpatialReconstruction.LIMIT)
            throw new IllegalArgumentException("Choose a silhouette set up to 1.2 MB.");
        String sha=MapDefinition.sha(source);
        String id=UUID.nameUUIDFromBytes((format+":"+sha).getBytes(StandardCharsets.UTF_8)).toString();
        if (scenes.containsKey(id)) return read(id);
        available();
        if (scenes.size()>=32) throw new IllegalStateException("Spatial import history limit reached (32)");
        var result = switch (format) {
            case BrowserViewTrace.FORMAT_LIBRARY -> BrowserViewTrace.build(source,
                    new JSONObject(new String(source, StandardCharsets.UTF_8)), true);
            case BrowserShapeTrace.FORMAT -> BrowserShapeTrace.build(source);
            default -> SpatialReconstruction.build(source);
        };
        String definition=result.definition().toString();
        var proof=result.evidence().put("definitionSha256",MeasurementStore.hash(definition));
        var scene=SpatialScene.parse(definition,id).put("importedAt",Instant.now().toString())
                .put("reconstruction",proof).put("reconstructionSha256",WorldFrames.hash(proof));
        Path original=reconstructionSource(id);
        Files.createDirectories(original.getParent());
        if (Files.exists(original)) verifyReconstructionSource(id,sha);
        else {
            Path pending=Files.createTempFile(original.getParent(),"reconstruction-",".pending");
            try {
                Files.write(pending,source);
                Files.move(pending,original,StandardCopyOption.ATOMIC_MOVE);
            } finally { Files.deleteIfExists(pending); }
        }
        return retainScene(scene);
    }

    synchronized JSONObject importHeightCollider(JSONObject approved) throws Exception {
        var definition=approved.getJSONObject("collider");
        String key=approved.getString("colliderApprovalSha256");
        String id=UUID.nameUUIDFromBytes(("height-collider:"+key).getBytes(StandardCharsets.UTF_8)).toString();
        if (scenes.containsKey(id)) {
            var existing=read(id);
            if (!new JSONObject(existing.getString("sourceText")).similar(definition))
                throw new IllegalStateException("Previously imported collider definition changed.");
            return existing;
        }
        available();
        if (scenes.size()>=32) throw new IllegalStateException("Spatial import history limit reached (32)");
        var source=new JSONObject().put("id",approved.getString("id")).put("colliderApprovalSha256",key)
                .put("evidenceSha256",approved.getString("evidenceSha256"));
        return retainScene(SpatialScene.parse(definition.toString(),id).put("importedAt",Instant.now().toString())
                .put("heightStudy",source));
    }

    private JSONObject retainScene(JSONObject scene) throws Exception {
        String id=scene.getString("id");
        scenes.put(id,scene);
        try { persist(); }
        catch (Exception error) { scenes.remove(id);throw error; }
        current=new JSONObject().put("sceneId",id).put("status","authored")
                .put("current",new JSONObject().put("tick",0).put("objects",scene.getJSONArray("objects")).put("gripping",false));
        return copy(scene);
    }
    public synchronized JSONArray list(){var out=new JSONArray();for(var s:scenes.values())out.put(new JSONObject().put("id",s.getString("id")).put("version",1).put("title",s.getString("title")).put("source",s.getJSONObject("source")).put("sourceSha256",s.getString("sourceSha256")).put("recipientRevision",s.opt("recipientRevision")));return out;}
    public synchronized JSONObject read(String id){UUID.fromString(id);var s=scenes.get(id);if(s==null)throw new IllegalArgumentException("Unknown spatial scene");validate(s);return copy(s);}
    public synchronized JSONObject snapshot(){return current==null?new JSONObject().put("status","idle"):copy(current);}
    public synchronized JSONObject stateForScene(String id){var s=read(id);if(current!=null&&current.optString("sceneId").equals(id))return copy(current);JSONObject last=null;for(var r:runs.values())if(r.getString("sceneId").equals(id)&&r.getString("status").equals("completed"))last=r;if(last!=null)return new JSONObject().put("id",last.getString("id")).put("sceneId",id).put("status","completed").put("current",last.getJSONObject("actual").getJSONObject("final")).put("verification",last.getJSONObject("verification"));return new JSONObject().put("sceneId",id).put("status","authored").put("current",new JSONObject().put("tick",0).put("objects",s.getJSONArray("objects")).put("gripping",false));}
    public synchronized void available(){if(closed||!active.isEmpty())throw new IllegalStateException("Wait for or cancel the owned spatial manipulation");}
    public synchronized JSONObject run(String id){UUID.fromString(id);var r=runs.get(id);if(r==null)throw new IllegalArgumentException("Unknown spatial run");return copy(r);}
    public synchronized boolean hasRun(String id){return runs.containsKey(id);}
    public synchronized JSONArray runs(){var out=new JSONArray();for(var r:runs.values())out.put(new JSONObject().put("id",r.getString("id")).put("sceneId",r.getString("sceneId")).put("status",r.getString("status")).put("createdAt",r.getString("createdAt")));return out;}
    public static JSONObject binding(JSONObject scene){return new JSONObject().put("sceneId",scene.getString("id")).put("version",1).put("sourceSha256",scene.getString("sourceSha256")).put("definitionSha256",MeasurementStore.hash(scene.toString()));}
    static JSONObject intent(JSONObject scene,String objectId,JSONArray displacement){var object=SpatialScene.object(scene,objectId);if(object.getDouble("massKg")<=0)throw new IllegalArgumentException("Select a dynamic object");var delta=SpatialScene.vector(displacement,6);if(ObserverGeometry.norm(delta)<.1||ObserverGeometry.norm(delta)>6||Math.abs(delta[1])>1e-8)throw new IllegalArgumentException("This procedure supports a 0.1..6 m horizontal displacement, ending at the source height");var target=ObserverGeometry.add(SpatialScene.vector(object.getJSONArray("position"),20),delta);for(double v:target)RampDefinition.range(v,-12,12,"target");return new JSONObject().put("binding",binding(scene)).put("objectId",objectId).put("sourceId",object.getString("sourceId")).put("displacementM",displacement).put("targetM",SpatialScene.array(target));}
    /** Four finite routes evaluated by native physics. No displayed world exists in these forks. */
    public JSONObject preview(JSONObject scene,String objectId,JSONArray displacement) throws Exception {
        var intent=intent(scene,objectId,displacement);var object=SpatialScene.object(scene,objectId);double[] start=SpatialScene.vector(object.getJSONArray("position"),20),target=SpatialScene.vector(intent.getJSONArray("targetM"),15),size=SpatialScene.vector(object.getJSONArray("size"),40);double radius=ObserverGeometry.norm(size)/2,top=Math.max(start[1],target[1]),left=Math.min(start[2],target[2]),right=Math.max(start[2],target[2]);
        for(Object raw:scene.getJSONArray("objects")){var o=(JSONObject)raw;if(o.getDouble("massKg")>0)continue;double[] p=SpatialScene.vector(o.getJSONArray("position"),20),s=SpatialScene.vector(o.getJSONArray("size"),40);double r=ObserverGeometry.norm(s)/2;double upper=p[1]+s[1]/2;if(upper<=Math.min(start[1],target[1])-.05)continue;top=Math.max(top,p[1]+r);left=Math.min(left,p[2]-r);right=Math.max(right,p[2]+r);}
        top+=radius+.25;left-=radius+.3;right+=radius+.3;
        var candidates=new LinkedHashMap<String,JSONArray>();candidates.put("direct",new JSONArray().put(SpatialScene.array(target)));
        if(top<10)candidates.put("over",new JSONArray().put(new JSONArray(new double[]{start[0],top,start[2]})).put(new JSONArray(new double[]{target[0],top,target[2]})).put(SpatialScene.array(target)));
        for(var side:List.of(Map.entry("left",left),Map.entry("right",right)))if(Math.abs(side.getValue())<10)candidates.put(side.getKey(),new JSONArray().put(new JSONArray(new double[]{start[0],start[1]+.15,side.getValue()})).put(new JSONArray(new double[]{target[0],target[1]+.15,side.getValue()})).put(SpatialScene.array(target)));
        var trials=new JSONArray();JSONObject best=null;double bestCost=Double.POSITIVE_INFINITY;
        for(var candidate:candidates.entrySet()){double cost=0;double[] prior=start;for(Object raw:candidate.getValue()){var p=SpatialScene.vector((JSONArray)raw,15);cost+=ObserverGeometry.norm(ObserverGeometry.sub(p,prior));prior=p;}if(cost>16){trials.put(new JSONObject().put("route",candidate.getKey()).put("passed",false).put("reason","Path exceeds 16 m budget"));continue;}
            try(var world=new SpatialPhysics(scene,nativeDir)){var result=world.execute(objectId,candidate.getValue(),()->closed||Thread.currentThread().isInterrupted(),s->{},false);trials.put(new JSONObject().put("route",candidate.getKey()).put("pathM",cost).put("passed",result.getJSONObject("metrics").getBoolean("passed")).put("metrics",result.getJSONObject("metrics")));if(result.getJSONObject("metrics").getBoolean("passed")&&cost<bestCost){bestCost=cost;best=new JSONObject().put("route",candidate.getKey()).put("waypoints",candidate.getValue()).put("forecast",result);}}
        }
        if(best==null)throw new IllegalStateException("No bounded native forecast reaches and releases at the target; no actual actuation occurred. Trials: "+trials);
        return best.put("intent",intent).put("trials",trials).put("modelKind","native rigid-body forward simulation; declared parameters; not a learned universal world model").put("previewOnly",true);
    }
    public synchronized JSONObject start(String runId,String goalId,int attempt,JSONObject scene,JSONObject plan) throws Exception {
        UUID.fromString(runId);var prior=runs.get(runId);if(prior!=null){if(!prior.optString("goalId").equals(goalId)||prior.optInt("attempt")!=attempt||!prior.getJSONObject("plan").similar(plan))throw new IllegalStateException("Foreign spatial effect identity");return copy(prior);}available();if(runs.size()>=32)throw new IllegalStateException("Spatial run history limit reached (32)");validate(scene);if(!binding(scene).similar(plan.getJSONObject("intent").getJSONObject("binding")))throw new IllegalStateException("Forecast source changed");
        var r=new JSONObject().put("id",runId).put("goalId",goalId).put("attempt",attempt).put("sceneId",scene.getString("id")).put("definition",scene).put("plan",plan).put("createdAt",Instant.now().toString()).put("status","prepared");runs.put(runId,r);persist();active=runId;cancelled.set(false);current=new JSONObject().put("id",runId).put("sceneId",r.getString("sceneId")).put("status","prepared").put("current",new JSONObject().put("tick",0).put("objects",scene.getJSONArray("objects")).put("gripping",false));
        worker.submit(()->execute(runId,scene,plan));return copy(r);
    }
    private void execute(String id,JSONObject scene,JSONObject plan){try{
        synchronized(this){runs.get(id).put("status","executing");persist();}
        JSONObject actual;try(var world=new SpatialPhysics(scene,nativeDir)){actual=world.execute(plan.getJSONObject("intent").getString("objectId"),plan.getJSONArray("waypoints"),cancelled::get,s->{synchronized(this){current=new JSONObject().put("id",id).put("sceneId",scene.getString("id")).put("status","executing").put("current",s);}},true);}
        synchronized(this){if(cancelled.get())throw new InterruptedException("Cancelled before native completion commit");var r=runs.get(id);r.put("actual",actual).put("status","completed");r.put("verification",verify(r));current.put("status","completed").put("current",actual.getJSONObject("final")).put("verification",r.getJSONObject("verification"));persist();}
    }catch(Exception e){synchronized(this){runs.get(id).put("status",cancelled.get()?"cancelled":"interrupted").put("reason",String.valueOf(e.getMessage()));if(current!=null)current.put("status",runs.get(id).getString("status"));try{persist();}catch(Exception failure){System.err.println(failure);}}}finally{synchronized(this){active="";}}}
    static JSONObject verify(JSONObject run){
        if(!run.getString("status").equals("completed"))throw new IllegalStateException("Spatial run did not complete");var plan=run.getJSONObject("plan");var actual=run.getJSONObject("actual");var expected=plan.getJSONObject("forecast");var intent=plan.getJSONObject("intent");if(!binding(run.getJSONObject("definition")).similar(intent.getJSONObject("binding")))throw new IllegalStateException("Spatial binding differs");
        var a=actual.getJSONArray("samples");var p=expected.getJSONArray("samples");if(a.length()!=p.length()||a.length()<10)throw new IllegalStateException("Forecast/sample alignment differs");double sum=0,max=0;for(int i=0;i<a.length();i++){var x=a.getJSONObject(i);var y=p.getJSONObject(i);if(x.getInt("tick")!=y.getInt("tick"))throw new IllegalStateException("Forecast tick differs");double e=ObserverGeometry.norm(ObserverGeometry.sub(SpatialScene.vector(x.getJSONArray("position"),30),SpatialScene.vector(y.getJSONArray("position"),30)));sum+=e*e;max=Math.max(max,e);}
        var last=a.getJSONObject(a.length()-1);var target=SpatialScene.vector(intent.getJSONArray("targetM"),15);var position=SpatialScene.vector(last.getJSONArray("position"),30);double horizontal=Math.hypot(position[0]-target[0],position[2]-target[2]),vertical=Math.abs(position[1]-target[1]),speed=ObserverGeometry.norm(SpatialScene.vector(last.getJSONArray("velocity"),100));var events=actual.getJSONArray("events");int grabs=0,releases=0,moves=0;double endpoint=0;
        for(Object raw:events){var e=(JSONObject)raw;switch(e.getString("kind")){case "grab"->grabs++;case "move"->{if(moves>=plan.getJSONArray("waypoints").length()||!e.getJSONArray("targetM").similar(plan.getJSONArray("waypoints").getJSONArray(moves)))throw new IllegalStateException("Move intent differs from forecast");moves++;double error=ObserverGeometry.norm(ObserverGeometry.sub(SpatialScene.vector(e.getJSONArray("position"),30),SpatialScene.vector(e.getJSONArray("targetM"),15)));if(Math.abs(error-e.getDouble("errorM"))>2e-6)throw new IllegalStateException("Move endpoint metric differs from native state");endpoint=Math.max(endpoint,error);}case "release"->{releases++;if(!e.getJSONArray("velocityBefore").similar(e.getJSONArray("velocityAfter")))throw new IllegalStateException("Release changed velocity");}default->throw new IllegalStateException("Unknown actual event");}}
        var finalObject=SpatialScene.object(new JSONObject().put("objects",actual.getJSONObject("final").getJSONArray("objects")),intent.getString("objectId"));if(!finalObject.getJSONArray("position").similar(last.getJSONArray("position")))throw new IllegalStateException("Final body differs from sample");
        boolean passed=horizontal<=.1&&vertical<=.15&&speed<=.25&&endpoint<=.08&&max<=.02&&grabs==1&&releases==1&&moves==plan.getJSONArray("waypoints").length()&&!actual.getJSONObject("final").getBoolean("gripping");
        return new JSONObject().put("passed",passed).put("horizontalErrorM",horizontal).put("verticalErrorM",vertical).put("terminalSpeedMps",speed).put("maxGripEndpointErrorM",endpoint).put("forecastRmseM",Math.sqrt(sum/a.length())).put("forecastMaxErrorM",max).put("samples",a.length()).put("grabs",grabs).put("releases",releases).put("route",plan.getString("route")).put("sourceKind",run.getJSONObject("definition").getJSONObject("source").getString("kind")).put("scaleIndependentlyCalibrated",false);
    }
    public synchronized JSONObject cancel(String id) throws Exception {var r=runs.get(id);if(r==null)return new JSONObject();if(id.equals(active)){cancelled.set(true);r.put("status","cancelled").put("reason","Explicitly cancelled; no successful procedure promoted");persist();}return copy(r);}
    @Override public void close(){synchronized(this){closed=true;cancelled.set(true);}worker.shutdownNow();try{worker.awaitTermination(3,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}}
}
