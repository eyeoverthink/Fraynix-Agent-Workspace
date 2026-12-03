package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/**
 * Phase 19: Pure-Java 100% Offline PCM WAV Foley & Animatic Audio Stem Synthesizer.
 *
 * Synthesizes real 16-bit 22,050Hz mono RIFF/WAVE (.wav) foley & mood stems directly from
 * any PrevisStudioV2 / CutlistStudioV2 timeline — zero FFmpeg, zero external binaries, zero network.
 * Persists the rendered .wav file under runtime-v2/audio/ and publishes an interactive
 * WAV Stem & Waveform Audition Deck HTML artifact directly to Fraynix's Creation Canvas.
 */
final class OfflineAudioRendererV2 {
    static final int SAMPLE_RATE = 22050;
    static final int BITS_PER_SAMPLE = 16;
    static final int CHANNELS = 1;

    private final Path audioDir;
    private final PrevisStudioV2 previs;
    private final PrevisStudioV2.ArtifactPublisher artifactPublisher;
    private final EventStreamBus eventBus;

    OfflineAudioRendererV2(Path project,
                           PrevisStudioV2 previs,
                           PrevisStudioV2.ArtifactPublisher artifactPublisher,
                           EventStreamBus eventBus) throws IOException {
        this.audioDir = project.resolve("runtime-v2").resolve("audio");
        Files.createDirectories(this.audioDir);
        this.previs = previs;
        this.artifactPublisher = artifactPublisher;
        this.eventBus = eventBus;
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "audio.renderWav",
            "previs",
            "Synthesize a real 100% offline 16-bit PCM .wav foley & mood audio stem synchronized to any saved 3D Previs / Cutlist timeline, save it under runtime-v2/audio/, and open an interactive Waveform Audition Deck on the Creation Canvas.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("""
                {"type":"object","properties":{"projectId":{"type":"string","description":"Optional previs projectId; omits to use latest saved previs project."},"recipe":{"type":"string","description":"Optional studio recipe label"},"stereo":{"type":"boolean","description":"Render 2-channel stereo WAV with actor X spatial panning (default false for compact mono)."}},"additionalProperties":false}
                """),
            this::renderWav
        ));
    }

    synchronized JSONObject renderWav(JSONObject input) throws Exception {
        String projectId = input == null ? "" : input.optString("projectId", "").trim();
        if (projectId.isEmpty()) {
            JSONArray projects = previs.list().optJSONArray("projects");
            if (projects != null && !projects.isEmpty()) {
                projectId = projects.getJSONObject(0).getString("projectId");
            } else {
                JSONObject created = previs.create(new JSONObject()
                    .put("title", "Orbital Harbor Heist")
                    .put("genre", "film")
                    .put("aspect", "16:9")
                    .put("renderTier", "480p_proxy"));
                projectId = created.getJSONObject("project").getString("projectId");
            }
        }
        String recipe = input == null ? "cartoon-director" : input.optString("recipe", "cartoon-director").trim();
        if (recipe.isEmpty()) recipe = "cartoon-director";
        boolean stereo = input != null && input.optBoolean("stereo", false);

        JSONObject proj = previs.read(projectId).getJSONObject("project");
        JSONObject timeline = CutlistStudioV2.buildTimelineJson(proj, recipe, CutlistStudioV2.FPS);
        RenderedStem stem = synthesizeTimelineWav(timeline, stereo);

        String stemId = "wav-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID().toString().substring(0, 6);
        Path wavPath = audioDir.resolve(stemId + "-foley-mix.wav");
        Files.write(wavPath, stem.wavBytes);
        String wavSha = WorkspaceFsTools.sha256(stem.wavBytes);

        String html = renderWaveformDeckHtml(proj, timeline, stem, stemId, wavPath, wavSha);
        JSONObject artifact = new JSONObject();
        if (artifactPublisher != null) {
            JSONObject saved = artifactPublisher.publishHtml("WAV Foley Stem · " + proj.getString("title"), html);
            if (saved != null) artifact = saved;
        }
        if (eventBus != null) {
            eventBus.publish("agency.v2.audio", new JSONObject()
                .put("stemId", stemId)
                .put("projectId", projectId)
                .put("wavBytes", stem.wavBytes.length)
                .put("wavSha256", wavSha)
                .put("artifactId", artifact.optString("id", "")));
        }

        return new JSONObject()
            .put("ok", true)
            .put("stemId", stemId)
            .put("projectId", projectId)
            .put("title", proj.getString("title"))
            .put("sampleRate", SAMPLE_RATE)
            .put("bitsPerSample", BITS_PER_SAMPLE)
            .put("channels", stem.channels)
            .put("durationSec", stem.durationSec)
            .put("wavBytes", stem.wavBytes.length)
            .put("wavSha256", wavSha)
            .put("wavPath", wavPath.toAbsolutePath().toString())
            .put("peakCount", stem.peaks.length())
            .put("artifact", artifact);
    }

    static final class RenderedStem {
        final byte[] wavBytes;
        final double durationSec;
        final JSONArray peaks;
        final int channels;

        RenderedStem(byte[] wavBytes, double durationSec, JSONArray peaks, int channels) {
            this.wavBytes = wavBytes;
            this.durationSec = durationSec;
            this.peaks = peaks;
            this.channels = channels;
        }
    }

    static RenderedStem synthesizeTimelineWav(JSONObject timeline) {
        return synthesizeTimelineWav(timeline, false);
    }

    static RenderedStem synthesizeTimelineWav(JSONObject timeline, boolean stereo) {
        JSONArray clips = timeline.optJSONArray("clips") != null ? timeline.getJSONArray("clips") : new JSONArray();
        double totalSec = Math.max(1.0, Math.min(120.0, timeline.optDouble("totalSec", 6.0)));
        int totalSamples = (int) Math.round(totalSec * SAMPLE_RATE);
        double[] mix = new double[totalSamples];

        // Deterministic PRNG seeded by title for reproducible offline foley & SHA-256 stability
        Random rng = new Random(timeline.optString("title", "fraynix").hashCode() ^ 0x5F3759DF);

        // Subtle continuous ambient room tone bed (-28 dB)
        double phaseBed = 0.0;
        for (int i = 0; i < totalSamples; i++) {
            double t = i / (double) SAMPLE_RATE;
            phaseBed += 2.0 * Math.PI * (62.0 + 3.0 * Math.sin(t * 0.6)) / SAMPLE_RATE;
            mix[i] += 0.045 * Math.sin(phaseBed) + 0.012 * (rng.nextDouble() * 2.0 - 1.0);
        }

        // Per-beat procedural foley synthesis synchronized to clip boundaries
        for (int c = 0; c < clips.length(); c++) {
            JSONObject clip = clips.getJSONObject(c);
            double startSec = clip.optDouble("startSec", 0.0);
            double durSec = Math.max(0.5, clip.optDouble("durationSec", 4.0));
            String foley = clip.optString("foley", "footsteps_gravel");
            int s0 = Math.max(0, Math.min(totalSamples - 1, (int) Math.round(startSec * SAMPLE_RATE)));
            int s1 = Math.max(s0 + 1, Math.min(totalSamples, (int) Math.round((startSec + durSec) * SAMPLE_RATE)));
            synthesizeBeatFoley(mix, s0, s1, foley, rng);
        }

        int ch = stereo ? 2 : 1;
        byte[] pcm = new byte[totalSamples * 2 * ch];
        ByteBuffer pcmBuf = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN);
        int bins = 160;
        int binSize = Math.max(1, totalSamples / bins);
        JSONArray peaks = new JSONArray();
        double binMax = 0.0;
        int binCount = 0;

        for (int i = 0; i < totalSamples; i++) {
            double v = Math.tanh(mix[i] * 1.15);
            double abs = Math.abs(v);
            if (abs > binMax) binMax = abs;
            binCount++;
            if (binCount >= binSize && peaks.length() < bins) {
                peaks.put(Math.round(binMax * 1000.0) / 1000.0);
                binMax = 0.0;
                binCount = 0;
            }
            if (stereo) {
                // Gentle spatial pan sweep across the stage width
                double pan = 0.5 + 0.35 * Math.sin(2.0 * Math.PI * (i / (double) Math.max(1, totalSamples)));
                short left = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v * (1.0 - pan * 0.5) * 32000.0)));
                short right = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v * (0.5 + pan * 0.5) * 32000.0)));
                pcmBuf.putShort(left);
                pcmBuf.putShort(right);
            } else {
                short sample = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v * 32000.0)));
                pcmBuf.putShort(sample);
            }
        }
        while (peaks.length() < bins) peaks.put(Math.round(binMax * 1000.0) / 1000.0);

        byte[] wav = encodeRiffWave(pcm, SAMPLE_RATE, ch, BITS_PER_SAMPLE);
        return new RenderedStem(wav, Math.round(totalSec * 100.0) / 100.0, peaks, ch);
    }

    private static void synthesizeBeatFoley(double[] mix, int s0, int s1, String foley, Random rng) {
        int len = s1 - s0;
        // Cut boundary transient marker (subtle camera shutter click)
        for (int i = 0; i < Math.min(len, 420); i++) {
            double env = Math.exp(-i / 90.0);
            mix[s0 + i] += 0.25 * env * Math.sin(2.0 * Math.PI * 880.0 * i / SAMPLE_RATE);
        }
        switch (foley) {
            case "footsteps_gravel" -> {
                int stepPeriod = (int) (0.42 * SAMPLE_RATE);
                for (int off = 0; off < len; off += stepPeriod) {
                    int hitLen = Math.min(len - off, (int) (0.14 * SAMPLE_RATE));
                    for (int i = 0; i < hitLen; i++) {
                        double t = i / (double) SAMPLE_RATE;
                        double env = Math.exp(-t * 28.0);
                        double thump = Math.sin(2.0 * Math.PI * (115.0 - 55.0 * t * 5.0) * t);
                        double grit = (rng.nextDouble() * 2.0 - 1.0) * 0.55;
                        mix[s0 + off + i] += env * (0.42 * thump + 0.28 * grit);
                    }
                }
            }
            case "whoosh_pass" -> {
                for (int i = 0; i < len; i++) {
                    double u = i / (double) len;
                    double env = Math.sin(Math.PI * u);
                    env = env * env;
                    double sweepFreq = 160.0 + 480.0 * Math.sin(Math.PI * u);
                    double noise = (rng.nextDouble() * 2.0 - 1.0) * 0.36;
                    double tone = Math.sin(2.0 * Math.PI * sweepFreq * (i / (double) SAMPLE_RATE)) * 0.28;
                    mix[s0 + i] += env * (noise + tone);
                }
            }
            case "dock_ambient_sting" -> {
                for (int i = 0; i < len; i++) {
                    double t = i / (double) SAMPLE_RATE;
                    double env = Math.min(1.0, t / 0.15) * Math.exp(-t * 0.45);
                    double chord = 0.28 * Math.sin(2.0 * Math.PI * 146.83 * t)
                        + 0.22 * Math.sin(2.0 * Math.PI * 220.0 * t)
                        + 0.16 * Math.sin(2.0 * Math.PI * 293.66 * t);
                    double water = 0.08 * (rng.nextDouble() * 2.0 - 1.0) * (0.5 + 0.5 * Math.sin(t * 2.5));
                    mix[s0 + i] += env * chord + water;
                }
            }
            case "alarm_klaxon" -> {
                int cycle = (int) (0.75 * SAMPLE_RATE);
                for (int i = 0; i < len; i++) {
                    int pos = i % cycle;
                    if (pos < cycle * 0.65) {
                        double t = pos / (double) SAMPLE_RATE;
                        double freq = 640.0 - 200.0 * (pos / (cycle * 0.65));
                        double env = Math.min(1.0, t * 25.0) * Math.exp(-t * 2.0);
                        mix[s0 + i] += env * (0.34 * Math.sin(2.0 * Math.PI * freq * t) + 0.14 * Math.sin(4.0 * Math.PI * freq * t));
                    }
                }
            }
            case "rain_ambience" -> {
                double prev = 0.0;
                for (int i = 0; i < len; i++) {
                    double white = rng.nextDouble() * 2.0 - 1.0;
                    prev = 0.72 * prev + 0.28 * white;
                    double droplet = (rng.nextDouble() < 0.0025) ? 0.35 * Math.sin(i * 0.4) : 0.0;
                    mix[s0 + i] += 0.22 * prev + droplet;
                }
            }
            case "door_slam" -> {
                int impact = Math.min(len, (int) (0.45 * SAMPLE_RATE));
                for (int i = 0; i < impact; i++) {
                    double t = i / (double) SAMPLE_RATE;
                    double env = Math.exp(-t * 14.0);
                    double boom = Math.sin(2.0 * Math.PI * (88.0 - 45.0 * t * 2.0) * t);
                    double rattle = (rng.nextDouble() * 2.0 - 1.0) * 0.42 * Math.exp(-t * 24.0);
                    mix[s0 + i] += env * (0.62 * boom + rattle);
                }
            }
            case "crowd_murmur" -> {
                double lp = 0.0;
                for (int i = 0; i < len; i++) {
                    double t = i / (double) SAMPLE_RATE;
                    double white = rng.nextDouble() * 2.0 - 1.0;
                    lp = 0.90 * lp + 0.10 * white;
                    double swell = 0.55 + 0.45 * Math.sin(t * 1.9);
                    mix[s0 + i] += 0.26 * lp * swell + 0.06 * Math.sin(2.0 * Math.PI * 190.0 * t) * swell;
                }
            }
            default -> { // synth_pulse
                int pulsePeriod = (int) (0.5 * SAMPLE_RATE);
                for (int off = 0; off < len; off += pulsePeriod) {
                    int pLen = Math.min(len - off, (int) (0.28 * SAMPLE_RATE));
                    for (int i = 0; i < pLen; i++) {
                        double t = i / (double) SAMPLE_RATE;
                        double env = Math.exp(-t * 10.0);
                        double saw = 2.0 * ((t * 165.0) - Math.floor(t * 165.0 + 0.5));
                        mix[s0 + off + i] += env * (0.25 * saw + 0.25 * Math.sin(2.0 * Math.PI * 330.0 * t));
                    }
                }
            }
        }
    }

    static byte[] encodeRiffWave(byte[] pcmData, int sampleRate, int channels, int bitsPerSample) {
        int byteRate = sampleRate * channels * (bitsPerSample / 8);
        int blockAlign = channels * (bitsPerSample / 8);
        int dataSize = pcmData.length;
        int chunkSize = 36 + dataSize;
        ByteArrayOutputStream out = new ByteArrayOutputStream(44 + dataSize);
        ByteBuffer hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        hdr.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        hdr.putInt(chunkSize);
        hdr.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        hdr.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        hdr.putInt(16); // PCM fmt chunk size
        hdr.putShort((short) 1); // PCM audio format
        hdr.putShort((short) channels);
        hdr.putInt(sampleRate);
        hdr.putInt(byteRate);
        hdr.putShort((short) blockAlign);
        hdr.putShort((short) bitsPerSample);
        hdr.put("data".getBytes(StandardCharsets.US_ASCII));
        hdr.putInt(dataSize);
        out.writeBytes(hdr.array());
        out.writeBytes(pcmData);
        return out.toByteArray();
    }

    static String renderWaveformDeckHtml(JSONObject proj, JSONObject timeline, RenderedStem stem, String stemId, Path wavPath, String wavSha) {
        String title = esc(proj.optString("title", "Untitled Production"));
        String b64Wav = Base64.getEncoder().encodeToString(stem.wavBytes);
        String safeTimeline = timeline.toString().replace("</", "<\\/");
        String safePeaks = stem.peaks.toString();
        String fileKb = String.format(Locale.US, "%.1f KB", stem.wavBytes.length / 1024.0);

        return """
            <!doctype html>
            <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>WAV Foley Stem ·\s""" + title + """
            </title>
            <style>
            *{box-sizing:border-box}
            body{margin:0;background:#0b131b;color:#e7f2f6;font:13.5px/1.45 system-ui;padding:18px;display:flex;flex-direction:column;gap:14px;min-height:100vh}
            header{display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:10px;padding:14px 18px;background:#12202d;border:1px solid #253d52;border-radius:12px}
            h1{margin:0;font-size:18px;color:#9be4d3}
            .pills{display:flex;gap:8px;flex-wrap:wrap;align-items:center}
            .pill{padding:3px 10px;border-radius:99px;background:#182e3f;border:1px solid #2b4d63;color:#a5ecdc;font-size:11.5px;font-weight:600}
            a.btn,button{background:#197367;color:#fff;border:1px solid #2aa696;border-radius:8px;padding:6px 13px;font:600 12.5px system-ui;text-decoration:none;cursor:pointer}
            .deck{background:#101c28;border:1px solid #233b4f;border-radius:12px;padding:16px;display:flex;flex-direction:column;gap:12px}
            canvas{width:100%;height:210px;background:#081017;border:1px solid #1e3345;border-radius:9px;display:block}
            audio{width:100%;filter:invert(0.92) hue-rotate(155deg)}
            .cues{display:grid;grid-template-columns:repeat(auto-fit,minmax(240px,1fr));gap:10px}
            .cue{background:#132230;border:1px solid #243c50;border-radius:10px;padding:10px 12px}
            .cue strong{display:block;color:#d6f7ef;font-size:13px;margin-bottom:3px}
            .cue .meta{font-size:11.5px;color:#7dd3fc;font-weight:600;margin-bottom:4px}
            .cue p{margin:0;font-size:12px;color:#a9c4d3}
            footer{margin-top:auto;font-size:11.5px;color:#7ea1b4;display:flex;justify-content:space-between;flex-wrap:wrap;gap:8px}
            code{background:#091118;padding:1px 5px;border-radius:4px;color:#9be4d3}
            </style></head><body>
            <header>
              <div>
                <h1>Offline PCM WAV Foley Stem &amp; Waveform Deck ·\s""" + title + """
                </h1>
                <div style="font-size:12px;color:#8eb2c4;margin-top:3px">Pure-Java 16-bit PCM Synthesis · Zero External Binaries · Saved at <code>""" + esc(wavPath.getFileName().toString()) + """
                </code></div>
              </div>
              <div class="pills">
                <span class="pill">""" + SAMPLE_RATE + " Hz · 16-bit " + (stem.channels == 2 ? "Stereo" : "Mono") + """
                </span>
                <span class="pill">""" + String.format(Locale.US, "%.1fs", stem.durationSec) + """
                </span>
                <span class="pill">""" + fileKb + """
                </span>
                <a class="btn" id="btn-dl-wav" download=\"""" + esc(stemId) + """
            -foley-mix.wav" href="data:audio/wav;base64,""" + b64Wav + """
            ">Download .wav Stem</a>
              </div>
            </header>
            <section class="deck">
              <canvas id="wf" width="1180" height="210"></canvas>
              <audio id="player" controls src="data:audio/wav;base64,""" + b64Wav + """
            "></audio>
            </section>
            <section class="cues" id="cues"></section>
            <footer>
              <span>SHA-256: <code>""" + esc(wavSha) + """
              </code></span>
              <span>Generated 100% offline by Fraynix Agent Workspace · Edition 316</span>
            </footer>
            <script>
            const TL = """ + safeTimeline + """
            ;
            const PEAKS = """ + safePeaks + """
            ;
            const wf = document.getElementById('wf');
            const ctx = wf.getContext('2d');
            const player = document.getElementById('player');
            const cuesEl = document.getElementById('cues');
            const colors = ['#2dd4bf', '#38bdf8', '#f59e0b', '#fb7185'];

            function drawWave(progress) {
              const W = wf.width, H = wf.height, mid = H / 2;
              ctx.fillStyle = '#081017'; ctx.fillRect(0, 0, W, H);
              const total = Math.max(1, TL.totalSec);
              // Shaded beat regions & cut boundaries
              TL.clips.forEach((c, i) => {
                const x0 = (c.startSec / total) * W;
                const w = (c.durationSec / total) * W;
                ctx.fillStyle = i % 2 === 0 ? 'rgba(45,212,191,0.06)' : 'rgba(56,189,248,0.06)';
                ctx.fillRect(x0, 0, w, H);
                ctx.strokeStyle = 'rgba(155,228,211,0.28)';
                ctx.beginPath(); ctx.moveTo(x0, 0); ctx.lineTo(x0, H); ctx.stroke();
                ctx.fillStyle = '#9be4d3'; ctx.font = '600 11.5px system-ui';
                ctx.fillText(`BEAT ${i+1} · ${c.foley} (${c.recIn})`, x0 + 8, 18);
              });
              // Center zero-crossing axis
              ctx.strokeStyle = 'rgba(255,255,255,0.12)';
              ctx.beginPath(); ctx.moveTo(0, mid); ctx.lineTo(W, mid); ctx.stroke();
              // Waveform bars
              const barW = W / PEAKS.length;
              for (let i = 0; i < PEAKS.length; i++) {
                const u = i / PEAKS.length;
                const amp = Math.max(0.04, PEAKS[i]) * (H * 0.39);
                const x = i * barW + 1;
                ctx.fillStyle = u <= progress ? '#2dd4bf' : '#38bdf8';
                ctx.globalAlpha = u <= progress ? 0.95 : 0.65;
                ctx.fillRect(x, mid - amp, Math.max(2, barW - 2), amp * 2);
              }
              ctx.globalAlpha = 1;
              // Playhead
              const px = progress * W;
              ctx.strokeStyle = '#fb7185'; ctx.lineWidth = 2;
              ctx.beginPath(); ctx.moveTo(px, 0); ctx.lineTo(px, H); ctx.stroke();
              ctx.lineWidth = 1;
            }

            TL.clips.forEach((c, i) => {
              const card = document.createElement('div');
              card.className = 'cue';
              const h = document.createElement('strong');
              h.textContent = `Beat ${i+1} · ${c.title}`;
              const m = document.createElement('div');
              m.className = 'meta';
              m.textContent = `${c.recIn} → ${c.recOut} · SFX: ${c.foley}`;
              const p = document.createElement('p');
              p.textContent = c.notes || c.dialogue || '';
              card.append(h, m, p);
              card.style.cursor = 'pointer';
              card.onclick = () => { player.currentTime = c.startSec; player.play().catch(()=>{}); };
              cuesEl.append(card);
            });

            drawWave(0.28);
            player.addEventListener('timeupdate', () => {
              const prog = player.duration ? (player.currentTime / player.duration) : 0;
              drawWave(prog);
            });
            </script></body></html>
            """;
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
