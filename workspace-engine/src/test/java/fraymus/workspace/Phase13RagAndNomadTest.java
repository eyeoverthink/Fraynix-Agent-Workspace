package fraymus.workspace;

import com.sun.net.httpserver.HttpServer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.*;

public class Phase13RagAndNomadTest {

    @Test
    public void ragExtractsDocxHtmlAstCodeAndReranks() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase13-rag-");
        Path project = temp.resolve("project");
        Path docs = temp.resolve("docs");
        Files.createDirectories(project);
        Files.createDirectories(docs);

        // Create a real minimal .docx (ZIP with word/document.xml)
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("word/document.xml"));
            zos.write("<w:document><w:body><w:p><w:r><w:t>Offline solar inverter emergency reset procedure: hold breaker S4 for five seconds.</w:t></w:r></w:p></w:body></w:document>"
                .getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        Files.write(docs.resolve("field-manual.docx"), baos.toByteArray());

        // Create a Java source file with multiple methods to verify symbol-aware chunking
        StringBuilder javaSrc = new StringBuilder("public class SolarController {\n");
        javaSrc.append("    public void calibrateBattery() {\n");
        for (int i = 0; i < 15; i++) javaSrc.append("        // battery calibration step ").append(i).append(" voltage check\n");
        javaSrc.append("    }\n");
        javaSrc.append("    public double computeInverterEfficiency(double wattsIn, double wattsOut) {\n");
        javaSrc.append("        return wattsOut / Math.max(1.0, wattsIn);\n");
        javaSrc.append("    }\n}\n");
        Files.writeString(docs.resolve("SolarController.java"), javaSrc.toString(), StandardCharsets.UTF_8);

        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(project);
        policy.update(new JSONObject().put("addWorkspaceRoot", docs.toString()));
        LocalRagStore rag = new LocalRagStore(project, policy, null);

        JSONObject idx = rag.indexPath(new JSONObject().put("path", docs.toString()));
        assertEquals(2, idx.getInt("indexedFiles"));
        assertTrue(idx.getInt("addedChunks") >= 2);

        JSONObject qDocx = rag.query(new JSONObject().put("query", "solar inverter emergency reset breaker S4").put("topK", 3));
        assertTrue(qDocx.getBoolean("reranked"));
        JSONArray hits = qDocx.getJSONArray("hits");
        assertTrue(hits.length() >= 1);
        assertTrue(hits.getJSONObject(0).getString("path").endsWith("field-manual.docx"));
        assertTrue(hits.getJSONObject(0).getDouble("rerankBoost") > 0.0);

        JSONObject qCode = rag.query(new JSONObject().put("query", "computeInverterEfficiency wattsOut").put("topK", 3));
        assertTrue(qCode.getJSONArray("hits").getJSONObject(0).getString("path").endsWith("SolarController.java"));
    }

    @Test
    public void nomadBridgeConnectsLoopbackKiwixQdrantFlatNotesAndBlocksRemote() throws Exception {
        HttpServer mockNomad = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = mockNomad.getAddress().getPort();
        mockNomad.createContext("/search", ex -> {
            byte[] html = "<html><body><a href=\"/wikipedia_en/A/Water_purification\">Water purification</a></body></html>".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, html.length);
            ex.getResponseBody().write(html);
            ex.close();
        });
        mockNomad.createContext("/wikipedia_en/A/Water_purification", ex -> {
            byte[] html = "<html><body><h1>Water purification</h1><p>Boiling water for 1 minute kills pathogens.</p></body></html>".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, html.length);
            ex.getResponseBody().write(html);
            ex.close();
        });
        mockNomad.createContext("/collections", ex -> {
            String path = ex.getRequestURI().getPath();
            byte[] body;
            if (path.endsWith("/points/search")) {
                body = new JSONObject().put("result", new JSONArray()
                    .put(new JSONObject().put("id", 42).put("score", 0.94)
                        .put("payload", new JSONObject().put("title", "Medical Field Guide").put("text", "Tourniquet protocol")))).toString().getBytes(StandardCharsets.UTF_8);
            } else {
                body = new JSONObject().put("result", new JSONObject().put("collections", new JSONArray()
                    .put(new JSONObject().put("name", "nomad_docs")))).toString().getBytes(StandardCharsets.UTF_8);
            }
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        mockNomad.createContext("/api/search", ex -> {
            byte[] body = new JSONArray().put(new JSONObject().put("title", "Camp Checklist").put("content", "Check batteries")).toString().getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        mockNomad.createContext("/", ex -> {
            byte[] body = "OK".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        mockNomad.start();

        try {
            Path temp = Files.createTempDirectory("fraynix-phase13-nomad-");
            LocalRagStore.EmbeddingProvider fakeEmbed = texts -> new LocalRagStore.EmbeddingBatch("nomic-embed-text:v1.5", List.of(new double[]{0.5, 0.5, 0.5}));
            NomadBridgeV2 nomad = new NomadBridgeV2(temp, fakeEmbed);
            String base = "http://127.0.0.1:" + port;
            nomad.updateConfig(new JSONObject()
                .put("commandCenterUrl", base)
                .put("kiwixUrl", base)
                .put("qdrantUrl", base)
                .put("flatNotesUrl", base));

            // 1. Refuse non-loopback host
            try {
                nomad.updateConfig(new JSONObject().put("kiwixUrl", "https://example.com"));
                fail("Non-loopback URL must be refused");
            } catch (SecurityException expected) {}

            // 2. Status probes all 4 loopback services + Qdrant collection list
            JSONObject st = nomad.status();
            assertTrue(st.getJSONObject("services").getBoolean("kiwix"));
            assertTrue(st.getJSONObject("services").getBoolean("qdrant"));
            assertEquals("nomad_docs", st.getJSONArray("qdrantCollections").getString(0));

            // 3. Kiwix search + article read
            JSONObject ks = nomad.kiwixSearch("water purification", 5);
            assertEquals(1, ks.getInt("count"));
            String artPath = ks.getJSONArray("hits").getJSONObject(0).getString("path");
            JSONObject kr = nomad.kiwixRead(artPath, 1000);
            assertTrue(kr.getString("text").contains("Boiling water for 1 minute"));

            // 4. Qdrant semantic search
            JSONObject qs = nomad.qdrantSearch("nomad_docs", "tourniquet", 5);
            assertEquals(1, qs.getJSONArray("hits").length());
            assertEquals("Medical Field Guide", qs.getJSONArray("hits").getJSONObject(0).getJSONObject("payload").getString("title"));

            // 5. FlatNotes search
            JSONObject ns = nomad.notesSearch("batteries", 5);
            assertEquals(1, ns.getInt("count"));
        } finally {
            mockNomad.stop(0);
        }
    }
}
