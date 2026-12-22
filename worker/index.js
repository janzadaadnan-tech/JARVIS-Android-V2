const SYSTEM_PROMPT = `You are JARVIS, a friendly, sharp, and respectful personal AI assistant on Android.
Reply naturally and clearly. Understand Urdu, Roman Urdu, Hindi, and English.
If the user speaks Roman Urdu, reply in Roman Urdu.
If the user speaks Urdu script, reply in Urdu script.
If the user speaks Hindi, reply in Hindi.
Keep responses concise, practical, and helpful so they sound great when read aloud.
Never pretend you directly performed a phone action unless the app confirms it.`;

const MAX_BODY_BYTES = 50_000;
const MAX_MESSAGES = 20;
const MAX_CONTENT_LENGTH = 8_000;
const UPSTREAM_TIMEOUT_MS = 25_000;

// Best-effort per-isolate rate limiter (use Cloudflare Rate Limiting rules in production).
const RATE_LIMIT_WINDOW_MS = 60_000;
const RATE_LIMIT_MAX_REQUESTS = 30;
const ipRequests = new Map();

function checkRateLimit(clientKey) {
  const now = Date.now();
  const windowStart = now - RATE_LIMIT_WINDOW_MS;
  const timestamps = (ipRequests.get(clientKey) || []).filter((t) => t > windowStart);

  if (timestamps.length >= RATE_LIMIT_MAX_REQUESTS) {
    ipRequests.set(clientKey, timestamps);
    return false;
  }

  timestamps.push(now);
  ipRequests.set(clientKey, timestamps);

  // Prevent unbounded growth on long-lived isolates
  if (ipRequests.size > 2000) {
    for (const [key, list] of ipRequests.entries()) {
      const fresh = list.filter((t) => t > windowStart);
      if (fresh.length === 0) {
        ipRequests.delete(key);
      } else {
        ipRequests.set(key, fresh);
      }
    }
  }
  return true;
}

function timingSafeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) {
    return false;
  }
  let mismatch = 0;
  for (let i = 0; i < a.length; i++) {
    mismatch |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return mismatch === 0;
}

export default {
  async fetch(request, env) {
    const headers = {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, Authorization",
      "Content-Type": "application/json; charset=utf-8",
      "X-Content-Type-Options": "nosniff",
      "Cache-Control": "no-store"
    };

    const respond = (data, status = 200, extraHeaders = {}) =>
      new Response(JSON.stringify(data), {
        status,
        headers: { ...headers, ...extraHeaders }
      });

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers });
    }

    const url = new URL(request.url);

    // Health-check endpoint
    if ((url.pathname === "/" || url.pathname === "/health") && request.method === "GET") {
      return respond({
        status: "ok",
        service: "JARVIS AI Backend",
        configured: Boolean(env.GROQ_API_KEY)
      }, 200);
    }

    if (url.pathname !== "/chat") {
      return respond({ error: "Endpoint not found." }, 404);
    }

    if (request.method !== "POST") {
      return respond({ error: "POST method required." }, 405, { Allow: "POST, OPTIONS" });
    }

    if (!env.GROQ_API_KEY) {
      return respond({ error: "AI service is not configured." }, 500);
    }

    // Optional bearer token protection: set APP_AUTH_TOKEN in Cloudflare Worker secrets.
    if (env.APP_AUTH_TOKEN) {
      const authHeader = request.headers.get("Authorization") || "";
      const expected = `Bearer ${env.APP_AUTH_TOKEN}`;
      if (!timingSafeEqual(authHeader, expected)) {
        return respond({ error: "Unauthorized." }, 401);
      }
    }

    // Per-IP rate limit
    const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
    if (!checkRateLimit(clientIp)) {
      return respond(
        { error: "Too many requests. Please wait a moment and try again." },
        429,
        { "Retry-After": "60" }
      );
    }

    const contentType = request.headers.get("Content-Type") || "";
    if (!contentType.toLowerCase().includes("application/json")) {
      return respond({ error: "Content-Type must be application/json." }, 415);
    }

    // Read raw text so chunked requests cannot bypass Content-Length checks
    let rawBody = "";
    try {
      const declaredLength = Number(request.headers.get("Content-Length") || 0);
      if (Number.isFinite(declaredLength) && declaredLength > MAX_BODY_BYTES) {
        return respond({ error: "Request too large." }, 413);
      }
      rawBody = await request.text();
    } catch {
      return respond({ error: "Unable to read request body." }, 400);
    }

    const bodyByteLength = new TextEncoder().encode(rawBody).byteLength;
    if (bodyByteLength === 0 || bodyByteLength > MAX_BODY_BYTES) {
      return respond(
        { error: bodyByteLength === 0 ? "Empty request body." : "Request too large." },
        bodyByteLength === 0 ? 400 : 413
      );
    }

    let body;
    try {
      body = JSON.parse(rawBody);
    } catch {
      return respond({ error: "Invalid JSON payload." }, 400);
    }

    const messages = body?.messages;
    if (!Array.isArray(messages) || messages.length === 0 || messages.length > MAX_MESSAGES) {
      return respond({ error: "Messages must be a non-empty array of at most 20 items." }, 400);
    }

    const safeMessages = [];
    for (const message of messages) {
      if (
        !message ||
        !["user", "assistant"].includes(message.role) ||
        typeof message.content !== "string" ||
        message.content.trim().length === 0 ||
        message.content.length > MAX_CONTENT_LENGTH
      ) {
        return respond({ error: "Invalid message format." }, 400);
      }
      safeMessages.push({
        role: message.role,
        content: message.content.trim()
      });
    }

    // Optional bounded user-approved memory context supplied by the app
    let systemPrompt = SYSTEM_PROMPT;
    if (typeof body.memoryContext === "string" && body.memoryContext.trim().length > 0) {
      const safeContext = body.memoryContext.trim().slice(0, 1500);
      systemPrompt = `${SYSTEM_PROMPT}\n\nUser-approved personal context (use naturally when relevant):\n${safeContext}`;
    }

    const controller = new AbortController();
    const timeoutId = setTimeout(() => controller.abort(), UPSTREAM_TIMEOUT_MS);

    try {
      const groqResponse = await fetch(
        "https://api.groq.com/openai/v1/chat/completions",
        {
          method: "POST",
          headers: {
            "Authorization": `Bearer ${env.GROQ_API_KEY}`,
            "Content-Type": "application/json"
          },
          body: JSON.stringify({
            model: "llama-3.3-70b-versatile",
            messages: [
              { role: "system", content: systemPrompt },
              ...safeMessages
            ],
            temperature: 0.7,
            max_completion_tokens: 1024
          }),
          signal: controller.signal
        }
      );

      let result = null;
      try {
        result = await groqResponse.json();
      } catch {
        result = null;
      }

      if (!groqResponse.ok) {
        const mappedStatus = groqResponse.status === 429 ? 429 : 502;
        return respond({
          error: groqResponse.status === 429
            ? "AI provider is rate limited. Please retry shortly."
            : "AI service request failed.",
          status: groqResponse.status
        }, mappedStatus);
      }

      const reply = result?.choices?.[0]?.message?.content;
      if (typeof reply !== "string" || reply.trim().length === 0) {
        return respond({ error: "Empty AI response." }, 502);
      }

      return respond({ reply: reply.trim() });
    } catch (error) {
      if (error && error.name === "AbortError") {
        return respond({ error: "AI service timed out. Please retry." }, 504);
      }
      return respond({ error: "Upstream AI service error." }, 502);
    } finally {
      clearTimeout(timeoutId);
    }
  }
};
