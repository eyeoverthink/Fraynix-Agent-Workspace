package fraymus.factory.models;

import com.sun.net.httpserver.HttpServer;
import fraymus.model.ModelAdapter;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/** Exercises actual HTTP parsing, exact-tag adapter routing, failure state and restart persistence. */
public final class FactoryModelsTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("factory-model-test-");
        String previous = System.getProperty("fraynix.localModelCatalog");
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var request = new AtomicReference<String>();
        var fail = new java.util.concurrent.atomic.AtomicBoolean();
        var mode=new AtomicReference<>("legacy");
        var firstFrame=new java.util.concurrent.CountDownLatch(1);
        var resume=new java.util.concurrent.CountDownLatch(1);
        var generated=new AtomicReference<org.json.JSONObject>();
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/api/tags", exchange -> {
            byte[] bytes = (fail.get() ? "unavailable" : "{\"models\":[{\"name\":\"fraynix-test:3b\",\"size\":4096},{\"name\":\"remote:cloud\",\"remote_host\":\"https://remote.invalid\"}]}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(fail.get() ? 503 : 200, bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
        });
        server.createContext("/api/ps", exchange -> {
            byte[] bytes = "{\"models\":[{\"name\":\"fraynix-test:3b\",\"size_vram\":2048,\"context_length\":4096}]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
        });
        server.createContext("/api/show", exchange -> {
            byte[] bytes="{\"capabilities\":[\"completion\",\"tools\"]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();
        });
        server.createContext("/api/chat", exchange -> {
            request.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if(!mode.get().equals("legacy")){
                exchange.sendResponseHeaders(200,0);
                String first="{\"model\":\"fraynix-test:3b\",\"message\":{\"content\":\"Live café \\\"quoted\\\"\",\"thinking\":\"reason\"},\"done\":false}\n";
                exchange.getResponseBody().write(first.getBytes(StandardCharsets.UTF_8));exchange.getResponseBody().flush();firstFrame.countDown();
                if(mode.get().equals("wait"))try{resume.await(5,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
                if(!mode.get().equals("truncated"))try{exchange.getResponseBody().write("{\"model\":\"fraynix-test:3b\",\"message\":{\"content\":\" done\"},\"done\":true,\"eval_count\":7,\"load_duration\":1000000}\n".getBytes(StandardCharsets.UTF_8));}catch(java.io.IOException disconnected){}
                exchange.close();return;
            }
            byte[] bytes = "{\"message\":{\"content\":\"Local reply: café \\\"quoted\\\"\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
        });
        server.createContext("/api/generate",exchange->{
            generated.set(new org.json.JSONObject(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8)));
            byte[] bytes="{\"model\":\"fraynix-test:3b\",\"done\":true}\n".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();
        });
        server.start();
        try {
            Path catalog = root.resolve("models.json");
            Files.writeString(catalog, "{\"stores\":[],\"models\":[{\"name\":\"fraynix-test:3b\",\"status\":\"LOCAL_INSTALLED\",\"endpoint\":\"" + endpoint
                + "\",\"family\":\"test\",\"parameterSize\":\"3B\",\"sourcePath\":\"F:/models/test\"}]}");
            System.setProperty("fraynix.localModelCatalog", catalog.toString());
            var service = new FactoryModelService(endpoint);
            var snapshot = service.observe();
            if (snapshot.models().size() != 1 || !snapshot.stores().get(0).online()) throw new AssertionError("Catalog or proxy filtering wrong");
            var model = snapshot.models().get(0);
            if (!model.available() || !model.loaded() || model.context() != 4096 || model.vramBytes() != 2048) throw new AssertionError("Live residency wrong");
            var reply = service.chat(model, "Check café \"quote\"\nnew line", List.of(ModelAdapter.Message.system("Be accurate")), Map.of("response_format", "json", "num_ctx", 8192));
            if (!reply.success() || !reply.text().equals("Local reply: café \"quoted\"") || !request.get().contains("fraynix-test:3b")) throw new AssertionError("Real Fraynix adapter did not route/parse chat");
            var body = new org.json.JSONObject(request.get());
            if (!body.getString("format").equals("json") || body.getJSONObject("options").getInt("num_ctx") != 8192 || body.getJSONObject("options").has("response_format")) throw new AssertionError("Structured output settings were not routed to the correct request fields");
            var exchange = new ConversationStore.Exchange(reply.model(), "question\nline two", reply.text(), reply.endpoint(), true, reply.millis(), Instant.now());
            var store = new ConversationStore(root); store.append(exchange);
            if (!new ConversationStore(root).load().equals(List.of(exchange))) throw new AssertionError("Chat lost on restart");
            var settings=new ModelRunSettings(4096,512,2,0,2,600,.2);
            mode.set("stream");var updates=new java.util.ArrayList<fraymus.OllamaIntegration.StreamUpdate>();
            var streamed=service.streamChat(model,"user question",List.of(),settings,new fraymus.OllamaIntegration.RequestControl(),updates::add);
            if(!streamed.text().equals("Live café \"quoted\" done")||!streamed.thinking().equals("reason")||updates.size()!=2||updates.get(0).done())throw new AssertionError("Streaming/Unicode/reasoning not propagated");
            if(!streamed.evidence().get("eval_count").equals("7")||!streamed.evidence().get("responseSha256").matches("[0-9a-f]{64}"))throw new AssertionError("Response evidence not recorded");
            body=new org.json.JSONObject(request.get());
            if(!body.getBoolean("stream")||body.getJSONArray("messages").length()!=1||!body.getJSONArray("messages").getJSONObject(0).getString("role").equals("user"))throw new AssertionError("App identity replaced model SYSTEM");
            if(body.getJSONObject("options").getInt("num_ctx")!=4096||!body.getString("keep_alive").equals("600s"))throw new AssertionError("Runtime profile was ignored");
            mode.set("truncated");try{service.streamChat(model,"question",List.of(),settings,new fraymus.OllamaIntegration.RequestControl(),ignored->{});throw new AssertionError("Truncated stream marked successful");}catch(java.io.IOException expected){}
            mode.set("wait");var control=new fraymus.OllamaIntegration.RequestControl();
            var entered=new java.util.concurrent.CountDownLatch(1);
            var pending=java.util.concurrent.CompletableFuture.runAsync(()->{
                try{service.streamChat(model,"cancel this",List.of(),settings,control,event->entered.countDown());throw new AssertionError("Cancelled request succeeded");}
                catch(java.util.concurrent.CancellationException expected){}
                catch(java.io.IOException failure){throw new java.util.concurrent.CompletionException(failure);}
            });
            if(!entered.await(3,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("First frame was buffered until completion");
            long cancelStart=System.nanoTime();control.cancel();resume.countDown();pending.get(3,java.util.concurrent.TimeUnit.SECONDS);
            if(System.nanoTime()-cancelStart>1_500_000_000L)throw new AssertionError("Cancellation blocks caller/render thread");
            var preCancelled=new fraymus.OllamaIntegration.RequestControl();preCancelled.cancel();
            try{service.streamChat(model,"never send",List.of(),settings,preCancelled,ignored->{});throw new AssertionError("Cancelled-before-connect request sent");}catch(java.util.concurrent.CancellationException expected){}
            service.manageModel(model,true,settings,new fraymus.OllamaIntegration.RequestControl());
            if(!generated.get().getString("keep_alive").equals("600s"))throw new AssertionError("Preload did not reach Ollama");
            service.manageModel(model,false,settings,new fraymus.OllamaIntegration.RequestControl());
            if(!generated.get().getString("keep_alive").equals("0s"))throw new AssertionError("Unload did not reach Ollama");
            var preferences=new ModelProfileStore(root);preferences.save(endpoint,model.name(),settings);
            if(!new ModelProfileStore(root).get(endpoint,model.name(),1).equals(settings))throw new AssertionError("Profile lost after restart");
            if(new ModelProfileStore(root).get("http://127.0.0.1:1",model.name(),1).equals(settings))throw new AssertionError("Profile leaked across endpoints");
            try{new ModelRunSettings(4096,128,0,-1,900,600,Double.NaN);throw new AssertionError("NaN accepted");}catch(IllegalArgumentException expected){}
            String legacy="Question"+ChatContext.LEGACY_MARKER+"{\"entity\":1}";
            Path older=root.resolve("legacy");Files.createDirectories(older.resolve("chat"));Path olderPath=older.resolve("chat/exchanges.jsonl");
            String oldRow=new org.json.JSONObject().put("model",model.name()).put("prompt",legacy).put("reply","old").put("endpoint",endpoint).put("success",true).put("millis",1).put("at",Instant.now().toString())+"\n";
            Files.writeString(olderPath,oldRow);var migrated=new ConversationStore(older).load().get(0);
            if(!migrated.prompt().equals("Question")||!migrated.sceneContext().equals("{\"entity\":1}")||!Files.readString(olderPath).equals(oldRow))throw new AssertionError("Legacy JSON not separated or original journal modified");
            var captured=new ConversationStore.Exchange(model.name(),"human","reply",endpoint,true,2,Instant.now(),"scene data","thinking",Map.of("conversationId","thread","requestSha256",streamed.evidence().get("requestSha256")));
            var extra=new ConversationStore(root.resolve("v2"));extra.append(captured);
            if(!extra.load().equals(List.of(captured)))throw new AssertionError("V2 attachments/evidence not persisted");
            if(ChatContext.history(List.of(captured),model.name(),endpoint,"thread",1).size()!=0
                ||ChatContext.history(List.of(captured),model.name(),endpoint,"other",100).size()!=0
                ||ChatContext.history(List.of(captured),model.name(),endpoint,"thread",100).size()!=2)throw new AssertionError("History budget/thread isolation wrong");
            mode.set("legacy");
            fail.set(true);
            snapshot = service.observe();
            if (snapshot.stores().get(0).online() || snapshot.models().get(0).available() || snapshot.models().get(0).loaded()) throw new AssertionError("Offline server left stale online data");
            Files.writeString(store.path(), "broken\n", StandardOpenOption.APPEND);
            try { store.load(); throw new AssertionError("Malformed journal silently accepted"); } catch (java.io.IOException expected) { }
            if (!Files.readString(store.path()).endsWith("broken\n")) throw new AssertionError("Evidence was overwritten");
            try { new FactoryModelService("https://remote.invalid"); throw new AssertionError("Remote accepted"); } catch (IllegalArgumentException expected) { }
            verifyPhase1Protocols(root, endpoint, server, service, model);
            System.out.println("FactoryModelsTest passed: health, exact routing, Unicode NDJSON streaming, partial rejection, live/pre-connect cancellation, model load/unload, profile restart, legacy attachment migration, evidence, thread/history budgets, Phase 1 multi-turn/parallel-tools/prose/embeddings and OpenAI-compatible SSE");
        } finally {
            server.stop(0);
            if (previous == null) System.clearProperty("fraynix.localModelCatalog"); else System.setProperty("fraynix.localModelCatalog", previous);
        }
    }

    private static void verifyPhase1Protocols(Path root, String ollamaEndpoint, HttpServer ollamaServer, FactoryModelService service, FactoryModelService.Model ollamaModel) throws Exception {
        // 1. Ollama multi-turn agentChat: parallel tool calls + prose fallback + embeddings
        var agentServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String agentEp = "http://127.0.0.1:" + agentServer.getAddress().getPort();
        var agentMode = new AtomicReference<>("parallel-tools");
        var lastBody = new AtomicReference<String>();
        agentServer.createContext("/api/tags", ex -> {
            byte[] b = "{\"models\":[{\"name\":\"qwen-local:14b\",\"size\":8192},{\"name\":\"nomic-embed-text:v1.5\",\"size\":256}]}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        agentServer.createContext("/api/ps", ex -> {
            byte[] b = "{\"models\":[]}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        agentServer.createContext("/api/show", ex -> {
            String req = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] b = (req.contains("embed") ? "{\"capabilities\":[\"embedding\"]}" : "{\"capabilities\":[\"completion\",\"tools\"]}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        agentServer.createContext("/api/chat", ex -> {
            lastBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            ex.sendResponseHeaders(200, 0);
            if ("parallel-tools".equals(agentMode.get())) {
                String f1 = "{\"model\":\"qwen-local:14b\",\"message\":{\"thinking\":\"planning two reads\",\"content\":\"\"},\"done\":false}\n";
                String f2 = "{\"model\":\"qwen-local:14b\",\"message\":{\"content\":\"\",\"tool_calls\":[{\"id\":\"c1\",\"function\":{\"name\":\"fs_read\",\"arguments\":{\"path\":\"a.txt\"}}},{\"id\":\"c2\",\"function\":{\"name\":\"fs_read\",\"arguments\":{\"path\":\"b.txt\"}}}]},\"done\":true,\"eval_count\":12}\n";
                ex.getResponseBody().write((f1 + f2).getBytes(StandardCharsets.UTF_8));
            } else {
                String f1 = "{\"model\":\"qwen-local:14b\",\"message\":{\"content\":\"Direct prose \"},\"done\":false}\n";
                String f2 = "{\"model\":\"qwen-local:14b\",\"message\":{\"content\":\"answer.\"},\"done\":true,\"eval_count\":5}\n";
                ex.getResponseBody().write((f1 + f2).getBytes(StandardCharsets.UTF_8));
            }
            ex.close();
        });
        agentServer.createContext("/api/embed", ex -> {
            byte[] b = "{\"model\":\"nomic-embed-text:v1.5\",\"embeddings\":[[0.25,0.5,-0.75],[0.1,0.2,0.3]]}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        // 2. OpenAI-compatible loopback mock (llama-server / LM Studio / vLLM)
        var oaiServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String oaiEp = "http://127.0.0.1:" + oaiServer.getAddress().getPort();
        var oaiMode = new AtomicReference<>("parallel-tools");
        oaiServer.createContext("/v1/models", ex -> {
            byte[] b = "{\"object\":\"list\",\"data\":[{\"id\":\"local-qwen-32b\",\"owned_by\":\"llama.cpp\",\"context_length\":65536},{\"id\":\"remote:cloud\",\"owned_by\":\"cloud\"}]}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        oaiServer.createContext("/v1/chat/completions", ex -> {
            ex.sendResponseHeaders(200, 0);
            if ("parallel-tools".equals(oaiMode.get())) {
                String sse = ""
                    + "data: {\"model\":\"local-qwen-32b\",\"choices\":[{\"delta\":{\"reasoning_content\":\"checking\"}}]}\n\n"
                    + "data: {\"model\":\"local-qwen-32b\",\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_a\",\"function\":{\"name\":\"fs_list\",\"arguments\":\"{\\\"dir\\\":\"}},{\"index\":1,\"id\":\"call_b\",\"function\":{\"name\":\"git_status\",\"arguments\":\"{}\"}}]}}]}\n\n"
                    + "data: {\"model\":\"local-qwen-32b\",\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\".\\\"}\"}}]},\"finish_reason\":\"tool_calls\"}]}\n\n"
                    + "data: [DONE]\n\n";
                ex.getResponseBody().write(sse.getBytes(StandardCharsets.UTF_8));
            } else {
                String sse = ""
                    + "data: {\"model\":\"local-qwen-32b\",\"choices\":[{\"delta\":{\"content\":\"Hello \"}}]}\n\n"
                    + "data: {\"model\":\"local-qwen-32b\",\"choices\":[{\"delta\":{\"content\":\"offline!\"},\"finish_reason\":\"stop\"}]}\n\n"
                    + "data: [DONE]\n\n";
                ex.getResponseBody().write(sse.getBytes(StandardCharsets.UTF_8));
            }
            ex.close();
        });
        oaiServer.createContext("/v1/embeddings", ex -> {
            byte[] b = "{\"data\":[{\"embedding\":[0.9,0.1,0.0]}]}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });

        agentServer.start();
        oaiServer.start();
        try {
            Path cat2 = root.resolve("phase1-models.json");
            Files.writeString(cat2, "{\"stores\":[],\"models\":[{\"name\":\"qwen-local:14b\",\"status\":\"LOCAL_INSTALLED\",\"endpoint\":\"" + agentEp + "\"},{\"name\":\"nomic-embed-text:v1.5\",\"status\":\"LOCAL_INSTALLED\",\"endpoint\":\"" + agentEp + "\"}]}");
            System.setProperty("fraynix.localModelCatalog", cat2.toString());
            var svc = new FactoryModelService(agentEp);
            svc.setOpenAiEndpoints(List.of(oaiEp));
            var snap = svc.observe();
            var qwen = snap.models().stream().filter(m -> m.name().equals("qwen-local:14b")).findFirst().orElseThrow();
            var embedModel = snap.models().stream().filter(m -> m.name().equals("nomic-embed-text:v1.5")).findFirst().orElseThrow();
            var oaiModel = snap.models().stream().filter(m -> m.name().equals("local-qwen-32b")).findFirst().orElseThrow();
            if (!FactoryModelService.isOpenAiCompatible(oaiModel) || snap.models().stream().anyMatch(m -> m.name().contains("cloud")))
                throw new AssertionError("OpenAI-compatible discovery or cloud filtering failed");

            var runSettings = new ModelRunSettings(32768, 4096, 0, -1, 300, 600, 0.15);
            var tools = new org.json.JSONArray().put(new org.json.JSONObject().put("type", "function").put("function", new org.json.JSONObject().put("name", "fs_read")));
            var msgs = List.of(
                AgentChatProtocol.ChatMessage.system("You are an offline agent."),
                AgentChatProtocol.ChatMessage.user("Read a.txt and b.txt")
            );
            var deltas = new ArrayList<AgentChatProtocol.AgentStreamDelta>();
            var reply = svc.agentChat(qwen, msgs, runSettings, new fraymus.OllamaIntegration.RequestControl(), tools, deltas::add);
            if (reply.toolCalls().size() != 2 || !reply.toolCalls().get(0).name().equals("fs.read") || !reply.toolCalls().get(1).arguments().getString("path").equals("b.txt") || !reply.thinking().equals("planning two reads") || deltas.size() != 2)
                throw new AssertionError("Ollama parallel tool calls or streaming deltas failed");
            var sent = new org.json.JSONObject(lastBody.get());
            if (sent.getJSONArray("messages").length() != 2 || sent.getJSONObject("options").has("num_gpu") || !sent.getString("keep_alive").equals("600s"))
                throw new AssertionError("Multi-turn messages or GPU/keep_alive settings wrong: " + sent);

            agentMode.set("prose");
            var proseReply = svc.agentChat(qwen, msgs, runSettings, new fraymus.OllamaIntegration.RequestControl(), tools, null);
            if (!proseReply.toolCalls().isEmpty() || !proseReply.content().equals("Direct prose answer."))
                throw new AssertionError("Ollama prose fallback with tools failed");

            var emb = svc.embed(embedModel, List.of("hello", "world"), 300, new fraymus.OllamaIntegration.RequestControl());
            if (emb.vectors().size() != 2 || emb.vectors().get(0).length != 3)
                throw new AssertionError("Ollama embedding failed");

            // OpenAI-compatible parallel SSE tools + prose + embeddings
            var oaiDeltas = new ArrayList<AgentChatProtocol.AgentStreamDelta>();
            var oaiReply = svc.agentChat(oaiModel, msgs, runSettings, new fraymus.OllamaIntegration.RequestControl(), tools, oaiDeltas::add);
            if (oaiReply.toolCalls().size() != 2 || !oaiReply.toolCalls().get(0).name().equals("fs.list") || !oaiReply.toolCalls().get(0).arguments().getString("dir").equals(".") || !oaiReply.toolCalls().get(1).name().equals("git.status") || !oaiReply.thinking().equals("checking"))
                throw new AssertionError("OpenAI-compatible SSE parallel tool assembly failed: " + oaiReply.toJson());
            oaiMode.set("prose");
            var oaiProse = svc.agentChat(oaiModel, msgs, runSettings, new fraymus.OllamaIntegration.RequestControl(), tools, null);
            if (!oaiProse.content().equals("Hello offline!") || !oaiProse.toolCalls().isEmpty())
                throw new AssertionError("OpenAI-compatible prose reply failed");
            var oaiEmb = svc.embed(oaiModel, List.of("test"), 300, new fraymus.OllamaIntegration.RequestControl());
            if (oaiEmb.vectors().size() != 1 || oaiEmb.vectors().get(0).length != 3)
                throw new AssertionError("OpenAI-compatible embeddings failed");
            try { OpenAiCompatibleClient.normalizeBase("https://api.openai.com"); throw new AssertionError("Remote OpenAI endpoint accepted"); }
            catch (IllegalArgumentException expected) {}
        } finally {
            agentServer.stop(0);
            oaiServer.stop(0);
        }
    }
}
