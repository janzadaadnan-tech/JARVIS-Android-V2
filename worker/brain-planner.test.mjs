import test from "node:test";
import assert from "node:assert/strict";
import worker from "./index.js";

function planRequest(body, ip = "10.9.0.1") {
  return new Request("https://example.workers.dev/plan", {
    method: "POST",
    headers: { "Content-Type": "application/json", "CF-Connecting-IP": ip },
    body: JSON.stringify(body)
  });
}

function jsonResponse(payload, status = 200) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json" }
  });
}

test("planner keeps ten context turns and receives semantic mood/action instructions", async () => {
  const originalFetch = globalThis.fetch;
  let sent;
  try {
    globalThis.fetch = async (_url, options) => {
      sent = JSON.parse(options.body);
      return jsonResponse({
        choices: [{
          message: {
            content: JSON.stringify({
              intent_type: "chat_and_action",
              mood: "tired",
              reply_text: "Bilkul boss, halka phulka music lagata hoon.",
              speak_reply: true,
              needs_clarification: false,
              tasks: [{ action: "type_text", text: "soothing feel good songs" }]
            })
          }
        }]
      });
    };
    const history = Array.from({ length: 12 }, (_, index) => ({
      role: index % 2 ? "assistant" : "user",
      content: `turn-${index}`
    }));
    const response = await worker.fetch(planRequest({
      transcript: "yaar koi pyara sa song play kar do, dimagh kaam nahi kar raha mood fresh ho jaye",
      foreground: "com.google.android.youtube",
      history
    }), { GROQ_API_KEY: "test" });
    const body = await response.json();
    assert.equal(response.status, 200);
    assert.equal(JSON.parse(body.plan).tasks[0].text, "soothing feel good songs");
    assert.equal(sent.messages.length, 12);
    assert.equal(sent.messages[1].content, "turn-2");
    assert.match(sent.messages[0].content, /last ten conversation messages/i);
    assert.match(sent.messages[0].content, /close, caring, respectful friend/i);
    assert.match(sent.messages[0].content, /without forced pet names/i);
    assert.match(sent.messages[0].content, /Never say 'step one'/i);
    assert.match(sent.messages[0].content, /clean entity/i);
    assert.match(sent.messages[0].content, /raw speech-to-text field is noisy evidence only/i);
    assert.match(sent.messages[0].content, /seek_media with seconds=N/i);
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test("planner falls back to the fast Groq model after a primary 429", async () => {
  const originalFetch = globalThis.fetch;
  const models = [];
  try {
    globalThis.fetch = async (_url, options) => {
      const payload = JSON.parse(options.body);
      models.push(payload.model);
      if (models.length === 1) return jsonResponse({ error: "rate limited" }, 429);
      return jsonResponse({
        choices: [{
          message: {
            content: JSON.stringify({
              intent_type: "chat_only",
              mood: "neutral",
              reply_text: "Haan boss, bolo.",
              speak_reply: true,
              needs_clarification: false,
              tasks: []
            })
          }
        }]
      });
    };
    const response = await worker.fetch(planRequest({ transcript: "Jarvis yaar gupshup karain" }, "10.9.0.2"), {
      GROQ_API_KEY: "test"
    });
    const body = await response.json();
    assert.equal(response.status, 200);
    assert.deepEqual(models, ["llama-3.3-70b-versatile", "llama-3.1-8b-instant"]);
    assert.equal(JSON.parse(body.plan).intent_type, "chat_only");
  } finally {
    globalThis.fetch = originalFetch;
  }
});
