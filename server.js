// FloatLauncher Robi backend
// Requires Node.js 18+; OPENAI_API_KEY must be set on the server environment.
const http = require("node:http");

const PORT = Number(process.env.PORT || 3000);
const API_KEY = process.env.OPENAI_API_KEY;
const MODEL = process.env.OPENAI_MODEL || "gpt-6.3-astra";

function send(res, status, data) {
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store",
    "X-Content-Type-Options": "nosniff"
  });
  res.end(JSON.stringify(data));
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    let body = "";
    req.on("data", chunk => {
      body += chunk;
      if (body.length > 20000) {
        reject(new Error("Pesan terlalu panjang."));
        req.destroy();
      }
    });
    req.on("end", () => {
      try { resolve(JSON.parse(body || "{}")); }
      catch { reject(new Error("Format JSON tidak valid.")); }
    });
    req.on("error", reject);
  });
}

function extractText(data) {
  if (typeof data.output_text === "string" && data.output_text.trim()) {
    return data.output_text.trim();
  }
  const parts = [];
  for (const item of (data.output || [])) {
    for (const content of (item.content || [])) {
      if (content.type === "output_text" && content.text) parts.push(content.text);
    }
  }
  return parts.join("\n").trim();
}

const server = http.createServer(async (req, res) => {
  if (req.method === "GET" && req.url === "/health") {
    return send(res, 200, { ok: true, service: "FloatLauncher Robi backend" });
  }
  if (req.method !== "POST" || req.url !== "/chat") {
    return send(res, 404, { error: "Endpoint tidak ditemukan." });
  }
  if (!API_KEY) {
    return send(res, 503, { error: "OPENAI_API_KEY belum diatur pada server." });
  }

  try {
    const body = await readBody(req);
    const message = String(body.message || "").trim();
    if (!message) return send(res, 400, { error: "Pesan tidak boleh kosong." });
    if (message.length > 4000) return send(res, 413, { error: "Pesan terlalu panjang." });

    const upstream = await fetch("https://api.openai.com/v1/responses", {
      method: "POST",
      headers: {
        "Authorization": `Bearer ${API_KEY}`,
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        model: MODEL,
        instructions: "Kamu adalah Robi, asisten ramah di aplikasi FloatLauncher. Jawab dalam bahasa yang digunakan pengguna, utamakan bahasa Indonesia, jelas, aman, dan sesuai usia.",
        input: message
      })
    });

    const data = await upstream.json().catch(() => ({}));
    if (!upstream.ok) {
      console.error("OpenAI API error:", upstream.status, data.error?.message || "unknown");
      return send(res, 502, { error: "Layanan AI sedang bermasalah. Coba lagi nanti." });
    }

    const reply = extractText(data);
    if (!reply) return send(res, 502, { error: "AI belum mengirim jawaban teks." });
    return send(res, 200, { reply });
  } catch (error) {
    console.error("Backend error:", error.message);
    return send(res, 400, { error: error.message || "Permintaan gagal." });
  }
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`FloatLauncher Robi backend listening on port ${PORT}`);
});
