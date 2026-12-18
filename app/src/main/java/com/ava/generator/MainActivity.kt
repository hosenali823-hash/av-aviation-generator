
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
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GeneratorScreen() }
    }
}

@Composable
fun GeneratorScreen() {
    val activity = LocalContext.current as ComponentActivity

    var adminKey by remember { mutableStateOf("") }
    var adminVerified by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Generator Admin Key দিয়ে প্রবেশ করুন") }
    var loading by remember { mutableStateOf(false) }

    var users by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf(0) }
    var username by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(true) }

    var section by remember { mutableStateOf("design") }
    var publishedJson by remember { mutableStateOf("{}") }
    var deleteDialog by remember { mutableStateOf(false) }

    val baseUrl =
        "https://av-aviation-generator.hosenali823.workers.dev"

    fun request(
        path: String,
        method: String = "GET",
        body: String? = null
    ): String {
        val connection =
            URL(baseUrl + path).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = method
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            connection.doInput = true

            connection.setRequestProperty(
                "Content-Type", "application/json"
            )
            connection.setRequestProperty(
                "X-Generator-Admin-Key", adminKey
            )

            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use {
                    it.write(body.toByteArray(Charsets.UTF_8))
                }
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader()?.use {
                it.readText()
            } ?: ""

            if (code !in 200..299) {
                throw Exception("HTTP $code: $response")
            }

            return response
        } finally {
            connection.disconnect()
        }
    }

    fun perform(
        path: String,
        method: String = "GET",
        body: String? = null,
        successMessage: String,
        onSuccess: (String) -> Unit = {}
    ) {
        loading = true
        status = "অনুগ্রহ করে অপেক্ষা করুন..."

        thread {
            try {
                val result = request(path, method, body)

                activity.runOnUiThread {
                    onSuccess(result)
                    status = successMessage
                    loading = false
                }
            } catch (e: Exception) {
                activity.runOnUiThread {
                    status = "Error: ${e.message}"
                    loading = false
                }
            }
        }
    }

    fun loadUsers() {
        perform(
            path = "/api/admin/users",
            successMessage = "Users তালিকা লোড হয়েছে"
        ) {
            users = it
        }
    }

    fun loadPublished() {
        perform(
            path = "/api/admin/published-data?key=$section",
            successMessage = "$section Data লোড হয়েছে"
        ) {
            val json = JSONObject(it)
            val data = json.opt("data")
            publishedJson = data?.toString(2) ?: "{}"
        }
    }

    fun savePublished() {
        try {
            val data = JSONTokener(publishedJson).nextValue()
            val body = JSONObject()
                .put("key", section)
                .put("data", data)
                .toString()

            perform(
                path = "/api/admin/published-data",
                method = "PUT",
                body = body,
                successMessage = "$section Data Publish হয়েছে"
            )
        } catch (e: Exception) {
            status = "JSON Error: ${e.message}"
        }
    }

    fun saveUser() {
        if (displayName.isBlank()) {
            status = "Display Name লিখুন"
            return
        }

        if (selectedId == 0) {
            if (username.isBlank() || password.isBlank()) {
                status = "Username ও Password লিখুন"
                return
            }

            val body = JSONObject()
                .put("username", username.trim())
                .put("password", password)
                .put("display_name", displayName.trim())
                .toString()

            perform(
                path = "/api/admin/users",
                method = "POST",
                body = body,
                successMessage = "নতুন User তৈরি হয়েছে"
            ) {
                selectedId = 0
                username = ""
                displayName = ""
                password = ""
                loadUsers()
            }
        } else {
            val body = JSONObject()
                .put("id", selectedId)
                .put("display_name", displayName.trim())
                .put("active", active)
                .apply {
                    if (password.isNotBlank()) {
                        put("password", password)
                    }
                }
                .toString()

            perform(
                path = "/api/admin/users",
                method = "PATCH",
                body = body,
                successMessage = "User Update হয়েছে"
            ) {
                password = ""
                loadUsers()
            }
        }
    }

    fun deleteUser() {
        val body = JSONObject()
            .put("id", selectedId)
            .toString()

        perform(
            path = "/api/admin/users",
            method = "DELETE",
            body = body,
            successMessage = "User Delete হয়েছে"
        ) {
            selectedId = 0
            username = ""
            displayName = ""
            password = ""
            loadUsers()
        }
    }

    MaterialTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "AV Aviation Generator",
                style = MaterialTheme.typography.headlineSmall
            )

            if (!adminVerified) {
                OutlinedTextField(
                    value = adminKey,
                    onValueChange = { adminKey = it },
                    label = { Text("Generator Admin Key") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Button(
                    enabled = !loading && adminKey.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val enteredKey = adminKey.trim()

                        loading = true
                        status = "Admin Access যাচাই হচ্ছে..."

                        thread {
                            try {
                                val result = request(
                                    "/api/admin/check",
                                    "POST",
                                    "{}"
                                )
                                val json = JSONObject(result)

                                if (!json.optBoolean("success")) {
                                    throw Exception("Admin authentication failed")
                                }

                                activity.runOnUiThread {
                                    adminKey = enteredKey
                                    adminVerified = true
                                    status = "Admin Access সফল হয়েছে"
                                    loading = false
                                }
                            } catch (e: Exception) {
                                activity.runOnUiThread {
                                    status = "Access Error: ${e.message}"
                                    loading = false
                                }
                            }
                        }
                    }
                ) {
                    Text("Admin Login")
                }
            } else {
                Text(
                    "Admin Dashboard",
                    style = MaterialTheme.typography.titleLarge
                )

                Text("USER MANAGEMENT",
                    style = MaterialTheme.typography.titleMedium)

                Button(
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { loadUsers() }
                ) {
                    Text("Load Generator Users")
                }

                if (users.isNotBlank()) {
                    try {
                        val array = JSONObject(users).optJSONArray("users")

                        if (array != null) {
                            for (i in 0 until array.length()) {
                                val user = array.getJSONObject(i)
                                val id = user.optInt("id")
                                val name = user.optString("display_name")
                                val userName = user.optString("username")
                                val isActive = user.optInt("active") == 1

                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        selectedId = id
                                        username = userName
                                        displayName = name
                                        active = isActive
                                        password = ""
                                        status = "User নির্বাচিত হয়েছে"
                                    }
                                ) {
                                    Text(
                                        "$name | $userName | " +
                                        if (isActive) "Active" else "Inactive"
                                    )
                                }
                            }
                        }
                    } catch (_: Exception) {
                        Text(users)
                    }
                }

                Divider()

                Text(
                    if (selectedId == 0) "Create New User"
                    else "Edit User #$selectedId",
                    style = MaterialTheme.typography.titleMedium
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = selectedId == 0
                )

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display Name") },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = {
                        Text(
                            if (selectedId == 0) "Password"
                            else "New Password (optional)"
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (selectedId != 0) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("User Active")
                        Switch(
                            checked = active,
                            onCheckedChange = { active = it }
                        )
                    }
                }

                Button(
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { saveUser() }
                ) {
                    Text(
                        if (selectedId == 0) "Create User"
                        else "Update User"
                    )
                }

                if (selectedId != 0) {
                    Button(
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { deleteDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Text("Delete User")
                    }

                    Button(
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            selectedId = 0
                            username = ""
                            displayName = ""
                            password = ""
                            active = true
                            status = "নতুন User তৈরি করতে পারবেন"
                        }
                    ) {
                        Text("Cancel Edit")
                    }
                }

                Divider()

                Text(
                    "CONTENT EDITOR",
                    style = MaterialTheme.typography.titleMedium
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("design", "content", "menu").forEach { item ->
                        FilterChip(
                            selected = section == item,
                            onClick = {
                                section = item
                                publishedJson = "{}"
                            },
                            label = { Text(item) }
                        )
                    }
                }

                Button(
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { loadPublished() }
                ) {
                    Text("Load $section Data")
                }

                OutlinedTextField(
                    value = publishedJson,
                    onValueChange = { publishedJson = it },
                    label = { Text("$section JSON Data") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp),
                    minLines = 6
                )

                Button(
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { savePublished() }
                ) {
                    Text("Publish $section Data")
                }

                Divider()

                Button(
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        adminVerified = false
                        adminKey = ""
                        users = ""
                        selectedId = 0
                        username = ""
                        displayName = ""
                        password = ""
                        publishedJson = "{}"
                        status = "Admin Login করুন"
                    }
                ) {
                    Text("Logout")
                }
            }

            if (loading) {
                CircularProgressIndicator()
            }

            Text(status)
        }

        if (deleteDialog) {
            AlertDialog(
                onDismissRequest = { deleteDialog = false },
                title = { Text("Delete User?") },
                text = { Text("এই User-কে স্থায়ীভাবে Delete করতে চাও?") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            deleteDialog = false
                            deleteUser()
                        }
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { deleteDialog = false }
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}
