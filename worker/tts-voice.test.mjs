import test from "node:test";
import assert from "node:assert/strict";
import worker from "./index.js";

const ADAM_VOICE_ID = "pNInz6obpgDQGcFmaJgB";
const REMOVED_BUNTY_VOICE_ID = "7b9mYhmnp0y2qSH1FnBL";
const FAKE_SECRET_KEY = "sk_test_secret_never_leak_9999";

function ttsRequest(body, ip = "10.20.0.1") {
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

test("POST /tts defaults to original Adam voice ID when ELEVENLABS_VOICE_ID is unset or empty", async () => {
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
        ttsRequest({ text: "Hello from JARVIS Adam voice" }, `10.20.1.${idx + 1}`),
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
      const buf = new Uint8Array(await res.arrayBuffer());
      assert.ok(buf.byteLength > 0);
    }
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("POST /tts automatically replaces removed Bunty voice ID with Adam voice ID", async () => {
  const origFetch = globalThis.fetch;
  const calls = [];
  try {
    globalThis.fetch = async (url, init) => {
      calls.push({ url: String(url), init });
      return makeFakeMp3Response();
    };

    const res = await worker.fetch(
      ttsRequest({ text: "Override Bunty test" }, "10.20.2.1"),
      {
        ELEVENLABS_API_KEY: FAKE_SECRET_KEY,
        ELEVENLABS_VOICE_ID: REMOVED_BUNTY_VOICE_ID
      }
    );
    assert.equal(res.status, 200);
    assert.equal(res.headers.get("X-Voice-Source"), "elevenlabs-dynamic");
    assert.equal(calls.length, 1);
    assert.ok(calls[0].url.includes(`/v1/text-to-speech/${ADAM_VOICE_ID}`));
    assert.ok(!calls[0].url.includes(REMOVED_BUNTY_VOICE_ID));
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("GET /health reports Adam voice profile and never leaks ELEVENLABS_API_KEY", async () => {
  const reqDefault = new Request("https://example.workers.dev/health", { method: "GET" });
  const resDefault = await worker.fetch(reqDefault, {
    GEMINI_API_KEY: "dummy-gemini",
    ELEVENLABS_API_KEY: FAKE_SECRET_KEY,
    ELEVENLABS_VOICE_ID: REMOVED_BUNTY_VOICE_ID
  });
  const textDefault = await resDefault.text();
  assert.equal(resDefault.status, 200);
  assert.ok(!textDefault.includes(FAKE_SECRET_KEY), "Secret API key must never appear in /health response");
  const jsonDefault = JSON.parse(textDefault);
  assert.equal(jsonDefault.ttsConfigured, true);
  assert.equal(jsonDefault.ttsVoiceId, ADAM_VOICE_ID);
  assert.equal(jsonDefault.ttsVoiceProfile, "adam");

  const customVoiceId = "CustomVoice12345678";
  const resCustom = await worker.fetch(reqDefault, {
    GEMINI_API_KEY: "dummy-gemini",
    ELEVENLABS_API_KEY: FAKE_SECRET_KEY,
    ELEVENLABS_VOICE_ID: customVoiceId
  });
  const jsonCustom = await resCustom.json();
  assert.equal(jsonCustom.ttsVoiceId, customVoiceId);
  assert.equal(jsonCustom.ttsVoiceProfile, "custom");
});

test("POST /tts maps upstream 401/403 cleanly without leaking API key", async () => {
  const origFetch = globalThis.fetch;
  try {
    globalThis.fetch = async () =>
      new Response(JSON.stringify({ detail: { status: "invalid_api_key" } }), {
        status: 401,
        headers: { "Content-Type": "application/json" }
      });

    const res = await worker.fetch(
      ttsRequest({ text: "Auth failure check" }, "10.20.3.1"),
      { ELEVENLABS_API_KEY: FAKE_SECRET_KEY }
    );
    const bodyText = await res.text();
    assert.equal(res.status, 502);
    assert.ok(!bodyText.includes(FAKE_SECRET_KEY));
    const json = JSON.parse(bodyText);
    assert.equal(json.status, 401);
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("POST /tts strips accidental quotes, validates model ID, and scrubs secrets in HTTP 400 detail", async () => {
  const origFetch = globalThis.fetch;
  const calls = [];
  try {
    globalThis.fetch = async (url, init) => {
      calls.push({ url: String(url), body: JSON.parse(init.body) });
      return new Response(
        JSON.stringify({
          detail: {
            status: "bad_request",
            message: `Invalid parameter with key ${FAKE_SECRET_KEY}`
          }
        }),
        { status: 400, headers: { "Content-Type": "application/json" } }
      );
    };

    const res = await worker.fetch(
      ttsRequest({ text: "Sanitize 400 check" }, "10.20.4.1"),
      {
        ELEVENLABS_API_KEY: FAKE_SECRET_KEY,
        ELEVENLABS_VOICE_ID: ` "${ADAM_VOICE_ID}" `,
        ELEVENLABS_MODEL_ID: "bad model id!!"
      }
    );
    const bodyText = await res.text();
    assert.equal(res.status, 502);
    assert.ok(calls[0].url.includes(`/v1/text-to-speech/${ADAM_VOICE_ID}`));
    assert.equal(calls[0].body.model_id, "eleven_multilingual_v2");
    assert.ok(!bodyText.includes(FAKE_SECRET_KEY), "Secret API key must be scrubbed from upstream error detail");
    const json = JSON.parse(bodyText);
    assert.equal(json.status, 400);
    assert.equal(json.code, "bad_request");
    assert.ok(json.error.includes("bad_request"));
    assert.ok(json.error.includes("[redacted]"));
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("POST /tts maps api_key_id_used_as_api_key to actionable fix message", async () => {
  const origFetch = globalThis.fetch;
  try {
    globalThis.fetch = async () =>
      new Response(
        JSON.stringify({
          detail: {
            status: "api_key_id_used_as_api_key",
            message: "API key ID used as API key - only valid API keys can be used."
          }
        }),
        { status: 400, headers: { "Content-Type": "application/json" } }
      );

    const res = await worker.fetch(
      ttsRequest({ text: "Key ID error test" }, "10.20.5.1"),
      { ELEVENLABS_API_KEY: "not_an_sk_key_id" }
    );
    const json = await res.json();
    assert.equal(res.status, 502);
    assert.equal(json.status, 400);
    assert.equal(json.code, "api_key_id_used_as_api_key");
    assert.ok(json.error.includes("API key ID"));
    assert.ok(json.error.includes("sk_"));
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("POST /tts forwards sanitized detail on HTTP 402 payment_required errors", async () => {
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

    const res = await worker.fetch(
      ttsRequest({ text: "Payment required detail test" }, "10.20.6.1"),
      { ELEVENLABS_API_KEY: FAKE_SECRET_KEY }
    );
    const json = await res.json();
    assert.equal(res.status, 502);
    assert.equal(json.status, 402);
    assert.equal(json.code, "payment_required");
    assert.ok(json.error.includes("library voices"));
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
      ttsRequest({ text: "Quota 401 test" }, "10.20.7.1"),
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

