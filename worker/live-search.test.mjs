import test from "node:test";
import assert from "node:assert/strict";
import worker from "./index.js";

function request(query, ip) {
  return new Request("https://example.workers.dev/intel", {
    method: "POST",
    headers: { "Content-Type": "application/json", "CF-Connecting-IP": ip },
    body: JSON.stringify({ mode: "search", query })
  });
}
function json(payload, status = 200) {
  return new Response(JSON.stringify(payload), { status, headers: { "Content-Type": "application/json" } });
}
const originalFetch = globalThis.fetch;

test("grounded search retries one transient 429 and returns a sourced result", async () => {
  let calls = 0;
  globalThis.fetch = async (url) => {
    if (String(url).includes("generativelanguage.googleapis.com")) {
      calls++;
      if (calls === 1) return json({}, 429);
      return json({
        candidates: [{
          content: { parts: [{ text: "Verified search answer." }] },
          groundingMetadata: { groundingChunks: [{ web: { uri: "https://example.com/source", title: "Source" } }] }
        }]
      });
    }
    throw new Error("Unexpected RSS request for non-news query");
  };
  try {
    const response = await worker.fetch(
      request("What is the current USD PKR exchange rate?", "search-retry"),
      { GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" }
    );
    const body = await response.json();
    assert.equal(response.status, 200);
    assert.equal(calls, 2);
    assert.equal(body.searchProvider, "gemini");
    assert.equal(body.reply, "Verified search answer.");
    assert.equal(body.sources[0].url, "https://example.com/source");
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("news RSS is a fallback after Gemini rate limiting", async () => {
  let geminiCalls = 0;
  globalThis.fetch = async (url) => {
    if (String(url).includes("generativelanguage.googleapis.com")) {
      geminiCalls++;
      return json({}, 429);
    }
    if (String(url).includes("news.google.com")) {
      return new Response(
        "<rss><channel><item><title>Verified news headline</title><link>https://example.com/news</link><pubDate>Tue, 30 Dec 2026 10:00:00 GMT</pubDate></item></channel></rss>",
        { status: 200, headers: { "Content-Type": "application/rss+xml" } }
      );
    }
    throw new Error("Unexpected URL");
  };
  try {
    const response = await worker.fetch(
      request("latest technology news headlines", "search-rss-fallback"),
      { GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" }
    );
    const body = await response.json();
    assert.equal(response.status, 200);
    assert.equal(geminiCalls, 2);
    assert.equal(body.searchProvider, "rss");
    assert.match(body.reply, /Verified news headline/);
    assert.equal(body.sources[0].url, "https://example.com/news");
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("successful search is cached for repeated normalized queries", async () => {
  let calls = 0;
  globalThis.fetch = async (url) => {
    calls++;
    if (String(url).includes("generativelanguage.googleapis.com")) {
      return json({ candidates: [{
        content: { parts: [{ text: "Cached verified answer" }] },
        groundingMetadata: { groundingChunks: [{ web: { uri: "https://example.com/cache-source", title: "Cache source" } }] }
      }] });
    }
    throw new Error("RSS not expected");
  };
  try {
    const env = { GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" };
    const first = await worker.fetch(request("What is the current prime minister of Pakistan?", "search-cache-1"), env);
    const firstBody = await first.json();
    const callsAfterFirst = calls;
    const second = await worker.fetch(request("  what is the current prime minister of Pakistan? ", "search-cache-2"), env);
    const secondBody = await second.json();
    assert.equal(firstBody.reply, "Cached verified answer");
    assert.equal(secondBody.reply, "Cached verified answer");
    assert.equal(secondBody.cached, true);
    assert.equal(secondBody.generatedAt, firstBody.generatedAt);
    assert.ok(secondBody.servedAt);
    assert.equal(calls, callsAfterFirst);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("concurrent duplicate queries share one upstream search", async () => {
  let calls = 0;
  globalThis.fetch = async (url) => {
    calls++;
    await new Promise((resolve) => setTimeout(resolve, 40));
    if (String(url).includes("generativelanguage.googleapis.com")) {
      return json({ candidates: [{
        content: { parts: [{ text: "One shared result" }] },
        groundingMetadata: { groundingChunks: [{ web: { uri: "https://example.com/dedupe-source", title: "Dedupe source" } }] }
      }] });
    }
    throw new Error("RSS not expected");
  };
  try {
    const env = { GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" };
    const [first, second] = await Promise.all([
      worker.fetch(request("What is the current population of Karachi?", "search-dedupe-1"), env),
      worker.fetch(request("What is the current population of Karachi?", "search-dedupe-2"), env)
    ]);
    assert.equal((await first.json()).reply, "One shared result");
    assert.equal((await second.json()).reply, "One shared result");
    assert.equal(calls, 1);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("Gemini timeout is reported honestly instead of fabricated live data", async () => {
  globalThis.fetch = async () => {
    const error = new Error("timeout");
    error.name = "AbortError";
    throw error;
  };
  try {
    const response = await worker.fetch(
      request("What is the live price of a specific stock?", "search-timeout"),
      { GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" }
    );
    const body = await response.json();
    assert.equal(response.status, 504);
    assert.equal(body.searchProvider, "none");
    assert.match(body.error, /timed out/i);
  } finally {
    globalThis.fetch = originalFetch;
  }
});


test("search provider HTTP failure is surfaced as failure", async () => {
  globalThis.fetch = async (url) => {
    if (String(url).includes("generativelanguage.googleapis.com")) return json({ error: { message: "upstream unavailable" } }, 503);
    throw new Error("RSS not expected for a non-news query");
  };
  try {
    const response = await worker.fetch(
      request("Find the current status of a specific live service", "search-provider-503"),
      { GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" }
    );
    const body = await response.json();
    assert.equal(response.status, 503);
    assert.equal(body.searchProvider, "none");
    assert.match(body.error, /failed on Gemini/i);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("Gemini text without grounding sources is rejected as unverified", async () => {
  globalThis.fetch = async () => json({
    candidates: [{ content: { parts: [{ text: "An unsupported live claim." }] } }]
  });
  try {
    const response = await worker.fetch(
      request("What is happening right now in a specific place?", "search-no-sources"),
      { GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" }
    );
    const body = await response.json();
    assert.equal(response.status, 502);
    assert.equal(body.searchProvider, "none");
    assert.match(body.error, /no verifiable sources/i);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("search failure after rate limit stays an error when no suitable news fallback exists", async () => {
  globalThis.fetch = async (url) => {
    if (String(url).includes("generativelanguage.googleapis.com")) return json({}, 429);
    throw new Error("RSS unavailable");
  };
  try {
    const response = await worker.fetch(
      request("What is the live price of a specific stock?", "search-no-fallback"),
      { GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" }
    );
    const body = await response.json();
    assert.equal(response.status, 429);
    assert.equal(body.searchProvider, "none");
    assert.match(body.error, /no alternate live source/i);
  } finally {
    globalThis.fetch = originalFetch;
  }
});
