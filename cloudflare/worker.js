// AV Aviation Generator - Cloudflare Worker
// Bindings required:
// D1: DB
// R2: MEDIA
// Secrets: GENERATOR_ADMIN_KEY, GENERATOR_ACCESS_KEY, GITHUB_TOKEN
// Variables: GITHUB_OWNER, GITHUB_REPO, GITHUB_BRANCH

const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
  "x-content-type-options": "nosniff"
};

const CORS_HEADERS = {
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET,POST,PUT,PATCH,DELETE,OPTIONS",
  "access-control-allow-headers": "content-type,authorization,x-generator-key,x-generator-admin-key",
  "access-control-max-age": "86400"
};

function reply(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...JSON_HEADERS, ...CORS_HEADERS }
  });
}

function errorReply(message, status = 400) {
  return reply({ success: false, error: message, message }, status);
}

function safeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || !a || !b) return false;
  let diff = a.length ^ b.length;
  const length = Math.max(a.length, b.length);
  for (let i = 0; i < length; i++) {
    diff |= (a.charCodeAt(i) || 0) ^ (b.charCodeAt(i) || 0);
  }
  return diff === 0;
}

function b64(bytes) {
  let value = "";
  for (let i = 0; i < bytes.length; i += 32768) {
    value += String.fromCharCode(...bytes.subarray(i, i + 32768));
  }
  return btoa(value);
}

function base64url(bytes) {
  return b64(bytes).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

function fromBase64url(value) {
  const normalized = value.replace(/-/g, "+").replace(/_/g, "/");
  return Uint8Array.from(atob(normalized), c => c.charCodeAt(0));
}

async function sha256(value) {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return base64url(new Uint8Array(digest));
}

async function createPasswordHash(password) {
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const iterations = 100000;
  const key = await crypto.subtle.importKey(
    "raw", new TextEncoder().encode(password), "PBKDF2", false, ["deriveBits"]
  );
  const bits = await crypto.subtle.deriveBits(
    { name: "PBKDF2", salt, iterations, hash: "SHA-256" }, key, 256
  );
  return `pbkdf2$${iterations}$${base64url(salt)}$${base64url(new Uint8Array(bits))}`;
}

async function verifyPassword(password, stored) {
  try {
    const parts = String(stored).split("$");
    if (parts.length !== 4 || parts[0] !== "pbkdf2") return false;
    const iterations = Number(parts[1]);
    if (!Number.isInteger(iterations) || iterations < 1 || iterations > 100000) return false;
    const salt = fromBase64url(parts[2]);
    const expected = fromBase64url(parts[3]);
    const key = await crypto.subtle.importKey(
      "raw", new TextEncoder().encode(password), "PBKDF2", false, ["deriveBits"]
    );
    const bits = await crypto.subtle.deriveBits(
      { name: "PBKDF2", salt, iterations, hash: "SHA-256" },
      key, expected.length * 8
    );
    return safeEqual(base64url(new Uint8Array(bits)), parts[3]);
  } catch {
    return false;
  }
}

async function readJson(request, maxBytes = 1024 * 1024) {
  const length = Number(request.headers.get("Content-Length") || 0);
  if (length > maxBytes) throw new Error("Request too large");
  return request.json();
}

async function checkAdmin(request, env) {
  if (!env.GENERATOR_ADMIN_KEY) {
    return errorReply("Generator admin key is not configured on the server.", 503);
  }
  if (!safeEqual(request.headers.get("X-Generator-Admin-Key") || "", env.GENERATOR_ADMIN_KEY)) {
    return errorReply("Admin authentication failed.", 401);
  }
  return null;
}

function cleanDashboardSection(value, label) {
  if (value === undefined || value === null || value === "") return {};
  if (typeof value !== "object" || Array.isArray(value)) {
    throw new Error(`${label} must be a JSON object.`);
  }

  function cleanValue(item, depth = 0) {
    if (depth > 5) throw new Error(`${label} contains too many nested levels.`);
    if (item === null || typeof item === "boolean") return item;
    if (typeof item === "string") {
      if (item.length > 2000) throw new Error(`${label} contains a value that is too long.`);
      return item;
    }
    if (typeof item === "number") {
      if (!Number.isFinite(item)) throw new Error(`${label} contains an invalid number.`);
      return item;
    }
    if (Array.isArray(item)) {
      if (item.length > 100) throw new Error(`${label} contains too many items.`);
      return item.map(v => cleanValue(v, depth + 1));
    }
    if (typeof item === "object") {
      const entries = Object.entries(item);
      if (entries.length > 100) throw new Error(`${label} contains too many fields.`);
      const result = {};
      for (const [key, child] of entries) {
        if (!/^[a-zA-Z0-9_-]{1,80}$/.test(key)) {
          throw new Error(`${label} contains an invalid field name.`);
        }
        result[key] = cleanValue(child, depth + 1);
      }
      return result;
    }
    throw new Error(`${label} contains an unsupported value.`);
  }

  const cleaned = cleanValue(value);
  if (JSON.stringify(cleaned).length > 20000) throw new Error(`${label} data is too large.`);
  return cleaned;
}

function readBuildConfig(raw, appName) {
  let supplied = {};
  if (raw) {
    try { supplied = JSON.parse(raw); }
    catch { throw new Error("config_json is not valid JSON."); }
  }
  if (!supplied || typeof supplied !== "object" || Array.isArray(supplied)) {
    throw new Error("Build configuration must be a JSON object.");
  }

  const texts = supplied.texts ?? {};
  if (!texts || typeof texts !== "object" || Array.isArray(texts)) {
    throw new Error("Text settings must be an object.");
  }
  const cleanTexts = {};
  for (const [id, value] of Object.entries(texts)) {
    if (!/^[a-z0-9_]{1,64}$/.test(id)) throw new Error(`Invalid text setting ID: ${id}`);
    if (!value || typeof value !== "object" || Array.isArray(value)) {
      throw new Error(`Invalid text setting: ${id}`);
    }
    const en = String(value.en ?? "");
    const ar = String(value.ar ?? "");
    if (en.length > 2000 || ar.length > 2000) throw new Error(`Text setting is too long: ${id}`);
    cleanTexts[id] = { en, ar };
  }

  const logos = supplied.logos ?? {};
  if (!logos || typeof logos !== "object" || Array.isArray(logos)) {
    throw new Error("Logo settings must be an object.");
  }
  const allowedLogos = ["absher", "nafath", "saudi_emblem"];
  const cleanLogos = {};
  for (const key of allowedLogos) {
    const filename = logos[key];
    if (filename === undefined || filename === null || filename === "") continue;
    if (typeof filename !== "string" || !/^[a-zA-Z0-9_-]+\.(png|jpg|jpeg|webp)$/i.test(filename)) {
      throw new Error(`Unsupported logo filename: ${key}`);
    }
    cleanLogos[key] = filename;
  }

  const dashboard = supplied.dashboard ?? {};
  if (!dashboard || typeof dashboard !== "object" || Array.isArray(dashboard)) {
    throw new Error("Dashboard configuration must be an object.");
  }
  const profile = dashboard.profile ?? {};
  if (!profile || typeof profile !== "object" || Array.isArray(profile)) {
    throw new Error("Profile configuration must be an object.");
  }
  const profileName = String(profile.name ?? "").trim();
  const profileId = String(profile.id ?? "").trim();
  const profilePhoto = String(profile.photo ?? "").trim();
  if (profileName.length > 100 || profileId.length > 100) throw new Error("Profile name or ID is too long.");
  if (profilePhoto && !/^[a-zA-Z0-9_-]+\.(png|jpg|jpeg|webp)$/i.test(profilePhoto)) {
    throw new Error("Invalid profile photo filename.");
  }

  const documents = dashboard.documents ?? [];
  if (!Array.isArray(documents) || documents.length > 10) {
    throw new Error("Maximum 10 digital documents are allowed.");
  }
  const cleanDocuments = [];
  const documentNames = new Set();
  for (const document of documents) {
    if (!document || typeof document !== "object" || Array.isArray(document)) {
      throw new Error("Invalid digital document.");
    }
    const name = String(document.name ?? "").trim();
    const file = String(document.file ?? "").trim();
    const type = String(document.type ?? "").toLowerCase().trim();
    if (!name || name.length > 120) throw new Error("Invalid digital document name.");
    if (!/^[a-zA-Z0-9_-]+\.(png|jpg|jpeg|webp|pdf)$/i.test(file)) {
      throw new Error(`Invalid digital document filename: ${file}`);
    }
    if (!["image", "pdf"].includes(type)) throw new Error(`Invalid digital document type: ${type}`);
    if (type === "pdf" && !/\.pdf$/i.test(file)) throw new Error("PDF document must have a PDF filename.");
    if (type === "image" && !/\.(png|jpg|jpeg|webp)$/i.test(file)) {
      throw new Error("Image document must have an image filename.");
    }
    if (documentNames.has(file)) throw new Error(`Duplicate digital document filename: ${file}`);
    documentNames.add(file);
    cleanDocuments.push({ name, file, type });
  }

  return {
    app_name: appName,
    template: "av_aviation",
    logo_locked: false,
    icon_locked: false,
    texts: cleanTexts,
    logos: cleanLogos,
    dashboard: {
      profile: { name: profileName, id: profileId, photo: profilePhoto },
      documents: cleanDocuments,
      passport: cleanDashboardSection(dashboard.passport, "Passport details"),
      resident_id: cleanDashboardSection(dashboard.resident_id, "Resident ID details"),
      personal_details: cleanDashboardSection(dashboard.personal_details, "Personal details"),
      sponsor_details: cleanDashboardSection(dashboard.sponsor_details, "Sponsor details"),
      health_insurance: cleanDashboardSection(dashboard.health_insurance, "Health insurance"),
      hajj_details: cleanDashboardSection(dashboard.hajj_details, "Hajj details")
    },
    generated_at: new Date().toISOString()
  };
}

async function gh(env, path, options = {}) {
  const response = await fetch(`https://api.github.com${path}`, {
    ...options,
    headers: {
      Accept: "application/vnd.github+json",
      Authorization: `Bearer ${env.GITHUB_TOKEN}`,
      "X-GitHub-Api-Version": "2022-11-28",
      "User-Agent": "AV-Aviation-APK-Generator",
      ...(options.headers || {})
    }
  });
  const body = await response.text();
  if (!response.ok) throw new Error(`GitHub API ${response.status}: ${body.slice(0, 300)}`);
  return body ? JSON.parse(body) : {};
}

async function putFile(env, branch, path, content, message) {
  const base = `/repos/${env.GITHUB_OWNER}/${env.GITHUB_REPO}/contents/` +
    path.split("/").map(encodeURIComponent).join("/");
  let sha;
  try {
    const old = await gh(env, `${base}?ref=${encodeURIComponent(branch)}`);
    sha = old.sha;
  } catch (error) {
    if (!String(error.message).includes("GitHub API 404")) throw error;
  }
  const payload = { message, content, branch };
  if (sha) payload.sha = sha;
  await gh(env, base, {
    method: "PUT",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(payload)
  });
}

async function adminUsers(request, env, url) {
  if (!env.DB) return errorReply("D1 database binding DB is missing.", 503);
  const authError = await checkAdmin(request, env);
  if (authError) return authError;

  if (request.method === "GET") {
    const search = (url.searchParams.get("search") || "").trim().slice(0, 80);
    let result;
    if (search) {
      const pattern = `%${search.replace(/[%_]/g, "\\$&")}%`;
      result = await env.DB.prepare(
        `SELECT id, username, display_name, active, created_at, updated_at
         FROM app_users
         WHERE username LIKE ? ESCAPE '\\' OR display_name LIKE ? ESCAPE '\\'
         ORDER BY id DESC LIMIT 500`
      ).bind(pattern, pattern).all();
    } else {
      result = await env.DB.prepare(
        `SELECT id, username, display_name, active, created_at, updated_at
         FROM app_users ORDER BY id DESC LIMIT 500`
      ).all();
    }
    return reply({ success: true, users: result.results || [] });
  }

  if (request.method === "POST") {
    const body = await readJson(request, 8192);
    const username = String(body.username || "").trim().toLowerCase();
    const displayName = String(body.display_name || "").trim();
    const password = String(body.password || "");
    if (!/^[a-z0-9_.-]{3,50}$/.test(username)) {
      return errorReply("Username must be 3-50 characters: a-z, 0-9, dot, underscore or hyphen.", 400);
    }
    if (password.length < 8 || password.length > 256) return errorReply("Password must be 8-256 characters.", 400);
    if (displayName.length > 100) return errorReply("Display name is too long.", 400);
    const passwordHash = await createPasswordHash(password);
    const result = await env.DB.prepare(
      `INSERT INTO app_users (username, password_hash, display_name, active)
       VALUES (?, ?, ?, 1)`
    ).bind(username, passwordHash, displayName || null).run();
    return reply({ success: true, message: "User created.", user_id: result.meta.last_row_id }, 201);
  }

  if (request.method === "PATCH") {
    const body = await readJson(request, 8192);
    const id = Number(body.id);
    if (!Number.isInteger(id) || id < 1) return errorReply("Invalid user ID.", 400);
    const existing = await env.DB.prepare("SELECT id FROM app_users WHERE id = ?").bind(id).first();
    if (!existing) return errorReply("User not found.", 404);

    const updates = [];
    const values = [];
    if (typeof body.display_name === "string") {
      const value = body.display_name.trim();
      if (value.length > 100) return errorReply("Display name is too long.", 400);
      updates.push("display_name = ?");
      values.push(value || null);
    }
    if (body.active === 0 || body.active === 1) {
      updates.push("active = ?");
      values.push(body.active);
    }
    if (body.password !== undefined) {
      const password = String(body.password);
      if (password.length < 8 || password.length > 256) return errorReply("Password must be 8-256 characters.", 400);
      updates.push("password_hash = ?");
      values.push(await createPasswordHash(password));
      await env.DB.prepare("DELETE FROM user_sessions WHERE user_id = ?").bind(id).run();
    }
    if (!updates.length) return errorReply("Nothing to update.", 400);
    updates.push("updated_at = CURRENT_TIMESTAMP");
    values.push(id);
    await env.DB.prepare(`UPDATE app_users SET ${updates.join(", ")} WHERE id = ?`).bind(...values).run();
    if (body.active === 0) await env.DB.prepare("DELETE FROM user_sessions WHERE user_id = ?").bind(id).run();
    return reply({ success: true, message: "User updated." });
  }

  if (request.method === "DELETE") {
    const body = await readJson(request, 8192);
    const id = Number(body.id);
    if (!Number.isInteger(id) || id < 1) return errorReply("Invalid user ID.", 400);
    await env.DB.prepare("DELETE FROM user_sessions WHERE user_id = ?").bind(id).run();
    const result = await env.DB.prepare("DELETE FROM app_users WHERE id = ?").bind(id).run();
    if (!result.meta.changes) return errorReply("User not found.", 404);
    return reply({ success: true, message: "User deleted." });
  }

  return errorReply("Method not allowed.", 405);
}

const PUBLISHED_KEYS = ["design", "content", "menu"];

async function adminPublishedData(request, env, url) {
  if (!env.DB) return errorReply("D1 database binding DB is missing.", 503);
  const authError = await checkAdmin(request, env);
  if (authError) return authError;

  if (request.method === "GET") {
    const key = url.searchParams.get("key");
    if (key && !PUBLISHED_KEYS.includes(key)) return errorReply("Invalid published data key.", 400);
    if (key) {
      const row = await env.DB.prepare(
        "SELECT data_json, updated_at FROM app_published_data WHERE data_key = ?"
      ).bind(key).first();
      return reply({
        success: true, key,
        data: row ? JSON.parse(row.data_json) : null,
        updated_at: row?.updated_at || null
      });
    }
    const result = await env.DB.prepare("SELECT data_key, data_json, updated_at FROM app_published_data").all();
    const published = {};
    for (const row of result.results || []) {
      published[row.data_key] = { data: JSON.parse(row.data_json), updated_at: row.updated_at };
    }
    return reply({ success: true, published });
  }

  if (request.method === "PUT" || request.method === "POST") {
    const body = await readJson(request, 1024 * 1024);
    const key = String(body.key || "");
    if (!PUBLISHED_KEYS.includes(key)) return errorReply("Key must be design, content or menu.", 400);
    if (body.data === undefined || body.data === null || typeof body.data !== "object") {
      return errorReply("Published data must be a JSON object or array.", 400);
    }
    if (key === "design" && Array.isArray(body.data)) return errorReply("Design data must be a JSON object.", 400);
    if (key === "design") {
      const allowed = [
        "app_name", "font_family", "font_size", "primary_color",
        "secondary_color", "background_color", "surface_color",
        "text_color", "logo_asset", "icon_asset", "nav_order", "nav_visibility",
        "show_header_logo", "show_refresh_button", "show_logout_button",
        "login_logo_size", "login_title_size", "login_content_padding", "login_button_height"
      ];
      const clean = {};
      for (const field of allowed) if (body.data[field] !== undefined) clean[field] = body.data[field];
      body.data = clean;
    }
    const json = JSON.stringify(body.data);
    if (json.length > 900000) return errorReply("Published data is too large.", 413);
    await env.DB.prepare(
      `INSERT INTO app_published_data (data_key, data_json, updated_at)
       VALUES (?, ?, CURRENT_TIMESTAMP)
       ON CONFLICT(data_key) DO UPDATE SET
       data_json = excluded.data_json, updated_at = CURRENT_TIMESTAMP`
    ).bind(key, json).run();
    return reply({ success: true, message: `${key} published successfully.`, key });
  }

  return errorReply("Method not allowed.", 405);
}

// Admin-managed public app assets. Upload requires the Generator Admin Key.
async function adminMedia(request, env, path, url) {
  if (!env.MEDIA) return errorReply("R2 MEDIA bucket binding is missing.", 503);
  if (request.method === "POST" && path === "/api/admin/media") {
    const authError = await checkAdmin(request, env);
    if (authError) return authError;
    const form = await request.formData();
    const file = form.get("file");
    if (!(file instanceof File) || file.size < 1) return errorReply("A file is required.", 400);
    if (file.size > 3 * 1024 * 1024) return errorReply("Maximum file size is 3 MB.", 413);
    const allowed = { "image/png": "png", "image/jpeg": "jpg", "image/webp": "webp" };
    const extension = allowed[file.type];
    if (!extension) return errorReply("Only PNG, JPEG and WebP images are allowed.", 415);
    const key = `published/${crypto.randomUUID()}.${extension}`;
    await env.MEDIA.put(key, file.stream(), {
      httpMetadata: { contentType: file.type, cacheControl: "public, max-age=31536000, immutable" },
      customMetadata: { purpose: "published-app-asset" }
    });
    return reply({ success: true, message: "Image uploaded.", key, url: `${url.origin}/api/media/${key}` }, 201);
  }
  if (request.method === "GET" && path.startsWith("/api/media/")) {
    const key = path.slice("/api/media/".length);
    // Keep previously uploaded generator/ assets readable after migration.
    if (!/^(published|generator)\/[0-9a-f-]{36}\.(png|jpg|webp)$/i.test(key)) return errorReply("Invalid media key.", 400);
    const object = await env.MEDIA.get(key);
    if (!object) return errorReply("Media file not found.", 404);
    const headers = new Headers(CORS_HEADERS);
    object.writeHttpMetadata(headers);
    headers.set("etag", object.httpEtag);
    headers.set("cache-control", "public, max-age=31536000, immutable");
    headers.set("x-content-type-options", "nosniff");
    return new Response(object.body, { status: 200, headers });
  }
  return errorReply("Method not allowed.", 405);
}

async function appLogin(request, env) {
  if (!env.DB) return errorReply("D1 database binding DB is missing.", 503);
  const body = await readJson(request, 8192);
  const username = String(body.username || "").trim().toLowerCase();
  const password = String(body.password || "");
  if (!username || !password) return errorReply("Username and password are required.", 400);

  const user = await env.DB.prepare(
    `SELECT id, username, password_hash, display_name, active
     FROM app_users WHERE username = ? LIMIT 1`
  ).bind(username).first();

  if (!user || Number(user.active) !== 1 || !await verifyPassword(password, user.password_hash)) {
    return errorReply("Invalid username or password.", 401);
  }

  const token = base64url(crypto.getRandomValues(new Uint8Array(32)));
  const tokenHash = await sha256(token);
  await env.DB.prepare(
    `INSERT INTO user_sessions (user_id, session_token, expires_at)
     VALUES (?, ?, datetime('now', '+30 days'))`
  ).bind(user.id, tokenHash).run();

  return reply({
    success: true, token,
    user: { id: user.id, username: user.username, display_name: user.display_name || "" }
  });
}

async function authenticateApp(request, env) {
  if (!env.DB) return { error: errorReply("D1 database binding DB is missing.", 503) };
  const authorization = request.headers.get("Authorization") || "";
  const match = authorization.match(/^Bearer\s+(.+)$/i);
  if (!match) return { error: errorReply("App authentication required.", 401) };

  const tokenHash = await sha256(match[1]);
  const session = await env.DB.prepare(
    `SELECT u.id, u.username, u.display_name
     FROM user_sessions s
     INNER JOIN app_users u ON u.id = s.user_id
     WHERE s.session_token = ? AND u.active = 1
       AND datetime(s.expires_at) > datetime('now')
     LIMIT 1`
  ).bind(tokenHash).first();

  if (!session) return { error: errorReply("Session expired or invalid. Please sign in again.", 401) };
  return { user: session };
}

async function appPublishedData(request, env, key) {
  const auth = await authenticateApp(request, env);
  if (auth.error) return auth.error;
  const row = await env.DB.prepare(
    "SELECT data_json, updated_at FROM app_published_data WHERE data_key = ?"
  ).bind(key).first();

  let data = {};
  if (row) {
    try { data = JSON.parse(row.data_json); }
    catch { return errorReply(`Published ${key} data is invalid JSON.`, 500); }
  }

  if (key === "design") {
    return reply({
      success: true,
      ...(data && typeof data === "object" && !Array.isArray(data) ? data : {}),
      updated_at: row?.updated_at || null
    });
  }
  return reply({ success: true, [key]: data, updated_at: row?.updated_at || null });
}

// User profile API: GET, PUT or PATCH /api/app/profile
async function appProfile(request, env) {
  const auth = await authenticateApp(request, env);
  if (auth.error) return auth.error;

  if (request.method === "GET") {
    const row = await env.DB.prepare(
      "SELECT profile_json, updated_at FROM app_user_profiles WHERE user_id = ?"
    ).bind(auth.user.id).first();

    let profile = {};
    if (row) {
      try { profile = JSON.parse(row.profile_json); }
      catch { return errorReply("Profile data is invalid.", 500); }
    }
    return reply({ success: true, profile, updated_at: row?.updated_at || null });
  }

  if (request.method === "PUT" || request.method === "PATCH") {
    const body = await readJson(request, 20000);
    const profile = cleanDashboardSection(body.profile, "Profile");
    const json = JSON.stringify(profile);
    await env.DB.prepare(
      `INSERT INTO app_user_profiles (user_id, profile_json, updated_at)
       VALUES (?, ?, CURRENT_TIMESTAMP)
       ON CONFLICT(user_id) DO UPDATE SET
       profile_json = excluded.profile_json, updated_at = CURRENT_TIMESTAMP`
    ).bind(auth.user.id, json).run();

    return reply({ success: true, message: "Profile updated.", profile });
  }
  return errorReply("Method not allowed.", 405);
}

// R2 media API:
// POST /api/app/media with multipart field "file"
// GET  /api/app/media/{userId}/{uuid}.{ext}
async function appMedia(request, env, path) {
  const auth = await authenticateApp(request, env);
  if (auth.error) return auth.error;
  if (!env.MEDIA) return errorReply("R2 MEDIA bucket binding is missing.", 503);

  if (request.method === "POST" && path === "/api/app/media") {
    const form = await request.formData();
    const file = form.get("file");
    if (!(file instanceof File) || file.size < 1) return errorReply("A file is required.", 400);
    if (file.size > 3 * 1024 * 1024) return errorReply("Maximum file size is 3 MB.", 413);

    const allowed = {
      "image/png": "png",
      "image/jpeg": "jpg",
      "image/webp": "webp",
      "application/pdf": "pdf"
    };
    const extension = allowed[file.type];
    if (!extension) return errorReply("Only PNG, JPEG, WebP and PDF files are allowed.", 415);

    const key = `${auth.user.id}/${crypto.randomUUID()}.${extension}`;
    await env.MEDIA.put(key, file.stream(), {
      httpMetadata: {
        contentType: file.type,
        cacheControl: "private, no-store"
      },
      customMetadata: { userId: String(auth.user.id) }
    });

    return reply({ success: true, message: "File uploaded.", key, url: `/api/app/media/${key}` }, 201);
  }

  if (request.method === "GET" && path.startsWith("/api/app/media/")) {
    let key;
    try { key = decodeURIComponent(path.slice("/api/app/media/".length)); }
    catch { return errorReply("Invalid media path.", 400); }

    if (!key || key.includes("..") || key.startsWith("/") || key.split("/").length !== 2) {
      return errorReply("Invalid media key.", 400);
    }

    const object = await env.MEDIA.get(key);
    if (!object) return errorReply("Media file not found.", 404);
    if (object.customMetadata?.userId !== String(auth.user.id)) return errorReply("Access denied.", 403);

    const headers = new Headers(CORS_HEADERS);
    object.writeHttpMetadata(headers);
    headers.set("etag", object.httpEtag);
    headers.set("cache-control", "private, no-store");
    headers.set("x-content-type-options", "nosniff");
    return new Response(object.body, { status: 200, headers });
  }

  return errorReply("Method not allowed.", 405);
}

async function buildMainApp(request, env) {
  const authError = await checkAdmin(request, env);
  if (authError) return authError;
  if (!env.DB) return errorReply("D1 database binding DB is missing.", 503);
  if (!env.GITHUB_TOKEN) return errorReply("GitHub token is not configured.", 503);

  const row = await env.DB.prepare(
    "SELECT data_json FROM app_published_data WHERE data_key = ?"
  ).bind("design").first();
  let design = {};
  if (row) {
    try { design = JSON.parse(row.data_json); }
    catch { return errorReply("Published design data is invalid JSON.", 500); }
  }
  const iconUrl = String(design.icon_asset || "").trim();
  const appName = String(design.app_name || "AV Aviation").trim() || "AV Aviation";
  if (appName.length > 35 || /[<>"'\\\\/]/.test(appName)) return errorReply("Published app name must be 1-35 safe characters.", 400);
  const inputs = { app_name: appName };
  if (iconUrl) {
    let parsed;
    try { parsed = new URL(iconUrl); } catch { return errorReply("App Icon URL is invalid.", 400); }
    if (parsed.protocol !== "https:") return errorReply("App Icon URL must use HTTPS.", 400);
    if (!/^https:\/\//i.test(iconUrl)) return errorReply("App Icon URL must use HTTPS.", 400);
    inputs.launcher_icon_url = iconUrl;
  }

  await gh(env, "/repos/hosenali823-hash/av-aviation-app/actions/workflows/build-av-aviation-app.yml/dispatches", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ ref: "main", inputs })
  });
  return reply({
    success: true,
    message: iconUrl ? `Main ${appName} APK build queued with the published App Icon.` : `Main ${appName} APK build queued with the default launcher icon.`,
    app_name: appName,
    custom_icon: Boolean(iconUrl),
    actions_url: "https://github.com/hosenali823-hash/av-aviation-app/actions/workflows/build-av-aviation-app.yml"
  }, 202);
}

async function buildApk(request, env) {
  if (!env.GENERATOR_ACCESS_KEY || !safeEqual(
    request.headers.get("X-Generator-Key") || "", env.GENERATOR_ACCESS_KEY
  )) return errorReply("Unauthorized.", 401);

  for (const setting of ["GITHUB_TOKEN", "GITHUB_OWNER", "GITHUB_REPO", "GITHUB_BRANCH"]) {
    if (!env[setting]) return errorReply(`Missing server setting: ${setting}`, 503);
  }

  const form = await request.formData();
  const appName = String(form.get("app_name") || "").trim();
  if (!appName || appName.length > 35 || /[<>"'\\/]/.test(appName)) {
    return errorReply("App name must be 1-35 safe characters.", 400);
  }

  const config = readBuildConfig(String(form.get("config_json") || ""), appName);
  const imageFiles = form.getAll("images");
  const imageTargets = String(form.get("image_targets") || "").split(",").map(v => v.trim()).filter(Boolean);
  const extraFiles = form.getAll("files");
  const extraTargets = String(form.get("file_targets") || "").split(",").map(v => v.trim()).filter(Boolean);

  if (imageFiles.length !== imageTargets.length || extraFiles.length !== extraTargets.length) {
    return errorReply("Uploaded file list is invalid.", 400);
  }
  if (imageFiles.length > 16 || extraFiles.length > 11) return errorReply("Upload limit exceeded.", 400);

  const allFiles = [
    ...imageFiles.map((file, index) => ({ file, target: imageTargets[index], category: "image" })),
    ...extraFiles.map((file, index) => ({ file, target: extraTargets[index], category: "dashboard" }))
  ];
  const allTargets = allFiles.map(item => item.target);
  if (new Set(allTargets).size !== allTargets.length) return errorReply("Duplicate upload filenames are not allowed.", 400);

  for (const filename of Object.values(config.logos || {})) {
    if (!imageTargets.includes(filename)) return errorReply(`Logo file is missing: ${filename}`, 400);
  }
  const profilePhoto = config.dashboard.profile.photo;
  if (profilePhoto && !extraTargets.includes(profilePhoto)) return errorReply("Profile photo is missing from upload.", 400);
  for (const document of config.dashboard.documents) {
    if (!extraTargets.includes(document.file)) return errorReply(`Digital document is missing: ${document.name}`, 400);
  }

  for (const item of allFiles) {
    const { file, target, category } = item;
    const safePath = typeof target === "string" &&
      /^[a-zA-Z0-9_.-]{1,160}$/.test(target) && !target.includes("..");
    if (!safePath) return errorReply(`Upload filename is not allowed: ${target}`, 400);
    if (!(file instanceof File) || file.size < 1 || file.size > 3 * 1024 * 1024) {
      return errorReply("Each uploaded file must be between 1 byte and 3 MB.", 413);
    }

    const imageTypes = ["image/png", "image/jpeg", "image/webp"];
    const allowedTypes = category === "image" ? imageTypes : [...imageTypes, "application/pdf"];
    if (!allowedTypes.includes(file.type)) {
      return errorReply(
        category === "image"
          ? "Only PNG, JPEG and WebP images are allowed in image uploads."
          : "Only PNG, JPEG, WebP and PDF files are allowed in dashboard uploads.",
        415
      );
    }
    const isPdf = file.type === "application/pdf";
    if (isPdf && !/\.pdf$/i.test(target)) return errorReply("PDF filename must end with .pdf.", 400);
    if (!isPdf && !/\.(png|jpg|jpeg|webp)$/i.test(target)) return errorReply("Image filename extension is invalid.", 400);
  }

  for (const document of config.dashboard.documents) {
    const isPdf = /\.pdf$/i.test(document.file);
    if ((document.type === "pdf" && !isPdf) || (document.type === "image" && isPdf)) {
      return errorReply(`Document type does not match file: ${document.name}`, 400);
    }
  }

  for (const item of allFiles) {
    const bytes = new Uint8Array(await item.file.arrayBuffer());
    await putFile(
      env, env.GITHUB_BRANCH,
      `generator-inputs/images/${item.target}`,
      b64(bytes),
      `Upload app file ${item.target}`
    );
  }

  await putFile(
    env, env.GITHUB_BRANCH,
    "generator-inputs/build-config.json",
    b64(new TextEncoder().encode(JSON.stringify(config, null, 2))),
    "Update APK build configuration"
  );

  await gh(
    env,
    `/repos/${env.GITHUB_OWNER}/${env.GITHUB_REPO}/actions/workflows/build-apk.yml/dispatches`,
    {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ ref: env.GITHUB_BRANCH, inputs: { app_name: appName } })
    }
  );

  return reply({
    success: true,
    message: "Build queued",
    logos: config.logos,
    dashboard: config.dashboard,
    actions_url: `https://github.com/${env.GITHUB_OWNER}/${env.GITHUB_REPO}/actions/workflows/build-apk.yml`
  }, 202);
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;
    const method = request.method;

    if (method === "OPTIONS") return new Response(null, { status: 204, headers: CORS_HEADERS });

    try {
      if (path === "/api/admin/check" && method === "POST") {
        if (!env.GENERATOR_ADMIN_KEY) {
          return errorReply("Generator admin key is not configured on the server.", 503);
        }
        const valid = safeEqual(request.headers.get("X-Generator-Admin-Key") || "", env.GENERATOR_ADMIN_KEY);
        return reply({
          success: valid,
          message: valid ? "Admin access verified." : "Admin authentication failed."
        }, valid ? 200 : 401);
      }

      if (path === "/api/admin/media" || path.startsWith("/api/media/")) {
        return await adminMedia(request, env, path, url);
      }
      if (path === "/api/admin/users") return await adminUsers(request, env, url);
      if (path === "/api/admin/published-data") return await adminPublishedData(request, env, url);

      if (path === "/api/public/design" && method === "GET") {
        if (!env.DB) return errorReply("D1 database binding DB is missing.", 503);
        const row = await env.DB.prepare(
          "SELECT data_json, updated_at FROM app_published_data WHERE data_key = ?"
        ).bind("design").first();
        let data = {};
        if (row) {
          try { data = JSON.parse(row.data_json); }
          catch { return errorReply("Published design data is invalid JSON.", 500); }
        }
        const allowed = ["app_name", "logo_asset"];
        const design = {};
        for (const field of allowed) if (typeof data?.[field] === "string") design[field] = data[field];
        return reply({ success: true, ...design, updated_at: row?.updated_at || null });
      }

      if (path === "/api/app/login" && method === "POST") return await appLogin(request, env);
      if (path === "/api/app/design" && method === "GET") return await appPublishedData(request, env, "design");
      if (path === "/api/app/content" && method === "GET") return await appPublishedData(request, env, "content");
      if (path === "/api/app/menu" && method === "GET") return await appPublishedData(request, env, "menu");

      if (path === "/api/app/profile") return await appProfile(request, env);
      if (path === "/api/app/media" || path.startsWith("/api/app/media/")) {
        return await appMedia(request, env, path);
      }

      if (path === "/api/build-main-app" && method === "POST") return await buildMainApp(request, env);
      if (path === "/api/build" && method === "POST") return await buildApk(request, env);
      return errorReply("Not found.", 404);
    } catch (error) {
      if (error?.message === "Request too large") return errorReply(error.message, 413);
      if (String(error?.message || "").includes("UNIQUE constraint failed")) {
        return errorReply("Username already exists.", 409);
      }
      return errorReply(error?.message || "Request failed.", 500);
    }
  }
};