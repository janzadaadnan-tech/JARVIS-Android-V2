import test from "node:test";
import assert from "node:assert/strict";
import worker from "./index.js";

const ADAM_VOICE_ID = "pNInz6obpgDQGcFmaJgB";
const FAKE_SECRET_KEY = "sk_test_secret_never_leak_9999";

function ttsRequest(body, ip = "10.40.0.1") {
  return new Request("https://example.workers.dev/tts", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "CF-Connecting-IP": ip
    },
    body: JSON.stringify(body)
  });
}

function makeFakeMp3Response() {
  const bytes = new Uint8Array([0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x00, 0x01, 0x02]);
  return new Response(bytes, {
    status: 200,
    headers: { "Content-Type": "audio/mpeg" }
  });
}

test("POST /tts defaults strictly to Adam voice ID when ELEVENLABS_VOICE_ID is unset or empty", async () => {
  const origFetch = globalThis.fetch;
  const calls = [];
  try {
    globalThis.fetch = async (url, init) => {
      calls.push({ url: String(url), init });
      return makeFakeMp3Response();
    };

    for (const [idx, voiceVal] of [undefined, "", "   "].entries()) {
      calls.length = 0;
      const env = { ELEVENLABS_API_KEY: FAKE_SECRET_KEY };
      if (voiceVal !== undefined) env.ELEVENLABS_VOICE_ID = voiceVal;

      const res = await worker.fetch(
        ttsRequest({ text: "Hello from JARVIS Adam voice" }, `10.40.1.${idx + 1}`),
        env
      );
      assert.equal(res.status, 200);
      assert.equal(res.headers.get("Content-Type"), "audio/mpeg");
      assert.equal(res.headers.get("X-Voice-Source"), "elevenlabs-dynamic");
      assert.equal(calls.length, 1);
      assert.ok(
        calls[0].url.includes(`https://api.elevenlabs.io/v1/text-to-speech/${ADAM_VOICE_ID}`),
        `Expected Adam voice URL, got: ${calls[0].url}`
      );
      assert.equal(calls[0].init.headers["xi-api-key"], FAKE_SECRET_KEY);
      assert.deepEqual(JSON.parse(calls[0].init.body).voice_settings, { stability: 0.45, similarity_boost: 0.78 });
    }
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("POST /tts uses configured Adam ELEVENLABS_VOICE_ID", async () => {
  const origFetch = globalThis.fetch;
  const calls = [];
  try {
    globalThis.fetch = async (url, init) => {
      calls.push({ url: String(url), init });
      return makeFakeMp3Response();
    };

    const res = await worker.fetch(
      ttsRequest({ text: "JARVIS Adam voice check" }, "10.40.2.1"),
      {
        ELEVENLABS_API_KEY: FAKE_SECRET_KEY,
        ELEVENLABS_VOICE_ID: ADAM_VOICE_ID
      }
    );
    assert.equal(res.status, 200);
    assert.equal(calls.length, 1);
    assert.ok(calls[0].url.includes(`/v1/text-to-speech/${ADAM_VOICE_ID}`));
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("GET /health and GET /v3/status report Adam voice profile and never leak ELEVENLABS_API_KEY", async () => {
  for (const env of [
    { GEMINI_API_KEY: "dummy-gemini", ELEVENLABS_API_KEY: FAKE_SECRET_KEY },
    { GEMINI_API_KEY: "dummy-gemini", ELEVENLABS_API_KEY: FAKE_SECRET_KEY, ELEVENLABS_VOICE_ID: ADAM_VOICE_ID }
  ]) {
    const healthRes = await worker.fetch(new Request("https://example.workers.dev/health"), env);
    const healthText = await healthRes.text();
    assert.equal(healthRes.status, 200);
    assert.ok(!healthText.includes(FAKE_SECRET_KEY));
    const health = JSON.parse(healthText);
    assert.equal(health.ttsConfigured, true);
    assert.equal(health.ttsVoiceId, ADAM_VOICE_ID);
    assert.equal(health.ttsVoiceProfile, "adam");

    const statusRes = await worker.fetch(new Request("https://example.workers.dev/v3/status"), env);
    const statusText = await statusRes.text();
    assert.equal(statusRes.status, 200);
    assert.ok(!statusText.includes(FAKE_SECRET_KEY));
    const statusJson = JSON.parse(statusText);
    assert.equal(statusJson.ttsVoiceId, ADAM_VOICE_ID);
    assert.equal(statusJson.ttsVoiceProfile, "adam");
  }
});

test("POST /tts forwards sanitized error detail on HTTP 402/404 and reports quota_exceeded on 401", async () => {
  const origFetch = globalThis.fetch;
  try {
    globalThis.fetch = async () =>
      new Response(
        JSON.stringify({
          detail: {
            status: "payment_required",
            message: "Free users cannot use library voices via the API."
          }
        }),
        { status: 402, headers: { "Content-Type": "application/json" } }
      );

    const res402 = await worker.fetch(
      ttsRequest({ text: "Payment required detail" }, "10.40.3.1"),
      { ELEVENLABS_API_KEY: FAKE_SECRET_KEY }
    );
    const json402 = await res402.json();
    assert.equal(res402.status, 502);
    assert.equal(json402.status, 402);
    assert.equal(json402.code, "payment_required");

    globalThis.fetch = async () =>
      new Response(
        JSON.stringify({
          detail: {
            status: "quota_exceeded",
            message: "This request exceeds your quota."
          }
        }),
        { status: 401, headers: { "Content-Type": "application/json" } }
      );

    const res401 = await worker.fetch(
      ttsRequest({ text: "Quota 401 detail" }, "10.40.3.2"),
      { ELEVENLABS_API_KEY: FAKE_SECRET_KEY }
    );
    const json401 = await res401.json();
    assert.equal(res401.status, 502);
    assert.equal(json401.status, 401);
    assert.equal(json401.code, "quota_exceeded");
    assert.ok(json401.error.toLowerCase().includes("quota"));
  } finally {
    globalThis.fetch = origFetch;
  }
});
