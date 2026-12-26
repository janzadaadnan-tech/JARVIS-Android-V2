import test from "node:test";
import assert from "node:assert/strict";
import worker from "./index.js";

const BUNTY_VOICE_ID = "7b9mYhmnp0y2qSH1FnBL";
const DISALLOWED_ADAM_VOICE_ID = "pNInz6obpgDQGcFmaJgB";
const FAKE_SECRET_KEY = "sk_test_secret_never_leak_9999";

function ttsRequest(body, ip = "10.30.0.1") {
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

test("POST /tts defaults strictly to Bunty voice ID when ELEVENLABS_VOICE_ID is unset or empty", async () => {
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
        ttsRequest({ text: "Hello from JARVIS Bunty voice" }, `10.30.1.${idx + 1}`),
        env
      );
      assert.equal(res.status, 200);
      assert.equal(res.headers.get("Content-Type"), "audio/mpeg");
      assert.equal(res.headers.get("X-Voice-Source"), "elevenlabs-dynamic");
      assert.equal(calls.length, 1);
      assert.ok(
        calls[0].url.includes(`https://api.elevenlabs.io/v1/text-to-speech/${BUNTY_VOICE_ID}`),
        `Expected Bunty voice URL, got: ${calls[0].url}`
      );
      assert.ok(!calls[0].url.includes(DISALLOWED_ADAM_VOICE_ID));
      assert.equal(calls[0].init.headers["xi-api-key"], FAKE_SECRET_KEY);
    }
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("POST /tts blocks Adam voice ID and routes strictly to Bunty", async () => {
  const origFetch = globalThis.fetch;
  const calls = [];
  try {
    globalThis.fetch = async (url, init) => {
      calls.push({ url: String(url), init });
      return makeFakeMp3Response();
    };

    const res = await worker.fetch(
      ttsRequest({ text: "Block Adam test" }, "10.30.2.1"),
      {
        ELEVENLABS_API_KEY: FAKE_SECRET_KEY,
        ELEVENLABS_VOICE_ID: DISALLOWED_ADAM_VOICE_ID
      }
    );
    assert.equal(res.status, 200);
    assert.equal(calls.length, 1);
    assert.ok(calls[0].url.includes(`/v1/text-to-speech/${BUNTY_VOICE_ID}`));
    assert.ok(!calls[0].url.includes(DISALLOWED_ADAM_VOICE_ID));
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("GET /health and GET /v3/status report Bunty voice profile and never leak ELEVENLABS_API_KEY", async () => {
  const env = {
    GEMINI_API_KEY: "dummy-gemini",
    ELEVENLABS_API_KEY: FAKE_SECRET_KEY,
    ELEVENLABS_VOICE_ID: DISALLOWED_ADAM_VOICE_ID
  };

  const healthRes = await worker.fetch(new Request("https://example.workers.dev/health"), env);
  const healthText = await healthRes.text();
  assert.equal(healthRes.status, 200);
  assert.ok(!healthText.includes(FAKE_SECRET_KEY));
  const health = JSON.parse(healthText);
  assert.equal(health.ttsConfigured, true);
  assert.equal(health.ttsVoiceId, BUNTY_VOICE_ID);
  assert.equal(health.ttsVoiceProfile, "bunty");

  const statusRes = await worker.fetch(new Request("https://example.workers.dev/v3/status"), env);
  const statusJson = await statusRes.json();
  assert.equal(statusRes.status, 200);
  assert.equal(statusJson.ttsVoiceId, BUNTY_VOICE_ID);
});

test("POST /tts never silently falls back to Adam when Bunty returns HTTP 402 or 404", async () => {
  const origFetch = globalThis.fetch;
  const calls = [];
  try {
    for (const status of [402, 404]) {
      calls.length = 0;
      globalThis.fetch = async (url) => {
        calls.push(String(url));
        return new Response(
          JSON.stringify({
            detail: {
              status: status === 402 ? "payment_required" : "voice_not_found",
              message: status === 402 ? "Free users cannot use library voices via the API." : "Voice not found."
            }
          }),
          { status, headers: { "Content-Type": "application/json" } }
        );
      };

      const res = await worker.fetch(
        ttsRequest({ text: `Bunty error ${status}` }, `10.30.3.${status}`),
        { ELEVENLABS_API_KEY: FAKE_SECRET_KEY, ELEVENLABS_VOICE_ID: BUNTY_VOICE_ID }
      );
      const json = await res.json();
      assert.equal(res.status, 502);
      assert.equal(json.status, status);
      assert.equal(calls.length, 1);
      assert.ok(calls[0].includes(BUNTY_VOICE_ID));
      assert.ok(!calls[0].includes(DISALLOWED_ADAM_VOICE_ID));
    }
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("POST /tts reports quota_exceeded accurately even when ElevenLabs returns HTTP 401", async () => {
  const origFetch = globalThis.fetch;
  try {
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

    const res = await worker.fetch(
      ttsRequest({ text: "Quota 401 test" }, "10.30.4.1"),
      { ELEVENLABS_API_KEY: FAKE_SECRET_KEY }
    );
    const json = await res.json();
    assert.equal(res.status, 502);
    assert.equal(json.status, 401);
    assert.equal(json.code, "quota_exceeded");
    assert.ok(json.error.toLowerCase().includes("quota"));
  } finally {
    globalThis.fetch = origFetch;
  }
});
