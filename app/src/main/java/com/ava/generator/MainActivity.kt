package com.ava.generator

import android.graphics.Color as AndroidColor
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import coil.compose.AsyncImage
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

private const val API_BASE = "https://av-aviation-generator.hosenali823.workers.dev"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { GeneratorScreen() } }
    }
}

private fun uploadGeneratorImage(context: Context, uri: Uri, adminKey: String): String {
    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
    if (mime !in listOf("image/png", "image/jpeg", "image/webp")) throw IllegalArgumentException("শুধু PNG, JPEG অথবা WebP ছবি Upload করা যাবে")
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalArgumentException("ছবিটি পড়া যায়নি")
    if (bytes.isEmpty() || bytes.size > 3 * 1024 * 1024) throw IllegalArgumentException("ছবির সাইজ ৩ MB-এর মধ্যে হতে হবে")
    val ext = when (mime) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
    val boundary = "AVUpload" + System.currentTimeMillis()
    val conn = (URL(API_BASE + "/api/admin/media").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"; connectTimeout = 20000; readTimeout = 60000; doOutput = true
        setRequestProperty("X-Generator-Admin-Key", adminKey)
        setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        setRequestProperty("Accept", "application/json")
    }
    conn.outputStream.use { out ->
        out.write("--$boundary\r\n".toByteArray())
        out.write("Content-Disposition: form-data; name=\"file\"; filename=\"upload.$ext\"\r\n".toByteArray())
        out.write("Content-Type: $mime\r\n\r\n".toByteArray())
        out.write(bytes); out.write("\r\n--$boundary--\r\n".toByteArray())
    }
    val code = conn.responseCode
    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
    val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
    conn.disconnect()
    if (code !in 200..299) throw Exception("HTTP $code: $response")
    val result = JSONObject(response); val url = result.optString("url")
    if (!result.optBoolean("success") || url.isBlank()) throw Exception("Upload response invalid: $response")
    return url
}

private fun prettyJson(raw: String): String {
    return when (val parsed = JSONTokener(raw).nextValue()) {
        is JSONObject -> parsed.toString(2)
        is JSONArray -> parsed.toString(2)
        else -> throw IllegalArgumentException("JSON Object অথবা Array দিন")
    }
}

private fun safeColor(value: String, fallback: Color): Color =
    try { Color(AndroidColor.parseColor(value.trim())) } catch (_: Exception) { fallback }

private fun startApkBuild(appName: String, key: String): String {
    val boundary = "AVGen" + System.currentTimeMillis()
    val conn = (URL(API_BASE + "/api/build").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 20000
        readTimeout = 60000
        doOutput = true
        setRequestProperty("X-Generator-Key", key)
        setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        setRequestProperty("Accept", "application/json")
    }
    conn.outputStream.use { out ->
        fun field(name: String, value: String) {
            out.write("--$boundary\r\n".toByteArray())
            out.write("Content-Disposition: form-data; name=\"$name\"\r\n\r\n".toByteArray())
            out.write(value.toByteArray(Charsets.UTF_8))
            out.write("\r\n".toByteArray())
        }
        field("app_name", appName)
        field("config_json", """{"texts":{},"logos":{},"dashboard":{}}""")
        out.write("--$boundary--\r\n".toByteArray())
    }
    val code = conn.responseCode
    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
    val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
    conn.disconnect()
    if (code !in 200..299) throw Exception("HTTP $code: $response")
    return response
}

@Composable
private fun ColorSamplePicker(label: String, selected: String, onSelect: (String) -> Unit) {
    val samples = listOf(
        "Absher Green" to "#00663D", "Deep Green" to "#006B45",
        "Navy" to "#123B5D", "Blue" to "#1565C0", "Teal" to "#008C95",
        "Purple" to "#6750A4", "Red" to "#B3261E", "Orange" to "#C65D18",
        "White" to "#FFFFFF", "Page Gray" to "#ECEFF1", "Light Gray" to "#F3F5F4",
        "Dark" to "#1B2B24", "Black" to "#000000"
    )
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            samples.forEach { (name, hex) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(62.dp)) {
                    Box(
                        Modifier.size(38.dp)
                            .border(if (selected.equals(hex, true)) 3.dp else 1.dp, if (selected.equals(hex, true)) MaterialTheme.colorScheme.primary else Color.LightGray, CircleShape)
                            .padding(3.dp)
                            .background(safeColor(hex, Color.White), CircleShape)
                            .clickable { onSelect(hex) }
                    )
                    Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun GeneratorScreen() {
    val activity = LocalContext.current as ComponentActivity
    var adminKey by remember { mutableStateOf("") }
    var loggedIn by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Generator Admin Key দিয়ে Login করুন") }

    var usersRaw by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var selectedId by remember { mutableIntStateOf(0) }
    var username by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(true) }
    var confirmDelete by remember { mutableStateOf(false) }

    var section by remember { mutableStateOf("design") }
    var editor by remember { mutableStateOf("{}") }
    var detailDrafts by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var lastLoaded by remember { mutableStateOf("{}") }
    var designName by remember { mutableStateOf("") }
    var primaryColor by remember { mutableStateOf("#00663D") }
    var secondaryColor by remember { mutableStateOf("#006B45") }
    var backgroundColor by remember { mutableStateOf("#ECEFF1") }
    var surfaceColor by remember { mutableStateOf("#FFFFFF") }
    var textColor by remember { mutableStateOf("#1B2B24") }
    var fontFamily by remember { mutableStateOf("default") }
    var fontSize by remember { mutableStateOf("14") }
    var loginLogoSize by remember { mutableStateOf("82") }
    var loginTitleSize by remember { mutableStateOf("28") }
    var loginContentPadding by remember { mutableStateOf("24") }
    var loginButtonHeight by remember { mutableStateOf("52") }
    var logoAsset by remember { mutableStateOf("") }
    var iconAsset by remember { mutableStateOf("") }
    var buildKey by remember { mutableStateOf("") }
    var buildStatus by remember { mutableStateOf("") }
    var buildBusy by remember { mutableStateOf(false) }
    var mainAppBuildBusy by remember { mutableStateOf(false) }
    var mainAppBuildStatus by remember { mutableStateOf("") }
    var navOrder by remember { mutableStateOf("Home, Services, Family, Worker, Other") }
    var navVisible by remember { mutableStateOf(setOf("Home", "Services", "Family", "Worker", "Other")) }
    var showHeaderLogo by remember { mutableStateOf(true) }
    var showRefreshButton by remember { mutableStateOf(true) }
    var showLogoutButton by remember { mutableStateOf(true) }
    var menuTitleEn by remember { mutableStateOf("") }
    var menuDescriptionEn by remember { mutableStateOf("") }
    var menuTitleAr by remember { mutableStateOf("") }
    var menuDescriptionAr by remember { mutableStateOf("") }
    var uploadTarget by remember { mutableStateOf("") }
    var uploadStatus by remember { mutableStateOf("") }
    var uploadBusy by remember { mutableStateOf(false) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            uploadBusy = true
            uploadStatus = "ছবি Upload হচ্ছে..."
            val target = uploadTarget
            thread {
                try {
                    val uploadedUrl = uploadGeneratorImage(activity, uri, adminKey)
                    activity.runOnUiThread {
                        when (target) {
                            "logo" -> logoAsset = uploadedUrl
                            "icon" -> iconAsset = uploadedUrl
                            "profile" -> {
                                val root = JSONObject(editor)
                                val profile = root.optJSONObject("profile") ?: JSONObject()
                                profile.put("profile_image_url", uploadedUrl)
                                root.put("profile", profile)
                                editor = root.toString(2)
                            }
                            "resident_id" -> {
                                val root = JSONObject(editor)
                                val document = root.optJSONObject("resident_id") ?: JSONObject()
                                document.put("image_url", uploadedUrl)
                                root.put("resident_id", document)
                                editor = root.toString(2)
                            }
                            else -> if (target.startsWith("service:")) {
                                val index = target.substringAfter(":").toIntOrNull()
                                if (index != null) {
                                    val root = JSONObject(editor)
                                    val en = root.optJSONArray("items_en") ?: JSONArray()
                                    val ar = root.optJSONArray("items_ar") ?: JSONArray()
                                    en.optJSONObject(index)?.put("icon_url", uploadedUrl)
                                    ar.optJSONObject(index)?.put("icon_url", uploadedUrl)
                                    root.put("items_en", en).put("items_ar", ar).also { it.remove("items") }
                                    editor = root.toString(2)
                                }
                            }
                        }
                        uploadBusy = false
                        uploadStatus = "ছবি Upload হয়েছে: $uploadedUrl"
                    }
                } catch (e: Exception) {
                    activity.runOnUiThread { uploadBusy = false; uploadStatus = "Upload Error: ${e.message}" }
                }
            }
        }
    }

    fun api(path: String, method: String = "GET", body: String? = null, key: String = adminKey): String {
        val conn = URL(API_BASE + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15000
            conn.readTimeout = 25000
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (key.isNotBlank()) conn.setRequestProperty("X-Generator-Admin-Key", key)
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw Exception("HTTP $code: $response")
            return response
        } finally { conn.disconnect() }
    }

    fun runApi(path: String, method: String = "GET", body: String? = null,
               success: String, done: (String) -> Unit = {}) {
        if (loading) return
        loading = true
        status = "অনুগ্রহ করে অপেক্ষা করুন..."
        thread {
            try {
                val result = api(path, method, body)
                activity.runOnUiThread {
                    loading = false
                    try {
                        done(result)
                        if (!loading) status = success
                    } catch (e: Exception) {
                        status = "তথ্য পড়তে সমস্যা: ${e.message}"
                    }
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    status = "সমস্যা: ${e.message}"
                    loading = false
                }
            }
        }
    }

    fun loadUsers() {
        val q = URLEncoder.encode(search.trim(), "UTF-8")
        val suffix = if (q.isBlank()) "" else "?search=$q"
        runApi("/api/admin/users$suffix", success = "ব্যবহারকারীর তালিকা লোড হয়েছে") { usersRaw = it }
    }

    fun loadSection() {
        runApi("/api/admin/published-data?key=$section", success = "$section তথ্য লোড হয়েছে") {
            val root = JSONObject(it)
            val data = root.opt("data") ?: JSONObject()
            editor = when (data) {
                is JSONObject -> data.toString(2)
                is JSONArray -> data.toString(2)
                else -> JSONObject().toString(2)
            }
            lastLoaded = editor
            if (section == "design" && data is JSONObject) {
                designName = data.optString("app_name", "")
                primaryColor = data.optString("primary_color", "#00663D")
                secondaryColor = data.optString("secondary_color", "#006B45")
                backgroundColor = data.optString("background_color", "#ECEFF1").let { if (it.equals("#FFFFFF", true) || it.equals("#F7F9F7", true)) "#ECEFF1" else it }
                surfaceColor = data.optString("surface_color", "#FFFFFF")
                textColor = data.optString("text_color", "#1B2B24")
                fontFamily = data.optString("font_family", "default")
                fontSize = data.optString("font_size", "14")
                loginLogoSize = data.optString("login_logo_size", "82")
                loginTitleSize = data.optString("login_title_size", "28")
                loginContentPadding = data.optString("login_content_padding", "24")
                loginButtonHeight = data.optString("login_button_height", "52")
                logoAsset = data.optString("logo_asset", "")
                iconAsset = data.optString("icon_asset", "")
                navOrder = data.optJSONArray("nav_order")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it in listOf("Home", "Services", "Family", "Worker", "Other") }.distinct().joinToString(", ") }?.takeIf { it.isNotBlank() } ?: "Home, Services, Family, Worker, Other"
                navVisible = data.optJSONArray("nav_visibility")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it in listOf("Home", "Services", "Family", "Worker", "Other") }.toSet() } ?: setOf("Home", "Services", "Family", "Worker", "Other")
                if (navVisible.isEmpty()) navVisible = setOf("Home")
                showHeaderLogo = data.optBoolean("show_header_logo", true)
                showRefreshButton = data.optBoolean("show_refresh_button", true)
                showLogoutButton = data.optBoolean("show_logout_button", true)
            }
        }
    }

    fun publishSection() {
        try {
            val data: Any = if (section == "design") {
                JSONObject(editor).apply {
                    put("app_name", designName.trim())
                    put("primary_color", primaryColor.trim())
                    put("secondary_color", secondaryColor.trim())
                    put("background_color", backgroundColor.trim())
                    put("surface_color", surfaceColor.trim())
                    put("text_color", textColor.trim())
                    put("font_family", fontFamily.trim())
                    put("font_size", fontSize.trim())
                    put("login_logo_size", loginLogoSize.trim())
                    put("login_title_size", loginTitleSize.trim())
                    put("login_content_padding", loginContentPadding.trim())
                    put("login_button_height", loginButtonHeight.trim())
                    put("logo_asset", logoAsset.trim())
                    put("icon_asset", iconAsset.trim())
                    val allowedTabs = listOf("Home", "Services", "Family", "Worker", "Other")
                    val orderedTabs = navOrder.split(",").map { it.trim() }.filter { it in allowedTabs }.distinct()
                    put("nav_order", JSONArray(orderedTabs + allowedTabs.filter { it !in orderedTabs }))
                    put("nav_visibility", JSONArray(navVisible.ifEmpty { setOf("Home") }.toList()))
                    put("show_header_logo", showHeaderLogo)
                    put("show_refresh_button", showRefreshButton)
                    put("show_logout_button", showLogoutButton)
                }
            } else {
                val parsed = JSONTokener(editor).nextValue()
                if (parsed !is JSONObject && parsed !is JSONArray)
                    throw IllegalArgumentException("JSON Object অথবা Array দিন")
                parsed
            }
            val body = JSONObject().put("key", section).put("data", data).toString()
            runApi("/api/admin/published-data", "PUT", body, "$section তথ্য Publish হয়েছে") {
                lastLoaded = editor
            }
        } catch (e: Exception) {
            status = "তথ্য/JSON ভুল: ${e.message}"
        }
    }

    fun updateLocalizedJson(field: String, value: String, expectArray: Boolean) {
        try {
            val parsed = JSONTokener(value).nextValue()
            if (expectArray && parsed !is JSONArray) throw IllegalArgumentException("JSON Array দিন")
            if (!expectArray && parsed !is JSONObject) throw IllegalArgumentException("JSON Object দিন")
            val root = try { JSONObject(editor) } catch (_: Exception) {
                val old = JSONTokener(editor).nextValue()
                JSONObject().apply { if (old is JSONArray) put("items", old) }
            }
            root.put(field, parsed)
            editor = root.toString(2)
        } catch (e: Exception) {
            status = "Bilingual JSON ভুল: ${e.message}"
        }
    }

    fun updateProfileField(field: String, value: String) {
        try {
            val root = JSONObject(editor)
            val profile = root.optJSONObject("profile") ?: JSONObject()
            profile.put(field, value)
            if (field == "name" || field == "name_en" || field == "name_ar") {
                listOf("passport", "resident_id").forEach { key ->
                    val document = root.optJSONObject(key) ?: JSONObject()
                    document.put(if (field == "name") "name" else field, value)
                    root.put(key, document)
                }
            }
            if (field == "id_number") {
                val resident = root.optJSONObject("resident_id") ?: JSONObject()
                resident.put("number", value)
                root.put("resident_id", resident)
            }
            root.put("profile", profile)
            editor = root.toString(2)
        } catch (e: Exception) { status = "Profile JSON ভুল: ${e.message}" }
    }

    fun updateCompanyField(field: String, value: String) {
        try {
            val root = JSONObject(editor)
            val company = root.optJSONObject("company") ?: JSONObject()
            company.put(field, value)
            root.put("company", company)
            editor = root.toString(2)
        } catch (e: Exception) { status = "Company JSON ভুল: ${e.message}" }
    }

    fun updateProfileDetails(value: String) {
        try {
            val root = JSONObject(editor)
            val profile = root.optJSONObject("profile") ?: JSONObject()
            val details = JSONTokener(value).nextValue()
            if (details !is JSONObject) throw IllegalArgumentException("Details অবশ্যই JSON Object হতে হবে")
            profile.put("details", details)
            root.put("profile", profile)
            editor = root.toString(2)
        } catch (e: Exception) { status = "Details JSON ভুল: ${e.message}" }
    }

    fun updateDocumentField(sectionKey: String, field: String, value: String) {
        try {
            val root = JSONObject(editor)
            val document = root.optJSONObject(sectionKey) ?: JSONObject()
            document.put(field, value)
            root.put(sectionKey, document)
            if (field == "name" || field == "name_en" || field == "name_ar") {
                val profile = root.optJSONObject("profile") ?: JSONObject()
                profile.put(if (field == "name") "name" else field, value)
                root.put("profile", profile)
                listOf("passport", "resident_id").forEach { key ->
                    val linked = root.optJSONObject(key) ?: JSONObject()
                    linked.put(if (field == "name") "name" else field, value)
                    root.put(key, linked)
                }
            }
            if (sectionKey == "resident_id" && field == "number") {
                val profile = root.optJSONObject("profile") ?: JSONObject()
                profile.put("id_number", value)
                root.put("profile", profile)
            }
            editor = root.toString(2)
        } catch (e: Exception) { status = "Document JSON ভুল: ${e.message}" }
    }

    fun saveUser() {
        if (displayName.isBlank()) { status = "Display Name লিখুন"; return }
        if (selectedId == 0) {
            if (username.isBlank() || password.length < 8) {
                status = "Username ও কমপক্ষে ৮ অক্ষরের Password দিন"; return
            }
            val body = JSONObject().put("username", username.trim())
                .put("display_name", displayName.trim()).put("password", password).toString()
            runApi("/api/admin/users", "POST", body, "নতুন User তৈরি হয়েছে") {
                selectedId = 0; username = ""; displayName = ""; password = ""; loadUsers()
            }
        } else {
            val body = JSONObject().put("id", selectedId)
                .put("display_name", displayName.trim())
                .put("active", if (active) 1 else 0)
                .apply { if (password.isNotBlank()) put("password", password) }.toString()
            runApi("/api/admin/users", "PATCH", body, "User আপডেট হয়েছে") {
                password = ""; loadUsers()
            }
        }
    }

    fun deleteUser() {
        val body = JSONObject().put("id", selectedId).toString()
        runApi("/api/admin/users", "DELETE", body, "User Delete হয়েছে") {
            selectedId = 0; username = ""; displayName = ""; password = ""; loadUsers()
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("AV Aviation Generator", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Admin Control Panel", style = MaterialTheme.typography.titleMedium)

        if (!loggedIn) {
            OutlinedTextField(
                value = adminKey, onValueChange = { adminKey = it },
                label = { Text("Generator Admin Key") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                enabled = !loading && adminKey.isNotBlank(),
                onClick = {
                    val entered = adminKey.trim()
                    loading = true
                    thread {
                        try {
                            val result = api("/api/admin/check", "POST", "{}", entered)
                            if (!JSONObject(result).optBoolean("success")) throw Exception("Access denied")
                            activity.runOnUiThread {
                                adminKey = entered; loggedIn = true
                                loading = false; status = "Admin Login সফল হয়েছে"
                            }
                        } catch (e: Exception) {
                            activity.runOnUiThread { loading = false; status = "Login Error: ${e.message}" }
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()
            ) { Text("Admin Login") }
        } else {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("USER MANAGEMENT", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(search, { search = it }, label = { Text("Username বা নাম দিয়ে Search") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { loadUsers() }, enabled = !loading) { Text("Search / Load") }
                        OutlinedButton(onClick = {
                            selectedId = 0; username = ""; displayName = ""; password = ""; active = true
                        }) { Text("New User") }
                    }
                    val arr = remember(usersRaw) {
                        try { JSONObject(usersRaw).optJSONArray("users") } catch (_: Exception) { null }
                    }
                    if (arr != null) {
                        Text("মোট User: ${arr.length()}")
                        for (i in 0 until arr.length()) {
                            val u = arr.optJSONObject(i) ?: continue
                            val id = u.optInt("id")
                            val nm = u.optString("display_name")
                            val un = u.optString("username")
                            val on = u.optInt("active") == 1
                            OutlinedButton(onClick = {
                                selectedId = id; username = un; displayName = nm
                                active = on; password = ""; status = "User নির্বাচিত"
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text("#$id  $nm ($un) - ${if (on) "Active" else "Inactive"}")
                            }
                        }
                    } else if (usersRaw.isNotBlank()) Text(usersRaw)
                    Text(if (selectedId == 0) "Create User" else "Edit User #$selectedId", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(username, { username = it }, label = { Text("Username") }, enabled = selectedId == 0, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(displayName, { displayName = it }, label = { Text("Display Name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(password, { password = it },
                        label = { Text(if (selectedId == 0) "Password (minimum 8)" else "New Password (optional)") },
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    if (selectedId != 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("User Active")
                            Spacer(Modifier.width(12.dp))
                            Switch(checked = active, onCheckedChange = { active = it })
                        }
                    }
                    Button(onClick = { saveUser() }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                        Text(if (selectedId == 0) "Create User" else "Update User")
                    }
                    if (selectedId != 0) OutlinedButton(
                        onClick = { confirmDelete = true }, enabled = !loading, modifier = Modifier.fillMaxWidth()
                    ) { Text("Delete User") }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("APP CONTENT & DESIGN EDITOR", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("design", "content", "menu").forEach { key ->
                            FilterChip(selected = section == key, onClick = {
                                section = key; editor = "{}"; lastLoaded = "{}"
                                status = "$key নির্বাচন হয়েছে; Load Data চাপুন"
                            }, label = { Text(key.uppercase()) })
                        }
                    }
                    Button(onClick = { loadSection() }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                        Text("Load $section Data")
                    }

                    if (section == "design") {
                        Text("ডিজাইন সেটিংস", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(designName, { designName = it }, label = { Text("App Name") }, modifier = Modifier.fillMaxWidth())
                        ColorSamplePicker("Primary Color", primaryColor) { primaryColor = it }
                        ColorSamplePicker("Secondary Color", secondaryColor) { secondaryColor = it }
                        ColorSamplePicker("Page Background", backgroundColor) { backgroundColor = it }
                        ColorSamplePicker("Card / Surface Color", surfaceColor) { surfaceColor = it }
                        ColorSamplePicker("Text Color", textColor) { textColor = it }
                        OutlinedTextField(fontFamily, { fontFamily = it }, label = { Text("Font Family") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(fontSize, { fontSize = it }, label = { Text("Font Size") }, modifier = Modifier.fillMaxWidth())
                        Text("LOGIN PAGE APPEARANCE", style = MaterialTheme.typography.titleSmall)
                        Text("লগইন পেজের লোগো, শিরোনাম, চারপাশের ফাঁকা জায়গা ও বাটনের উচ্চতা পরিবর্তন করুন।", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(loginLogoSize, { loginLogoSize = it.filter { ch -> ch.isDigit() } }, label = { Text("Login logo size (48–140 dp)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(loginTitleSize, { loginTitleSize = it.filter { ch -> ch.isDigit() } }, label = { Text("Login app title size (18–40 sp)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(loginContentPadding, { loginContentPadding = it.filter { ch -> ch.isDigit() } }, label = { Text("Login content padding (8–40 dp)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(loginButtonHeight, { loginButtonHeight = it.filter { ch -> ch.isDigit() } }, label = { Text("Login button height (44–72 dp)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("ডিফল্ট AV Aviation লোগো থাকবে। চাইলে এখানে URL দিন অথবা ফোন থেকে নিজের লোগো Upload করুন।", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(logoAsset, { logoAsset = it }, label = { Text("Logo Image URL") }, modifier = Modifier.fillMaxWidth())
                        OutlinedButton(onClick = { uploadTarget = "logo"; imagePicker.launch("image/*") }, enabled = !uploadBusy) { Text("ফোন থেকে Logo ছবি Upload") }
                        if (logoAsset.isNotBlank()) AsyncImage(model = logoAsset, contentDescription = "App logo preview", modifier = Modifier.size(88.dp))
                        Text("ডিফল্ট AV Aviation App Icon থাকবে। পরে নিজের পছন্দমতো পরিবর্তন করতে পারবেন।", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(iconAsset, { iconAsset = it }, label = { Text("App Icon Image URL") }, modifier = Modifier.fillMaxWidth())
                        OutlinedButton(onClick = { uploadTarget = "icon"; imagePicker.launch("image/*") }, enabled = !uploadBusy) { Text("ফোন থেকে App Icon Upload") }
                        if (iconAsset.isNotBlank()) AsyncImage(model = iconAsset, contentDescription = "App icon preview", modifier = Modifier.size(88.dp))
                        if (uploadStatus.isNotBlank()) Text(uploadStatus, style = MaterialTheme.typography.bodySmall)
                        Text("HEADER CONTROLS / إعدادات رأس التطبيق", style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(showHeaderLogo, { showHeaderLogo = it })
                            Text("Show App Logo")
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(showRefreshButton, { showRefreshButton = it })
                            Text("Show Refresh Button")
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(showLogoutButton, { showLogoutButton = it })
                            Text("Show Logout Button")
                        }
                        Text("Settings button remains visible so app settings are always accessible.", style = MaterialTheme.typography.bodySmall)
                        Text("BOTTOM NAVIGATION / ترتيب الشريط السفلي", style = MaterialTheme.typography.titleSmall)
                        Text("যে অপশন দেখাতে চান সেগুলো চালু রাখুন। ↑ ↓ দিয়ে ক্রম পরিবর্তন করুন।", style = MaterialTheme.typography.bodySmall)
                        val allowedTabs = listOf("Home", "Services", "Family", "Worker", "Other")
                        val orderedTabs = (navOrder.split(",").map { it.trim() }.filter { it in allowedTabs }.distinct() + allowedTabs.filter { it !in navOrder.split(",").map { v -> v.trim() } })
                        orderedTabs.forEachIndexed { index, tabName ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = tabName in navVisible,
                                    onCheckedChange = { checked ->
                                        navVisible = if (checked) navVisible + tabName else if (navVisible.size > 1) navVisible - tabName else navVisible
                                    }
                                )
                                Text(tabName, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    if (index > 0) {
                                        val list = orderedTabs.toMutableList()
                                        val item = list.removeAt(index); list.add(index - 1, item)
                                        navOrder = list.joinToString(", ")
                                    }
                                }, enabled = index > 0) { Text("↑") }
                                TextButton(onClick = {
                                    if (index < orderedTabs.lastIndex) {
                                        val list = orderedTabs.toMutableList()
                                        val item = list.removeAt(index); list.add(index + 1, item)
                                        navOrder = list.joinToString(", ")
                                    }
                                }, enabled = index < orderedTabs.lastIndex) { Text("↓") }
                            }
                        }

                        Card(colors = CardDefaults.cardColors(containerColor = safeColor(backgroundColor, Color.White))) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("LIVE DESIGN PREVIEW", color = safeColor(textColor, Color.Black), fontWeight = FontWeight.Bold)
                                Text(if (designName.isBlank()) "Your App Name" else designName,
                                    color = safeColor(textColor, Color.Black), style = MaterialTheme.typography.titleLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {}, colors = ButtonDefaults.buttonColors(containerColor = safeColor(primaryColor, Color(0xFF1565C0)))) {
                                        Text("Primary")
                                    }
                                    Button(onClick = {}, colors = ButtonDefaults.buttonColors(containerColor = safeColor(secondaryColor, Color(0xFF0D47A1)))) {
                                        Text("Secondary")
                                    }
                                }
                                Text("এটি শুধু রঙ ও নামের Preview; মূল অ্যাপে প্রয়োগ App integration-এর উপর নির্ভরশীল।",
                                    color = safeColor(textColor, Color.Black), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    if (section == "menu") {
                        val menuRoot = try { JSONObject(editor) } catch (_: Exception) {
                            val old = try { JSONTokener(editor).nextValue() as? JSONArray } catch (_: Exception) { null }
                            JSONObject().apply { if (old != null) put("items", old) }
                        }
                        Text("PAGE APPEARANCE / تصميم الصفحات", style = MaterialTheme.typography.titleSmall)
                        Text("প্রতিটি পেজের রং, Layout, Button Size ও Position আলাদাভাবে সেট করুন।", style = MaterialTheme.typography.bodySmall)
                        val pageSettings = menuRoot.optJSONObject("page_settings") ?: JSONObject()
                        listOf("services" to "Services", "family" to "Family", "worker" to "Worker", "other" to "Other").forEach { (pageKey, pageLabel) ->
                            val cfg = pageSettings.optJSONObject(pageKey) ?: JSONObject()
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(pageLabel, fontWeight = FontWeight.SemiBold)
                                    listOf("background_color" to "Page background HEX", "header_color" to "Page title color HEX", "button_color" to "Button background HEX", "text_color" to "Button text/icon HEX", "card_color" to "Card background HEX").forEach { (field, label) ->
                                        OutlinedTextField(value = cfg.optString(field), onValueChange = { value ->
                                            cfg.put(field, value.trim()); pageSettings.put(pageKey, cfg)
                                            editor = JSONObject(editor).put("page_settings", pageSettings).toString(2)
                                        }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        listOf("grid", "list").forEach { value ->
                                            OutlinedButton(onClick = {
                                                cfg.put("layout", value); pageSettings.put(pageKey, cfg)
                                                editor = JSONObject(editor).put("page_settings", pageSettings).toString(2)
                                                status = "$pageLabel layout: $value — Publish করুন।"
                                            }, modifier = Modifier.weight(1f)) { Text(if (cfg.optString("layout", if (pageKey == "services") "grid" else "list") == value) "✓ $value" else value) }
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        listOf("small", "medium", "large").forEach { value ->
                                            OutlinedButton(onClick = {
                                                cfg.put("button_size", value); pageSettings.put(pageKey, cfg)
                                                editor = JSONObject(editor).put("page_settings", pageSettings).toString(2)
                                            }, modifier = Modifier.weight(1f)) { Text(if (cfg.optString("button_size", "medium") == value) "✓ $value" else value) }
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        listOf("start", "center", "end").forEach { value ->
                                            OutlinedButton(onClick = {
                                                cfg.put("button_position", value); pageSettings.put(pageKey, cfg)
                                                editor = JSONObject(editor).put("page_settings", pageSettings).toString(2)
                                            }, modifier = Modifier.weight(1f)) { Text(if (cfg.optString("button_position", "center") == value) "✓ $value" else value) }
                                        }
                                    }
                                }
                            }
                        }
                        Text("SERVICE PAGE LAYOUT & BUTTON POSITION", style = MaterialTheme.typography.titleSmall)
                        Text("মূল App-এর Services পেজে বাটনের বিন্যাস বেছে নিন।", style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("grid" to "Grid", "list" to "List").forEach { (value, label) ->
                                OutlinedButton(onClick = {
                                    val root = JSONObject(editor).put("layout", value)
                                    editor = root.toString(2)
                                    status = "Services layout: $label — Publish করুন।"
                                }, modifier = Modifier.weight(1f)) { Text(if (menuRoot.optString("layout", "grid") == value) "✓ $label" else label) }
                            }
                        }
                        Text("BUTTON CONTENT POSITION", style = MaterialTheme.typography.titleSmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("start" to "Left", "center" to "Center", "end" to "Right").forEach { (value, label) ->
                                OutlinedButton(onClick = {
                                    val root = JSONObject(editor).put("button_position", value)
                                    editor = root.toString(2)
                                    status = "Button position: $label — Publish করুন।"
                                }, modifier = Modifier.weight(1f)) { Text(if (menuRoot.optString("button_position", "center") == value) "✓ $label" else label) }
                            }
                        }
                        Text("BILINGUAL MENU / القائمة باللغتين", style = MaterialTheme.typography.titleSmall)
                        Text("নতুন Menu Item যোগ করুন — English ও Arabic", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(menuTitleEn, { menuTitleEn = it }, label = { Text("Title (English)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(menuDescriptionEn, { menuDescriptionEn = it }, label = { Text("Description (English)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                        OutlinedTextField(menuTitleAr, { menuTitleAr = it }, label = { Text("العنوان (العربية)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(menuDescriptionAr, { menuDescriptionAr = it }, label = { Text("الوصف (العربية)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                        Button(onClick = {
                            try {
                                val root = JSONObject(editor)
                                val en = root.optJSONArray("items_en") ?: root.optJSONArray("items") ?: JSONArray()
                                val ar = root.optJSONArray("items_ar") ?: JSONArray()
                                if (menuTitleEn.isBlank() && menuTitleAr.isBlank()) {
                                    status = "কমপক্ষে English অথবা Arabic Title দিন"
                                } else {
                                    en.put(JSONObject().put("title", menuTitleEn.trim()).put("description", menuDescriptionEn.trim()))
                                    ar.put(JSONObject().put("title", menuTitleAr.trim().ifBlank { menuTitleEn.trim() }).put("description", menuDescriptionAr.trim().ifBlank { menuDescriptionEn.trim() }))
                                    root.put("items_en", en)
                                    root.put("items_ar", ar)
                                    root.remove("items")
                                    editor = root.toString(2)
                                    menuTitleEn = ""; menuDescriptionEn = ""; menuTitleAr = ""; menuDescriptionAr = ""
                                    status = "নতুন bilingual menu item যোগ হয়েছে। Publish করুন।"
                                }
                            } catch (e: Exception) { status = "Menu item যোগ করা যায়নি: ${e.message}" }
                        }, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text("Add Menu Item / إضافة عنصر") }
                        Text("প্রতিটি item-এ title ও description-এর English/Arabic মান দিন।", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            (menuRoot.optJSONArray("items_en") ?: menuRoot.optJSONArray("items") ?: JSONArray()).toString(2),
                            { updateLocalizedJson("items_en", it, true) },
                            label = { Text("Menu items — English (items_en)") },
                            minLines = 5, modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            (menuRoot.optJSONArray("items_ar") ?: JSONArray()).toString(2),
                            { updateLocalizedJson("items_ar", it, true) },
                            label = { Text("عناصر القائمة — العربية (items_ar)") },
                            minLines = 5, modifier = Modifier.fillMaxWidth()
                        )
                        Text("MENU ITEM ORDER & VISIBILITY", style = MaterialTheme.typography.titleSmall)
                        val editableEn = menuRoot.optJSONArray("items_en") ?: menuRoot.optJSONArray("items") ?: JSONArray()
                        val editableAr = menuRoot.optJSONArray("items_ar") ?: JSONArray()
                        val itemCount = maxOf(editableEn.length(), editableAr.length())
                        if (itemCount == 0) Text("এখনও কোনো Menu Item নেই। উপরের ফর্ম থেকে যোগ করুন।", style = MaterialTheme.typography.bodySmall)
                        for (itemIndex in 0 until itemCount) {
                            val itemEn = editableEn.optJSONObject(itemIndex) ?: JSONObject()
                            val itemAr = editableAr.optJSONObject(itemIndex) ?: JSONObject()
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${itemIndex + 1}. " + itemEn.optString("title").ifBlank { itemAr.optString("title", "Untitled") }, fontWeight = FontWeight.SemiBold)
                                    OutlinedTextField(
                                        value = itemEn.optString("icon_key", itemAr.optString("icon_key", "auto")),
                                        onValueChange = { value ->
                                            itemEn.put("icon_key", value.trim()); itemAr.put("icon_key", value.trim())
                                            editableEn.put(itemIndex, itemEn); editableAr.put(itemIndex, itemAr)
                                            editor = JSONObject(editor).put("items_en", editableEn).put("items_ar", editableAr).also { it.remove("items") }.toString(2)
                                        },
                                        label = { Text("Icon key (auto, person, passport, id, document, bell, settings, news, grid, flight)") },
                                        singleLine = true, modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        OutlinedButton(onClick = { uploadTarget = "service:$itemIndex"; imagePicker.launch("image/*") }, enabled = !uploadBusy) { Text("Upload service icon/image") }
                                        val serviceImage = itemEn.optString("icon_url", itemAr.optString("icon_url", ""))
                                        if (serviceImage.isNotBlank()) AsyncImage(model = serviceImage, contentDescription = "Service icon preview", modifier = Modifier.size(52.dp))
                                    }
                                    OutlinedTextField(
                                        value = itemEn.optString("icon_url", itemAr.optString("icon_url", "")),
                                        onValueChange = { value ->
                                            itemEn.put("icon_url", value.trim()); itemAr.put("icon_url", value.trim())
                                            editableEn.put(itemIndex, itemEn); editableAr.put(itemIndex, itemAr)
                                            editor = JSONObject(editor).put("items_en", editableEn).put("items_ar", editableAr).also { it.remove("items") }.toString(2)
                                        },
                                        label = { Text("Service icon/image URL") },
                                        singleLine = true, modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = itemEn.optString("button_color", itemAr.optString("button_color", "#FFFFFF")),
                                        onValueChange = { value ->
                                            itemEn.put("button_color", value.trim()); itemAr.put("button_color", value.trim())
                                            editableEn.put(itemIndex, itemEn); editableAr.put(itemIndex, itemAr)
                                            editor = JSONObject(editor).put("items_en", editableEn).put("items_ar", editableAr).also { it.remove("items") }.toString(2)
                                        },
                                        label = { Text("Button background color (HEX, e.g. #FFFFFF)") },
                                        singleLine = true, modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = itemEn.optString("text_color", itemAr.optString("text_color", "#1B2B24")),
                                        onValueChange = { value ->
                                            itemEn.put("text_color", value.trim()); itemAr.put("text_color", value.trim())
                                            editableEn.put(itemIndex, itemEn); editableAr.put(itemIndex, itemAr)
                                            editor = JSONObject(editor).put("items_en", editableEn).put("items_ar", editableAr).also { it.remove("items") }.toString(2)
                                        },
                                        label = { Text("Button text/icon color (HEX)") },
                                        singleLine = true, modifier = Modifier.fillMaxWidth()
                                    )
                                    Text("BUTTON SIZE", style = MaterialTheme.typography.labelLarge)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("small", "medium", "large").forEach { size ->
                                            OutlinedButton(onClick = {
                                                itemEn.put("button_size", size); itemAr.put("button_size", size)
                                                editableEn.put(itemIndex, itemEn); editableAr.put(itemIndex, itemAr)
                                                editor = JSONObject(editor).put("items_en", editableEn).put("items_ar", editableAr).also { it.remove("items") }.toString(2)
                                                status = "Button size: $size — Publish করুন।"
                                            }, modifier = Modifier.weight(1f)) {
                                                Text(if (itemEn.optString("button_size", "medium") == size) "✓ $size" else size)
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = itemEn.optString("button_layout", itemAr.optString("button_layout", "grid")),
                                        onValueChange = { value ->
                                            itemEn.put("button_layout", value.trim()); itemAr.put("button_layout", value.trim())
                                            editableEn.put(itemIndex, itemEn); editableAr.put(itemIndex, itemAr)
                                            editor = JSONObject(editor).put("items_en", editableEn).put("items_ar", editableAr).also { it.remove("items") }.toString(2)
                                        },
                                        label = { Text("Button layout (grid / list)") },
                                        singleLine = true, modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("Visible", modifier = Modifier.weight(1f))
                                        Checkbox(checked = itemEn.optBoolean("visible", itemAr.optBoolean("visible", true)), onCheckedChange = { visible ->
                                            itemEn.put("visible", visible); itemAr.put("visible", visible)
                                            editableEn.put(itemIndex, itemEn); editableAr.put(itemIndex, itemAr)
                                            val root = JSONObject(editor).put("items_en", editableEn).put("items_ar", editableAr)
                                            root.remove("items"); editor = root.toString(2)
                                        })
                                        TextButton(onClick = {
                                            if (itemIndex > 0) {
                                                val prevEn = editableEn.opt(itemIndex - 1); val prevAr = editableAr.opt(itemIndex - 1)
                                                editableEn.put(itemIndex - 1, itemEn); editableEn.put(itemIndex, prevEn)
                                                editableAr.put(itemIndex - 1, itemAr); editableAr.put(itemIndex, prevAr)
                                                val root = JSONObject(editor).put("items_en", editableEn).put("items_ar", editableAr)
                                                root.remove("items"); editor = root.toString(2)
                                            }
                                        }, enabled = itemIndex > 0) { Text("↑") }
                                        TextButton(onClick = {
                                            if (itemIndex < itemCount - 1) {
                                                val nextEn = editableEn.opt(itemIndex + 1); val nextAr = editableAr.opt(itemIndex + 1)
                                                editableEn.put(itemIndex + 1, itemEn); editableEn.put(itemIndex, nextEn)
                                                editableAr.put(itemIndex + 1, itemAr); editableAr.put(itemIndex, nextAr)
                                                val root = JSONObject(editor).put("items_en", editableEn).put("items_ar", editableAr)
                                                root.remove("items"); editor = root.toString(2)
                                            }
                                        }, enabled = itemIndex < itemCount - 1) { Text("↓") }
                                        TextButton(onClick = {
                                            val newEn = JSONArray(); val newAr = JSONArray()
                                            for (i in 0 until editableEn.length()) if (i != itemIndex) newEn.put(editableEn.opt(i))
                                            for (i in 0 until editableAr.length()) if (i != itemIndex) newAr.put(editableAr.opt(i))
                                            val root = JSONObject(editor).put("items_en", newEn).put("items_ar", newAr)
                                            root.remove("items"); editor = root.toString(2)
                                            status = "Menu item মুছে ফেলা হয়েছে। Publish করুন।"
                                        }) { Text("Delete") }
                                    }
                                }
                            }
                        }
                    }

                    if (section == "content") {
                        OutlinedButton(
                            onClick = {
                                try {
                                    val root = JSONObject(editor)
                                    val ui = root.optJSONObject("ui") ?: JSONObject()
                                    val defaults = JSONObject().apply {
                                        put("nav_home", "Home")
                                        put("nav_services", "Services")
                                        put("nav_updates", "Updates")
                                        put("nav_profile", "Profile")
                                        put("nav_settings", "Settings")
                                        put("header_tagline", "AVIATION SERVICES")
                                        put("header_welcome", "Welcome")
                                        put("header_workspace_description", "Your aviation service workspace")
                                        put("refresh_accessibility", "Refresh published data")
                                        put("logout_accessibility", "Sign out")
                                        put("home_welcome_prefix", "Welcome to")
                                        put("home_welcome_description", "Access your available aviation services in one place.")
                                        put("home_services_heading", "Quick services")
                                        put("home_updates_heading", "Published information")
                                        put("services_title", "Services")
                                        put("services_empty_title", "No services published")
                                        put("services_empty", "Add menu items in Generator and publish them.")
                                        put("updates_title", "Published information")
                                        put("updates_empty", "No published items yet. Add content in Generator.")
                                        put("profile_title", "Profile")
                                        put("profile_display_name", "Display name")
                                        put("profile_username", "Username")
                                        put("profile_id_number", "ID Number")
                                        put("profile_details_heading", "Personal Information")
                                        put("profile_view_digital_id", "View Digital ID")
                                        put("profile_digital_id", "Digital ID")
                                        put("profile_digital_id_missing", "Digital ID preview is generated automatically from profile information.")
                                    }
                                    if (!root.has("profile")) {
                                        root.put("profile", JSONObject()
                                            .put("name", "")
                                            .put("id_number", "")
                                            .put("profile_image_url", "")
                                            .put("details", JSONObject()))
                                    }
                                    val keys = defaults.keys()
                                    while (keys.hasNext()) {
                                        val key = keys.next()
                                        if (!ui.has(key)) ui.put(key, defaults.get(key))
                                    }
                                    root.put("ui", ui)
                                    val arabicUi = root.optJSONObject("ui_ar") ?: JSONObject()
                                    val arabicDefaults = JSONObject()
                                        .put("nav_home", "الرئيسية")
                                        .put("nav_services", "الخدمات")
                                        .put("nav_updates", "التحديثات")
                                        .put("nav_profile", "الملف الشخصي")
                                        .put("nav_settings", "الإعدادات")
                                        .put("header_tagline", "خدمات الطيران")
                                        .put("header_welcome", "مرحباً")
                                        .put("header_workspace_description", "مساحة خدمات الطيران الخاصة بك")
                                        .put("refresh_accessibility", "تحديث البيانات")
                                        .put("logout_accessibility", "تسجيل الخروج")
                                        .put("home_welcome_prefix", "مرحباً بك في")
                                        .put("home_welcome_description", "يمكنك الوصول إلى خدمات الطيران المتاحة في مكان واحد.")
                                        .put("home_services_heading", "الخدمات السريعة")
                                        .put("home_updates_heading", "المعلومات المنشورة")
                                        .put("services_title", "الخدمات")
                                        .put("services_empty_title", "لا توجد خدمات منشورة")
                                        .put("services_empty", "أضف عناصر القائمة من المولّد ثم انشرها.")
                                        .put("updates_title", "المعلومات المنشورة")
                                        .put("updates_empty", "لا توجد عناصر منشورة حالياً.")
                                        .put("profile_title", "الملف الشخصي")
                                        .put("profile_display_name", "الاسم الكامل")
                                        .put("profile_username", "اسم المستخدم")
                                        .put("profile_id_number", "رقم الهوية")
                                        .put("profile_details_heading", "المعلومات الشخصية")
                                        .put("profile_view_digital_id", "عرض الهوية الرقمية")
                                        .put("profile_digital_id", "الهوية الرقمية")
                                        .put("profile_digital_id_missing", "لم تتم إضافة صورة الهوية الرقمية.")
                                    val arabicKeys = arabicDefaults.keys()
                                    while (arabicKeys.hasNext()) {
                                        val key = arabicKeys.next()
                                        if (!arabicUi.has(key)) arabicUi.put(key, arabicDefaults.get(key))
                                    }
                                    arabicUi.put("username", arabicUi.optString("username", "اسم المستخدم"))
                                    arabicUi.put("password", arabicUi.optString("password", "كلمة المرور"))
                                    arabicUi.put("sign_in", arabicUi.optString("sign_in", "تسجيل الدخول"))
                                    arabicUi.put("language_title", arabicUi.optString("language_title", "اللغة"))
                                    arabicUi.put("language_arabic", arabicUi.optString("language_arabic", "العربية"))
                                    arabicUi.put("language_english", arabicUi.optString("language_english", "الإنجليزية"))
                                    arabicUi.put("language_note", arabicUi.optString("language_note", "يتم حفظ اللغة المختارة على هذا الجهاز."))
                                    arabicUi.put("Close", arabicUi.optString("Close", "إغلاق"))
                                    val englishUi = root.optJSONObject("ui_en") ?: JSONObject()
                                    englishUi.put("username", englishUi.optString("username", "Username"))
                                    englishUi.put("password", englishUi.optString("password", "Password"))
                                    englishUi.put("sign_in", englishUi.optString("sign_in", "Sign in"))
                                    englishUi.put("language_title", englishUi.optString("language_title", "Language"))
                                    englishUi.put("language_arabic", englishUi.optString("language_arabic", "Arabic"))
                                    englishUi.put("language_english", englishUi.optString("language_english", "English"))
                                    englishUi.put("language_note", englishUi.optString("language_note", "The selected language is saved on this device."))
                                    englishUi.put("Close", englishUi.optString("Close", "Close"))
                                    englishUi.put("digital_profile_subtitle", englishUi.optString("digital_profile_subtitle", "DIGITAL PROFILE • SAMPLE"))
                                    englishUi.put("digital_id_name_label", englishUi.optString("digital_id_name_label", "NAME"))
                                    englishUi.put("digital_id_number_label", englishUi.optString("digital_id_number_label", "ID NUMBER"))
                                    englishUi.put("digital_id_nationality_label", englishUi.optString("digital_id_nationality_label", "NATIONALITY"))
                                    englishUi.put("company_registration_label", englishUi.optString("company_registration_label", "COMPANY REGISTRATION NUMBER"))
                                    englishUi.put("digital_id_sample_notice", englishUi.optString("digital_id_sample_notice", "SAMPLE PREVIEW — NOT AN OFFICIAL ID"))
                                    arabicUi.put("digital_profile_subtitle", arabicUi.optString("digital_profile_subtitle", "ملف رقمي • نموذج"))
                                    arabicUi.put("digital_id_name_label", arabicUi.optString("digital_id_name_label", "الاسم"))
                                    arabicUi.put("digital_id_number_label", arabicUi.optString("digital_id_number_label", "رقم الهوية"))
                                    arabicUi.put("digital_id_nationality_label", arabicUi.optString("digital_id_nationality_label", "الجنسية"))
                                    arabicUi.put("company_registration_label", arabicUi.optString("company_registration_label", "رقم تسجيل الشركة"))
                                    arabicUi.put("digital_id_sample_notice", arabicUi.optString("digital_id_sample_notice", "معاينة تجريبية — ليست وثيقة حكومية رسمية"))
                                    root.put("ui_ar", arabicUi)
                                    root.put("ui_en", englishUi)
                                    editor = root.toString(2)
                                    status = "Editable UI text fields যোগ হয়েছে। নিজের মতো পরিবর্তন করে Publish করুন।"
                                } catch (e: Exception) {
                                    status = "Content JSON অবশ্যই Object হতে হবে: ${e.message}"
                                }
                            },
                            enabled = !loading,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Add Editable UI Text Fields") }
                    }

                    if (section == "content") {
                        val rootForSections = try { JSONObject(editor) } catch (_: Exception) { JSONObject() }
                        Text("PAGE CONTENT / محتوى الصفحات", style = MaterialTheme.typography.titleSmall)
                        Text("প্রতিটি পেজের Title, Description, Button Text দুই ভাষায় দিন। Sections JSON-এ key অনুযায়ী পেজের তথ্য রাখুন।", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            (rootForSections.optJSONObject("sections_en") ?: rootForSections.optJSONObject("sections") ?: JSONObject()).toString(2),
                            { updateLocalizedJson("sections_en", it, false) },
                            label = { Text("All page content — English (sections_en)") },
                            minLines = 4, modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            (rootForSections.optJSONObject("sections_ar") ?: JSONObject()).toString(2),
                            { updateLocalizedJson("sections_ar", it, false) },
                            label = { Text("محتوى جميع الصفحات — العربية (sections_ar)") },
                            minLines = 4, modifier = Modifier.fillMaxWidth()
                        )
                        Text("DEDICATED PROFILE DETAIL PAGES / صفحات تفاصيل الملف الشخصي", style = MaterialTheme.typography.titleSmall)
                        Text("""প্রতিটি পেজে items নামে Array দিন। প্রতিটি আইটেমে label_en, label_ar, value_en, value_ar ব্যবহার করুন। উদাহরণ: {"items":[{"label_en":"Visa Number","label_ar":"رقم التأشيرة","value_en":"12345","value_ar":"١٢٣٤٥"}]}""", style = MaterialTheme.typography.bodySmall)
                        val detailPageKeys = listOf("visa" to "My Visa / التأشيرة", "license" to "My Driving License / رخصة القيادة", "travel" to "My Travel Records / سجلات السفر", "work" to "Work Details / بيانات العمل", "sponsor" to "Sponsor Details / بيانات الكفيل", "insurance" to "Health Insurance / التأمين الصحي", "hajj" to "Hajj Details / تفاصيل الحج")
                        detailPageKeys.forEach { (pageKey, pageLabel) ->
                            val latestRoot = try { JSONObject(editor) } catch (_: Exception) { JSONObject() }
                            val enSections = latestRoot.optJSONObject("sections_en") ?: JSONObject()
                            val arSections = latestRoot.optJSONObject("sections_ar") ?: JSONObject()
                            Text(pageLabel, style = MaterialTheme.typography.titleSmall)
                            val enDraftKey = "en_" + pageKey
                            val arDraftKey = "ar_" + pageKey
                            val enDefault = (enSections.optJSONObject(pageKey) ?: JSONObject()).toString(2)
                            val arDefault = (arSections.optJSONObject(pageKey) ?: JSONObject()).toString(2)
                            OutlinedTextField(value = detailDrafts[enDraftKey] ?: enDefault, onValueChange = { raw ->
                                detailDrafts = detailDrafts + (enDraftKey to raw)
                                try {
                                    val parsed = JSONObject(raw)
                                    val root = JSONObject(editor)
                                    val sections = root.optJSONObject("sections_en") ?: JSONObject()
                                    sections.put(pageKey, parsed)
                                    root.put("sections_en", sections)
                                    editor = root.toString(2)
                                    detailDrafts = detailDrafts - enDraftKey
                                    status = "English page data updated. Publish করুন।"
                                } catch (_: Exception) { status = "JSON সম্পূর্ণ হলে Object হিসেবে Validate হবে।" }
                            }, label = { Text("English data — " + pageKey) }, minLines = 3, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = detailDrafts[arDraftKey] ?: arDefault, onValueChange = { raw ->
                                detailDrafts = detailDrafts + (arDraftKey to raw)
                                try {
                                    val parsed = JSONObject(raw)
                                    val root = JSONObject(editor)
                                    val sections = root.optJSONObject("sections_ar") ?: JSONObject()
                                    sections.put(pageKey, parsed)
                                    root.put("sections_ar", sections)
                                    editor = root.toString(2)
                                    detailDrafts = detailDrafts - arDraftKey
                                    status = "Arabic page data updated. Publish করুন।"
                                } catch (_: Exception) { status = "JSON সম্পূর্ণ হলে Object হিসেবে Validate হবে।" }
                            }, label = { Text("البيانات العربية — " + pageKey) }, minLines = 3, modifier = Modifier.fillMaxWidth())
                        }
                        val profileEditor = try { JSONObject(editor).optJSONObject("profile") ?: JSONObject() } catch (_: Exception) { JSONObject() }
                        Text("BILINGUAL UI TEXT / النصوص باللغتين", style = MaterialTheme.typography.titleSmall)
                        val bilingualRoot = try { JSONObject(editor) } catch (_: Exception) { JSONObject() }
                        OutlinedTextField((bilingualRoot.optJSONObject("ui_en") ?: JSONObject()).toString(2), { value ->
                            try { val root = JSONObject(editor); val parsed = JSONObject(value); root.put("ui_en", parsed); editor = root.toString(2) } catch (_: Exception) { status = "English UI JSON ভুল" }
                        }, label = { Text("All app text — English (ui_en)") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField((bilingualRoot.optJSONObject("ui_ar") ?: JSONObject()).toString(2), { value ->
                            try { val root = JSONObject(editor); val parsed = JSONObject(value); root.put("ui_ar", parsed); editor = root.toString(2) } catch (_: Exception) { status = "Arabic UI JSON ভুল" }
                        }, label = { Text("جميع نصوص التطبيق — العربية (ui_ar)") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                        Text("PROFILE & DIGITAL ID EDITOR", style = MaterialTheme.typography.titleSmall)
                        Text("নিচের ঘরগুলো পরিবর্তন করলে Content JSON-ও স্বয়ংক্রিয়ভাবে আপডেট হবে।", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(profileEditor.optString("name", ""), { updateProfileField("name", it) }, label = { Text("Profile Name") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(profileEditor.optString("name_en", ""), { updateProfileField("name_en", it) }, label = { Text("Profile Name (English)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(profileEditor.optString("name_ar", ""), { updateProfileField("name_ar", it) }, label = { Text("الاسم الشخصي (العربية)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(profileEditor.optString("id_number", ""), { updateProfileField("id_number", it) }, label = { Text("ID Number") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(profileEditor.optString("profile_image_url", ""), { updateProfileField("profile_image_url", it) }, label = { Text("Profile Image URL") }, modifier = Modifier.fillMaxWidth())
                        OutlinedButton(onClick = { uploadTarget = "profile"; imagePicker.launch("image/*") }, enabled = !uploadBusy) { Text("ফোন থেকে Profile ছবি Upload") }
                        if (profileEditor.optString("profile_image_url").isNotBlank()) AsyncImage(model = profileEditor.optString("profile_image_url"), contentDescription = "Profile photo preview", modifier = Modifier.size(104.dp))
                        Text("Digital ID কার্ড Profile Name, ID Number, Profile Photo এবং Resident ID তথ্য থেকে স্বয়ংক্রিয়ভাবে তৈরি হবে। আলাদা কার্ডের ছবি Upload করতে হবে না।", style = MaterialTheme.typography.bodySmall)
                        Text("PROFILE PAGE DESIGN / تصميم صفحة الملف الشخصي", style = MaterialTheme.typography.titleSmall)
                        Text("Profile, Passport, Resident ID ও Digital ID Card-এর রং ও প্রদর্শন নিয়ন্ত্রণ করুন।", style = MaterialTheme.typography.bodySmall)
                        val profileSettings = try { JSONObject(editor).optJSONObject("profile_settings") ?: JSONObject() } catch (_: Exception) { JSONObject() }
                        listOf(
                            "background_color" to "Profile page background HEX",
                            "profile_card_color" to "Profile header card HEX",
                            "document_card_color" to "Passport / Resident ID card HEX",
                            "document_header_color" to "Document card header HEX",
                            "digital_id_color" to "Digital ID card HEX"
                        ).forEach { (key, label) ->
                            OutlinedTextField(
                                value = profileSettings.optString(key),
                                onValueChange = { value ->
                                    val root = JSONObject(editor)
                                    val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                                    settings.put(key, value.trim()); root.put("profile_settings", settings)
                                    editor = root.toString(2)
                                },
                                label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth()
                            )
                        }
                        listOf(
                            "profile_text_color" to "Profile name / ID text color",
                            "profile_subtitle_color" to "Profile username text color",
                            "document_text_color" to "Passport / Resident ID text color",
                            "digital_id_text_color" to "Digital ID text color"
                        ).forEach { (key, label) ->
                            OutlinedTextField(
                                value = profileSettings.optString(key),
                                onValueChange = { value ->
                                    val root = JSONObject(editor)
                                    val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                                    settings.put(key, value.trim()); root.put("profile_settings", settings)
                                    editor = root.toString(2)
                                },
                                label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth()
                            )
                        }
                        listOf(
                            "show_profile_photo" to "Show Profile Photo",
                            "show_profile_username" to "Show Username",
                            "show_profile_id_number" to "Show ID Number in Header"
                        ).forEach { (key, label) ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = profileSettings.optBoolean(key, true), onCheckedChange = { checked ->
                                    val root = JSONObject(editor)
                                    val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                                    settings.put(key, checked); root.put("profile_settings", settings)
                                    editor = root.toString(2)
                                })
                                Text(label)
                            }
                        }
                        Text("PROFILE SIZE / CORNER / ALIGNMENT", style = MaterialTheme.typography.titleSmall)
                        listOf(
                            "profile_card_radius" to "Profile header corner radius (dp)",
                            "profile_card_padding" to "Profile header inner padding (dp)",
                            "profile_photo_size" to "Profile photo size (dp)",
                            "profile_name_size" to "Profile name text size (sp)",
                            "document_card_radius" to "Document card corner radius (dp)",
                            "document_card_padding" to "Document card inner padding (dp)",
                            "digital_id_radius" to "Digital ID corner radius (dp)",
                            "digital_id_padding" to "Digital ID inner padding (dp)"
                        ).forEach { (key, label) ->
                            OutlinedTextField(value = profileSettings.optString(key), onValueChange = { value ->
                                val root = JSONObject(editor)
                                val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                                settings.put(key, value.filter { it.isDigit() }); root.put("profile_settings", settings)
                                editor = root.toString(2)
                            }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        Text("PROFILE WIDTH / HEIGHT / DOCUMENT LAYOUT", style = MaterialTheme.typography.titleSmall)
                        listOf(
                            "profile_card_width" to "Profile header width (%)",
                            "profile_card_min_height" to "Profile header minimum height (dp)",
                            "document_card_width" to "Passport / Resident ID width (%)",
                            "document_image_height" to "Resident ID image height (dp)",
                            "digital_id_width" to "Digital ID width (%)"
                        ).forEach { (key, label) ->
                            OutlinedTextField(value = profileSettings.optString(key), onValueChange = { value ->
                                val root = JSONObject(editor)
                                val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                                settings.put(key, value.filter { it.isDigit() }); root.put("profile_settings", settings)
                                editor = root.toString(2)
                            }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        Text("PERSONAL INFORMATION CARD", style = MaterialTheme.typography.titleSmall)
                        listOf(
                            "details_card_radius" to "Personal info card corner radius (dp)",
                            "details_card_padding" to "Personal info card inner padding (dp)",
                            "details_row_spacing" to "Personal info card vertical gap (dp)"
                        ).forEach { (key, label) ->
                            OutlinedTextField(value = profileSettings.optString(key), onValueChange = { value ->
                                val root = JSONObject(editor)
                                val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                                settings.put(key, value.filter { it.isDigit() }); root.put("profile_settings", settings)
                                editor = root.toString(2)
                            }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        OutlinedTextField(value = profileSettings.optString("details_card_color", "#FFFFFF"), onValueChange = { value ->
                            val root = JSONObject(editor)
                            val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                            settings.put("details_card_color", value.trim()); root.put("profile_settings", settings)
                            editor = root.toString(2)
                        }, label = { Text("Personal info card color (hex)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = profileSettings.optString("details_field_alignment", "start"), onValueChange = { value ->
                            val root = JSONObject(editor)
                            val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                            settings.put("details_field_alignment", value.trim().lowercase()); root.put("profile_settings", settings)
                            editor = root.toString(2)
                        }, label = { Text("Personal info text alignment (start/center/end)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = profileSettings.optBoolean("show_profile_detail_icons", true), onCheckedChange = { checked ->
                                val root = JSONObject(editor)
                                val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                                settings.put("show_profile_detail_icons", checked); root.put("profile_settings", settings)
                                editor = root.toString(2)
                            })
                            Text("Show personal info icons")
                        }
                        Text("PROFILE / DOCUMENT SPACING", style = MaterialTheme.typography.titleSmall)
                        listOf(
                            "profile_section_spacing" to "Profile section gap (dp)",
                            "profile_photo_name_spacing" to "Photo to name gap (dp)",
                            "profile_name_id_spacing" to "Name to ID gap (dp)",
                            "document_row_spacing" to "Document row gap (dp)",
                            "document_column_spacing" to "Document column gap (dp)",
                            "document_label_value_spacing" to "Document label to value gap (dp)"
                        ).forEach { (key, label) ->
                            OutlinedTextField(value = profileSettings.optString(key), onValueChange = { value ->
                                val root = JSONObject(editor)
                                val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                                settings.put(key, value.filter { it.isDigit() }); root.put("profile_settings", settings)
                                editor = root.toString(2)
                            }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        listOf(
                            "document_field_columns" to "Document data columns (1 / 2 / 3)"
                        ).forEach { (key, label) ->
                            OutlinedTextField(value = profileSettings.optString(key, "2"), onValueChange = { value ->
                                val root = JSONObject(editor)
                                val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                                settings.put(key, value.filter { it.isDigit() }); root.put("profile_settings", settings)
                                editor = root.toString(2)
                            }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        listOf(
                            "profile_content_alignment" to "Profile content alignment (start/center/end)",
                            "profile_photo_alignment" to "Profile photo alignment (start/center/end)",
                            "document_card_alignment" to "Document card position (start/center/end)",
                            "document_field_alignment" to "Document field alignment (start/center/end)"
                        ).forEach { (key, label) ->
                            OutlinedTextField(value = profileSettings.optString(key, "center"), onValueChange = { value ->
                                val root = JSONObject(editor)
                                val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                                settings.put(key, value.trim().lowercase()); root.put("profile_settings", settings)
                                editor = root.toString(2)
                            }, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        OutlinedTextField(
                            value = profileSettings.optString("section_order", "passport,resident_id,details,digital_id"),
                            onValueChange = { value ->
                                val root = JSONObject(editor)
                                val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                                settings.put("section_order", value.trim()); root.put("profile_settings", settings)
                                editor = root.toString(2)
                            },
                            label = { Text("Section order (passport,resident_id,details,digital_id)") },
                            supportingText = { Text("কমা দিয়ে ক্রম লিখুন। যেমন: digital_id,passport,resident_id,details") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        listOf(
                            "show_passport" to "Show Passport Card",
                            "show_resident_id" to "Show Resident ID Card",
                            "show_digital_id" to "Show Digital ID Card",
                            "show_profile_details" to "Show Personal Information"
                        ).forEach { (key, label) ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = profileSettings.optBoolean(key, true), onCheckedChange = { checked ->
                                    val root = JSONObject(editor)
                                    val settings = root.optJSONObject("profile_settings") ?: JSONObject()
                                    settings.put(key, checked); root.put("profile_settings", settings)
                                    editor = root.toString(2)
                                })
                                Text(label)
                            }
                        }
                        Text("COMPANY DETAILS / بيانات الشركة", style = MaterialTheme.typography.titleSmall)
                        val companyEditor = try { JSONObject(editor).optJSONObject("company") ?: JSONObject() } catch (_: Exception) { JSONObject() }
                        OutlinedTextField(companyEditor.optString("name_en"), { updateCompanyField("name_en", it) }, label = { Text("Company Name (English)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(companyEditor.optString("name_ar"), { updateCompanyField("name_ar", it) }, label = { Text("اسم الشركة (العربية)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(companyEditor.optString("registration_number"), { updateCompanyField("registration_number", it) }, label = { Text("Company Registration Number / رقم تسجيل الشركة") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(companyEditor.optString("registration_number_ar"), { updateCompanyField("registration_number_ar", it) }, label = { Text("رقم تسجيل الشركة (Arabic)") }, modifier = Modifier.fillMaxWidth())
                        if (uploadStatus.isNotBlank()) Text(uploadStatus, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField((profileEditor.optJSONObject("details") ?: JSONObject()).toString(2), { updateProfileDetails(it) }, label = { Text("Other Profile Details (JSON Object)") }, minLines = 4, modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp))
                        Text("MY PASSPORT", style = MaterialTheme.typography.titleSmall)
                        val passportEditor = try { JSONObject(editor).optJSONObject("passport") ?: JSONObject() } catch (_: Exception) { JSONObject() }
                        OutlinedTextField(passportEditor.optString("number", ""), { updateDocumentField("passport", "number", it) }, label = { Text("Passport Number") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("number_en", ""), { updateDocumentField("passport", "number_en", it) }, label = { Text("Number (English)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("number_ar", ""), { updateDocumentField("passport", "number_ar", it) }, label = { Text("رقم جواز السفر (Arabic)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("name", ""), { updateDocumentField("passport", "name", it) }, label = { Text("Passport Name") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("name_en", ""), { updateDocumentField("passport", "name_en", it) }, label = { Text("Name (English)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("name_ar", ""), { updateDocumentField("passport", "name_ar", it) }, label = { Text("اسم حامل جواز السفر (Arabic)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("issue_date", ""), { updateDocumentField("passport", "issue_date", it) }, label = { Text("Passport Issue Date") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("issue_date_en", ""), { updateDocumentField("passport", "issue_date_en", it) }, label = { Text("Issue date (English)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("issue_date_ar", ""), { updateDocumentField("passport", "issue_date_ar", it) }, label = { Text("تاريخ إصدار جواز السفر (Arabic)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("expiry_date", ""), { updateDocumentField("passport", "expiry_date", it) }, label = { Text("Passport Expiry Date") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("expiry_date_en", ""), { updateDocumentField("passport", "expiry_date_en", it) }, label = { Text("Expiry date (English)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("expiry_date_ar", ""), { updateDocumentField("passport", "expiry_date_ar", it) }, label = { Text("تاريخ انتهاء جواز السفر (Arabic)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("nationality", ""), { updateDocumentField("passport", "nationality", it) }, label = { Text("Passport Nationality") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("nationality_en", ""), { updateDocumentField("passport", "nationality_en", it) }, label = { Text("Nationality (English)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(passportEditor.optString("nationality_ar", ""), { updateDocumentField("passport", "nationality_ar", it) }, label = { Text("الجنسية (Arabic)") }, modifier = Modifier.fillMaxWidth())
                        Divider()
                        Text("MY RESIDENT ID", style = MaterialTheme.typography.titleSmall)
                        val residentEditor = try { JSONObject(editor).optJSONObject("resident_id") ?: JSONObject() } catch (_: Exception) { JSONObject() }
                        OutlinedTextField(residentEditor.optString("number", ""), { updateDocumentField("resident_id", "number", it) }, label = { Text("Resident ID Number") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("number_en", ""), { updateDocumentField("resident_id", "number_en", it) }, label = { Text("Resident ID Number (English)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("number_ar", ""), { updateDocumentField("resident_id", "number_ar", it) }, label = { Text("رقم هوية المقيم") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("name", ""), { updateDocumentField("resident_id", "name", it) }, label = { Text("Resident ID Name") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("name_en", ""), { updateDocumentField("resident_id", "name_en", it) }, label = { Text("Name (English)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("name_ar", ""), { updateDocumentField("resident_id", "name_ar", it) }, label = { Text("الاسم (العربية)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("issue_date", ""), { updateDocumentField("resident_id", "issue_date", it) }, label = { Text("Resident ID Issue Date") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("issue_date_en", ""), { updateDocumentField("resident_id", "issue_date_en", it) }, label = { Text("Issue Date (English)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("issue_date_ar", ""), { updateDocumentField("resident_id", "issue_date_ar", it) }, label = { Text("تاريخ الإصدار") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("expiry_date", ""), { updateDocumentField("resident_id", "expiry_date", it) }, label = { Text("Resident ID Expiry Date") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("expiry_date_en", ""), { updateDocumentField("resident_id", "expiry_date_en", it) }, label = { Text("Expiry Date (English)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("expiry_date_ar", ""), { updateDocumentField("resident_id", "expiry_date_ar", it) }, label = { Text("تاريخ الانتهاء") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("nationality", ""), { updateDocumentField("resident_id", "nationality", it) }, label = { Text("Resident ID Nationality") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("nationality_en", ""), { updateDocumentField("resident_id", "nationality_en", it) }, label = { Text("Nationality (English)") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("nationality_ar", ""), { updateDocumentField("resident_id", "nationality_ar", it) }, label = { Text("الجنسية") }, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(residentEditor.optString("image_url", ""), { updateDocumentField("resident_id", "image_url", it) }, label = { Text("Resident ID Image URL") }, modifier = Modifier.fillMaxWidth())
                        OutlinedButton(onClick = { uploadTarget = "resident_id"; imagePicker.launch("image/*") }, enabled = !uploadBusy) { Text("ফোন থেকে Resident ID ছবি Upload") }
                        if (residentEditor.optString("image_url").isNotBlank()) AsyncImage(model = residentEditor.optString("image_url"), contentDescription = "Resident ID preview", modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp))
                        Divider()
                    }

                    Text(if (section == "content") "Content JSON (Object অথবা Array)" else if (section == "menu") "Menu JSON (Object অথবা Array)" else "অতিরিক্ত Design JSON")
                    OutlinedTextField(
                        value = editor, onValueChange = { editor = it },
                        label = { Text("$section JSON") }, minLines = 10,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            try { editor = prettyJson(editor); status = "JSON সঠিকভাবে Format হয়েছে" }
                            catch (e: Exception) { status = "JSON ভুল: ${e.message}" }
                        }, modifier = Modifier.weight(1f)) { Text("Format / Validate") }
                        OutlinedButton(onClick = {
                            editor = lastLoaded
                            status = "সর্বশেষ Load করা JSON ফিরিয়ে আনা হয়েছে"
                        }, enabled = !loading, modifier = Modifier.weight(1f)) { Text("Undo JSON") }
                    }
                    Button(onClick = { publishSection() }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                        Text("Publish $section")
                    }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("APP BUILD", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("এখান থেকে APK Build শুরু হবে। Build Access Key আলাদা; Admin Key নয়।", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = buildKey, onValueChange = { buildKey = it },
                        label = { Text("Generator Build Access Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(), singleLine = true
                    )
                    Button(
                        onClick = {
                            if (buildKey.isBlank()) { buildStatus = "Build Access Key দিন"; return@Button }
                            buildBusy = true
                            buildStatus = "APK Build request পাঠানো হচ্ছে..."
                            val appName = designName.trim().ifBlank { "AV Aviation" }
                            thread {
                                try {
                                    val result = startApkBuild(appName, buildKey.trim())
                                    activity.runOnUiThread {
                                        buildBusy = false
                                        buildStatus = "Build request accepted: $result"
                                    }
                                } catch (e: Exception) {
                                    activity.runOnUiThread {
                                        buildBusy = false
                                        buildStatus = "Build failed: ${e.message}"
                                    }
                                }
                            }
                        },
                        enabled = !buildBusy && buildKey.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (buildBusy) "Building..." else "Build APK") }
                    OutlinedButton(
                        onClick = {
                            mainAppBuildBusy = true
                            mainAppBuildStatus = "ডিজাইন, App Name ও Logo Publish করে APK Build করা হচ্ছে..."
                            val latestDesign = JSONObject(editor).apply {
                                put("app_name", designName.trim().ifBlank { "AV Aviation" })
                                put("primary_color", primaryColor.trim())
                                put("secondary_color", secondaryColor.trim())
                                put("background_color", backgroundColor.trim())
                                put("surface_color", surfaceColor.trim())
                                put("text_color", textColor.trim())
                                put("font_family", fontFamily.trim())
                                put("font_size", fontSize.trim())
                                put("logo_asset", logoAsset.trim())
                                put("icon_asset", iconAsset.trim())
                                put("login_logo_size", loginLogoSize.trim())
                                put("login_title_size", loginTitleSize.trim())
                                put("login_content_padding", loginContentPadding.trim())
                                put("login_button_height", loginButtonHeight.trim())
                                val allowedTabs = listOf("Home", "Services", "Family", "Worker", "Other")
                                val orderedTabs = navOrder.split(",").map { it.trim() }.filter { it in allowedTabs }.distinct()
                                put("nav_order", JSONArray(orderedTabs + allowedTabs.filter { it !in orderedTabs }))
                                put("nav_visibility", JSONArray(navVisible.ifEmpty { setOf("Home") }.toList()))
                                put("show_header_logo", showHeaderLogo)
                                put("show_refresh_button", showRefreshButton)
                                put("show_logout_button", showLogoutButton)
                            }
                            val publishBody = JSONObject().put("key", "design").put("data", latestDesign).toString()
                            thread {
                                try {
                                    api("/api/admin/published-data", "PUT", publishBody)
                                    val result = api("/api/build-main-app", "POST", "{}")
                                    activity.runOnUiThread {
                                        mainAppBuildBusy = false
                                        mainAppBuildStatus = "Design ও App Name Publish হয়েছে। " + result
                                    }
                                } catch (e: Exception) {
                                    activity.runOnUiThread {
                                        mainAppBuildBusy = false
                                        mainAppBuildStatus = "Main app build failed: ${e.message}"
                                    }
                                }
                            }
                        },
                        enabled = !mainAppBuildBusy && adminKey.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (mainAppBuildBusy) "Main App Building..." else "Build Main AV Aviation APK") }
                    if (mainAppBuildBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (mainAppBuildStatus.isNotBlank()) Text(mainAppBuildStatus, style = MaterialTheme.typography.bodySmall)
                    if (buildBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (buildStatus.isNotBlank()) Text(buildStatus, style = MaterialTheme.typography.bodySmall)
                }
            }

            OutlinedButton(onClick = {
                loggedIn = false; adminKey = ""; usersRaw = ""; editor = "{}"; lastLoaded = "{}"
                selectedId = 0; status = "Logout হয়েছে"
            }, modifier = Modifier.fillMaxWidth()) { Text("Logout") }
        }

        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(status, style = MaterialTheme.typography.bodyMedium)
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("User Delete করবেন?") },
            text = { Text("এই User এবং তার Login Session মুছে যাবে।") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; deleteUser() }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}
