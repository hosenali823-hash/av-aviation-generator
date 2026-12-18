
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
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GeneratorScreen()
        }
    }
}

@Composable
fun GeneratorScreen() {
    val activity = LocalContext.current as ComponentActivity

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var generatorKey by remember { mutableStateOf("") }
    var appName by remember { mutableStateOf("My App") }
    var config by remember { mutableStateOf("{}") }
    var token by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Login করুন") }
    var loading by remember { mutableStateOf(false) }

    val baseUrl = "https://av-aviation-generator.hosenali823.workers.dev"

    fun request(
        path: String,
        method: String,
        body: String? = null,
        auth: String? = null,
        key: String? = null
    ): String {
        val connection =
            URL(baseUrl + path).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = method
            connection.connectTimeout = 20000
            connection.readTimeout = 30000
            connection.setRequestProperty(
                "Content-Type",
                "application/json"
            )

            if (auth != null) {
                connection.setRequestProperty(
                    "Authorization", "Bearer $auth"
                )
            }

            if (key != null) {
                connection.setRequestProperty(
                    "X-Generator-Key", key
                )
            }

            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use {
                    it.write(body.toByteArray(Charsets.UTF_8))
                }
            }

            val responseCode = connection.responseCode
            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            return stream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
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

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Username") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                enabled = !loading,
                onClick = {
                    loading = true
                    status = "Login হচ্ছে..."

                    thread {
                        try {
                            val body = JSONObject()
                                .put("username", username)
                                .put("password", password)
                                .toString()

                            val response = JSONObject(
                                request("/api/app/login", "POST", body)
                            )

                            activity.runOnUiThread {
                                if (response.optBoolean("success")) {
                                    token = response.optString("token")
                                    status = "Login সফল হয়েছে"
                                } else {
                                    status = response.optString(
                                        "message", "Login ব্যর্থ"
                                    )
                                }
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
            ) {
                Text("Login")
            }

            Text(status)

            if (token.isNotEmpty()) {
                HorizontalDivider()

                Text(
                    "App Settings",
                    style = MaterialTheme.typography.titleLarge
                )

                OutlinedTextField(
                    value = appName,
                    onValueChange = { appName = it },
                    label = { Text("App Name") },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = generatorKey,
                    onValueChange = { generatorKey = it },
                    label = { Text("Generator Access Key") },
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = config,
                    onValueChange = { config = it },
                    label = { Text("Configuration JSON") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 5
                )

                Button(
                    enabled = !loading,
                    onClick = {
                        loading = true
                        status = "ডেটা লোড হচ্ছে..."

                        thread {
                            try {
                                val design = request(
                                    "/api/app/design", "GET", auth = token
                                )
                                val content = request(
                                    "/api/app/content", "GET", auth = token
                                )
                                val menu = request(
                                    "/api/app/menu", "GET", auth = token
                                )

                                val result = JSONObject()
                                    .put("design", JSONObject(design))
                                    .put("content", JSONObject(content))
                                    .put("menu", JSONObject(menu))
                                    .toString(2)

                                activity.runOnUiThread {
                                    config = result
                                    status = "Design, Content ও Menu লোড হয়েছে"
                                    loading = false
                                }
                            } catch (e: Exception) {
                                activity.runOnUiThread {
                                    status = "Load Error: ${e.message}"
                                    loading = false
                                }
                            }
                        }
                    }
                ) {
                    Text("Load Existing App Data")
                }

                Button(
                    enabled = !loading && generatorKey.isNotBlank(),
                    onClick = {
                        loading = true
                        status = "Build request পাঠানো হচ্ছে..."

                        thread {
                            try {
                                val body = JSONObject()
                                    .put("app_name", appName)
                                    .put("config_json", config)
                                    .put(
                                        "targets",
                                        org.json.JSONArray().put("apk")
                                    )
                                    .toString()

                                val result = request(
                                    "/api/build",
                                    "POST",
                                    body,
                                    key = generatorKey
                                )

                                activity.runOnUiThread {
                                    status = "Build Response: $result"
                                    loading = false
                                }
                            } catch (e: Exception) {
                                activity.runOnUiThread {
                                    status = "Build Error: ${e.message}"
                                    loading = false
                                }
                            }
                        }
                    }
                ) {
                    Text("Build APK")
                }
            }
        }
    }
}
