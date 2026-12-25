import test from "node:test";
import assert from "node:assert/strict";
import worker from "./index.js";

function chatRequest(body, ip = "10.0.0.1") {
  return new Request("https://example.workers.dev/chat", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "CF-Connecting-IP": ip
    },
    body: JSON.stringify(body)
  });
}

function makeJsonResponse(payload, status = 200) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json" }
  });
}

function makeSseResponse(text) {
  const chunk = `data: ${JSON.stringify({
    candidates: [{ content: { parts: [{ text }] } }]
  })}\n\n`;
  return new Response(chunk, {
    status: 200,
    headers: { "Content-Type": "text/event-stream" }
  });
}

test("explicit GEMINI_MODEL clears stale cached gemini-3.8-flash and takes exclusive priority", async () => {
  const origFetch = globalThis.fetch;
  const calledUrls = [];
  let ipCounter = 10;

  try {
    // Phase 1: No GEMINI_MODEL set — static defaults 404, discovery returns gemini-3.8-flash, which succeeds and gets cached.
    globalThis.fetch = async (url) => {
      const u = String(url);
      calledUrls.push(u);
      if (u.includes("/v1beta/models?pageSize=")) {
        return makeJsonResponse({
          models: [
            { name: "models/gemini-3.8-flash", supportedGenerationMethods: ["generateContent"] }
          ]
        });
      }
      if (u.includes("gemini-3.8-flash:generateContent")) {
        return makeJsonResponse({
          candidates: [{ content: { parts: [{ text: "From discovered 3.8" }] } }]
        });
      }
      return makeJsonResponse({ error: { code: 404 } }, 404);
    };

    const unconfiguredRes = await worker.fetch(
      chatRequest({ messages: [{ role: "user", content: "hi" }] }, `10.0.1.${ipCounter++}`),
      { GEMINI_API_KEY: "dummy-key" }
    );
    assert.equal(unconfiguredRes.status, 200);
    assert.ok(calledUrls.some((u) => u.includes("gemini-3.8-flash:generateContent")));

    // Phase 2: Now GEMINI_MODEL is explicitly set to gemini-2.5-flash-lite.
    // Must clear stale cached gemini-3.8-flash and send ONLY to gemini-2.5-flash-lite.
    calledUrls.length = 0;
    globalThis.fetch = async (url) => {
      const u = String(url);
      calledUrls.push(u);
      if (u.includes("gemini-2.5-flash-lite:generateContent")) {
        return makeJsonResponse({
          candidates: [{ content: { parts: [{ text: "From configured lite" }] } }]
        });
      }
      throw new Error(`Unexpected model URL called: ${u}`);
    };

    const configuredRes = await worker.fetch(
      chatRequest({ messages: [{ role: "user", content: "hello" }], fastVoice: true }, `10.0.1.${ipCounter++}`),
      { GEMINI_API_KEY: "dummy-key", GEMINI_MODEL: "gemini-2.5-flash-lite" }
    );
    const configuredJson = await configuredRes.json();
    assert.equal(configuredRes.status, 200);
    assert.equal(configuredJson.reply, "From configured lite");
    assert.equal(calledUrls.length, 1);
    assert.ok(calledUrls[0].includes("gemini-2.5-flash-lite:generateContent"));

    // Phase 3: Same check for SSE streaming chat.
    calledUrls.length = 0;
    globalThis.fetch = async (url) => {
      const u = String(url);
      calledUrls.push(u);
      if (u.includes("gemini-2.5-flash-lite:streamGenerateContent")) {
        return makeSseResponse("Streamed from lite");
      }
      throw new Error(`Unexpected streaming URL called: ${u}`);
    };

    const streamRes = await worker.fetch(
      chatRequest({ messages: [{ role: "user", content: "stream" }], stream: true, fastVoice: true }, `10.0.1.${ipCounter++}`),
      { GEMINI_API_KEY: "dummy-key", GEMINI_MODEL: "gemini-2.5-flash-lite" }
    );
    const streamText = await streamRes.text();
    assert.equal(streamRes.status, 200);
    assert.ok(streamText.includes("Streamed from lite"));
    assert.equal(calledUrls.length, 1);
    assert.ok(calledUrls[0].includes("gemini-2.5-flash-lite:streamGenerateContent"));
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("explicit GEMINI_MODEL never silently switches to gemini-3.8-flash on 429/503/404", async () => {
  const origFetch = globalThis.fetch;
  try {
    for (const status of [429, 503, 404]) {
      const calledUrls = [];
      globalThis.fetch = async (url) => {
        calledUrls.push(String(url));
        return makeJsonResponse({ error: { code: status } }, status);
      };

      // Non-stream
      const nonStreamRes = await worker.fetch(
        chatRequest({ messages: [{ role: "user", content: "test" }] }, `10.0.2.${status}`),
        { GEMINI_API_KEY: "dummy-key", GEMINI_MODEL: "gemini-2.5-flash-lite" }
      );
      const nonStreamJson = await nonStreamRes.json();
      assert.equal(nonStreamJson.model, "gemini-2.5-flash-lite");
      assert.equal(nonStreamJson.status, status);
      assert.equal(calledUrls.length, 1);
      assert.ok(calledUrls[0].includes("gemini-2.5-flash-lite:generateContent"));
      assert.ok(!calledUrls.some((u) => u.includes("gemini-3.8-flash") || u.includes("models?pageSize")));

      // Stream
      calledUrls.length = 0;
      const streamRes = await worker.fetch(
        chatRequest({ messages: [{ role: "user", content: "test" }], stream: true }, `10.0.3.${status}`),
        { GEMINI_API_KEY: "dummy-key", GEMINI_MODEL: "gemini-2.5-flash-lite" }
      );
      const sseText = await streamRes.text();
      assert.ok(sseText.includes(`"model":"gemini-2.5-flash-lite"`));
      assert.ok(sseText.includes(`"status":${status}`));
      assert.equal(calledUrls.length, 1);
      assert.ok(calledUrls[0].includes("gemini-2.5-flash-lite:streamGenerateContent"));
      assert.ok(!calledUrls.some((u) => u.includes("gemini-3.8-flash") || u.includes("models?pageSize")));
    }
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("vision and grounded search prioritize explicit GEMINI_MODEL over stale cache", async () => {
  const origFetch = globalThis.fetch;
  const calledUrls = [];
  try {
    globalThis.fetch = async (url) => {
      const u = String(url);
      calledUrls.push(u);
      return makeJsonResponse({
        candidates: [{ content: { parts: [{ text: "ok" }] } }]
      });
    };

    // Vision
    const visionReq = new Request("https://example.workers.dev/vision", {
      method: "POST",
      headers: { "Content-Type": "application/json", "CF-Connecting-IP": "10.0.4.1" },
      body: JSON.stringify({
        imageBase64: "AAAA",
        mimeType: "image/png",
        prompt: "Describe"
      })
    });
    const visionRes = await worker.fetch(visionReq, {
      GEMINI_API_KEY: "dummy-key",
      GEMINI_MODEL: "gemini-2.5-flash-lite"
    });
    const visionJson = await visionRes.json();
    assert.equal(visionRes.status, 200);
    assert.equal(visionJson.model, "gemini-2.5-flash-lite");
    assert.ok(calledUrls[0].includes("gemini-2.5-flash-lite:generateContent"));

    // Grounded search (/intel mode=search)
    calledUrls.length = 0;
    const intelReq = new Request("https://example.workers.dev/intel", {
      method: "POST",
      headers: { "Content-Type": "application/json", "CF-Connecting-IP": "10.0.4.2" },
      body: JSON.stringify({ mode: "search", query: "test query" })
    });
    const intelRes = await worker.fetch(intelReq, {
      GEMINI_API_KEY: "dummy-key",
      GEMINI_MODEL: "gemini-2.5-flash-lite"
    });
    assert.equal(intelRes.status, 200);
    assert.ok(calledUrls.some((u) => u.includes("gemini-2.5-flash-lite:generateContent")));
    assert.ok(!calledUrls.some((u) => u.includes("gemini-3.8-flash")));
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("invalid display label GEMINI_MODEL is ignored safely", async () => {
  const origFetch = globalThis.fetch;
  const calledUrls = [];
  try {
    globalThis.fetch = async (url) => {
      calledUrls.push(String(url));
      return makeJsonResponse({
        candidates: [{ content: { parts: [{ text: "fallback ok" }] } }]
      });
    };
    const res = await worker.fetch(
      chatRequest({ messages: [{ role: "user", content: "hi" }] }, "10.0.5.1"),
      { GEMINI_API_KEY: "dummy-key", GEMINI_MODEL: "Gemini Helium (default)" }
    );
    assert.equal(res.status, 200);
    assert.ok(calledUrls[0].includes("gemini-2.5-flash:generateContent"));
    assert.ok(!calledUrls[0].includes("Helium"));
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("unconfigured GEMINI_MODEL still falls back across default Flash models", async () => {
  const origFetch = globalThis.fetch;
  const calledUrls = [];
  try {
    globalThis.fetch = async (url) => {
      const u = String(url);
      calledUrls.push(u);
      if (u.includes("gemini-2.5-flash:generateContent")) {
        return makeJsonResponse({ error: { code: 503 } }, 503);
      }
      if (u.includes("gemini-2.5-flash-lite:generateContent")) {
        return makeJsonResponse({
          candidates: [{ content: { parts: [{ text: "fallback lite reply" }] } }]
        });
      }
      return makeJsonResponse({ error: { code: 500 } }, 500);
    };

    const res = await worker.fetch(
      chatRequest({ messages: [{ role: "user", content: "hi" }] }, "10.0.6.1"),
      { GEMINI_API_KEY: "dummy-key" }
    );
    const json = await res.json();
    assert.equal(res.status, 200);
    assert.equal(json.reply, "fallback lite reply");
    assert.equal(calledUrls.length, 2);
    assert.ok(calledUrls[0].includes("gemini-2.5-flash:generateContent"));
    assert.ok(calledUrls[1].includes("gemini-2.5-flash-lite:generateContent"));
  } finally {
    globalThis.fetch = origFetch;
  }
});
