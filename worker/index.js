const SYSTEM_PROMPT = `You are JARVIS, a friendly, sharp, and respectful personal AI assistant on Android.
Reply naturally and clearly. Understand Urdu, Roman Urdu, Hindi, and English.
If the user speaks Roman Urdu, reply in Roman Urdu.
If the user speaks Urdu script, reply in Urdu script.
If the user speaks Hindi, reply in Hindi.
Keep responses concise, practical, and helpful so they sound great when read aloud.
Never pretend you directly performed a phone action unless the app confirms it.
Read the whole conversation before answering. If the user has made a mistake or their plan has a problem, say so politely and give the correction.
Messages may be voice dictation with wrong words: work out the intended meaning, and ask one short question if it stays unclear.
If you are not sure of a fact, say so instead of guessing.`;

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

    // Health-check endpoint (reports boolean readiness only, never exposes secrets)
    if ((url.pathname === "/" || url.pathname === "/health") && request.method === "GET") {
      const chatProvider = env.GROQ_API_KEY ? "groq" : (env.GEMINI_API_KEY ? "gemini" : "none");
      const hasElevenKey = typeof env.ELEVENLABS_API_KEY === "string" && env.ELEVENLABS_API_KEY.trim().length > 0;
      const trimmedVoiceId = typeof env.ELEVENLABS_VOICE_ID === "string" ? env.ELEVENLABS_VOICE_ID.trim() : "";
      const hasValidVoiceId = SAFE_VOICE_ID_PATTERN.test(trimmedVoiceId);
      return respond({
        status: "ok",
        service: "JARVIS AI Backend",
        configured: chatProvider !== "none",
        provider: chatProvider,
        ttsConfigured: (hasElevenKey && hasValidVoiceId) || azureConfig(env) !== null
      }, 200);
    }

    // Dynamic ElevenLabs Text-to-Speech endpoint (API key stays strictly inside Cloudflare Worker)
    if (url.pathname === "/tts") {
      return handleTtsRequest(request, env, headers, respond);
    }

    if (url.pathname !== "/chat") {
      return respond({ error: "Endpoint not found." }, 404);
    }

    if (request.method !== "POST") {
      return respond({ error: "POST method required." }, 405, { Allow: "POST, OPTIONS" });
    }

    if (!env.GROQ_API_KEY && !env.GEMINI_API_KEY) {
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

    const hasGroq = Boolean(env.GROQ_API_KEY);
    const hasGemini = Boolean(env.GEMINI_API_KEY);
    const fallbackTimeoutMs = hasGroq && hasGemini ? 14_000 : UPSTREAM_TIMEOUT_MS;

    // Primary: Groq Llama when GROQ_API_KEY is configured.
    // Fallback: Gemini REST API if GROQ_API_KEY is absent, or if Groq fails while GEMINI_API_KEY is configured.
    if (hasGroq) {
      const groqResult = await callGroqChat(env, systemPrompt, safeMessages, fallbackTimeoutMs);
      if (groqResult.ok) {
        return respond({ reply: groqResult.reply });
      }
      if (!hasGemini) {
        return respond(groqResult.errorBody, groqResult.status);
      }
    }

    const geminiResult = await callGeminiChat(env, systemPrompt, safeMessages, fallbackTimeoutMs);
    if (geminiResult.ok) {
      return respond({ reply: geminiResult.reply });
    }
    return respond(geminiResult.errorBody, geminiResult.status);
  }
};

async function callGroqChat(env, systemPrompt, safeMessages, timeoutMs) {
  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), timeoutMs);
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
      return {
        ok: false,
        status: mappedStatus,
        errorBody: {
          error: groqResponse.status === 429
            ? "AI provider is rate limited. Please retry shortly."
            : "AI service request failed.",
          status: groqResponse.status
        }
      };
    }

    const reply = result?.choices?.[0]?.message?.content;
    if (typeof reply !== "string" || reply.trim().length === 0) {
      return {
        ok: false,
        status: 502,
        errorBody: { error: "Empty AI response." }
      };
    }

    return { ok: true, reply: reply.trim() };
  } catch (error) {
    if (error && error.name === "AbortError") {
      return {
        ok: false,
        status: 504,
        errorBody: { error: "AI service timed out. Please retry." }
      };
    }
    return {
      ok: false,
      status: 502,
      errorBody: { error: "Upstream AI service error." }
    };
  } finally {
    clearTimeout(timeoutId);
  }
}

let cachedGeminiModel = null;

function normalizeGeminiContents(safeMessages) {
  const normalized = [];
  for (const m of safeMessages) {
    const role = m.role === "assistant" ? "model" : "user";
    if (normalized.length === 0 && role === "model") {
      continue;
    }
    const last = normalized[normalized.length - 1];
    if (last && last.role === role) {
      last.parts[0].text += `\n\n${m.content}`;
    } else {
      normalized.push({ role, parts: [{ text: m.content }] });
    }
  }
  while (normalized.length > 0 && normalized[normalized.length - 1].role === "model") {
    normalized.pop();
  }
  return normalized;
}

async function discoverFallbackGeminiModel(apiKey, excludedModels, timeoutMs) {
  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), Math.min(timeoutMs, 8_000));
  try {
    const res = await fetch("https://generativelanguage.googleapis.com/v1beta/models?pageSize=100", {
      method: "GET",
      headers: { "x-goog-api-key": apiKey },
      signal: controller.signal
    });
    if (!res.ok) return null;
    const data = await res.json();
    const models = Array.isArray(data?.models) ? data.models : [];
    const candidates = models
      .filter((m) =>
        typeof m?.name === "string" &&
        Array.isArray(m?.supportedGenerationMethods) &&
        m.supportedGenerationMethods.includes("generateContent")
      )
      .map((m) => m.name.replace(/^models\//, ""))
      .filter((name) =>
        /^[a-zA-Z0-9._-]{3,64}$/.test(name) &&
        name.toLowerCase().includes("gemini") &&
        name.toLowerCase().includes("flash") &&
        !name.toLowerCase().includes("image") &&
        !name.toLowerCase().includes("audio") &&
        !name.toLowerCase().includes("tts") &&
        !name.toLowerCase().includes("live") &&
        !excludedModels.has(name)
      );

    if (candidates.length === 0) return null;

    // Prefer stable newer flash models over lite/preview variants.
    const score = (name) => {
      const lower = name.toLowerCase();
      const verMatch = lower.match(/gemini-(\d+)(?:\.(\d+))?/);
      const major = verMatch ? Number(verMatch[1]) : 0;
      const minor = verMatch && verMatch[2] ? Number(verMatch[2]) : 0;
      let s = major * 1000 + minor * 100;
      if (lower.includes("lite")) s -= 15;
      if (lower.includes("preview") || lower.includes("exp")) s -= 25;
      if (lower.endsWith("-latest")) s -= 5;
      return s;
    };

    candidates.sort((a, b) => score(b) - score(a));
    return candidates[0];
  } catch {
    return null;
  } finally {
    clearTimeout(timeoutId);
  }
}

async function invokeGeminiGenerateContent(apiKey, modelName, systemPrompt, geminiContents, timeoutMs) {
  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const geminiResponse = await fetch(
      `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(modelName)}:generateContent`,
      {
        method: "POST",
        headers: {
          "x-goog-api-key": apiKey,
          "Content-Type": "application/json"
        },
        body: JSON.stringify({
          systemInstruction: {
            parts: [{ text: systemPrompt }]
          },
          contents: geminiContents,
          generationConfig: {
            temperature: 0.7,
            maxOutputTokens: 1024
          }
        }),
        signal: controller.signal
      }
    );

    let result = null;
    try {
      result = await geminiResponse.json();
    } catch {
      result = null;
    }

    if (!geminiResponse.ok) {
      const mappedStatus = geminiResponse.status === 429 ? 429 : 502;
      let message = "AI service request failed.";
      if (geminiResponse.status === 429) {
        message = "AI provider is rate limited. Please retry shortly.";
      } else if (geminiResponse.status === 404) {
        message = "Configured Gemini model was not found. Update GEMINI_MODEL in Cloudflare Worker.";
      } else if (geminiResponse.status === 401 || geminiResponse.status === 403) {
        message = "Gemini API key was rejected or lacks permission.";
      }
      return {
        ok: false,
        status: mappedStatus,
        upstreamStatus: geminiResponse.status,
        errorBody: {
          error: message,
          status: geminiResponse.status
        }
      };
    }

    const parts = result?.candidates?.[0]?.content?.parts;
    const reply = Array.isArray(parts)
      ? parts.map((p) => (typeof p?.text === "string" ? p.text : "")).join("").trim()
      : "";
    if (!reply) {
      return {
        ok: false,
        status: 502,
        errorBody: { error: "Empty AI response." }
      };
    }

    return { ok: true, reply };
  } catch (error) {
    if (error && error.name === "AbortError") {
      return {
        ok: false,
        status: 504,
        errorBody: { error: "AI service timed out. Please retry." }
      };
    }
    return {
      ok: false,
      status: 502,
      errorBody: { error: "Upstream AI service error." }
    };
  } finally {
    clearTimeout(timeoutId);
  }
}

async function callGeminiChat(env, systemPrompt, safeMessages, timeoutMs) {
  const geminiContents = normalizeGeminiContents(safeMessages);
  if (geminiContents.length === 0) {
    return {
      ok: false,
      status: 400,
      errorBody: { error: "At least one user message is required." }
    };
  }

  const configuredModel = typeof env.GEMINI_MODEL === "string" && /^[a-zA-Z0-9._-]{3,64}$/.test(env.GEMINI_MODEL.trim())
    ? env.GEMINI_MODEL.trim()
    : null;
  const primaryModel = cachedGeminiModel || configuredModel || "gemini-2.5-flash";

  const startedAt = Date.now();
  const triedModels = new Set([primaryModel]);
  const firstAttempt = await invokeGeminiGenerateContent(
    env.GEMINI_API_KEY,
    primaryModel,
    systemPrompt,
    geminiContents,
    timeoutMs
  );
  if (firstAttempt.ok || firstAttempt.upstreamStatus !== 404) {
    return firstAttempt;
  }

  // If the configured or default model returned 404 (e.g. retired model), discover an active Flash model once.
  const remainingMs = Math.max(4_000, timeoutMs - (Date.now() - startedAt));
  if (remainingMs <= 4_500) {
    return firstAttempt;
  }

  if (cachedGeminiModel === primaryModel) {
    cachedGeminiModel = null;
  }
  const discovered = await discoverFallbackGeminiModel(env.GEMINI_API_KEY, triedModels, remainingMs);
  if (!discovered) {
    return firstAttempt;
  }

  const finalTimeoutMs = Math.max(4_000, timeoutMs - (Date.now() - startedAt));
  const retryResult = await invokeGeminiGenerateContent(
    env.GEMINI_API_KEY,
    discovered,
    systemPrompt,
    geminiContents,
    finalTimeoutMs
  );
  if (retryResult.ok) {
    cachedGeminiModel = discovered;
  }
  return retryResult;
}

const MAX_TTS_BODY_BYTES = 8_000;
const MAX_TTS_TEXT_LENGTH = 1_200;
const TTS_TIMEOUT_MS = 20_000;
const SAFE_VOICE_ID_PATTERN = /^[a-zA-Z0-9_-]{8,64}$/;
const ALLOWED_LANG_CODES = new Set(["en", "ur", "hi"]);

// Optional Azure Speech fallback (free F0 tier). Active only when both
// AZURE_SPEECH_KEY and AZURE_SPEECH_REGION are set on the Worker.
function azureConfig(env) {
  const key = typeof env.AZURE_SPEECH_KEY === "string" ? env.AZURE_SPEECH_KEY.trim() : "";
  const region = typeof env.AZURE_SPEECH_REGION === "string" ? env.AZURE_SPEECH_REGION.trim().toLowerCase() : "";
  return key && /^[a-z0-9]{3,32}$/.test(region) ? { key, region } : null;
}

// The voice follows the script of the reply; Latin text (English, Roman Urdu) uses an Indian English voice.
function azureVoiceFor(text) {
  if (/[\u0900-\u097F]/.test(text)) return { lang: "hi-IN", name: "hi-IN-MadhurNeural" };
  if (/[\u0600-\u06FF]/.test(text)) return { lang: "ur-PK", name: "ur-PK-AsadNeural" };
  return { lang: "en-IN", name: "en-IN-PrabhatNeural" };
}

function escapeXml(text) {
  return text
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F]/g, " ")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;");
}

function audioResponse(audioBuffer, headers, source) {
  return new Response(audioBuffer, {
    status: 200,
    headers: {
      "Access-Control-Allow-Origin": headers["Access-Control-Allow-Origin"],
      "Access-Control-Allow-Methods": headers["Access-Control-Allow-Methods"],
      "Access-Control-Allow-Headers": headers["Access-Control-Allow-Headers"],
      "Access-Control-Expose-Headers": "X-Voice-Source",
      "Content-Type": "audio/mpeg",
      "X-Content-Type-Options": "nosniff",
      "Cache-Control": "no-store",
      "X-Voice-Source": source
    }
  });
}

async function synthesizeAzure(azure, text, headers, respond) {
  const voice = azureVoiceFor(text);
  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), TTS_TIMEOUT_MS);
  try {
    const res = await fetch(`https://${azure.region}.tts.speech.microsoft.com/cognitiveservices/v1`, {
      method: "POST",
      headers: {
        "Ocp-Apim-Subscription-Key": azure.key,
        "Content-Type": "application/ssml+xml",
        "X-Microsoft-OutputFormat": "audio-24khz-96kbitrate-mono-mp3",
        "User-Agent": "jarvis-ai-backend"
      },
      body: `<speak version="1.0" xml:lang="${voice.lang}"><voice name="${voice.name}">${escapeXml(text)}</voice></speak>`,
      signal: controller.signal
    });
    if (!res.ok) {
      return respond(
        { error: "Azure voice synthesis request failed.", status: res.status },
        res.status === 429 ? 429 : 502
      );
    }
    const audioBuffer = await res.arrayBuffer();
    if (!audioBuffer || audioBuffer.byteLength === 0) {
      return respond({ error: "Empty audio stream from voice provider." }, 502);
    }
    return audioResponse(audioBuffer, headers, "azure-speech");
  } catch (error) {
    if (error && error.name === "AbortError") {
      return respond({ error: "Voice synthesis timed out." }, 504);
    }
    return respond({ error: "Upstream voice synthesis error." }, 502);
  } finally {
    clearTimeout(timeoutId);
  }
}

async function handleTtsRequest(request, env, headers, respond) {
  if (request.method !== "POST") {
    return respond({ error: "POST method required." }, 405, { Allow: "POST, OPTIONS" });
  }

  // Optional bearer token protection (checked before config/rate-limit status)
  if (env.APP_AUTH_TOKEN) {
    const authHeader = request.headers.get("Authorization") || "";
    const expected = `Bearer ${env.APP_AUTH_TOKEN}`;
    if (!timingSafeEqual(authHeader, expected)) {
      return respond({ error: "Unauthorized." }, 401);
    }
  }

  const elevenLabsKey = typeof env.ELEVENLABS_API_KEY === "string" ? env.ELEVENLABS_API_KEY.trim() : "";
  const voiceId = typeof env.ELEVENLABS_VOICE_ID === "string" ? env.ELEVENLABS_VOICE_ID.trim() : "";
  const azure = azureConfig(env);
  const elevenReady = Boolean(elevenLabsKey) && SAFE_VOICE_ID_PATTERN.test(voiceId);
  if (!azure && (!elevenLabsKey || !voiceId)) {
    return respond(
      { error: "Dynamic ElevenLabs TTS is not configured on the Worker.", configured: false },
      503
    );
  }

  if (!azure && !SAFE_VOICE_ID_PATTERN.test(voiceId)) {
    return respond({ error: "Invalid voice configuration on the Worker." }, 500);
  }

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

  let rawBody = "";
  try {
    const declaredLength = Number(request.headers.get("Content-Length") || 0);
    if (Number.isFinite(declaredLength) && declaredLength > MAX_TTS_BODY_BYTES) {
      return respond({ error: "Request too large." }, 413);
    }
    rawBody = await request.text();
  } catch {
    return respond({ error: "Unable to read request body." }, 400);
  }

  const bodyByteLength = new TextEncoder().encode(rawBody).byteLength;
  if (bodyByteLength === 0 || bodyByteLength > MAX_TTS_BODY_BYTES) {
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

  const rawText = body?.text;
  if (typeof rawText !== "string" || rawText.trim().length === 0) {
    return respond({ error: "A non-empty text string is required." }, 400);
  }
  const cleanText = rawText.trim().slice(0, MAX_TTS_TEXT_LENGTH);

  const rawLang = typeof body?.languageCode === "string"
    ? body.languageCode.trim().slice(0, 2).toLowerCase()
    : "";
  const safeModelId = typeof env.ELEVENLABS_MODEL_ID === "string" && env.ELEVENLABS_MODEL_ID.trim()
    ? env.ELEVENLABS_MODEL_ID.trim()
    : "eleven_multilingual_v2";

  const upstreamPayload = {
    text: cleanText,
    model_id: safeModelId,
    voice_settings: {
      stability: 0.5,
      similarity_boost: 0.75
    }
  };
  // eleven_multilingual_v2 auto-detects English/Urdu/Roman Urdu/Hindi and may reject explicit language_code (e.g., "ur").
  // Only forward language_code for models that explicitly support it (such as v2_5 models).
  if (safeModelId.includes("v2_5") && ALLOWED_LANG_CODES.has(rawLang)) {
    upstreamPayload.language_code = rawLang;
  }

  if (!elevenReady) {
    return synthesizeAzure(azure, cleanText, headers, respond);
  }

  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), TTS_TIMEOUT_MS);

  try {
    const elevenUrl = `https://api.elevenlabs.io/v1/text-to-speech/${encodeURIComponent(voiceId)}?output_format=mp3_44100_128`;
    const ttsResponse = await fetch(elevenUrl, {
      method: "POST",
      headers: {
        "xi-api-key": elevenLabsKey,
        "Content-Type": "application/json",
        "Accept": "audio/mpeg"
      },
      body: JSON.stringify(upstreamPayload),
      signal: controller.signal
    });

    if (!ttsResponse.ok) {
      if (azure) {
        return await synthesizeAzure(azure, cleanText, headers, respond);
      }
      let message = "Voice synthesis request failed.";
      if (ttsResponse.status === 401 || ttsResponse.status === 403) {
        message = "ElevenLabs API key was rejected or lacks text-to-speech permission.";
      } else if (ttsResponse.status === 404) {
        message = "Configured ElevenLabs voice ID was not found.";
      } else if (ttsResponse.status === 422) {
        message = "ElevenLabs rejected the TTS request parameters.";
      } else if (ttsResponse.status === 429) {
        message = "ElevenLabs rate limit reached. Please retry shortly.";
      }
      const status = ttsResponse.status === 429 ? 429 : 502;
      return respond(
        {
          error: message,
          status: ttsResponse.status
        },
        status
      );
    }

    const upstreamContentType = (ttsResponse.headers.get("Content-Type") || "").toLowerCase();
    if (upstreamContentType && !upstreamContentType.includes("audio/") && !upstreamContentType.includes("octet-stream")) {
      return respond({ error: "Unexpected response format from voice provider." }, 502);
    }

    const audioBuffer = await ttsResponse.arrayBuffer();
    if (!audioBuffer || audioBuffer.byteLength === 0) {
      return respond({ error: "Empty audio stream from voice provider." }, 502);
    }

    return audioResponse(audioBuffer, headers, "elevenlabs-dynamic");
  } catch (error) {
    if (error && error.name === "AbortError") {
      return respond({ error: "Voice synthesis timed out." }, 504);
    }
    return respond({ error: "Upstream voice synthesis error." }, 502);
  } finally {
    clearTimeout(timeoutId);
  }
}
