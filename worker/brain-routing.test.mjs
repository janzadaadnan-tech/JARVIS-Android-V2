import test from "node:test";
import assert from "node:assert/strict";
import worker from "./index.js";

function request(text, ip) {
  return new Request("https://example.workers.dev/chat", {
    method: "POST",
    headers: { "Content-Type": "application/json", "CF-Connecting-IP": ip },
    body: JSON.stringify({ messages: [{ role: "user", content: text }] })
  });
}
function json(payload, status = 200) {
  return new Response(JSON.stringify(payload), { status, headers: { "Content-Type": "application/json" } });
}
const originalFetch = globalThis.fetch;

test("routine chat selects Groq and complex reasoning selects Gemini", async () => {
  const urls = [];
  globalThis.fetch = async (url) => {
    urls.push(String(url));
    if (String(url).includes("api.groq.com")) {
      return json({ choices: [{ message: { content: "Groq response" } }] });
    }
    return json({ candidates: [{ content: { parts: [{ text: "Gemini response" }] } }] });
  };
  try {
    const env = { GROQ_API_KEY: "test-groq", GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" };
    const routine = await worker.fetch(request("Hi Jarvis, how are you?", "brain-routine"), env);
    const routineBody = await routine.json();
    assert.equal(routineBody.provider, "groq");
    assert.ok(urls[0].includes("api.groq.com"));

    urls.length = 0;
    const complex = await worker.fetch(
      request("Analyze the contradictions and compare the possible explanations step by step.", "brain-complex"),
      env
    );
    const complexBody = await complex.json();
    assert.equal(complexBody.provider, "gemini");
    assert.ok(urls[0].includes("generativelanguage.googleapis.com"));
    assert.equal(complexBody.routeReason, "complex reasoning or multi-step task");
    assert.ok(complexBody.latencyMs >= 0);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("Roman Urdu and Urdu multi-step reasoning prompts route to Gemini", async () => {
  const urls = [];
  globalThis.fetch = async (url) => {
    urls.push(String(url));
    if (String(url).includes("generativelanguage.googleapis.com")) {
      return json({ candidates: [{ content: { parts: [{ text: "Multilingual reasoning response" }] } }] });
    }
    return json({ choices: [{ message: { content: "Groq response" } }] });
  };
  try {
    const env = { GROQ_API_KEY: "test-groq", GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" };
    const roman = await worker.fetch(request("In dono theories ka muqabla karo aur contradictions samjhao.", "brain-roman-urdu"), env);
    assert.equal((await roman.json()).provider, "gemini");
    assert.ok(urls[0].includes("generativelanguage.googleapis.com"));

    urls.length = 0;
    const urdu = await worker.fetch(request("اس دلیل میں تضاد تلاش کرو اور تجزیہ کرو۔", "brain-urdu"), env);
    assert.equal((await urdu.json()).provider, "gemini");
    assert.ok(urls[0].includes("generativelanguage.googleapis.com"));
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("Gemini failure falls back to Groq and records the fallback provider", async () => {
  const urls = [];
  globalThis.fetch = async (url) => {
    urls.push(String(url));
    if (String(url).includes("generativelanguage.googleapis.com")) return json({ error: { message: "temporary" } }, 503);
    return json({ choices: [{ message: { content: "Fallback answer" } }] });
  };
  try {
    const response = await worker.fetch(
      request("Explain the root cause and analyze the contradictory evidence.", "brain-fallback"),
      { GROQ_API_KEY: "test-groq", GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" }
    );
    const body = await response.json();
    assert.equal(body.provider, "groq");
    assert.equal(body.fallbackFrom, "gemini");
    assert.equal(body.reply, "Fallback answer");
    assert.ok(urls.some((url) => url.includes("generativelanguage.googleapis.com")));
    assert.ok(urls.some((url) => url.includes("api.groq.com")));
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("an empty Gemini candidate is rejected and falls back instead of returning a false success", async () => {
  globalThis.fetch = async (url) => String(url).includes("generativelanguage.googleapis.com")
    ? json({ candidates: [] })
    : json({ choices: [{ message: { content: "Validated Groq fallback" } }] });
  try {
    const response = await worker.fetch(
      request("Analyze this multi-step reasoning problem.", "brain-empty-candidate"),
      { GROQ_API_KEY: "test-groq", GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" }
    );
    const body = await response.json();
    assert.equal(response.status, 200);
    assert.equal(body.provider, "groq");
    assert.equal(body.reply, "Validated Groq fallback");
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("Groq failure falls back to Gemini", async () => {
  globalThis.fetch = async (url) => String(url).includes("api.groq.com")
    ? json({ error: { message: "rate limited" } }, 429)
    : json({ candidates: [{ content: { parts: [{ text: "Gemini fallback answer" }] } }] });
  try {
    const response = await worker.fetch(
      request("Good morning Jarvis.", "brain-groq-failure"),
      { GROQ_API_KEY: "test-groq", GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" }
    );
    const body = await response.json();
    assert.equal(body.provider, "gemini");
    assert.equal(body.fallbackFrom, "groq");
    assert.equal(body.reply, "Gemini fallback answer");
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("both providers unavailable returns a real service error", async () => {
  const response = await worker.fetch(request("Hello", "brain-no-providers"), {});
  assert.notEqual(response.status, 200);
  const body = await response.json();
  assert.ok(body.error);
});


test("complex Gemini tasks retain normal thinking even when fastVoice is requested", async () => {
  const payloads = [];
  globalThis.fetch = async (_url, init) => {
    payloads.push(JSON.parse(init.body));
    return json({ candidates: [{ content: { parts: [{ text: "Reasoning response" }] } }] });
  };
  try {
    const makeRequest = (text, ip) => new Request("https://example.workers.dev/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json", "CF-Connecting-IP": ip },
      body: JSON.stringify({ messages: [{ role: "user", content: text }], fastVoice: true })
    });
    const env = { GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash" };
    await worker.fetch(makeRequest("Explain why this conclusion contradicts the evidence.", "thinking-complex"), env);
    assert.equal(payloads[0].generationConfig.thinkingConfig, undefined);

    await worker.fetch(makeRequest("Hello Jarvis", "thinking-routine"), env);
    assert.equal(payloads[1].generationConfig.thinkingConfig.thinkingBudget, 0);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("conversation history memory and Roman Urdu language instruction reach Gemini", async () => {
  let payload = null;
  globalThis.fetch = async (_url, init) => {
    payload = JSON.parse(init.body);
    return json({ candidates: [{ content: { parts: [{ text: "Context-aware response" }] } }] });
  };
  try {
    const req = new Request("https://example.workers.dev/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json", "CF-Connecting-IP": "brain-context" },
      body: JSON.stringify({
        language: "roman-ur",
        memoryContext: "- [Preference] User prefers Roman Urdu replies",
        messages: [
          { role: "user", content: "Mera jawab kis zaban mein hona chahiye?" },
          { role: "assistant", content: "Aap Roman Urdu pasand karte hain." },
          { role: "user", content: "Aur ab kya?" }
        ]
      })
    });
    const response = await worker.fetch(req, {
      GEMINI_API_KEY: "test-gemini",
      GEMINI_MODEL: "gemini-2.5-flash-lite"
    });
    assert.equal(response.status, 200);
    const system = payload.systemInstruction.parts[0].text;
    assert.match(system, /Active language: Roman Urdu/);
    assert.match(system, /User-approved personal context/);
    assert.match(system, /User prefers Roman Urdu replies/);
    const joined = payload.contents.map((item) => item.parts.map((part) => part.text).join(" ")).join(" ");
    assert.match(joined, /Mera jawab kis zaban mein hona chahiye/);
    assert.match(joined, /Aap Roman Urdu pasand karte hain/);
    assert.match(joined, /Aur ab kya/);
  } finally {
    globalThis.fetch = originalFetch;
  }
});



test("streaming chat reports the actual selected provider and completion metadata", async () => {
  globalThis.fetch = async (url) => {
    assert.ok(String(url).includes("api.groq.com"));
    return new Response(
      "data: " + JSON.stringify({ choices: [{ delta: { content: "Hello from Groq." } }] }) + "\n\ndata: [DONE]\n\n",
      { status: 200, headers: { "Content-Type": "text/event-stream" } }
    );
  };
  try {
    const req = new Request("https://example.workers.dev/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json", "CF-Connecting-IP": "brain-stream-groq" },
      body: JSON.stringify({ messages: [{ role: "user", content: "Hi Jarvis" }], stream: true })
    });
    const response = await worker.fetch(req, { GROQ_API_KEY: "test-groq" });
    const streamText = await response.text();
    assert.equal(response.status, 200);
    assert.match(streamText, /"provider":"groq"/);
    assert.match(streamText, /"routeReason":"Groq is the only configured chat provider"/);
    assert.match(streamText, /"done":true/);
    assert.match(streamText, /"reply":"Hello from Groq\."/);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("streaming falls back to Groq when Gemini fails before emitting any content", async () => {
  globalThis.fetch = async (url) => {
    if (String(url).includes("generativelanguage.googleapis.com")) return new Response("{}", { status: 503 });
    if (String(url).includes("api.groq.com")) {
      return new Response(
        "data: " + JSON.stringify({ choices: [{ delta: { content: "Recovered stream." } }] }) + "\n\ndata: [DONE]\n\n",
        { status: 200, headers: { "Content-Type": "text/event-stream" } }
      );
    }
    throw new Error("Unexpected URL");
  };
  try {
    const req = new Request("https://example.workers.dev/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json", "CF-Connecting-IP": "brain-stream-fallback" },
      body: JSON.stringify({
        messages: [{ role: "user", content: "Analyze the root cause and compare the possible explanations step by step." }],
        stream: true,
        fastVoice: true
      })
    });
    const response = await worker.fetch(req, {
      GROQ_API_KEY: "test-groq",
      GEMINI_API_KEY: "test-gemini",
      GEMINI_MODEL: "gemini-2.5-flash-lite"
    });
    const streamText = await response.text();
    assert.equal(response.status, 200);
    assert.match(streamText, /"provider":"groq"/);
    assert.match(streamText, /"fallbackFrom":"gemini"/);
    assert.match(streamText, /"reply":"Recovered stream\."/);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("last-observed provider health changes only after real mocked provider calls", async () => {
  globalThis.fetch = async (url) => {
    if (String(url).includes("generativelanguage.googleapis.com")) return json({ error: { message: "temporary" } }, 503);
    return json({ choices: [{ message: { content: "Groq fallback succeeded" } }] });
  };
  try {
    const response = await worker.fetch(
      request("Analyze the contradictions and explain the root cause.", "provider-health-observed"),
      { GROQ_API_KEY: "test-groq", GEMINI_API_KEY: "test-gemini", GEMINI_MODEL: "gemini-2.5-flash-lite" }
    );
    const body = await response.json();
    assert.equal(body.provider, "groq");
    assert.equal(body.fallbackFrom, "gemini");

    const healthResponse = await worker.fetch(
      new Request("https://example.workers.dev/health"),
      { GROQ_API_KEY: "test-groq", GEMINI_API_KEY: "test-gemini" }
    );
    const health = await healthResponse.json();
    assert.equal(health.lastObservedProviderHealth.gemini.status, "degraded");
    assert.equal(health.lastObservedProviderHealth.groq.status, "healthy");
    assert.ok(health.lastObservedProviderHealth.gemini.lastCheckedAt);
    assert.ok(health.lastObservedProviderHealth.groq.lastSuccessAt);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("health exposes configured providers without claiming a per-request active provider", async () => {
  const response = await worker.fetch(new Request("https://example.workers.dev/health"), {
    GROQ_API_KEY: "test-groq",
    GEMINI_API_KEY: "test-gemini"
  });
  const body = await response.json();
  assert.deepEqual(body.configuredProviders, ["groq", "gemini"]);
  assert.equal(body.routingMode, "task-aware");
  assert.equal(body.provider, "groq+gemini");
  assert.ok(body.lastObservedProviderHealth.groq);
  assert.ok(body.lastObservedProviderHealth.gemini);
  assert.ok(["healthy", "degraded", "unknown"].includes(body.lastObservedProviderHealth.groq.status));
});
