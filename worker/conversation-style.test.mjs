import test from "node:test";
import assert from "node:assert/strict";
import worker from "./index.js";

function chatRequest(body) {
  return new Request("https://example.workers.dev/chat", {
    method: "POST",
    headers: { "Content-Type": "application/json", "CF-Connecting-IP": "10.7.0.1" },
    body: JSON.stringify(body)
  });
}

test("normal chat uses warm close-friend personality without changing the chat pipeline", async () => {
  const originalFetch = globalThis.fetch;
  let sent;
  try {
    globalThis.fetch = async (_url, options) => {
      sent = JSON.parse(options.body);
      return new Response(JSON.stringify({
        choices: [{ message: { content: "Aray, main sun raha hoon. Batao, kya hua?" } }]
      }), { status: 200, headers: { "Content-Type": "application/json" } });
    };

    const response = await worker.fetch(chatRequest({
      messages: [{ role: "user", content: "Yaar, aaj dil udaas hai." }],
      language: "roman-ur"
    }), { GROQ_API_KEY: "test" });
    const body = await response.json();

    assert.equal(response.status, 200);
    assert.equal(body.reply, "Aray, main sun raha hoon. Batao, kya hua?");
    assert.equal(sent.model, "llama-3.3-70b-versatile");
    assert.match(sent.messages[0].content, /trusted, caring close friend/i);
    assert.match(sent.messages[0].content, /Notice the user's mood/i);
    assert.match(sent.messages[0].content, /Match the user's language and script naturally/i);
    assert.match(sent.messages[0].content, /without pretending to be human/i);
    assert.match(sent.messages[0].content, /Active language: Roman Urdu/i);
  } finally {
    globalThis.fetch = originalFetch;
  }
});
