import test from "node:test";
import assert from "node:assert/strict";
import worker from "./index.js";

function videoRequest(body, ip = "10.0.9.1") {
  return new Request("https://example.workers.dev/v3/video", {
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

test("Google Veo video generation returns pending operation on incomplete job", async () => {
  const origFetch = globalThis.fetch;
  try {
    globalThis.fetch = async (url) => {
      const u = String(url);
      if (u.includes(":predictLongRunning")) {
        return makeJsonResponse({ name: "operations/veo-op-123" });
      }
      if (u.includes("/operations/veo-op-123")) {
        return makeJsonResponse({ done: false });
      }
      throw new Error(`Unexpected URL: ${u}`);
    };

    const res = await worker.fetch(
      videoRequest({ prompt: "Cinematic drone shot over mountains" }),
      { VIDEO_API_KEY: "test-token" }
    );
    const json = await res.json();
    assert.equal(res.status, 202);
    assert.equal(json.status, "pending");
    assert.equal(json.operation, "operations/veo-op-123");
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("Google Veo video generation returns videoUrl when operation is done", async () => {
  const origFetch = globalThis.fetch;
  try {
    globalThis.fetch = async (url) => {
      const u = String(url);
      if (u.includes(":predictLongRunning")) {
        return makeJsonResponse({ name: "operations/veo-op-456" });
      }
      if (u.includes("/operations/veo-op-456")) {
        return makeJsonResponse({
          done: true,
          response: {
            generatedVideos: [{ video: { uri: "https://storage.googleapis.com/bucket/veo-output.mp4" } }]
          }
        });
      }
      throw new Error(`Unexpected URL: ${u}`);
    };

    const res = await worker.fetch(
      videoRequest({ prompt: "Futuristic city hyperlapse" }),
      { VIDEO_API_KEY: "test-token" }
    );
    const json = await res.json();
    assert.equal(res.status, 200);
    assert.equal(json.videoUrl, "https://storage.googleapis.com/bucket/veo-output.mp4");
    assert.equal(json.provider, "google-veo");
  } finally {
    globalThis.fetch = origFetch;
  }
});

test("Google Veo video generation handles upstream API errors and missing key gracefully", async () => {
  const origFetch = globalThis.fetch;
  try {
    // Missing key check
    const unconfiguredRes = await worker.fetch(
      videoRequest({ prompt: "test" }),
      {}
    );
    assert.equal(unconfiguredRes.status, 501);

    // Upstream error check
    globalThis.fetch = async () => makeJsonResponse({ error: { message: "Quota exceeded" } }, 429);
    const errRes = await worker.fetch(
      videoRequest({ prompt: "test" }),
      { VIDEO_API_KEY: "test-token" }
    );
    assert.equal(errRes.status, 429);
  } finally {
    globalThis.fetch = origFetch;
  }
});
