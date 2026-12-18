package com.ava.generator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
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
    var designName by remember { mutableStateOf("") }
    var primaryColor by remember { mutableStateOf("#1565C0") }
    var secondaryColor by remember { mutableStateOf("#0D47A1") }
    var backgroundColor by remember { mutableStateOf("#FFFFFF") }
    var textColor by remember { mutableStateOf("#202124") }
    var fontFamily by remember { mutableStateOf("default") }
    var fontSize by remember { mutableStateOf("14") }

    fun api(path: String, method: String = "GET", body: String? = null, key: String = adminKey): String {
        val conn = (URL(API_BASE + path).openConnection() as HttpURLConnection)
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15000
            conn.readTimeout = 25000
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
        } finally {
            conn.disconnect()
        }
    }

    fun runApi(path: String, method: String = "GET", body: String? = null,
               success: String, done: (String) -> Unit = {}) {
        loading = true
        status = "অনুগ্রহ করে অপেক্ষা করুন..."
        thread {
            try {
                val result = api(path, method, body)
                activity.runOnUiThread {
                    done(result)
                    status = success
                    loading = false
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
        runApi("/api/admin/users$suffix", success = "ব্যবহারকারীর তালিকা লোড হয়েছে") {
            usersRaw = it
        }
    }

    fun loadSection() {
        runApi("/api/admin/published-data?key=$section", success = "$section তথ্য লোড হয়েছে") {
            val root = JSONObject(it)
            val data = root.optJSONObject("data") ?: JSONObject()
            editor = data.toString(2)
            if (section == "design") {
                designName = data.optString("app_name", "")
                primaryColor = data.optString("primary_color", "#1565C0")
                secondaryColor = data.optString("secondary_color", "#0D47A1")
                backgroundColor = data.optString("background_color", "#FFFFFF")
                textColor = data.optString("text_color", "#202124")
                fontFamily = data.optString("font_family", "default")
                fontSize = data.optString("font_size", "14")
            }
        }
    }

    fun publishSection() {
        try {
            val data = if (section == "design") {
                JSONObject(editor).apply {
                    put("app_name", designName.trim())
                    put("primary_color", primaryColor.trim())
                    put("secondary_color", secondaryColor.trim())
                    put("background_color", backgroundColor.trim())
                    put("text_color", textColor.trim())
                    put("font_family", fontFamily.trim())
                    put("font_size", fontSize.trim())
                }
            } else {
                val parsed = JSONTokener(editor).nextValue()
                if (parsed !is JSONObject && parsed !is org.json.JSONArray)
                    throw Exception("JSON Object অথবা Array দিন")
                JSONObject().put("_wrapped", parsed).let {
                    // Published API expects data as a JSON object or array.
                    it.opt("_wrapped")
                }
            }
            val body = JSONObject().put("key", section).put("data", data).toString()
            runApi("/api/admin/published-data", "PUT", body,
                "$section তথ্য Publish হয়েছে") { loadSection() }
        } catch (e: Exception) {
            status = "তথ্য/JSON ভুল: ${e.message}"
        }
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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("AV Aviation Generator", style = MaterialTheme.typography.headlineSmall)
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
            Text("USER MANAGEMENT", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = search, onValueChange = { search = it },
                label = { Text("Username বা নাম দিয়ে Search") },
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { loadUsers() }, enabled = !loading) { Text("Search / Load Users") }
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
                    OutlinedButton(
                        onClick = {
                            selectedId = id; username = un; displayName = nm
                            active = on; password = ""; status = "User নির্বাচিত"
                        }, modifier = Modifier.fillMaxWidth()
                    ) { Text("#$id  $nm ($un) - ${if (on) "Active" else "Inactive"}") }
                }
            } else if (usersRaw.isNotBlank()) Text(usersRaw)

            Text(if (selectedId == 0) "Create User" else "Edit User #$selectedId",
                style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = username, onValueChange = { username = it }, label = { Text("Username") },
                enabled = selectedId == 0, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = displayName, onValueChange = { displayName = it },
                label = { Text("Display Name") }, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = password, onValueChange = { password = it },
                label = { Text(if (selectedId == 0) "Password (minimum 8)" else "New Password (optional)") },
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()
            )
            if (selectedId != 0) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("User Active")
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = active, onCheckedChange = { active = it })
                }
            }
            Button(onClick = { saveUser() }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                Text(if (selectedId == 0) "Create User" else "Update User")
            }
            if (selectedId != 0) {
                OutlinedButton(onClick = { confirmDelete = true }, enabled = !loading,
                    modifier = Modifier.fillMaxWidth()) { Text("Delete User") }
            }

            HorizontalDivider()
            Text("APP CONTENT & DESIGN EDITOR", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("design", "content", "menu").forEach { key ->
                    FilterChip(selected = section == key, onClick = {
                        section = key; editor = "{}"; status = "$key নির্বাচন হয়েছে; Load Data চাপুন"
                    }, label = { Text(key.uppercase()) })
                }
            }
            Button(onClick = { loadSection() }, enabled = !loading,
                modifier = Modifier.fillMaxWidth()) { Text("Load $section Data") }

            if (section == "design") {
                Text("ডিজাইন সেটিংস (Worker API-তে অনুমোদিত ফিল্ড)")
                OutlinedTextField(designName, { designName = it }, label = { Text("App Name") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(primaryColor, { primaryColor = it }, label = { Text("Primary Color (#RRGGBB)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(secondaryColor, { secondaryColor = it }, label = { Text("Secondary Color") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(backgroundColor, { backgroundColor = it }, label = { Text("Background Color") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(textColor, { textColor = it }, label = { Text("Text Color") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(fontFamily, { fontFamily = it }, label = { Text("Font Family") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(fontSize, { fontSize = it }, label = { Text("Font Size") }, modifier = Modifier.fillMaxWidth())
            }

            Text(if (section == "content") "সব Content JSON" else if (section == "menu") "Menu JSON" else "অতিরিক্ত Design JSON")
            OutlinedTextField(
                value = editor, onValueChange = { editor = it },
                label = { Text("$section JSON") }, minLines = 10,
                modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp)
            )
            Button(onClick = { publishSection() }, enabled = !loading,
                modifier = Modifier.fillMaxWidth()) { Text("Publish $section") }

            HorizontalDivider()
            OutlinedButton(onClick = {
                loggedIn = false; adminKey = ""; usersRaw = ""; editor = "{}"
                selectedId = 0; status = "Logout হয়েছে"
            }, modifier = Modifier.fillMaxWidth()) { Text("Logout") }
        }

        if (loading) CircularProgressIndicator()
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
